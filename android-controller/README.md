# MY CYBER Controller Hub

A separate Android companion app for the MY CYBER shop tablet.

## Firebase configuration

The Firebase Android app is registered with:

- Firebase project: `my-cyber-614bf`
- Android package: `com.kamnder.mycybercontroller`

Copy the downloaded `google-services.json` into:

```
android-controller/app/google-services.json
```

The file is intentionally ignored by Git and must remain local to the build environment. Never add Firebase Admin SDK service-account credentials to this Android app.

## Current status

The Android app now supports Firebase email/password sign-in and enrollment of this tablet when the signed-in account belongs to exactly one shop. It writes a controller presence record under `shops/{shopId}/controllers/{uid}`. If the account belongs to multiple shops, enrollment stops safely rather than choosing one silently. The current activity updates its heartbeat when opened/resumed; a persistent foreground service is not implemented yet.

The app does not yet send commands to Smart TVs or PS4/PS5. TV inventory metadata is separate from pairing. No TV power adapter, command queue, background heartbeat service, or verified standby confirmation is implemented yet. Rest Mode/standby control must be implemented only after a supported control path is verified on the actual device. Never report a command as successful without confirmation from the device.


## Build a debug APK from GitHub (phone-friendly)

1. Open the repository on GitHub and go to **Settings → Secrets and variables → Actions**.
2. Choose **New repository secret**.
3. Set the name to `FIREBASE_ANDROID_JSON`.
4. Paste the full contents of your downloaded `google-services.json` into the secret value. Do not paste it into an issue, chat, or source file.
5. Open **Actions → Build MY CYBER Controller APK → Run workflow** and run it on `feature/production-operations`.
6. When the workflow succeeds, open that run and download the artifact named `my-cyber-controller-debug`. It contains `app-debug.apk`.

This workflow is manual and builds a **debug/test APK only**. It does not publish a production app and does not implement console power control. The Firebase client configuration is injected only during the build and is not committed to the repository.
