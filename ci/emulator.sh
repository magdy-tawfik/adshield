#!/usr/bin/env bash
# Runs on a GitHub-hosted emulator. Proves blocking from outside the app (shell DNS lookups while
# the tunnel is up) and captures screenshots from inside the running app.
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

# Arabic first, so the screenshots show the interface the user will actually see.
adb root >/dev/null 2>&1 || true
sleep 2
adb shell "setprop persist.sys.locale ar-EG; setprop ctl.restart zygote" >/dev/null 2>&1 || true
sleep 20

# A focused run: one instrumentation class, then stop. Used by the setup-only check so a
# precondition can be proven without the whole suite.
if [ -n "${ONLY_TEST:-}" ]; then
  echo "== focused run: $ONLY_TEST =="
  adb shell am instrument -w -e class "$ONLY_TEST" \
    "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/only-test.txt 2>&1 || true
  tail -30 evidence/only-test.txt
  adb shell dumpsys input_method | grep mInputShown > evidence/ime.txt 2>&1 || true
  adb shell appops get "$PKG" ACTIVATE_VPN > evidence/appop.txt 2>&1 || true
  adb exec-out run-as "$PKG" cat files/30-setup-home.png > evidence/30-setup-home.png 2>/dev/null || true
  if grep -q "FAILURES!!!" evidence/only-test.txt; then
    echo "focused run failed"
    exit 1
  fi
  exit 0
fi

echo "== runtime DNS blocking check =="
adb shell appops set "$PKG" ACTIVATE_VPN allow || true
adb shell am instrument -w -e class com.magdytawfik.adshield.VpnRuntimeTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/vpn-test.txt 2>&1 &
INSTR_PID=$!
sleep 45

adb shell dumpsys connectivity > evidence/connectivity.txt 2>&1 || true

: > evidence/ping-blocked.txt
for host in doubleclick.net googleads.g.doubleclick.net ads.vungle.com api.applovin.com sdk.ironsrc.com api.pangle.io unityads.unity3d.com; do
  echo "--- $host" >> evidence/ping-blocked.txt
  adb shell ping -c 1 -W 2 "$host" >> evidence/ping-blocked.txt 2>&1 || true
done

: > evidence/ping-allowed.txt
for host in wikipedia.org example.com; do
  echo "--- $host" >> evidence/ping-allowed.txt
  adb shell ping -c 1 -W 2 "$host" >> evidence/ping-allowed.txt 2>&1 || true
done

wait $INSTR_PID || true
cat evidence/ping-blocked.txt
cat evidence/ping-allowed.txt
tail -12 evidence/vpn-test.txt

echo "== screenshots from the running app =="
adb shell am instrument -w -e class com.magdytawfik.adshield.ScreenshotTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/screenshot-test.txt 2>&1 || true
tail -8 evidence/screenshot-test.txt

echo "== quick toggle: widget renders, its tap toggles protection =="
adb shell am instrument -w -e class com.magdytawfik.adshield.QuickToggleTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/quick-test.txt 2>&1 || true
tail -20 evidence/quick-test.txt

echo "== custom DoH: endpoint validation =="
adb shell am instrument -w -e class com.magdytawfik.adshield.CustomDohTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/doh-test.txt 2>&1 || true
tail -20 evidence/doh-test.txt

echo "== quick settings panel =="
# Put our tile in the panel before opening it: the system prompt for adding a tile needs a
# human tap, and this script is the closest thing to one. The emulator runs as root here.
adb shell settings put secure sysui_qs_tiles \
  "custom(com.magdytawfik.adshield/.vpn.AdShieldTileService),wifi,cell,battery,airplane,flashlight" \
  >/dev/null 2>&1 || true
adb shell pkill -f com.android.systemui >/dev/null 2>&1 || adb shell killall com.android.systemui >/dev/null 2>&1 || true
sleep 8
adb shell settings get secure sysui_qs_tiles > evidence/qs-tiles.txt 2>&1 || true
adb shell cmd statusbar expand-settings >/dev/null 2>&1 || true
sleep 4
adb exec-out screencap -p > evidence/09-quick-settings.png
adb shell cmd statusbar collapse >/dev/null 2>&1 || true
if file evidence/09-quick-settings.png | grep -q "PNG image"; then
  echo "captured 09-quick-settings"
