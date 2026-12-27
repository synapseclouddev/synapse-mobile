#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
source="${SYNAPSE_SOURCE:?set SYNAPSE_SOURCE to a built checkout of synapse}"
synapse="$source/target/debug/synapse"

HOME="$work" "$synapse" server --bind 127.0.0.1:7878 > "$work/server.log" 2>&1 &
server=$!
trap 'kill "$server" ${revoker:-} ${sender:-} 2>/dev/null || true; cat "$work/server.log"; grep -rhA8 "<failure" "$root/android/app/build/outputs/androidTest-results" || true; cat "$work/linux.log" || true; adb logcat -d -t 300 "*:W" || true' EXIT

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

pipeline='set -e
. /etc/os-release
echo "system $ID"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -yq --no-install-recommends python3 python3-venv
python3 -m venv venv
venv/bin/pip install -q pytest
echo "def test_sum(): assert 1 + 1 == 2" > test_sum.py
venv/bin/pytest -q test_sum.py'

send() {
  until "$synapse" run --timeout-secs 1200 "$pipeline" > "$work/linux.log" 2>&1 || ! grep -q "accepts this task\|no node\|no agent" "$work/linux.log"; do
    sleep 2
  done
}

send &
sender=$!

gradle --no-daemon :app:installFullDebug
gradle --no-daemon :linux:installDebug

permission=dev.synapsecloud.synapse.permission.RUN

[ "$(adb shell dumpsys package dev.synapsecloud.synapse | grep -c "$permission: granted=true")" -ge 1 ]
adb shell am start-service -n dev.synapsecloud.synapse.linux/.CommandService 2>&1 | tee "$work/refused.log" || true
grep -q "$permission" "$work/refused.log"

gradle --no-daemon connectedFullDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.synapsecloud.synapse.LinuxTest \
  -Pandroid.testInstrumentationRunnerArguments.server=http://10.0.2.2:7878 \
  "-Pandroid.testInstrumentationRunnerArguments.token=$join"

wait "$sender"
grep -q "system debian" "$work/linux.log"
grep -q "1 passed" "$work/linux.log"
