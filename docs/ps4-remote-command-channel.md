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
