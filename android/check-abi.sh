#!/usr/bin/env bash
set -euo pipefail

expected="$1"
shift

for file in "$@"; do
  found="$(unzip -Z1 "$file" | sed -n 's|^lib/\([^/]*\)/.*|\1|p' | sort -u)"

  if [ "$found" != "$expected" ]; then
    echo "$file has libraries for: ${found:-nothing}" >&2
    exit 1
  fi

  echo "Only $expected: $file"
done
