//! English word list + the user's own words, with frequency-ranked completion, touch-aware typo correction,
//! next-word prediction and learning that fades old one-off words.

use crate::casual::is_casual;
use crate::distance::{distance, Scratch, Typed};
use crate::laughter;
use crate::layout::KeyMap;
use std::cmp::Ordering;
use std::collections::{HashMap, HashSet};
use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

const LEARN_THRESHOLD: i32 = 2;
const MAX_LEARNED: usize = 5000;
const HALF_LIFE_DAYS: f64 = 90.0;
const MAX_USAGE: usize = 3000;
const MAX_FOLLOWERS: usize = 40;
/// ln(count): rarer words are never offered as corrections.
const MIN_CANDIDATE: f32 = 4.5;
const RARE_WORD: f32 = 8.0;
const RARE_MARGIN: f32 = 6.2;

/// Corrections edit distance can't find: split words and common texting spellings.
const MANUAL: [(&str, &str); 15] = [
    ("alot", "a lot"),
    ("tonite", "tonight"),
    ("infact", "in fact"),
    ("aswell", "as well"),
    ("eachother", "each other"),
    ("incase", "in case"),
    ("atleast", "at least"),
    ("thankyou", "thank you"),
    ("noone", "no one"),
    ("inspite", "in spite"),
    ("everytime", "every time"),
    ("pleas", "please"),
    ("calender", "calendar"),
    ("wether", "whether"),
    ("helo", "hello"),
];

#[derive(Debug, Default, Clone, PartialEq)]
pub struct Suggestions {
    /// Up to three words for the strip: left, centre (best), right.
    pub words: Vec<String>,
    /// Word that will replace the typed one when a separator is pressed.
    pub autocorrect: Option<String>,
}

#[derive(Debug, Clone, PartialEq)]
pub struct LearnedWord {
    pub word: String,
    pub display: String,
    pub uses: i32,
    pub days_ago: i32,
}

/// The built-in word list. Read-only once built, so it is shared freely between threads.
pub struct Lexicon {
    words: Vec<Box<str>>,
    /// Words without apostrophes, for matching what was typed.
    keys: Vec<Box<str>>,
    key_len: Vec<u16>,
    /// Proper spelling ("iPhone", "Monday") or none.
    shown: Vec<Option<Box<str>>>,
    log_freq: Vec<f32>,
    /// First letter -> word indices, most frequent first.
    buckets: HashMap<char, Vec<u32>>,
    /// Word and apostrophe-free key -> index.
    index: HashMap<Box<str>, u32>,
    /// "its" -> index of "it's" when both are words.
    apostrophe: HashMap<Box<str>, u32>,
    /// Known misspelling -> correction.
    typos: HashMap<Box<str>, Box<str>>,
}

impl Lexicon {
    /// Parses `word<TAB>count[<TAB>Proper form]` lines (most frequent first) and `typo<TAB>correction` lines.
    pub fn parse(words_tsv: &str, typos_tsv: Option<&str>) -> Self {
        let mut words = Vec::with_capacity(120_000);
        let mut log_freq = Vec::with_capacity(120_000);
        let mut shown = Vec::with_capacity(120_000);
        for line in words_tsv.lines() {
            let mut p = line.split('\t');
            let (Some(w), Some(count)) = (p.next(), p.next()) else {
                continue;
            };
            if w.is_empty() || w.chars().all(is_apostrophe) {
                continue;
            }
            words.push(Box::<str>::from(w));
            log_freq.push((count.trim().parse::<f32>().unwrap_or(0.0) + 1.0).ln());
            shown.push(p.next().filter(|s| !s.is_empty()).map(Box::<str>::from));
        }
        let keys: Vec<Box<str>> = words
            .iter()
            .map(|w| w.chars().filter(|&c| c != '\'').collect::<String>().into())
            .collect();
        let key_len = keys
            .iter()
            .map(|k| k.chars().count().min(u16::MAX as usize) as u16)
            .collect();

        let mut index: HashMap<Box<str>, u32> = HashMap::with_capacity(words.len() * 2);
        for (i, w) in words.iter().enumerate() {
            index.entry(w.clone()).or_insert(i as u32);
        }
        let mut apostrophe = HashMap::new();
        for i in 0..words.len() {
            if keys[i] == words[i] {
                continue;
            }
            match index.get(&keys[i]).copied() {
                None => {
                    index.insert(keys[i].clone(), i as u32);
                }
                Some(bare) if words[bare as usize] == keys[i] => {
                    apostrophe.entry(keys[i].clone()).or_insert(i as u32);
                }
                Some(_) => {}
            }
        }
        let mut buckets: HashMap<char, Vec<u32>> = HashMap::new();
        for (i, k) in keys.iter().enumerate() {
            if let Some(c) = k.chars().next() {
                buckets.entry(c).or_default().push(i as u32);
            }
        }
        let mut typos = HashMap::with_capacity(60_000);
        for line in typos_tsv.unwrap_or("").lines() {
            if let Some((bad, good)) = line.split_once('\t') {
                if !bad.is_empty() {
                    typos.insert(Box::<str>::from(bad), Box::<str>::from(good));
                }
            }
        }
        Self {
            words,
            keys,
            key_len,
            shown,
            log_freq,
            buckets,
            index,
            apostrophe,
            typos,
        }
    }

