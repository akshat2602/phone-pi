# What Pi is doing and what the phone can do

A developer checks a running Linux session from Android. **Read the reply, inspect the evidence, then decide whether to act.** Watching a session, taking control and answering a question are three separate actions.

**Approval pending for every interaction below.** Only the [Android design language](android-design-language.md) is approved. Review the 61 examples in a mapping-only gallery with individual feedback pages: [A · Replies](#a--replies) (22), [T · Tools](#t--tools) (10), [I · Intervention](#i--intervention) (12) and [S · Sessions](#s--sessions) (17). Previews, notes and decisions on older versions do not approve this map.

**[Separate owner decision required](../.agents/skills/remote-pi-design/SKILL.md#review-gate).** Hold conversation proposals, comparisons and implementation until the owner explicitly approves this version of the map. C01 finished, C02 streaming, C03 evidence, C04 watching, C05 offline and C06 narrow are reserved for separate screen proposals, not gallery entries. Map approval cannot approve screens; native UI needs screen approval.

**How to read the tables.** The middle column describes source at `cca1070`, not a release verdict. **Now** = a signal or action exists; **Partial** = only part is available or a known failure remains; **Missing** = no such event or field; **PC** = intentionally not a phone action. The last column is proposed presentation and fallback, with synthetic copy, not a claim about today's layout. Numbers prefixed with # refer to the language selections. See the [requirements](../README.md#release-requirements), [wire types](../internal/wire/protocol.go), [Android frames](../android/app/src/main/java/dev/remotepi/Protocol.kt) and [workflow risks](android-workflow-audit.md#ranked-risks-and-required-checks).

## A · Replies

**Read a turn from first dispatch to last update · R1–R3, R10.** [Bridge messages](../internal/service/bridge.ts#L27) and [events](../internal/service/bridge.ts#L335) → [service state](../internal/service/events.go#L237) → [Android reducer](../android/app/src/main/java/dev/remotepi/Protocol.kt#L91) → [transcript](../android/app/src/main/java/dev/remotepi/Screens.kt#L709) and [control line](../android/app/src/main/java/dev/remotepi/Design.kt#L139).

Use one reading column. #45: You at the end, Pi at the start, text left-aligned without bubbles. Try Adwaita Sans 16 sp, 20 sp bold speaker labels, 2 dp below labels, 12 dp between paragraphs and 16 dp between turns. Limit prose to 80% where it fits; let evidence, questions and narrow or large-text turns use the available width. Keep completed work in order. Change the activity line in place.

| ID | Evidence now | Unapproved proposal · reading and transitions |
| --- | --- | --- |
| A01 | **Now** `live`, `ready`, messages, `delta`, `tools` | “Waiting for Pi. Check the PC.” → “No messages yet” only for a ready empty conversation without activity. No Send before ready. See S05. |
| A02 | **Now** `message.role=user` | **You** · “Check the image limits.” Show the received text once, not a second optimistic turn. The role identifies the user side, not which device sent it. |
| A03 | **Partial** `image` on request; image parts become `[Image]` | “Reading image…” → removable format label (I03). History shows `[Image]` in place, not an invented filename, thumbnail or link. |
| A04 | **Now** `pendingPrompt`, matching request `id`, `ack` or `error` | “Sending…” → clear on matching dispatch receipt, keep on rejection. Connection lost before receipt? “Delivery unknown. Check the conversation before sending again.” See I04. |
| A05 | **Now** `agent_start` → `busy` | #21 three uneven **static** bars + “Working” even before text. Replace generic activity with supplied tool or compaction details. No steps, percentage or ETA. |
| A06 | **Now** `text_delta` → `delta` appends | **Pi** · “The limit is” → “The limit is 4 MiB.” Show each real chunk immediately; #40 sweep behind just that chunk, 520 ms ease-out. Reduced motion: static latest highlight. Announce state changes, not tokens. |
| A07 | **Missing** pause or stall event | On silence keep the words and current activity. Don't infer “Paused” or “Retrying”. Follow only at the bottom; scrolling up holds position and focus. Offer **Latest** to return. |
| A08 | **Now** assistant `message_end` → `message`, `resetDelta` | Replace partial with the received message, clear highlight. An empty reset clears the partial too. Keep it through unrelated messages; legacy peers without `viewId` also clear on empty messages. A finished message need not mean idle. |
| A09 | **Partial** `options.thinking` and `levels`; no reasoning stream | “Thinking level: high” in settings if supplied (I09). Don't label waiting as thinking, expose hidden reasoning or invent a summary. |
| A10 | **Now** `tools[]` with `callId`, `tool`, optional `target` | “Reading · Image.kt” → latest available output → remove activity on end. Keep parallel calls separate (T01–T03). End alone says nothing about success. |
| A11 | **Now** `toolResult` or `toolError` | Leave a compact result at its place in the conversation. “Read file · Image.kt ✓ Complete” or **Read failed** with available explanation and output (T09). |
| A12 | **Partial** Android filters active `say` and converts successful results | Never show its arguments or live preview. Show a nonblank result once as normal Pi prose, including on restore. Suppress blank success; keep errors as tool failures. No simulated stream. |
| A13 | **Now** `dialog` / `dismiss` | “Pending question: Overwrite report?” takes priority over sending. Watchers read the title; only the controller can answer a supported remote question (I06–I08). |
| A14 | **Now** `panels`; other message roles | “Warning · Model unavailable” opens extension updates (I11). Keep notices distinct from Pi speech. Label otherwise unknown roles “Session update” and preserve the text. |
| A15 | **Now** busy input `steer` / `queue` | Keep the reply readable while drafting. **Steer now** redirects this work; **Queue next** requests a follow-up (I05). Neither is proof Pi has acted. |
| A16 | **Partial** `abort`; no structured aborted outcome. Android doesn't track a Stop receipt | **Stop reply** → “Stop requested” only if dispatch is confirmed. Clear the sweep on interruption. Don't erase received text on tap; honor subsequent reset, final text or failure. Never promise cancellation or rollback. |
| A17 | **Now** `agent_settled` → `idle` clears busy and tools | Remove bars. Restore Send if eligible. Residual text without a final stays “Partial reply”, not live. Idle is not a pass, a cancellation receipt or a final message. |
| A18 | **Now** manual `compact` → `compacting`, `idle`, notice or error | “Pi uses the model to summarize older messages. This can cost money.” → **Compact session** → “Compacting history” with **Stop compaction** instead of reply controls. Show “Session compacted” only from the notice, or show the error. |
| A19 | **Missing** automatic retry and compaction lifecycle; settings exist | Details can say “Automatic retry: On” or “Automatic compaction: Off”. No attempt number, backoff countdown, automatic compaction indicator or retry action inferred from settings. |
| A20 | **Partial** `error` frame or panel; assistant `errorMessage` joined to text | #33 title **Request failed** above the supplied cause for explicit failures. Preserve mixed assistant text as received. Don't diagnose a provider, attribute a failure to a particular step or offer a blind resend. |
| A21 | **Partial** disconnected cache → socket opens before `snapshot` | “Offline · Last update” → **Reconnect** → “Checking session…” → fresh read-only state. Clear highlights; never animate restored words. Today's connected-only label can misstate freshness (S14). |
| A22 | **Partial** `exit` sets `live=false`; text can remain | “Session ended” and, if applicable, “Partial reply”. End live treatment even on a connected socket. Show exit error if supplied. **Sessions** → resume eligible saved work, never replay tools. |

**Mixed content · A03, A06–A08, A14.** [Android displays plain text](../android/app/src/main/java/dev/remotepi/Screens.kt#L903). Try “Check these limits:” followed by `1. Size`, `2. Format`, `[Image]` and an unfinished code fence. Keep incomplete Markdown visible as text, including the latest line. Proposed: shade unambiguous inline code and completed blocks; preserve spaces and offer horizontal reading for wide tables and long code lines. Wrap long prose or `https://example.invalid/report` without adding automatic actions. Unknown format or role? Keep the original readable text and authorship where known.

**Manual compaction · A18–A19, I01, I08.** [TestPhoneCompaction](../internal/service/integration_test.go#L68) distinguishes idle followed by a cancellation error from idle followed by a completion notice. No summary body or savings figure is supplied. Stop is the only work intervention during compaction; details, handoff and answers to valid questions remain possible.

[Delayed synthetic output and injected `say`](agent-interface-research.md#direct-observations--android-15-emulator) are separate checks. They do not verify real-provider streaming or live `say`. [Reducer tests](../android/app/src/test/java/dev/remotepi/ProtocolTest.kt) cover result filtering, delta resets and draft identity.

## T · Tools

**Inspect what happened without trusting the output · R1–R2, R5, R9–R10.** [Target filtering](../internal/service/bridge.ts#L16) and [execution updates](../internal/service/bridge.ts#L340) → [active list and messages](../internal/service/events.go#L244) → [Android tool rendering](../android/app/src/main/java/dev/remotepi/Screens.kt#L854). A tool can report text. It cannot grant control, ask for permission through its output, or install a phone component.

| ID | Evidence now | Unapproved proposal · evidence and fallback |
| --- | --- | --- |
| T01 | **Partial** assistant `toolCall` can seed a target; no request or approval frame from it | First show activity at `tool_execution_start` (`role=tool`). Match on `callId`, never row order or basename. Show unmatched results independently. No predicted next action. |
| T02 | **Now** `tools` replaces the list. A nonempty update replaces that call's preview with the last 2,048 UTF-16 units of its displayed content | “Latest output” updates without appending repeated tails or replaying text. End removes only that call; wait for a separate result. On missing final, “Outcome unknown” if retaining prior evidence, never a check. |
| T03 | **Now** `read`, `ls`, `find`, `grep`; optional filtered basename, last 96 UTF-16 units | “Read file”, “List files”, “Find files”, “Search text”. Wrap supplied names; omit missing targets and never reconstruct paths, queries or match counts. Group only consecutive successful reads, as below. |
| T04 | **Partial** `edit` and returned text; no structured patch | Pencil + “Edit file · Image.kt” → result. Preserve any diff as text. Do not infer changed lines, file totals, acceptance or an Undo action from intent. See the diff boundary below. |
| T05 | **Partial** `write` and returned text | Document + “Write file · report.txt” → expand available output. No assumed create vs overwrite, size, file contents, downloadable artifact or open-file action. |
| T06 | **Partial** `bash`; only an allowlisted prefix can be a target | Terminal + “Run command · go test” or just “Run command”. No arguments. `toolResult` means command completed, not tests passed. No structured exit code, duration or totals. User shell and shell cancel stay on PC. |
| T07 | **Partial** extension name/text, `[Image]` for image parts | “Run formatter” if named, otherwise “Tool output”. Keep asset placeholders as text. No preview bytes, executable widgets or downloaded renderers. `say` is the exception in A12. |
| T08 | **Partial** `subagent` vs managed `start_pi_session` | “Run subagent” is a tool, not a session. “Started session …” reports launch at most. Show **Open child** only from a live family match (S08), never from an ID printed in output. |
| T09 | **Now** role distinguishes result/error. Android folds over 160 UTF-16 units or at least three newlines; preview takes the last two lines of up to 240 units | #34 check + “Complete” or #33 cross + **Failed** on failure fill, explanation below. Keep failures visible. **Show available output** ↔ **Show less**; no upstream completeness flag. Empty body: “No displayable output.” |
| T10 | **Partial** no per-tool retry, cancellation outcome or permission action | “Approve this change?” in output remains inert, including links, commands and control sequences. Only a separate remote dialog enables an answer (I06–I08). Offline use “Last update”; refresh by snapshot. Stop targets the reply, not a selected tool. Never rerun on reconnect. |

**Untrusted content · T03–T07, T09–T10.** The bridge drops unsupported parts and [strips terminal escapes from panels](../internal/service/bridge.ts#L378), not general tool text. Proposed: put raw content behind **Show available output** in a distinctly labeled shaded area. Escape terminal and directional controls visibly, retain spacing and never auto-link, run, copy or log output. Keep labels separate from content. Test hostile filenames, secrets represented by synthetic markers, an empty body and “All tests passed” inside a `toolError`. A directory listing, grep matches, test diagnostics and literal diff lines are text, not trusted file links, counts or changes.

**Read example · T03, #19, #20, #22, #42.** For seven confirmed read calls, put `Image.kt, State.kt, Image.kt, Protocol.kt` above “7 read calls completed”. **Show all 7** reveals all names and individual results; **Show less** restores four. Keep duplicates, leave unnamed calls identifiable as reads, and never fold across a question, failure or unfinished call. Counts describe calls, not distinct files. Keep code and output in shaded FiraCode Nerd Font Regular with whitespace intact.

**Command example · T06, T09, #33–34.** The following is an excerpt from a local `go test -count=1 -v ./internal/wire` run against [synthetic requests](../internal/wire/protocol_test.go), not an Android capture. Put it under **Run command · go test**. Even with these words, the check comes from the result role. Keep timing and counts in the text unless independently verified; only then use duration → check → passed count.

```text
=== RUN   TestAttachmentLimits
--- PASS: TestAttachmentLimits (0.00s)
=== RUN   TestRequests
--- PASS: TestRequests (0.00s)
PASS
```

**Diff boundary · T04, #43.** Only a separately verified fixture or reliable patch data warrants file totals, hunk header, context, numbered old/new gutters, signed `−` / `+` lines, removal/addition fills and bold changed words. Keep the original available. Label a fixture as such; it is not a live edit feed. No agent-defined rich result schema is approved.

## I · Intervention

**Decide who can act, and on what · R1–R3, R6–R7, R9–R10.** [Service gate](../internal/service/service.go#L300) and [request validation](../internal/wire/protocol.go#L76) enforce authority and input constraints. [Android dispatch](../android/app/src/main/java/dev/remotepi/RemoteModel.kt#L139) and [composer](../android/app/src/main/java/dev/remotepi/Screens.kt#L784) expose a subset. Disabled controls are not the security boundary.

| ID | Evidence now | Unapproved proposal · action and confirmation |
| --- | --- | --- |
| I01 | **Now** per-session `owner`, connection-specific `control`, `epoch` | “Watching · PC has control” or “Watching · No controller” → solid **Take control** → “You have control” + plain **Release** only on confirmation. An owner label alone never enables input. Another takeover invalidates old actions even if control returns. |
| I02 | **Now** connected, live, ready controller; nonblank draft, no question, compaction, pending send or image read | Floating **Message Pi** → “Check the image limits” → solid **Send** when idle. Keep **Start subtask** distinct (S07). Watching or offline: read-only, same-view draft visible, no send. |
| I03 | **Now** [picker read](../android/app/src/main/java/dev/remotepi/Image.kt) and service dimension check | Idle regular prompt only: **Attach image** → “Reading image…” → **Remove image · image/png**. One PNG/JPEG, ≤4 MiB and ≤16 MP. Cancel leaves text alone; read or validation error beside field. No image with `/`, steer, queue or child. |
| I04 | **Partial** `pendingPrompt` locks resubmission; [receipts](../internal/service/events.go#L124) correlate by ID | `dispatched` means sent to Pi's API; `launched` is only for direct `child` (S07). Clear input only on matching acknowledgment in the same view. Rejection keeps input. Loss or `unknown` keeps warning and draft; no replayed receipt or automatic resend. Back loses the image today (S15). |
| I05 | **Now** busy `steer`, `queue` → `followUp`, `abort` | **Steer now** · “Skip lint” vs **Queue next** · “Then run tests”. Text only; retain on stale busy/idle rejection. No queue position or execution receipt. Keep **Stop reply** reachable while drafting. Stop restores queued text to the PC editor; independent removal is PC-only. During compaction offer only **Stop compaction** for work control. |
| I06 | **Partial** [structured dialog](../internal/service/bridge.ts#L405) with `remote=true`, `kind=confirm` | **Overwrite report?** → supplied message → **Yes** / **No**. No default consent. No requester, scope, persistence or nested permission metadata; never add “Always allow”. Taking control alone does not answer. |
| I07 | **Now** [select, input, editor](../android/app/src/main/java/dev/remotepi/Screens.kt#L259) | “Choose target” → exact choices as divided rows; tap sends that choice. “Branch name” → single-line answer with hint; “Edit summary” → multiline prefill. **Submit** text or **Cancel**. `cancelDialog` differs from No, though both decode false for confirm. Outside dismissal currently cancels; propose explicit cancellation instead. |
| I08 | **Now** dialog ID, epoch and optional absolute `deadline`; `dismiss` has no answer outcome | Show “Answer before 14:30” only with a positive deadline; otherwise no countdown. Close answering on control loss. New owner sees the same question and deadline, not unsent edits. Reject stale, late, duplicate and invalid answers. “Question unavailable” on rejection; dismissal alone doesn't prove approval, denial or timeout. Nonremote/custom → “Use the PC”. |
| I09 | **Now** [options](../internal/service/bridge.ts#L85) list models and supported levels | Idle controller without question: **Find a model** → “provider/model · high”. Check, strong fill and saved underline only on confirmed `options`, not tap. “No matching models” or “Check model access on the PC” as applicable. No levels? Don't invent choices. Settings and scope are read-only. |
| I10 | **Now** per-project `commands.name/source` | Idle controller, no question or image: `/` filters extension commands, skills and templates. Tap `/skill:sample` or `/check` to insert, edit arguments, then **Send**. “No matching commands” on empty filter. Unknown slash commands and `!` / `!!` shell input rejected, not silently sent as prompts. |
| I11 | **Partial** [registered buttons](../internal/service/bridge.ts#L100) and [panels](../internal/service/bridge.ts#L372) | **Mark ready · /mark-ready** invokes a validated command only for idle control without question. Wait for real effects. Observers can expand notices, status and text widgets. Custom terminal widget → PC. No general plugin runtime, background job feed or push signal. |
| I12 | **PC** [approved exceptions](parity.md#initial-release-decisions) | “Use Pi on the PC” for shell, independent queue removal, provider login/logout, trust, settings/scope changes, import/export/share, bug reports, custom terminal UI and full managers, hotkeys, external editor shortcuts and changelog. Discovery does not prove execution. |

**Question example.** On one phone, the same words “Overwrite report?” can appear as shaded command output (T10), a read-only pending title (A13), or a controller's confirmation (I06). Only the last sends an answer. The [service validates choices, deadline and dialog ID](../internal/service/service.go#L329). A second simultaneous standard question doesn't replace the first. See [handoff tests](../internal/service/lifecycle_test.go#L405) and [dialog limits](parity.md#extension-dialogs).

**Extension limits · I10–I12.** Up to 16 validated button definitions (`command` and `label` only), checked against Linux registration. Fetch again on a new pair; no APK change or downloaded code. Five notices plus 32 replaceable status/widget entries, each at most 4,096 UTF-16 units. Reflect removal, not a permanent transcript. Early startup calls may be missed. See [native command buttons](parity.md#native-command-buttons) and [installed resources](parity.md#installed-resources).

**With the keyboard open** (#15–18, #25–29, #31, #44, #46), keep the question or draft, readable output and fully named 48 dp actions ahead of model and extension controls. Try floating labels with 1/3/2 dp rest/focus/error borders; stack errors when tight. Icons fill on press, revert on cancel and stay filled only for selection. A sheet's top-right **Close** is not consent. The current narrow layout can hide all three busy actions.

## S · Sessions

**Find the right work, move between devices and recover · R1–R10.** [Live registry](../internal/service/service.go#L227), [saved history](../internal/history/history.go), [family events](../internal/service/events.go#L137) and [Android state](../android/app/src/main/java/dev/remotepi/State.kt) identify different things: `id` locates live work, `piId` identifies the Pi conversation, `viewId` distinguishes views such as changed branches, and `epoch` guards control. A saved row's ID refers to a history entry, not a live process.

### Pair or replace a phone

| ID | Evidence now | Unapproved proposal · action and recovery |
| --- | --- | --- |
| S16 | **Now** [private QR](installation.md#install-and-pair), [pair check](../internal/pair/pair.go#L233), [Android connection](../android/app/src/main/java/dev/remotepi/Connection.kt#L73) | On Tailscale run `remote-pi pair` privately. **Scan QR code** within two minutes; first valid scan grants Pi account access, no second PC prompt. “Contacting the PC…” → “Checking access…” → sessions only after authenticated connection. Camera/invalid code: check access and rescan. Expired/refused: fresh code. Lost confirmation: **Reconnect** with the saved key. No second active pair on either side. |
| S17 | **Now** local `forget`, Linux [revoke](../internal/pair/pair.go#L210) | “Forget this PC? This removes the key from this phone only.” **Cancel** / **Forget PC**. On Linux, `remote-pi revoke` closes access and invalidates the old key; pair a replacement with a new key. Denied access is not ordinary network loss. No invented PC name, route or trust badge. |

### Find, start or resume work

[Session list and project picker](../android/app/src/main/java/dev/remotepi/Screens.kt#L532) · [launch checks](../internal/service/service.go#L458) · [history restrictions](../internal/service/family_test.go#L38). Use bold **Live** and **Saved** headings, 1 dp full-width row dividers, project and status after title, whitespace between groups.

| ID | Evidence now | Unapproved proposal · action and recovery |
| --- | --- | --- |
| S01 | **Now** `list` → `sessions[]` with name, `cwd`, live, busy, compacting and owner | **API tests** then `/work/api · Busy · PC control`. Fall back to project or “Untitled session”. **Refresh** the list. Offline: “Last seen live”; disable opens and starts. Only history found in configured roots is listed; no per-turn time from row order. |
| S02 | **Now** local case-insensitive title/path filter | **Search sessions or projects** → flat results with valid Parent links → **Clear search**. Distinguish “No matching sessions”, “No sessions to show” and “Reconnect to see your sessions”. Returning to the previous query and position is proposed. |
| S03 | **Now** `start(cwd)` | **New session here** reuses a directory; **New session** → recent project or full absolute PC path. “Project directory unavailable” → correct the path. Start grants control before Pi is ready. |
| S04 | **Now** `watch(id, piId)` where known vs `resume(saved ID)` | Watch live read-only. Resume eligible history on its original branch in its original directory with control. No branch title supplied. Missing, replaced or already open? Show the error and **Refresh**, not a duplicate launch. |
| S05 | **Partial** live but not ready; [early terminal prompts](../internal/service/events.go#L58) stay local | “Waiting for Pi. Check the PC for prompts.” No trust flag. Never claim a trust request, approve it on Android or mistake startup for an ended process. |
| S06 | **Partial** `resumeBlocked` for recognized pi-subagents layouts | Keep the row visible: “PC only · Inspect on PC”. Resume and switch blocked for reserved history. Neither path, saved transcript, extension job nor process output establishes live ownership or interactive takeover. No inferred saved families. |

### Delegate, watch and return

[Managed launch](../internal/service/bridge.ts#L494) · [related snapshots](../internal/service/service.go#L172) · [family matching](../android/app/src/main/java/dev/remotepi/SessionTree.kt#L3) · [Back behavior](../android/app/src/main/java/dev/remotepi/Screens.kt#L106).

| ID | Evidence now | Unapproved proposal · action and recovery |
| --- | --- | --- |
| S07 | **Now** `child`, `/remote-child` or Pi tool `start_pi_session` | Ready controller: “Check the API tests” → **Start subtask**. Nonblank text, no image, question, compaction, pending send or image read. Direct `child` can launch during a reply. Same project, separate process. See launch routes below. |
| S08 | **Partial** `related.sessions` with live `parent`, matching `parentPiId` when supplied | Reveal “Subtask · API tests” automatically under its parent; expand/collapse family rows. Only open valid live links. Keep orphans reachable separately. No parent-side continuous progress, task summary or completion feed. |
| S09 | **Now** child `snapshot` has its own `messages`, `delta`, `tools`, `control`, `dialog` | Watch child output, then **Take control** there to stop, answer or send (I01–I08). Opening is not a takeover. Parent work can continue under a different owner. |
| S10 | **Now** `idle`, `exit`, identity changes | Idle removes activity; exit means “Session ended”, not success. Back currently watches an eligible live parent when connected and not sending or reading an image, otherwise Sessions. A changed Pi ID severs obsolete links; a branch change alone doesn't. |
| S11 | **Partial** [detach and grant](../internal/service/service.go#L136) vs [failed open](../android/app/src/main/java/dev/remotepi/RemoteModel.kt#L103) | Release or owner disconnect leaves no owner. Successful switch detaches prior control. A rejected watch can leave hidden control and a late snapshot. Keep the original conversation and **Release** reachable on failure; don't let a late update redirect navigation. |

**Launch routes · S07–S09, T08.** Only [direct `child`](../internal/service/service.go#L407) gets `launched` (not ready or done); idle `/remote-child` gets prompt dispatch, then a notice on launch. `start_pi_session` returns text. On launch error show the cause; on missing confirmation check for a live child before trying again. Show the live link as soon as reported, even while waiting for Pi. Watch independently; wait for readiness before sending. [Extension-routed asynchronous runs](parity.md#child-paths), blocking foreground tasks, retained history and one-shot jobs don't establish managed takeover.

**[Proposed return rule](android-workflow-audit.md#proposed-task-hierarchy) · S02, S10–S11.** Back hides the keyboard first. From a parent's child link, watch that verified parent. From search, detach and restore results; keep **Parent** separate. This entry-path distinction is not current behavior.

### Inspect, change branch or end work

[Details and session controls](../android/app/src/main/java/dev/remotepi/Screens.kt#L213) · [statistics and tree points](../internal/service/bridge.ts#L128) · [Pi navigation](../internal/service/bridge.ts#L444) · [parity evidence](parity.md#core-laptop-actions).

| ID | Evidence now | Unapproved proposal · action and recovery |
| --- | --- | --- |
| S12 | **Now** idle controller, no question; `forkPoints` with `entryId`, role, preview and `inactive` | **Tree** → “Other branch” where marked. **Open** a completed assistant reply (`navigate`, same Pi ID); **Fork here** on an active entry or **Clone session** at the tip → new Pi ID. No messages? Say so. Canceled navigation keeps the view. Never treat a fork as a managed child. |
| S13 | **Now** `rename` → `name` | Ready controller without question or compaction: **Session name** → “API tests” → **Save**. Nonblank, no controls, ≤120 code points. Show count and validation by field. Confirm from returned name, same Pi ID. |

These are native equivalents, not necessarily discoverable slash commands:

- **Session details** (I09, S13) · Ready observers and controllers without an open question can inspect the directory, available Pi ID, message/tool counts, token usage and cost, context, model, thinking, scope, steer/queue modes and automatic settings. Use “Waiting for Pi…” then the returned rows, “Unknown” where supplied, or the error. Totals are session statistics, not progress or a bill for this reply.
- **Copy last reply** (A08, A12) · Local action from details on the last nonblank assistant message, not the live delta. No separate stop reason on transcript messages. Mark the clip sensitive; clipboard sync is still possible. Above 100,000 UTF-16 units or on clipboard failure: “Cannot copy this reply.”
- **Reload Pi resources** (I10–I11), **Compact session** (A18), **Quit session** (A22) · Idle controller without a question. Reload refreshes inventory without intentionally changing view. Confirm “Quit this session? Pi will exit on the PC. Saved history stays on the PC.” `stop` requests shutdown, unlike reply `abort`. Wait for `exit`; surface pending-work or other rejection.

### Recover without sending twice

[Connection lifecycle](../android/app/src/main/java/dev/remotepi/RemoteModel.kt#L34) · [draft key](../android/app/src/main/java/dev/remotepi/State.kt#L21) · [control and recovery](design.md#control-and-recovery).

| ID | Evidence now | Unapproved proposal · action and recovery |
| --- | --- | --- |
| S14 | **Partial** foreground retries after ordinary paired connection loss; saved selection rewatched by live ID only | “Disconnected from PC” → **Reconnect** → wait for fresh snapshot before live text or actions. Restore messages, partial, tools, panels, question and actual owner without takeover. Warn “Session changed on the PC” for a changed Pi ID or “View changed on the PC” for a new view; no branch name or exact cause inferred. Missing live work → Sessions. Access denied → check pairing, not a retry loop. |
| S15 | **Partial** same-view in-memory draft and warning survive direct reconnect; Back omits image | Preserve text, attachment and warning together on uncertain delivery. No automatic retry, even after foregrounding. A different live/Pi/view ID clears input; legacy peers use epoch when view ID is absent. Rewatch, reload and canceled navigation shouldn't redirect drafts. Process recreation can restore selection, not authority or a durable draft. |

## Review the transitions, not just the end states

Use synthetic starting states, perform the action, then hold the result for inspection. No votes from previews. The following are checks for the four companion sections, **not** additional screen approvals or passing results.

- **A:** Delay a real chunk, scroll away, stop and reconnect. Compare restored, ended and live text. Include `say` success, blank and failure, manual compaction and a retry setting without retry events.
- **T:** Run parallel reads with duplicate names, missing targets and an unmatched result; expand long output, a failed edit and an inert fake approval. Compare text-only output with a clearly labeled verified diff fixture.
- **I:** Transfer all four question kinds, including expiry and rejected stale answers. Try a busy draft, unknown command, unavailable model and retired extension button. Keep output and Stop, Steer and Queue reachable above the keyboard.
- **S:** Compare launch vs watch, saved vs managed, PC trust, child return and failed navigation. Disconnect after an image send; test direct reconnect and Back. Change branch on PC, end work, deny access and replace the pair.

**Cross-cutting checks · R1, R9, R11.** Keep Android native Kotlin/Compose/Material 3, Linux Go and TypeScript only for Pi integration. Preserve certificate-specific mutual TLS, Keystore, [secure windows](../android/app/src/main/java/dev/remotepi/MainActivity.kt#L11) and [backup exclusions](../android/app/src/main/AndroidManifest.xml). No private material in previews, logs, backups or relay storage. A successful connection doesn't prove the route or retention policy.

Review each example in cool slate and warm paper, regular ink on fills, text ≥4.5:1 and essential boundaries ≥3:1. Reserve current/proposed screen comparisons for after map approval. Recheck light **Forget PC**. Test focus, non-color labels, reduced motion, 200% text, narrow width, cutout, actual insets, gesture/three-button navigation and Back with keyboard open and closed. Font packaging, the [six workflow risks](android-workflow-audit.md#ranked-risks-and-required-checks), deferred physical accessibility and the [physical trial](release-checks.md#physical-trial-gate) remain separate from design review.
