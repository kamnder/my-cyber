# MY CYBER Local TV Control Architecture

## Decision

MY CYBER will control Android 9 Smart TVs through a dedicated MY CYBER TV APK. It will not send commands to PS4 consoles. The previous PS4 implementation is preserved in the branch `archive/ps4-before-tv-pivot` and remains in source history; it is not part of the new TV-control runtime.

## Topology

- The shop owner's Android phone is the local control hub.
- The owner manually enables the phone's Wi-Fi hotspot. Android does not allow an ordinary app to silently enable/disable hotspot on modern Android versions.
- Every TV joins that hotspot. No router, SIM data, or internet connection is required for local control.
- The phone app runs a foreground local-control service while a shop is operating.
- The TV APK discovers the phone on the local subnet, pairs with it, and maintains a local TCP connection.
- Firebase/cloud sync is optional and must never be required for local session start, countdown, or black-screen enforcement.

## Device roles

### Phone / MY CYBER Controller
- Remains the authoritative session scheduler and timer.
- Stores shop, TV, pairing, session, and last-known state locally.
- Hosts a local authenticated command endpoint.
- Uses a foreground service and a persistent notification while controlling TVs.
- Recovers the remaining session time from persisted absolute end timestamps after process restart.
- Queues desired TV state locally and retries delivery after Wi-Fi reconnect.
- Shows per-TV states: paired, connected, disconnected, black-screen, active.

### TV / MY CYBER TV
- Separate Android TV application; minimum Android API 26 (Android 8), tested target includes Android 9/API 28.
- Runs full-screen immersive mode.
- During an active session, renders no overlay and leaves the HDMI/input/game picture visible.
- When the session expires or the phone sends a lock command, displays an opaque black full-screen activity.
- Reconnects to the phone after Wi-Fi loss and asks for the authoritative desired state.
- Stores only its local pairing credential and last received desired state.
- Does not use Firebase, cloud APIs, or internet for normal operation.

## Local protocol

- Discovery: UDP broadcast on the phone hotspot subnet, carrying protocol version, service port, and a short-lived pairing nonce.
- Control: authenticated TCP connection on a fixed documented port; newline-delimited UTF-8 JSON messages to keep the protocol simple and debuggable on Android 9.
- Pairing: a one-time code displayed on the TV and entered in the phone app. The phone issues a random per-TV secret; subsequent messages are authenticated with HMAC-SHA256 and include a monotonically increasing command sequence.
- Required commands: `PAIR_CHALLENGE`, `PAIR_ACCEPT`, `SET_ACTIVE`, `SET_BLACK`, `GET_STATE`, `STATE`, `PING`, `PONG`.
- Every state-changing command has an ID, device ID, sequence, issued-at time, and desired state. The TV acknowledges only after the UI state is actually applied.
- Duplicate or older sequence numbers are ignored. A reconnect always fetches the latest desired state; stale queued commands are not replayed in order.

## Session behavior

- Start session: phone persists the session and desired TV state as active, then sends `SET_ACTIVE`.
- End session: phone persists desired state as black, then sends `SET_BLACK`.
- The TV also maintains a local deadline received with the session. If the phone disappears at the deadline, the TV still turns black locally.
- If a session is extended, the phone sends the new absolute deadline. The TV updates its deadline only after validating the authenticated message.
- Manual override and emergency unlock must be owner-authorized and audited locally.

## Important platform limits

- A normal third-party Android TV app cannot guarantee control of the physical panel's power state. This project intentionally uses a black full-screen activity, not TV standby.
- The black activity can cover the normal launcher/input UI while MY CYBER TV is foregrounded. To make this robust, the TV app should be configured as a kiosk / device-owner app where the TV firmware permits it. Without device-owner or vendor kiosk support, users may exit the app with Home/Back or force-stop it.
- Android TV vendors differ in background execution, multicast forwarding, hotspot client isolation, and auto-start behavior. The exact ATA TV model must be tested before claiming reliable auto-recovery or kiosk enforcement.
- Phone hotspot must remain enabled. Local communication is internet-independent, but a Wi-Fi network outage or phone shutdown interrupts live commands; the TV's persisted deadline is the fallback.
- Do not claim successful device pairing or black-screen enforcement until an actual Android 9 TV is used for an end-to-end test.

## Security and reliability requirements

- Never expose the pairing secret in logs, QR codes after pairing, or cloud documents.
- Bind the server to the local hotspot interface where possible; reject non-local peers.
- Authenticate every command, validate message size and protocol version, and rate-limit pairing attempts.
- Persist pairing credentials using Android Keystore on the phone and Android's app-private storage on the TV.
- Use monotonic sequence numbers and absolute wall-clock deadlines; validate clock skew and resynchronize from the phone after reconnect.
- The phone remains the source of truth. TV acknowledgements represent applied UI state, not merely packet receipt.

## Delivery milestones

1. Build and unit-test the protocol codec, HMAC authentication, sequence handling, and timer/deadline logic.
2. Add the TV APK shell: Android 9-compatible full-screen active/black states and persistent pairing.
3. Add the phone local hub: foreground service, hotspot-subnet discovery, pairing, and command delivery.
4. Integrate the local hub with MY CYBER sessions and TV inventory without requiring Firebase.
5. Add optional cloud synchronization when internet is available.
6. Validate on the actual ATA TV model: pairing, start, expiry, reconnect, phone restart, TV restart, and Home/Back escape behavior.

## Acceptance criteria

- A phone hotspot with mobile data disabled is sufficient for pairing and normal control.
- Two or more TVs can be paired and controlled independently on the same hotspot.
- Starting and ending a session works with internet disabled.
- A TV turns black at its locally persisted deadline even if the phone temporarily disconnects.
- Reconnection converges to the phone's latest desired state without replaying stale commands.
- No PS4 credentials, PSN account IDs, PS4 pairing PINs, or Chiaki commands are used by this architecture.
