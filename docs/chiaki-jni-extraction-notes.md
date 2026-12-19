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

The pinned upstream Chiaki core exposes `ChiakiConnectInfo.audio_video_disabled`. The values are defined in `lib/include/chiaki/takion.h`, including `CHIAKI_AUDIO_VIDEO_DISABLED`, and `session.c` copies this flag into the session and forwards it to Takion. Takion documents that disabled media is not processed beyond basic acknowledgement.

That flag alone does **not** make the existing session path a lightweight control-only implementation:

- `lib/src/streamconnection.c`, in `chiaki_stream_connection_run()`, unconditionally creates an audio receiver, haptics receiver and video receiver before connecting Takion.
- The same function later starts the normal stream-info and feedback lifecycle.
- Therefore merely setting `audio_video_disabled = CHIAKI_AUDIO_VIDEO_DISABLED` does not avoid the decoder/receiver allocation path in this upstream revision.
- The upstream Momiji JNI session creation also initializes Android audio/video/haptics objects.

A proper control-only extraction must first change or wrap the stream-connection lifecycle so that it does not instantiate media receivers when both media flags are disabled, while retaining the Takion control/data channel, handshake, stream-info negotiation, feedback/controller channel, heartbeat and orderly disconnect. This is a source-level modification to the AGPL-covered Chiaki-derived code, not a Gradle flag.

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

## Current MY CYBER status

The Kotlin `Ps4Bridge` interface remains an honest contract backed by `UnavailablePs4Bridge`. No native library, JNI adapter, registration flow, socket discovery, or working remote command has been integrated yet.

## Exit criteria for the next implementation batch

- Complete source snapshot with all submodule gitlink SHAs recorded.
- License inventory for Chiaki and every selected dependency.
- A compiling minimal native library target.
- A compiling MY CYBER JNI adapter with unit-level lifecycle tests.
- On-device tests on an unrooted Android phone: discovery, registration, wake, Remote Play control input, key release, and Rest Mode.
- Only then wire the origin-restricted WebView bridge and dashboard controls.
