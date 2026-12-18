# Goal: Deliver Remote Pi

Deliver a working Android app and Linux service, not just a prototype, design, or test client.
The owner approved implementation through M6 and delegated small technical decisions.
Continue after each successful review. Stop for a concrete blocker or an unapproved scope change.

[R1–R11](README.md#release-requirements) and the [scope decisions](README.md#scope-decisions) define the initial product. All Pi execution stays on Linux. R12 is a firm future requirement.

## Permissions

The owner approves routine local development and emulator checks through M6, including temporary local ADB tunnels and retries. Remove each tunnel after its test and stop the emulator after testing.

Get separate approval for physical device access, other network changes, PC service restarts, new tool installations, license acceptance, publication or scope changes. Prior approvals covered the local JDK 17, Gradle 8.11.1, Android SDK 35 and its license, the Android 15 emulator, and the [locked project skills](AGENTS.md#project-skills). Keep Git history suitable for a public repo; the owner controls publication.

Finish local checks before the [final physical trial](docs/release-checks.md#physical-trial-gate). Emulator results do not prove physical device or Tailscale behavior.

## Work ownership

Use the guarded `pi-goal` extension for the main thread, not a subagent mission. The owner authorizes subagents, including Sol, for bounded tasks.
The lead agent chooses the work, checks the evidence independently, and owns the final result. Do not delegate acceptance.

## Continuity

After a context reset, start with [TODO.md](TODO.md), check Git history and follow the [project rules](AGENTS.md). Keep private mission IDs, device details and session content out of Git.

The goal ends when M6 passes and the owner receives the product, installation steps, test evidence, and remaining limitations.
Do not call untested behavior complete.
