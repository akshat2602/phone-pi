import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

export default function question(pi: ExtensionAPI) {
  pi.registerCommand("question", {
    handler: async (_, ctx) => {
      const ok = await ctx.ui.confirm("Test question", "Continue?");
      pi.setSessionName(ok ? "Accepted" : "Declined");
    },
  });
}
