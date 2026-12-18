# Work tracker

**Current: M6 release verification** (base `b15ab9b`, R1–R11). Scope includes the owner-requested QR pairing and systemd changes, not R12. [M1–M5 passed their milestone reviews](PLAN.md#m1-review-pass-for-feasibility). M6 has not passed.

## Next and blockers

- [x] Verify local builds and run Go race tests, Android unit tests, lint and emulator tests. See [release evidence](docs/release-checks.md).
- [x] Document [installation, recovery and removal](docs/installation.md). The initial history scan stopped at `e9ab129`; check later commits before any publication.
- [ ] Finish local release checks before requesting approval for the [final physical trial](docs/release-checks.md#physical-trial-gate). No interim demo. RC 6 is local only; ask separately before publishing it.
- [ ] Verify live `say` replies and child navigation on the phone. The RC 5 spot check did not complete the trial. Full QR pairing, TalkBack, separate networks, direct and relayed paths, revocation, privacy and restart remain open.
- [ ] Complete the M6 review against R1–R11 and deliver the build, instructions, evidence and limitations to the owner.

**Scope question for the owner:** [README.md](README.md#scope-decisions) uses Tailscale for the initial release and defers the R12 relay. The tracker also recorded a general-release condition: users must be able to pair without Tailscale setup or policy edits, with a restricted-network test before general release. Is the initial release the private Tailscale-based delivery, with that condition gating a later general release, or must the initial release also meet it? Neither requirement is removed pending confirmation.

## Decisions and open follow-ups

- **Android redesign (R1–R7, R9–R10):** The owner approved The Control Line, the tighter mockups, revised controls and tool preview. The local gallery compares 173 views in both themes and the preview uses seven synthetic commands. The [design contract](.agents/skills/remote-pi-design/SKILL.md) holds the UI rules. Keep agent-generated UI out of this redesign.
- **Typography (R1, R2, R4):** The owner approved pair A and both SIL Open Font License 1.1 notices: Adwaita Sans from `adwaita-fonts` 51.0 and JetBrains Mono NL 2.304. Both fonts and notices matched the files in the APK byte for byte.
- **Sync (R2–R4, R10):** PR #2 (`c502144`) kept protocol v1, Linux control and full snapshots. See [control and recovery](docs/design.md#control-and-recovery) for view IDs and receipts.
- **Managed children (R3–R5):** The owner limited this change to service, protocol and tests. A live child retains its launch parent's Pi ID; a fork or switch removes obsolete links. The service blocks resume and switch for known pi-subagents storage layouts but keeps history rows visible. A path alone is not proof of ownership. Verify durable identity and extension ownership before grouping saved history.
- **PC-only parity exceptions (R6):** See the [owner-approved decisions](docs/parity.md#initial-release-decisions).

## After the initial release

- **R12:** Implement and verify the [self-hosted relay requirement](README.md#future-requirement), including a test with Tailscale disabled.
- **Idea, not approved scope (R2, R7, R9):** Let the agent propose phone-aware results using a versioned schema and a fixed set of native components. Keep original tool output and plain-text fallback. Treat proposals as untrusted data, not code; preserve ownership checks. Owner references: [OpenAI](https://openai.com/index/gpt-6-for-everyone/) and [OpenUI](https://www.openui.com/blog/how-chatgpt-intelligent-ui-works).

## History

The [plan](PLAN.md) records milestone decisions; the [release checks](docs/release-checks.md) record M6 evidence. For earlier candidate hashes, mockup iterations, test retries and one-time approvals, run `git show a9f87ca:TODO.md`.