    fn find(&self, w: &str) -> Option<usize> {
        self.index.get(w).map(|&i| i as usize)
    }
}

#[derive(Default)]
struct UserData {
    /// User words -> times used.
    learned: HashMap<String, i32>,
    /// User word -> how they capitalise it ("Rohan", "OnePlus").
    forms: HashMap<String, String>,
    /// User word -> day it was last typed.
    last_used: HashMap<String, i32>,
    /// Dictionary words -> times used.
    used: HashMap<String, i32>,
    /// Word -> words typed after it, with counts.
    bigrams: HashMap<String, HashMap<String, i32>>,
}

pub struct Engine {
    data_dir: PathBuf,
    lex: Option<Lexicon>,
    user: UserData,
    keys: KeyMap,
}

impl Engine {
    pub fn new(data_dir: impl Into<PathBuf>) -> Self {
        Self {
            data_dir: data_dir.into(),
            lex: None,
            user: UserData::default(),
            keys: KeyMap::qwerty(),
        }
    }

    pub fn is_loaded(&self) -> bool {
        self.lex.is_some()
    }

    /// Installs the word list and reads the user's words from disk.
    pub fn install(&mut self, lex: Lexicon) {
        self.lex = Some(lex);
        self.load_user_data();
    }

    /// Letter rows of the layout in use, top to bottom, so touch correction knows which keys are neighbours.
    pub fn set_layout(&mut self, rows: &[&str]) {
        if rows.len() >= 2 && rows.iter().all(|r| !r.is_empty()) {
            self.keys = KeyMap::new(rows);
        }
    }

    fn file(&self, name: &str) -> PathBuf {
        self.data_dir.join(name)
    }

    fn load_user_data(&mut self) {
        let today = today();
        let u = &mut self.user;
        if let Ok(text) = fs::read_to_string(self.data_dir.join("user_words.tsv")) {
            // word <TAB> count [<TAB> Capitalised form] [<TAB> day last used]
            for line in text.lines() {
                let p: Vec<&str> = line.split('\t').collect();
                if p.len() < 2 || p[0].is_empty() {
                    continue;
                }
                u.learned.insert(p[0].to_string(), p[1].parse().unwrap_or(1));
                if let Some(form) = p.get(2).filter(|f| !f.is_empty() && f.to_lowercase() == p[0]) {
                    u.forms.insert(p[0].to_string(), form.to_string());
                }
                u.last_used
                    .insert(p[0].to_string(), p.get(3).and_then(|d| d.parse().ok()).unwrap_or(today));
            }
        }
        if let Ok(text) = fs::read_to_string(self.data_dir.join("usage.tsv")) {
            for line in text.lines() {
                let p: Vec<&str> = line.split('\t').collect();
                if p.len() == 2 {
                    u.used.insert(p[0].to_string(), p[1].parse().unwrap_or(1));
                }
            }
        }
        if let Ok(text) = fs::read_to_string(self.data_dir.join("bigrams.tsv")) {
            for line in text.lines() {
                let p: Vec<&str> = line.split('\t').collect();
                if p.len() == 3 {
                    u.bigrams
                        .entry(p[0].to_string())
                        .or_default()
                        .insert(p[1].to_string(), p[2].parse().unwrap_or(1));
                }
            }
        }
    }

    /// Prunes, then returns the three files to write. Separate from writing so callers can write without a lock.
    pub fn snapshot(&mut self) -> Vec<(PathBuf, String)> {
        self.prune();
        let today = today();
        let u = &self.user;
        let mut learned: Vec<(&String, &i32)> = u.learned.iter().collect();
        learned.sort();
        let user_words = learned
            .iter()
            .map(|(w, c)| {
                let form = u.forms.get(*w).map(String::as_str).unwrap_or("");
                format!("{w}\t{c}\t{form}\t{}", u.last_used.get(*w).copied().unwrap_or(today))
            })
            .collect::<Vec<_>>()
            .join("\n");
        let mut used: Vec<(&String, &i32)> = u.used.iter().collect();
        used.sort_by(|a, b| b.1.cmp(a.1).then_with(|| a.0.cmp(b.0)));
        let usage = used
            .iter()
            .take(MAX_USAGE)
            .map(|(w, c)| format!("{w}\t{c}"))
            .collect::<Vec<_>>()
            .join("\n");
        let mut bigrams = String::new();
        let mut firsts: Vec<&String> = u.bigrams.keys().collect();
        firsts.sort();
        for a in firsts {
            let mut next: Vec<(&String, &i32)> = u.bigrams[a].iter().collect();
            next.sort();
            for (b, c) in next {
                bigrams.push_str(&format!("{a}\t{b}\t{c}\n"));
            }
        }
        vec![
            (self.file("user_words.tsv"), user_words),
            (self.file("usage.tsv"), usage),
            (self.file("bigrams.tsv"), bigrams),
        ]
    }

    pub fn save(&mut self) {
        write_files(&self.snapshot());
    }

    // ---------- learning ----------

    fn in_dictionary(&self, lw: &str) -> bool {
        self.lex.as_ref().is_some_and(|l| l.index.contains_key(lw))
    }

