# MY CYBER Android host

This is the first-party Android phone host for the existing MY CYBER dashboard.
It is not the retired tablet hub and it does not create a separate remote app.

## Current state

- Native Android project skeleton exists.
- The app loads only a configured HTTPS MY CYBER origin.
- Firebase Android Auth/Firestore SDKs and a user-scoped remote-command queue adapter are now present. The adapter listens only for commands addressed to the signed-in agent UID, atomically claims queued commands, and records terminal acknowledgements.
- The Android agent is not yet wired to an authentication screen, foreground service, or the native PS4 bridge; therefore no commands are currently consumed or executed.
- The PS4 bridge remains a safe unavailable placeholder.
- A first-party controller-state model maps supported remote keys to Chiaki DualShock 4 bit masks, releases held keys safely, and validates eight-digit pairing PINs without losing leading zeroes.
- Unit tests cover the key masks, release behavior, and PIN validation; GitHub Actions runs these Android host unit tests.
- No PS4 pairing, credentials, socket transport, Remote Play session, or live command execution are integrated yet.
- Do not describe PS4 control as working until the native adapter builds and passes on-device tests.

## Build configuration

Use Android Gradle Plugin 8.7.3, Kotlin 2.0.21, JDK 17, and Android SDK 35.
Register an Android app in Firebase project `my-cyber-614bf` and supply its Android App ID (not the web App ID) as `FIREBASE_ANDROID_APP_ID`. Set the approved dashboard origin with Gradle properties, for example:

```bash
./gradlew :app:assembleDebug -PMY_CYBER_URL=https://YOUR-APPROVED-HOST -PFIREBASE_ANDROID_APP_ID=1:PROJECT_NUMBER:android:ANDROID_APP_ID
```

The URL must be HTTPS. Do not place Firebase admin credentials, PS4 PINs, or registration credentials in build configuration or source control.

## PS4 native integration

The researched upstream is Momiji/Chiaki 1.1.9 at commit `43f64532be0363c9281116084dfce0eb4f049eec`. Its controller keys require a live Remote Play session; Rest Mode is also requested through a connected session. The Chiaki C core has an audio/video-disabled mode, but Momiji's Android Kotlin/JNI wrapper does not expose it and unconditionally initializes media decoder/output objects. A first-party MY CYBER JNI adapter must expose the core flag and omit unused media objects, then pass a clean build and real-device tests before integration.

See `../docs/chiaki-android-build-feasibility.md` and `../docs/ps4-remote-integration.md`.

## Next engineering gate

Prepare the native dependency/build target and prove it compiles for Android before adding JavaScript bridge methods or live remote controls. Preserve AGPL-3.0/OpenSSL-exception and third-party license obligations.
