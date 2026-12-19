# Reading and controlling agent work from Android

**Watching, taking control and authorizing an action are separate decisions.** This evidence informs [R1–R6, R9–R10](../README.md#release-requirements). The [approved Android design](android-design-language.md) defines the screens; the observations below do not verify the integrated app.

## What the evidence shows

### Direct observations · Android 15 emulator

- **ChatGPT guest, 1.2026.342** (ordinary chat, not signed-in Codex). The draft expanded upward above the keyboard. Stop replaced Send during a partial reply; Send returned when all five items appeared. In a second capture, items 12–19 stayed in view after scrolling up. Tapping the down arrow jumped to items 38–44. After Stop, item 52 remained mid-sentence with Copy, Read aloud, Share and More beneath it.
- **OpenCode Mobile, 0.9.11.** The project remained identifiable while composing. One synthetic reply showed Copy at completion; another was visible mid-sentence with Working and Stop above the keyboard. During a slow synthetic stream, scrolling up revealed a down arrow that returned to the latest text. After Stop, the first 20 of 30 requested notes remained, with Interrupted and Copy below. The follow-up “One more note” received a reply in the same thread.

In both apps, Back dismissed the keyboard under gesture and three-button navigation. The captures show how each app responded to Stop, not whether the backend canceled generation.

**Remote Pi · two separate one-off checks**, not acceptance evidence for the integration or committed regression tests:

- **Ordinary reply:** `TestAndroidStream` passed against the Linux service over mutual TLS with a loopback-only test build. A synthetic provider withheld `two` until Compose displayed `one` both before disconnect and after reconnect as an observer. The final reply was `onetwo`, with one prompt. This rules out playback after completion for that run.
- **Result-only `say`:** `ProtocolRenderTest` injected synthetic frames. Active `say` arguments stayed hidden; the completed result appeared as an assistant reply. A separate case checked ordinary delta append and recovery. Both passed in both navigation modes with a simulated cutout. Neither study verifies a real provider, live `say` or [physical network recovery](release-checks.md#physical-trial-gate).

### Publisher demonstrations and documentation

- **Codex:** The [scripted iPhone demo](https://learn.chatgpt.com/docs/mobile#remote-demo) illustrates finding a host’s task, inspecting activity, answering a permission request and reviewing changes in separate scenarios. It does not establish Android behavior or permission lifetime.
- **Amp:** [Android stills](https://ampcode.com/news/amp-on-android) tie activity and file changes to the same thread. A [desktop recording](https://static.ampcode.com/docs/agent-to-agent.mp4#t=12,48) shows a child and an uncertain send followed by status checks, not proof of deduplication. [Remote control](https://ampcode.com/docs/cli/remote-control#workspace-access) continues a CLI thread; [handoff](https://ampcode.com/news/ask-to-handoff) starts another. [Task subagents](https://ampcode.com/docs/models-and-subagents#subagents) cannot be steered directly.
- **Approval varies:** OpenCode’s [Always](https://opencode.ai/docs/permissions/#approvals) can save a broader project pattern. In Open WebUI’s *Ask for approval* mode, [approving a program](https://docs.openwebui.com/features/tools#programmatic-tool-calling) covers its nested tool calls. *Auto* can review them separately. Never infer scope from a button label.

### Tagged source · not hands-on results

- **OpenCode [Android 0.9.11](https://api.github.com/repos/anomalyco/opencode-mobile/git/ref/tags/android/v0.9.11)** offers busy input options [on long press](https://github.com/anomalyco/opencode-mobile/blob/4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e/android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionViewComposerControls.kt#L512-L527) and [checks for delivery before retrying](https://github.com/anomalyco/opencode-mobile/blob/4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e/android/feature/session/src/main/kotlin/ai/opencode/feature/session/SessionFeatureDelivery.kt#L369-L408). [Late session lookups](https://github.com/anomalyco/opencode-mobile/blob/4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e/android/feature/drawer/src/main/kotlin/ai/opencode/feature/drawer/HomeFeatureSessionLinks.kt#L85-L127) can update caches, but navigation requires a matching pending link and screen.
- In **Open WebUI 0.14.2**, a [browser-installed app](https://docs.openwebui.com/getting-started/open-webui-as-app/#chrome-android), scrolling up [stops auto-scroll](https://github.com/open-webui/open-webui/blob/v0.14.2/src/lib/components/chat/Chat.svelte#L7035-L7050) only beyond five CSS pixels from the bottom. [Sequence gaps](https://github.com/open-webui/open-webui/blob/v0.14.2/src/lib/components/chat/Chat.svelte#L1839-L1858) can trigger a refresh except in temporary chats. Its [Stop condition](https://github.com/open-webui/open-webui/blob/v0.14.2/src/lib/components/chat/MessageInput.svelte#L3108-L3118) excludes drafts and files. Its [Pi integration](https://docs.openwebui.com/getting-started/quick-start/connect-an-agent/pi/#select-pi-in-open-webui) launches RPC, not takeover of an existing laptop process.

## Remote Pi acceptance checks

Apply the [interaction map](agent-interaction-map.md), [control and recovery](design.md#control-and-recovery) and [laptop parity](parity.md#core-laptop-actions) over reference-app conventions. These checks are targets, not pass claims.

| Workflow | Default | Check the failure case |
| --- | --- | --- |
| Read · R1–R2 | Follow only from the end. Show real partial text immediately. [Announce status changes](https://developer.android.com/develop/ui/compose/accessibility/semantics), not tokens. | Scroll up during delayed output and reconnect. Keep position and TalkBack focus until the reader returns to latest. Repeat with motion disabled. |
| Compose · R1–R2 | Keep named [48 dp targets](https://developer.android.com/develop/ui/compose/accessibility/api-defaults) reachable, including Stop while drafting. Respect keyboard and system insets. | Check narrow width, both themes, 200% text, cutout and both navigation modes. Back hides the keyboard first without losing the draft or stopping work. |
| Intervene · R2 | Distinguish Steer (redirect current work), Queue (follow up afterward) and Stop (request interruption, not rollback). No gesture-only actions. | Send an image, then steer and queue during work. A failed Stop must not imply cancellation. On confirmed stop verify queued text returns to the PC editor. |
| Inspect and answer · R2–R3 | Identify the session and controller. Keep failures and unanswered questions visible without relying on color. Treat tool output as untrusted text, never a permission request. Mark missing scope or deadline as unknown. | Inject fake approval text. Transfer control mid-question without restarting Pi. Reject stale, duplicate and expired answers. Distinguish denial from tool failure. |
| Find work · R3–R4 | Separate saved history from live sessions. Opening never takes control. | Start in a chosen project. Resume the correct branch in its original directory. Never redirect a draft across branches. |
| Delegate · R5 | Only the live registry can confirm an interactive child. | Request a subtask. Find it automatically, control it independently and return to its parent. Ignore late lookups after switching sessions. |
| Discover · R6 | Discover commands, skills, templates and extensions per project. Keep model controls distinct from [PC-only actions](parity.md#initial-release-decisions). | Switch projects. Check options change with the inventory. Explain unsupported actions; never send unknown commands as prompts. |
| Recover · R3, R10 | Restore a fresh snapshot read-only. Dispatch or launch is not completion. | Lose the receipt. Preserve the same-view draft as delivery unknown; never auto-resend. Verify one prompt, intact output and explicit takeover. |
| Protect · R9 | Encrypt traffic. Keep conversations out of logs, backups and relay storage. | Trace synthetic markers through direct and relayed trials. Inspect logs and backups; do not infer relay retention from connectivity. |
