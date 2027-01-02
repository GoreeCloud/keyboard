#!/usr/bin/env bash
set -euo pipefail
# Retry only an explicitly reported Maven repository rate limit, never a test/code failure.
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
    set +e
    ./gradlew --no-daemon --console=plain :app:assembleDebug :app:assembleDebugAndroidTest :qa-fixture:assembleDebug :qa-fixture:assembleDebugAndroidTest :qa-fixture:lintDebug :app:testDebugUnitTest :app:lintDebug 2>&1 | tee "$log"
    rc=${PIPESTATUS[0]}
    set -e
    if (( rc == 0 )); then exit 0; fi
    if (( attempt == 3 )) || ! grep -Eq 'Received status code 429 from server|HTTP (status )?429' "$log"; then
        exit "$rc"
    fi
    delay=$((attempt * 45))
    echo "Dependency server rate-limited the build; retry $((attempt+1))/3 in ${delay}s." >&2
    sleep "$delay"
done
