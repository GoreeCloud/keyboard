#!/usr/bin/env python3
"""Build the next-word list from Tatoeba's English sentences.

Input: eng_sentences.tsv.bz2, Tatoeba's weekly export of English sentences (CC BY 2.0 FR, https://tatoeba.org).
The file is checked against a pinned SHA-256 before it is read. Only counts of neighbouring words are kept, no sentence.
Usage: build_next_words.py <eng_sentences.tsv.bz2> <lexicon.tsv> <output.tsv> [<folder for held-out samples>]

Each line is a context of one or two words, a tab, and words in order. "^" stands for the start of a sentence, and "_" joins a phrase.

Every twentieth sentence is kept apart, never counted, and used to measure the list.
"""
import bz2
import hashlib
import re
import sys
from collections import Counter, defaultdict

SOURCE_SHA256 = "97eeb4cdb9ea60c4c90501fbf50b39896e2effa99bf44690da876e5b74f83ebf"
SHOWN = 3
# After one word, more followers are kept in order. They are not shown: they rank what a finger or a few letters could mean.
RANKED = 24
LEAST_RANKED = 12
# A phrase is offered only when all its words together are this likely, and each further word is likely by itself.
PHRASE_WHOLE = 0.1
PHRASE_NEXT = 0.2
START = "^"
LEAST_PAIR = 8
LEAST_TRIPLE = 9
WORD = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)*")
BREAK = re.compile(r"[^A-Za-z' ]+")
# Names of days and months, and the few other capitals that people really expect next.
CAPITALS = set("I I'm I'll I've I'd Monday Tuesday Wednesday Thursday Friday Saturday Sunday January February March April May June "
               "July August September October November December Christmas Thanksgiving Easter Halloween".split())
# Never offered out of the blue: violence, death, sex, drugs, insults and crude words. They can still be typed and swiped.
NEVER = set("""abuse abused abusive abortion alcohol alcoholic ass asshole assault attack attacked bastard beat beaten bitch bleed bleeding blood bomb
 burn burned butt cancer cocaine corpse crap cruel cry crying damn damned dead death deaths depressed devil die died dies drown drowned
 drug drugs drunk dumb dying evil execute executed fart fat fool foolish fuck fucking gay gun guns hang hanged hate hated hates hell heroin hit hurt
 hurting idiot idiots insane jail jerk kidnap kidnapped kill killed killer killing kills knife lesbian liar liars lonely loser lynch mad marijuana miserable
 molest murder murdered murderer naked nazi nude pee penis piss pissed poison poisoned poop porn pregnant prison prostitute punch rape raped
 rapist sex sexual sexually sexy shit shoot shooting shot sick slap slave slaves slut stab stabbed stole stolen steal strangle stupid suffer suffering suicidal
 suicide terrorist terrorists threaten threatened torture trash ugly vagina victim violence violent vomit war weapon weapons weird whore worthless wound
 wounded""".split())


# What follows a group of people is an opinion, so nothing is offered after these words.
GROUPS = set("""women woman's men man's girls boys wives husbands blacks whites jews jewish muslims muslim christians christian catholics catholic
 hindus atheists gays lesbians immigrants immigrant refugees foreigners foreigner natives indians africans asians arabs arab americans mexicans chinese
 japanese russians russian germans german french british english italians italian jew hispanics latinos liberals conservatives democrats republicans
 feminists disabled blind deaf elderly blondes blonde""".split())
# Everyday messages, chosen by GoreeCloud, where the source is more like a school book.
OURS = {"happy": "birthday to holidays", "good": "morning night luck", "good morning": "everyone to how", "see you": "soon tomorrow later",
        "have a": "good great nice", "a great": "day time weekend", "a good": "day time idea",
        "love": "you it to", "love you": "too so and", "on my": "way phone own", "let me": "know see check", "thank you": "so for very",
        "thanks": "for so again", "sounds": "good great like", "sounds good": "to thanks see", "good night": "love sleep everyone", "can't wait": "to for until",
        "miss you": "too so guys", "happy new": "year"}


def read_lexicon(path):
    words = {}
    with open(path, encoding="utf-8") as lines:
        for line in lines:
            if not line.startswith("#"):
                word = line.split("\t")[0]
                words[word.lower()] = word
    return words


def sentences(raw):
    """Runs of plain words. Names become a gap, so that the same sentence about other people counts once."""
    texts = [line.split("\t")[2].replace("\u2019", "'") for line in bz2.decompress(raw).decode("utf-8").splitlines() if line.count("\t") == 2]
    inside, lower = Counter(), Counter()
    for text in texts:
        for index, word in enumerate(WORD.findall(text)):
            if index and word[0].isupper():
                inside[word.lower()] += 1
            elif index:
                lower[word] += 1
    names = {word for word, count in inside.items() if count > lower[word]} - {word.lower() for word in CAPITALS}
    seen = set()
    for text in texts:
        runs = []
        for part in BREAK.split(text):
            run = []
            for token in part.split():
                token = token.strip("'")
                lowered = token.lower()
                if WORD.fullmatch(token) and lowered not in names:
                    run.append(lowered)
                else:
                    runs.append(run)
                    run = []
            runs.append(run)
        key = "|".join(" ".join(run) for run in runs if run)
        if key and key not in seen:
            seen.add(key)
            yield int(hashlib.sha256(key.encode()).hexdigest()[:8], 16) % 20 == 0, [run for run in runs if len(run) > 1], runs[0][0] if runs[0] else "", text


def best(counts, least, allowed, most=SHOWN):
    good = [(word, count) for word, count in counts.items() if count >= least and word in allowed and word not in NEVER]
    return [word for word, _ in sorted(good, key=lambda item: (-item[1], item[0]))[:most]]