    fn learned(&self, lw: &str) -> i32 {
        self.user.learned.get(lw).copied().unwrap_or(0)
    }

    /// A word counts as known once it is in the dictionary or the user has typed it twice (or kept it once on purpose).
    pub fn is_known(&self, word: &str) -> bool {
        let lw = word.to_lowercase();
        self.in_dictionary(&lw) || is_casual(&lw) || self.learned(&lw) >= LEARN_THRESHOLD
    }

    /// Counts a finished word. `mid_sentence` is true when the word didn't start a sentence, so its capital letter
    /// (if any) was chosen by the user: that is how names are remembered as "Rohan" rather than "rohan".
    pub fn on_word_committed(&mut self, word: &str, previous: Option<&str>, mid_sentence: bool) {
        let clean = word.trim_matches(is_apostrophe);
        let lw = clean.to_lowercase();
        if lw.is_empty() || !lw.chars().any(char::is_alphabetic) {
            return;
        }
        // New words are learned after two uses; words already known are counted so favourites rank first.
        if self.in_dictionary(&lw) {
            *self.user.used.entry(lw.clone()).or_insert(0) += 1;
            if self.user.used.len() > MAX_USAGE * 2 {
                let mut by_count: Vec<(String, i32)> = self.user.used.iter().map(|(k, v)| (k.clone(), *v)).collect();
                by_count.sort_by(|a, b| a.1.cmp(&b.1).then_with(|| a.0.cmp(&b.0)));
                for (k, _) in by_count.into_iter().take(MAX_USAGE) {
                    self.user.used.remove(&k);
                }
            }
        } else {
            *self.user.learned.entry(lw.clone()).or_insert(0) += 1;
            self.user.last_used.insert(lw.clone(), today());
            if mid_sentence {
                self.remember_form(clean);
                // A capitalised word in mid-sentence is a name: remember it from the first use.
                let mut chars = clean.chars();
                let first_upper = chars.next().is_some_and(char::is_uppercase);
                if clean.chars().count() >= 2 && first_upper && chars.any(char::is_lowercase) {
                    let c = self.user.learned.entry(lw.clone()).or_insert(0);
                    *c = (*c).max(LEARN_THRESHOLD);
                }
            }
        }
        if let Some(prev) = previous.map(str::to_lowercase).filter(|p| !p.is_empty()) {
            let m = self.user.bigrams.entry(prev).or_default();
            *m.entry(lw).or_insert(0) += 1;
            if m.len() > MAX_FOLLOWERS {
                if let Some(weakest) = m
                    .iter()
                    .min_by(|a, b| a.1.cmp(b.1).then_with(|| b.0.cmp(a.0)))
                    .map(|(k, _)| k.clone())
                {
                    m.remove(&weakest);
                }
            }
        }
    }

    fn remember_form(&mut self, word: &str) {
        let lw = word.to_lowercase();
        let count = word.chars().count();
        if word == lw {
            self.user.forms.remove(&lw);
        } else if count > 5 && word.chars().all(|c| !c.is_alphabetic() || c.is_uppercase()) {
            // shouting, not a name
        } else {
            self.user.forms.insert(lw, word.to_string());
        }
    }

    fn mark_learned(&mut self, lw: &str) {
        let c = self.user.learned.entry(lw.to_string()).or_insert(0);
        *c = (*c).max(LEARN_THRESHOLD);
    }

    /// The user undid an autocorrection or picked their own spelling, so they meant this word.
    pub fn add_word(&mut self, word: &str, mid_sentence: bool) {
        let clean = word.trim_matches(is_apostrophe);
        let lw = clean.to_lowercase();
        if lw.is_empty() {
            return;
        }
        if !self.in_dictionary(&lw) {
            self.mark_learned(&lw);
            self.user.last_used.insert(lw, today());
        }
        if mid_sentence {
            self.remember_form(clean);
        }
    }

    /// Adds a word typed in the Personal dictionary screen, keeping its capitals ("Rohan", "iPhone").
    pub fn add_user_word(&mut self, word: &str) -> bool {
        let clean = word.trim().trim_matches(is_apostrophe);
        let lw = clean.to_lowercase();
        if lw.is_empty() || lw.chars().count() > 40 || !lw.chars().all(|c| c.is_alphanumeric() || c == '\'' || c == '-')
        {
            return false;
        }
        self.mark_learned(&lw);
        self.user.last_used.insert(lw.clone(), today());
        if clean != lw {
            self.user.forms.insert(lw, clean.to_string());
        } else {
            self.user.forms.remove(&lw);
        }
        true
    }

    /// Changes how a remembered word is written ("rohan" -> "Rohan").
    pub fn set_form(&mut self, word: &str, form: &str) {
        let lw = word.to_lowercase();
        if form.to_lowercase() != lw {
            return;
        }
        if form == lw {
            self.user.forms.remove(&lw);
        } else {
            self.user.forms.insert(lw, form.to_string());
        }
    }

