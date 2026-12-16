import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

export default function question(pi: ExtensionAPI) {
  pi.registerCommand("mark-ready", {
    handler: async () => { pi.setSessionName("Ready"); },
  });
  pi.events.on("remote-pi:buttons:v1", register => {
    if (typeof register !== "function") return;
    register({ command: "question", label: "Bad", script: "ignored" });
    register({ command: "question", label: "<script>" });
    register({ command: "question", label: "x".repeat(49) });
    register({ command: "missing", label: "Missing" });
    register({ command: "mark-ready", label: "Mark ready" });
  });
  pi.registerCommand("question", {
    handler: async (kind, ctx) => {
      if (kind === "overlap") {
        const first = ctx.ui.confirm("First", "Continue?");
        const second = await ctx.ui.input("Second");
        pi.setSessionName(await first && second === undefined ? "First only" : "Unexpected");
        return;
      }
      if (kind === "custom") {
        await ctx.ui.custom<void>((_, __, ___, done) => ({
          render: () => ["Press Enter"],
          invalidate() {},
          handleInput(data: string) { if (data === "\r") done(); },
        }));
        pi.setSessionName("PC confirmed");
        return;
      }
      if (kind === "panels") {
        ctx.ui.setStatus("test", "Starting");
        ctx.ui.setStatus("test", "\x1b[32mReady\x1b[0m");
        ctx.ui.setWidget("lines", ["One", "Two"]);
        ctx.ui.setWidget("clock", () => ({ render: () => ["PC clock"], invalidate() {} }));
        ctx.ui.notify("Check output", "warning");
        return;
      }
      if (kind === "clear") {
        ctx.ui.setStatus("test", undefined);
        ctx.ui.setWidget("lines", undefined);
        ctx.ui.setWidget("clock", undefined);
        return;
      }
      if (kind === "editor") {
        const text = await ctx.ui.editor("Edit", "First\nSecond");
        pi.setSessionName(text === undefined ? "Canceled" : text === "First\nThird" ? "Edited" : text === "First\nSecond" ? "Original" : "Other");
        return;
      }
      if (kind === "select") {
        pi.setSessionName(await ctx.ui.select("Pick", ["First", "Second"], { timeout: 10000 }) ?? "Canceled");
        return;
      }
      if (kind === "input" || kind === "timeout") {
        pi.setSessionName(await ctx.ui.input("Enter", "Name", { timeout: kind === "timeout" ? 300 : 10000 }) ?? "Canceled");
        return;
      }
      const ok = await ctx.ui.confirm("Test question", "Continue?");
      pi.setSessionName(ok ? "Accepted" : "Declined");
    },
  });
}
