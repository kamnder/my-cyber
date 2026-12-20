# PS4 remote command channel

## Status

The cloud command envelope and Firestore authorization rules are present. The Android host now
contains a Chiaki-backed PS4 discovery, local registration and wake-packet slice, with registration
material encrypted in Android Keystore storage. The Firebase listener is not yet wired into a
long-running Android host service, and controller input / Rest Mode still have no active
Remote Play session implementation. The remote buttons are therefore not operational yet.

## Intended topology

- The MY CYBER web dashboard runs on the remote operator's phone/browser.
- One Android MY CYBER host remains powered on at the shop, signed in with a shop member account,
  and connected to the same LAN/Wi-Fi as the PS4.
- The owner explicitly registers that Android account at
  `shops/{shopId}/remoteAgents/{firebaseUid}`.
- The phone creates a short-lived command in
  `shops/{shopId}/remoteCommands/{commandId}`.
- Only the named, registered agent can consume/update that command. The requesting member can
  read its result.
- The on-site agent executes the command against the PS4 over the local network and reports
  an acknowledgement. A cloud write is not proof that the console acted.

## Envelope

Allowed types: `WAKE`, `REST_MODE`, `KEY_DOWN`, `KEY_UP`.
Controller keys are limited to the first-phase D-pad, ENTER, BACK, OPTIONS and PS keys.
Commands expire within two minutes. The Kotlin envelope validates identity, expiry, lifetime,
and key/type consistency before dispatch.

Never include PS4 registration keys, PSN account IDs, pairing PINs, passwords, or other
console secrets in Firestore. Registration material is stored only in encrypted app-private
storage protected by Android Keystore.

## Firestore authorization

The rules added with this change:
- require a shop member to create a command;
- require the target agent document to exist;
- constrain the command shape, type, key, status and two-minute expiry;
- allow only the named agent to move a command through its execution states;
- allow the requester to read the outcome;
- prevent arbitrary clients from reading all remote commands.

The rules are source code only. They have **not** been published to Firebase from this workflow.
Before enabling a client, validate them with the Firestore Emulator and deploy only after explicit
owner review. Existing production rules remain unchanged until then.

## Required implementation before real remote operation

1. Firebase Auth + Firestore listener in the Android host, with a foreground service and
   reconnect/backoff handling suitable for Android background limits.
2. Durable local command de-duplication and expiry handling; release all held controller keys
   on disconnect, app backgrounding, timeout, or session teardown.
3. Native Chiaki control-only transport: finish Remote Play session lifecycle, controller
   press/release, release-all handling, and Rest Mode request. Discovery, PIN pairing,
   encrypted local credential storage, and the wake-packet sender are already implemented.
4. Acknowledgement semantics: a wake `SUCCEEDED` means only that Chiaki accepted/sent the
   wake packet; it must be displayed as "wake packet sent, console state unconfirmed". A later
   discovery result must confirm the console state. Controller and Rest Mode success must wait
   for their respective Remote Play session events; use `UNKNOWN` when confirmation is absent.
5. A durable local session-end schedule on the shop host. A browser timer alone is not reliable
   when the remote phone closes. Extension must atomically replace the pending end time, and a
   new session must cancel the previous device schedule.
6. Emulator security tests, Android unit tests, CI native build, and eventual on-device PS4
   tests. Until the last step, hardware behavior remains unverified.

## Operational constraints

The shop Android host must stay powered on, online, signed in, and on the PS4's local network.
If it is offline, remote commands must expire and report unavailable rather than claim success.
The hosted website alone cannot route private-LAN packets to a PS4 behind the shop router.


## Pinned Chiaki Remote Play session findings

The pinned Momiji/Chiaki source exposes the required control path:
- `ChiakiConnectInfo.regist_key` is exactly 16 bytes from `RegistHost.rpRegistKey`.
- `ChiakiConnectInfo.morning` is exactly 16 bytes from `RegistHost.rpKey`.
- A local session is created with `chiaki_session_init`, started with `chiaki_session_start`,
  and reports readiness through `CHIAKI_EVENT_CONNECTED`.
- Controller state is a complete `ChiakiControllerState` bitmask sent through
  `chiaki_session_set_controller_state`; release is a subsequent state with the bit cleared.
- Rest Mode is `chiaki_session_goto_bed`, and must be called only after CONNECTED.
- The pinned API provides `CHIAKI_AUDIO_VIDEO_DISABLED = 3`, but the Android JNI sample
  initializes media decoders and outputs unconditionally. MY CYBER must not reuse that JNI
  implementation unchanged.

### Control-only native adapter requirements

Before enabling a session, the MY CYBER native adapter must:
1. Copy the exact 16-byte registration key and 16-byte morning key from the encrypted vault;
   reject missing, truncated, or malformed records. Do not derive one key from the other.
2. Set `audio_video_disabled = CHIAKI_AUDIO_VIDEO_DISABLED` and patch Chiaki's session/media
   initialization so audio/video receivers, decoders, microphone and surfaces are not allocated.
   Preserve control-channel handshake, stream connection acknowledgement, heartbeat, feedback
   sender, controller packets and disconnect handling.
3. Own the native `ChiakiSession` behind a mutex-protected handle. Start and join on worker
   threads; never block the Android UI thread.
4. Track CONNECTED and QUIT events. Accept controller updates only while connected.
5. Maintain a native held-button mask. KEY_DOWN sets one known bit; KEY_UP clears it;
   release-all sends a zero state on timeout, backgrounding, disconnect and teardown.
6. Call `chiaki_session_goto_bed` only after CONNECTED; then stop, join and finalize safely.
7. Never report command success merely because JNI accepted a call. Acknowledge after the
   corresponding Chiaki operation/event, otherwise return UNKNOWN or FAILED.

### Exact PS4 key mapping

The first-phase MY CYBER remote uses Chiaki's DualShock 4 bits:
- ENTER = CROSS bit 0; BACK = CIRCLE/MOON bit 1.
- LEFT/RIGHT/UP/DOWN = bits 4/5/6/7.
- OPTIONS = bit 12; PS = bit 15.

The existing Kotlin `Ps4ControllerState` aggregator and unit tests validate these masks and
independent press/release behavior. They are not a transport: the native live-session adapter
still has to consume the mask and call `chiaki_session_set_controller_state`.

### Verification boundary

The current successful CI run compiles the existing native discovery/pairing/wake slice. It does
not prove the new session path, control-only media bypass, controller packets, or physical PS4
behavior. Keep those capabilities unavailable until the dedicated native adapter and its tests
are added and CI passes; a real console is still required for final hardware verification.