def build(raw, lexicon):
    if hashlib.sha256(raw).hexdigest() != SOURCE_SHA256:
        raise SystemExit("The source file does not match the pinned checksum.")
    pairs, triples, apart, used, starts, texts = defaultdict(Counter), defaultdict(Counter), [], 0, Counter(), []
    for held, runs, first, text in sentences(raw):
        if held:
            apart += runs
            texts.append(text)
            continue
        used += 1
        starts[first] += bool(first)
        for run in runs:
            for index in range(1, len(run)):
                pairs[run[index - 1]][run[index]] += 1
                if index > 1:
                    triples[run[index - 2] + " " + run[index - 1]][run[index]] += 1
    allowed = {word: shown for word, shown in lexicon.items() if shown[0].islower() or shown in CAPITALS}
    for word in CAPITALS:
        allowed[word.lower()] = word
    table = {}
    for context, counts in pairs.items():
        words = best(counts, LEAST_PAIR, allowed)
        words += [word for word in best(counts, LEAST_RANKED, allowed, RANKED) if word not in words]
        if words and context not in GROUPS and (context in lexicon or context in allowed):
            table[context] = words
    for context, counts in triples.items():
        words = best(counts, LEAST_TRIPLE, allowed)
        last = context.split(" ")[1]
        if GROUPS & set(context.split(" ")):
            continue
        # The longer context is worth its place only when it says something else than the last word alone.
        if words and words != table.get(last, [])[:SHOWN] and all(part in allowed or part in lexicon for part in context.split(" ")):
            table[context] = (words + [word for word in table.get(last, []) if word not in words])[:SHOWN]
    table.update({context: words.split() for context, words in OURS.items()})
    table[START] = best(starts, LEAST_PAIR, allowed)

    def phrase(context):
        """The most likely words after [context], as long as each one is likely enough. None when only one word is sure."""
        before = context.split(" ")
        counts = triples[context] if len(before) == 2 else pairs[context]
        total, found = sum(counts.values()), []
        whole = 1.0
        while len(found) < 3 and total >= 25:
            word, count = counts.most_common(1)[0]
            whole *= count / total
            if whole < PHRASE_WHOLE or found and count / total < PHRASE_NEXT or word not in allowed or word in NEVER:
                break
            found.append(word)
            before = (before + [word])[-2:]
            counts = triples.get(" ".join(before), Counter())
            total = sum(counts.values())
        # A phrase that stops in the middle ("as soon as the") is no help.
        while found and found[-1] in {"a", "an", "the", "of", "to", "and", "in", "that", "my", "your", "his", "her", "i", "is", "be", "for", "with", "at", "on", "as"}:
            found.pop()
        return "_".join(found) if len(found) > 1 else None

    phrases = {}
    for context, words in table.items():
        if context == START or context in OURS or GROUPS & set(context.split(" ")):
            continue
        ahead = phrase(context)
        if ahead:
            # It takes the third place, so that the two most likely single words stay.
            phrases[context] = words[:SHOWN - 1] + [ahead] + words[SHOWN - 1:]
    table.update(phrases)
    return table, allowed, apart, used, texts


def look(table, before, last):
    return table.get(before + " " + last) if before and before + " " + last in table else table.get(last, [])


if __name__ == "__main__":
    if len(sys.argv) not in (4, 5):
        raise SystemExit(__doc__)
    with open(sys.argv[1], "rb") as source:
        table, shown, apart, used, texts = build(source.read(), read_lexicon(sys.argv[2]))
    head = ["# Words that often follow one or two others in US English, most common first.",
            "# Counted from Tatoeba's English sentences, https://tatoeba.org, by its contributors. CC BY 2.0 FR.",
            "# Changed by GoreeCloud: only word counts are kept; names, rare words and unwelcome words are left out. See scripts/build_next_words.py.",
            f"# Source SHA-256: {SOURCE_SHA256}"]
    rows = [f"{context}\t{' '.join('_'.join(shown.get(part, part) for part in word.split('_')) for word in words)}" for context, words in table.items()]
    with open(sys.argv[3], "w", encoding="utf-8", newline="\n") as target:
        target.write("\n".join(head + sorted(rows, key=lambda row: row.split("\t")[0].encode())) + "\n")
    places = offered = first = hit = ahead = right = 0
    for run in apart:
        for index in range(1, len(run)):
            words = look(table, run[index - 2] if index > 1 else "", run[index - 1])[:SHOWN]
            for word in words:
                if "_" in word:
                    parts = word.split("_")
                    ahead += 1
                    right += run[index:index + len(parts)] == parts
            places += 1
            offered += bool(words)
            first += words[:1] == [run[index]]
            hit += run[index] in words
    print(f"sentences counted {used}, contexts {len(table)}, places measured {places}, offered {offered / places:.1%}, "
          f"first {first / places:.1%}, among three {hit / places:.1%}, phrases offered {ahead / places:.1%}, whole phrase right {right / max(ahead, 1):.1%}")
    if len(sys.argv) == 5:
        # Samples for tuning on this machine. They are not part of the repository.
        step = max(1, len(apart) // 6000)
        with open(sys.argv[4] + "/places.tsv", "w", encoding="utf-8") as out:
            for run in apart[::step]:
                index = 1 + len(run) * 7 % (len(run) - 1) if len(run) > 2 else 1
                out.write(" ".join(run[max(0, index - 2):index]) + "\t" + run[index] + "\n")
        with open(sys.argv[4] + "/sentences.txt", "w", encoding="utf-8") as out:
            out.write("\n".join(texts) + "\n")
