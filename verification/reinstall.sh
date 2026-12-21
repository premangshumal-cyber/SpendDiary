#!/usr/bin/env bash
set -euo pipefail
# This script only operates on a fresh GitHub Actions virtual phone.
test "${GITHUB_ACTIONS:-}" = true
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test -n "${FIRESTORE_EMULATOR_HOST:-}"
test -n "${FIREBASE_AUTH_EMULATOR_HOST:-}"
app=in.premangshu.spenddiary.trial
android/gradlew -p native -Ptrial=true -Pcloud=true assembleDebug assembleDebugAndroidTest --console=plain
apk=$(find native/build/outputs/apk/debug -name '*.apk')
tests=$(find native/build/outputs/apk/androidTest/debug -name '*.apk')
"$ANDROID_HOME/build-tools/37.0.0/aapt" dump badging "$apk" | grep -F "package: name='$app'"
for phase in seed restore; do
    adb install -t "$apk"
    adb install -t "$tests"
    output=$(adb shell am instrument -w -e diaryPhase "$phase" -e class diary.CloudDevice "$app.test/androidx.test.runner.AndroidJUnitRunner")
    echo "$output"
    grep -Fq 'OK (1 test)' <<< "$output"
    echo "SpendDiary $phase succeeded"
    if [ "$phase" = seed ]; then
        adb uninstall "$app.test"
        adb uninstall "$app"
        if adb shell pm list packages | tr -d '\r' | grep -Fxq "package:$app"; then exit 1; fi
        echo 'Confirmed test package removed without keeping data'
    fi
done
