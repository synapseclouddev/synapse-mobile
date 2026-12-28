#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
source="${SYNAPSE_SOURCE:?set SYNAPSE_SOURCE to a built checkout of synapse}"
synapse="$source/target/debug/synapse"

HOME="$work" "$synapse" server --bind 127.0.0.1:7878 > "$work/server.log" 2>&1 &
server=$!
trap 'kill "$server" ${revoker:-} ${sender:-} ${submit:-} ${beside:-} 2>/dev/null || true; cat "$work/server.log"; cat "$work/linux.log" || true; adb logcat -d -t 300 "*:W" || true' EXIT

export SYNAPSE_SERVER=http://127.0.0.1:7878
curl -fsS -o /dev/null --retry 30 --retry-delay 1 --retry-all-errors "$SYNAPSE_SERVER/"
SYNAPSE_TOKEN="$(SYNAPSE_PASSWORD=check-password "$synapse" token --email check@example.com | sed -n 's/^admin token *//p')"
export SYNAPSE_TOKEN
join="$("$synapse" join-token)"

"$synapse" gen-images --out "$work/in" --count 4

nodes() {
  curl -fsS -H "Authorization: Bearer $SYNAPSE_TOKEN" "$SYNAPSE_SERVER/v1/nodes"
}

submit() {
  "$synapse" submit \
    --module "$source/examples/image-resize/target/wasm32-wasip1/release/image-resize.wasm" \
    --input "$work/in" --out "$work/$1" --batch 2
}

resized() {
  [ "$(find "$work/$1" -name '*.png' | wc -l)" -eq 4 ]
}

revoke() {
  local reports='.[] | select(.name == "revoke-me") | .usage | select(.memory_total_mb > 0 and .disk_total_mb > 0 and .on_battery != null)'

  until nodes | jq -ce "$reports"; do
    sleep 2
  done

  "$synapse" revoke "$("$synapse" nodes | awk '$3 == "revoke-me" { print $2 }')"
}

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
  until "$synapse" run --timeout-secs 1200 "$pipeline" > "$work/linux.log" 2>&1 || grep -q "system debian" "$work/linux.log"; do
    sleep 2
  done
}

instrument() {
  local package="$1" tests="$2" log

  log="$(mktemp "$work/tests.XXXXXX")"

  adb shell am instrument -w \
    -e class "$tests" -e server http://10.0.2.2:7878 -e token "$join" \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "$log"

  grep -q "^OK (" "$log"
}

synapse_app=dev.synapsecloud.synapse
linux_app=dev.synapsecloud.synapse.linux

cd "$root/android"
gradle --no-daemon :linux:installDebug :linux:installDebugAndroidTest
[ "$(adb shell pm list packages "$synapse_app" | tr -d '\r' | grep -cx "package:$synapse_app")" -eq 0 ]

send &
sender=$!
instrument "$linux_app" "$linux_app.LinuxTest"
wait "$sender"
grep -q "system debian" "$work/linux.log"
grep -q "1 passed" "$work/linux.log"

submit linux &
submit=$!
instrument "$linux_app" "$synapse_app.AgentTest#obeysTheRulesAndRunsTheJob"
wait "$submit"
resized linux
instrument "$linux_app" "$synapse_app.MainActivityTest"

gradle --no-daemon :app:installDebug :app:installDebugAndroidTest

submit synapse &
submit=$!
revoke &
revoker=$!
instrument "$synapse_app" "$synapse_app.AgentTest,$synapse_app.MainActivityTest"
wait "$submit"
resized synapse

instrument "$linux_app" "$synapse_app.PairTest" &
beside=$!
instrument "$synapse_app" "$synapse_app.PairTest" &
submit=$!

for _ in $(seq 60); do
  together="$(nodes | jq --arg one "$synapse_app" --arg other "$linux_app" '[.[] | select(.name == $one or .name == $other) | .name] | unique | length')"
  [ "$together" -eq 2 ] && break
  sleep 1
done

[ "$together" -eq 2 ]
wait "$beside"
wait "$submit"
