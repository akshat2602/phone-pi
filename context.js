function contextPercent() {
  return s.contextCompacted ? 22 : 64;
}

function openContext() {
  const estimated=s.contextCompacted, used=contextPercent()*2;
  const parts=[
    ['green','Conversation',estimated?24:76,estimated?'A summary of earlier turns plus your recent messages and Pi’s replies.':'Your messages and Pi’s replies in the current context.'],
    ['ink','Tool results',estimated?8:40,'File contents, edits and command output included in Pi’s context.'],
    ['selected','Instructions',12,'System instructions, project guidance and tool definitions.']
  ];
  pageView('context',8,`<div class="bar">${btn('chat','arrow-left','Back to conversation')}
    <div class="heading grow"><h2>Context &amp; usage</h2><small>${esc(s.title)}</small></div>
    <span class="meta">Sample data</span></div>
    <div class="scroll pad">
      <div class="row"><h3 class="grow">Context window</h3><span class="meta">${models[model]}</span></div>
      <div class="row ctx-total"><strong class="grow">${estimated?'≈':''}${contextPercent()}%</strong>
        <div>${estimated?'Est. ':''}${used}k of 200k tokens<p class="muted">${estimated?'About ':''}${200-used}k available</p></div></div>
      <div class="ctx-meter" aria-hidden="true">${parts.map(([color,,k])=>`<i style="flex:${k};background:var(--${color})"></i>`).join('')}<i style="flex:${200-used}"></i></div>
      ${parts.map(([color,title,k,description],i)=>`<button class="tool" data-do="ctx:part:${i}" aria-expanded="false">
        <i class="status" style="background:var(--${color})"></i><span class="grow">${title}</span>
        <span class="mono">${estimated?'≈':''}${k}k</span>${icon('chevron-down',16)}</button>
        <p class="muted" hidden>${description}</p>`).join('')}
      <div class="row ctx-session"><h3 class="grow">Session totals</h3>
        <button class="hot" data-do="ctx:details">Details ${icon('chevron-right',16)}</button></div>
      <dl class="ctx-stats tile">
        <div><dt>Tokens</dt><dd>214,000</dd></div><div><dt>Est. cost</dt><dd>$0.61</dd></div>
        <div><dt>Duration</dt><dd>18m 42s</dd></div><div><dt>Tool calls</dt><dd>26</dd></div>
      </dl>
    </div>
    <div class="foot">${estimated?`<div class="hot row" role="status">${icon('circle-check')}Context compacted · History preserved</div>
      <p class="muted">Context usage is an estimate until the model reports token usage again.</p>
      <button class="wide solid" data-do="chat">Back to conversation</button>`:
      `<p class="muted">Summarize earlier messages to make room. Your full chat history stays on the host.</p>
      <button class="wide solid" data-do="ctx:compact">Compact context</button>`}</div>`);
}

function contextAction(action) {
  if(page!=='context')return;
  if(action.startsWith('ctx:part:')) {
    const button=$(`.context [data-do="${action}"]`);
    const open=button.getAttribute('aria-expanded')==='true';
    button.setAttribute('aria-expanded',!open);
    button.nextElementSibling.hidden=open;
    return;
  }
  if(action==='ctx:details')return sheet('ctx:details','Session totals',`
    <p class="muted">Sample usage across all model calls, including tokens sent more than once. Compacting doesn’t reset these totals.</p>
    <div class="tile ctx-breakdown">
      <div class="row"><span class="grow">Input</span><span class="mono">138,000</span></div>
      <div class="row"><span class="grow">Output</span><span class="mono">12,000</span></div>
      <div class="row"><span class="grow">Cache reads</span><span class="mono">64,000</span></div>
      <div class="row"><strong class="grow">Total tokens</strong><strong class="mono">214,000</strong></div>
    </div>
    <p class="muted">26 tool calls · 14 reads, 7 edits and 5 shell commands.</p>
    <button class="wide solid" data-do="dismiss">Done</button>`);
  if(s.contextCompacted)return;
  if(offline)return toast('Reconnect to compact context');
  if(s.mode==='waiting')return toast('Review the permission request in chat first');
  if(action==='ctx:stop'&&panel==='ctx:busy') {
    if(isBusy())doAction('stop');
    return openContext();
  }
  if(isBusy())return sheet('ctx:busy','Pi is still working',`
    <p class="muted">Wait for this run to finish or stop it first. Stopping keeps your changes and won’t compact context automatically.</p>
    <div class="row"><button class="wide secondary" data-do="dismiss">Keep running</button>
      <button class="wide solid" data-do="ctx:stop">Stop run</button></div>`);
  if(action==='ctx:compact')return sheet('ctx:compact','Compact context?',`
    <p class="muted">Pi will replace older messages and tool results in its context with a summary. Some details may be left out. Recent messages stay in context and your full chat history is preserved.</p>
    <div class="row"><button class="wide secondary" data-do="dismiss">Cancel</button>
      <button class="wide solid" data-do="ctx:confirm">Compact now</button></div>`);
  if(action!=='ctx:confirm'||panel!=='ctx:compact')return;
  sheet('ctx:progress','Compacting context',`
    <div class="working" role="status">${wave}Summarizing earlier messages…</div>
    <button class="wide secondary" data-do="dismiss">Cancel</button>`);
  const progress=$('.sheet'), current=s;
  setTimeout(()=>{
    // A dismissed sheet stays connected through its exit animation.
    if(!progress.isConnected||progress.getAnimations().length)return;
    if(s!==current||offline||isBusy()||s.mode==='waiting')return clearSheet();
    s.contextCompacted=true;
    openContext();
  },2000);
}
