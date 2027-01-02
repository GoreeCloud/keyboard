"""Fail closed on unexpected or unparseable APK permissions."""
import re
import sys
from pathlib import Path

# The founder allowed optional internet access on January 2, 2027. Nothing else is allowed.
ALLOWED = {"com.goreecloud.keyboard.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", "android.permission.INTERNET"}


def verify(text: str) -> int:
    if "package: com.goreecloud.keyboard" not in text.splitlines():
        raise ValueError("unexpected APK or missing permissions dump")
    permissions = []
    for line in text.splitlines():
        line = line.strip()
        if not line.startswith("uses-permission"):
            continue
        match = re.match(r"^uses-permission(?:-sdk-\d+)?: name='([^']+)'(?:\s.*)?$", line)
        if not match:
            raise ValueError(f"unparseable permission record: {line}")
        permissions.append(match.group(1))
    unexpected = sorted(set(permissions) - ALLOWED)
    if unexpected:
        raise ValueError(f"unexpected requested permissions: {unexpected}")
    return len(permissions)


if __name__ == "__main__":
    try:
        count = verify(Path(sys.argv[1]).read_text(encoding="utf-8"))
    except (ValueError, IndexError, OSError) as exc:
        raise SystemExit(f"permission boundary failed: {exc}")
    print(f"permission boundary passed ({count} requested permissions)")