else
  rm -f evidence/09-quick-settings.png
  echo "missing 09-quick-settings"
fi

echo "== VPN card: its own switch must move the tunnel =="
adb shell appops set "$PKG" ACTIVATE_VPN allow || true
adb shell am instrument -w -e class com.magdytawfik.adshield.VpnCardTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/vpn-card-test.txt 2>&1 || true
tail -8 evidence/vpn-card-test.txt

echo "== controlled WireGuard peer (userspace, no relay) =="
: > evidence/wgpeer.log
if command -v go >/dev/null 2>&1; then
  ( cd ci/wgpeer && go build -o /tmp/wgpeer . ) >> evidence/wgpeer.log 2>&1 || echo "wgpeer: build failed"
else
  echo "wgpeer: no Go toolchain" >> evidence/wgpeer.log
fi
WGPEER_PID=""
if [ -x /tmp/wgpeer ]; then
  /tmp/wgpeer -port 51820 -log-level verbose -app-pub 7b4e909bbe7ffe44c465a220037d608ee35897d31ef972f07f74892cb0f73f13 >> evidence/wgpeer.log 2>&1 &
  WGPEER_PID=$!
  sleep 3
fi
cat evidence/wgpeer.log

# The same switch, driven through the app's own mode selector, twice in one process: once from a
# fresh start and once after the tunnel has already been used.
echo "=== CASE ui-modeswitch ===" >> evidence/wgpeer.log
adb shell am force-stop "$PKG" || true
sleep 2
adb shell am instrument -w -e class com.magdytawfik.adshield.UiModeSwitchTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/ui-mode-switch-test.txt 2>&1 || true
tail -20 evidence/ui-mode-switch-test.txt
for shot in 20-ui-start-failed 22-ui-no-response-vpn 23-ui-no-response-local 20-ui-mode-fresh-vpn 20-ui-mode-fresh-local 21-ui-mode-second-vpn 21-ui-mode-second-local; do
  adb exec-out run-as "$PKG" cat "files/$shot.png" > "evidence/$shot.png" 2>/dev/null || true
done
for shot in 20-ui-mode-fresh-handler-entered-blank-config 20-ui-mode-fresh-handler-not-observed \
            21-ui-mode-second-handler-entered-blank-config 21-ui-mode-second-handler-not-observed; do
  adb exec-out run-as "$PKG" cat "files/$shot.png" > "evidence/$shot.png" 2>/dev/null || true
done
adb shell am force-stop "$PKG" || true
sleep 2

# The isolated run: the original mode-switch flow as the very first tunnel user of the session, in
# a fresh process. If the forward path works here, this run also reaches the return-to-local DNS
# assertion, and the same test is repeated later in the session as a comparison.
echo "=== CASE isolated-modeswitch ===" >> evidence/wgpeer.log
adb shell am force-stop "$PKG" || true
sleep 2
adb shell am instrument -w -e class com.magdytawfik.adshield.ModeSwitchTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/mode-switch-isolated.txt 2>&1 || true
tail -12 evidence/mode-switch-isolated.txt
# Leave no VPN behind: the next case has to start from a device with no VPN at all.
adb shell am force-stop "$PKG" || true
sleep 2

# One controlled comparison before anything else touches the tunnel: the same peer, the same
# config, once from a clean process and once straight after local protection held and released the
# VPN slot. The markers go into the peer's own log so each case's handshake lines can be read.
echo "=== CASE clean ===" >> evidence/wgpeer.log
adb shell am instrument -w -e class com.magdytawfik.adshield.TunnelPathDiagnosticsTest#cleanStart \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/tunnel-path-clean.txt 2>&1 || true
tail -6 evidence/tunnel-path-clean.txt
grep -h "ADSHIELD_PATH\|CASE=" evidence/tunnel-path-clean.txt | tail -3
echo "=== CASE transition ===" >> evidence/wgpeer.log
adb shell am instrument -w -e class com.magdytawfik.adshield.TunnelPathDiagnosticsTest#afterLocalFilter \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/tunnel-path-transition.txt 2>&1 || true
tail -6 evidence/tunnel-path-transition.txt
grep -h "ADSHIELD_PATH\|CASE=" evidence/tunnel-path-transition.txt | tail -3
echo "=== peer log for both cases ==="
grep -n "CASE \|handshake\|Handshake\|keepalive\|Received\|Sending" evidence/wgpeer.log | tail -60

