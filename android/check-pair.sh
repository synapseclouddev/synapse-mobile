#!/usr/bin/env bash
set -euo pipefail

app="$1"
companion="$2"
signer="$(find "${ANDROID_HOME:?set ANDROID_HOME to an Android SDK}/build-tools" -name apksigner | sort -V | tail -1)"

certificate() {
  "$signer" verify --print-certs "$1" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u
}

if [ -z "$(certificate "$app")" ] || [ "$(certificate "$app")" != "$(certificate "$companion")" ]; then
  echo "the two apps have different keys, so they cannot work together" >&2
  exit 1
fi

if unzip -Z1 "$app" | grep -i proot; then
  echo "$app holds the key of the node and must not run commands itself" >&2
  exit 1
fi

if unzip -Z1 "$companion" | grep synapse_mobile; then
  echo "$companion runs commands and must not hold an agent" >&2
  exit 1
fi

echo "One key for both: $(certificate "$app")"
