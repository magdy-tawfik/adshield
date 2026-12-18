#!/usr/bin/env bash
# Setup-only check: does the import flow come back to Home with no keyboard, and does the app's own
# start control take protection to RUNNING and block a fresh query? No mode switch, no tunnel.
set -u
set -o pipefail

PKG=com.magdytawfik.adshield
mkdir -p evidence

adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell wm dismiss-keyguard || true

echo "== install =="
adb install -r app/build/outputs/apk/debug/app-debug.apk | tee evidence/install.txt
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tee -a evidence/install.txt

adb root >/dev/null 2>&1 || true
sleep 2
adb shell "setprop persist.sys.locale ar-EG; setprop ctl.restart zygote" >/dev/null 2>&1 || true
sleep 20

adb shell appops set "$PKG" ACTIVATE_VPN allow || true
adb shell appops get "$PKG" ACTIVATE_VPN > evidence/appop.txt 2>&1 || true

echo "== setup preconditions =="
adb shell am instrument -w -e class com.magdytawfik.adshield.SetupPreconditionsTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/setup-preconditions.txt 2>&1 || true
tail -25 evidence/setup-preconditions.txt

adb exec-out run-as "$PKG" cat files/30-setup-home.png > evidence/30-setup-home.png 2>/dev/null || true
adb shell dumpsys input_method | grep mInputShown > evidence/ime.txt 2>&1 || true
