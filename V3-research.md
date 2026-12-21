# Pi Remote V3 · A programmable Android controller

Research checked December 20, 2026. The prototype is an offline browser simulation. The experiments below run separately from the phone UI.

## The decision

Give Pi two distinct operations. **Show an answer** creates an interactive surface inside a message. **Change my controller** proposes a change to named parts of the app. Pinning an answer is the bridge between them. A model can choose a new arrangement of familiar controls. A host extension can keep it working after that model turn ends.

For the first Android experiment, use Jetpack Compose for the app, AndroidX A2UI for live cards, and a controller API for placement, gestures, scope, undo and session management. Keep the saved layout independent of the renderer. Evaluate OpenUI Lang for model-authored interactive answers if writing a compact UI description matters more than incremental updates to an existing screen.

## Linked sessions: Pi can operate the app

In [the demo](http://127.0.0.1:4173/#sessions), the original Pi session asks the phone to open **Theme review**. Edit the prompt, optionally authorize one automatic follow-up, and tap **Start session**. Open the new session, send a direct message, share a reply, or disconnect. **Inspect the exchange** shows the request and the replies that came back. All text and timing in the demo are simulated.

**Proposed contract.** The phone initiates each authorized operation. The companion on the computer owns the actual Pi processes, session files and delivery records. A renderer can show a button; it has no authority to create a process.

1. Pi A calls a registered controller tool with `session.start`, a request ID, a project reference and a starting prompt. The companion binds the caller to A and forwards the request to the paired phone. Show the exact prompt, workspace and requested follow-up allowance. No automatic start while the phone is offline.
2. The phone approves or declines. On approval it issues `session.create` with an idempotency key. The host verifies the grant and starts a separate `pi --mode rpc` process for B. It resolves the project locally, records B's actual session ID and submits the prompt. `new_session` on A would replace A’s active context and cannot give us two concurrent sessions.
3. The phone can address B directly or accept `session.send` from A for this named link. If B is busy, queue an ordinary message with `streamingBehavior: "followUp"` or defer it until idle. A terminal-owned session stays unavailable. Only the host maps opaque IDs to running processes. The two histories are independent; files in the workspace are shared.
4. B returns `session.reply` with `inReplyTo`. The controller delivers an attributed result to A, which can consume it in a later turn. Only a completed reply to a routed request is forwarded. A direct phone conversation is not mirrored. Earlier direct messages can still influence B’s future answers. Unlinking stops forwarding and leaves B available.
5. Keep a durable request ledger with source, target, expiry and delivery status. Reconnect by request ID. Treat ambiguous delivery as unknown until reconciled; replaying a prompt can repeat work. A reply grants no new authority. Limit automatic turns, cost and concurrent sessions. If Android suspends the app, keep accepted work running on the host and hold new phone decisions for reconnect.

These operation names are proposed Pi Remote APIs. Use [Pi extension tools](https://docs.pi.dev/latest/extensions) for the command channel and [standard Pi RPC](https://docs.pi.dev/latest/rpc-commands) for process control. Separate machine-readable requests from rendered content. Treat replies as untrusted data with provenance, never as a slash command or permission grant. Do not block a Pi tool waiting indefinitely for another Pi to answer; return a request ID and deliver the result asynchronously. This also lets the user continue either conversation from the phone.

## What ran locally

| Experiment | Observed result | Limit |
| --- | --- | --- |
| [A2UI web core](https://www.npmjs.com/package/@a2ui/web_core) `0.18.0` | Created a v0.9 surface using the basic catalog. The same `/status` signal moved through Starting → Running → Reply ready. No action fired from the updates; one explicit `session.open` was delivered. Strict validation rejected an unknown component. | The default processor in this experiment returned no validation error for an unknown component. Enable explicit validation and check the app's action policy independently. |
| [OpenUI Lang core](https://www.npmjs.com/package/@openuidev/lang-core) `1.3.1` | Parsed `root = SessionCard("Theme review", $status, "session.open")`. Before completion the parser exposed `session.` with `partial: true`. After completion, the store supplied the same three status values without reparsing. | `SessionCard` is our own schema. This test evaluated props; it did not exercise native button dispatch. Wait for the complete validated action before making it actionable. |
| Pi CLI `1.10.0` | Two real, isolated RPC processes received a starting prompt, a follow-up and a routed reply. The test asserted distinct session IDs, distinct files and the exact message history of each process. | A scripted loopback model and a Node test stood in for inference and phone approval. Tools, extensions and MCP were disabled. No production transport, Android runtime or subagent extension was involved. |

The stronger reason to start with A2UI here is that the companion already knows the session ID, status and permitted actions. It can emit small updates directly. OpenUI was compact for an answer authored from scratch. Both need the same controller, and neither test measured native rendering latency or model accuracy.

### Reproduce the experiments

Run from the repository root with Node 24 and `pi` on PATH. The Pi test uses temporary configuration and session files and a loopback HTTP server with scripted answers. The second test keeps the JavaScript libraries outside the offline prototype.

```sh
node experiments/pi-sessions.mjs
lab=$(mktemp -d)
npm install --prefix "$lab" --ignore-scripts @a2ui/web_core@0.18.0 @openuidev/lang-core@1.3.1 zod@4.6.7
cp experiments/renderers.mjs "$lab/"
node "$lab/renderers.mjs"
```

## What OpenAI actually built

[OpenAI’s engineering account](https://openai.com/index/how-we-built-intelligent-ui/) calls the format “MDX-like” and describes its own component library. There is no confirmed MDX fork or compatibility guarantee. Markdown carries prose, JSX describes the interface, and JavaScript handles state and callbacks. A server compiler processes the response incrementally. A sandboxed client runtime executes the program and sends updates to native renderers.

Two details matter on a phone:

- Incomplete Markdown and JSX are closed as the response arrives. Early controls can become usable before the entire answer is complete. A user's changes survive later updates. In Pi, switching from context to cost should stick even when a new usage sample arrives.
- OpenAI reports performance issues with multiple mobile WebViews. Its sandbox also limits access outside the answer. Changing the app’s composer or a permanent gesture needs a separate, explicitly granted capability.

I found public examples and architecture, but no official downloadable Intelligent UI compiler, formal grammar or Android runtime. [ChatKit widgets](https://developers.openai.com/api/docs/guides/chatkit-widgets/) and [Apps SDK / MCP Apps](https://developers.openai.com/apps-sdk/build/chatgpt-ui/) are distinct integrations. Neither supplies that native renderer.

## What can ship in a native controller?

| Option | Verified capability | What Pi Remote would still own |
| --- | --- | --- |
| [AndroidX A2UI](https://developer.android.com/develop/ui/compose/agentic) | Native Compose catalogs, progressive rendering and data bindings. AndroidX [1.0.0-alpha03](https://developer.android.com/jetpack/androidx/releases/a2ui-compose) implements protocol [0.9.1](https://a2ui.org/specification/v0.9.1-a2ui/). | Pin the supported schema. [Protocol 1.0](https://a2ui.org/specification/v1.0-a2ui/) changes envelopes and bindings. Validate messages, map events, and handle unsupported surfaces. |
| [OpenUI Lang for Kotlin](https://github.com/thesysdev/openui/tree/main/packages/kotlin-lang) | MIT-licensed parser and `com.openui:openui-compose`. Component definitions come from annotated composables. Its documented test configuration includes minSdk 26. | Supply the catalog, prompts, actions and transport. Some inputs disable interaction during streaming. Test that behavior before promising ChatGPT-style early interaction. |
| [Vercel json-render](https://github.com/vercel-labs/json-render), [Streamdown](https://github.com/vercel/streamdown) | JSON catalogs with React Native support in the former; streaming Markdown in React in the latter. | No verified drop-in native Jetpack Compose renderer for either. |
| [MCP Apps](https://github.com/modelcontextprotocol/ext-apps) | Interactive web resources and a standard bridge to host tools. | A sandboxed web host, origin and capability checks, networking rules and lifecycle. Consider later for specialized web tools. |
| [Android Glance](https://developer.android.com/develop/ui/compose/glance/build-ui) | Android home-screen widgets with `RemoteViews` constraints. | Separate implementation if we later want a launcher widget. The V3 test strip lives inside the app. |

The Android findings are from documentation and source. No Android library was compiled or benchmarked in this exploration.

## How Pi would drive it

1. **Claim the session.** The service owns one Pi RPC process while the phone controls the session. A terminal-owned session remains unavailable. A disconnected phone does not release a running job. Reliable exclusion still requires cooperation from terminal launches; process detection alone cannot enforce it.
2. **Advertise capabilities.** Android sends a versioned list of supported components, insertion points, allowed gestures and registered actions. A [Pi extension](https://docs.pi.dev/latest/extensions) uses `before_agent_start` for a short phone hint and `pi.registerTool` for discovery and proposals. Return only the necessary view state; exclude secrets and draft text by default.
3. **Render and bind.** The host validates the proposal and maps it into a known catalog. Use stable component IDs. An extension listens for tool events and updates bound data. A reliable passed/failed count needs structured test-runner output; a generic shell event alone cannot supply it.
4. **Route taps.** Local interactions such as switching chart tabs or quoting stay on the device. For remote actions, send the session, component, revision and registered action ID. A handler can run without another model call. [Pi RPC commands](https://docs.pi.dev/latest/rpc-commands) can dispatch a registered slash command through `prompt`, including during streaming. Verify registration before sending; `steer` and `follow_up` are unsuitable for extension commands.
5. **Reconnect safely.** Send a fresh snapshot and activity state after reconnect. Reject stale taps and deduplicate consequential actions. Clean up listeners on `session_shutdown`, then register again on `session_start`. Preserve user-selected chart tabs, drafts and scroll position across updates.

[Stock Pi RPC UI](https://docs.pi.dev/latest/rpc-extension-ui) supports dialogs, editor text, notifications, status and text widgets. `ctx.ui.custom()` returns `undefined` under RPC. Rich surfaces need a separate contract. A local authenticated channel between the extension and companion service can carry them alongside normal Pi RPC. The phone only connects to the companion.

### Example proposed controller request

```json
{
  "version": 1,
  "operation": "preview",
  "controls": [
    {"id": "usage", "slot": "aboveComposer", "component": "UsageMeter", "bind": "session.usage"},
    {"id": "review", "slot": "composer", "component": "Button", "label": "Review", "action": "review.run"}
  ]
}
```

This example is our proposed API. Android would translate validated controls into the installed components. Model-authored expressions, arbitrary intents and downloaded native plugins are outside the initial design. New native capabilities require an app update. [Google Play policy](https://support.google.com/googleplay/android-developer/answer/9888379) restricts executable downloads. Host extensions also run with host permissions: a protected phone confirmation cannot constrain an unrestricted host shell. Real deployment protection must be enforced at the host or deployment service.

## Smallest useful integration test

Send the same usage answer through each native renderer. Interrupt the stream, change tabs, rotate the phone, reconnect, then pin the meter. Have a real extension rerun one test and update the meter without another model call. Verify that an unknown component falls back to text, an outdated action is rejected, a saved layout can be restored, and approval cannot be replaced by the generated UI. Compare time to first usable control, malformed outputs, token usage and retained input state across providers before choosing the authoring format.
