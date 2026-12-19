---
name: remote-pi-design
description: Apply to every Remote Pi design, UI or UX task, including mockups, implementation, copy, accessibility and review.
---

# Remote Pi design contract

**Show, do not tell.** A developer uses one hand to check work on a Linux PC from Android. The screen must answer three questions: What changed? What needs attention? What can I do next?

Use this contract with Impeccable when available. Apply it to every screen, including dialogs, menus, extension controls and errors. These are design rules, not claims about current support.

## Production direction

Use [R1–R11](../../../README.md#release-requirements), the [approved Android design and capture reference](../../../docs/android-design-language.md), the [interaction map](../../../docs/agent-interaction-map.md), the [workflow preservation checklist](../../../docs/android-workflow-audit.md) and the [functional parity decisions](../../../docs/parity.md). Adapt the pinned OpenCode Kotlin bodies to real Remote Pi state and actions. Keep one native Compose implementation, not a reconstruction from screenshots or a parallel UI.

- Design for native phone use, not terminal mirroring. Render real partial replies before completion, not a replay. Show tool activity and results from their own signals. Never infer progress, test outcomes or authority from untrusted output.
- Preserve safe handoff, explicit control changes, drafts on uncertain delivery and read-only recovery. Verify with delayed output and reconnection; do not resend or take control automatically.
- Keep scalable text, contrast, named controls, non-color cues and nonoverlapping 48 dp touch targets. Respect reduced motion. Give readable output, questions and essential actions priority when the IME or large text leaves little space.
- Use research as evidence, not a design default. Distinguish direct observation from source code and publisher material. Protect secrets; use synthetic content and real results from synthetic commands in review.

## Review gate

The owner approved the interaction map and, separately, all 14 Android scenes at `005a4c9` for production integration. Get owner approval for a changed map before advancing the affected conversation screen work. A direction, an example review or a map approval does not approve a screen. Approval never substitutes for [M6 verification](../../../docs/release-checks.md).

For future feedback, preserve stable choice and response IDs across revisions. Put only major unresolved design choices to a vote, with five distinct options plus **None**. Let the owner edit votes and optional notes, including a note for **None**, without requiring a chat response.

Keep trials independent of voting: trying or replaying a comparison must never cast or change a vote. Show the starting state, let the owner try or replay the interaction, then hold the result for inspection.

1. Map each change to a requirement. Identify the source of each displayed fact and show the fallback when it is missing or unsupported.
2. Show current and proposed views side by side with stable view numbers. Cover affected states in both themes. Start with gesture navigation, a visible status bar and simulated punch-hole using actual system insets. Include narrow screens, 200% text, long output, failure, offline recovery and read-only states where applicable.
3. Get separate, explicit owner signoff for new or changed screens before UI implementation. Do not infer approval from votes, notes, trials or silence.
4. Check the actual app against the approved reference. Verify actions, focus, accessibility labels and clipping in both gesture and three-button navigation, with the keyboard open and closed and with Back. Report preserved workflows, gaps and test limits separately from visual acceptance.
