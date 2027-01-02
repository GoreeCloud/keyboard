#!/usr/bin/env python3
"""Build the word packs that Keyboard can download.

Usage: build_word_packs.py <folder with sources> <output folder>

Sources:
- es.gz and fr.gz: es_wordlist.combined.gz and fr_wordlist.combined.gz from the Android Open Source Project,
  platform/packages/inputmethods/LatinIME/dictionaries, version 54 (Apache License 2.0), checked against pinned SHA-256 values.
- names.tsv, health.tsv, cooking.tsv, sports.tsv, places.tsv, technology.tsv: English labels from Wikidata (CC0 1.0), one per line
  with the number of Wikipedias that have a page about it. Wikidata changes every day, so the packs themselves are kept in the repository.

Words that the bundled English list already has are left out. The result is the same for the same sources.
"""
import gzip
import hashlib
import io
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_english_lexicon import BLOCKED

LANGUAGES = {"es": ("Spanish", "889ad52bce2933e2a30a0560b8d5a76f5334500e776a7db7c7cb3e9e79fc2652"), "fr": ("French", "cc917a0a81acab0ea12089c2fb06b5c6be98c75f23a7605bfdbbeb698abfd65e")}
SUBJECTS = ("names", "health", "cooking", "sports", "places", "technology")
LANGUAGE_WORDS = 30_000
SUBJECT_WORDS = 4_000
LETTERS = re.compile(r"[^\W\d_]+(?:'[^\W\d_]+)*")
ENGLISH = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)*")
# Parts of crude words. A pack must never bring one back that the main list leaves out.
CRUDE = re.compile(r"fuck|shit|cunt|nigg|fagg|slut|whore|bitch|bastard|dildo|porn|orgasm|masturb|ejacul|blowjob|erotic|nazi|hitler|rapist|incest|pedo|"
                   r"^(?:puta|putas|puto|putos|mierda|coño|joder|polla|pollas|maricon|maricón|maricones|verga|vergas|pendejo|pendejos|chinga|chingar|cabron|cabrón|cabrones|"
                   r"culo|culos|follar|zorra|zorras|merde|merdes|putain|pute|putes|salope|salopes|encule|enculé|enculer|connard|connards|connasse|bite|bites|couille|couilles|"
                   r"foutre|nique|niquer|chatte|chattes|nègre|nègres|negre|pédé|pede|pédés|bougnoule|bougnoules|youpin|sudaca|sudacas)$", re.I)


def blocked(word: str) -> bool:
    key = word.lower()
    return key.removesuffix("'s") in BLOCKED or bool(CRUDE.search(key))


def base(path: Path) -> set:
    return {line.split("\t")[0].lower() for line in path.read_text(encoding="utf-8").splitlines() if line and not line.startswith("#")}


def language(raw: bytes, pinned: str) -> list:
    if hashlib.sha256(raw).hexdigest() != pinned:
        raise SystemExit("A source file does not match its pinned checksum.")
    best = {}
    for line in gzip.decompress(raw).decode("utf-8").splitlines():
        if not line.startswith(" word="):
            continue
        fields = dict(part.split("=", 1) for part in line.strip().split(",") if "=" in part)
        word, frequency = fields["word"], int(fields["f"])
        if "offensive" in fields.get("flags", "") or frequency < 1 or not 1 < len(word) <= 24 or not LETTERS.fullmatch(word) or word.isupper() or blocked(word):
            continue
        key = word.lower()
        if key not in best or best[key][1] < frequency:
            best[key] = (word, frequency)
    # A little below English words of the same rank, so that English stays first where both fit.
    return sorted(((word, max(1, frequency - 15)) for word, frequency in best.values()), key=lambda item: (-item[1], item[0]))[:LANGUAGE_WORDS]


def slips(words: list) -> set:
    """Everything one slip away from a common short word. "Teh" is a drink, but far more often a mistyped "the"."""
    letters = "abcdefghijklmnopqrstuvwxyz"
    found = set()
    for word in words:
        if not word.isalpha() or len(word) > 5:
            continue
        for i in range(len(word) + 1):
            if i < len(word):
                found.add(word[:i] + word[i + 1:])
                found.update(word[:i] + c + word[i + 1:] for c in letters)
            if i < len(word) - 1:
                found.add(word[:i] + word[i + 1] + word[i] + word[i + 2:])
            found.update(word[:i] + c + word[i:] for c in letters)
    return found


def subject(path: Path, known: set, risky: set) -> list:
    found = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        label, _, pages = line.rpartition("\t")
        if not label or len(label) > 60:
            continue
        for word in re.split(r"[\s\-/(),.:&]+", label):
            if not ENGLISH.fullmatch(word) or not 3 <= len(word) <= 24 or len(word) > 5 and word.isupper() or blocked(word):
                continue
            key = word.lower()
            if key in known or key.removesuffix("'s") in known or len(key) <= 4 and key in risky:
                continue
            frequency = min(100, 45 + int(pages) // 3)
            if key not in found or found[key][1] < frequency:
                found[key] = (word, frequency)
    return sorted(found.values(), key=lambda item: (-item[1], item[0].lower()))[:SUBJECT_WORDS]


def write(path: Path, source: str, words: list) -> None:
    text = f"# GoreeCloud Keyboard word pack. {source}\n" + "".join(f"{word}\t{frequency}\n" for word, frequency in words)
    buffer = io.BytesIO()
    with gzip.GzipFile(fileobj=buffer, mode="wb", mtime=0, compresslevel=9) as out:
        out.write(text.encode("utf-8"))
    path.write_bytes(buffer.getvalue())
    print(path.name, len(words), len(buffer.getvalue()), hashlib.sha256(buffer.getvalue()).hexdigest())


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    sources, target = Path(sys.argv[1]), Path(sys.argv[2])
    target.mkdir(parents=True, exist_ok=True)
    english = Path(__file__).resolve().parent.parent / "app/src/main/assets/lexicon/en_US.tsv"
    known = base(english)
    common = [line.split("\t")[0].lower() for line in english.read_text(encoding="utf-8").splitlines() if line and not line.startswith("#")][:1_500]
    risky = slips(common)
    for code, (name, pinned) in LANGUAGES.items():
        write(target / f"{code}.tsv.gz", f"{name}, from the Android Open Source Project, Apache License 2.0. Shortened and filtered.", language((sources / f"{code}.gz").read_bytes(), pinned))
    for name in SUBJECTS:
        write(target / f"{name}.tsv.gz", "From English labels in Wikidata, CC0 1.0.", subject(sources / f"{name}.tsv", known, risky))


if __name__ == "__main__":
    main()
