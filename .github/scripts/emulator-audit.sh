#!/usr/bin/env bash
set -uo pipefail
TARGET="${1:?target is required}"
RUNNER_TEMP_PATH="${2:?runner temp path is required}"
PKG="com.scann.thekami"
OUT="emulator-$TARGET"
mkdir -p "$OUT"
fail=0

APK=$(find "ci-artifacts/apk" -name '*.apk' | head -1)
if [ -z "$APK" ]; then
  echo "::error::No release APK found"
  exit 1
fi
echo "Installing $APK"
adb install -r -t "$APK" || { echo "::error::Release APK install failed"; exit 1; }

# Keep CI off the live AdMob network: this avoids invalid-traffic risk and stops
# live app-open/interstitial ads from covering the screens under test.
adb shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
adb shell svc wifi disable >/dev/null 2>&1 || true
adb shell svc data disable >/dev/null 2>&1 || true
adb shell settings put global airplane_mode_on 1 >/dev/null 2>&1 || true

dump_ui() {
  local name="$1"
  adb shell uiautomator dump /sdcard/scann-ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/scann-ui.xml "$OUT/$name-ui.xml" >/dev/null 2>&1 || true
}

tap_text() {
  local label="$1"
  dump_ui tap
  local coords
  coords=$(python3 "$RUNNER_TEMP_PATH/ui_tap.py" "$OUT/tap-ui.xml" "$label" 2>/dev/null) || true
  if [ -z "$coords" ]; then
    echo "::warning::UI element not found: $label"
    return 1
  fi
  echo "Tapping '$label' at $coords"
  adb shell input tap $coords
  sleep 1
}

check_logcat() {
  local name="$1"
  local logfile="$OUT/$name-logcat.txt"
  adb logcat -d -v threadtime -b all > "$logfile" 2>/dev/null || adb logcat -d -v threadtime > "$logfile" 2>/dev/null || true
  adb logcat -d -b crash > "$OUT/$name-crash-buffer.txt" 2>/dev/null || true
  adb shell dumpsys activity lastanr > "$OUT/$name-lastanr.txt" 2>/dev/null || true
  adb shell dumpsys activity exit-info "$PKG" > "$OUT/$name-exit-info.txt" 2>/dev/null || true
  adb shell dumpsys dropbox --print data_app_crash > "$OUT/$name-dropbox.txt" 2>/dev/null || true

  if ! python3 - "$logfile" "$PKG" "$name" <<'PY'
import re
import sys

path, package, name = sys.argv[1:4]
text = open(path, errors="replace").read()
bad = False

for match in re.finditer(r"FATAL EXCEPTION", text):
    block = text[match.start():match.start() + 12000]
    if re.search(r"Process: " + re.escape(package) + r"\b", block):
        print(f"::error::[{name}] FATAL EXCEPTION for {package}")
        print(block[:4000])
        bad = True

if re.search(r"ANR in " + re.escape(package) + r"\b", text):
    print(f"::error::[{name}] ANR for {package}")
    bad = True

if re.search(r"Input dispatching timed out.*" + re.escape(package), text, re.S):
    print(f"::error::[{name}] input-dispatch timeout involving {package}")
    bad = True

for line in text.splitlines():
    if "FATAL EXCEPTION" in line or "ANR in " + package in line:
        print(line)

sys.exit(1 if bad else 0)
PY
  then
    fail=1
  fi
}