    /// Remembers first and last names from the user's contacts. Returns how many new names were added.
    pub fn import_names<S: AsRef<str>>(&mut self, names: &[S]) -> i32 {
        let today = today();
        let mut added = 0;
        for full in names {
            for part in full.as_ref().split(|c: char| c.is_whitespace() || ",.()".contains(c)) {
                let name = part.trim_matches(|c| is_apostrophe(c) || c == '-');
                let lw = name.to_lowercase();
                let n = name.chars().count();
                if !(2..=30).contains(&n) || !name.chars().all(|c| c.is_alphabetic() || c == '\'' || c == '-') {
                    continue;
                }
                // An ordinary word like "Rose" stays a word.
                if let Some(lex) = &self.lex {
                    if lex.find(&lw).is_some_and(|i| lex.shown[i].is_none()) {
                        continue;
                    }
                }
                if self.learned(&lw) < LEARN_THRESHOLD {
                    added += 1;
                }
                self.mark_learned(&lw);
                self.user.last_used.entry(lw.clone()).or_insert(today);
                if name != lw && name.chars().next().is_some_and(char::is_uppercase) {
                    self.user.forms.entry(lw).or_insert_with(|| name.to_string());
                }
            }
        }
        added
    }

    pub fn is_learned(&self, word: &str) -> bool {
        self.learned(&word.to_lowercase()) >= LEARN_THRESHOLD
    }

    pub fn remove_learned(&mut self, word: &str) {
        let lw = word.to_lowercase();
        self.user.learned.remove(&lw);
        self.user.forms.remove(&lw);
        self.user.last_used.remove(&lw);
        self.user.bigrams.remove(&lw);
    }

    pub fn clear_learned(&mut self) {
        self.user = UserData::default();
    }

    pub fn learned_words(&self) -> Vec<LearnedWord> {
        let now = today();
        let mut out: Vec<(f32, LearnedWord)> = self
            .user
            .learned
            .iter()
            .filter(|(_, &c)| c >= LEARN_THRESHOLD)
            .map(|(w, &c)| {
                let lw = LearnedWord {
                    word: w.clone(),
                    display: self.user.forms.get(w).cloned().unwrap_or_else(|| w.clone()),
                    uses: c,
                    days_ago: now - self.user.last_used.get(w).copied().unwrap_or(now),
                };
                (self.strength(w, now), lw)
            })
            .collect();
        out.sort_by(|a, b| {
            b.0.partial_cmp(&a.0)
                .unwrap_or(Ordering::Equal)
                .then_with(|| a.1.word.cmp(&b.1.word))
        });
        out.into_iter().map(|(_, w)| w).collect()
    }

    /// Uses, halved for every `HALF_LIFE_DAYS` without use, so old one-off words fade while favourites stay.
    fn strength(&self, word: &str, today: i32) -> f32 {
        let Some(&c) = self.user.learned.get(word) else {
            return 0.0;
        };
        let age = (today - self.user.last_used.get(word).copied().unwrap_or(today)).max(0);
        (c as f64 * 0.5f64.powf(age as f64 / HALF_LIFE_DAYS)) as f32
    }

    /// Keeps the personal dictionary to the `MAX_LEARNED` strongest words; one-off typos fade out first.
    fn prune(&mut self) {
        let now = today();
        let stale: Vec<String> = self
            .user
            .learned
            .iter()
            .filter(|(w, &c)| c < LEARN_THRESHOLD && now - self.user.last_used.get(*w).copied().unwrap_or(now) > 30)
            .map(|(w, _)| w.clone())
            .collect();
        for w in stale {
            self.remove_learned(&w);
        }
        let excess = self.user.learned.len().saturating_sub(MAX_LEARNED);
        if excess > 0 {
            let mut by_strength: Vec<(f32, String)> = self
                .user
                .learned
                .keys()
                .map(|w| (self.strength(w, now), w.clone()))
                .collect();
            by_strength.sort_by(|a, b| {
                a.0.partial_cmp(&b.0)
                    .unwrap_or(Ordering::Equal)
                    .then_with(|| a.1.cmp(&b.1))
            });
            for (_, w) in by_strength.into_iter().take(excess) {
                self.remove_learned(&w);
            }
        }
    }

    // ---------- lookup ----------

    pub fn predict_next(&self, previous: &str) -> Vec<String> {
        let Some(m) = self.user.bigrams.get(&previous.to_lowercase()) else {
            return Vec::new();
        };
        let mut next: Vec<(&String, &i32)> = m.iter().collect();
        next.sort_by(|a, b| b.1.cmp(a.1).then_with(|| a.0.cmp(b.0)));
        next.into_iter().take(3).map(|(w, _)| self.display(w)).collect()
    }

    fn display(&self, word: &str) -> String {
        if let Some(f) = self.user.forms.get(word) {
            return f.clone();
        }
        if let Some(lex) = &self.lex {
            if let Some(s) = lex.find(word).and_then(|i| lex.shown[i].as_deref()) {
                return s.to_string();
            }
        }
        word.to_string()
    }

    fn usage_boost(&self, word: &str) -> f32 {
        self.user
            .used
            .get(word)
            .map(|&c| (0.7 * (1.0 + c as f32).ln()).min(2.5))
            .unwrap_or(0.0)
    }

