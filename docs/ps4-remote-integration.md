# MY CYBER — PS4 Remote

## Approved scope

The first remote-control integration is for **PS4 only** and uses the existing open-source `ps4-waker` project (MIT license). Do not silently substitute another library or claim PS5 support.

## Remote UI

Add a remote panel inside the selected PS4 device in MY CYBER. The intended controls are:
- Power on / wake from Rest Mode.
- Request Rest Mode (standby).
- Directional pad: up, down, left, right.
- Enter, Back, Options, and PS.
- Connection status and last command result.

The upstream project documents these key names: `up`, `down`, `left`, `right`, `enter`, `back`, `option`, and `ps`. It explicitly does **not** send the physical Cross, Circle, Square, or Triangle buttons. Do not render those as working controls.

## Pairing and network requirements

- PS4 and the local command bridge must be on the same LAN.
- Initial registration requires the PS4 to be awake and the user to obtain a PIN from PS4 Settings > Mobile App Connection Settings > Add Device.
- The initial registration protocol needs the bridge to bind to local TCP port 987.
- Store the generated credentials securely on the owner's phone/bridge. Never place PS4 credentials in browser local storage, Firestore, source control, or a Vercel environment shared across shops.
- Each PS4 record stores its local IP address, pairing state, and a reference to locally held credentials. Do not assume a PS4 IP is permanent; support rechecking/updating it.

## Runtime architecture constraint

`ps4-waker` is a Node.js LAN library. A Next.js page hosted on Vercel cannot directly execute it or reach a PS4 on the shop's private Wi-Fi network. A Vercel serverless function is not the local bridge.

The browser UI must call a separately running, authenticated local bridge on the owner's phone/network. The bridge must be tested on the actual Android phone and hotspot before wiring the UI to it. If Android browser private-network/mixed-content restrictions block the call, use a phone-side native companion/bridge; do not add a tablet or claim cloud control is equivalent.

## Command behavior and safety

- Never report success merely because a command was sent. Show pending until the bridge confirms the result.
- Use explicit states: unpaired, offline, connecting, awake, standby, command_pending, and error/unknown.
- Wake and standby are distinct operations. A standby request is not proof that the console physically powered off.
- A timed session ending may request PS4 Rest Mode only when the owner has explicitly enabled that behavior for the device. Show failures/timeouts honestly.
- Do not automatically send PS button or standby commands on session transitions without explicit shop-owner configuration.
- Keep an audit entry for action, device, timestamp, result, and error, without storing PINs or credentials in the audit log.

## Qualification checklist

1. Confirm the PS4 and phone are on the same hotspot/LAN.
2. Pair one PS4 using the official documented PIN flow.
3. Verify wake from Rest Mode.
4. Verify status detection.
5. Verify each supported directional/remote key.
6. Verify Rest Mode request.
7. Restart the phone/bridge and confirm credentials persist securely.
8. Test loss of Wi-Fi, changed PS4 IP, duplicate commands, and timeouts.
9. Only after the local bridge passes these tests should the MY CYBER UI expose live controls.

## Upstream reference

- https://github.com/dhleong/ps4-waker
- Package version documented upstream: 1.10.1


## Android feasibility gate (2026-12-19)

Do not assume that the existing Vercel PWA can act as the PS4 LAN bridge.

- The documented `ps4-waker` registration flow needs a listener on TCP port 987. Android applications normally cannot bind privileged ports below 1024 without elevated privileges.
- A community Termux walkthrough uses `tsu` for this registration step. That is a root-dependent path and is **not** an acceptable default for an ordinary, unrooted shop phone.
- Do not ask the owner to install PlayStation Second Screen, Momiji, or another separate remote app as a prerequisite for the MY CYBER feature.
- Android-native projects such as Chiaki demonstrate that PS4 registration and wake-up can be implemented on Android, but Chiaki is a Remote Play client, not a drop-in HTTP API for the `ps4-waker` directional remote commands. Do not claim it provides the required embedded remote without a verified adapter.
- The next implementation decision is therefore a MY CYBER-owned Android-side bridge/companion (phone only, not a tablet hub) or a proven no-root local protocol implementation. Keep the existing web dashboard as the control UI, but expose controls as unavailable until a real bridge reports paired/online.
- Do not store PSN credentials, PS4 registration credentials, or pairing PINs in Firestore, browser storage, GitHub, or Vercel.
- Before writing the bridge, prove on an ordinary unrooted Android phone that pairing works, then verify wake, status, supported keys, and Rest Mode. No APK build or Vercel deployment is authorized by this document update.

## Current implementation status

The repository currently contains this integration specification only. The PS4 remote UI, Android bridge, pairing flow, and live command transport have **not** been implemented. Keep that distinction explicit in the UI and release notes.


## Approved product decision: one MY CYBER app

The owner approved one integrated MY CYBER experience. Do not require a separate remote-control app or a tablet hub.

### Product shape

