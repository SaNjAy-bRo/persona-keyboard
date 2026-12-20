//! Recognises laughter and filler sounds ("hahaha", "lolll", "hmmm", "awww") so autocorrect leaves them alone.

/// Two-letter syllables that are repeated for laughter: "haha", "hehe", "lolo", "jaja".
const SYLLABLES: [&str; 12] = ["ha", "he", "hi", "ho", "lo", "xo", "na", "la", "mu", "ja", "ba", "ah"];

/// Letter runs, each repeated at least `min` times (0 = optional).
const RUNS: [&[(char, usize)]; 12] = [
    &[('l', 1), ('o', 1), ('l', 1)],
    &[('h', 1), ('m', 1)],
    &[('u', 1), ('m', 1)],
    &[('u', 1), ('h', 1)],
    &[('a', 1), ('w', 1)],
    &[('o', 1), ('h', 1)],
    &[('a', 1), ('h', 1)],
    &[('e', 1), ('h', 1)],
    &[('y', 1), ('a', 1), ('y', 1)],
    &[('w', 1), ('o', 1), ('w', 1)],
    &[('o', 2), ('h', 0)],
    &[('z', 1)],
];

pub fn matches(s: &[char]) -> bool {
    repeated_syllable(s) || ha_chain(s) || RUNS.iter().any(|spec| runs_match(s, spec))
}

/// `(ha|he|…)\1+h?`: one syllable said two or more times, optionally ending in "h".
fn repeated_syllable(s: &[char]) -> bool {
    without_optional_end(s, 'h').into_iter().any(|body| {
        body.len() >= 4
            && body.len() % 2 == 0
            && SYLLABLES.iter().any(|syl| {
                let p: Vec<char> = syl.chars().collect();
                body.chunks(2).all(|c| c == p.as_slice())
            })
    })
}

/// `a?(ha)+h?`: "ahaha", "hahah".
fn ha_chain(s: &[char]) -> bool {
    let starts: Vec<&[char]> = if s.first() == Some(&'a') {
        vec![s, &s[1..]]
    } else {
        vec![s]
    };
    starts.into_iter().any(|start| {
        without_optional_end(start, 'h')
            .into_iter()
            .any(|body| !body.is_empty() && body.len() % 2 == 0 && body.chunks(2).all(|c| c == ['h', 'a']))
    })
}

fn without_optional_end(s: &[char], end: char) -> Vec<&[char]> {
    if s.last() == Some(&end) {
        vec![s, &s[..s.len() - 1]]
    } else {
        vec![s]
    }
}

fn runs_match(s: &[char], spec: &[(char, usize)]) -> bool {
    let mut runs: Vec<(char, usize)> = Vec::new();
    for &c in s {
        match runs.last_mut() {
            Some((last, n)) if *last == c => *n += 1,
            _ => runs.push((c, 1)),
        }
    }
    let mut i = 0;
    for &(c, min) in spec {
        match runs.get(i) {
            Some(&(rc, n)) if rc == c && n >= min.max(1) => i += 1,
            _ if min == 0 => {}
            _ => return false,
        }
    }
    i == runs.len()
}

#[cfg(test)]
mod tests {
    fn m(s: &str) -> bool {
        super::matches(&s.chars().collect::<Vec<_>>())
    }

    #[test]
    fn laughter_and_fillers() {
        for s in [
            "haha", "hahah", "ahaha", "hehehe", "lolll", "lool", "hmmm", "awww", "ooohh", "oo", "zzz", "yaaay",
            "jajaja",
        ] {
            assert!(m(s), "{s}");
        }
    }

    #[test]
    fn ordinary_words_are_not_laughter() {
        for s in ["hello", "hat", "lol2", "o", "home", "how", "loan"] {
            assert!(!m(s), "{s}");
        }
    }
}
