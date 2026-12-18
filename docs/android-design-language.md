# Android design language

[R1–R2](../README.md#release-requirements) · 46 comparisons, 40 selections. Arrows connect rejected sets to replacements. Only menu density has no replacement. **The owner approved the combined design language only.** No screen or native implementation is approved. Review generic components in both themes, then obtain [screen approval](../.agents/skills/remote-pi-design/SKILL.md#review-gate) before implementation.

Numbers identify selected directions. Measurements describe the samples; translating pixels to scalable sp and layout dp for Compose is a proposal. **Adaptation** marks further inferences.

## Current typography override (R1)

Keep Remote Pi’s font families. Use the sizes and weights from [OpenCode Mobile Android 0.9.11’s `OpenCodeTypography.kt`](https://github.com/anomalyco/opencode-mobile/blob/4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e/android/core/src/main/kotlin/ai/opencode/core/ui/OpenCodeTypography.kt), including the pinned Android component’s overrides where it has them. The ballot results below are unchanged; their size and weight values are historical. All other design-language decisions still apply.

- **Adwaita Sans** for prose and UI. Keep OpenCode’s Compose roles but set Adwaita’s `wght` axis explicitly: Light 340, Normal 440, Medium 530, SemiBold 600, Bold 670, ExtraBold 760. The bundled face has `wght` 100–900 (default 400) and `opsz` 14–32 (default 14); leave optical size at its default. Don’t substitute Compose’s nominal weight numbers for those axis values.
- **FiraCode Nerd Font** for code and tool output, not the Mono or Propo variant. Match OpenMono’s role mapping with real faces: Regular for Normal and Medium, Bold for SemiBold and Bold. Don’t synthesize weights or apply the Adwaita axis values to these faces.

For Pi-only labels, use the closest OpenCode role. Follow the [composer mappings](../previews/oc-native/src/composer/origins.md#typography-r1) for chips, actions, and watch/offline text, and the [transcript mappings](../previews/oc-native/src/thread/origins.md#typography-r1r2) for speakers, tool results, and request status. These records distinguish upstream overrides from preview adaptations.

You/Pi speaker labels use 14 sp Medium, matching the nearest upstream author-name style. All diff text, including changed lines, totals, signs, and gutters, uses 13 sp Normal monospace. Use line tints and explicit `+`/`−` signs to distinguish changes, not bold.

This is typography direction only. The [interaction-map and screen approval gates](../.agents/skills/remote-pi-design/SKILL.md#review-gate) remain separate; this does not approve product UI implementation or publication.

## Reading and spacing

- **#1, #38, #39:** Adwaita Sans for reading; FiraCode Nerd Font Regular for code, not the Mono or Propo variant. **Adaptation:** Use Adwaita Sans for controls too.
- **#2, #5, #11, #13, #14:** Body 16 sp, weight 400, line height 1.28 (about 20.5 sp). Separate paragraphs by 12 dp. Use 700 for emphasis. Put metadata after content; italics were incidental.
- **#8, #12, #35, #36:** Left-align 20 sp headings. Use bold menu section labels. **Adaptation:** Try 600 for general headings and 800 for section headings (700 fallback). Keep compact menu rows at a 48 dp minimum without extra padding. Grow with text; never overlap touch targets.
- **#4, #23 → #41:** Use 4 dp corners where needed. Separate groups with whitespace alone, not cards, shadows or rules. **Adaptation:** Preserve the effective 24 dp gap (12 px grid gap plus surrounding padding), not another 24 dp on top of padding.

Local Chromium rendered both chosen faces. The product debug APK contains Adwaita Sans and JetBrains Mono NL, not FiraCode Nerd Font. The isolated preview APK packages FiraCode Nerd Font Regular and Bold; the preview runner checks the packaged notices. Before packaging FiraCode Nerd Font in the product, verify copyright, OFL and patched-glyph notices. Retain notices for existing assets while bundled.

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
