# Smart TV integration — MY CYBER

## Delivery boundary

The web dashboard can register and price Smart TVs, but registration is not pairing and does not enable remote power control. A model-specific adapter must be implemented and verified before the dashboard may show a TV as remotely controllable.

## Supported inventory labels

- Android TV
- Google TV
- Samsung Tizen
- LG webOS
- Roku TV
- Fire TV
- Other / unknown

Manufacturer is stored separately from the platform because Sony, TCL, Hisense, Philips and other manufacturers ship multiple operating systems across model years.

## Control architecture

1. The MY CYBER dashboard stores the TV inventory record under `shops/{shopId}/devices/{deviceId}`.
2. A paired Controller Hub tablet is the local-network bridge. It must enroll to the shop using Firebase Auth with least-privilege access; no Firebase Admin/service-account secret may be embedded in the APK.
3. Each TV adapter declares capabilities independently: discovery, pairing, power-on, standby, status-readback. Unsupported capabilities remain disabled.
4. The timer creates a uniquely identified command with an idempotency key and expiry. The hub records `requested`, `sent`, `confirmed`, `failed`, or `needs_manual_action`.
5. The dashboard marks a TV available only after a verified standby confirmation. A timeout, lost heartbeat, or unreachable TV is never proof of shutdown.

## Safety defaults

- End-of-session action is standby only; never cut mains power.
- Warn before expiry and allow a manager to extend or cancel.
- Do not send power commands during firmware updates or active recordings/transfers where the TV exposes that state.
- Deduplicate commands; retain actor, timestamps, device ID, result, and failure reason in an audit trail.
- If connectivity is lost, keep the local timer but report the remote action as unconfirmed.
- A generic LAN/Wi-Fi connection is not proof that a TV supports remote power commands.

## Adapter qualification

Before enabling an adapter for a specific model/firmware, test physical pairing, local network reachability, standby, wake (if supported), status readback, app restart, tablet reboot, internet loss, and duplicate/expired commands. Do not promise wake support universally.

Potential vendor paths differ: Android/Google TV may require explicit developer/network pairing or a vendor-supported integration; Samsung and LG require their own supported account/device authorization or model-specific interfaces; Roku/Fire TV capabilities vary by model and settings. No adapter is enabled by this inventory form alone.

## Current implementation status

- [x] Dashboard can register a Smart TV with manufacturer and platform metadata.
- [x] New TV records default to `controlState: not_configured` and `endAction: standby_only`.
- [ ] Controller Hub device enrollment and heartbeat.
- [ ] Adapter-specific pairing and capability discovery.
- [ ] Signed/authorized command queue and audit records.
- [ ] Verified standby confirmation from physical TV.
- [ ] End-to-end test before any automatic TV control is enabled.

## Required real-world setup

The shop tablet must be on a network that can reach the TVs. A tablet hotspot can isolate connected clients, so test client-to-client connectivity; a dedicated Wi-Fi router is the more reliable arrangement. Cloud sync needs internet, but local control may work without it if the network and adapter support it.
