# Goal: Deliver Remote Pi

Deliver a working Android app and Linux service, not just a prototype, design, or test client.
The owner approved implementation through M6 and delegated small technical decisions.
Continue after each successful review. Stop for a concrete blocker or an unapproved scope change.

## Owner decisions

- The owner explicitly approves routine local development and emulator checks through M6, including temporary local ADB tunnels and retries. Do not ask again for these actions.
  Remove each tunnel after its test and stop the emulator after tests. Get separate approval for physical device tests, other network changes, installations, licenses, publication or scope changes.

- The owner moved physical phone tests to the final proof of concept. Do not block implementation on phone access. Emulator results do not prove physical device or Tailscale behavior.

- [R1–R11](README.md#release-requirements) define the initial product. Use the Linux PC for all Pi execution.
- Use native Kotlin, Jetpack Compose, and Material 3. Use Go on Linux. Reserve TypeScript for Pi integration only.
- Preserve the laptop workflow. Prefer read-only observation during handoff. A blocked input view is acceptable if necessary.
- Manage how Pi starts. Include saved sessions and interactive child sessions, not just the foreground task.
- Keep extension definitions on the PC. A new phone must receive them after pairing. Do not run extension code on Android.
- Pair one PC with one phone for now. The original many-to-many request is outside this release.
- Use Tailscale for the initial product. R12 is a firm future requirement, not an optional idea.
- Keep Git history suitable for a public GitHub project. Use short, atomic Conventional Commits. The owner controls publication.

## Work ownership

Use the guarded `pi-goal` extension for the main thread, not a subagent mission. The owner authorizes subagents, including Sol, for bounded tasks.
The lead agent chooses the work, checks the evidence independently, and owns the final result. Do not delegate acceptance.

## Continuity

Read [TODO.md](TODO.md) first after a context reset. Then read the requirements, [plan](PLAN.md), and [project rules](AGENTS.md).
Use Git history to verify progress. Record new owner decisions, evidence, blockers, and the next action before a context reset.
Keep private mission IDs, device details, and session content out of Git.

The goal ends when M6 passes and the owner receives the product, installation steps, test evidence, and remaining limitations.
Do not call untested behavior complete.
