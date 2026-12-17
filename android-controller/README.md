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
