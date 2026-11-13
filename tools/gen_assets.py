#!/usr/bin/env python3
"""Generates app/src/main/assets/{emoji.tsv,words_en.tsv} from Unicode/CLDR/frequency data.

usage: gen_assets.py <emoji-test.txt> <annotations.json> <annotations_derived.json> <en_50k.txt> <assets_dir> [reference_words]

reference_words (e.g. /usr/share/dict/words) is a list of genuine English words; rare corpus words that
are neither in it nor close to a common word are kept, and likely misspellings are removed.
"""
import json, re, sys, os

emoji_test, ann, ann_derived, words, out_dir = sys.argv[1:6]
reference_path = sys.argv[6] if len(sys.argv) > 6 else "/usr/share/dict/words"

GROUPS = {
    "Smileys & Emotion": "smileys", "People & Body": "people", "Animals & Nature": "animals",
    "Food & Drink": "food", "Travel & Places": "travel", "Activities": "activities",
    "Objects": "objects", "Symbols": "symbols", "Flags": "flags",
}

def load_ann(path, key):
    data = json.load(open(path, encoding="utf-8"))[key]["annotations"]
    return {k.replace("️", ""): v.get("default", []) for k, v in data.items()}

keywords = load_ann(ann, "annotations")
keywords.update({k: v for k, v in load_ann(ann_derived, "annotationsDerived").items() if k not in keywords})

# ---- emoji ----
line_re = re.compile(r"^([0-9A-F ]+?)\s*;\s*fully-qualified\s*#\s*(\S+)\s+E[\d.]+\s+(.+)$")
group = None
bases = []          # [group, emoji, name, variants]
by_name = {}
for line in open(emoji_test, encoding="utf-8"):
    line = line.rstrip("\n")
    if line.startswith("# group:"):
        group = GROUPS.get(line.split(":", 1)[1].strip())
        continue
    if group is None:
        continue
    m = line_re.match(line)
    if not m:
        continue
    emo, name = m.group(2), m.group(3).strip()
    if "skin tone" in name and ":" in name:
        base = by_name.get(name.split(":", 1)[0].strip())
        if base is not None:
            base[3].append(emo)
        continue
    entry = [group, emo, name, []]
    bases.append(entry)
    by_name[name] = entry

with open(os.path.join(out_dir, "emoji.tsv"), "w", encoding="utf-8") as f:
    for g, emo, name, variants in bases:
        kw = [k for k in keywords.get(emo.replace("️", ""), []) if k.lower() != name.lower()]
        f.write("\t".join([g, emo, name, ",".join(kw).replace("\t", " "), " ".join(variants)]) + "\n")
print("emoji:", len(bases), "with variants:", sum(1 for b in bases if b[3]))

# ---- words ----
CONTRACTIONS = {
    "dont": "don't", "im": "i'm", "cant": "can't", "isnt": "isn't", "doesnt": "doesn't",
    "didnt": "didn't", "youre": "you're", "theyre": "they're", "ive": "i've", "thats": "that's",
    "whats": "what's", "wasnt": "wasn't", "werent": "weren't", "couldnt": "couldn't",
    "wouldnt": "wouldn't", "shouldnt": "shouldn't", "havent": "haven't", "hasnt": "hasn't",
    "arent": "aren't", "youll": "you'll", "youve": "you've", "theyll": "they'll", "weve": "we've",
    "theyve": "they've", "aint": "ain't", "hes": "he's", "shes": "she's", "theres": "there's",
    "heres": "here's", "wheres": "where's", "whos": "who's", "hows": "how's", "itll": "it'll",
    "thatll": "that'll", "mustnt": "mustn't", "neednt": "needn't", "wouldve": "would've",
    "couldve": "could've", "shouldve": "should've", "yall": "y'all", "lets": None,
}
# Subtitle corpora contain lots of two-letter noise ("ot", "fo"); keep only real ones.
TWO_LETTER = set("""am an as at be by do go he hi if in is it me my no of oh ok on or so to up us we ya yo ah aw eh uh
um hm ha mm ex ox ma pa id tv dj pm mr ms dr st vs pc ai ad os oz ok ye lo yay bc bf gf hr km kg cm mb gb ur u2 xo
ep ft lb op pr qa uk eu un ml mg mp""".split())
seen, out = set(), []
for line in open(words, encoding="utf-8"):
    parts = line.split()
    if len(parts) != 2 or not parts[0].isalpha() or not parts[0].isascii():
        continue
    w, freq = parts[0].lower(), int(parts[1])
    if len(w) == 1 and w not in ("a", "i"):
        continue
    w = CONTRACTIONS.get(w, w) or w
    if len(w) == 2 and w not in TWO_LETTER:
        continue
    if w in seen:
        continue
    seen.add(w)
    out.append((w, freq))
# Subtitle corpora contain common misspellings ("realy", "untill"). Drop rare words that are one
# edit away from a far more frequent word, so autocorrect can fix them.
def deletes(w):
    return {w[:i] + w[i + 1:] for i in range(len(w))}

freq_of = dict(out)
by_delete = {}
for w, _ in out:
    for d in deletes(w) | {w}:
        by_delete.setdefault(d, []).append(w)
reference = {l.strip().lower() for l in open(reference_path, encoding="utf-8", errors="ignore")} if os.path.exists(reference_path) else set()

def is_real(w):
    """In the reference list itself or via a simple inflection (stared -> stare, tiles -> tile)."""
    if not reference:
        return False
    cands = {w}
    for suf, rep in (("ies", "y"), ("ied", "y"), ("es", ""), ("s", ""), ("ed", ""), ("ed", "e"), ("d", ""),
                     ("ing", ""), ("ing", "e"), ("er", ""), ("est", ""), ("ly", ""), ("'s", "")):
        if w.endswith(suf) and len(w) - len(suf) >= (4 if suf == "ly" else 3):
            stem = w[: -len(suf)] + rep
            cands.add(stem)
            if len(stem) > 3 and stem[-1] == stem[-2]:
                cands.add(stem[:-1])  # stopped -> stop
    return any(c in reference for c in cands)

KNOWN_MISSPELLINGS = {"untill", "alot", "thier", "recieve", "wierd", "beleive", "definately", "seperate",
                      "occured", "accomodate", "goverment", "tommorow", "tomorow", "becuase", "freind", "pleas", "happend", "tonite",
                      "infact", "aswell", "eachother", "incase", "atleast", "thankyou", "noone", "everytime", "alot"}
typos = set()
for w, fr in out:
    if w in KNOWN_MISSPELLINGS:
        typos.add(w)
        continue
    # Typos are rare in the corpus (<1000 uses); slang like "intro"/"homie" is more common and is kept.
    if fr >= 1000 or len(w) < 4 or "'" in w or is_real(w):
        continue
    near = set()
    for d in deletes(w) | {w}:
        near.update(by_delete.get(d, ()))
    if any(o != w and freq_of[o] >= 60 * fr for o in near):
        typos.add(w)
out = [(w, fr) for w, fr in out if w not in typos]
print("dropped likely typos:", len(typos), sorted(typos, key=lambda t: -freq_of[t])[:25])

with open(os.path.join(out_dir, "words_en.tsv"), "w", encoding="utf-8") as f:
    for w, freq in out:
        f.write(f"{w}\t{freq}\n")
print("words:", len(out))
