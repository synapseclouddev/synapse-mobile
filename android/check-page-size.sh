#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
tools="$(echo "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to an NDK r27 or newer}"/toolchains/llvm/prebuilt/*/bin)"
found=0

for library in "$root"/android/{app,linux}/src/{main,full}/jniLibs/*/*.so; do
  [ -f "$library" ] || continue
  found=$((found + 1))

  "$tools/llvm-readelf" -Wl "$library" | python3 -I -c '
import sys

PAGE = 0x4000
rows = [line.split() for line in sys.stdin]
loads = [(int(row[2], 16), int(row[5], 16), int(row[-1], 16)) for row in rows if row and row[0] == "LOAD"]
relro = [int(row[2], 16) + int(row[5], 16) for row in rows if row and row[0] == "GNU_RELRO"]
ends = {address + size for address, size, _ in loads}

if not loads or any(align < PAGE for _, _, align in loads):
    sys.exit("a segment is not aligned to 16 KB")

if any(end % PAGE and end not in ends for end in relro):
    sys.exit("writable data shares a 16 KB page with the read-only relocations")
'

  echo "16 KB pages: ${library#"$root"/}"
done

[ "$found" -gt 0 ] || { echo "no native library was built" >&2; exit 1; }
