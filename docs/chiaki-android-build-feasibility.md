# PS4 Chiaki Android build feasibility

## Pinned upstream examined

- Upstream: https://github.com/yazanj082/momiji
- Exact source revision: `43f64532be0363c9281116084dfce0eb4f049eec` (Momiji 1.1.9)
- Chiaki Kotlin API: `android/app/src/main/java/com/metallic/chiaki/lib/Chiaki.kt`
- Android CMake entry: `android/app/CMakeLists.txt`
- Root CMake entry: `CMakeLists.txt`

A Git submodule reference is pinned at `third_party/momiji-chiaki-reference` to this exact revision. It is a source reference only: nested submodules are not initialized automatically, it is not wired into Gradle/CMake, and it is not a successful build or tested implementation.

## What the pinned API proves

- Discovery reports PS4 state, host address, host name and protocol information. PS5 must be filtered out for this product scope.
- Registration uses `RegistInfo` and returns a `RegistHost` containing the Remote Play registration key material. The PIN is an integer in the upstream API, so MY CYBER must accept exactly eight decimal digits as a string first, preserving leading zeroes, then validate and convert it.
- Wake is exposed through `DiscoveryService.wakeup(...)`.
- Remote controller input is sent through `Session.setControllerState(...)`, and the controller bit masks include D-pad, Cross, Circle, Square, Triangle, Options and PS.
- The controller input is not a standalone LAN key packet. It belongs to a live Remote Play `Session`. MY CYBER must keep a short-lived control session while the remote panel is active, or open one on demand, and send both press and release states.
- Rest Mode is requested with `Session.gotoBed()` after the session has connected. Momiji's `RestModeRequest` follows this short-session pattern. A successful API return means the request was accepted by the session, not that an independently verified physical state change has already occurred.

## Build-size and dependency reality

The upstream Android CMake target currently compiles a 55 KB JNI translation unit plus video decoder, audio decoder/output, haptics output, logging, and Oboe. Its JNI sessionCreate path unconditionally initializes the video decoder, audio decoder, audio output, and haptics output. The upstream Kotlin ConnectInfo also does not expose the C core's audio_video_disabled flag. That is the full streaming client path, not a ready-made lightweight remote-control library.

The root Chiaki CMake project adds the third-party tree and Chiaki core library. Its options show dependencies/features including Opus, mbedTLS or OpenSSL, curl with WebSocket support, nanopb, Jerasure/gf-complete, JSON-C and optional miniupnp; the pinned repository also declares Oboe and other submodules. Therefore simply copying the Android CMake file would pull in a larger stack than MY CYBER needs.

The Chiaki C core has a CHIAKI_AUDIO_VIDEO_DISABLED mode, passed through ChiakiConnectInfo.audio_video_disabled into the Takion stream layer; the stream layer documents that disabled media is not processed beyond basic acknowledgement. However, Momiji's existing JNI wrapper does not expose this flag and still allocates Android audio/video/haptics decoder/output objects. A first-party MY CYBER JNI adapter could investigate using the core disable flag and omitting those Android media objects, but it must also preserve the control-channel/session lifecycle and be validated against a real PS4. Do not claim a lightweight control-only session until a clean Android NDK build and device test prove it.

## Licensing gate

Momiji/Chiaki is distributed under AGPL-3.0 with an OpenSSL exception. The upstream repository contains the full license text in `COPYING` and `LICENSES/AGPL-3.0-only-OpenSSL.txt`; it also carries a BSD-3-Clause notice for a separate Qualcomm shader. Its `.gitmodules` lists additional third-party components, each of which needs its own notice/license review before any source or binary is conveyed.

The owner accepted proceeding on the AGPL route. This does not remove the obligations: before distributing an APK or offering a modified covered work over a network, preserve required notices, provide the corresponding source and build/install scripts as required by the applicable AGPL terms, and review the OpenSSL exception and every bundled dependency notice. This is an engineering checklist, not legal advice.

## MY CYBER implementation sequence

1. Keep PS4-only filtering and the current safe `UnavailablePs4Bridge` until native integration is real.
2. Extract a first-party JNI adapter around discovery, registration, wake, Remote Play session lifecycle, controller state press/release, and Rest Mode request.
3. Avoid importing Momiji's app UI, streaming screens, PSN sign-in UX, or unrelated product features.
4. Determine whether the required native core can be built without linking audio/video output components; keep all required protocol dependencies pinned.
5. Add lifecycle-safe press/release handling: release every held key on pointer-up, page loss, app background, timeout, disconnect, and session disposal.
6. Store registration secrets only in app-private encrypted storage backed by Android Keystore. Never send them to Firestore, Vercel, browser storage, logs, analytics, or audit events.
7. Build and run automated JNI/Kotlin tests, then test on the owner's ordinary unrooted Android phone and one PS4 on the same local network.
8. Only after successful on-device tests expose the web dashboard bridge and timer automation.

## Current verified status

- Upstream API and CMake were inspected at the exact pinned commit.
- The existing MY CYBER Kotlin bridge remains a safe unavailable placeholder.
- No Chiaki source has been imported into MY CYBER.
- No JNI adapter or native library has been written or compiled.
- No APK has been built or installed, and no PS4 command has been tested from MY CYBER.
