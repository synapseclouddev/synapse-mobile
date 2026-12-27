#!/usr/bin/env bash
set -euo pipefail

content="$(mktemp)"
trap 'rm -f "$content"' EXIT

for file in "$@"; do
  names="$(unzip -Z1 "$file")"

  if grep -iE "proot|licenses/|synapse_linux" <<< "$names"; then
    echo "$file contains files for shell commands" >&2
    exit 1
  fi

  unzip -p "$file" "*AndroidManifest.xml" "*.dex" | LC_ALL=C tr -d '\0' > "$content"
  grep -aq "dev.synapsecloud.synapse" "$content"

  if LC_ALL=C grep -aqE "synapse\.permission\.RUN|synapse\.linux|ILinux" "$content"; then
    echo "$file can connect to Synapse Linux" >&2
    exit 1
  fi

  echo "WebAssembly only: $file"
done
