# Upstream notices and integration boundary: Chiaki / Momiji

MY CYBER is evaluating the Chiaki native engine as the Android PS4 transport. No upstream source has been copied or linked into a MY CYBER binary yet.

## Exact source baseline inspected

- Repository: https://github.com/yazanj082/momiji
- Revision: `43f64532be0363c9281116084dfce0eb4f049eec`
- Version: Momiji 1.1.9
- Root license file: `COPYING`
- Duplicate license path: `LICENSES/AGPL-3.0-only-OpenSSL.txt`
- Separate Qualcomm shader notice: `LICENSES/BSD-3-Clause.txt`

The pinned Momiji source identifies GNU Affero General Public License v3.0 with an OpenSSL exception. The BSD-3-Clause notice applies to the Qualcomm Snapdragon Game Super Resolution shader, not as a replacement license for Chiaki.

## Required compliance before distribution

1. This file is an engineering notice, not legal advice or a grant of additional rights.
2. Do not distribute a linked native binary, APK, or modified covered application until exact license texts, copyright notices, all dependency licenses, and corresponding-source obligations have been reviewed.
3. If an AGPL-covered work is conveyed in an application, preserve notices and provide the Corresponding Source and required installation/build information as applicable under the license. If a modified network service is operated for users, review AGPL section 13 as well.
4. Keep upstream source and MY CYBER adapter changes clearly identifiable. Do not relicense upstream code as proprietary or MIT.
5. Preserve the exact upstream commit and every submodule commit for reproducible builds.
6. Review each nested dependency's own license and notice independently; the root AGPL notice does not replace third-party notices.

## Reviewed implementation facts

- Android JNI loads a native shared library named `chiaki-jni`.
- Momiji's Android build uses externalNativeBuild with CMake and NDK.
- The upstream Android CMake target currently compiles its JNI translation unit plus audio, video, haptics, logging, and Oboe components.
- The root CMake graph includes Chiaki core and third-party dependencies. The inspected options and submodule list include Opus, mbedTLS/OpenSSL alternatives, curl/WebSocket, JSON-C, nanopb, Jerasure/gf-complete, miniupnp and Oboe.
- The upstream controller API sends keys through an active Remote Play session; Rest Mode is requested after a session connects.
- MY CYBER has not yet imported the source, built a native library, or tested any PS4 command.

## Related engineering records

- `docs/chiaki-android-build-feasibility.md`
- `docs/chiaki-submodule-pins.md`
- `docs/ps4-chiaki-command-dependency-map.md`
- `docs/ps4-remote-integration.md`
