#!/usr/bin/env bash
set -euo pipefail
script="$(cd "$(dirname "$0")" && pwd)/ci-build.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
mkdir bin
# The test fixture substitutes a fake Gradle process and a no-wait sleep. Never uses network.
printf '#!/bin/sh\nexit 0\n' > bin/sleep
cat > gradlew <<'GRADLE'
#!/bin/sh
n=0
test ! -f count || n=$(cat count)
n=$((n+1))
printf '%s\n' "$n" > count
case "$CASE" in
  success) exit 0;;
  transient) if test "$n" -lt 2; then echo 'Received status code 429 from server'; exit 1; fi;;
  persistent) echo 'Received status code 429 from server'; exit 9;;
  compile) echo 'Compilation failed'; exit 7;;
esac
GRADLE
chmod +x gradlew bin/sleep
export PATH="$tmp/bin:$PATH"
run_case() {
    export CASE="$1"
    rm -f count
    local rc=0
    bash "$script" > result.log 2>&1 || rc=$?
    [[ "$rc" == "$2" && "$(cat count)" == "$3" ]] || { cat result.log; exit 1; }
    echo "PASS: $CASE"
}
run_case success 0 1
run_case transient 0 2
run_case persistent 9 3
run_case compile 7 1
