# MY CYBER Controller Hub — implementation plan

## Goal
A separate Android companion running on the shop tablet. The existing Next.js website remains the management dashboard. The companion is responsible for local network discovery, timer execution while the dashboard is closed, and reporting status.

## Important platform boundary
Do not claim that a generic Android app can power off or wake every PS4/PS5 over LAN. Sony's supported Remote Play / network wake behavior depends on console settings, account pairing, network conditions, and console rest mode. Sony does not provide a general public REST API for arbitrary console power control. Implement console control only through a verified, permitted integration and confirm the result from the console; never mark a command successful merely because it was sent.

## Proposed architecture
1. Web dashboard writes a signed-in user's session end time and a control request under the shop.
2. Android companion signs in as a dedicated, least-privilege shop member and listens for pending requests.
3. The companion persists active timers locally (Room/SQLite) so they survive app restarts. Use an Android foreground service with a persistent notification for timer execution; Android may still restrict background work and battery optimization.
4. At deadline, companion attempts the configured supported console action, records requested, sent, confirmed, failed, or needs_manual_action, and syncs the result when online.
5. If the tablet is offline, local timers continue. The web dashboard must show that remote execution is unconfirmed until the companion reports a verified result.

## Network design
- A tablet hotspot may provide a local Wi-Fi network, but some Android devices isolate clients or restrict communication between hotspot clients. Verify this on the actual tablet and console.
- Cellular internet is not required for local console communication, but is required for cloud sync unless the tablet can reach the internet by another route.
- A separate Wi-Fi router is the more reliable eventual deployment for a busy shop.

## Safety requirements
- Default end-of-session action: request Rest Mode, never cut power.
- Never interrupt a console during a system update or data transfer.
- Provide an audible warning and configurable grace period before the deadline.
- Allow a manager to cancel/extend a pending shutdown.
- Do not treat loss of heartbeat as proof that the console entered Rest Mode.
- Prevent duplicate execution with a unique command ID and idempotency key.
- Keep an audit log of who started, extended, cancelled, and ended each session.

## Required setup before a real Android build
- Register a dedicated Android app in Firebase project my-cyber-614bf and download its google-services.json.
- Decide whether the companion uses a dedicated staff account or a device-specific authentication flow. Do not embed service-account credentials or admin secrets in the APK.
- Verify the exact supported PS4 and PS5 control flow on physical consoles before enabling automatic Rest Mode.
- Build and test on the shop tablet, including reboot, battery optimization, hotspot client connectivity, internet loss, and app update scenarios.

## Delivery stages
- [ ] Register Android Firebase app and obtain its client configuration.
- [x] Create the initial Android Kotlin/Gradle scaffold with Firebase Auth/Firestore and Room dependencies. The uploaded `google-services.json` is intentionally not committed; place it locally at `android-controller/app/google-services.json`.
- [ ] Implement secure device enrollment and heartbeat (not implemented in the scaffold).
- [ ] Implement persistent timer worker/foreground service.
- [ ] Validate supported PS4 and PS5 control integration.
- [ ] Add command status and audit UI to the web dashboard.\n- [x] Add Firebase email/password sign-in and safe single-shop tablet enrollment in Controller Hub.\n- [x] Add controller presence record and last-seen timestamp on app open/resume.\n- [ ] Add a persistent foreground heartbeat service and explicit multi-shop selector.\n- [ ] Implement vendor-specific TV pairing, capability checks, command queue, and confirmed standby.\n- [x] Add Smart TV inventory fields for manufacturer/platform; all new TVs remain unpaired and control-disabled until a verified adapter is installed. See `docs/smart-tv-integration.md`.
- [ ] End-to-end test before enabling automatic control in production.