# Remote Pi

Remote Pi lets you control [Pi](https://github.com/earendil-works/pi) on Linux from a native Android app. When you switch devices, the same Pi process keeps its tools, files and conversation on the PC.

**Status:** Linux–Android handoff has passed in emulator tests of earlier candidates. The owner approved the [native Android direction](docs/android-design-language.md) for production integration. [M6 verification](docs/release-checks.md), including the final physical trial, remains open.

Start with [installation and pairing](docs/installation.md). For development, see the [Linux test guide](docs/linux.md), [pairing test](docs/pairing.md) and [project skills](AGENTS.md#project-skills).

See the [work tracker](TODO.md) for what's next, the [goal](GOAL.md) for owner decisions, the [plan](PLAN.md) for milestone reviews and the [design notes](docs/design.md) for architecture.

## Release requirements

These are acceptance criteria, not a list of available features.

| ID | What the user must be able to do |
| --- | --- |
| R1 | Use a native Kotlin app with Jetpack Compose and Material 3. Browse sessions and chat without a terminal or web view. |
| R2 | Start a session in a chosen project, send prompts and attachments, and read partial replies on the phone as Pi generates them, before completion. See live tool progress, results, and errors. Steer, queue, cancel, and answer prompts from the phone. |
| R3 | Switch control between Linux and Android without a restart. Only one device can change a given session. The other can watch and take control explicitly. |
| R4 | Find all active and saved Pi sessions across projects. Resume the correct branch in its original working directory. Distinguish live sessions from saved history. |
| R5 | Ask Pi from the phone to start a separate subtask. See the child automatically and interact with it while the parent remains available. |
| R6 | Keep the laptop Pi workflow. Discover slash commands, skills, templates, and extensions on Android. Use equivalent controls for laptop actions, including model and session controls. |
| R7 | Let Pi add native controls through PC-side extensions and local UI definitions. Restore them on a new pair without an APK change. Never execute downloaded code on Android. |
| R8 | Pair one Android device with one Linux PC. Approve one QR scan on the PC, revoke access, and pair a replacement. Reject a second active pair on either side. |
| R9 | Encrypt all device traffic. Keep conversations out of relay storage, logs, and backups. Any relay may retain only necessary routing metadata. |
| R10 | Disconnect or change networks without stopping Pi. Reconnect to the same work without duplicate prompts, missing output, or automatic takeover. |
| R11 | Support Android and Linux only. Use strongly typed Kotlin and Go. No Python. Limit TypeScript to Pi integration that needs it. |

## Scope decisions

- Control applies **per session**. The phone can control one session while the laptop controls another.
- Prefer live read-only views. If a client cannot show one safely, block its input and show where to continue.
- We can change how Pi starts. A test CLI does not replace the normal laptop interface.
- One pair replaces the original many-to-many goal for this release. A replacement phone must not inherit the old credential.
- Use Tailscale for the initial release. Do not make it a permanent dependency.
- Parity means equivalent actions, not a copy of the terminal layout. See the [owner-approved PC-only exceptions](docs/parity.md#initial-release-decisions).
- Pi still contacts its configured providers. The relay privacy rule does not change provider behavior.

## Future requirement

**R12.** Provide a self-hosted relay that works without Tailscale. Fly.io is the preferred deployment target.
Keep device traffic end-to-end encrypted. The relay can retain necessary routing metadata only, never conversation data.
