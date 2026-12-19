# Chiaki JNI extraction notes

Audit date: 2026-12-19
Upstream: `yazanj082/momiji`
Audited commit: `43f64532be0363c9281116084dfce0eb4f049eec`

## What source inspection confirmed

The upstream JNI translation unit `android/app/src/main/cpp/chiaki-jni.c` is not a small power/discovery adapter. It includes and references:

- Chiaki session and controller APIs
- Discovery service and wake-up APIs
- Registration APIs
- Android video decoder, audio decoder/output, haptics output and logging adapters
- Session event callbacks, controller state fields, and JNI object contracts

The upstream Android CMake target compiles the video/audio/haptics support files and links Oboe. Removing those files from the target without first extracting and compiling a dedicated JNI translation unit would leave unresolved includes/symbols and could silently break session lifecycle handling.

The JNI file itself contains usable native entry points for:
- discovery service creation/disposal and wake-up
- registration start/stop/free
- Remote Play session creation and lifecycle

However, these functions are embedded in a large application JNI layer with Kotlin class-name/signature assumptions. They are not a stable standalone library API that MY CYBER can call directly.

## Critical media-disabled session finding (verified against upstream source)

 The pinned upstream Chiaki core exposes `ChiakiConnectInfo.audio_video_disabled`. The values are defined in `lib/include/chiaki/takion.h`, including `CHIAKI_AUDIO_VIDEO_DISABLED`, and `session.c` copies this flag into the session and forwards it to Takion.

The flag already has a useful effect in `lib/src/takion.c`: `takion_handle_packet_av()` drops video packets and ordinary audio packets when their respective disable bits are set. However, this is not yet a complete control-only implementation:

- `lib/src/streamconnection.c`, in `chiaki_stream_connection_run()`, unconditionally creates audio, haptics and video receiver objects before connecting Takion.
- `stream_connection_takion_data_expect_streaminfo()` still decodes the audio header and video resolution headers, then calls the audio/video receiver setup functions.
- `stream_connection_takion_av()` assumes receiver objects exist for any AV event. The Takion parser can still pass haptics audio packets when audio is disabled, so the callback needs an explicit null-safe/drop policy too.
- The controller feedback sender, control protobuf handling, heartbeat and disconnect lifecycle are separate from media receivers and should be preserved.
- The upstream Momiji JNI session creation also initializes Android audio/video/haptics objects unconditionally.

The first MY CYBER native patch should therefore: derive a `control_only` condition from both disable bits; skip all three receiver allocations; skip media-header/resolution decoding and microphone setup while still sending STREAMINFOACK and CONTROLLERCONNECTION; make AV callbacks safely ignore media when receivers are absent; and guard cleanup for absent receivers. It must retain Takion connect, BANG/ECDH, controller feedback, heartbeat and disconnect. This is a source-level modification to the AGPL-covered Chiaki-derived code, not a Gradle flag.

Do not claim that this mode works until a native build and console test prove all of the following: PS4 registration, session reaches Connected, controller press/release works, Rest Mode request succeeds, and the session exits cleanly without creating Android media decoder/output objects.

## Recommended extraction boundary

Create a MY CYBER-owned JNI adapter in a separate translation unit, using only the upstream public Chiaki headers and documented native functions needed for:

1. Chiaki library init/fini and error conversion.
2. PS4 discovery service start/stop, discovery callbacks and wake-up.
3. PS4 registration start/cancel/completion.
4. Short-lived Remote Play session lifecycle for Rest Mode and controller input.
5. Controller state send/release, with every key-up guaranteed on cancellation, timeout, app pause and connection loss.

Keep all video/audio decoding and rendering out of the first MY CYBER target only after the selected Chiaki library target is shown not to require those symbols. Do not copy the entire upstream JNI file and then delete decoder code by guesswork.

## Build/dependency findings

The pinned upstream root CMake configuration builds the full `lib` target and its `third-party` tree. The Chiaki core's Android CMake path is not dependency-free: the inspected CMake files include protobuf/nanopb, Jerasure/gf-complete, curl with WebSocket support, JSON-C, OpenSSL/mbedTLS selection and optional Opus. Some dependencies are fetched by CMake at configure time; others are expected as submodules.

This means a submodule pointer alone is not a reproducible native build. Before enabling Gradle `externalNativeBuild`, pin and initialize every dependency actually selected by the Android configuration, record licenses, and make CI fetch recursive submodules. Prefer disabling unused optional features only where the source dependency graph proves they are not needed; do not remove core protocol dependencies speculatively.

## Critical behavior constraints

- Discovery must hold and release Android Wi-Fi multicast resources correctly where required by the selected transport.
- A wake request is not a confirmation that the console is awake; report the actual discovery/session state.
- A controller key is a press/release pair, not a one-shot click. Release all held keys if the WebView loses focus or the native session disconnects.
- Rest Mode uses a short Remote Play session and the native `gotoBed()` operation. Do not send it at the same time as a new/extended session.
- Native callbacks must be marshalled safely to the Android main thread before updating WebView UI.
- Registration keys, PSN account identifiers and PINs must never be written to logs, Firestore, Vercel, or WebView storage.

