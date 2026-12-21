# MY CYBER TV

Dedicated Android TV companion APK for Android 9 Smart TVs.

The TV app is controlled locally by the MY CYBER phone app over the phone's Wi-Fi hotspot. It must work with mobile data and internet disabled.

## Intended behavior

- Pair with the shop phone using a one-time code.
- Keep a local authenticated connection to the phone.
- Show the normal TV picture while the paired screen has an active session.
- Show an opaque full-screen black view when the session ends.
- Keep the session deadline locally so the screen can turn black even if Wi-Fi briefly disconnects.
- Reconnect and fetch the latest desired state after Wi-Fi or process recovery.

## Platform target

- Minimum API 26.
- Android 9 / API 28 is a required compatibility target.
- TV launcher intent and leanback support will be added with the first runnable APK.
- The app does not attempt physical TV standby or vendor-specific power control.

## Build status

This directory is the reserved home for the dedicated TV application. The runnable app, local protocol, pairing, and APK workflow must be added and validated before any APK is described as ready. See [the architecture contract](../docs/local-tv-control-architecture.md).
