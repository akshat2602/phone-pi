import { stripVTControlCharacters } from "node:util";
import { Socket } from "node:net";
import { createInterface } from "node:readline";
import { randomUUID } from "node:crypto";
import { getSupportedThinkingLevels } from "@earendil-works/pi-ai/compat";
import { Type } from "@earendil-works/pi-ai";
import { ExtensionEditorComponent, type ExtensionAPI, type ExtensionContext, type ExtensionUIDialogOptions } from "@earendil-works/pi-coding-agent";

type Action = { op: "clone" | "reload" | "stop" | "compact" | "details" | "button" | "model" | "thinking" | "prompt" | "steer" | "queue" | "abort" | "redraw" | "rename" | "forkPoints" | "navigate" | "fork"; piId: string; text: string; viewId?: string; ticket?: string; image?: { mimeType: string; data: string } }
  | { op: "answer" | "cancelDialog"; ticket: string; piId: string; text: string }
  | { op: "result"; ticket: string; error?: string; text: string };

type Message = { role: string; toolName?: string; toolCallId?: string; isError?: boolean; content?: string | { type: string; text?: string; name?: string; id?: string; arguments?: unknown }[]; errorMessage?: string };

// Never forward shell arguments, file contents or extension input as labels.
function toolTarget(name: string, args: unknown) {
  if (!args || typeof args !== "object") return;
  if (name === "bash" && "command" in args && typeof args.command === "string") {
    return args.command.trim().match(/^(go test|git (?:diff|status)|npm test|npx playwright test|pytest|cargo test)(?=\s|$)/)?.[1];
  }
  if (["read", "write", "edit", "ls", "grep", "find"].includes(name) && "path" in args && typeof args.path === "string") {
    const file = args.path.split("/").pop();
    if (file && !/[\x00-\x1f\x7f\u202a-\u202e\u2066-\u2069]/.test(file)) return file.slice(-96);
  }
}

function display(message: Message, targets?: Map<string, string>) {
  const content = message.content;
  const text = typeof content === "string" ? content : content?.map(part => {
    if (part.type === "text") return part.text;
    if (part.type === "toolCall" && part.id && part.name) {
      const target = toolTarget(part.name, part.arguments);
      if (target) targets?.set(part.id, target);
    }
    if (part.type === "image") return "[Image]";
  }).filter(Boolean).join("\n");
  if (message.role === "toolResult") {
    const callId = message.toolCallId;
    const target = callId ? targets?.get(callId) : undefined;
    if (callId) targets?.delete(callId);
    return { role: message.isError ? "toolError" : "toolResult", callId, target, tool: message.toolName,
      text: [message.toolName, text].filter(Boolean).join("\n") };
  }
  return { role: message.role, text: [text, message.errorMessage].filter(Boolean).join("\n") };
}

// Pi reloads the extension on session changes. Keep one reader for the inherited socket.
const host = process as NodeJS.Process & { remotePi?: { socket: Socket; viewId: string; receive: (action: Action) => void; close: () => void } };
function connection() {
  if (host.remotePi) return host.remotePi;
  const socket = new Socket({ fd: 3, readable: true, writable: true });
  const link = host.remotePi = { socket, viewId: "", receive: (_: Action) => {}, close: () => {} };
  createInterface({ input: socket, crlfDelay: Infinity }).on("line", line => link.receive(JSON.parse(line)));
  socket.on("error", () => socket.destroy());
  socket.on("close", () => link.close());
  return link;
}

