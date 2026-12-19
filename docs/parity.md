# Pi compatibility and parity

Baseline: Pi 1.10.0 on Linux. Parity means equivalent actions, not the terminal layout or the RPC command list. The tables distinguish discovery, service tests and Android evidence. See the [workflow checklist](android-workflow-audit.md) for integrated Android checks.

## Initial release decisions

The owner approved PC-only shell control and independent queue removal.
Provider login, logout, project trust, general settings changes and model scope changes stay on the PC.
Session import, export, sharing and bug reports also stay on the PC.

Use the PC for custom terminal dialogs and widgets, including the full llama.cpp and MCP managers.
Terminal hotkeys, external editor shortcuts and the Pi changelog stay on the PC.

## Core laptop actions

| Action | RPC evidence or gap | Native action status |
| --- | --- | --- |
| Prompt, attachments | `prompt` accepts text and images | `TestAndroidWorkflow` sent a prompt and a PNG through the system picker. |
| Steer | `steer` | `TestBusyInput` verified delivery to Pi and rejection while idle. |
| Queue or clear follow-up | `follow_up`, `clear_queue` | `TestBusyInput` verified Queue. `TestStopRestoresQueueToPC` verified that Stop reply restores queued text to the PC editor. Use the PC to clear the queue without stopping the reply. |
| Interrupt | `abort` | `TestAndroidWorkflow` canceled a reply and sent another prompt. |
| Shell and cancel | `bash`, `abort_bash` | PC only. `TestProjectCommands` verified rejection of `!` and `!!` before model dispatch. |
| /settings | No general settings dialog | Read Steer, Queue, compaction and retry settings in Session details. Change them on the PC. |
| /model | `get_available_models`, `set_model` | `TestModelOptions` verified the selected model in the provider request |
| /thinking | `set_thinking_level` | `TestModelOptions` verified high in a new observer snapshot |
| /scoped-models | No equivalent picker | Session details show the scope. Scope changes need the PC. |
| /login | No provider login dialog | PC only |
| /logout | No provider logout command | PC only. |
| /llama | Listed by the extension inventory | `TestBuiltinExtensionWarnings` received the setup warning. The configured model manager remains unverified. |
| /new | `new_session` | `TestAndroidWorkflow` started parent and child sessions. |
| /resume | `switch_session` needs a path, not a picker | `TestAndroidHistory` restored both projects and the active branch. |
| /name | `set_session_name` | `TestAndroidHistory` renamed a saved session after resume. |
| /session | `get_state`, `get_session_stats` | `TestSessionDetails` checked read-only access, message counts and omission of private settings |
| /tree | `get_tree` reads but does not navigate | `TestPhoneTree` restored another branch at a completed reply without a new session |
| /fork | `get_fork_messages`, `fork` | `TestPhoneFork` verified a new Pi ID and the selected history |
| /clone | `clone` | `TestCloneAndReload` verified the current branch tip and a new Pi ID. |
| /compact | `compact` | `TestPhoneCompaction` verified cancellation and completion. Compact session uses no custom instructions. |
| /import | No equivalent import command | PC only |
| /copy | `get_last_assistant_text` plus local clipboard | Copy the last completed reply from Session details. The app marks the clip as sensitive. |
| /export | `export_html` alone does not cover JSONL | PC only. |
| /share | No equivalent share command | PC only. |
| /bug | No equivalent report command | PC only |
| /trust | No equivalent trust dialog | PC only. |
| /mcp | Listed by the extension inventory | With no enabled server, Pi reports an informational notice for `/mcp reconnect`. `TestBuiltinExtensionWarnings` checked its text, not severity. The manager and real connections remain unverified. |
| /reload | No built-in reload command | `TestCloneAndReload` found a new template without a session ID change. |
| /hotkeys | No terminal keybinding screen | PC only |
| /changelog | No equivalent screen | PC only. |
| /quit | Close child input for orderly shutdown | `TestResumeBranch` verified normal Pi shutdown and file retention. `TestModelOptions` rejected Quit during a reply. |

The service uses Pi extension events, not RPC. The model test used Pi 1.10.0 and a synthetic provider.
It did not test provider credentials, global defaults or scoped model settings.

