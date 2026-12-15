import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

export default function question(pi: ExtensionAPI) {
  pi.registerCommand("question", {
    handler: async (kind, ctx) => {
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
