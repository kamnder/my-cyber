# MY CYBER — PS4 Remote

## Approved scope

- First implementation: **PS4 only**. Do not show PS5 devices or claim PS5 support.
- The remote panel belongs inside the selected PS4 device in MY CYBER.
- MY CYBER remains one product. The Android host is part of MY CYBER, not a separate remote-control app and not a tablet hub.
- The phone and PS4 must be reachable on the same local network. The owner has already confirmed that the phone hotspot connection was tested successfully.

## Controls and actual transport semantics

The intended UI contains:
- Wake from Rest Mode.
- Request Rest Mode.
- Direction pad: up, down, left, right.
- Cross, Circle, Square, Triangle, Options and PS where the native controller session supports them.
- Connection/session status and the last command result.

**Important:** Chiaki's controller API sends controller state inside an active Remote Play session. It is not a standalone LAN command endpoint. MY CYBER must establish and manage a Remote Play control session before claiming that directional or face-button input works. Each control needs a press and a release event. Release all held controls on touch-up, page loss, app background, timeout, disconnect and session disposal.

## Verified upstream basis

The pinned Momiji/Chiaki Android source examined for this design is:
- Repository: https://github.com/yazanj082/momiji
- Commit: `43f64532be0363c9281116084dfce0eb4f049eec`
- Version: 1.1.9

The inspected API provides:
- Discovery and PS4 readiness/standby state.
- Registration with an eight-digit PS4 PIN and returned Remote Play key material.
- Wake through `DiscoveryService.wakeup`.
- Controller input through `Session.setControllerState`.
- Rest Mode request through `Session.gotoBed` after Remote Play connection.

The upstream Rest Mode flow opens a short Remote Play session, waits for its connected event, requests Rest Mode, and then disconnects. A successful method return is command acceptance, not independent proof that the console has physically entered Rest Mode.

The Chiaki C core defines CHIAKI_AUDIO_VIDEO_DISABLED and forwards it to the Takion media layer, but the inspected Momiji Kotlin ConnectInfo/JNI wrapper does not expose this setting. Its JNI sessionCreate currently initializes audio/video decoders and outputs unconditionally. MY CYBER must write and validate its own JNI adapter if it wants a control-only session; it cannot simply reuse Momiji's existing Android JNI wrapper and assume media is disabled.

The upstream Kotlin registration API represents PIN as an integer. MY CYBER must collect it as a string, validate exactly eight decimal digits, preserve leading zeroes, then convert only at the adapter boundary.

## Android and network architecture

- A hosted Next.js/Vercel page cannot directly execute Node.js libraries or access the shop's private LAN.
- The native Android host inside MY CYBER owns local network discovery, registration, wake, Remote Play control session and Rest Mode operations.
- The dashboard talks to a narrowly scoped, origin-restricted native bridge.
- The existing `UnavailablePs4Bridge` must remain in place until the native implementation is built and tested. Never return fake success.
- The web-only dashboard must clearly say that PS4 remote control requires the MY CYBER Android host.
- Do not use a Vercel function as a pretend local bridge.

## Credentials and privacy

- Keep registration credentials encrypted in app-private storage using Android Keystore-backed encryption.
- Never put PS4 PINs, registration keys, or credentials in Firestore, Vercel environment variables, browser local storage, source control, analytics, or audit logs.
- Audit only action type, device reference, timestamp, outcome and non-sensitive error details.

## Session automation

- Wake at session start and Rest Mode at session end are optional per-device settings controlled explicitly by the shop owner.
- Extending a session must postpone its scheduled Rest Mode request.
- Starting a new session must cancel the previous pending Rest Mode request.
- A manual command and a timer command must share one serialized command queue per console to avoid races.
- Never send a PS button or Rest Mode request automatically unless the owner enabled the behavior for that device.
- Show pending until the native operation reports its result. If the final physical state cannot be independently verified, label it as a request accepted/unknown rather than confirmed standby.

## Qualification checklist

1. Discover only PS4 devices and read their actual LAN state.
2. Pair using the PS4's official Add Device PIN flow.
3. Verify wake from Rest Mode.
4. Establish and close a short-lived Remote Play control session.
5. Verify each supported controller press and release.
6. Verify Rest Mode request and report command acceptance honestly.
7. Verify credentials survive app restart without leaving app-private storage.
8. Test Wi-Fi loss, changed PS4 IP, duplicate commands, session races, backgrounding and timeouts.
9. Only after all tests pass should MY CYBER expose the controls and timer automation.

## Current status

- Native Android host skeleton and Kotlin contract exist.
- The Kotlin bridge is still a safe `NOT_IMPLEMENTED` placeholder.
- Chiaki source has been researched and pinned in documentation only; it has not been imported.
- No JNI adapter, native library, APK build, deployment or on-device PS4 test has happened.

See [the pinned Chiaki build-feasibility study](chiaki-android-build-feasibility.md) for native dependency and licensing details.
