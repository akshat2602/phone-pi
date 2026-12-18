# Android design language

[R1–R2](../README.md#release-requirements) · 46 comparisons, 40 selections. Arrows connect rejected sets to replacements. Only menu density has no replacement. **The owner approved the combined design language only.** No screen or native implementation is approved. Review generic components in both themes, then obtain [screen approval](../.agents/skills/remote-pi-design/SKILL.md#review-gate) before implementation.

Numbers identify selected directions. Measurements describe the samples; translating pixels to scalable sp and layout dp for Compose is a proposal. **Adaptation** marks further inferences.

## Reading and spacing

- **#1, #38, #39:** Adwaita Sans for reading; FiraCode Nerd Font Regular for code, not the Mono or Propo variant. **Adaptation:** Use Adwaita Sans for controls too.
- **#2, #5, #11, #13, #14:** Body 16 sp, weight 400, line height 1.28 (about 20.5 sp). Separate paragraphs by 12 dp. Use 700 for emphasis. Put metadata after content; italics were incidental.
- **#8, #12, #35, #36:** Left-align 20 sp headings. Use bold menu section labels. **Adaptation:** Try 600 for general headings and 800 for section headings (700 fallback). Keep compact menu rows at a 48 dp minimum without extra padding. Grow with text; never overlap touch targets.
- **#4, #23 → #41:** Use 4 dp corners where needed. Separate groups with whitespace alone, not cards, shadows or rules. **Adaptation:** Preserve the effective 24 dp gap (12 px grid gap plus surrounding padding), not another 24 dp on top of padding.

Local Chromium rendered both chosen faces. The debug APK contains Adwaita Sans and JetBrains Mono NL, not FiraCode Nerd Font. Before packaging FiraCode Nerd Font, verify copyright, OFL and patched-glyph notices. Retain notices for existing assets while bundled.

## Color and contrast

**#3, #7, #6 → #10, #24:** Cool slate and warm paper. Use theme ink for monochrome accents and invert solid actions. **Adaptation:** Underline links.

| Role | Dark | Light |
| --- | --- | --- |
| Page / ink | `#171E2A` / `#EEF4FF` | `#FAF4E8` / `#18202B` |
| Muted on page | `#939EAE` | `#736C61` |
| Selected fill | `#556277` | `#BFB19C` |
| Code fill | `#354155` | `#EEE6D7` (adaptation) |
| Field border / validation | `#8995A8` / `#FFB4AB` | `#736C61` / `#943B54` |
| Failure fill / title | `#492F39` / `#FFB4AE` | `#FBE5E7` / `#943B54` |
| Success check / duration | `#89E5BF` / `#BFCBDD` | `#14674B` / `#736C61` |
| Added / removed line | `#16453C` / `#542E3B` | `#E2F3E9` / `#FBE5E7` |

**#18:** Full-width 1 dp dividers between list rows. **Adaptation:** Use 40% ink on dark, 50% on light (3.16:1 instead of 2.41:1). In the light column, the code fill and all roles below it are proposals. Use regular ink, not muted text, on fills and stream highlights. Check text at 4.5:1 and essential boundaries at 3:1.

## Controls

- **#16, #17, #25:** Solid primary, plain secondary. Show selection with a check and strong fill. Expose selected state to accessibility services.
- **#15, #31, #30 → #46:** Round stroke ends and joins. Standalone icons: 24 dp, 2 dp stroke, 48 dp target. Center a 16 dp icon and label together, icon first, 6 dp apart. **Adaptation:** Give every action an accessible name. Use visible, contextual labels for ambiguous actions such as Steer and Queue.
- **#29, #44:** Outline icons at rest, fill on press and keep them filled while selected. Underline the saved state. **Adaptation:** Restore prior state on cancellation. Wait for remote confirmation before showing a selection as saved.
- **#26, #27, #28, #37:** Float labels onto field borders. Use 1 dp resting, 3 dp focused and 2 dp error borders. Place validation beside short fields. Put **Close** at top right of sheets. **Adaptation:** Stack errors when space runs out. Dismiss without silently changing input.

## Conversation and tool results

- **#45:** User at end, assistant at start, both left-aligned without bubbles. Cap each at 80% width. Leave 16 dp between turns and 2 dp below speaker names (20 sp, 700). **Adaptation:** Use speaker labels where authorship needs clarification. Relax the cap on narrow displays or at large text sizes.
- **#21, #9 → #40:** Three static uneven bars plus activity text, not measured progress. Show each real chunk immediately with a 520 ms ease-out background sweep. Reduced motion: static highlight on the latest chunk only. Clear immediately at completion. **Adaptation:** Pair the dark 18% ink sweep with 15% on light. Clear on interruption or [reconnect](design.md#control-and-recovery); never replay restored text or history.
- **#19, #20, #22, #42:** Shade inline code and blocks; preserve whitespace. List comma-separated filenames above the confirmed read count. Show four items initially, then offer expansion with total and collapse.
- **#32 → #43:** Show file totals, hunk header, context, numbered old/new gutters and explicit signs. Tint changed lines; emphasize bold changed words and gutters with white on `#14674B` (added) or `#943B54` (removed).
- **#33, #34:** Explain failures under a distinct title on tinted ground. Put elapsed time before the success check and passed count. Preserve original output; never invent outcomes. Follow the [reading and recovery checks](agent-interface-research.md#remote-pi-defaults-and-acceptance-checks).
