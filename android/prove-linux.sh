#!/usr/bin/env bash
set -euo pipefail

trap 'adb logcat -d -s LinuxTest:I | cut -c1-240; adb logcat -d | grep -E "avc: +denied" | grep synapse | sort -u | head -40 || true' EXIT

adb logcat -G 16M
cd "$(dirname "$0")"
gradle --no-daemon "-PfullTarget=$1" connectedFullDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.synapsecloud.synapse.LinuxTest
