#!/usr/bin/env python3
"""Build Keyboard's language model: how likely each word is after the two before it.

Usage: build_language_model.py <eng_sentences.tsv.bz2> <en_US.tsv> <output.bin> [<folder for held-out samples>]

Input: Tatoeba's weekly export of English sentences (CC BY 2.0 FR, https://tatoeba.org), checked against a pinned SHA-256, and
words/messages.txt, which GoreeCloud wrote. Only counts are kept, no sentence. Needs numpy.

The model mixes four views, from sure to general: the two words before, the one word before, the kinds of words before, and the word alone.
The kinds are learned from the company that words keep. Nobody named them, but they come out as verbs, pronouns, adjectives, family members,
places and so on. That lets the model judge words it has never seen together.

Every twentieth sentence is kept apart, never counted, and used to measure the model.
"""
import bz2
import hashlib
import math
import re
import struct
import sys
from collections import Counter
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_next_words import CAPITALS, GROUPS, NEVER, SOURCE_SHA256

START, GAP, NAME, UNKNOWN = "^", ".", "@", "?"
SIGNS = [START, GAP, NAME, UNKNOWN]
PIECE = re.compile(r"[A-Za-z]+(?:['-][A-Za-z]+)*|[^\sA-Za-z]+")
WORDS = 30_000
LEAST_WORD = 4
LEAST_PAIR = LEAST_TRIPLE = 2
KINDS = 64
DISCOUNT = .75
KIND_SHARE = .7
MESSAGE_WEIGHT = 150
SCALE = 16.0  # A probability p is stored as round(-16 * ln p), from 0 to 255.


def tokens(text, names):
    out = [START]
    for piece in PIECE.findall(text):
        if piece[0].isalpha():
            word = piece.lower()
            out.append(NAME if word in names else word)
        elif piece[0] in "'\"(":
            continue
        elif out[-1] != GAP:
            out.append(START if piece[0] in ".!?" else GAP)
    while len(out) > 1 and out[-1] in (START, GAP):
        out.pop()
    return out


def read(raw, messages):
    if hashlib.sha256(raw).hexdigest() != SOURCE_SHA256:
        raise SystemExit("The source file does not match the pinned checksum.")
    texts = [line.split("\t")[2].replace("\u2019", "'") for line in bz2.decompress(raw).decode("utf-8").splitlines() if line.count("\t") == 2]
    inside, lower = Counter(), Counter()
    for text in texts:
        for index, word in enumerate(re.findall(r"[A-Za-z]+(?:['-][A-Za-z]+)*", text)):
            if index:
                (inside if word[0].isupper() else lower)[word.lower()] += 1
    names = {word for word, count in inside.items() if count > lower[word]} - {word.lower() for word in CAPITALS}
    seen, used, apart = set(), [], []
    for text in texts:
        line = tokens(text, names)
        key = " ".join(line)
        if key in seen or len(line) < 2:
            continue
        seen.add(key)
        (apart if int(hashlib.sha256(key.encode()).hexdigest()[:8], 16) % 20 == 0 else used).append(line)
    ours = [tokens(line, set()) for line in messages.splitlines() if line and not line.startswith("#")]
    return used, apart, ours


def store(p):
    return np.clip(np.round(-SCALE * np.log(np.maximum(p, 1e-9))), 0, 255).astype(np.uint8)