echo "== tunnel traffic: real packets through a peer we control =="
adb shell am instrument -w -e class com.magdytawfik.adshield.TunnelTrafficTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/tunnel-traffic-test.txt 2>&1 || true
tail -12 evidence/tunnel-traffic-test.txt
[ -n "$WGPEER_PID" ] && kill "$WGPEER_PID" 2>/dev/null

echo "== mode switch: back to local must restore DNS blocking =="
# The peer started above is reused here on purpose: a second instance cannot bind the same UDP
# port, and that collision once looked like a tunnel failure.
if [ -x /tmp/wgpeer ] && [ -z "${WGPEER_PID:-}" ]; then
  /tmp/wgpeer -port 51820 -app-pub 7b4e909bbe7ffe44c465a220037d608ee35897d31ef972f07f74892cb0f73f13 >> evidence/wgpeer.log 2>&1 &
  WGPEER_PID=$!
  sleep 3
fi
adb shell am instrument -w -e class com.magdytawfik.adshield.ModeSwitchTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/mode-switch-test.txt 2>&1 || true
tail -12 evidence/mode-switch-test.txt

echo "== WireGuard config: parse, refuse, and never show a key =="
adb shell am instrument -w -e class com.magdytawfik.adshield.WireGuardConfigTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/wg-config-test.txt 2>&1 || true
tail -6 evidence/wg-config-test.txt

echo "== bottom navigation: every tab must come back home =="
adb shell am instrument -w -e class com.magdytawfik.adshield.BottomNavTest \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > evidence/nav-test.txt 2>&1 || true
tail -20 evidence/nav-test.txt

# 09-quick-settings is captured from the shell above; pulling it here would overwrite it with
# an empty file, because the app has no such file in its own storage.
for shot in 01-onboarding 02-onboarding-2 03-onboarding-3 04-home 04b-vpn-mode-no-config 04c-wireguard-import 05-lists 05b-lists-trackers 05c-lists-extended 06-stats 07-settings 08-home-after 10-widget-off 10-widget-on; do
  adb exec-out run-as "$PKG" cat "files/$shot.png" > "evidence/$shot.png" 2>/dev/null
  if file "evidence/$shot.png" | grep -q "PNG image"; then
    echo "captured $shot"
  else
    rm -f "evidence/$shot.png"
    echo "missing $shot"
  fi
done

echo "== encrypted storage on disk =="
adb exec-out run-as "$PKG" ls -l databases/ > evidence/storage.txt 2>&1
adb exec-out run-as "$PKG" cat databases/adshield-stats.db 2>/dev/null | head -c 16 > evidence/db-header.bin || true
if grep -qa "SQLite format 3" evidence/db-header.bin 2>/dev/null; then
  echo "stats-db: PLAINTEXT SQLite header present (bad)" | tee -a evidence/storage.txt
else
  echo "stats-db: no SQLite header, file is ciphertext" | tee -a evidence/storage.txt
fi
adb exec-out run-as "$PKG" ls -l files/ >> evidence/storage.txt 2>&1
echo "settings-blob first bytes:" >> evidence/storage.txt
adb exec-out run-as "$PKG" cat files/adshield-settings.enc 2>/dev/null | head -c 12 | od -An -tx1 >> evidence/storage.txt 2>&1
rm -f evidence/db-header.bin

adb logcat -d -s AndroidRuntime > evidence/runtime.txt 2>&1 || true