run_round() {
  local name="$1"
  local expected="$2"
  echo "::group::Round $name"
  adb logcat -c || true
  adb shell am force-stop "$PKG" || true
  sleep 1
  adb shell am start -W -n "$PKG/.MainActivity" 2>&1 | tee "$OUT/$name-launch.txt"
  if ! grep -q "Status: ok" "$OUT/$name-launch.txt"; then
    echo "::error::[$name] MainActivity did not report a successful launch"
    fail=1
  fi
  sleep 8
  if ! adb shell pidof "$PKG" >/dev/null 2>&1; then
    echo "::error::[$name] app process is not running after launch"
    fail=1
  fi
  dump_ui "$name"
  if ! grep -q "$expected" "$OUT/$name-ui.xml" 2>/dev/null; then
    echo "::warning::[$name] expected UI text not found: $expected"
  fi
  adb exec-out screencap -p > "$OUT/$name-launch.png" 2>/dev/null || true

  timeout 600 adb shell monkey -p "$PKG" --throttle 300 -v 500 > "$OUT/$name-monkey.txt" 2>&1
  echo "monkey exit code: $?"
  sleep 3
  adb shell am start -W -n "$PKG/.MainActivity" > "$OUT/$name-relaunch.txt" 2>&1 || true
  sleep 5
  dump_ui "$name-after-monkey"
  adb exec-out screencap -p > "$OUT/$name-after-monkey.png" 2>/dev/null || true

  check_logcat "$name"
  echo "::endgroup::"
}

# ---------------------------------------------------------- camera granted
adb shell pm grant "$PKG" android.permission.CAMERA || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
run_round granted "Point at a QR code or barcode"

# Deterministic create flow: deep link -> text -> generate -> save -> back.
adb shell am start -a android.intent.action.VIEW -d "scann://create" -n "$PKG/.MainActivity" >/dev/null 2>&1 || true
sleep 3
dump_ui granted-create
grep -q "Create QR Code" "$OUT/granted-create-ui.xml" 2>/dev/null \
  || echo "::warning::[granted-create] Create screen title not found"

tap_text "Enter your text" || true
adb shell input text "ScannAudit" >/dev/null 2>&1 || true
adb shell input keyevent 4 >/dev/null 2>&1 || true
sleep 1
tap_text "Generate QR Code" || true
sleep 5
dump_ui granted-qr
if grep -q "Your QR Code" "$OUT/granted-qr-ui.xml" 2>/dev/null; then
  tap_text "Save" || true
  sleep 3
  dump_ui granted-save
  grep -q "Saved to Pictures/Scann" "$OUT/granted-save-ui.xml" 2>/dev/null \
    || echo "::warning::[granted-save] save confirmation not found"
  adb shell ls /sdcard/Pictures/Scann 2>/dev/null | grep -q "Scann_QR_" \
    || echo "::warning::[granted-save] no file found in Pictures/Scann"
  adb shell input keyevent 4 >/dev/null 2>&1 || true
  sleep 2
else
  echo "::warning::[granted-qr] generated QR result screen not found"
fi

tap_text "Settings" || true
sleep 2
dump_ui granted-settings
grep -q "Remove Ads" "$OUT/granted-settings-ui.xml" 2>/dev/null \
  || echo "::warning::[granted-settings] Settings content not found"
adb shell am start -a android.intent.action.VIEW -d "scann://scan" -n "$PKG/.MainActivity" >/dev/null 2>&1 || true
sleep 3
check_logcat granted-navigation
echo "::endgroup::"

# ---------------------------------------------------------- camera denied
adb shell pm revoke "$PKG" android.permission.CAMERA || true
adb shell pm set-permission-flags "$PKG" android.permission.CAMERA user-set user-fixed || true
adb shell am force-stop "$PKG" || true
run_round denied "Camera access needed"

# The non-camera parts must keep working when camera permission is denied.
adb shell am start -a android.intent.action.VIEW -d "scann://create" -n "$PKG/.MainActivity" >/dev/null 2>&1 || true
sleep 3
dump_ui denied-create
grep -q "Create QR Code" "$OUT/denied-create-ui.xml" 2>/dev/null \
  || echo "::warning::[denied-create] Create screen title not found"
tap_text "Settings" || true
sleep 2
dump_ui denied-settings
grep -q "Remove Ads" "$OUT/denied-settings-ui.xml" 2>/dev/null \
  || echo "::warning::[denied-settings] Settings content not found"
adb shell am start -a android.intent.action.VIEW -d "scann://scan" -n "$PKG/.MainActivity" >/dev/null 2>&1 || true
sleep 3
check_logcat denied-navigation
echo "::endgroup::"

if [ "$fail" -ne 0 ]; then
  echo "::error::$TARGET emulator audit found a crash or ANR"
  exit 1
fi
echo "$TARGET emulator audit passed"
