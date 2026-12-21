#!/usr/bin/env bash
# Run on a dedicated Android test device. Never uninstall or clear an existing app.
set -euo pipefail
cd "$(dirname "$0")/.."
model=${1:?Pass the local path to the pinned Tiny GGUF}
test -r "$model"
serial=${ANDROID_SERIAL:?Set ANDROID_SERIAL to a dedicated adb test device}
adb_target=(adb -s "$serial")
test "$("${adb_target[@]}" get-state)" = device
test "$("${adb_target[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" != 1
test "$("${adb_target[@]}" shell getprop ro.product.cpu.abi | tr -d '\r')" = arm64-v8a
read -r filename expected < <(python3 - <<'PY'
import json
from pathlib import Path
model = next(m for m in json.loads(Path('parity-fixtures/models.json').read_text()) if m['id']=='tiny')
print(model['file'], model['sha256'])
PY
)
actual=$(sha256sum "$model" | cut -d' ' -f1)
[[ "$actual" == "$expected" ]] || { echo 'Tiny model hash mismatch' >&2; exit 1; }
(
  cd android
  ./gradlew :app:assembleFossDebug :app:assembleFossDebugAndroidTest
)
pkg=app.iris.android
"${adb_target[@]}" install -r android/app/build/outputs/apk/foss/debug/app-foss-debug.apk
"${adb_target[@]}" install -r android/app/build/outputs/apk/androidTest/foss/debug/app-foss-debug-androidTest.apk
base=no_backup/models
dest=$base/$filename
"${adb_target[@]}" shell "run-as $pkg mkdir -p $base"
if "${adb_target[@]}" shell "run-as $pkg test -f $dest"; then
  current=$("${adb_target[@]}" shell "run-as $pkg sha256sum $dest" | cut -d' ' -f1)
  [[ "$current" == "$expected" ]] || { echo 'Existing Tiny model differs' >&2; exit 1; }
else
  "${adb_target[@]}" shell -T "run-as $pkg sh -c 'cat >$dest.test-upload'" <"$model"
  current=$("${adb_target[@]}" shell "run-as $pkg sha256sum $dest.test-upload" | cut -d' ' -f1)
  [[ "$current" == "$expected" ]] || { echo 'Test transfer failed' >&2; exit 1; }
  "${adb_target[@]}" shell "run-as $pkg mv $dest.test-upload $dest"
fi
mkdir -p android/app/build/verification
out=$(mktemp -d android/app/build/verification/device.XXXXXX)
"${adb_target[@]}" shell am instrument -w -r -e class app.iris.LiveModelTest \
  "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/inference.log"
grep -Eq 'OK \(2 tests\)' "$out/inference.log"
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|Error in' "$out/inference.log"; then exit 1; fi
"${adb_target[@]}" shell am instrument -w -r -e class app.iris.DeviceTraversalTest \
  "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/traversal.log"
grep -Eq 'OK \(1 test(s)?\)' "$out/traversal.log"
python3 stress-tests/device_results.py "$out" | tee "$out/measurements.json"