    /// Where each letter of the typed word (apostrophes left out) was touched. `taps` holds an x/y offset pair per
    /// typed character, as fractions of the key's size from its centre; NaN means unknown. Empty if they don't line up.
    fn tap_points(&self, typed: &str, taps: &[f32]) -> Vec<Option<(f32, f32)>> {
        if taps.len() != typed.chars().count() * 2 {
            return Vec::new();
        }
        let mut out = Vec::with_capacity(taps.len() / 2);
        for (i, c) in typed.chars().enumerate() {
            for lc in c.to_lowercase() {
                if !is_apostrophe(lc) {
                    out.push(self.keys.tap_point(lc, taps[i * 2], taps[i * 2 + 1]));
                }
            }
        }
        out
    }

    /// Suggestions for the word being typed. `cap_on_purpose` is true when the user pressed Shift themselves in the
    /// middle of a sentence: an unknown word typed that way is almost always a name, so it is left alone.
    pub fn suggest(&self, typed: &str, allow_autocorrect: bool, cap_on_purpose: bool, taps: &[f32]) -> Suggestions {
        let Some(lex) = &self.lex else {
            return Suggestions::default();
        };
        if typed.is_empty() {
            return Suggestions::default();
        }
        let lower = typed.to_lowercase();
        let key: String = lower.chars().filter(|&c| !is_apostrophe(c)).collect();
        let key_chars: Vec<char> = key.chars().collect();
        let Some(&k0) = key_chars.first() else {
            return Suggestions::default();
        };
        if !k0.is_alphabetic() {
            return Suggestions::default();
        }
        let typed_chars: Vec<char> = typed.chars().collect();
        let key_len = key_chars.len();
        let lower_len = lower.chars().count();
        let today = today();
        let mut points = self.tap_points(typed, taps);
        if points.len() != key_len {
            points.clear();
        }

        let exact_idx = lex.find(&lower).or_else(|| lex.find(&key));
        let user_known = self.learned(&lower) >= LEARN_THRESHOLD;
        // Things people type on purpose: slang, Hinglish, "sooo", "iPhone", "b4", words they taught the keyboard.
        let deliberate = user_known
            || is_casual(&lower)
            || typed_chars.iter().any(|c| c.is_numeric())
            || is_mixed_case(&typed_chars)
            || self.is_stretched(lex, &key, &key_chars)
            || (cap_on_purpose && exact_idx.is_none() && typed_chars.len() > 1 && typed_chars[0].is_uppercase());
        let typed_known = exact_idx.is_some() || deliberate;
        let mut completions: HashMap<String, f32> = HashMap::new();
        let mut corrections: HashMap<String, f32> = HashMap::new();

        // Completions: most frequent words starting with what was typed.
        if let Some(bucket) = lex.buckets.get(&k0) {
            let mut found = 0;
            for &i in bucket {
                let i = i as usize;
                let k_len = lex.key_len[i] as usize;
                if k_len > key_len && lex.keys[i].starts_with(key.as_str()) {
                    if lex.log_freq[i] < 6.5 {
                        break; // only obscure words left
                    }
                    let s =
                        lex.log_freq[i] + self.usage_boost(&lex.words[i]) - 0.9 * (k_len - key_len).min(4) as f32 - 1.5;
                    merge_max(&mut completions, &lex.words[i], s);
                    found += 1;
                    if found >= 8 {
                        break;
                    }
                }
            }
        }
        for (w, &c) in &self.user.learned {
            let w_len = w.chars().count();
            if c >= LEARN_THRESHOLD && w_len > lower_len && w.starts_with(lower.as_str()) {
                let s = 9.0 + (1.0 + self.strength(w, today)).ln() - 0.6 * (w_len - lower_len) as f32;
                merge_max(&mut completions, w, s);
            }
        }
        for (w, &c) in &self.user.used {
            let w_len = w.chars().count();
            if c >= 3 && w_len > lower_len && w.starts_with(lower.as_str()) {
                if let Some(i) = lex.find(w) {
                    let s = lex.log_freq[i] + self.usage_boost(w) - 0.6 * (w_len - lower_len).min(4) as f32;
                    merge_max(&mut completions, w, s);
                }
            }
        }

        // Corrections: words within a small weighted edit distance.
        let max_dist = match key_len {
            0..=2 => 0.6,
            3..=4 => 1.05,
            5..=7 => 1.6,
            _ => 2.1,
        };
        let mut best = Best::default();
        let mut scratch = Scratch::default();
        let typed_key = Typed::new(&key_chars, &self.keys, &points);
        let mut cand: Vec<char> = Vec::with_capacity(32);
        // Words starting with the typed letter, a neighbouring key, or the second letter ("ot" -> "to").
        let mut first_chars: Vec<char> = self.keys.neighbours(k0).to_vec();
        first_chars.push(k0);
        first_chars.push(key_chars.get(1).copied().filter(|c| c.is_alphabetic()).unwrap_or(k0));
        let mut seen = HashSet::new();
        first_chars.retain(|c| seen.insert(*c));
        for c in first_chars {
            let Some(bucket) = lex.buckets.get(&c) else { continue };
            for &i in bucket {
                let i = i as usize;
                if lex.log_freq[i] < MIN_CANDIDATE {
                    break; // sorted by frequency: the rest are too rare to suggest
                }
                let k_len = lex.key_len[i] as usize;
                if k_len + 2 < key_len || k_len > key_len + 2 {
                    continue;
                }
                if *lex.keys[i] == *key && *lex.words[i] == *lower {
                    continue;
                }
                cand.clear();
                cand.extend(lex.keys[i].chars());
                let d = distance(&typed_key, &cand, max_dist, &self.keys, &mut scratch);
                if d > max_dist {
                    continue;
                }
                let swapped_start = key_len > 1 && c == key_chars[1] && cand.len() > 1 && cand[1] == k0;
                let first_penalty = if c != k0 && !swapped_start { 0.8 } else { 0.0 };
                // Only a doubled letter is missing ("helo"): every typed letter is right, so favour it.
                let intact = if d <= 0.36 { 1.3 } else { 0.0 };
                let score = lex.log_freq[i] + self.usage_boost(&lex.words[i]) - d * 4.2 - first_penalty + intact;
                best.offer(&mut corrections, &lex.words[i], score, d);
            }
        }
        for (w, &c) in &self.user.learned {
            if c >= LEARN_THRESHOLD && *w != lower && w.chars().count().abs_diff(key_len) <= 2 {
                cand.clear();
                cand.extend(w.chars());
                let d = distance(&typed_key, &cand, max_dist, &self.keys, &mut scratch);
                if d <= max_dist {
                    let score = 9.5 + (1.0 + self.strength(w, today)).ln() - d * 4.2;
                    best.offer(&mut corrections, w, score, d);
                }
            }
        }

        let exact_word: Option<&str> = exact_idx.map(|i| &*lex.words[i]);
        let proper_form: Option<&str> = exact_idx.and_then(|i| lex.shown[i].as_deref());
        let listed: Option<&str> = lex.typos.get(lower.as_str()).map(|s| &**s);
        let manual = MANUAL.iter().find(|(k, _)| *k == lower).map(|(_, v)| *v);
        let autocorrect: Option<String> = if !allow_autocorrect {
            None
        } else if lower == "i" || exact_word.is_some_and(|w| w.starts_with("i'")) {
            Some(apply_case(typed, exact_word.unwrap_or("i")))
        } else if let Some(m) = manual {
            Some(apply_case(typed, m))
        } else if user_known && typed == lower && self.user.forms.contains_key(&lower) {
            // A name the user always capitalises: "rohan" -> "Rohan".
            self.user.forms.get(&lower).cloned()
        } else if deliberate {
            None
        } else if let Some(w) = exact_word.filter(|w| *w != lower) {
            // "dont" -> "don't"
            Some(apply_case(typed, w))
        } else if let Some(p) = proper_form {
            // "monday" -> "Monday", "iphone" -> "iPhone"
            Some(p.to_string()).filter(|p| typed == lower && p != typed)
        } else if let Some(l) = listed.filter(|_| exact_idx.is_none_or(|i| lex.log_freq[i] < RARE_WORD)) {
            Some(apply_case(typed, l))
        } else if let Some(ei) = exact_idx {
            // A very rare word one slip away from a very common one is nearly always that slip ("wil", "nad").
            let f = lex.log_freq[ei];
            let margin = if f < 5.5 { 4.5 } else { RARE_MARGIN };
            match &best.word {
                Some(b) if key_len >= 4 && f < RARE_WORD && best.dist <= 0.6 && best.score - f >= margin => {
                    Some(self.cased(typed, b))
                }
                _ => None,
            }
        } else if key_len < 2 {
            None
        } else {
            // An unfinished common word ("becau", "tomorr") beats a far-fetched respelling.
            let finish = if key_len < 4 {
                None
            } else {
                completions
                    .iter()
                    .filter(|(w, _)| {
                        lex.find(w)
                            .is_some_and(|i| lex.log_freq[i] >= 9.0 && (lex.key_len[i] as usize) <= key_len + 3)
                    })
                    .max_by(|a, b| {
                        a.1.partial_cmp(b.1)
                            .unwrap_or(Ordering::Equal)
                            .then_with(|| b.0.cmp(a.0))
                    })
            };
            match finish {
                Some((w, &s)) if s - 1.0 > best.score => Some(self.cased(typed, w)),
                _ => best
                    .word
                    .as_ref()
                    .filter(|_| confident(&typed_chars, key_len, best.score, best.dist, best.runner_up))
                    .map(|b| self.cased(typed, b)),
            }
        }
        .filter(|a| a != typed);

        let typed_display = match exact_word {
            None if typed == lower => self
                .user
                .forms
                .get(&lower)
                .cloned()
                .unwrap_or_else(|| typed.to_string()),
            None => typed.to_string(),
            Some(_) if proper_form.is_some() && typed == lower => typed.to_string(),
            Some(w) => apply_case(typed, w),
        };
        let ranked = |m: &HashMap<String, f32>| -> Vec<String> {
            let mut v: Vec<(&String, &f32)> = m.iter().collect();
            v.sort_by(|a, b| {
                b.1.partial_cmp(a.1)
                    .unwrap_or(Ordering::Equal)
                    .then_with(|| a.0.cmp(b.0))
            });
            v.into_iter().map(|(w, _)| self.cased(typed, w)).collect()
        };
        let variant = lex.apostrophe.get(key.as_str()).map(|&i| {
            let w = &*lex.words[i as usize];
            apply_case(typed, if w == lower { key.as_str() } else { w })
        });
        let mut others: Vec<String> = [
            variant,
            proper_form.map(str::to_string),
            listed.map(|l| apply_case(typed, l)),
        ]
        .into_iter()
        .flatten()
        .collect();
        if typed_known {
            others.extend(ranked(&completions));
            others.extend(ranked(&corrections).into_iter().take(1));
        } else {
            let mut merged = corrections.clone();
            for (w, &s) in &completions {
                merge_max(&mut merged, w, s);
            }
            others.extend(ranked(&merged));
        }
        let mut seen = HashSet::new();
        let others: Vec<String> = others
            .into_iter()
            .filter(|o| Some(o) != autocorrect.as_ref() && *o != typed_display && o != typed)
            .filter(|o| seen.insert(o.clone()))
            .collect();
        let list: Vec<String> = if let Some(a) = &autocorrect {
            [Some(typed.to_string()), Some(a.clone()), others.first().cloned()]
                .into_iter()
                .flatten()
                .collect()
        } else if typed_known {
            [others.first().cloned(), Some(typed_display), others.get(1).cloned()]
                .into_iter()
                .flatten()
                .collect()
        } else {
            std::iter::once(typed.to_string())
                .chain(others.into_iter().take(2))
                .collect()
        };
        let mut seen = HashSet::new();
        Suggestions {
            words: list.into_iter().filter(|w| seen.insert(w.clone())).collect(),
            autocorrect,
        }
    }

