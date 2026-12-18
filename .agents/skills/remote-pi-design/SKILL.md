---
name: remote-pi-design
description: Apply to every Remote Pi design, UI or UX task, including mockups, implementation, copy, accessibility and review.
---

# Remote Pi design contract

**Show, do not tell.** A developer uses one hand to check work on a Linux PC from Android. The screen must answer three questions: What changed? What needs attention? What can I do next?

Use this contract with Impeccable when available. Apply it to every screen, including dialogs, menus, extension controls and errors. These are design rules, not claims about current support.

## Design reset

Use [R1–R11](../../../README.md#release-requirements) and the [functional parity decisions](../../../docs/parity.md) as the baseline. Apply the [approved Android design language](../../../docs/android-design-language.md) and check the [workflow preservation checklist](../../../docs/android-workflow-audit.md). Native adaptations and the task hierarchy remain proposals. Do not inherit pre-reset screens, visual language, fonts, palettes, layouts or control placements as defaults.

- Infer low-impact details. Put only major unresolved choices to a vote, with no quota. Start with generic samples side by side, varying one thing at a time. Record decisions before moving to product screens.
- Preserve existing vote and choice IDs on the local board. From #29 onward, offer five distinct choices plus **None**. Let the owner edit votes and add or edit an optional note for any choice, including **None**. Never require a chat reply.
- For behavior comparisons, show the starting state, let the owner replay or try the action, then hold the result for inspection. Respect reduced motion. Keep voting separate: trying a preview must never cast or change a vote.
- Use [research on OpenCode Mobile, ChatGPT/Codex, Amp and Open WebUI](../../../docs/agent-interface-research.md) as evidence, not defaults. Distinguish direct observations from source code, publisher material and proposals.
- Design for native phone use, not terminal mirroring. Show real partial replies during generation, never a replay of completed text. Verify with delayed output and reconnection.
- Preserve accessibility: scalable text, contrast, named controls, non-color cues and minimum 48 dp targets. Preserve safe handoff, drafts on uncertain delivery, explicit control changes and trustworthy tool results. Treat arbitrary tool output as untrusted text, protect secrets and never invent progress or outcomes.

## Review gate

**Agent interaction mapping requires separate owner approval.** Design and review all interaction examples in a gallery with individual feedback pages, without conversation screens. Language approval, previews and example notes do not approve the map. Wait for the owner’s explicit approval of the current map version before proposing, comparing or implementing conversation screens. Map approval does not replace screen approval.

1. Map each change to a requirement. Use invented content, real output from synthetic commands and no personal data.
2. Show current and proposed screens side by side with stable view numbers. Cover each affected state in both themes.
3. Prioritize gesture navigation with a visible status bar and punch-hole. Use actual system insets. Check both gesture and three-button navigation with keyboard open and closed, including Back. Include narrow screens, the keyboard, 200% text, long output, failure, offline recovery and read-only states where applicable.
4. Identify the source of each displayed fact. Show the fallback for missing data. Mark proposals and unsupported states explicitly.
5. Get owner approval for the screens before UI implementation. Approval of a direction alone does not count.
6. After implementation, compare emulator screenshots with the mockups. Test actions, focus, TalkBack labels, clipping and preserved features. Report gaps.
