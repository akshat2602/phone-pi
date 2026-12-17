# Remote Pi

Remote Pi will let you control [Pi](https://github.com/earendil-works/pi) on Linux from a native Android app.
The same Pi process will keep its tools, files, and conversation on the PC when you switch devices.

**Status: Linux and emulator handoff passed. Physical phone verification remains open.** See the [Linux test guide](docs/linux.md) and [pairing test](docs/pairing.md).
**Pair:** [Allow TCP port 8443 on your tailnet](docs/installation.md#tailscale-access). Run `./install.sh` on Linux. Scan the private QR code in the Android app.
The service starts at login. Run `remote-pi pair` for a new code.

Download the [Android test APK](https://github.com/akshat2602/phone-pi/releases) from a prerelease.
See [installation, recovery and removal](docs/installation.md) and [local release evidence](docs/release-checks.md).
The [goal](GOAL.md) and [work tracker](TODO.md) define the remaining work.
See the [delivery plan](PLAN.md) and [design notes](docs/design.md).

## Release requirements

These are acceptance criteria, not a list of available features.

| ID | What the user must be able to do |
| --- | --- |
| R1 | Use a native Kotlin app with Jetpack Compose and Material 3. Browse sessions and chat without a terminal or web view. |
| R2 | Start a session in a chosen project, send prompts and attachments, and see live replies, tool progress, results, and errors. Steer, queue, cancel, and answer prompts from the phone. |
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

- Use the Android emulator and Linux through M5. Complete all other checks before the owner connects a physical phone for the final proof of concept.
  M6 still needs a physical handoff over separate networks and direct and relayed Tailscale tests.

- Control applies **per session**. The phone can control one session while the laptop controls another.
- Prefer live read-only views. If a client cannot show one safely, block its input and show where to continue.
- We can change how Pi starts. A test CLI does not replace the normal laptop interface.
- One pair replaces the original many-to-many goal for this release. A replacement phone must not inherit the old credential.
- Use Tailscale for the initial release. Do not make it a permanent dependency.
- Parity means equivalent actions, not a copy of the terminal layout. A visible limitation is still a gap unless the owner accepts it.
- Pi still contacts its configured providers. The relay privacy rule does not change provider behavior.

## Future requirement

**R12.** Provide a self-hosted relay that works without Tailscale. Fly.io is the preferred deployment target.
Keep device traffic end-to-end encrypted. The relay can retain necessary routing metadata only, never conversation data.
