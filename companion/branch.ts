import type {ExtensionAPI} from '@earendil-works/pi-coding-agent';

export const branchCommand = 'private';
export const checkpoint = 'pi-remote.branch';

export default function branch(pi:ExtensionAPI) {
  pi.registerCommand(branchCommand, {
    async handler(entryId,ctx) {
      const entry = ctx.sessionManager.getEntry(entryId);
      if (!ctx.isIdle() || ctx.hasPendingMessages() || entry?.type !== 'message' ||
          (entry.message.role !== 'user' && entry.message.role !== 'assistant')) return;
      const target = entry.message.role === 'user' ? entry.parentId : entry.id;
      const result = await ctx.navigateTree(entryId,{summarize:false});
      if (result.cancelled || ctx.sessionManager.getLeafId() !== target) return;
      // Pi restores the last appended entry on startup, not the in-memory leaf.
      pi.appendEntry(checkpoint,entryId);
    },
  });
}
