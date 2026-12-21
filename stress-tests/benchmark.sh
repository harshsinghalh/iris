#!/usr/bin/env bash
# Requires a dedicated API 31+ arm64 device. Only the .benchmark package is seeded.
set -euo pipefail
cd "$(dirname "$0")/../android"
serial=${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated physical device}
device=(adb -s "$serial")
test "$("${device[@]}" get-state)" = device
test "$("${device[@]}" shell getprop ro.build.version.sdk | tr -d '\r')" -ge 31
test "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" != 1
test "$("${device[@]}" shell getprop ro.product.cpu.abi | tr -d '\r')" = arm64-v8a
pkg=app.iris.android.benchmark
runner=app.iris.benchmark.tests
out="$PWD/app/build/verification"
mkdir -p "$out"
work=$(mktemp -d "$out/bench.XXXXXX")
remote="/sdcard/Android/media/$runner/$(basename "$work")"

install_tests() {
  ./gradlew :app:assembleFossBenchmark :baselineprofile:assembleBenchmark "$@"
  local apps=(app/build/outputs/apk/foss/benchmark/*.apk)
  local runners=(baselineprofile/build/outputs/apk/benchmark/*.apk)
  test "${#apps[@]}" = 1 && test "${#runners[@]}" = 1 || return 1
  "${device[@]}" install -r "${apps[0]}"
  "${device[@]}" install -r "${runners[0]}"
}

instrument() {
  local suite=$1
  "${device[@]}" shell mkdir -p "$remote/$suite"
  "${device[@]}" shell am instrument -w --no-isolated-storage \
    -e class "app.iris.benchmark.$suite" -e additionalTestOutputDir "$remote/$suite" \
    -e androidx.benchmark.output.enable true \
    "$runner/androidx.test.runner.AndroidJUnitRunner" | tee "$work/$suite.log"
  grep -Eq "OK \\($2 tests\\)" "$work/$suite.log"
  "${device[@]}" pull "$remote/$suite" "$work/"
}

install_tests -PirisProfileCollection
"${device[@]}" shell am start -W -n "$pkg/app.iris.BenchmarkSetupActivity"
ready=0
for round in $(seq 1 240); do
  if "${device[@]}" exec-out uiautomator dump /dev/tty | grep -F "Iris benchmark ready" >/dev/null; then
    ready=1
    break
  fi
  sleep 2
done
test "$ready" = 1 || { echo "Benchmark data preparation failed" >&2; exit 1; }
"${device[@]}" shell am force-stop "$pkg"
instrument ProfileGenerator 3
python3 ../stress-tests/collect_profiles.py "$work/ProfileGenerator"
# Rebuild with R8 and require the just-collected profile for every measured iteration.
install_tests
instrument PerformanceTest 4
python3 ../stress-tests/measure.py "$work/PerformanceTest" | tee "$work/measurements.json"
echo "Verified benchmark reports at $work"