def main():
    if len(sys.argv) not in (4, 5):
        raise SystemExit(__doc__)
    lexicon, rank = {}, {}
    for line in open(sys.argv[2], encoding="utf-8"):
        if line[0] != "#":
            word, frequency = line.rstrip("\n").split("\t")
            lexicon[word.lower()], rank[word.lower()] = word, int(frequency)
    here = Path(__file__).resolve().parent / "words"
    hyphens = {word.lower() for line in (here / "hyphenated.txt").read_text(encoding="utf-8").splitlines() if not line.startswith("#") for word in line.split()}
    used, apart, ours = read(open(sys.argv[1], "rb").read(), (here / "messages.txt").read_text(encoding="utf-8"))
    count = Counter(word for line in used for word in line)
    for line in ours:
        for word in line:
            count[word] += MESSAGE_WEIGHT
    good = [word for word, n in count.most_common() if word not in SIGNS and n >= LEAST_WORD and (word in lexicon or word in hyphens)]
    # Words for groups of people are always there, so that the keyboard knows where to stay silent.
    groups = sorted(GROUPS - set(good[:WORDS - len(SIGNS)]))
    words = SIGNS + good[:WORDS - len(SIGNS) - len(groups)]
    words += sorted(GROUPS - set(words))
    ids = {word: index for index, word in enumerate(words)}
    size = len(words)
    lines = used + [line for line in ours for _ in range(MESSAGE_WEIGHT)]
    flat = np.fromiter((ids.get(word, 3) for line in lines for word in line), dtype=np.int64)
    first = np.fromiter((index == 0 for line in lines for index in range(len(line))), dtype=bool)
    del lines, used
    pair, pairs = np.unique((flat[:-1] * size + flat[1:])[~first[1:]], return_counts=True)
    keep = ~first[2:] & ~first[1:-1]
    triple, triples = np.unique((flat[:-2] * size * size + flat[1:-1] * size + flat[2:])[keep], return_counts=True)
    alone = np.bincount(flat, minlength=size).astype(float)

    # The company that a word keeps: its most common neighbours on both sides, pressed into 64 numbers, then sorted into kinds.
    one, two, near = pair // size, pair % size, 800
    company = np.zeros((size, near * 2), np.float32)
    mask = two < near
    np.add.at(company, (one[mask], two[mask]), pairs[mask])
    mask = one < near
    np.add.at(company, (two[mask], near + one[mask]), pairs[mask])
    whole, rows, columns = company.sum(), company.sum(1, keepdims=True) + 1e-9, company.sum(0, keepdims=True) + 1
    company = np.maximum(0, np.log((company * whole + 1e-9) / (rows * columns) + 1e-9)) * np.minimum(1, company / 2)
    _, axes = np.linalg.eigh(company.T @ company)
    place = company @ axes[:, -64:]
    place /= np.linalg.norm(place, axis=1, keepdims=True) + 1e-6
    del company
    order = np.argsort(-alone, kind="stable")
    middle = place[[i for i in order if i > 3][:(KINDS - 4) * 6:6]].copy()
    weight = np.sqrt(alone)[:, None]
    for _ in range(25):
        kind = np.argmax(place @ middle.T, 1)
        for k in range(KINDS - 4):
            mask = kind == k
            if mask.any():
                centre = (place[mask] * weight[mask]).sum(0)
                middle[k] = centre / (np.linalg.norm(centre) + 1e-9)
    kind = kind + 4
    kind[:4] = range(4)
    for k in range(4, KINDS):
        print("kind", k, " ".join(words[i] for i in order if kind[i] == k)[:110] if k < 24 else "", end="\n" if k < 24 else "")
    in_kind = np.bincount(kind, weights=alone, minlength=KINDS)
    after_two = np.zeros((KINDS, KINDS))
    np.add.at(after_two, (kind[one], kind[two]), pairs)
    after_three = np.zeros((KINDS,) * 3)
    np.add.at(after_three, (kind[triple // (size * size)], kind[triple // size % size], kind[triple % size]), triples)
    after_two = (after_two + .5 * in_kind / in_kind.sum()) / (after_two.sum(1, keepdims=True) + .5)
    after_three = (after_three + 8 * after_two[None]) / (after_three.sum(2, keepdims=True) + 8)

    # How common a word is by itself, also for the many words that the sentences do not have: the bundled list's rank, brought to the same scale.
    common = alone[4:] >= 20
    ranks = np.array([rank.get(word, 40) for word in words[4:]], float)
    slope, cut = np.polyfit(ranks[common], np.log(alone[4:][common]), 1)
    every = sum(math.exp(slope * f + cut) for f in rank.values())
    single = .75 * alone / alone.sum()
    single[4:] += .25 * np.exp(slope * ranks + cut) / every
    single[:4] = 1e-9
    within = alone / np.maximum(in_kind[kind], 1)

    # Pairs and triples. What was seen only once is left to the more general views, and its share goes to them.
    total = np.bincount(one, weights=pairs, minlength=size)
    strong = (pairs >= LEAST_PAIR) & (one != 3) & (two > 3)
    p_one, p_two, p_n = one[strong], two[strong], pairs[strong]
    share = (p_n - DISCOUNT) / total[p_one]
    rest = 1 - np.bincount(p_one, weights=share, minlength=size)
    at = np.searchsorted(p_one, np.arange(size + 1))
    t_pair, t_word = triple // size, triple % size
    t_total_key, t_index = np.unique(t_pair, return_inverse=True)
    t_total = np.bincount(t_index, weights=triples)[t_index]
    strong = (triples >= LEAST_TRIPLE) & (t_word > 3) & (t_pair % size != 3)
    position = np.searchsorted(pair[(pairs >= LEAST_PAIR) & (one != 3) & (two > 3)], t_pair[strong])
    stored = pair[(pairs >= LEAST_PAIR) & (one != 3) & (two > 3)]
    valid = (position < len(stored))
    valid[valid] = stored[position[valid]] == t_pair[strong][valid]
    # A context that begins a sentence or follows a sign is a pair with a sign in second place, which the pair table leaves out. It is rare and skipped.
    t_w, t_s, t_p = t_word[strong][valid], ((triples - DISCOUNT) / t_total)[strong][valid], position[valid]
    how_many = np.bincount(t_p, minlength=len(stored))
    big = how_many > 255
    if big.any():
        keepers = np.ones(len(t_p), bool)
        for p in np.nonzero(big)[0]:
            rows = np.nonzero(t_p == p)[0]
            keepers[rows[np.argsort(-t_s[rows])[255:]]] = False
        t_w, t_s, t_p = t_w[keepers], t_s[keepers], t_p[keepers]
        how_many = np.bincount(t_p, minlength=len(stored))
    t_rest = 1 - np.bincount(t_p, weights=t_s, minlength=len(stored))
    flags = np.array([(word in NEVER) | (word in GROUPS) << 1 for word in words], np.uint8)
    shown = [lexicon.get(word, word) for word in words]
    for word in CAPITALS:
        if word.lower() in ids:
            shown[ids[word.lower()]] = word
    text = "\n".join(shown).encode("ascii")
    with open(sys.argv[3], "wb") as out:
        out.write(b"GCLM0001" + struct.pack(">8i", size, KINDS, len(stored), len(t_w), len(text), 0, 0, 0))
        out.write(struct.pack(">4f", slope, cut - math.log(every), KIND_SHARE, 0))
        out.write(text)
        for part in (flags, kind.astype(np.uint8), store(single), store(within), store(rest), store(after_three).reshape(-1)):
            out.write(part.tobytes())
        out.write(at.astype(">i4").tobytes())
        for part in (p_two.astype(">u2"), store(share), how_many.astype(np.uint8), store(t_rest), t_w.astype(">u2"), store(t_s)):
            out.write(part.tobytes())
    print(f"words {size}, pairs {len(stored)}, triples {len(t_w)}, bytes {Path(sys.argv[3]).stat().st_size}, slope {slope:.4f}")
    if len(sys.argv) == 5:
        step = max(1, len(apart) // 9000)
        with open(sys.argv[4] + "/lm_places.tsv", "w", encoding="utf-8") as out:
            for number, line in enumerate(apart[::step]):
                index = 1 + number * 7 % (len(line) - 1)
                if line[index] not in SIGNS and line[index] in lexicon | dict.fromkeys(hyphens):
                    # Signs become what a person would have typed, so that the app reads them the same way.
                    before = " ".join(line[max(0, index - 4):index]).replace(" .", ",").replace(" ^", ".").replace("@", "Tom")
                    before = before[1:].strip() if before.startswith("^") else before
                    out.write(before.lstrip(".,^ ") + "\t" + line[index] + "\n")


if __name__ == "__main__":
    main()
