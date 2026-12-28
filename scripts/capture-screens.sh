#!/usr/bin/env bash
# Takes pictures of the real keyboard and settings on a disposable emulator, to compare with the approved drawings.
# Made-up text only. Usage: capture-screens.sh <output folder>. The apps must be installed already.
set -euo pipefail
: "${ANDROID_SERIAL:=emulator-5554}"
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]] || { echo 'Refusing non-emulator serial'; exit 1; }
out="${1:?output folder}"
mkdir -p "$out"
sh() { adb -s "$ANDROID_SERIAL" shell "$@" </dev/null; }
shot() { sleep "${2:-0.7}"; adb -s "$ANDROID_SERIAL" exec-out screencap -p </dev/null > "$out/$1.png"; echo "$1"; }
app=com.goreecloud.keyboard
ime=$app/.KeyboardService
page() { sh am start -W -f 0x24000000 -n "$app/.MainActivity" --es page "$1" >/dev/null; }

# Middle of a labelled control, read from the accessibility tree of all windows.
tree="$(mktemp)"; trap 'rm -f "$tree"' EXIT
look() { sh uiautomator dump --windows /sdcard/kb.xml >/dev/null 2>&1 || true; sh cat /sdcard/kb.xml | tr '>' '\n' > "$tree"; }
place() {
    { grep -iF "content-desc=\"$1\"" "$tree" || true; } | head -1 |
        sed -nE 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/p' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'
}
centre() { look; place "$1"; }
declare -A at
learn() { local k; look; for k in "$@"; do at[$k]="$(place "$k")"; [[ -n "${at[$k]}" ]] || { echo "Missing: $k" >&2; exit 1; }; done; }
tap() { sh input tap ${at[$1]}; sleep 0.15; }
# A swipe through the letters of a word. With a second argument, a picture is taken before the finger lifts.
swipe() {
    local word=$1 i j x y px py script
    read -r px py <<< "${at[${word:0:1}]}"
    script="input motionevent DOWN $px $py;"
    for ((i = 1; i < ${#word}; i++)); do
        read -r x y <<< "${at[${word:$i:1}]}"
        for j in 1 2 3 4; do script+="input motionevent MOVE $((px + (x - px) * j / 4)) $((py + (y - py) * j / 4));"; done
        px=$x; py=$y
    done
    sh "$script"
    [[ -n "${2:-}" ]] && shot "$2" 0.1
    sh input motionevent UP "$px" "$py"
}

sh settings put secure show_ime_with_hard_keyboard 1
sh ime enable "$ime" >/dev/null
sh ime set "$ime" >/dev/null
for look in light dark; do
    sh cmd uimode night "$([[ $look == dark ]] && echo yes || echo no)" >/dev/null
    page typing; sleep 2
    sh input swipe 540 1600 540 500 300; sleep 1
    # The practice box is the last thing on the page.
    read -r x y <<< "$(centre 'Type a sample')"; sh input tap "$x" "$y"; sleep 2
    shot "$look-01-keyboard"
    learn e h t n d i r s o l k y b a w g m Delete Space Emoji "Saved items"
    swipe dinner "$look-02-swiping"; shot "$look-03-swiped" 0.8
    swipe tonight 2>/dev/null || true
    tap t; tap e; tap h; shot "$look-04-suggestions"; tap Space; shot "$look-05-fixed"
    read -r x y <<< "${at[e]}"; sh "input motionevent DOWN $x $y"; shot "$look-06-held" 0.7; sh input motionevent UP "$x" "$y"
    tap Space
    tap Emoji; shot "$look-07-emoji" 1.5
    at[find]="$(centre 'Search emoji')"; [[ -n "${at[find]}" ]] && { tap find; sleep 1; learn c a k e; tap c; tap a; tap k; tap e; shot "$look-08-emoji-search"; }
    sh input keyevent KEYCODE_BACK; sleep 1
    for name in home look words my_words topics packs lookup saved privacy ai labs support; do page "$name"; shot "$look-page-$name" 1.2; done
done
sh cmd uimode night no >/dev/null
sh pm clear "$app" >/dev/null
sh am start -W -n "$app/.MainActivity" >/dev/null; shot setup-1 2.5
