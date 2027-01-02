#!/usr/bin/env python3
"""Build the lists that are on from the start: hyphenated words, well-known names and the GoreeCloud Dictionary.

Usage: build_known_names.py <entities.tsv> <output .tsv.gz>

Sources:
- entities.tsv: English labels from Wikidata (CC0 1.0), `kind<TAB>label<TAB>number of Wikipedias with a page about it`. Kinds are
  team, league, artist, game, film, show, person, brand, book, character, holiday, school and song.
  Wikidata changes every day, so the result itself is kept in the repository.
- scripts/words/hyphenated.txt, scripts/words/misspellings.txt and scripts/words/goreecloud.txt: written for this project. Only public names and terms may stand there.

The result is the same for the same sources.
"""
import gzip
import hashlib
import io
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from build_word_packs import CRUDE, ENGLISH, base, blocked, slips

ALLOWED = re.compile(r"[^\W_][^\W_]*(?:[ '&.!:-]+[^\W_]+)*[.!]?")
MOST = {"team": 4000, "league": 300, "artist": 6000, "game": 3000, "film": 4000, "show": 2500, "person": 5000, "brand": 1500, "book": 1200,
        "character": 900, "holiday": 200, "school": 900, "song": 800}
MAX_WORDS = 9_000


def lines(path: Path) -> list:
    return [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip() and not line.startswith("#")]


# Names that nobody wants to see by surprise, or that are an insult.
UNWANTED = {"ted kaczynski", "harvey weinstein", "putin khuylo!", "naked news", "sheboygan redskins", "bill cosby", "the cosby show"}


def crude(text: str) -> bool:
    return text.lower() in UNWANTED or bool(CRUDE.search(text)) or any(blocked(word) for word in re.split(r"[^\w']+", text) if word)


def names(path: Path, known: set, risky: set) -> tuple:
    best, per_kind = {}, {}
    rows = []
    for line in path.read_text(encoding="utf-8").splitlines():
        parts = line.split("\t")
        if len(parts) == 3 and parts[2].isdigit():
            rows.append((parts[0], re.sub(r"\s*\([^)]*\)$", "", parts[1]).replace("’", "'").replace("–", "-").strip(), int(parts[2])))
    rows.sort(key=lambda row: (-row[2], row[1]))
    phrases, words = {}, {}
    for kind, label, pages in rows:
        if kind not in MOST or not 2 <= len(label) <= 48 or not ALLOWED.fullmatch(label) or crude(label) or not any(c.isupper() or c.isdigit() for c in label):
            continue
        if re.search(r"\b(?:List|Season|season|Category)\b", label) or label.count(" ") > 6:
            continue
        if per_kind.get(kind, 0) >= MOST[kind]:
            continue
        per_kind[kind] = per_kind.get(kind, 0) + 1
        if " " in label:
            phrases.setdefault(label.lower(), (label, min(255, 30 + pages)))
        # A name that is also an everyday word stays that word. One that looks like a slip for a common word is left out.
        for word in re.split(r"[\s&.!:]+", label):
            key = word.lower()
            if not ENGLISH.fullmatch(word) or not 3 <= len(word) <= 24 or not word[0].isupper() or len(word) > 5 and word.isupper():
                continue
            if key in known or key.removesuffix("'s") in known or len(key) <= 4 and key in risky:
                continue
            words.setdefault(key, (word, min(74, 50 + pages // 3)))
    chosen = sorted(words.values(), key=lambda item: (-item[1], item[0].lower()))[:MAX_WORDS]
    return sorted(phrases.values(), key=lambda item: item[0].lower()), sorted(chosen, key=lambda item: item[0].lower()), per_kind


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    english = HERE.parent / "app/src/main/assets/lexicon/en_US.tsv"
    known = base(english)
    common = [line.split("\t")[0].lower() for line in english.read_text(encoding="utf-8").splitlines() if line and not line.startswith("#")][:1_500]
    phrases, words, counts = names(Path(sys.argv[1]), known, slips(common))
    out = ["# GoreeCloud Keyboard known names: kind, weight and text. Names from English labels in Wikidata, CC0 1.0. The rest was written for this project."]
    hyphenated = [word for line in lines(HERE / "words/hyphenated.txt") for word in line.split()]
    out += [f"h\t100\t{word}" for word in dict.fromkeys(hyphenated) if word.lower() not in known]
    slips_ = dict(pair.split(" ", 1) for line in lines(HERE / "words/misspellings.txt") for pair in line.split("|"))
    out += [f"m\t255\t{wrong} {right}" for wrong, right in slips_.items()]
    own = lines(HERE / "words/goreecloud.txt")
    out += [f"g\t{115 if ' ' not in word else 255}\t{word}" for word in dict.fromkeys(own)]
    out += [f"n\t{weight}\t{text}" for text, weight in phrases + words]
    buffer = io.BytesIO()
    with gzip.GzipFile(fileobj=buffer, mode="wb", mtime=0, compresslevel=9) as target:
        target.write(("\n".join(out) + "\n").encode("utf-8"))
    Path(sys.argv[2]).write_bytes(buffer.getvalue())
    print(len(hyphenated), "hyphenated,", len(own), "GoreeCloud,", len(phrases), "names of several words,", len(words), "single words", counts)
    print(len(buffer.getvalue()), hashlib.sha256(buffer.getvalue()).hexdigest())


if __name__ == "__main__":
    main()
