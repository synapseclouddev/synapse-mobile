#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
source="${SYNAPSE_SOURCE:?set SYNAPSE_SOURCE to a built checkout of synapse}"
synapse="$source/target/debug/synapse"

HOME="$work" "$synapse" server --bind 127.0.0.1:7878 > "$work/server.log" 2>&1 &
server=$!
trap 'kill "$server" ${revoker:-} 2>/dev/null || true; cat "$work/server.log"; grep -rhA8 "<failure" "$root/android/app/build/outputs/androidTest-results" || true; adb logcat -d -t 300 "*:W" || true' EXIT

export SYNAPSE_SERVER=http://127.0.0.1:7878
curl -fsS -o /dev/null --retry 30 --retry-delay 1 --retry-all-errors "$SYNAPSE_SERVER/"
SYNAPSE_TOKEN="$(SYNAPSE_PASSWORD=check-password "$synapse" token --email check@example.com | sed -n 's/^admin token *//p')"
export SYNAPSE_TOKEN
join="$("$synapse" join-token)"

"$synapse" gen-images --out "$work/in" --count 4
"$synapse" submit \
  --module "$source/examples/image-resize/target/wasm32-wasip1/release/image-resize.wasm" \
  --input "$work/in" --out "$work/out" --batch 2 &
submit=$!

revoke() {
  local nodes="$SYNAPSE_SERVER/v1/nodes"
  local reports='.[] | select(.name == "revoke-me") | .usage | select(.memory_total_mb > 0 and .disk_total_mb > 0 and .on_battery != null)'

  until curl -fsS -H "Authorization: Bearer $SYNAPSE_TOKEN" "$nodes" | jq -ce "$reports"; do
    sleep 2
  done

  "$synapse" revoke "$("$synapse" nodes | awk '$3 == "revoke-me" { print $2 }')"
}

revoke &
revoker=$!

cd "$root/android"
gradle --no-daemon connectedStoreDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.server=http://10.0.2.2:7878 \
  "-Pandroid.testInstrumentationRunnerArguments.token=$join"

wait "$submit"
[ "$(find "$work/out" -name '*.png' | wc -l)" -eq 4 ]
