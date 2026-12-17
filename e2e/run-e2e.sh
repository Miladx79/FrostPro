#!/usr/bin/env bash
# Runs the emulator end-to-end tests. Called by .github/workflows/e2e.yml inside reactivecircus/android-emulator-runner
# (emulator booted, adb connected). Usage: run-e2e.sh <dir with the APKs> [test classes...]
# Leaves everything for the artifact in $E2E_OUT (default e2e-out): per-class instrumentation output, logcat,
# screen recordings, screenshots / window dumps written by the tests, and summary.md.
set -u
APKS=${1:-apks}; shift || true
CLASSES=${*:-"EngineE2ETest CacheE2ETest UiE2ETest BulkE2ETest RecordScreensTest Features130E2ETest"}
OUT=${E2E_OUT:-e2e-out}
mkdir -p "$OUT"
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "API $API · $(adb shell getprop ro.build.fingerprint | tr -d '\r')" | tee "$OUT/device.txt"

adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put system screen_off_timeout 1800000
adb shell settings put global package_verifier_user_consent -1 || true
adb shell settings put global verifier_verify_adb_installs 0 || true

echo "::group::install"
adb install -r -t -g "$APKS"/app-debug.apk
adb install -r -t "$APKS"/app-debug-androidTest.apk
n=0
for f in "$APKS"/dummy/*.apk; do adb install -r -t "$f" > /dev/null && n=$((n+1)); done
echo "installed $n dummy apps"
echo "::endgroup::"

adb logcat -c
adb logcat -v threadtime > "$OUT/logcat.txt" 2>&1 &
LOGCAT=$!
rm -f "$OUT/.stop"
( i=0; while [ ! -f "$OUT/.stop" ]; do adb shell screenrecord --time-limit 170 --bit-rate 1500000 /sdcard/Download/rec_$(printf %02d $i).mp4; i=$((i+1)); done ) &
REC=$!

status=0
echo "# FrostPro E2E · API $API" > "$OUT/summary.md"
for cls in $CLASSES; do
  echo "::group::$cls"
  timeout 1200 adb shell am instrument -w -r -e class "com.milad.frostpro.e2e.$cls" com.milad.frostpro.test/androidx.test.runner.AndroidJUnitRunner > "$OUT/$cls.txt" 2>&1
  python3 "$(dirname "$0")/summarize.py" "$OUT/$cls.txt" "$cls" >> "$OUT/summary.md" || status=1
  tail -n 30 "$OUT/$cls.txt"
  echo "::endgroup::"
done

# Privileged path: Shizuku started over adb (needs apks/shizuku.apk). Runs last: once Shizuku is up, FrostPro prefers it.
if [ -f "$APKS/shizuku.apk" ] && [ -z "${*:-}" ]; then
  echo "::group::Shizuku"
  adb install -r "$APKS/shizuku.apk"
  adb shell am start -n moe.shizuku.privileged.api/moe.shizuku.manager.MainActivity > /dev/null 2>&1; sleep 4
  adb shell input keyevent KEYCODE_HOME
  SP=$(adb shell pm path moe.shizuku.privileged.api | head -1 | tr -d '\r' | sed 's/^package://; s#/base.apk$##')
  adb shell "ls $SP/lib/*/" || true
  adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh > "$OUT/shizuku-start.txt" 2>&1 || \
    adb shell "$SP/lib/x86_64/libshizuku.so" >> "$OUT/shizuku-start.txt" 2>&1 || true
  sleep 3
  cat "$OUT/shizuku-start.txt" | tail -5
  adb shell ps -A | grep -i shizuku || echo "Shizuku server not running"
  timeout 900 adb shell am instrument -w -r -e class "com.milad.frostpro.e2e.ShizukuE2ETest" com.milad.frostpro.test/androidx.test.runner.AndroidJUnitRunner > "$OUT/ShizukuE2ETest.txt" 2>&1
  python3 "$(dirname "$0")/summarize.py" "$OUT/ShizukuE2ETest.txt" "ShizukuE2ETest" >> "$OUT/summary.md" || status=1
  tail -n 30 "$OUT/ShizukuE2ETest.txt"
  echo "::endgroup::"
fi

touch "$OUT/.stop"
adb shell pkill -INT screenrecord || true
sleep 4
kill $REC 2>/dev/null || true
kill $LOGCAT 2>/dev/null || true
mkdir -p "$OUT/device"
adb pull /sdcard/Download/frost-e2e "$OUT/device/" > /dev/null 2>&1 || true
for r in $(adb shell ls /sdcard/Download/ | tr -d '\r' | grep '^rec_'); do adb pull "/sdcard/Download/$r" "$OUT/" > /dev/null 2>&1 || true; done
adb shell dumpsys activity anr > "$OUT/anr.txt" 2>&1 || true
adb shell dumpsys dropbox --print data_app_anr > "$OUT/dropbox-anr.txt" 2>&1 || true
adb shell dumpsys dropbox --print data_app_crash > "$OUT/dropbox-crash.txt" 2>&1 || true
cat "$OUT/summary.md"
[ -n "${GITHUB_STEP_SUMMARY:-}" ] && cat "$OUT/summary.md" >> "$GITHUB_STEP_SUMMARY"
exit $status
