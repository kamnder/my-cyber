# MY CYBER TV — phone-to-screen local control

## Product decision

The shop setup uses only:
- The owner's Android phone running MY CYBER.
- The ATA televisions, each running the separate MY CYBER TV Android app.
- A Wi-Fi hotspot created by the owner's phone. No tablet and no internet are required for in-shop local control.

The television app is the command executor. MY CYBER on the phone is the session and timer authority. Each television is paired independently and receives commands only for its own device ID.

## Intended session behavior

- No active session: MY CYBER TV displays a full-screen black holding screen.
- Session starts: MY CYBER sends START to the paired TV app; the app leaves the black holding screen and makes the PlayStation picture available.
- Session ends: MY CYBER sends LOCK; the app returns to the full-screen black holding screen.
- The app reports command receipt and execution separately. The dashboard must not claim success until it receives a valid acknowledgement.
- The TV app persists the last accepted session state and command sequence so an old/replayed START cannot reopen an expired session.
- The TV app maintains a local expiry deadline for the active session as a fallback if the phone disconnects. The phone remains the billing authority; clock drift and reconnect reconciliation must be handled.

## Local network topology

1. The phone enables its Wi-Fi hotspot.
2. The phone and each ATA TV connect to that same hotspot.
3. The phone discovers or pairs each TV app on the local network.
4. Commands travel directly over the local network. No Firebase/cloud round trip is required for local start/lock.
5. Cloud sync, remote control from outside the shop, and cross-device history are unavailable while the shop has no internet. Local operation must continue and sync safely when internet returns.

Do not assume hotspot client-to-client traffic is allowed. Android hotspot implementations may isolate clients or restrict local discovery. Validate phone-to-TV reachability on the actual POCO M4 Pro 4G and ATA TV before implementing automatic control.

## Critical HDMI limitation

A full-screen black Android activity can cover the Android app/launcher only while that activity is the visible source. It does not automatically cover a PlayStation connected through a separate HDMI input.

For HDMI PlayStation use, the implementation must prove one of these paths on the exact ATA firmware:
- The TV app can switch to the configured HDMI input on START and return to its own black screen/source on LOCK, using a supported TV/vendor API; or
- A supported HDMI-CEC / system integration can safely coordinate source switching.

If neither is available, the app-only black-screen design cannot reliably hide/reveal the HDMI picture. Do not claim otherwise. Do not use mains power cuts. Standby is not part of the first delivery target; the agreed first target is black-screen lock/unlock.

## Android 9 app requirements

- Separate Android app, minimum supported Android version 9 (API 28).
- Full-screen immersive holding screen with black background and no controls.
- Foreground/visible operation appropriate to Android TV; recover to the holding screen after app restart where the OS permits.
- Explicit per-TV pairing code and locally authenticated channel.
- Commands: PAIR, PING, START, LOCK, STATUS.
- Every command includes shopId, deviceId, monotonically increasing sequence, unique command ID, issued time, expiry time, and session ID where applicable.
- Acknowledge received, executed, or failed with a reason. Duplicate commands are idempotent; expired commands are rejected.
- Local timer deadline is stored durably. If the app/device is stopped or powered off, do not claim the lock executed.
- No Firebase Admin credentials or service-account private keys in the TV APK.

## MY CYBER dashboard integration

- Add each TV as a separate device under the existing shop.
- Store manufacturer/model/firmware, local endpoint, pairing state, last heartbeat, current session, capabilities, and last confirmed state.
- Display unpaired, online, offline, command_pending, black_locked, session_visible, or unsupported.
- Start/lock controls operate on one selected TV or a clearly selected group.
- On session end, issue LOCK and wait for the TV app's acknowledgement. A timeout is unconfirmed, not success.
- Keep an audit record with actor, command ID, session, timestamps, result, and error.
- Local-first operation must not depend on Firestore availability. Queue cloud sync separately and reconcile on reconnect.

## Browser-to-local-network feasibility gate

The current MY CYBER dashboard is a web app/PWA. A page served over HTTPS may be prevented by browser mixed-content, private-network access, permission, or local-network restrictions from calling a TV app's local HTTP endpoint. Do not assume direct browser-to-TV HTTP/WebSocket works.

Before selecting the transport, run a small proof of concept on the actual phone/browser:
1. TV app exposes an authenticated local test endpoint.
2. Phone joins the same hotspot.
3. MY CYBER page attempts a local PING and receives an authenticated response.
4. Test with internet disabled.
5. Test after phone/TV reconnect and hotspot restart.

If browser restrictions block the connection, choose a supported phone-side local bridge or a native phone companion app. This does not reintroduce a tablet; the only devices remain the phone and TVs. Keep the decision explicit and do not silently fall back to cloud control.

## Qualification checklist — one ATA TV first

- Confirm exact ATA model, Android build and firmware.
- Install and launch the TV app on Android 9.
- Confirm app can remain visible as the black holding screen.
- Confirm POCO hotspot permits phone-to-TV local traffic with internet disabled.
- Confirm pairing/authentication and PING.
- Confirm START and LOCK acknowledgements.
- If PlayStation is on HDMI, test HDMI source switching on the exact firmware.
- Test app restart, TV reboot, phone disconnect, hotspot restart, duplicate commands, expired commands, and power loss.
- Only after one TV passes, repeat pairing and capability checks for each additional TV/model.

## Explicit non-goals for first delivery

- No tablet/controller hub.
- No requirement for internet for local in-shop operation.
- No promise of true TV standby or electrical power-on.
- No assumption that black overlay can cover HDMI.
- No automatic available status without confirmed app state.
- No production deployment or APK build until the local proof of concept passes.

## Current status

- [x] Product direction agreed: phone + ATA TVs only, local Wi-Fi, no internet required in shop.
- [x] First target agreed: black holding screen when idle; reveal session picture on START; black screen on LOCK.
- [ ] Confirm exact model/firmware for each TV.
- [ ] Prove POCO hotspot client-to-client reachability.
- [ ] Prove browser/PWA-to-local-TV transport or select phone-side native bridge.
- [ ] Prove HDMI source switching on the ATA firmware.
- [ ] Build and test the first TV app.
- [ ] Integrate dashboard controls and audit state.
