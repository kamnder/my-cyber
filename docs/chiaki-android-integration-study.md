# Chiaki Android integration study for MY CYBER

Date: 2026-12-19

## Decision

Use the Android-native Chiaki engine as the technical basis to investigate PS4 discovery, registration, wake-up, Remote Play controller input, and Rest Mode. Do not embed the Momiji application or its UI. Do not keep the Node.js `ps4-waker` port-987 registration assumption as the primary design.

## Findings from upstream source

Reviewed Momiji source files:
- `android/app/build.gradle`: Android Gradle Plugin project with NDK 26.1.10909125, CMake 3.22.1, externalNativeBuild, native CMake options, and Android 7+ stated in its README.
- `android/app/CMakeLists.txt`: builds `chiaki-jni` and links `chiaki-lib`; the native engine is built from the repository CMake project.
- `android/app/src/main/java/com/metallic/chiaki/discovery/DiscoveryManager.kt`: uses Chiaki's native DiscoveryService, broadcasts discovery to PS4 UDP 987, and invokes native wakeup with the registration key.
- `android/app/src/main/java/com/metallic/chiaki/session/RestModeRequest.kt`: requests Rest Mode by opening a Remote Play session in the background, calling `gotoBed()` after ConnectedEvent, then waiting briefly and disconnecting. It reports a Boolean result and retries when the console reports Remote Play in use.
- `lib/include/chiaki/discovery.h`: PS4 discovery destination port 987; local discovery listener range 9303–9319; native wakeup API.
- `lib/include/chiaki/regist.h`: native registration API and registered-host credential structure.
- `lib/include/chiaki/controller.h`: controller button bitmasks include Cross, Circle/Moon, Square/Box, Triangle/Pyramid, D-pad, Options, Share, Touchpad, and PS.

## Important correction: privileged port

The PS4 discovery destination UDP port 987 is not evidence that the Android phone must bind its own local socket to TCP 987. Chiaki's discovery header explicitly defines a local discovery port range of 9303–9319. Therefore the earlier `ps4-waker`-specific TCP 987 registration concern must not be generalized to Chiaki's native Android implementation. The POCO kernel version 4.19.191 alone does not establish that Chiaki discovery/registration will fail or require root.

## What this enables — and what it does not prove

- Discovery and wake-up are implemented in Chiaki's native engine and Android wrapper.
- Registration is implemented in the native engine and surfaced through Android registration workflow.
- Controller input is supported inside an active Remote Play session. This is not proof of a standalone LAN remote-key channel that works without a Remote Play session.
- Rest Mode request is implemented as a short background Remote Play session followed by `gotoBed()`; it is not a simple independent power-off packet.
- Wake-up and Rest Mode request are different operations and need separate acknowledgement handling.
- The app still needs actual tests with this owner's PS4 and POCO phone/hotspot before claiming compatibility.

## Proposed MY CYBER integration

1. Keep the existing MY CYBER Android host app and web dashboard.
2. Build only the minimum required native Chiaki engine/API surface, not the Momiji UI, video decoder, audio output, or full streaming screen unless required by dependencies.
3. Expose a narrow origin-restricted bridge to the MY CYBER dashboard:
   - discover PS4
   - pair/register PS4 using user-provided PSN account ID and console PIN
   - wake from Rest Mode
   - start a short control session and send supported keys
   - request Rest Mode
   - return explicit state and command acknowledgement
4. Store registration material only in Android app-private encrypted storage. Do not send account IDs, PINs, registration keys, or credentials to Firestore, Vercel, browser storage, logs, or analytics.
5. For directional/remote keys, use a short-lived Remote Play control session if required by the Chiaki protocol. Do not present keys as standalone remote commands unless independently proven.
6. Keep web-only MY CYBER controls unavailable unless the first-party Android bridge is present.

## Build and licensing constraints

Momiji's Android build is not a small Gradle dependency: it uses an NDK/CMake native build, a Chiaki source tree and submodules, plus pinned native dependencies and build options. Copying only its Kotlin files will not work. The MY CYBER Android skeleton currently has no NDK/CMake integration or Chiaki source tree.

Momiji identifies its project as AGPL-3.0 (with an OpenSSL exception). Chiaki source also carries AGPL-3.0-related notices. Before copying, modifying, linking, or distributing these components in MY CYBER, preserve notices and review the exact license obligations, including providing corresponding source to recipients when required. Prefer a separately reviewable integration with clear source publication plan; do not silently relicense upstream code.

## Next engineering batch

- Add a typed, honest Kotlin API contract for discovery, pairing, wake, controller input, and Rest Mode.
- Keep its implementation unavailable until the Chiaki native source, JNI wrapper, license notices, and build are integrated and tested.
- Add native CMake/NDK integration only together with the actual pinned source/submodules; do not add a CMake file that references missing sources.
- Do not build an APK, install it, publish it, deploy Vercel production, or merge to main without separate approval.

## References

- Momiji source and build instructions: https://github.com/yazanj082/momiji
- Momiji Android Gradle build: https://github.com/yazanj082/momiji/blob/main/android/app/build.gradle
- Momiji CMake JNI target: https://github.com/yazanj082/momiji/blob/main/android/app/CMakeLists.txt
- Chiaki discovery API: https://github.com/yazanj082/momiji/blob/main/lib/include/chiaki/discovery.h
- Chiaki registration API: https://github.com/yazanj082/momiji/blob/main/lib/include/chiaki/regist.h
- Chiaki controller API: https://github.com/yazanj082/momiji/blob/main/lib/include/chiaki/controller.h
- Momiji license and project notes: https://github.com/yazanj082/momiji
- Chiaki Android availability and license: https://f-droid.org/packages/com.metallic.chiaki/
