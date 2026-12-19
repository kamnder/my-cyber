# MY CYBER — PS4 Remote

## Approved scope

The first remote-control integration is for **PS4 only** and uses the existing open-source `ps4-waker` project (MIT license). Do not silently substitute another library or claim PS5 support.

## Remote UI

Add a remote panel inside the selected PS4 device in MY CYBER. The intended controls are:
- Power on / wake from Rest Mode.
- Request Rest Mode (standby).
- Directional pad: up, down, left, right.
- Enter, Back, Options, and PS.
- Connection status and last command result.

The upstream project documents these key names: `up`, `down`, `left`, `right`, `enter`, `back`, `option`, and `ps`. It explicitly does **not** send the physical Cross, Circle, Square, or Triangle buttons. Do not render those as working controls.

## Pairing and network requirements

- PS4 and the local command bridge must be on the same LAN.
- Initial registration requires the PS4 to be awake and the user to obtain a PIN from PS4 Settings > Mobile App Connection Settings > Add Device.
- The initial registration protocol needs the bridge to bind to local TCP port 987.
- Store the generated credentials securely on the owner's phone/bridge. Never place PS4 credentials in browser local storage, Firestore, source control, or a Vercel environment shared across shops.
- Each PS4 record stores its local IP address, pairing state, and a reference to locally held credentials. Do not assume a PS4 IP is permanent; support rechecking/updating it.

## Runtime architecture constraint

`ps4-waker` is a Node.js LAN library. A Next.js page hosted on Vercel cannot directly execute it or reach a PS4 on the shop's private Wi-Fi network. A Vercel serverless function is not the local bridge.

The browser UI must call a separately running, authenticated local bridge on the owner's phone/network. The bridge must be tested on the actual Android phone and hotspot before wiring the UI to it. If Android browser private-network/mixed-content restrictions block the call, use a phone-side native companion/bridge; do not add a tablet or claim cloud control is equivalent.

## Command behavior and safety

- Never report success merely because a command was sent. Show pending until the bridge confirms the result.
- Use explicit states: unpaired, offline, connecting, awake, standby, command_pending, and error/unknown.
- Wake and standby are distinct operations. A standby request is not proof that the console physically powered off.
- A timed session ending may request PS4 Rest Mode only when the owner has explicitly enabled that behavior for the device. Show failures/timeouts honestly.
- Do not automatically send PS button or standby commands on session transitions without explicit shop-owner configuration.
- Keep an audit entry for action, device, timestamp, result, and error, without storing PINs or credentials in the audit log.

## Qualification checklist

1. Confirm the PS4 and phone are on the same hotspot/LAN.
2. Pair one PS4 using the official documented PIN flow.
3. Verify wake from Rest Mode.
4. Verify status detection.
5. Verify each supported directional/remote key.
6. Verify Rest Mode request.
7. Restart the phone/bridge and confirm credentials persist securely.
8. Test loss of Wi-Fi, changed PS4 IP, duplicate commands, and timeouts.
9. Only after the local bridge passes these tests should the MY CYBER UI expose live controls.

## Upstream reference

- https://github.com/dhleong/ps4-waker
- Package version documented upstream: 1.10.1
