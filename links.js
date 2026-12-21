// Simulated phone controller. The two views share only explicitly routed turns.
const linkExample='Start a separate Pi session to review the theme changes and report back.';
const linkPrompt='Review the theme changes for browser compatibility. Report the main risk and its location. Don’t edit files.';
function newLink(question=linkExample){
  const prompt=question===linkExample?linkPrompt:question.replace(/^.*?\b(?:session|chat)\b(?:\s+to\b)?[:\s]*/i,'').trim()||question;
  const name=/theme|dark mode/i.test(prompt)?'Theme review':'New session';
  const id=studio.links.length;
  const link={id,origin:studio.chat,name:id?`${name} ${id+1}`:name,question,prompt,turns:[],drafts:['','']};
  studio.links.push(link);
  showLink(link);
}
function openLink(){
  const link=studio.links.findLast(l=>l.origin===studio.chat&&!l.declined);
  if(link)showLink(link);
  else newLink();
}
function linkStatus(link){
  if(!link.started)return 'Awaiting approval';
  if(link.running)return 'Working…';
  if(!link.connected)return 'Independent';
  return link.turns.at(-1)?.shared?'Reply received':'Ready';
}
function linkRows(origin){
  return studio.links.filter(l=>l.started&&(origin===undefined||l.origin===origin&&l.connected))
    .map(l=>item(`link:${origin===undefined?'open':'view'}:${l.id}`,'messages-square',l.name,linkStatus(l),icon('chevron-right',16))).join('');
}
function linkDraft(el){
  const link=studio.activeLink;
  if(link.started)link.drafts[studio.side]=el.value;
  else link.prompt=el.value;
  $('#linkSend').disabled=!el.value.trim()||!!link.running;
}
function linkThread(link,side){
  const source=chatNames[link.origin];
  if(!link.started)return `<div class="bubble">${esc(link.question)}</div>${pi}
    <p>I can ask a separate session and bring its answer back here.</p>
    <div class="proposal start-link">
      <div class="row">${icon('smartphone')}<strong>Phone · Session request</strong></div>
      <h2>${link.name}</h2><div class="meta">studio-mac · orbit-web</div>
      <p>Send the prompt below to a separate session in the same workspace. Its answer will come back here.</p>
      <button class="auto-ask" data-do="link:auto" aria-pressed="${!!link.auto}">${icon(link.auto?'circle-check':'circle',19)} Let Pi ask one follow-up on its own</button>
    </div>`;
  const turns=link.turns.map((turn,i)=>{
    if(!side&&!turn.routed&&!turn.shared)return '';
    const sent=turn.routed&&(side||turn.automatic)?`<div class="peer-note"><div class="meta">${icon('corner-down-left',16)} ${side?'From '+source:'Pi sent a follow-up'}</div>${esc(turn.text)}</div>`:
      turn.routed||side?`<div class="bubble">${esc(turn.text)}</div>`:'';
    if(!turn.reply)return sent+`<div class="working">${wave} ${side?'Pi':link.name} is working…</div>`;
    if(turn.stopped)return sent+'<p class="muted">Run stopped</p>';
    if(side)return `${sent}${pi}<p>${esc(turn.reply)}</p>${turn.shared?`<div class="meta shared">${icon('check-check',16)} Sent to ${source}</div>`:
      link.connected?`<button class="quote-action" data-do="link:share:${i}">${icon('send',16)} Share reply with ${source}</button>`:''}`;
    return `${sent}${turn.shared?`<div class="peer-note"><div class="meta">${icon('message-square-text',16)} Reply from ${link.name}</div>${esc(turn.reply)}</div>
      ${pi}<p>${turn.summary}</p>`:'<p class="muted">Reply routing ended.</p>'}`;
  }).join('');
  return turns||'<p class="muted">No replies shared yet.</p>';
}
function showLink(link,side=0){
  studio.activeLink=link;studio.side=side;
  const source=chatNames[link.origin];
  const draft=link.started?link.drafts[side]:link.prompt;
  const canSend=side||!link.started||link.connected;
  pageView('links',18,`<div class="bar">${btn('link:back','arrow-left','Back')}
      <button class="heading grow" data-do="ui:chats"><strong>${side?link.name:source}</strong>
        <small><i class="status"></i> studio-mac · orbit-web</small></button>
      ${btn('link:inspect','scan-eye','Inspect exchange')}${btn('ui:chats','messages-square','All sessions')}</div>
    ${link.started?`<div class="link-strip row"><button class="grow" data-do="link:switch">${icon(link.connected?'link-2':'unplug',18)}
      <span class="grow">${side?'Return to '+source:'Open '+link.name}<small id="peerStatus">${linkStatus(link)}</small></span>${icon('chevron-right',16)}</button>
      ${link.connected?btn('link:unlink','unplug','Disconnect sessions'):''}</div>`:''}
    <div class="scroll thread" aria-live="polite">${linkThread(link,side)}</div>
    <div class="studio-base link-base">
      ${!link.started?'<label for="linkDraft">Starting prompt · editable</label>':''}
      ${canSend?`<div class="composer"><textarea id="linkDraft" aria-label="${link.started?'Message session':'Starting prompt'}" inputmode="none" rows="${link.started?2:4}" maxlength="600" placeholder="${side?'Message this session directly…':'Ask Pi to send a follow-up…'}">${esc(draft)}</textarea>
        <div class="row">${link.started?`<button data-do="link:suggest">${icon('plus',16)} Example</button>`:'<button data-do="link:cancel">Decline</button>'}
          <span class="grow"></span><button class="solid" id="linkSend" data-do="link:send">${icon(link.started?'send':'play',16)}${!link.started?'Start session':side?'Send directly':'Ask session'}</button></div>
        </div>`:item('link:switch','messages-square','Open independent session')}
      <div id="runControl"></div>
      <div class="meta">${icon('shield-check',15)} ${!link.started?'Allow one session and one reply per request':side?'Direct replies are only shared on request':link.connected?'One reply per request · '+(link.auto?'One Pi follow-up allowed':'Manual follow-ups'):'Disconnected · Both histories kept'}</div>
    </div>`);
  $('.links').classList.add('studio');
  updateLink(link);
}
function updateLink(link){
  if(!$('.links')||link!==studio.activeLink)return;
  if($('#peerStatus'))$('#peerStatus').textContent=linkStatus(link);
  if($('#linkDraft'))linkDraft($('#linkDraft'));
  $('#runControl').innerHTML=link.running?'<button class="wide secondary" data-do="link:stop">Stop run</button>':'';
  $('.thread').innerHTML=linkThread(link,studio.side);
  bottom();
}
function sendLink(link,turn){
  link.turns.push(turn);link.running=true;
  link.timer=setTimeout(()=>deliverLink(link,turn),2200);
}
function deliverLink(link,turn){
  link.running=false;
  const theme=/theme|dark mode/i.test(link.turns[0].text);
  if(!theme){
    turn.reply='I received the request. In this simulation I can demonstrate delivery, but I can’t inspect the project.';
    turn.summary='The other session confirmed delivery.';
  }else if(/test|verify|check it/i.test(turn.text)){
    turn.reply='Render the header without window, then hydrate with a saved dark preference.';
    turn.summary='I’ll include the server render and hydration cases in the test plan.';
  }else{
    turn.reply='Header.tsx reads localStorage during server rendering. Guard the read with a browser check.';
    turn.summary='The review found one issue in the header. I’ve added it to my checklist.';
  }
  turn.shared=turn.routed&&link.connected;
  if(turn.shared&&link.auto&&link.turns.length===1){
    sendLink(link,{routed:true,automatic:true,text:'How should we test this?'});
  }
  if($('.studio')&&page==='studio'&&link.origin===studio.chat&&turn.shared){
    const row=$(`[data-do="link:view:${link.id}"] small`);
    if(row)row.textContent=linkStatus(link);
    toast(`${link.name} replied`);
  }
  updateLink(link);
}
function linkAction(action,arg){
  if(action==='new')return newLink();
  if(action==='to'){
    const target=studio.links[+arg];
    if(!target.connected||target.origin!==studio.chat)return;
    target.drafts[0]=[target.drafts[0],studio.drafts[studio.chat].split(': ').at(-1)].filter(Boolean).join('\n');
    studio.drafts[studio.chat]='';
    return showLink(target);
  }
  if(action==='open'||action==='view')return showLink(studio.links[+arg],Number(action==='open'));
  const link=studio.activeLink,side=studio.side;
  if(!link||!$('.links'))return;
  switch(action){
    case 'back':return side?showLink(link):studioChat();
    case 'switch':return showLink(link,1-side);
    case 'auto':
      link.auto=!link.auto;
      return updateLink(link);
    case 'cancel':
      if(link.started)return;
      link.declined=true;
      studioChat();return toast('No session started');
    case 'suggest':{
      const el=$('#linkDraft');
      el.value='How should we test this?';linkDraft(el);return;
    }
    case 'send':{
      const text=$('#linkDraft')?.value.trim();
      if(!text||link.running||link.started&&!side&&!link.connected)return;
      if(!link.started){link.started=true;link.connected=true}
      link.drafts[side]='';
      sendLink(link,{text,routed:!side});
      showLink(link,side);
      return;
    }
    case 'stop':
      clearTimeout(link.timer);link.running=false;
      Object.assign(link.turns.at(-1),{stopped:true,reply:'Stopped'});
      return updateLink(link);
    case 'share':
      if(!link.connected||!side||link.turns[arg].shared)return;
      link.turns[arg].shared=true;
      updateLink(link);return toast('Reply shared');
    case 'unlink':
      link.connected=false;
      showLink(link,side);return toast('Disconnected · Session kept');
    case 'inspect':{
      const events=[{from:'Pi',to:'Phone',action:'session.start',prompt:link.prompt}];
      if(link.started)events.push({from:'Phone',to:'studio-mac',action:'session.create',session:`peer-${link.id+1}`});
      link.turns.forEach((turn,i)=>{
        events.push({id:i+1,action:'session.send',from:turn.routed?chatNames[link.origin]:'You',to:link.name,automatic:!!turn.automatic,text:turn.text});
        if(turn.shared)events.push({inReplyTo:i+1,action:'session.reply',from:link.name,to:chatNames[link.origin],text:turn.reply});
      });
      return sheet('linkLog','Controller activity',`<p class="muted">Simulated events · The phone initiates each host request. Only shared replies return to the original Pi session.</p><pre>${esc(JSON.stringify(events,null,2))}</pre>`);
    }
  }
}
