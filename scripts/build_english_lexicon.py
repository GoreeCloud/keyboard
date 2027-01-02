#!/usr/bin/env python3
"""Build the bundled US English word list from the Android Open Source Project's list.

Input: en_US_wordlist.combined.gz from platform/packages/inputmethods/LatinIME/dictionaries
(Apache License 2.0). The file is checked against a pinned SHA-256 before it is read.
Usage: build_english_lexicon.py <en_US_wordlist.combined.gz> <output.tsv>
"""
import gzip
import hashlib
import re
import sys

SOURCE_SHA256 = "0f78dd455b532be169a23f233227b811fabced4b5bd7fc9c40cc05839793bcbd"
# At least 100,000 words, not counting forms such as "Beth's".
LIMIT = 114_000
NAME_MARGIN = 40
WORD = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)*")
# Also left out by GoreeCloud, because the source does not mark them.
BLOCKED = {"bitch", "bitches", "dyke", "dykes", "rapes", "retard", "retarded", "retards"} | set(
    "boob boobs chink chinks chinky coon coons darkie darkies dicks fag fags faggot faggots faggoted gangbang gangbangs gangbanged "
    "gangbanger gangbangers gangbanging golliwog golliwogs gollywog gook gooks gyp gyps gypped gypping halfbreed homos honky honkies "
    "kafir kafirs lezzes masturbator masturbators mongoloid mongoloids mongolism mulattoes mulattos niggard niggardly paki pakis poof "
    "queers queerest raper rapers retardate retardates slutty spic spics squaw squaws threesome threesomes wetback wetbacks wog wogs".split())
LEFT_OUT = ("offensive", "australian", "babytalk")
# Everyday words that the 2014 source lacks or ranks too low. Chosen by GoreeCloud; the frequency is our estimate.
ADDED = {
    130: "app apps grandma grandpa yep nope",
    118: "emoji emojis covid grandkids takeout carpool uber y'all lol dropoff texted yall",
    105: "swiping swiped selfie selfies earbuds smartwatch chatbot crypto Bitcoin hashtag unsubscribe burrito burritos "
         "quesadilla sriracha Reddit Instagram TikTok WhatsApp Venmo Lyft DoorDash Instacart AirPods Roomba omg brb idk",
    90: "livestream unfriend vape vaping keto staycation meetup influencer deepfake telehealth sanitizer homelab "
        "GoreeCloud Goree",
    # Spoken and family words. Common enough to be offered, never so common that they push out an ordinary word.
    100: "haha hahaha hehe hmm huh yay aww oops whoa wow yum yummy yuck nah yup yikes ouch phew mommy momma mama daddy dada nana "
         "grammy gramps auntie hubby wifey kiddo kiddos bestie bro bros sis gonna wanna gotta kinda sorta dunno gimme lemme gotcha "
         "congrats goodnight sleepover playdate playdates preschool daycare homeschool toddler toddlers diaper diapers potty pacifier "
         "sippy onesie booboo cutie sweetie munchkin silly goofy snuggle snuggles cuddle cuddles",
    # Newer things. Names keep their capital.
    95: "pics pic selfies vids vid convo screenshot screenshots playlist playlists podcast podcasts hotspot login logout signup "
        "username passcode reboot rebooted texting unmute muted unread voicemail FaceTime iPad iPhone MacBook Android Chromebook "
        "Siri Alexa Roku Hulu Netflix YouTube Spotify Snapchat Pinterest Etsy PayPal Walgreens Walmart Costco Chipotle Starbucks "
        "GitHub Docker Linux Ubuntu Debian Proxmox WordPress Jellyfin smoothie smoothies latte frappe cappuccino espresso ramen "
        "sushi taco tacos nachos guac guacamole hummus avocado brunch leftovers popsicle popsicles cupcake cupcakes pilates cardio "
        "yoga treadmill minivan leggings hoodie hoodies",
    # Short forms. Known, so that they are left alone, but too rare to be written in place of another word.
    70: "hmmm ugh ooh meh pls plz thx ppl btw imo imho lmk ttyl tbh fyi asap cuz tho thru nvm omw smh ikr lmao rofl ofc tmrw prob "
        "probs def fam deets bday xoxo hbu wbu wyd gtg tldr fwiw iirc afaik aka eta diy faq hrs hr mins min secs sec vs misc approx "
        "dept apt ave blvd hwy pkwy pkg qty tbsp tsp lbs oz doc docs pdf url usb hdmi wifi fave faves legit cray bae yolo sus vibe vibes",
}
SHORT = {"a", "i", "am", "an", "as", "at", "ax", "be", "by", "do", "go", "ha", "he", "hi", "if", "in", "is", "it",
         "me", "my", "no", "of", "oh", "ok", "on", "or", "ox", "so", "to", "tv", "up", "us", "we", "uh", "um", "ma", "pa",
         "id", "pm", "ad", "ex", "ah", "eh", "yo"}


def build(raw: bytes) -> str:
    if hashlib.sha256(raw).hexdigest() != SOURCE_SHA256:
        raise SystemExit("The source file does not match the pinned checksum.")
    forms = {}
    for line in gzip.decompress(raw).decode("utf-8").splitlines():
        if not line.startswith(" word="):
            continue
        fields = dict(part.split("=", 1) for part in line.strip().split(",") if "=" in part)
        word, frequency = fields["word"], int(fields["f"])
        # Words the source marks as offensive carry that flag or frequency 0: a swipe must never surprise with one.
        if any(flag in fields.get("flags", "") for flag in LEFT_OUT) or frequency < 1 or len(word) > 24 or not WORD.fullmatch(word):
            continue
        key = word.lower()
        if len(key) <= 2 and key not in SHORT:
            continue
        if len(word) > 1 and word.isupper() and len(word) > 5:
            continue
        if key.removesuffix("'s") in BLOCKED:
            continue
        forms.setdefault(key, {})[word] = frequency
    best = {}
    for key, found in forms.items():
        word, frequency = max(found.items(), key=lambda item: (item[1], item[0]))
        # "march" and "March": write the ordinary word unless the name is far more common.
        if found.get(key, 0) and found[key] >= frequency - NAME_MARGIN:
            word = key
        best[key] = (word, frequency)
    for frequency, words in ADDED.items():
        for word in words.split():
            if word.lower() not in best or best[word.lower()][1] < frequency:
                best[word.lower()] = (word, frequency)
    chosen = sorted(best.values(), key=lambda item: (-item[1], item[0].lower()))[:LIMIT]
    head = ["# US English words with relative frequency (1-255), most common first.",
            "# Source: Android Open Source Project, LatinIME en_US_wordlist.combined version 54.",
            "# Copyright (c) 2008-2014, The Android Open Source Project. Licensed under the Apache License 2.0.",
            "# Changed by GoreeCloud: filtered, shortened and given newer everyday words by scripts/build_english_lexicon.py.",
            f"# Source SHA-256: {SOURCE_SHA256}"]
    return "\n".join(head + [f"{word}\t{frequency}" for word, frequency in chosen]) + "\n"


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    with open(sys.argv[1], "rb") as source:
        text = build(source.read())
    with open(sys.argv[2], "w", encoding="utf-8", newline="\n") as target:
        target.write(text)
    print(text.count("\n") - 5, "words,", len(text), "bytes")
