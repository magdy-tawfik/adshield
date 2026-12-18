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

## Run log (newest first)

Every run below is on branch `feature/vpn-tool`. None of them was merged or released; v1.5.0 remains
the published release throughout. Evidence for the last two runs is copied under
`/downloads/adshield-v160/evidence-<run id>/` so it outlasts the temporary artifact downloads.

| Run | Commit | Result | What it settled |
| --- | --- | --- | --- |
| 50267072121 | d5c8a70 | red | Focused setup check, UiAutomator version: "the home screen never appeared" after 54.8 s. Isolated cold launch never reached Home, so neither precondition was measured. Job status now reflects the test. |
| 50264874298 | 0be0e84 | red | Focused setup check, Compose-rule version: "No compose hierarchies found in the app". Same isolated launch problem; the job wrongly reported success because the focused script exited 0. |
| 49759857636 | 7c675e4 | red at the baseline | Stopped before any VPN tap: the local-protection precondition failed, so neither the click nor config presence was measured for the switch. |
| 49506325242 | d97458f | red, receipt `handler-not-observed` | No reaction at all to the VPN tap: `pendingConsent=false`, app-op allow, filter still RUNNING with 1,572,087 rules, tunnel DOWN, no error text. Rules out consent deferral, a permission refusal and any tunnel fault. |
| 49503159718 | d0353c8 | red | Consent handling worked and the precondition passed; import persisted (stored summary shown); the VPN tap produced no switch and no handshake. |
| 49500431229 | 8c87d69 | red | Import through the real screens worked; the precondition failed (no blocking after tapping start). |
| 49497844763 | 103fea2 | red | First UI attempt: config seeded through the repository never reached the app, so the app took its missing-config branch. Also refuted the "VPN network present at connect" correlation (`vpnNetworkAtConnect=false`). |
| 49495687451 | f97ea90 | red | The same direct-start test passes when it runs first in a session and fails later in the same session (`tx=888 rx=0`, no handshake at the peer). |
| 49493704155 | 5c37c70 | red | Peer-side verbose log: clean start and the after-local-filter transition both reach a handshake; the failing test reaches none. Client counts `tx=740 rx=0`. |
| 49382846491 | c5f03d4 | red | Honest tunnel wording and the received-bytes assertion compiled and shipped to the branch; same phase-2 failure. |

### Two open hypotheses (not decided)

1. The click never reaches the selector handler.
2. The click reaches it and `applyMode` returns on its blank-config branch, which stops nothing,
   requests nothing and sets no error.

`SettingsRepository.current` is a single `@Volatile` snapshot on the singleton repository fed by a
collector, so a per-screen stale copy is not the mechanism for 2. That makes 1 more likely; it is
not proven.

### Two test defects found and still to fix

1. Ordering: the import step leaves the soft keyboard up, and the leg's first tap (the local half of
   the selector, in the lower half of the screen) was therefore swallowed. The keyboard dismissal
   currently runs after the blocking check. It must run immediately after leaving the import screen
   and before any mode tap, with `dumpsys input_method | grep mInputShown` as the measurement.
2. `classifyLocalTap` is unsound at the baseline: it treats "tunnel is not up" as the reaction, and
   the tunnel is already down there, so it always reports `handled`. It must observe protection
   actually reaching RUNNING, or leaving RUNNING when a tunnel is up.

### Focused setup path: measured blocker

Two dispatch-only runs of `SetupPreconditionsTest` (the `only` input on the emulator workflow) show
that a cold first launch in that isolated path never reaches the Home screen, while every full-suite
run does. Not proven why; the candidates are an onboarding handling gap in the test and something in
first-launch initialisation. The focused path's `appops get ACTIVATE_VPN` also reads
"No operations. Default mode: ignore", so that grant does not appear to stick there.

The next attempt should measure the launch instead of assuming it: `am start -W` the activity, take a
screencap and `dumpsys activity` at that moment, and log which screen is up. That answers "onboarding
or failed start" in one run before any precondition work.

### Next steps when resumed

1. Prove the harness can hide the keyboard and observe a real local start, before spending another
   full emulator run. A short instrumentation pass that only does that is enough.
2. Then the single-tap receipt test as written, unchanged for the VPN tap.
3. Only after both legs pass: the separate session-position run (same UI test first and last).