    fn cased(&self, typed: &str, word: &str) -> String {
        let proper = self.user.forms.get(word).map(String::as_str).or_else(|| {
            let lex = self.lex.as_ref()?;
            lex.find(word).and_then(|i| lex.shown[i].as_deref())
        });
        match proper {
            Some(p) if !is_shouted(typed) => p.to_string(),
            _ => apply_case(typed, word),
        }
    }

    /// "sooo", "yesss", "heyy": letters held or repeated for emphasis.
    fn is_stretched(&self, lex: &Lexicon, key: &str, k: &[char]) -> bool {
        if k.windows(3).any(|w| w[0] == w[1] && w[1] == w[2]) {
            return true;
        }
        let n = k.len();
        if n >= 3 && k[n - 1] == k[n - 2] {
            let last = k[n - 1];
            let mut base: String = key.trim_end_matches(last).to_string();
            base.push(last);
            if base.chars().count() <= 4 && lex.find(key).is_none() && (lex.find(&base).is_some() || is_casual(&base)) {
                return true;
            }
        }
        laughter::matches(k)
    }
}

/// Best and second-best correction seen so far.
struct Best {
    word: Option<String>,
    score: f32,
    dist: f32,
    runner_up: f32,
}

impl Default for Best {
    fn default() -> Self {
        Self {
            word: None,
            score: f32::NEG_INFINITY,
            dist: 0.0,
            runner_up: f32::NEG_INFINITY,
        }
    }
}

