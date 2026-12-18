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

This is the initial Android project scaffold only. Firebase Auth/Firestore dependencies are declared, but sign-in, device enrollment, persistent timer execution, command polling, and console control are not implemented yet.

The app does not currently send commands to PS4/PS5. Rest Mode control must be implemented only after a supported control path is verified on the actual consoles. Never report a command as successful without confirmation from the console.


## Build a debug APK from GitHub (phone-friendly)

1. Open the repository on GitHub and go to **Settings → Secrets and variables → Actions**.
2. Choose **New repository secret**.
3. Set the name to `FIREBASE_ANDROID_JSON`.
4. Paste the full contents of your downloaded `google-services.json` into the secret value. Do not paste it into an issue, chat, or source file.
5. Open **Actions → Build MY CYBER Controller APK → Run workflow** and run it on `feature/production-operations`.
6. When the workflow succeeds, open that run and download the artifact named `my-cyber-controller-debug`. It contains `app-debug.apk`.

This workflow is manual and builds a **debug/test APK only**. It does not publish a production app and does not implement console power control. The Firebase client configuration is injected only during the build and is not committed to the repository.
