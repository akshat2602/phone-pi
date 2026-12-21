import { Type } from "typebox";
import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

export default function (pi: ExtensionAPI) {
  pi.registerTool({
    name: "phone_control",
    label: "Phone control",
    description: "You are in Pi Remote on Android. Use button to show a card and a prompt shortcut in this chat. Use session to propose a separate Pi session with an initial prompt. Only the phone can confirm and start it. Do not claim it has already run.",
    parameters: Type.Object({
      kind: Type.Union([Type.Literal("button"), Type.Literal("session")]),
      title: Type.String({ minLength: 1, maxLength: 100 }),
      label: Type.String({ minLength: 1, maxLength: 32 }),
      prompt: Type.String({ minLength: 1, maxLength: 2000, pattern: "^[^/\\s]" }),
    }),
    async execute(_id, params) {
      return { content: [{ type: "text", text: "Proposal sent to the phone." }], details: params };
    },
  });
}
