# MY CYBER Phone Controller

This Android application is being repurposed as the MY CYBER local control hub on the shop owner's phone. It is no longer designed as a tablet-only controller.

## Target topology

- The owner manually enables the Android phone's Wi-Fi hotspot.
- Android 9 Smart TVs join that hotspot.
- The phone app hosts local device discovery and an authenticated command service.
- TV control, countdown enforcement, and black-screen state must continue without internet.
- Firebase sign-in/enrollment and cloud synchronization are optional setup/sync features, not runtime dependencies for local control.

## Existing implementation status

The current code supports Firebase email/password sign-in and enrolls a controller presence record when the account belongs to exactly one shop. It currently updates presence when the activity opens/resumes.

The local hotspot server, foreground service, TV discovery, secure TV pairing, offline session store, and command acknowledgements are not implemented yet. Do not describe the phone app as a working local TV hub until those pieces are built and tested.

## Security configuration

The Firebase Android app configuration is local-only:

```
android-controller/app/google-services.json
```

Never commit this file or Firebase Admin SDK credentials. The TV APK must not contain Firebase credentials and must not require Firebase to receive local commands.

## Build

The existing GitHub Actions workflow is a debug build workflow for this phone controller. A separate Android TV APK workflow must be added for `android-tv` after its app module and local protocol are implemented.

## Engineering contract

See [Local TV Control Architecture](../docs/local-tv-control-architecture.md) for the approved topology, local protocol, offline behavior, security requirements, and acceptance tests.