impl Best {
    fn offer(&mut self, all: &mut HashMap<String, f32>, word: &str, score: f32, d: f32) {
        merge_max(all, word, score);
        let same = self.word.as_deref() == Some(word);
        if score > self.score {
            if !same {
                self.runner_up = self.score;
            }
            self.score = score;
            self.word = Some(word.to_string());
            self.dist = d;
        } else if !same && score > self.runner_up {
            self.runner_up = score;
        }
    }
}

/// Whether the best candidate is likely enough to replace a word the keyboard doesn't know.
fn confident(typed: &[char], n: usize, score: f32, d: f32, runner_up: f32) -> bool {
    // Short all-caps words are acronyms far more often than typos.
    if n <= 4 && typed.len() > 1 && typed.iter().all(|c| c.is_uppercase()) {
        return false;
    }
    let (max_d, min_score) = match n {
        0..=2 => (0.6, 11.0),
        3 => (0.6, 9.5),
        4 => (1.0, 7.5),
        5..=6 => (1.3, 5.5),
        _ => (2.1, 3.0),
    };
    if d > max_d || score < min_score {
        return false;
    }
    n > 4 || score - runner_up >= 0.4
}

fn merge_max(m: &mut HashMap<String, f32>, word: &str, score: f32) {
    match m.get_mut(word) {
        Some(s) => *s = s.max(score),
        None => {
            m.insert(word.to_string(), score);
        }
    }
}

fn is_apostrophe(c: char) -> bool {
    c == '\'' || c == '’'
}

fn is_mixed_case(typed: &[char]) -> bool {
    let rest = typed.get(1..).unwrap_or(&[]);
    rest.iter().any(|c| c.is_uppercase()) && rest.iter().any(|c| c.is_lowercase())
}

/// Two or more letters, all capitals ("OK", "LOL").
fn is_shouted(typed: &str) -> bool {
    typed.chars().count() > 1 && typed.chars().all(|c| !c.is_alphabetic() || c.is_uppercase())
}

/// Gives `word` the capitalisation the user typed: "Teh" -> "The", "TEH" -> "THE".
pub fn apply_case(typed: &str, word: &str) -> String {
    if word == "i" || word.starts_with("i'") {
        return format!("I{}", &word[1..]);
    }
    if is_shouted(typed) {
        return word.to_uppercase();
    }
    if typed.chars().next().is_some_and(char::is_uppercase) {
        let mut c = word.chars();
        return match c.next() {
            Some(f) => f.to_uppercase().chain(c).collect(),
            None => String::new(),
        };
    }
    word.to_string()
}

