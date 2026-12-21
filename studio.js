const studioScenes=[
  ['chart-pie','Interactive reply','Explore an answer Pi built for this question. Switch the chart to cost, then pin a compact version above your composer.', ['pin','Pin the answer','ui:pin'],['wand-sparkles','Ask for a change','ui:examples'],['scan-eye','See what Pi sees','ui:inspect']],
  ['panels-top-left','Live layout','Try the new controls in place. Refine the preview, then decide whether it belongs in this chat or the whole project.', ['settings-2','Edit the layout','ui:edit'],['messages-square','Switch chats','ui:chats'],['history','View history','ui:history']],
  ['activity','Live tests','A test event updates the widget without a new model response. Inspect the failure, then rerun just that test.', ['play','Replay the test run','ui:run'],['scan-eye','Inspect the binding','ui:inspect'],['wand-sparkles','Try another request','ui:examples']],
  ['corner-down-left','Swipe to quote','Swipe the reply to the right to quote it in your draft. Try the same action with a tap. The screen edges still belong to Android.', ['message-square-quote','Quote the reply','ui:quote'],['settings-2','Edit the binding','ui:edit'],['history','View history','ui:history']],
  ['layout-dashboard','Release board','Pi assembled a project screen. Explore build trends and rerun checks. Deployment requires separate approval from the controller.', ['arrow-left','Back to chat','chat'],['shield-check','Review deployment','ui:deploy'],['scan-eye','Inspect the screen','ui:inspect']],
  ['history','Change history','See the controls you saved and where they apply. Restore a previous version or return to the default layout.', ['arrow-left','Back to chat','chat'],['messages-square','Switch chats','ui:chats'],['scan-eye','Inspect controls','ui:inspect']],
  ['messages-square','Linked sessions','Pi sends a prompt to your phone. Start a separate session on the host, ask it a follow-up, or open it and take over directly.', ['scan-eye','Inspect the exchange','link:inspect'],['messages-square','All sessions','ui:chats'],['plus','New request','link:new']]
];
const requests=[
  'Where’s my context going? Show me what this session has cost, too.',
  'Keep context and cost above the composer. Add a one-tap code review button.',
  'Show test progress as you work. Let me rerun failures right here.',
  'Let me swipe right on your reply to quote it in my draft.',
  'Build a release dashboard with build trends, tests and a staging deploy button.'
];
const components={
  usage:['chart-pie','Context & cost','aboveComposer','usage.open'],
  review:['git-pull-request','Review shortcut','composer','review.run'],
  tests:['activity','Test progress','aboveComposer','tests.retry'],
  quote:['message-square-quote','Swipe right to quote','reply','draft.quote'],
  board:['layout-dashboard','Release board','composer','release.open']
};
const layouts=[[],['usage','review'],['tests'],['quote'],['board']];
const chatNames=['Dashboard dark mode','Search refinements'];
let studio,runTimer,deployTimer;
function resetStudio(){
  clearInterval(runTimer);clearTimeout(deployTimer);
  studio?.links.forEach(link=>clearTimeout(link.timer));
  studio={chat:0,log:[],drafts:['',''],turns:[[],[]],cost:false,progress:0,release:{},links:[]};
  studioRequest(0);
}
function savedLayout(){
  return studio.log.findLast(entry=>entry.chat===studio.chat||entry.chat===null)?.keys||[];
}
function layout(){return studio.preview??savedLayout()}
function studioRequest(index,text=requests[index],add=layouts[index]){
  studio.index=index;
  studio.question=text;
  studio.preview=index?[...new Set([...savedLayout(),...add])]:null;
  studio.cost=false;
  if(index===2)startTests();
}
function studioScene(i){
  if(i===18)return openLink();
  if(i===17)return historyView();
  studioRequest(i-12);
  if(i===16)return showDashboard();
  studioChat(true);
}
function studioDraft(el){
  studio.drafts[studio.chat]=el.value;
  el.style.height='auto';
  el.style.height=Math.max(37,el.scrollHeight)+'px';
  $('[data-do="ui:send"]').disabled=!el.value.trim();
}
function chart(){
  const cost=studio.cost;
  const parts=cost?[['Input','$0.23',38],['Output','$0.31',51],['Cache','$0.07',11]]:[['Messages','76k',38],['Tool results','40k',20],['Instructions','12k',6],['Available','72k',36]];
  let offset=0;
  const ring=parts.map(([, ,pct],i)=>{
    const start=offset;offset+=pct;
    return `<circle class="slice${i}" r="52" cx="64" cy="64" pathLength="100" stroke-dasharray="${pct-1} 100" stroke-dashoffset="${-start}"/>`;
  }).join('');
  return `<div class="chart-head row"><strong class="grow">${cost?'Estimated cost':'Context window'}</strong>
    <div class="segment">${['Context','Cost'].map((label,i)=>`<button class="${i===+cost?'on':''}" aria-pressed="${i===+cost}" data-do="ui:chart:${i}">${label}</button>`).join('')}</div></div>
    <div class="chart-body row"><div class="donut">
    <svg viewBox="0 0 128 128" aria-hidden="true">${ring}</svg><strong>${cost?'$0.61':'64%'}</strong><small>${cost?'this session':'of 200k'}</small></div>
    <div class="legend grow">${parts.map(([label,value],i)=>`<div class="row"><i class="slice${i}"></i><span class="grow">${label}</span><b>${value}</b></div>`).join('')}</div></div>
    <button class="pin-answer" data-do="ui:pin">${icon('pin',17)}${layout().includes('usage')?'Edit pinned controls':'Keep above composer'}</button>`;
}
function testPanel(){
  const n=studio.progress,failed=n===24&&!studio.fixed;
  if(studio.stopped)return `<div class="row"><span class="grow">Tests stopped · ${n}/24</span><button data-do="ui:run">Run again ${icon('rotate-cw',16)}</button></div>`;
  return `<div class="row"><span class="grow">${failed?`<span class="minus">1 failed</span> · 23 passed`:n===24?'All 24 passed':`Running tests · ${n}/24`}</span>
    <button data-do="ui:${failed?'failure':n===24?'run':'stop'}">${failed?'Inspect':n===24?'Run again':'Stop'} ${icon(failed?'chevron-right':n===24?'rotate-cw':'square',15)}</button></div>
    <div class="test-strip" aria-hidden="true">${Array.from({length:24},(_,i)=>`<i class="${i>=n?'':i===23&&failed?'failed':'passed'}"></i>`).join('')}</div>`;
}
function startTests(retry=false){
  clearInterval(runTimer);
  studio.stopped=false;
  studio.progress=retry?23:0;
  studio.fixed=retry;
  function update(){
    if($('#liveTests'))$('#liveTests').innerHTML=testPanel();
  }
  update();
  runTimer=setInterval(()=>{
    studio.progress+=retry?1:2;
    if(studio.progress>=24)clearInterval(runTimer);
    update();
  },retry?1300:350);
}
function studioChat(building=false){
  const {index,question,preview,chat}=studio,keys=layout();
  const answer=[
    'Messages take the most space. You have 72k tokens left and have spent about $0.61.',
    preview?'Try the controls below. You can change which ones to keep before saving.':'Your layout is active. Ask for another change or edit the controls below.',
    'I’ll listen for test results and update the strip above your draft. Tap a failure to see the output.',
    'The theme now follows your system setting. Your manual choice still takes priority.',
    'I built a release board for orbit-web. Deploying to staging still needs your approval.',
    'I reviewed three files. One issue: the header reads local storage before checking for a browser. Guard that read to avoid a server render error.',
    'Try a request about sessions, context, cost, review, tests, swipe gestures or releases.',
    'Your saved controls are ready. What would you like to change?'
  ][index];
  const quoted=keys.includes('quote');
  const shortcuts=keys.filter(k=>components[k][2]==='composer');
  pageView('studio',index<4?index+12:index===4?16:12,`
    <div class="bar">${btn('ui:chats','messages-square','Switch chats')}
      <button class="heading grow" data-do="ui:chats"><strong>${chatNames[chat]}</strong><small><i class="status"></i> studio-mac · orbit-web</small></button>
      ${btn('ui:inspect','scan-eye','What Pi sees')}${btn('ui:history','history','Change history')}</div>
    <div class="scroll thread">
      ${studio.turns[chat].map(turn=>`<div class="bubble">${esc(turn.question)}</div><p class="prior">${esc(turn.answer)}</p>`).join('')}
      ${question?`<div class="bubble">${esc(question)}</div>`:''}${pi}
      <p id="piReply" class="${quoted?'quotable':''}">${answer}</p>
      ${linkRows(chat)}
      ${quoted?`<button class="quote-action" data-do="ui:quote">${icon('message-square-quote',17)} Swipe right or tap to quote</button>`:''}
      ${index===0?`<section class="answer-chart">${chart()}</section>
        <div class="row-suggest"><button data-do="ui:request:1">${icon('plus',16)} Add review & usage</button><button data-do="ui:examples">${icon('wand-sparkles',16)} More ideas</button></div>`:''}
      ${index===4?item('ui:board','layout-dashboard','Open release board','Created by Pi · orbit-web',icon('chevron-right')):''}
      ${index===6||index===7?item('ui:examples','wand-sparkles','Example requests'):''}
      ${preview?`<div class="proposal">
        <div class="row">${icon('wand-sparkles',19)}<strong class="grow">Live preview</strong><button data-do="ui:inspect">Inspect ${icon('scan-eye',16)}</button></div>
        ${preview.map(k=>`<div class="rule">${icon(components[k][0],17)}${components[k][1]}</div>`).join('')||'Default layout'}
        <div class="row"><button data-do="ui:discard">Discard</button><span class="grow"></span><button data-do="ui:edit">Edit</button><button class="solid" data-do="ui:save">Keep…</button></div>
        </div>`:keys.length?`<button class="layout-link" data-do="ui:edit">${icon('settings-2',16)} Edit saved controls</button>`:''}
    </div>
    <div class="studio-base">
      ${keys.includes('tests')?`<section id="liveTests" aria-live="polite">${testPanel()}</section>`:''}
      ${keys.includes('usage')?`<button class="meter-pin" data-do="ui:usage"><i></i>64% context<span class="grow"></span><b>$0.61</b> est. ${icon('chevron-right',16)}</button>`:''}
      <div class="composer">
        <textarea id="ask" inputmode="none" rows="1" maxlength="600" aria-label="Ask Pi to change this view" placeholder="Ask Pi to change this view…">${esc(studio.drafts[chat])}</textarea>
        <div class="row">${btn('ui:examples','wand-sparkles','Example requests')}
          ${shortcuts.map(k=>`<button class="studio-chip" data-do="ui:${k}">${icon(components[k][0],16)}${k==='board'?'Releases':'Review'}</button>`).join('')}
          <span class="grow"></span><button class="icon-btn" data-do="ui:send" aria-label="Send request"><span class="circle run send">${icon('arrow-up')}</span></button>
        </div>
      </div>
    </div>`);
  studioDraft($('#ask'));
  bottom();
  if(building)$('.studio').classList.add('building');
}
function inspectStudio(){
  const keys=layout();
  const spec={version:1,scope:studio.preview?'preview':'active',sessionRequests:['session.start','session.send','session.reply'],controls:keys.map(key=>{
    const [,label,slot,action]=components[key];
    return {label,slot,action,...(key==='tests'?{on:'tool_execution_update'}:{})};
  })};
  if(page==='dashboard')spec.screen={title:'Release board',components:['lineChart','checkList','button'],actions:['tests.rerun','deploy.requestApproval']};
  else if(studio.index===0)spec.answer={type:'ringChart',tabs:['context','cost'],action:'usage.pin'};
  sheet('inspect','What Pi sees',`<p class="muted">Android · orbit-web · ${document.body.classList.contains('dark')?'dark':'light'}<br>Sample controller API · read-only view</p>
    <div class="tile">${icon('shield-check',18)} Approval, stop and restore controls stay with the controller.</div>
    <div class="label">Available components</div><p>${Object.values(components).map(x=>x[1]).join(' · ')}</p>
    <div class="label">Current interface</div><pre>${esc(JSON.stringify(spec,null,2))}</pre>`);
}
function editLayout(){
  const keys=layout();
  sheet('edit','Edit preview',`<p class="muted">Choose what to show in this chat.</p>
    ${Object.entries(components).map(([key,[ic,title]])=>`<button class="item" aria-pressed="${keys.includes(key)}" data-do="ui:toggle:${key}">${icon(ic)}<span class="grow">${title}</span>${icon(keys.includes(key)?'circle-check':'circle')}</button>`).join('')}
    <button class="solid wide" data-do="ui:preview">Preview in chat</button>`);
}
function historyView(){
  const {log}=studio;
  pageView('custom-history',17,`<div class="bar">${btn('chat','arrow-left','Return to chat')}<h2 class="grow">Change history</h2>${btn('ui:inspect','scan-eye','Inspect')}</div>
    <div class="scroll pad">
      <p class="muted">orbit-web · ${chatNames[studio.chat]}</p>
      <div class="tile"><strong>Active here</strong><p>${savedLayout().map(k=>components[k][1]).join(' · ')||'Default layout'}</p></div>
      ${log.length?`<div class="label">Saved versions</div>${log.map(({keys,chat},i)=>item('ui:restore:'+i,'history',`Version ${i+1} · ${chat===null?'Project':chatNames[chat]}`,keys.map(k=>components[k][1]).join(', ')||'Default layout',icon('chevron-right'))).reverse().join('')}`:
        item('scene:13','wand-sparkles','Try your first change','Save a preview to see it here.',icon('chevron-right'))}
    </div><div class="foot"><button class="secondary wide" data-do="ui:default">${icon('rotate-ccw')} Restore default for this chat</button></div>`);
}
function requestDeployment(){
  const s=studio.release;
  if(s.dashTesting)return toast('Wait for the checks to finish');
  if(s.deploying||s.deployed)return toast(s.deployed?'Preview deployed':'Deploying preview…');
  sheet('deployment','Allow deployment?',`<div class="meta">${icon('shield-check')} Pi Remote · Controller approval</div>
    <div class="tile"><b>orbit-web → staging</b><p>studio-mac · current build</p><pre>npm run deploy:staging</pre></div>
    <p class="muted">This would replace the staging preview. Production stays unchanged. This demo runs no commands.</p>
    <div class="row"><button class="secondary wide" data-do="dismiss">Deny</button><button class="solid wide" data-do="ui:approve">Allow once</button></div>`);
}
function studioAction(action,arg){
  const chat=studio.chat;
  switch(action){
    case 'examples':
      return sheet('examples','Ask Pi to customize',`<p class="muted">Tap a sample request to try it. You can also type your own using these topics.</p>`+
        item('link:new','messages-square','Start another Pi session to review the theme changes and report back.')+
        requests.map((request,i)=>item('ui:request:'+i,studioScenes[i][0],request)).join(''));
    case 'request':studioRequest(+arg);break;
    case 'send':{
      const text=studio.drafts[chat].trim();
      if(!text)return;
      if(/\b(session|chat)\b/i.test(text)&&/\b(launch|start|create|open|new|another|ask|message|send)\b/i.test(text)){
        studio.drafts[chat]='';
        if(studio.links.some(l=>l.origin===chat&&l.connected)&&/\b(ask|message|send)\b/i.test(text)&&!/\b(another|new|start|launch)\b/i.test(text)){
          studio.drafts[chat]=text;
          return sheet('recipient','Choose a session',studio.links.filter(l=>l.origin===chat&&l.connected)
            .map(l=>item('link:to:'+l.id,'messages-square',l.name,linkStatus(l))).join(''));
        }
        return newLink(text);
      }
      const keys=[];
      if(/context|cost|spend|usage/i.test(text))keys.push('usage');
      if(/review/i.test(text))keys.push('review');
      if(/tests?|progress/i.test(text))keys.push('tests');
      if(/swipe|quote|gesture/i.test(text))keys.push('quote');
      if(/release|deploy|dashboard/i.test(text))keys.push('board');
      if(!keys.length){studio.index=6;studio.question=text;break}
      studio.turns[chat].push({question:studio.question,answer:$('#piReply').textContent});
      studio.drafts[chat]='';
      const base=layout();
      const remove=/\b(remove|hide|disable|drop)\b/i.test(text);
      const showUsage=keys.length===1&&keys[0]==='usage'&&!remove&&!/\b(pin|keep|add|above|widget)\b/i.test(text);
      const index=showUsage?0:keys.length>1||remove?1:{review:1,tests:2,quote:3,board:4}[keys[0]]??1;
      studioRequest(index,text,[]);
      if(index)studio.preview=remove?base.filter(k=>!keys.includes(k)):[...new Set([...base,...keys])];
      if(index!==2&&keys.includes('tests')&&!remove)startTests();
      break;
    }
    case 'chart':{
      studio.cost=arg==='1';
      const el=$('.sheet .answer-chart')||$('.answer-chart');
      el.innerHTML=chart();
      motion(el.querySelector('.donut'),[{scale:.9,opacity:.4},{scale:1,opacity:1}]);
      return;
    }
    case 'usage':return sheet('usage','Session usage',`<section class="answer-chart">${chart()}</section>`);
    case 'pin':
      if(layout().includes('usage'))return editLayout();
      studioRequest(1,'Keep context and cost above my composer.',['usage']);break;
    case 'inspect':return inspectStudio();
    case 'history':return historyView();
    case 'chats':return sheet('chats','orbit-web',chatNames.map((name,i)=>item('ui:chat:'+i,'messages-square',name,'',page==='studio'&&chat===i?icon('check'):'')).join('')+
      linkRows() + item('link:new','plus','New session request'));
    case 'chat':
      if(chat===+arg)return page==='studio'?dismiss():studioChat();
      studio.chat=+arg;studio.index=7;studio.question='';studio.preview=null;
      if(layout().includes('tests'))startTests();
      break;
    case 'edit':return editLayout();
    case 'toggle':{
      const el=$(`[data-do="ui:toggle:${arg}"]`),active=el.getAttribute('aria-pressed')!=='true';
      el.setAttribute('aria-pressed',active);
      el.lastElementChild.outerHTML=icon(active?'circle-check':'circle');
      return;
    }
    case 'preview':{
      const keys=Object.keys(components).filter(k=>$(`[data-do="ui:toggle:${k}"]`).getAttribute('aria-pressed')==='true');
      if(keys.includes('tests')&&!layout().includes('tests'))startTests();
      studio.preview=keys;
      break;
    }
    case 'discard':studio.preview=null;studio.index=7;studio.question='';toast('Preview discarded');break;
    case 'save':
      studio.saving=arg??layout();
      return sheet('save','Keep these controls?',`<p class="muted">Replaces the layout until you reset or reload this demo.</p>
      <div class="tile">${studio.saving.map(k=>components[k][1]).join(' · ')||'Default layout'}</div>
      ${item('ui:commit:chat','message-square-text','Only this chat',chatNames[chat],icon('chevron-right'))}
      ${item('ui:commit:project','folder-git-2','All of orbit-web','Both layout demo chats',icon('chevron-right'))}`);
    case 'restore':case 'default':{
      const keys=action==='default'?[]:studio.log[+arg].keys;
      return studioAction('save',keys);
    }
    case 'commit':
      if(page==='custom-history'){studio.index=7;studio.question=''}
      studio.log.push({keys:studio.saving,chat:arg==='project'?null:chat});
      if(studio.saving.includes('tests')&&!studio.progress)startTests();
      studio.preview=null;
      toast(arg==='project'?'Saved for orbit-web':'Saved for this chat');
      $('#toast').insertAdjacentHTML('beforeend','<button data-do="ui:undo">Undo</button>');
      break;
    case 'undo':studio.log.pop();studio.preview=null;toast('Previous layout restored');break;
    case 'review':studio.index=5;studio.question='Review my working changes.';break;
    case 'run':clearSheet();if(!layout().includes('tests'))studio.preview=[...layout(),'tests'];startTests();break;
    case 'stop':clearInterval(runTimer);studio.stopped=true;$('#liveTests').innerHTML=testPanel();return;
    case 'failure':return sheet('failure','1 failing test',`<div class="meta">npm test · orbit-web</div><pre>useTheme.test.ts:42\n\nExpected: "dark"\nReceived: "light"</pre><p class="muted">The system theme changed before the listener was ready.</p><div class="row"><button class="solid wide" data-do="ui:retry">${icon('rotate-cw')} Rerun failed test</button></div>`);
    case 'retry':clearSheet();return startTests(true);
    case 'quote':{
      const reply=$('#piReply');
      if(!reply)return;
      const draft=$('#ask');
      draft.value=`> ${reply.textContent}\n${draft.value}`;
      studioDraft(draft);draft.focus({preventScroll:true});feedback();
      return;
    }
    case 'board':return showDashboard();
    case 'deploy':return requestDeployment();
    case 'approve':{
      if(panel!=='deployment')return;
      const task=studio.release;task.deploying=true;showDashboard();
      deployTimer=setTimeout(()=>{
        task.deploying=false;task.deployed=true;
        if(page==='dashboard'&&!panel){showDashboard();toast('Staging preview ready')}
      },1800);
      return;
    }
  }
  studioChat(['pin','preview','send','request','review'].includes(action));
}
const studioTour=['ui:chart:1','ui:pin','ui:edit','ui:toggle:review','ui:preview','ui:save','ui:commit:project',1400,'ui:review','ui:examples','ui:request:2',4300,'ui:failure','ui:retry',1500,'ui:examples','ui:request:3','ui:quote',()=>closeKeyboard(),'ui:examples','ui:request:4','ui:board','dash:14','dash:point:119','dash:deploy','dismiss','chat','ui:history'];
