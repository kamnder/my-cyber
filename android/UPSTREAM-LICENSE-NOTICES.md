# Upstream notices and integration boundary: Chiaki / Momiji

MY CYBER is evaluating the Chiaki native engine as an optional Android PS4 transport.

Upstream:
- Momiji: https://github.com/yazanj082/momiji
- Chiaki upstream project: https://github.com/streetpea/chiaki-ng
- Momiji license: GNU Affero General Public License v3.0 (AGPL-3.0), as identified by the repository metadata and COPYING file.
- Chiaki source files reviewed in Momiji carry AGPL-3.0-related SPDX notices, including a specific OpenSSL exception marker on some files.

Important:
1. This document is a notice and engineering record, not a legal opinion or a grant of additional rights.
2. Do not copy upstream source into MY CYBER, distribute a linked native binary, or publish a modified application until the exact license texts, copyright notices, dependency licenses, and corresponding-source obligations have been reviewed.
3. If an AGPL-covered work is conveyed in an application, preserve notices and provide the Corresponding Source and required installation/build information as applicable under the license. If a modified network service is operated for users, review AGPL section 13 as well.
4. Keep upstream source and MY CYBER adapter changes clearly identifiable. Do not relicense upstream code as proprietary or MIT.
5. Record the exact upstream commit and every submodule commit before vendoring or building. Do not track a moving main branch for reproducible builds.

Reviewed implementation facts:
- Android JNI loads a native shared library named `chiaki-jni`.
- Momiji's Android build uses externalNativeBuild with CMake and NDK.
- Its CMake graph includes Chiaki native library, Android JNI code, and submodules including mbedTLS, JSON-C, miniupnpc, nanopb, jerasure, gf-complete, and Oboe.
- The MY CYBER PS4 scope is discovery, registration, wake, controller state, and Rest Mode. Audio/video streaming UI and decoders are not product requirements and should be excluded only after verifying the native dependency graph permits it.

No upstream source has been copied into MY CYBER by this change.
