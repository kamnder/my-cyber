# MY CYBER TV

Dedicated Android TV companion APK for Android 9 Smart TVs.

The intended topology is the shop owner's Android phone hotspot, with every TV connected to that hotspot. Local TV control does not require internet or mobile data.

## Current implementation slice

- Android TV / launcher entry point (including Leanback category).
- Android 8+ minimum; Android 9 / API 28 compatibility target.
- Full-screen black lock activity.
- Local TCP listener on port 38888.
- One-time six-digit pairing PIN displayed on the TV before pairing.
- Initial `PAIR` request exchanges the PIN for a random local bearer token.
- Authenticated `SET_BLACK`, `SET_ACTIVE`, and `GET_STATE` commands.
- Foreground service keeps the local listener alive while the TV app is not visible.

## Important current limitations

- The phone-side local hub and command sender are not implemented yet, so this TV APK cannot yet be controlled from MY CYBER phone app.
- TV discovery is not implemented. For the first pairing integration, the TV's local IP and port are shown on screen for the phone to enter.
- The first pairing protocol uses a short local PIN and a bearer token; hardening (attempt throttling, token rotation/revocation, HMAC request signing, and authenticated reconnect) is still required before shop deployment.
- This black activity can cover Android UI. Some TV vendors may not allow an Android app to cover an HDMI input; that must be verified on the actual ATA TV.
- This is not physical standby and does not power off the panel.
- Do not treat the APK as production-ready until phone integration, protocol hardening, and real ATA Android 9 TV testing pass.

## Build

GitHub Actions workflow: **Build MY CYBER TV APK**. It builds a debug APK artifact named `my-cyber-tv-debug` on pushes to `feature/local-tv-control` that modify `android-tv/**`, or through manual workflow dispatch.

See [the architecture contract](../docs/local-tv-control-architecture.md).
