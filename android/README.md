# MY CYBER Android host

This is the first-party Android phone host for the existing MY CYBER dashboard.
It is not the retired tablet hub and it does not create a separate remote app.

## Current state

- Native Android project skeleton exists.
- The app loads only a configured HTTPS MY CYBER origin.
- No PS4 pairing, credentials, socket transport, or remote commands are exposed yet.
- No fake remote status is shown. Do not describe PS4 control as working until the no-root protocol and device tests pass.

## Build configuration

Use Android Gradle Plugin 8.7.3, Kotlin 2.0.21, JDK 17, and Android SDK 35.
Set the approved dashboard origin with a Gradle property, for example:

```bash
./gradlew :app:assembleDebug -PMY_CYBER_URL=https://YOUR-APPROVED-HOST
```

The URL must be HTTPS. Do not place Firebase admin credentials, PS4 PINs, or registration credentials in build configuration or source control.

## Next engineering gate

Implement and test PS4 registration on an ordinary unrooted Android phone before adding any JavaScript bridge methods or live remote controls.
