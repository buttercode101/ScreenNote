#!/usr/bin/env bash
set -euo pipefail
mkdir -p android/emulator-evidence
# The CI runner uses a software GPU (swiftshader). Under it the bundled launcher can
# raise an "isn't responding" ANR dialog that overlays the acceptance screenshot and
# makes working offline behaviour look like an app failure. Stop the launcher before
# each run so the app is the foreground window, then fail the build if a system dialog
# is still present when the evidence is collected.
quieten_launcher() {
  for pkg in com.google.android.apps.nexuslauncher com.android.launcher3; do
    adb shell am force-stop "$pkg" >/dev/null 2>&1 || true
  done
}
assert_no_system_dialog() {
  local mode="$1"
  adb shell uiautomator dump /sdcard/window-dump.xml >/dev/null 2>&1 || return 0
  if adb shell cat /sdcard/window-dump.xml 2>/dev/null | grep -qiE "isn.t responding|has stopped"; then
    echo "::error::A system ANR dialog was on screen during ${mode} acceptance evidence; the screenshot is contaminated."
    return 1
  fi
  return 0
}
run_mode() {
  local mode="$1" result=0
  quieten_launcher
  # Headless CI has no supported host video accelerator. Prefer Android's own
  # software codecs; preserve real MediaRecorder, consent, 65s capture and import.
  # AOSP Codec2InfoBuilder defines value 3 as c2.android.* ranked first.
  adb shell setprop debug.stagefright.ccodec 3
  test "$(adb shell getprop debug.stagefright.ccodec | tr -d '\r')" = 3
  adb logcat -c
  adb logcat -v threadtime > "android/emulator-evidence/${mode}-logcat.txt" 2>&1 &
  local log_pid=$!
  ./android/gradlew -p android --no-daemon connectedDebugAndroidTest || result=$?
  kill "$log_pid" 2>/dev/null || true
  adb shell dumpsys media.codec > "android/emulator-evidence/${mode}-codecs.txt" 2>&1 || true
  if [ "$result" = 0 ] && [ "$mode" = phone ]; then
    # Recording exercises the software H.264 encoder; playback (import) exercises
    # the decoder. Either line proves the deterministic software codec path.
    if ! grep -qE 'c2.android.avc.(decoder|encoder)' "android/emulator-evidence/${mode}-logcat.txt"; then
      echo "::error::Software H.264 codec selection was not observed; do not treat this run as deterministic software-codec acceptance."
      result=1
    fi
  fi
  free -m > "android/emulator-evidence/${mode}-host-memory.txt"
  adb shell uiautomator dump /sdcard/window-dump.xml >/dev/null 2>&1 || true
  adb pull /sdcard/window-dump.xml "android/emulator-evidence/${mode}-window.xml" >/dev/null 2>&1 || true
  if ! adb pull /sdcard/Pictures/AndroidAcceptance android/emulator-evidence/; then
    if [ "$result" = 0 ]; then return 1; fi
  fi
  if [ -d android/app/build/reports/androidTests/connected ]; then
    cp -R android/app/build/reports/androidTests/connected "android/emulator-evidence/${mode}-reports"
  fi
  assert_no_system_dialog "$mode" || result=1
  return "$result"
}
run_mode phone
# The aggregate report is overwritten by tablet/landscape runs, where native
# screen capture is intentionally skipped. Gate the phone report explicitly so
# a green Android job cannot hide a skipped native recording/import test.
phone_report="android/emulator-evidence/phone-reports/debug/com.buttercode.mobile.LaunchTest.html"
if [[ ! -s "$phone_report" ]]; then
  echo "::error::Phone acceptance report is missing; native capture was not verified."
  exit 1
fi
python3 - "$phone_report" <<'PY'
from html.parser import HTMLParser
import re, sys

class Text(HTMLParser):
    def __init__(self):
        super().__init__(); self.parts=[]
    def handle_data(self, data):
        if data.strip(): self.parts.append(data.strip())

parser=Text()
with open(sys.argv[1], encoding="utf-8") as report:
    parser.feed(report.read())
text=" ".join(parser.parts)
checks = {
    "all five phone tests ran": r"\\b5\\s+tests\\b",
    "zero phone test failures": r"\\b0\\s+failures\\b",
    "zero phone test skips": r"\\b0\\s+skipped\\b",
    "native recording import passed": r"nativeRecordingImportsIntoEditor\\s+passed",
    "one-minute native recording passed": r"nativeScreenRecordingSurvivesOneMinute\\s+passed",
}
failed=[label for label, pattern in checks.items() if not re.search(pattern, text, re.I)]
if failed:
    print("Phone native capture acceptance failed: " + "; ".join(failed), file=sys.stderr)
    print(text, file=sys.stderr)
    raise SystemExit(1)
print("PASS: phone native recording/import acceptance (5 tests, 0 failures, 0 skips)")
PY
adb shell wm size 1600x2560
adb shell wm density 240
run_mode tablet

adb shell wm size 1280x720
adb shell wm density 240
run_mode landscape
adb shell wm size reset
adb shell wm density reset
