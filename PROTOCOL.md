# Pi Remote v1

QR JSON `{v:1,ip,port,ca,code,host,demo}`. `ca` is standard base64 DER,
`code` and `token` are unpadded base64url (32 random bytes). `host` is
the display name. Debug demo only: allow 127.0.0.1. HTTPS POST `/pair`
JSON `{v:1,code}` → `{v:1,token,host,demo}`. WSS `/ws` uses `Authorization:
Bearer <token>`. Revoked: HTTP 403 or socket close 4003. No redirects.
Authenticated HTTPS `POST /files` uploads up to 8 MiB of JPEG, PNG or WebP
and returns `{id}`. `GET /files/{id}` retrieves the image from the same project.

WebSocket text JSON. Client sends `{type:"sync",selected:id|null,pending:[requestId,...]}`
on connect, refresh, selection change or revision gap. Server sends
`{type:"state",revision,host,project,demo,sessions:[summary,...],chat:chat|null}`
on sync and on workspace changes. Optional `directory` is the home-relative project path for display.
Optional `discoveryError` reports a failed
workspace refresh without disconnecting. Revision is an increasing integer per
connection. `chat` contains only the selected, claimed session. Incremental
`{type:"patch",revision,id,fields}` merges top-level chat fields;
optional `append` array adds finalized messages, `delta` appends to `partial`,
and `sessions` replaces workspace summaries.
Summary `{id,title,status,error?,updated?,pinned?,archived?,model?,count?,waiting,repo?}`;
`updated` epoch ms, status `released|opening|idle|running|closing`.
Chat includes summary fields plus `messages:[{role,text,...}],partial,...`.

Client `{type:"command",requestId,action,body}` (128 KiB maximum UTF-8, UUID requestId, action
without slash, `body.id` is opaque session handle where applicable).
Result `{type:"ack",requestId,status,result?,error?}` where `status`
is `ok|error|unknown|pending`, result is an object. Sync also returns an
ack for each pending ID. If the command is still running, the socket receives
`pending` and then the final persisted result when available. Repeated syncs
on that socket do not duplicate the completion. Never automatically resend.
Actions: `new`, `open`,
`release`, `pin`/`archive` (`value` boolean), `prompt` (`text`, optional
`mode:"steer"|"followUp"`), `stop`. Session actions return `{id,...}`.

## Conversation

Chat `model` display string, optional `modelId` and `provider` identify the exact selection, optional `directory` for display, `thinking` lower-case, `started` epoch ms,
optional `activity` text while running and `stopped` boolean for an aborted reply,
`permission:{id,title,message,branch?}`, `tools:[{name,title,detail,error?}]`,
`pending:{id,text,mode,images?:[uploadId],interrupted?:boolean}` when present.
An interrupted pending message is a recovery copy with uncertain delivery. Check
history, then recall or discard explicitly. Never resubmit automatically. `prompt` may include
`images:[uploadId]`. `cancelPending` takes `pendingId` and `recall` (true to
restore the draft). It and `stop` return `pending` when removed. `permission` takes
`request` (permission ID) and `allow` boolean. `models` returns `{models:[{id,provider,name}],levels:[string]}`,
`model` takes `modelId,provider`, `thinking` takes `level`. Messages may include
`timestamp` epoch ms, `images` (upload IDs), `entryId`.
Optional `chat.toolsAfter` counts finalized `messages` before the first tool
in the displayed block. Render the block there, before later messages and
`partial`. If omitted, place it after all finalized messages.
`chat.previousTools` optionally holds the last 40 earlier calls on this branch,
with the same fields as `tools` plus `after` (the number of preceding messages).

Read actions return the following result objects:

* `paths` → `{paths:[string]}` (relative paths, trailing slash for directories)
* `resources` → `{resources:[{group,name,description,path?,text?}]}` group:
  Skills, Templates, Extensions, Commands; name excludes `/` and `skill:`.
* `changes` → `{branch?,files:[{path,start,lines:[string]}]}` same as changes.js;
  `start` 1-based. Includes line prefixes `+`, `-`, space or `@@` hunk.
* `usage` → `{used,window,input,output,cacheRead,cacheWrite,cost,tools,duration,
  conversation,results,instructions,estimated,toolCounts?}` (tokens, USD, calls, ms);
  `toolCounts` maps tool names to session-wide counts when reconciled with Pi's total;
  unavailable values omitted. `compact` takes an `operation` UUID and returns
  updated usage or `{cancelled:true}`. `cancelCompact` must match that session
  and operation. An outstanding prompt may itself require a permission response.
* `tree` → `{nodes:[{id,parent,role,text,images?}],tip}` roles user/assistant.
  `branch` and `fork` take `entryId` and return `{id,draft?,images?}`.
  `id` is the destination session. Fork targets a user entry only.
