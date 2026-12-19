# PS4 transport upstream baseline

Audit date: 2026-12-19

## Selected upstream snapshot

- Repository: https://github.com/yazanj082/momiji
- Branch at audit: `main`
- Exact audited commit: `43f64532be0363c9281116084dfce0eb4f049eec`
- Upstream release identity in that commit: Momiji 1.1.9
- Repository size reported by GitHub: approximately 53 MB (before submodule working trees).

This commit is recorded as a research baseline only. MY CYBER does not yet vendor it, link it, or ship any of its binaries.

## Build facts verified at the pinned commit

- Android Gradle Plugin: 8.10.1
- Kotlin Gradle plugin: 1.9.22
- Android NDK: 26.1.10909125
- CMake: 3.22.1
- compileSdk / targetSdk: 36
- Minimum Android API: 24
- Native build is rooted at the repository-level CMakeLists.txt, not only android/app/CMakeLists.txt.
- The Android JNI target is named `chiaki-jni` and links `chiaki-lib`.
- The upstream Android CMake file also compiles audio/video/haptics code and adds Oboe. It is not a ready-made minimal remote-control-only target.

## Required source graph

The pinned `.gitmodules` lists these dependencies:

- `third-party/nanopb`
- `third-party/jerasure`
- `third-party/gf-complete`
- `android/app/src/main/cpp/oboe`
- `third-party/curl`
- `third-party/cpp-steam-tools`
- `third-party/mbedtls`
- `third-party/json-c`
- `third-party/miniupnp`
- `test/munit`
- `switch/borealis`

The GitHub file view confirms the submodule URLs but does not expose all gitlink object IDs in the retrieved file content. Therefore this record does NOT claim that every submodule revision has been pinned or fetched. A reproducible native build must capture each gitlink SHA from the exact upstream commit before source acquisition.

## License gate

The pinned upstream README states AGPL-3.0 with an OpenSSL exception and points to COPYING and LICENSES. This is not compatible with treating the combined upstream-derived application as closed proprietary code without a careful license-compliance plan. Before distribution or network deployment of a modified/combined covered work:

1. Review the exact license of every source file and submodule, including exceptions.
2. Preserve copyright and license notices.
3. Decide how MY CYBER will provide Corresponding Source and build/install information where required.
4. Keep upstream and MY CYBER-authored changes clearly separated.
5. Do not represent the resulting combined work as proprietary-only.

This is an engineering compliance gate, not legal advice.

## MY CYBER implementation boundary

The first supported product target remains PS4 only.

- Discovery and wake should use Chiaki's native APIs.
- Registration credentials must remain in Android app-private encrypted storage.
- Directional and controller keys are sent only through a real Remote Play control session if that is what the protocol requires.
- Rest Mode is a separate operation: the audited Momiji implementation opens a short Remote Play session and invokes `gotoBed()` after connection. It must not be represented as a simple UDP power-off command.
- The MY CYBER dashboard must receive a confirmed native result, not a success state inferred from dispatching a request.
- The normal website must not pretend it can access the phone's private LAN or native PS4 transport.

## Next gate before native code

1. Obtain the exact upstream commit and all submodule gitlink SHAs as a complete source snapshot.
2. Inventory source files and dependency licenses.
3. Determine whether a smaller Chiaki-only CMake target can be built without importing streaming UI/audio/video components.
4. Add the native build graph and JNI adapter together, against real source paths.
5. Build and test on an ordinary, unrooted Android phone before exposing bridge methods.

Do not create placeholder CMake paths, copy Kotlin wrappers without their native engine, build an APK, install it, or publish/deploy it as part of this audit.