export default function remote(pi: ExtensionAPI) {
  const link = connection();
  const pending = new Map<string, (response: Extract<Action, { op: "result" }>) => void>();
  const emit = (type: string, fields: object = {}) => link.socket.write(JSON.stringify({ type, ...fields }) + "\n");

  function request(type: "spawn" | "claim" | "switch", text: string): Promise<string> {
    return new Promise((resolve, reject) => {
      const ticket = randomUUID();
      const timer = setTimeout(() => {
        pending.delete(ticket);
        reject(new Error("No reply from Remote Pi"));
      }, 5000);
      pending.set(ticket, reply => {
        clearTimeout(timer);
        pending.delete(ticket);
        if (reply.error) reject(new Error(reply.error));
        else resolve(reply.text);
      });
      emit(type, { ticket, text });
    });
  }

  function modelName(model: { provider: string; id: string }) {
    return model.provider + "/" + model.id;
  }

  function options(ctx: ExtensionContext) {
    const model = ctx.model;
    return {
      model: model ? modelName(model) : "", models: ctx.modelRegistry.getAvailable().map(modelName),
      thinking: pi.getThinkingLevel(), levels: model ? getSupportedThinkingLevels(model) : [],
    };
  }

  function publishOptions(ctx: ExtensionContext) {
    emit("options", { piId: ctx.sessionManager.getSessionId(), options: options(ctx) });
  }
  pi.on("model_select", (_, ctx) => publishOptions(ctx));
  pi.on("thinking_level_select", (_, ctx) => publishOptions(ctx));

  const buttons = new Map<string, string>();
  function discoverButtons() {
    buttons.clear();
    const registered = new Set(commands().filter(c => c.source === "extension").map(c => c.name));
    // Extensions supply data synchronously. Only a registered command can receive a click.
    pi.events.emit("remote-pi:buttons:v1", (definition: unknown) => {
      if (!definition || typeof definition !== "object" || buttons.size >= 16) return;
      const { command, label } = definition as Record<string, unknown>;
      if (Object.keys(definition).length !== 2 || typeof command !== "string" || typeof label !== "string" ||
          !/^[a-z][a-z0-9-]{0,47}$/.test(command) || !registered.has(command) || buttons.has(command) ||
          !/^[\p{L}\p{N}][\p{L}\p{N}\p{M} ._-]{0,47}$/u.test(label)) return;
      buttons.set(command, label);
    });
  }

  function commands() {
    return pi.getCommands().filter(c => c.name !== "remote-fork" && c.name !== "remote-tree" && c.name !== "remote-session" && !/\s/.test(c.name))
      .map(({ name, source }) => ({ name, source, button: source === "extension" ? buttons.get(name) : undefined }));
  }

  const targets = new Map<string, string>();
  function snapshot(ctx: ExtensionContext, branchChanged = false) {
    const sessions = ctx.sessionManager;
    targets.clear();
    const messages = sessions.getBranch().flatMap(entry => entry.type === "message" ? [display(entry.message, targets)] : []);
    emit("ready", { viewId: link.viewId, panels: panels(), branchChanged, options: options(ctx), commands: commands(), piId: sessions.getSessionId(), path: sessions.getSessionFile(), cwd: sessions.getCwd(),
      name: sessions.getSessionName(), messages: messages.filter(m => m.text), busy: !ctx.isIdle() });
  }

  function details(ctx: ExtensionContext) {
    const settings = pi.getSettings();
    const context = ctx.getContextUsage();
    const scope = ctx.scopedModels.map(({ model }) => modelName(model));
    let users = 0, replies = 0, calls = 0, results = 0, tokens = 0, cost = 0;
    for (const entry of ctx.sessionManager.getEntries()) {
      const message = entry.type === "message" ? entry.message : undefined;
      if (message?.role === "user") users++;
      if (message?.role === "toolResult") results++;
      if (message?.role === "assistant") {
        replies++;
        calls += message.content.filter(part => part.type === "toolCall").length;
      }
      const usage = message?.role === "assistant" || message?.role === "toolResult" ? message.usage :
        entry.type === "usage" || entry.type === "compaction" || entry.type === "branch_summary" ? entry.usage : undefined;
      if (usage) {
        tokens += usage.input + usage.output + usage.cacheRead + usage.cacheWrite;
        cost += usage.cost.total;
      }
    }
    // Only send named settings. The full configuration can include private values.
    return [
      { role: "Messages", text: users + " user · " + replies + " assistant" },
      { role: "Tools", text: calls + " calls · " + results + " results" },
      { role: "Usage", text: tokens + " tokens · $" + cost.toFixed(4) },
      { role: "Context", text: context ? (context.tokens ?? "Unknown") + " / " + context.contextWindow : "Unknown" },
      { role: "Model", text: ctx.model ? modelName(ctx.model) : "None" },
      { role: "Thinking", text: pi.getThinkingLevel() },
      { role: "Scoped models", text: scope.join("\n") || "All available models" },
      { role: "Steer", text: settings.steeringMode ?? "one-at-a-time" },
      { role: "Queue", text: settings.followUpMode ?? "one-at-a-time" },
      { role: "Automatic compaction", text: settings.compaction?.enabled === false ? "Off" : "On" },
      { role: "Automatic retry", text: settings.retry?.enabled === false ? "Off" : "On" },
    ];
  }

  function forkPoints(ctx: ExtensionContext) {
    const active = new Set(ctx.sessionManager.getBranch().map(entry => entry.id));
    return ctx.sessionManager.getEntries().flatMap(entry => {
      if (entry.type !== "message") return [];
      const message = entry.message;
      if (message.role !== "user" && (message.role !== "assistant" || message.stopReason !== "stop")) return [];
      const { role, text } = display(message);
      return [{ entryId: entry.id, inactive: !active.has(entry.id), role, text: text.slice(0, 160) }];
    });
  }

  let compacting = false;
  let switching = false;
  pi.on("session_shutdown", async event => {
    switching = true;
    if (event.reason !== "quit") await request("switch", "");
  });
  pi.on("session_start", (event, ctx) => {
    if (event.reason !== "reload" || !link.viewId) link.viewId = randomUUID();
    switching = false;
    widgets.clear();
    notices.length = 0;
    // A fresh laptop needs a complete frame, not an arbitrary suffix of terminal output.
    let redraw = () => {};
    ctx.ui.setWidget("remote-pi-redraw", tui => {
      redraw = () => tui.requestRender(true);
      return { render: () => [], invalidate() {} };
    });
    ctx.ui.setWidget("remote-pi-redraw", undefined);
    discoverButtons();
    installUI(ctx);
    link.close = () => ctx.shutdown();
    link.receive = action => {
      const ticket = action.op === "prompt" || action.op === "steer" || action.op === "queue" ? action.ticket : undefined;
      const reject = (text: string) => emit(ticket ? "receipt" : "error", { ticket, text });
      try {
        if (action.op !== "result" && (switching || action.piId !== ctx.sessionManager.getSessionId() ||
            ("viewId" in action && action.viewId !== link.viewId))) {
          reject("Pi session changed");
          return;
        }
        if (compacting && !["abort", "result", "redraw", "details", "answer", "cancelDialog"].includes(action.op)) {
          reject("Wait for compaction.");
          return;
        }
        switch (action.op) {
          case "answer":
          case "cancelDialog":
            if (!question || question.id !== action.ticket || !question.finish(action.op === "answer" ? action.text : undefined)) {
              emit("error", { text: "Question unavailable." });
            }
            break;
          case "result": pending.get(action.ticket)?.(action); break;
          case "redraw": redraw(); break;
          case "abort": ctx.abort(); break;
          case "clone":
          case "reload":
            if (!ctx.isIdle() || !pi.getCommands().some(c => c.name === "remote-session" && c.source === "extension")) {
              emit("error", { text: "Session command unavailable." });
              break;
            }
            pi.sendUserMessage("/remote-session " + action.op, { expandPromptTemplates: true });
            break;
          case "stop":
            if (!ctx.isIdle() || ctx.hasPendingMessages() || question) {
              emit("error", { text: "Wait for Pi to become idle." });
              break;
            }
            ctx.shutdown();
            break;
          case "compact": {
            if (!ctx.isIdle() || ctx.hasPendingMessages()) {
              emit("error", { text: "Wait for Pi to become idle." });
              break;
            }
            compacting = true;
            emit("compacting");
            const finish = (error?: Error) => {
              compacting = false;
              emit("idle");
              if (error) emit("error", { text: error.message });
              else ctx.ui.notify("Session compacted.");
            };
            ctx.compact({ onComplete: () => finish(), onError: finish });
            break;
          }
          case "details": emit("details", { piId: action.piId, messages: details(ctx) }); break;
          case "forkPoints": emit("forkPoints", { piId: action.piId, messages: forkPoints(ctx) }); break;
          case "navigate":
          case "fork": {
            const navigate = action.op === "navigate";
            const command = navigate ? "remote-tree" : "remote-fork";
            const point = forkPoints(ctx).find(p => p.entryId === action.text);
            if (!ctx.isIdle() || !point || (navigate ? point.role !== "assistant" : point.inactive)) {
              emit("error", { text: "This message is not on the active branch." });
              break;
            }
            if (!pi.getCommands().some(cmd => cmd.name === command && cmd.source === "extension")) {
              emit("error", { text: "Session command unavailable." });
              break;
            }
            pi.sendUserMessage("/" + command + " " + encodeURIComponent(action.text), { expandPromptTemplates: true });
            break;
          }
          case "button":
            if (!ctx.isIdle() || !commands().some(c => c.name === action.text && c.button)) {
              emit("error", { text: "Extension action unavailable." });
              break;
            }
            pi.sendUserMessage("/" + action.text, { expandPromptTemplates: true });
            break;
          case "model": {
            const model = ctx.modelRegistry.getAvailable().find(m => modelName(m) === action.text);
            if (!model || !ctx.isIdle()) {
              emit("error", { text: "Model unavailable." });
              break;
            }
            pi.setModel(model).then(ok => {
              if (!ok) emit("error", { text: "Check model access on the PC." });
            }).catch(() => emit("error", { text: "Cannot change model." }));
            break;
          }
          case "thinking": {
            const level = options(ctx).levels.find(l => l === action.text);
            if (level && ctx.isIdle()) pi.setThinkingLevel(level);
            else emit("error", { text: "Thinking level unavailable." });
            break;
          }
          case "rename": pi.setSessionName(action.text.trim()); break;
          case "prompt":
            if (!ctx.isIdle()) {
              reject("Pi is busy. Wait for the reply.");
              return;
            }
            if (action.text.trimStart().startsWith("/") && !commands().some(c => "/" + c.name === action.text.split(" ", 1)[0])) {
              reject("Command unavailable in this project.");
              return;
            }
            if (action.image) {
              pi.sendUserMessage([{ type: "text", text: action.text }, { type: "image", ...action.image }]);
            } else {
              pi.sendUserMessage(action.text, { expandPromptTemplates: true });
            }
            break;
          case "steer":
          case "queue":
            if (ctx.isIdle()) {
              reject("Pi is idle. Send a new prompt.");
              return;
            }
            pi.sendUserMessage(action.text, { deliverAs: action.op === "steer" ? "steer" : "followUp" });
            break;
        }
        if (ticket) emit("receipt", { ticket });
      } catch (err) { reject(String(err)); }
    };
    snapshot(ctx);
  });
  pi.on("session_before_switch", async (event, ctx) => {
    if (!event.targetSessionFile) return;
    try { await request("claim", event.targetSessionFile); }
    catch (err) {
      ctx.ui.notify(String(err), "error");
      return { cancel: true };
    }
  });
  pi.on("session_tree", (event, ctx) => {
    if (event.oldLeafId !== event.newLeafId) link.viewId = randomUUID();
    if (!switching) snapshot(ctx, true);
  });
  pi.on("session_info_changed", event => { emit("name", { name: event.name }); });
  pi.on("agent_start", () => { emit("busy"); });
  const tools = new Map<string, { role: string; text: string; callId: string; tool: string; target?: string }>();
  function progress() {
    emit("tools", { messages: [...tools.values()] });
  }
  pi.on("tool_execution_start", event => {
    const target = toolTarget(event.toolName, event.args);
    if (target) targets.set(event.toolCallId, target);
    tools.set(event.toolCallId, { role: "tool", text: event.toolName, tool: event.toolName, callId: event.toolCallId, target });
    progress();
  });
  pi.on("tool_execution_update", event => {
    const result = event.partialResult;
    const active = tools.get(event.toolCallId);
    if (!active || !Array.isArray(result?.content)) return;
    const text = display({ role: "tool", content: result.content }).text.slice(-2048);
    if (!text) return;
    active.text = event.toolName + "\n" + text;
    progress();
  });
  pi.on("tool_execution_end", event => {
    if (tools.delete(event.toolCallId)) progress();
  });
  pi.on("agent_settled", () => { tools.clear(); targets.clear(); emit("idle"); });
  pi.on("message_update", ({ assistantMessageEvent: event }) => {
    if (event.type === "text_delta") emit("delta", { text: event.delta });
  });
  pi.on("message_end", ({ message }) => { emit("message", { message: display(message, targets) }); });
  // Pi 1.10 shares one UI context. Its prompt events omit choices and deadlines.
  type Question = { id: string; kind: string; title: string; message: string; choices: string[];
    deadline: number; remote: boolean; finish: (answer?: string) => boolean };
  let question: Question | undefined;
  const installed = new WeakSet<object>();
  type Panel = { role: string; text: string };
  const widgets = new Map<string, Panel>();
  const notices: Panel[] = [];
  const panels = () => [...notices, ...widgets.values()];
  function installUI(ctx: ExtensionContext) {
    const ui = ctx.ui;
    if (installed.has(ui)) return;
    installed.add(ui);
    const { confirm, select, input, notify, setStatus, setWidget } = ui;
    const publish = () => emit("panels", { piId: ctx.sessionManager.getSessionId(), panels: panels() });
    const plain = (text: string) => stripVTControlCharacters(text).slice(0, 4096);
    function update(role: string, key: string, text?: string) {
      const id = role + ":" + key;
      widgets.delete(id);
      if (text) widgets.set(id, { role, text: plain(text) });
      if (widgets.size > 32) widgets.delete(widgets.keys().next().value!);
      publish();
    }
    ui.notify = (message, type) => {
      notify(message, type);
      notices.unshift({ role: type ?? "info", text: plain(message) });
      notices.length = Math.min(notices.length, 5);
      publish();
    };
    ui.setStatus = (key, text) => {
      setStatus(key, text);
      update("status", key, text);
    };
    ui.setWidget = (key, content, options) => {
      if (typeof content === "function") {
        setWidget(key, content, options);
        update("widget", key, "Use the PC for the terminal widget: " + key);
      } else {
        setWidget(key, content, options);
        update("widget", key, content?.join("\n"));
      }
    };
    async function ask<T>(kind: string, title: string, message: string, choices: string[],
      opts: ExtensionUIDialogOptions | undefined, local: (signal: AbortSignal) => Promise<T>,
      decode: (answer?: string) => T): Promise<T> {
      if (opts?.signal?.aborted || question) return decode();
      const controller = new AbortController();
      const signal = opts?.signal ? AbortSignal.any([opts.signal, controller.signal]) : controller.signal;
      const deadline = opts?.timeout ? Date.now() + opts.timeout : 0;
      let result: T | undefined;
      question = { id: randomUUID(), kind, title, message, choices, deadline, remote: true, finish(answer) {
        if (signal.aborted || (deadline && Date.now() >= deadline)) return false;
        result = decode(answer);
        controller.abort();
        return true;
      } };
      try {
        const value = await local(signal);
        return controller.signal.aborted ? result as T : value;
      } finally { question = undefined; }
    }
    ui.confirm = (title, message, opts) => ask("confirm", title, message, [], opts,
      signal => confirm(title, message, { ...opts, signal }), answer => answer === "yes");
    ui.select = (title, choices, opts) => ask("select", title, "", choices, opts,
      signal => select(title, choices, { ...opts, signal }), answer => answer);
    ui.input = (title, placeholder, opts) => ask("input", title, placeholder ?? "", [], opts,
      signal => input(title, placeholder, { ...opts, signal }), answer => answer);
    // The standard editor has no abort signal. Use the same Pi component with a close callback.
    ui.editor = (title, prefill) => ask("editor", title, prefill ?? "", [], undefined,
      signal => ui.custom<string | undefined>((tui, _, keys, done) => {
        signal.addEventListener("abort", () => done(undefined), { once: true });
        const editor = pi.getSettings().externalEditor;
        const command = typeof editor === "string" && editor.trim() ? editor : undefined;
        return new ExtensionEditorComponent(tui, keys, title, prefill, done, () => done(undefined), undefined, command);
      }), answer => answer);
  }
  pi.on("ui_prompt_start", event => {
    const dialog = question ?? { id: randomUUID(), kind: event.kind, title: event.title ?? "" };
    emit("dialog", { dialog });
  });
  pi.on("ui_prompt_end", () => { emit("dismiss"); });
  pi.registerCommand("remote-session", {
    description: "Clone the current session or reload Pi resources.",
    handler: async (operation, ctx) => {
      try {
        if (!ctx.isIdle() || ctx.hasPendingMessages()) throw new Error("Wait for Pi to become idle.");
        if (operation === "reload") return await ctx.reload();
        if (operation !== "clone") throw new Error("Unknown session action.");
        const leaf = ctx.sessionManager.getLeafId();
        if (!leaf) throw new Error("No session history to clone.");
        const result = await ctx.fork(leaf, { position: "at" });
        if (result.cancelled) emit("error", { text: "Pi canceled the clone." });
      } catch (err) { emit("error", { text: String(err) }); }
    },
  });
  pi.registerCommand("remote-tree", {
    description: "Return to a completed reply in this session.",
    handler: async (args, ctx) => {
      const entry = decodeURIComponent(args);
      if (!ctx.isIdle() || !forkPoints(ctx).some(p => p.entryId === entry && p.role === "assistant")) {
        emit("error", { text: "Reply unavailable." });
        return;
      }
      switching = true;
      let error = "";
      try {
        await request("switch", "");
        const result = await ctx.navigateTree(entry);
        if (result.cancelled) error = "Pi canceled navigation.";
      } catch (err) { error = String(err); }
      finally {
        switching = false;
        snapshot(ctx);
        if (error) emit("error", { text: error });
      }
    },
  });
  pi.registerCommand("remote-fork", {
    description: "Fork the active session at a message.",
    handler: async (args, ctx) => {
      try {
        const entry = decodeURIComponent(args);
        if (!ctx.isIdle() || !forkPoints(ctx).some(point => !point.inactive && point.entryId === entry)) {
          emit("error", { text: "This message is not on the active branch." });
          return;
        }
        const result = await ctx.fork(entry, { position: "at" });
        if (result.cancelled) emit("error", { text: "Pi canceled the fork." });
      } catch (err) { emit("error", { text: String(err) }); }
    },
  });
  pi.registerCommand("remote-child", {
    description: "Start an independent Pi session in this project",
    handler: async (task, ctx) => {
      const id = await request("spawn", task);
      ctx.ui.notify(`Started session ${id}`, "info");
    },
  });
  pi.registerTool({
    name: "start_pi_session", label: "Start Pi session",
    description: "Start an independent interactive Pi session in this project when the user asks for a separate task.",
    parameters: Type.Object({ task: Type.String() }),
    async execute(_id, { task }) {
      const id = await request("spawn", task);
      return { content: [{ type: "text", text: `Started session ${id}` }], details: { id } };
    },
  });
}
