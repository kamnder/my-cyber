# PS4 Chiaki Android: verified command and dependency map

Pinned upstream: `yazanj082/momiji` at `43f64532be0363c9281116084dfce0eb4f049eec` (Momiji 1.1.9 / Chiaki 1.9.9).
This document records source inspection only. It is not an imported source tree, a compiled native library, or a verified device implementation.

## Verified behavior from the pinned source

### Discovery and wake
- `DiscoveryManager` uses Chiaki's `DiscoveryService` and broadcasts discovery to `255.255.255.255:987`.
- The native discovery service receives discovered consoles and exposes a wake-up operation.
- Wake-up converts the stored registration key to the numeric credential expected by Chiaki, then calls `DiscoveryService.wakeup(...)`.
- This is a local-network operation; the MY CYBER Android host must be on a network that can reach the PS4. A cloud-hosted Next.js page cannot do this by itself.

### Pairing / registration
- Pairing is a separate registration flow, not the same thing as discovery.
- The pinned Kotlin API models the local registration input as PS4 target, host address, broadcast flag, optional PSN identifiers, and a numeric PIN. MY CYBER's bridge contract accepts the PIN as an 8-digit string so leading zeroes are preserved; the native adapter must validate exactly eight decimal digits before converting it to the integer expected by Chiaki. PSN account identifiers remain optional and are not part of the first local-pairing UI.
- The inspected upstream registration view model constructs a native `Regist` object, receives a `RegistEventSuccess`, and saves the resulting registered host credentials locally.
- MY CYBER must implement a clear first-time pairing screen and store the registration key only in Android app-private encrypted storage. Never put it in Firestore, Vercel, web localStorage, analytics, or logs.
- Do not assume a PS4 can be controlled until a valid registration has completed.

### Standby / Rest Mode
- Upstream `RestModeRequest` creates a short Remote Play `Session`, waits for `ConnectedEvent`, calls `session.gotoBed()`, then disconnects.
- Therefore standby is not a simple independent UDP wake packet. It requires a valid registered `ConnectInfo` and a successful short Remote Play connection.
- Upstream treats the command as accepted when `gotoBed()` returns success; the console then closes the session itself. MY CYBER should report command acceptance separately from independently confirmed final console power state.

### Controller buttons
- Upstream `ControllerState` includes D-pad, Cross, Moon/Circle, Box/Square, Pyramid/Triangle, Options, Share, Touchpad, and PS button bits.
- These are sent through an active Remote Play session via `sessionSetControllerState`; they are not demonstrated as a standalone LAN key-control channel.
- A MY CYBER on-screen remote therefore needs an active session while the user is pressing controls. Press and release must both be sent, and all buttons must be released on focus loss, disconnect, timeout, or app backgrounding.
- The session API also contains video/audio pipeline hooks. A remote-only session still needs a deliberately designed native session adapter; simply copying a few Kotlin button constants will not create a working remote.

## Build/dependency implications discovered

- Momiji's `android/app/CMakeLists.txt` builds `chiaki-jni` with video decoder, audio decoder/output, haptics output, and Oboe sources. It is not a minimal remote-only JNI target.
- Root CMake adds `third-party`, `lib`, tests, and Android targets. The Chiaki library CMake includes session, discovery, registration, crypto, networking, controller, FEC, and generated protobuf code.
- Android dependency setup includes JSON-C, curl with WebSocket support, mbedTLS configuration for curl, nanopb, Jerasure/gf-complete, and Opus. miniupnpc is conditional on RUDP. The full upstream Android build also has the Oboe dependency for audio.
- A reduced adapter may be possible, but it must be proven by tracing the actual link dependencies and compiling. Do not just disable dependencies based on names: the session code may reference them even when MY CYBER does not display video/audio.
- The JNI file imports session, discovery service, registration, orientation, and time APIs. It is a broad streaming JNI layer, not a small reusable remote-control wrapper.

## MY CYBER implementation sequence

1. Finish the exact source/license inventory and decide whether to use a pinned upstream submodule or a reviewed source snapshot.
2. Build a minimal Android native target that exposes only the operations MY CYBER needs: discovery, registration, wake, temporary Rest Mode request, and an active controller session.
3. Add a MY CYBER-owned JNI/Kotlin adapter implementing the existing `Ps4Bridge` contract. Keep upstream code isolated; retain all copyright and license notices.
4. Add encrypted local registration storage and explicit user consent for automatic wake/standby per console.
5. Add a WebView bridge with strict origin checks and typed allow-listed commands; do not expose arbitrary native methods.
6. Test on a real PS4 and Android phone: discovery, pairing, wake from Rest Mode, standby request, controller press/release, reconnect, network change, app backgrounding, and timer extension/cancellation.
7. Only after these tests pass, connect the session timer to the bridge. A session extension must cancel/defer the scheduled standby command; a new session must invalidate any old pending standby command.

## Current boundary (updated 2026-12-20)
- The pinned Momiji/Chiaki source is included as a Git submodule reference and the Android CMake target now builds the Chiaki protocol core without Momiji's Android media/JNI layer.
- MY CYBER carries a reviewed control-only variant of `lib/src/streamconnection.c` at `patches/streamconnection-control-only.c`. CMake copies this source into the pinned submodule before building. In control-only mode it skips audio, haptics and video receiver allocation, skips audio-header/video-resolution decoding and microphone setup, discards AV payloads after protocol decryption, and retains the Takion handshake, BANG/ECDH, STREAMINFOACK, CONTROLLERCONNECTION, feedback sender and heartbeat path.
- The native JNI adapter currently exposes bounded PS4 discovery only. The Kotlin `Ps4Bridge` used by the command executor remains `UnavailablePs4Bridge`; pairing, wake, active controller session and Rest Mode are not yet connected to native Chiaki APIs.
- GitHub Actions run `50570534456` passed all three jobs (host unit tests, native core build, validation). A follow-up control-only safety fix is committed as `654b0e4b871d1a6ae8e8561b33b4cd72b3b7a36c`; its CI run is pending/in progress.
- These are source/build checks only. No physical PS4 pairing, wake, standby, controller input, or remote-network test has passed. No APK, production deployment, or merge to `main` has been created.
