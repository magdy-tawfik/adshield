# Next test plan: mode switch through the app's own UI

Status: plan only. No production behaviour is changed to make these tests pass. If a test can only
be made to pass by changing the app, that is a finding to report, not a step to take.

## What is already established

- The config import path works end to end through the real screens: choosing VPN with no config
  makes the app offer its import action, the import screen opens, the pasted config is saved, the
  app confirms it and shows the endpoint it read back (`10.0.2.2:51820`). Run 49500431229.
- The switch itself works when the test drives the controller directly, as the first tunnel user of
  a session: local protection blocks a fresh query, the tunnel carries real peer traffic, and
  returning to local blocks a fresh query again. Runs 49495687451 and 49500431229.
- The same direct-start test fails later in a session with `tx=740 rx=0` and no handshake at the
  peer, and that is not explained by a VPN network being present at connect time (`vpnNetworkAtConnect=false`
  in run 49497844763). Position in the session is the remaining variable.
- The UI-driven run stops before any switch, at the precondition: after tapping the app's start
  control, a fresh `doubleclick.net` query still resolved to a real address for 60 s.

## Blocker to resolve first

Android's own VPN consent step, or the app's start not taking effect, is unproven. Three causes fit
the evidence and the current test cannot tell them apart:

1. the tap on the start control did not reach `toggleProtection`;
2. a system consent dialog (`com.android.vpndialogs`) was on screen and nothing started until it is
   accepted;
3. protection started but the filter had no rules loaded yet.

## Step 1: handle consent, then prove the precondition

- Before the UI test, read back the VPN app-op instead of assuming it: `adb shell appops get "$PKG" ACTIVATE_VPN`
  into evidence. The script already sets it to `allow`; the read-back is what proves it applied.
- In the test, after tapping the start control, wait for either the app's own running state or the
  system consent dialog, whichever comes first, with a bounded wait:
  - detect the dialog by package (`com.android.vpndialogs`) or by its allow button, tap it once, and
    record that it appeared. This is the test accepting the same dialog a person would.
  - never call `VpnController` or any consent API directly from this test; the point is the UI path.
- If neither appears within the bound, stop and capture the failure bundle below.

## Step 2: failure bundle when startup does not take

Capture all of it at the moment the precondition fails, into evidence, before asserting:

- screenshot of the app (`20-ui-start-failed.png`);
- the app's own visible status: the status chip text and the card's state line;
- `VpnStatus.snapshot` (state and message) and `WireGuardTunnel.snapshot`;
- filter engine readiness: `filterEngine().stats()` (blocked domains) so "no rules" is distinguishable
  from "no service";
- `VpnController.anyVpnActive()` and `consentIntent() != null`;
- `adb shell dumpsys connectivity` VPN lines and `adb shell appops get "$PKG" ACTIVATE_VPN`.

The assertion message carries the same facts, so a red run explains itself without the artifact.

## Step 3: the two legs, only once the precondition passes

Order, in one process:

1. import the config through the real import screen (unchanged, already proven);
2. prove local blocking with a fresh query, then tap VPN and require the peer to answer;
3. tap local, require a fresh query to be blocked again;
4. repeat 2 and 3 once more, which is the "after prior tunnel use" leg;
5. screenshots for each state, pulled from the app's files directory.

If the app refuses a switch and restores local protection, the leg fails with the on-screen state in
the message: that is a safe fallback, reported as a fallback, never as a successful switch.

## Step 4: the session-position question, kept separate

Once the UI path passes, run the same UI test twice in one session: once first, once last. That tests
whether the failure follows position in the session through the production selector, instead of
through a copied flow. Keep this as its own run so a session-order failure cannot be confused with a
UI failure.
