---
name: remote-pi-design
description: Apply to every Remote Pi design, UI or UX task, including mockups, implementation, copy, accessibility and review.
---

# Remote Pi design contract

**Show, do not tell.** A developer uses one hand to check work on a Linux PC from Android. The screen must answer three questions: What changed? What needs attention? What can I do next?

Use this contract with Impeccable when available. Apply it to every screen, including dialogs, menus, extension controls and errors. These are design rules, not claims about current support.

## Visual language (R1, R6, R7)

- Use native Compose and Material 3. Give the conversation more space than the controls.
- Use Adwaita Sans for the interface. Use JetBrains Mono NL for code, commands, paths and diffs.
- Use 18 sp for sheet headings and 15 sp for session titles. Use 13 sp for body text and actions, with 18 sp body line height. Use 12 sp for metadata and code.
- Use scalable sp units. Reduce decorative padding before you reduce legibility. Keep touch targets at least 48 dp in each dimension.
- Align related content. Use indentation and spacing instead of nested cards. Keep primary actions within thumb reach.
- Use familiar icons with accessible names. Pair color with a shape, position or text. Keep words for ambiguity, risk and recovery.
- Use the same roles in both themes. Check contrast on the actual background, including disabled and selected states.

| Role | Dracula | Alucard |
| --- | --- | --- |
| Surface | `#282A36` | `#FFFBEB` |
| Text | `#F8F8F2` | `#1F1F1F` |
| Phone action | `#BD93F9` | `#644AC9` |
| PC control | `#FFB86C` | `#994412` |
| Activity | `#8BE9FD` | `#036A96` |
| Success | `#73ED9E` | `#126938` |
| Error | `#FF999E` | `#B3202C` |

## Tools and conversation (R2, R3, R9, R10)

- Show an action, target and verified outcome instead of a bare tool name. Group related calls and preserve individual details.
- Use call identity, arguments and structured results when available. Never guess progress, timing, test totals, intent or success.
- Show activity without a percentage when the total is unknown. Keep the latest useful line visible. Make errors easy to inspect.
- Treat arbitrary output as untrusted text, not Markdown or executable UI. Preserve the received text, mark truncation and protect secrets.
- For example, `go test ./chart` supports “Run tests · ./chart”. It does not prove that any test passed.
- The composer implies phone control. Omit redundant Phone control and Busy labels. Show who controls a read-only session.
- Put the model selector at the left above the input. Keep Release in the session menu, separate from Stop reply.
- Keep Steer and Queue distinct. Preserve drafts on uncertain delivery. Never retry automatically or restore control by navigation.

## Navigation (R2, R4–R6)

- Show verified subagents inside the parent chat. Use a compact expandable tree in Sessions instead of repeated Parent labels.
- Preserve forks, orphan access and nested relationships. Back returns to the parent and its scroll position. Never infer a child from a title.
- Distinguish history inspection from actions that start Pi. Suggest recent PC projects and matching paths without changing project trust.
- Separate session facts from maintenance actions. Show consequences before destructive actions. Keep model search and thinking controls together.

## Review gate

1. Map each change to a requirement. Use invented content, real output from synthetic commands and no personal data.
2. Show current and proposed screens side by side with stable view numbers. Cover each affected state in both themes.
3. Include narrow screens, the keyboard, 200% text, long output, failure, offline recovery and read-only states where applicable.
4. Identify the source of each displayed fact. Show the fallback for missing data. Mark proposals and unsupported states explicitly.
5. Get owner approval for the screens before UI implementation. Approval of a direction alone does not count.
6. After implementation, compare emulator screenshots with the mockups. Test actions, focus, TalkBack labels, clipping and preserved features. Report gaps.