echo "== verdict =="
BLOCKED_OK=0
for host in doubleclick.net googleads.g.doubleclick.net ads.vungle.com api.applovin.com sdk.ironsrc.com api.pangle.io unityads.unity3d.com; do
  if grep -A1 -- "--- $host" evidence/ping-blocked.txt | grep -Eq "\((0\.0\.0\.0|127\.0\.0\.1)\)"; then
    echo "blocked-as-expected: $host"
    BLOCKED_OK=$((BLOCKED_OK + 1))
  else
    echo "NOT-BLOCKED: $host"
  fi
done
if grep -A1 -- "--- wikipedia.org" evidence/ping-allowed.txt | grep -Eq "\(([0-9]{1,3}\.){3}[0-9]{1,3}\)"; then
  echo "allowed-as-expected: wikipedia.org"
else
  echo "WARNING: wikipedia.org did not resolve to a real address"
fi
echo "blocked hosts confirmed: $BLOCKED_OK"
if grep -q "OK (1 test)" evidence/vpn-test.txt; then
  echo "vpn-runtime-test: OK"
else
  echo "vpn-runtime-test: FAILED"
fi
grep "ADSHIELD_TEST" evidence/vpn-test.txt || true
if grep -q "^OK (" evidence/doh-test.txt; then
  echo "custom-doh: validation verified"
else
  echo "custom-doh: FAILED, see evidence/doh-test.txt"
  DOH_FAILED=1
fi
if grep -q "^OK (" evidence/quick-test.txt; then
  echo "quick-toggle: widget and tile verified"
else
  echo "quick-toggle: FAILED, see evidence/quick-test.txt"
  QUICK_FAILED=1
fi
if grep -q "^OK (" evidence/vpn-card-test.txt; then
  echo "vpn-card: switch moves the tunnel"
else
  echo "vpn-card: FAILED, see evidence/vpn-card-test.txt"
  VPN_CARD_FAILED=1
fi
if grep -q "^OK (" evidence/mode-switch-test.txt; then
  echo "mode-switch: local blocking resumes after VPN mode"
else
  echo "mode-switch: FAILED, see evidence/mode-switch-test.txt"
  SWITCH_FAILED=1
fi
if grep -q "^OK (" evidence/tunnel-traffic-test.txt; then
  echo "tunnel-traffic: real packets through the controlled peer"
else
  echo "tunnel-traffic: FAILED, see evidence/tunnel-traffic-test.txt"
  TUNNEL_FAILED=1
fi
if grep -q "^OK (" evidence/wg-config-test.txt; then
  echo "wireguard-config: parse and refusal verified"
else
  echo "wireguard-config: FAILED, see evidence/wg-config-test.txt"
  WG_FAILED=1
fi
if grep -q "^OK (" evidence/nav-test.txt; then
  echo "bottom-nav: every tab returns home"
else
  echo "bottom-nav: FAILED, see evidence/nav-test.txt"
  NAV_FAILED=1
fi
if grep -q "no SQLite header" evidence/storage.txt; then
  echo "stats-db-encrypted: yes"
else
  echo "stats-db-encrypted: NO"
fi

test -f evidence/04-home.png
if [ "${SWITCH_FAILED:-0}" = "1" ]; then
  echo "failing the job: switching back did not restore local blocking"
  exit 1
fi
if [ "${TUNNEL_FAILED:-0}" = "1" ]; then
  echo "failing the job: the tunnel did not carry traffic through the controlled peer"
  exit 1
fi
if [ "${WG_FAILED:-0}" = "1" ]; then
  echo "failing the job: the WireGuard config handling did not verify"
  exit 1
fi
if [ "${VPN_CARD_FAILED:-0}" = "1" ]; then
  echo "failing the job: the VPN card did not move the tunnel"
  exit 1
fi
if [ "${NAV_FAILED:-0}" = "1" ]; then
  echo "failing the job: the bottom navigation did not return home"
  exit 1
fi
if [ "${QUICK_FAILED:-0}" = "1" ]; then
  echo "failing the job: the quick toggle surface did not verify"
  exit 1
fi
if [ "${DOH_FAILED:-0}" = "1" ]; then
  echo "failing the job: the custom DoH validation did not verify"
  exit 1
fi
