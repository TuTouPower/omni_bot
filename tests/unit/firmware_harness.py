"""Shared source staging for the host harnesses that compile the real sketch.

Arduino resolves `#include "..."` against the whole sketch directory. The host
harnesses instead compile a single translation unit from a temporary directory,
so every local header the sketch pulls in must be copied next to it. Deriving
that list from `hid_bridge.ino` keeps both harnesses in sync: a new local include
is staged automatically, and a reference to a header that does not exist fails
here with its name instead of surfacing as a wall of undefined symbols.

`secrets.h` is generated per harness (random token, empty Wi-Fi credentials) and
is never copied from the firmware directory; includes that resolve outside the
sketch directory are stubbed by each harness with its own `-I` headers.
"""

import re
import shutil
from pathlib import Path

FIRMWARE_DIR = Path(__file__).resolve().parents[2] / "src" / "firmware" / "hid_bridge"

_INCLUDE_RE = re.compile(r'^\s*#\s*include\s+"([^"]+)"', re.MULTILINE)
_GENERATED = frozenset({"secrets.h"})


def _local_include_closure(sketch: str) -> set[str]:
    """Every header the sketch includes from its own directory, transitively."""
    pending = [sketch]
    found: set[str] = set()
    while pending:
        current = FIRMWARE_DIR / pending.pop()
        if not current.is_file():
            continue
        for name in _INCLUDE_RE.findall(current.read_text(encoding="utf-8")):
            if name in found or name in _GENERATED or not (FIRMWARE_DIR / name).is_file():
                continue
            found.add(name)
            pending.append(name)
    return found


def copy_firmware_sketch(destination: Path, sketch: str = "hid_bridge.ino") -> None:
    """Copy the sketch plus every local header it includes into `destination`."""
    assert (FIRMWARE_DIR / sketch).is_file(), f"missing sketch {FIRMWARE_DIR / sketch}"
    for name in (sketch, *_local_include_closure(sketch)):
        shutil.copyfile(FIRMWARE_DIR / name, destination / name)