## Current MY CYBER status (updated 2026-12-20)

The initial native build boundary and a MY CYBER-owned JNI discovery adapter are now present:

- `android/app/src/main/cpp/CMakeLists.txt` builds the pinned Chiaki protocol core and `mycyber-ps4` shared library.
- `chiaki_bridge.cpp` performs bounded PS4-only SRCH discovery and returns structured JSON. It does not register, wake, start Remote Play, send controller input, or request Rest Mode.
- `NativePs4Engine.kt` exposes native core status and discovery; `ChiakiPs4Bridge.kt` wraps discovery on a worker thread and parses results.
- Kotlin parser tests cover valid results, malformed entries, failed native responses and malformed JSON.
- GitHub Actions run 104 passed validation, Android host unit tests and Android native core build.

The bridge is not yet connected to the WebView, Firebase command listener, or an Android foreground service. The Firebase Android configuration still requires a real Android app registration ID; the web app ID is not interchangeable. The command executor currently receives NOT_IMPLEMENTED for pairing, wake, controller input and Rest Mode because those transports are not complete.

A CI pass proves compilation and automated tests only. It does not prove discovery on a physical LAN, successful registration, a connected Remote Play session, or actual console standby.

## Next implementation batch: control-only Remote Play

1. Extract the minimal registration and Remote Play lifecycle into a MY CYBER-owned JNI adapter using the pinned public Chiaki APIs; do not copy the full Momiji Android media JNI layer.
2. Implement the source-level control-only patch described above. Preserve STREAMINFOACK, CONTROLLERCONNECTION, Takion connect/BANG/ECDH, controller feedback, heartbeat and disconnect while avoiding media receiver allocation and Android media objects.
3. Add native lifecycle tests and Kotlin tests for registration state, connection transitions, key down/up pairing, release-all on cancellation/background/disconnect, timeout and disposal.
4. Keep wake and Rest Mode disabled until registration credentials are safely stored locally and the short-session Rest Mode flow is implemented.
5. Only after the native flows are complete, add an authenticated Android host coordinator/foreground service. It must bind the listener to the signed-in member UID and selected shop, stop on sign-out, and never acknowledge success before the native operation reports completion.
6. Only then add the origin-restricted WebView bridge and dashboard controls.

## Control-only source audit (pinned upstream)

The pinned Chiaki source was re-read directly at the recorded Momiji commit. The control-only patch has a concrete, bounded scope:

- `ChiakiDisableAudioVideo` is a bitmask: audio-disabled is bit 0, video-disabled is bit 1, and both-disabled is value 3. MY CYBER must set both bits for this mode.
- `chiaki_stream_connection_run()` currently allocates audio, haptics and video receivers before Takion connects. In control-only mode all three allocations must be skipped, while the normal media path remains unchanged for non-control-only sessions.
- `stream_connection_takion_data_expect_streaminfo()` currently binds protobuf decode callbacks for the audio header and video resolutions, then dereferences both receivers. The control-only decoder must still validate the outer STREAMINFO message, but must not decode/setup media; it must still send STREAMINFOACK and CONTROLLERCONNECTION. It must skip microphone enablement because no microphone/audio path is created.
- `stream_connection_takion_av()` currently decrypts then unconditionally dispatches to a receiver. For control-only, AV packets should be safely discarded after required protocol handling; no null receiver may be dereferenced.
- Cleanup labels currently call receiver-free functions unconditionally. Each free must be guarded for a non-null receiver, including partial initialization failures.
- Feedback sender initialization, CONNECTED event, controller-state updates, heartbeat, disconnect handling, Takion handshake and cryptographic setup remain required. The MY CYBER controller layer must still guarantee release-all on every exit path.
- The current LaunchSpec uses the selected video profile. Keep a valid protocol profile even though local media receivers are disabled; do not set a zero/invalid profile as a shortcut.

This audit is source inspection, not proof of a working control-only session. Implement the patch as a narrowly scoped, reproducible patch against the pinned submodule revision, and add regression tests for both ordinary media mode and control-only mode before wiring it into the app.

## Exit criteria before enabling remote controls

- Reproducible native build with pinned submodule/dependency revisions and license notices.
- Registration and Remote Play lifecycle compile and pass automated tests.
- Control-only mode creates no Android audio/video decoder, output or microphone objects.
- On-device tests on an unrooted Android host: PS4 discovery, registration, connected event, press/release, release-all, Rest Mode and clean disconnect.
- Security review of local credential storage, Firebase command authorization/expiry, foreground-service lifecycle and WebView origin checks.
- No UI or cloud path may advertise a function as available while its native bridge returns NOT_IMPLEMENTED.
