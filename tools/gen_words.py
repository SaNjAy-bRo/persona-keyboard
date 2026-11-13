#!/usr/bin/env python3
"""Generates app/src/main/assets/{words_en.tsv,typos_en.tsv}.

usage: gen_words.py <words_alpha.txt> <codespell dictionary.txt> <wikipedia misspellings.txt> <ChatWords.kt> <assets_dir>

Needs `pip install wordfreq`. Sources: wordfreq (word frequencies, CC BY-SA 4.0), dwyl/english-words and
/usr/share/dict/words (spelling reference), codespell and Wikipedia's "common misspellings for machines"
(typo -> correction pairs, CC BY-SA).

words_en.tsv: word <TAB> count [<TAB> Display form]     typos_en.tsv: typo <TAB> correction
"""
import math, os, re, sys
from wordfreq import top_n_list, word_frequency

alpha_path, codespell_path, wiki_path, chat_path, out_dir = sys.argv[1:6]
SCALE = 5e8
MAX_WORDS = 130_000

def read_words(path):
    try:
        return [l.strip() for l in open(path, encoding="utf-8", errors="ignore") if l.strip()]
    except OSError:
        return []

web2 = read_words("/usr/share/dict/words")
web2_lower = {w for w in web2 if w.islower()}
spell = set(read_words(alpha_path)) | {w.lower() for w in web2}
first_names = {w.lower(): w for w in read_words("/usr/share/dict/propernames")}

chat_src = open(chat_path, encoding="utf-8").read()
blocks = {m.group(1): m.group(2).split() for m in re.finditer(r'private const val (\w+) = """(.*?)"""', chat_src, re.S)}
casual = {w.lower() for w in blocks["SLANG"] + blocks["HINGLISH"]}
proper = {}
for name in ("NAMES", "PLACES", "BRANDS"):
    for w in blocks[name]:
        proper.setdefault(w.lower(), w)

# Contractions typed without the apostrophe. The bare forms are dropped so they autocorrect.
CONTRACTIONS = """don't i'm can't isn't doesn't didn't you're they're i've that's what's wasn't weren't couldn't wouldn't
shouldn't haven't hasn't hadn't aren't you'll you've they'll we've they've ain't he's she's there's here's where's who's
how's it'll that'll mustn't needn't would've could've should've y'all won't you'd they'd who'd it'd might've must've
who'll who've what'll when's why's""".split()
# Real words that are also contractions without the apostrophe: both stay, the strip offers the other one.
AMBIGUOUS = """it's we're we'll i'll he'll she'll we'd i'd she'd let's""".split()
JUNK_STEMS = set("didn doesn isn wasn wouldn haven couldn aren ain shouldn weren hasn hadn mustn needn wouldn ve ll".split())
TWO_LETTER = set("""am an as at be by do go he hi if in is it me my no of oh ok on or so to up us we ya yo ah aw eh uh
um hm ha mm ex ox ma pa id tv dj pm mr ms dr st vs pc ai ad os oz ye lo bc bf gf hr km kg cm mb gb ur xo
ep ft lb op pr qa uk eu un ml mg mp""".split())

# ---- typo pairs ----
raw_typos = {}
for path in (wiki_path, codespell_path):
    for line in open(path, encoding="utf-8", errors="ignore"):
        if "->" not in line:
            continue
        typo, fixes = line.strip().split("->", 1)
        typo = typo.strip().lower()
        options = [f.strip().lower() for f in fixes.split(",") if f.strip()]
        if typo and options and re.fullmatch(r"[a-z']+", typo):
            raw_typos.setdefault(typo, options)

word_re = re.compile(r"[a-z]+('[a-z]+)?")
bare_contractions = {c.replace("'", "") for c in CONTRACTIONS}
counts = {}
for w in top_n_list("en", 400_000, "large"):
    if not word_re.fullmatch(w):
        continue
    f = word_frequency(w, "en", "large")
    if len(w) == 1 and w not in ("a", "i"):
        continue
    if len(w) == 2 and w not in TWO_LETTER:
        continue
    if w in JUNK_STEMS or w in bare_contractions:
        continue
    known = w in spell or w in casual or w in proper
    if "'" in w:
        stem, tail = w.split("'", 1)
        if tail not in ("s", "t", "re", "ve", "ll", "d", "m", "all") or f < 2e-7:
            continue
        if tail == "s" and stem not in spell and f < 2e-6:
            continue
    elif w in raw_typos and w not in web2_lower and w not in casual and w not in proper:
        continue                      # a listed misspelling ("alot", "recieve")
    elif not known and f < 1.5e-6:
        continue                      # rare and not in any reference list: probably noise
    counts[w] = max(1, round(f * SCALE))
    if len(counts) >= MAX_WORDS:
        break

for c in CONTRACTIONS + AMBIGUOUS:
    counts[c] = max(counts.get(c, 0), round(max(word_frequency(c, "en", "large"), 2e-6) * SCALE))
for w in proper:
    counts.setdefault(w, 1500)

NOT_PROPER = set("""leads revised miles hunter ninja mann mayo teams windows prime hero royal excel slack zoom notion
chrome axis subway marvel santa roman page space root wolf king dawn grace hope joy faith rich sandy lance dean earl
gene glen herb jean major price bush rice stone wood young brown white black green long short best love case chase
cliff dale drew ford grant heath lane mark nick pat ray reed rock rose ross skip tony trey wade ward will bill bob
navi kota pan nit jee neet hr un eu ali sen das roy rao dev jay sai uma ram raj aman asha kiran kamal komal sagar
suraj surya vijay vikas anand prakash deepak jyoti naman tata ola jio vivo oppo poco kia shah pai bose gill
uttar madhya pradesh nadu cola coca enfield""".split())

def display(w):
    if w in casual or w in NOT_PROPER:
        return None
    if w in proper:
        return proper[w] if w not in web2_lower else None
    if w in first_names and len(w) >= 4 and w not in web2_lower and counts[w] >= 1500:
        return first_names[w]
    return None

ordered = sorted(counts.items(), key=lambda kv: -kv[1])
with open(os.path.join(out_dir, "words_en.tsv"), "w", encoding="utf-8") as f:
    for w, c in ordered:
        d = display(w)
        f.write(f"{w}\t{c}\t{d}\n" if d else f"{w}\t{c}\n")
print("words:", len(ordered), "proper:", sum(1 for w, _ in ordered if display(w)))

# ---- typos: unambiguous pairs whose correction is made of dictionary words ----
out = {}
for typo, options in raw_typos.items():
    if len(typo) < 3 or typo in casual or typo in proper:
        continue
    # Rare real words that are far more often a slip ("calender", "wether") stay listed; the keyboard
    # only applies them while the word is rare.
    rare = counts.get(typo, 0 if typo not in spell else 1)
    if rare >= 3000:
        continue
    options = [o for o in options if all(p in counts for p in o.split())]
    if not options:
        continue
    def weight(o):
        return min(counts[p] for p in o.split())
    options.sort(key=weight, reverse=True)
    if len(options) > 1 and weight(options[0]) < 8 * weight(options[1]):
        continue                      # could be either word
    if weight(options[0]) < 40 or (rare and weight(options[0]) < 60 * max(rare, 20)):
        continue
    out[typo] = options[0]
for c in CONTRACTIONS:
    out.pop(c.replace("'", ""), None)
with open(os.path.join(out_dir, "typos_en.tsv"), "w", encoding="utf-8") as f:
    for typo in sorted(out):
        f.write(f"{typo}\t{out[typo]}\n")
print("typos:", len(out))
