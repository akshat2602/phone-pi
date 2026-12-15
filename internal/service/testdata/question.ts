import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

export default function question(pi: ExtensionAPI) {
  pi.registerCommand("question", {
    handler: async (kind, ctx) => {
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
