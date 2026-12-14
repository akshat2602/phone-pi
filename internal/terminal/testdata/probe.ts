import { writeSync } from "node:fs";
import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

function emit(kind: string, value: string) {
  writeSync(3, JSON.stringify({ kind, value }) + "\n");
}

export default function probe(pi: ExtensionAPI) {
  pi.on("session_start", (_, ctx) => {
    emit("session", ctx.sessionManager.getSessionId());
    ctx.ui.setStatus("probe", "probe-ready");
  });
  pi.on("message_update", ({ assistantMessageEvent: event }) => {
    if (event.type === "text_delta") emit("delta", event.delta);
  });
  pi.on("agent_settled", event => emit("settled", String(event.aborted)));
  pi.on("ui_prompt_start", event => emit("dialog", event.kind));
  pi.registerCommand("probe-confirm", {
    handler: async (_, ctx) => {
      emit("answer", String(await ctx.ui.confirm("Probe question", "Continue?")));
    },
  });
  pi.registerCommand("probe-custom", {
    handler: async (_, ctx) => {
      const result = await ctx.ui.custom<string>((_, _theme, _keys, done) => ({
        render: () => ["Probe panel"],
        invalidate() {},
        handleInput(data) { if (data === "x") done("closed"); },
      }));
      emit("panel", String(result));
    },
  });
  pi.registerCommand("probe-child", {
    handler: async (task) => { emit("spawn", task); },
  });
}