fn today() -> i32 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| (d.as_secs() / 86_400) as i32)
        .unwrap_or(0)
}

/// Writes each file to a temporary name first, so a crash mid-write never leaves a half-written dictionary.
pub fn write_files(files: &[(PathBuf, String)]) {
    for (path, text) in files {
        let _ = write_atomic(path, text);
    }
}

fn write_atomic(path: &Path, text: &str) -> std::io::Result<()> {
    let tmp = path.with_extension("tmp");
    {
        let mut f = fs::File::create(&tmp)?;
        f.write_all(text.as_bytes())?;
        f.sync_all()?;
    }
    fs::rename(tmp, path)
}

#[cfg(test)]
mod tests {
    use super::*;

    const WORDS: &str =
        "the\t26850000\nto\t13450000\nhello\t500000\nhelp\t400000\nthat\t3000000\ndon't\t900000\ndont\t100\n\
                         monday\t200000\tMonday\nits\t2000000\nit's\t2500000\nwill\t3000000\nwil\t50\nrose\t90000\n";

    fn engine() -> Engine {
        let dir = std::env::temp_dir().join(format!("persona-core-{}-{}", std::process::id(), rand_suffix()));
        fs::create_dir_all(&dir).unwrap();
        let mut e = Engine::new(dir);
        e.install(Lexicon::parse(WORDS, Some("teh\tthe\n")));
        e
    }

    fn rand_suffix() -> u128 {
        SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_nanos()
    }

    #[test]
    fn corrects_common_typos() {
        let e = engine();
        assert_eq!(e.suggest("teh", true, false, &[]).autocorrect.as_deref(), Some("the"));
        assert_eq!(e.suggest("Teh", true, false, &[]).autocorrect.as_deref(), Some("The"));
        assert_eq!(
            e.suggest("dont", true, false, &[]).autocorrect.as_deref(),
            Some("don't")
        );
        assert_eq!(
            e.suggest("monday", true, false, &[]).autocorrect.as_deref(),
            Some("Monday")
        );
        assert_eq!(
            e.suggest("alot", true, false, &[]).autocorrect.as_deref(),
            Some("a lot")
        );
        assert_eq!(e.suggest("i", true, false, &[]).autocorrect.as_deref(), Some("I"));
    }

    #[test]
    fn leaves_slang_and_laughter_alone() {
        let e = engine();
        for w in ["lol", "hahaha", "sooo", "kya"] {
            assert_eq!(e.suggest(w, true, false, &[]).autocorrect, None, "{w}");
        }
    }

    #[test]
    fn learns_names_with_their_capitals() {
        let mut e = engine();
        e.on_word_committed("Rohan", Some("with"), true);
        assert!(e.is_learned("rohan"));
        assert_eq!(
            e.suggest("rohan", true, false, &[]).autocorrect.as_deref(),
            Some("Rohan")
        );
        assert!(e.suggest("roh", true, false, &[]).words.contains(&"Rohan".to_string()));
    }

    #[test]
    fn saves_and_reloads_user_words() {
        let mut a = engine();
        a.add_user_word("OnePlus");
        a.on_word_committed("hello", Some("say"), true);
        a.save();
        let mut b = Engine::new(a.data_dir.clone());
        b.install(Lexicon::parse(WORDS, None));
        assert!(b.is_learned("oneplus"));
        assert_eq!(b.learned_words()[0].display, "OnePlus");
        assert_eq!(b.predict_next("say"), vec!["hello".to_string()]);
    }

    #[test]
    fn contact_names_skip_ordinary_words() {
        let mut e = engine();
        assert_eq!(e.import_names(&["Rose Kapoor"]), 1);
        assert!(!e.is_learned("rose"));
        assert!(e.is_learned("kapoor"));
    }

    #[test]
    fn where_the_key_was_touched_decides_between_neighbours() {
        let dir = std::env::temp_dir().join(format!("persona-core-taps-{}", rand_suffix()));
        fs::create_dir_all(&dir).unwrap();
        let mut e = Engine::new(dir);
        e.install(Lexicon::parse("fat\t1000000\nhat\t1000000\n", None));
        // "gat", with the g touched near its right edge (towards h) or its left edge (towards f).
        let gat_h = [0.4, 0.0, f32::NAN, f32::NAN, f32::NAN, f32::NAN];
        let gat_f = [-0.4, 0.0, f32::NAN, f32::NAN, f32::NAN, f32::NAN];
        assert_eq!(
            e.suggest("gat", true, false, &gat_h).autocorrect.as_deref(),
            Some("hat")
        );
        assert_eq!(
            e.suggest("gat", true, false, &gat_f).autocorrect.as_deref(),
            Some("fat")
        );
    }

    #[test]
    fn apply_case_matches_what_was_typed() {
        assert_eq!(apply_case("TEH", "the"), "THE");
        assert_eq!(apply_case("Teh", "the"), "The");
        assert_eq!(apply_case("teh", "i'm"), "I'm");
    }
}