- Keep the existing Next.js dashboard as the MY CYBER web experience.
- For Android phone use, package the same MY CYBER experience in a first-party Android host app (single MY CYBER installation) that exposes a narrow native PS4 bridge to the embedded dashboard.
- The native bridge belongs to MY CYBER; it is not a separately branded app or a separate user workflow.
- The dashboard communicates with the native host through a documented, origin-restricted JavaScript bridge. The native side owns local network sockets, device pairing, credentials, wake/standby and remote-key transport.
- The host must keep the bridge available while MY CYBER is in use and handle Android lifecycle/network changes. Do not rely on a cloud function to reach private LAN devices.
- Pairing credentials remain encrypted in Android Keystore-backed app-private storage. Never send credentials or PINs to Firestore, Vercel, browser storage, analytics, or logs.
- The existing website remains usable in an ordinary browser, but PS4 controls there must show a clear “افتح تطبيق MY CYBER على الهاتف للتحكم” state until a supported local bridge is detected. Do not fake remote availability.

### Protocol and implementation gate

- Investigate a native Android implementation based on documented PS4 Remote Play registration/wakeup protocol or a suitable audited library. Chiaki demonstrates Android registration and wake capability, but its Remote Play client is not automatically a reusable remote-key command API. Respect its GPL licensing obligations if any code is reused; prefer a clean, separately reviewed adapter unless licensing is approved.
- Do not bundle Momiji, Chiaki, or another third-party app as a hidden dependency. The user requested one MY CYBER app.
- Do not assume `ps4-waker` can be run in ordinary Android without root. Its documented first registration binds TCP port 987; the Android implementation must prove an unrooted path or use a correctly implemented native protocol alternative.
- Required supported commands for the first phase: wake, status, standby, up, down, left, right, enter, back, options, PS. Do not claim Cross/Circle/Square/Triangle unless implemented and tested.
- Before adding automatic session hooks, pass pairing, wake, status, each key, standby, app restart, phone restart, network loss, changed PS4 IP, and duplicate-command tests on the owner's Android phone and PS4.
- UI states must be honest: not paired, offline, connecting, command pending, awake, standby, failed/unknown. Only show success after a native execution acknowledgement.
- No APK build, installation, Play Store publication, Vercel production deployment, or merge to main is authorized by this decision. Work stays on `feature/production-operations` until separately approved.

## Android host implementation started (2026-12-19)

The repository now contains an initial native Android phone-host project under `android/`:

- Gradle/Kotlin Android application skeleton (`com.kamnder.mycyber`).
- A minimal Activity that loads only a configured HTTPS dashboard origin and blocks navigation to other origins.
- The dashboard URL is supplied at build time with `-PMY_CYBER_URL=...`; no guessed production URL is hard-coded.
- The host deliberately exposes no JavaScript bridge or PS4 command methods yet. Pairing, credential storage, wake/status/standby, and directional keys remain unimplemented until an unrooted Android protocol path is proven.
- No APK was built, installed, or published. No Vercel deployment or merge to `main` was performed.

## Native bridge contract scaffold (2026-12-19)

Added Kotlin types under `android/app/src/main/java/com/kamnder/mycyber/ps4/`:

- `Ps4Bridge` exposes status only; its safe placeholder returns `NotImplemented`.
- `Ps4RemoteKey` documents the supported key vocabulary: directions, Enter, Back, Options, and PS.
- `Ps4PowerAction` documents Wake and Standby as separate future operations.
- `Ps4CommandResult` defines honest command states; it does not transmit commands.

No PS4 PIN, account ID, registration secret, or console credential is accepted or persisted by this scaffold. No JavaScript interface is injected into WebView yet.

### Device feasibility note

Android 13 by itself does not prove that the required low TCP port can be bound. Recent Android kernels may relax privileged-port restrictions only under additional kernel and Google Play System Update conditions; this must be checked on the actual POCO M4 Pro 4G before choosing the registration implementation. Do not root or flash the user's phone to satisfy this integration.


## Superseding correction: Chiaki port and integration findings (2026-12-19)

The earlier statement that Chiaki Android registration inherits the `ps4-waker` TCP port-987 listener requirement was incorrect. Do not apply that requirement to Chiaki.

Reviewed Momiji/Chiaki source shows:
- PS4 discovery sends to UDP port 987 on the console.
- Chiaki defines its local discovery listener range as UDP 9303–9319.
- The native Chiaki engine exposes registration and wake-up APIs.
- Momiji's RestModeRequest opens a short Remote Play session, sends `gotoBed()`, then disconnects after a short delay.
- Controller key input is part of a Remote Play session; this does not establish an independent standalone remote-key protocol.

The POCO kernel 4.19.191 is therefore not, by itself, a reason to reject Chiaki's Android path or demand Root. Actual compatibility still requires a build and a test on the owner's phone and PS4.

Detailed source review and the integration plan are recorded in `docs/chiaki-android-integration-study.md`.
