#!/usr/bin/env python3
"""Build the bundled emoji list from Unicode's emoji-test.txt and CLDR's English search words.

Both inputs are under the Unicode License v3 and are checked against pinned SHA-256 values.
Usage: build_emoji_list.py <emoji-test.txt> <annotations.json> <output.tsv>
"""
import hashlib
import json
import re
import sys

TEST_SHA256 = "d876ee249aa28eaa76cfa6dfaa702847a8d13b062aa488d465d0395ee8137ed9"
WORDS_SHA256 = "2405d3f2e4c5812a4faf93d965630246269e0177ce907d863c7d6bb197e957c1"
LINE = re.compile(r"^([0-9A-F ]+?)\s*; fully-qualified\s*# (\S+) E(\d+\.\d+) (.+)$")
SHORT = {"Smileys & Emotion": "Smileys", "People & Body": "People", "Animals & Nature": "Nature",
         "Food & Drink": "Food", "Travel & Places": "Travel"}


def read(path, expected):
    with open(path, "rb") as source:
        raw = source.read()
    if hashlib.sha256(raw).hexdigest() != expected:
        raise SystemExit(f"{path} does not match the pinned checksum.")
    return raw.decode("utf-8")


def main(test_path, words_path, out_path):
    words = json.loads(read(words_path, WORDS_SHA256))["annotations"]["annotations"]
    lines = ["# Emoji by group: emoji<TAB>search words. Lines starting with @ name a group.",
             "# Source: Unicode emoji-test 15.1 and CLDR 46 English annotations. Copyright (c) Unicode, Inc.",
             "# Unicode License v3: https://www.unicode.org/license.txt. Built by scripts/build_emoji_list.py."]
    count = 0
    for line in read(test_path, TEST_SHA256).splitlines():
        if line.startswith("# group: "):
            group = line[9:]
            if group != "Component":
                lines.append("@" + SHORT.get(group, group))
            continue
        found = LINE.match(line)
        if not found or "skin tone" in found[4]:
            continue
        emoji, name = found[2], found[4]
        # CLDR leaves out the variation selector.
        entry = words.get(emoji) or words.get(emoji.replace("\ufe0f", "")) or {}
        terms = []
        for term in " ".join([name] + entry.get("default", [])).lower().replace(":", " ").replace(",", " ").split():
            if term not in terms:
                terms.append(term)
        lines.append(emoji + "\t" + " ".join(terms))
        count += 1
    with open(out_path, "w", encoding="utf-8", newline="\n") as target:
        target.write("\n".join(lines) + "\n")
    print(count, "emoji")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    main(*sys.argv[1:])
