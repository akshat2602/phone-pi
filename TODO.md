# Work tracker

Read [the goal](GOAL.md), [requirements](README.md), [plan](PLAN.md), and [design](docs/design.md) after each context reset.
Check Git status and recent commits before you continue. Keep one milestone active. Update this file with evidence and the next action.

**Current:** M1 passed. M2 starts at the M1 review commit. See the [review](PLAN.md#m1-review-pass-for-feasibility).
**Next:** Build the managed terminal and local service. Keep remote access and Android outside M2.

- `a91e4af`: Five real Pi runs passed with a mock provider. Use a managed terminal, not RPC alone. See [parity](docs/parity.md).
- `e4c4535`: `go test -race -count=100 ./internal/control` passed with Go 1.27.3. This covers stale leases and concurrent takeover, not Pi integration.

## M1: Laptop and child feasibility (R3–R6, R11)

- [x] Record Pi version, commands, extensions, laptop interactions, and child launch paths.
- [x] Compare structured RPC with a managed terminal and a narrow Pi integration.
- [x] Test read-only input, interrupts, paste, handoff during output, and an open dialog with two local clients.
- [x] Start an interactive child through Pi. Prove independent control before it exits.
- [x] Record the adapter decision, limits, parity table, test evidence, and milestone review.

## M2: Linux service (R2–R6, R10, R11)

- [ ] Build the typed protocol, managed launcher, local client, and session registry.
- [ ] Track active, saved, and child sessions across projects. Preserve trust, identity, and branches.
- [ ] Enforce one controller per session. Test races, stale writes, duplicate starts, and dialog replies.
- [ ] Test recovery after slow clients, connection loss, service restart, and child exit. Run race tests.
- [ ] Repeat the M1 checks and record the review.

## M3: Secure Android handoff (R1–R3, R8–R11)

- [ ] Check available Android tools. Get approval before installations, license acceptance, or network changes.
- [ ] Build a native Kotlin, Compose, and Material 3 app with a session list and live chat.
- [ ] Add Tailscale transport, one-to-one pairing, PC approval, protected keys, revocation, and replacement.
- [ ] Test rejected access, replay, live handoff, interrupted streams, app recreation, and private data handling.
- [ ] Verify on Android and Linux across networks. Record the review.

## M4: Session workflows (R1–R6, R10, R11)

- [ ] Add project selection, search, history, resume, rename, fork, and switch.
- [ ] Complete prompts, attachments, streaming, tool output, errors, steering, queues, and cancellation.
- [ ] Start a subtask from the phone and control parent and child separately.
- [ ] Test reconnect, accessibility, and long conversations. Record the review.

## M5: Parity and extensions (R2, R3, R6–R8, R11)

- [ ] Complete the laptop parity table. Map built-ins, slash commands, skills, templates, models, and settings.
- [ ] Cover dialogs, timeouts, notifications, widgets, editor requests, and unsupported capabilities.
- [ ] Test a Pi-authored control on both devices. Restore it after replacement pairing from PC-local data.
- [ ] Reject scripts, malformed definitions, and unknown actions. Record the review and any open gaps.

## M6: Release (R1–R11)

- [ ] Verify clean builds, Go race tests, Android unit tests, lint, Compose, and device tests.
- [ ] Repeat handoff, child workflow, revocation, privacy, restart, and direct and relayed Tailscale checks.
- [ ] Document setup, recovery, removal, and limitations. Check history for private data.
- [ ] Review all requirements with evidence. Deliver the local product and instructions. Do not publish without permission.

## After the initial release (R12)

- [ ] Deliver a self-hosted relay that works without Tailscale. Test with Tailscale disabled.
- [ ] Verify end-to-end encryption and metadata-only retention. Prove that the relay cannot read or store conversations.