Android limits copying to 100,000 UTF-16 units. The sensitive flag requests preview protection. It does not prevent clipboard access or synchronization.
Do not copy private content to a shared clipboard.

## Extension dialogs

| Request | Evidence from Pi 1.10.0 with a synthetic extension |
| --- | --- |
| Confirmation | `TestOpenQuestionHandoff` accepted a PC answer and a remote answer after takeover. |
| Selection | The service rejected an unknown choice. A new observer saw the original ID and deadline. |
| Input | Pi received text, cancellation and a timeout. The service rejected a late answer. |
| Multiline editor | Pi received two lines and cancellation. After takeover, the PC submitted the original text. |
| Custom terminal dialog | `TestDialogBoundaries` rejected a remote answer. The PC completed the dialog after takeover. |

`TestDialogBoundaries` verified that a second simultaneous input returns no value. The first confirmation still accepts an answer.
The tests did not cover transfer of unsent edits or the external editor shortcut.

## Native command buttons

A trusted Linux extension can add a button to the Android session. Register the command and the event listener when Pi loads the extension.

```ts
pi.registerCommand("mark-ready", {
  handler: async () => { pi.setSessionName("Ready"); },
});
pi.events.on("remote-pi:buttons:v1", register => {
  if (typeof register === "function") {
    register({ command: "mark-ready", label: "Mark ready" });
  }
});
```

Pi requests definitions at session start. Register them synchronously. Keep the definition on Linux.
The bridge accepts up to 16 buttons. Each definition has only two fields:

- `command`: Use a registered extension command without the slash or arguments. Start with a lowercase ASCII letter. Use up to 48 lowercase ASCII letters, digits or hyphens.
- `label`: Start with a letter or digit. Use up to 48 letters, digits, combining marks, spaces, periods, underscores or hyphens.

Android shows the label and command name. Only the controller can use the button in an idle session without an open dialog.
The service checks the command against the session inventory. The bridge checks the current Pi registration before dispatch.

## Extension updates

`TestExtensionPanels` verified a warning, status replacement, a multiline widget and removal with Pi 1.10.0.
A new observer received the same entries. The bridge removed terminal colors and sent a PC-only label for a custom clock component.

The bridge keeps five notices and 32 status or widget entries per session. Each entry holds up to 4,096 UTF-16 units.
The bridge observes calls after it installs the UI handlers. The test did not cover earlier startup calls.

## Installed resources

The baseline uses `get_commands` in an offline, nonpersistent Pi process. It does not send prompts.
The service must discover resources again for each project. Do not hardcode this list.

| Resource | Observed names or actions | Status |
| --- | --- | --- |
| Ponytail | ponytail, review, audit, gain, debt, help, task-to-pr | Discovery only |
| Pi Subagents | run, subagents, fleet, watchdog, cost, doctor, inspect-rpc, guide, refine, detach, stop, steer, prompt-workflow, models, profiles, load-profile, refresh-provider-models, generate-profiles | Discovery only |
| Web access | websearch, curator, google-account, search | Discovery only |
| Effort | effort, fast | Discovery only |
| Fusion | fusion, fusion-models | Discovery only |
| Background tasks | bg, tasks, bg-tasks, bg-clear, bg-update, jobs, logs, kill | Discovery only |
| Sideshow | sideshow | Discovery only |
| Simplified Technical English | ste | Discovery only |
| Guarded goal | goal | Discovery only |
| Templates | Six prompt templates | Discovery only |
| Skills | Twelve skill commands | Discovery only |

## Child paths

- A managed child needs its own Pi process, identity, and input gate. A saved file alone does not give live control.
- Native asynchronous subagents use a separate session. The extension routes steering and follow-up requests to that session.
  A Pi 1.10.0 sandbox probe with pi-subagents 0.90.0 found a live run through `status` and sent `steer`.
  The parent answered separately. The child received the marker after the queue receipt and rejected steering after exit.
  This tests the extension bridge, not the phone or service.
- Foreground tasks can block the parent. A retained session can resume after exit. Neither behavior proves independent live control.
- External one-shot jobs can close standard input after the first request. Do not claim they support interactive takeover.
