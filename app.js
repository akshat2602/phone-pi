const $ = selector => document.querySelector(selector);
const app = $('#app'), screenEl = $('#screen'), overlay = $('#overlay'), keyboard = $('#keyboard');
const reduced = matchMedia('(prefers-reduced-motion: reduce)');
const compact = matchMedia('(max-width:925px),(max-height:605px)');
const icon = (name, n=20) => `<svg class="ic" aria-hidden="true" width="${n}" height="${n}"><use href="#i-${name}"/></svg>`;
const btn = (action, name, label) => `<button class="icon-btn" data-do="${action}" aria-label="${label}" title="${label}">${icon(name,22)}</button>`;
const esc = value => String(value).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
const mark = '<svg class="pi-mark" viewBox="0 0 16 16" aria-hidden="true"><use href="#pi-logo"/></svg>';
const scenes = [
  ['activity','Live session','Follow Pi as it works on your machine. Open a tool call to see what’s happening underneath.', ['file-text','Inspect a tool call','tool:0'],['sliders-horizontal','Switch model','models']],
  ['gallery-vertical-end','Sessions','Check which tasks need you, resume a conversation, or start fresh in another project.', ['search','Find a session','find'],['square-pen','Start a session','new']],
  ['signpost','Steer & queue','Redirect Pi after the current tools finish, or save a follow-up for the end of the run.', ['list-plus','Queue a follow-up','queueSend'],['send-horizontal','Send a steer','steerSend']],
  ['file-diff','Review changes','Check a patch one file at a time. Pick a line to send precise feedback to Pi.', ['message-square-plus','Comment on a line','demoLine'],['files','See all files','fold']],
  ['shield-check','Permissions','See the exact command, host, and branch before answering a Pi extension’s request.', ['check','Allow once','allow'],['x','Deny the request','deny']],
  ['wifi-off','Connection lost','Keep your draft while the host is unreachable. Reconnect to check what finished.', ['refresh-cw','Reconnect','reconnect'],['monitor','Check host details','host']],
  ['scan-line','Pair a host','Link a second computer from its terminal. Confirm that the codes match on both screens.', ['scan-qr-code','Simulate a scan','scan'],['arrow-left','Back to sessions','sessions']]
];

function resize() {
  const stage=$('.stage');
  const scale = Math.min((stage.clientHeight-(compact.matches?118:64))/906,(stage.clientWidth-24)/434,1.12);
  $('#device').style.setProperty('--scale',scale);
}
new ResizeObserver(resize).observe($('.stage'));
resize();

function motion(el, frames, duration=260) {
  if (!reduced.matches) return el.animate(frames,{duration,easing:'cubic-bezier(.2,0,0,1)'});
}
function showScene(i) {
  scene = i;
  const [,title,description,...tips] = i===0&&!s.main
    ? ['','Session','Continue the conversation on the same host, or switch to another task without losing your draft.',['monitor','Check host details','host'],['gallery-vertical-end','All sessions','sessions']]
    : scenes[i];
  $('#scenes').innerHTML = scenes.map(([name,text],j)=>`<button data-do="scene:${j}" aria-current="${j===i}">${icon(name)}${text}</button>`).join('');
  $('#picker').innerHTML = `${title} ${icon('chevron-down',16)}`;
  $('#guide').innerHTML = `<div class="counter">0${i+1} / 0${scenes.length}</div><h1>${title}</h1><p>${description}</p>
    <div class="tips">${tips.map(([name,text,action])=>`<button data-do="try:${action}">${icon(name,17)}${text}</button>`).join('')}</div>`;
  motion($('#guide'),[{opacity:0,translate:'0 7px'},{opacity:1,translate:'0 0'}]);
}
function controls() {
  $('[data-do="theme"]').innerHTML = icon(document.body.classList.contains('dark')?'sun':'moon');
  $('[data-do="reset"]').innerHTML = icon('rotate-ccw',19);
  $('#tour').innerHTML = touring?`${icon('square',13)} End tour`:`${icon('play',14)} Play tour`;
  $('[data-do="prev"]').innerHTML = icon('arrow-left');
  $('[data-do="next"]').innerHTML = icon('arrow-right');
  document.querySelectorAll('[data-do=notes]').forEach((b,i)=>b.innerHTML=i?icon('info'):`${icon('book-open',16)} Design notes`);
}
let toastTimer;
function toast(message) {
  clearTimeout(toastTimer);
  $('#toast').textContent = message;
  motion($('#toast'),[{opacity:0,translate:'0 9px'},{opacity:1,translate:'0 0'}]);
  toastTimer=setTimeout(()=>$('#toast').textContent='',2100);
}
const sample = 'Use the system theme by default.';
const models = ['Claude Sonnet 4.6','Claude Opus 4.6','GPT-5.4','Gemini 3 Pro'];
const repos = ['orbit-web','pi-remote','atlas-api'];
let scene, page, panel, sessions, s, host, paired, offline, syncing, selected, expanded, model, thinking;
let touring=false, tourId=0, lastFocus, reconnectTimer, timerStart;
function reset() {
  sessions?.forEach(x=>{clearTimeout(x.timer);clearTimeout(x.finish)});
  sessions = [
    {title:'Dashboard dark mode',repo:'orbit-web',mode:'running',age:'Now',main:true},
    {title:'Publish the Android beta',repo:'pi-remote',mode:'waiting',age:'2m',prompt:'Push the beta branch so the team can test it.',answer:'The build passed. I’m ready to push the beta branch to origin.'},
    {title:'Fix token refresh',repo:'atlas-api',mode:'done',age:'36m',prompt:'Fix the sign-in loop when a token expires.',answer:'The client now retries once after refreshing the token. All 12 authentication tests passed.'},
    {title:'Improve search results',repo:'orbit-web',mode:'done',age:'2h',prompt:'Make search handle partial names.',answer:'Search now matches prefixes, with exact names first. I added coverage for partial matches.'},
    {title:'Clean up build warnings',repo:'pi-remote',mode:'done',age:'1d',prompt:'Remove the new build warnings.',answer:'Removed three unused imports. The debug build completed without warnings.'}
  ].map(item=>({...item,host:'studio-mac',history:[],draft:''}));
  s=sessions[0]; host='studio-mac'; paired=false; model=0; thinking='Medium';
  timerStart=Date.now()-38000;
  jump(0);
}
function jump(i) {
  clearTimeout(reconnectTimer);
  if(offline)resumeUpdates();
  offline=i===5; syncing=false;
  $('#toast').textContent='';
  if (i===1) return openSessions();
  if (i===6) return pair();
  s=sessions.find(x=>i===4?x.repo==='pi-remote'&&x.prompt?.startsWith('Push the beta'):x.main);
  host='studio-mac';
  clearTimeout(s.timer);
  clearTimeout(s.finish);
  Object.assign(s,{mode:i===4?'waiting':'running',history:[],pending:null,draft:i===2?sample:i===5?'Run the full test suite.':'',queue:false,system:false});
  if(i===3) return review(0);
  chat();
  if(i===2) compose();
  if(i===4) permission();
}
function closeKeyboard() {
  if (keyboard.firstChild) {
    document.activeElement?.blur();
    keyboard.replaceChildren();
    keyboard.onclick=keyboard.onpointerdown=null;
    screenEl.classList.remove('type');
  }
}
function clearSheet() {
  panel='';
  overlay.replaceChildren();
  app.inert=false;
}
function dismiss() {
  const el=$('.sheet');
  if(!el) return;
  const exit=motion(el,[{transform:el.style.transform||'none'},{transform:'translateY(100%)'}],185);
  const finish=()=>{
    if(!el.isConnected) return;
    clearSheet();
    lastFocus?.focus({preventScroll:true});
  };
  if(exit) exit.onfinish=finish; else finish();
}
function sheet(name,title,html) {
  closeKeyboard();
  if(!panel) lastFocus=document.activeElement;
  panel=name;
  app.inert=true;
  overlay.innerHTML=`<section class="sheet" role="dialog" aria-modal="true" aria-label="${esc(title)}">
    <div class="handle"></div><div class="row"><h2 class="grow">${title}</h2>${btn('dismiss','x','Close')}</div>${html}</section>`;
  $('.sheet button')?.focus({preventScroll:true});
}
function item(action,ic,title,subtitle='',end='') {
  return `<button class="item" data-do="${action}">${icon(ic,21)}<span class="grow">${title}${subtitle?`<small>${subtitle}</small>`:''}</span>${end}</button>`;
}
function pageView(key,i,html,backward=false) {
  closeKeyboard();clearSheet();
  page=key;
  if(scene!==i||i===0) showScene(i);
  app.innerHTML=`<div class="view ${key}">${html}</div>`;
  motion(app.firstElementChild,[{opacity:.2,translate:`${backward?-18:24}px 0`},{opacity:1,translate:'0 0'}]);
}
const wave='<span class="wave"><i></i><i></i><i></i><i></i></span>';
const pi=`<div class="agent">${mark}Pi <time>9:40 AM</time></div>`;
function patchFiles() {
  if(!s.system)return changes;
  const [hook,...other]=changes;
  const lines=hook.lines.slice();
  lines.splice(3,3,
    '+  const [dark, setDark] = useState(() => {',
    '+    const saved = localStorage.theme',
    "+    if (saved) return saved === 'dark'",
    "+    const q = '(prefers-color-scheme: dark)'",
    '+    return matchMedia(q).matches',
    '+  })');
  return [{...hook,lines},...other];
}
const stat = (files=patchFiles()) => {
  const count=sign=>files.flatMap(f=>f.lines).filter(l=>l[0]===sign).length;
  return `<span class="diffstat"><span class="plus">+${count('+')}</span>${count('-')?`<span class="minus">−${count('-')}</span>`:''}</span>`;
};
const baseName=f=>f.path.split('/').pop();
const tools=[
  ['file-text','Read 3 files','src/components/Header.tsx\nsrc/styles/theme.css\nsrc/App.tsx'],
  ...changes.map((f,i)=>[i?'file-pen-line':'file-plus-2',`${i?'Edited':'Created'} <code>${baseName(f)}</code>`,f.path]),
  ['terminal','Ran <code>npm run lint</code>','$ npm run lint\n✓ 0 errors · 0 warnings']
];
function activity() {
  return `<div class="tools">${tools.map(([ic,title],i)=>`<button class="tool" data-do="tool:${i}" aria-expanded="false">
    <span class="pic">${icon(ic,18)}</span><span>${title}</span><span class="grow"></span>${i>0&&i<4?stat([patchFiles()[i-1]]):''}${icon('chevron-down',16)}</button>`).join('')}</div>`;
}
function expandTool(i) {
  const b=$(`[data-do="tool:${i}"]`);
  if(!b)return;
  const open=b.getAttribute('aria-expanded')==='true';
  b.setAttribute('aria-expanded',!open);
  if(open) return b.nextElementSibling.remove();
  b.insertAdjacentHTML('afterend',`<div class="detail"><pre>${esc(tools[i][2])}</pre>${i>0&&i<4?item(`review:${i-1}`,'file-diff','View patch','',icon('chevron-right',16)):''}</div>`);
  b.nextElementSibling.scrollIntoView({block:'nearest',behavior:reduced.matches?'instant':'smooth'});
}
const isBusy=()=>s.mode==='running';
function elapsed(){
  const t=Math.floor((Date.now()-timerStart)/1000);
  return `${Math.floor(t/60)}:${String(t%60).padStart(2,'0')}`;
}
setInterval(()=>{if($('.elapsed'))$('.elapsed').textContent=elapsed()},1000);
function thread() {
  const prompt=s.main?'Add a dark mode toggle to the dashboard and remember my preference.':s.prompt;
  const answer=s.main?'I’ll add a theme toggle to the header and save your preference in local storage.':s.answer;
  if(!prompt&&!s.history.length)return `<div class="welcome">${mark}<h2>What should Pi work on?</h2><div class="meta">${host} · ${s.repo}</div><button class="secondary" data-do="suggest">${icon('plus',17)}Suggest a task</button></div>`;
  return `${prompt?`<div class="bubble">${esc(prompt)}</div>${pi}<p>${answer}</p>`:''}
    ${s.main?activity():''}
    ${s.history.map(turn=>`${turn.user?`<div class="bubble">${esc(turn.user)}</div>`:''}${turn.reply?`${pi}<p class="reply">${esc(turn.reply)}</p>`:''}`).join('')}
    ${offline?`<p class="muted">Last seen ${s.main&&isBusy()?'running tests':s.mode} · 1 min ago</p>`:
       isBusy()?`<div class="working">${wave}${s.main&&!s.history.length?'Running tests':'Working'}<span class="elapsed">${elapsed()}</span></div>`:
       s.mode==='waiting'?`<button class="wide secondary hot" data-do="permission">${icon('shield-check')} Review permission</button>`:
       s.mode==='stopped'?'<p class="muted">Run stopped. Changes are still on the host.</p>':''}`;
}
function chat(backward=false) {
  const i=offline?5:s.mode==='waiting'?4:0;
  pageView('chat',i,`<div class="bar">
    <button class="icon-btn" data-do="sessions" aria-label="Sessions"><span class="menu"></span></button>
    <button class="heading grow" data-do="host"><strong>${esc(s.title)}</strong><small><i class="status ${offline?'off':''}"></i>${host} <span>·</span> ${s.repo}</small></button>
    ${btn('more','ellipsis-vertical','Session options')}</div>
    ${offline?`<div class="banner">${icon('wifi-off')}<span class="grow">${syncing?'Reconnecting…':'Connection lost'}</span><button data-do="reconnect" ${syncing?'disabled':''}>${syncing?'Checking…':'Reconnect'}</button></div>`:''}
    <div class="thread scroll">${thread()}</div>
    <div class="base">
      ${s.main?`<button class="summary" data-do="review">${icon('files',19)}<span class="grow">3 files changed</span>${stat()}${icon('chevron-right',17)}</button>`:''}
      <div id="pending"></div><div id="routing"></div>
      <div class="composer"><textarea id="draft" aria-label="Message Pi" rows="1" inputmode="none" placeholder="${offline?'Draft a message…':isBusy()?'Steer Pi or queue a follow-up…':'Message Pi…'}">${esc(s.draft)}</textarea>
        <div class="row"><button class="icon-btn" data-do="add" aria-label="Add context"><span class="circle">${icon('plus',23)}</span></button>
        <button class="model" data-do="models">${models[model].replace('Claude ','')} ${icon('chevron-down',16)}</button>
        <span class="grow"></span><div id="action"></div></div>
      </div></div>`,backward);
  updateComposer();
  if(s.history.length||s.draft) bottom();
}
function bottom() {
  const el=$('.thread');
  if(el)el.scrollTop=el.scrollHeight;
}
function updateComposer() {
  const input=$('#draft');
  if(!input)return;
  input.style.height='auto';
  input.style.height=Math.min(102,Math.max(33,input.scrollHeight))+'px';
  const ready=!!s.draft.trim();
  $('#routing').innerHTML=ready&&isBusy()&&!offline&&!s.pending?`<div class="routing">
    <div class="segment"><button data-do="steer" class="${s.queue?'':'on'}">${icon('signpost',17)}Steer</button>
    <button data-do="queue" class="${s.queue?'on':''}">${icon('list-plus',18)}Queue</button></div>
    <div class="meta">${s.queue?'Send when Pi finishes this run':'Send after the current tools finish'}</div></div>`:'';
  $('#action').innerHTML=isBusy()&&(!ready||s.pending)&&!offline?`<button class="icon-btn" data-do="stop" aria-label="Stop run"><span class="circle run">${icon('square',16)}</span></button>`:
    `<button class="icon-btn" data-do="send" aria-label="Send message" ${!ready||offline||s.mode==='waiting'?'disabled':''}><span class="circle run ${ready&&!offline?'send':''}">${icon('arrow-up',22)}</span></button>`;
  $('#pending').innerHTML=s.pending?`<div class="pending row"><div class="grow"><div class="meta">${s.pending.queue?'Queued follow-up':'Steer pending'}</div>${esc(s.pending.text)}</div>${offline?'':btn('cancelPending','x','Remove message')}</div>`:'';
}
function compose() {
  const input=$('#draft');
  if(!input||keyboard.firstChild)return;
  if(document.activeElement!==input)return input.focus({preventScroll:true});
  input.setSelectionRange(input.value.length,input.value.length);
  mountKeyboard(keyboard,input);
  screenEl.classList.add('type');
  if(isBusy()&&!offline)showScene(2);
  bottom();
}
function suggestion(){
  return s.main?sample:'Summarize the latest changes in this project.';
}
function deliverLater(current,fn,ms) {
  return setTimeout(()=>{
    if(offline)current.deferred=fn;
    else fn();
  },ms);
}
function resumeUpdates() {
  offline=false;
  for(const task of sessions) {
    task.deferred?.();
    task.deferred=null;
  }
}
function send() {
  if(!s.draft.trim()||offline||s.pending||s.mode==='waiting')return;
  const text=s.draft.trim(), current=s;
  s.draft='';$('#draft').value='';
  closeKeyboard();
  if(isBusy()) {
    s.pending={text,queue:s.queue};
    clearTimeout(s.finish);
    s.timer=deliverLater(current,()=>{
      if(!current.pending)return;
      if(current.pending.queue)current.history.push({reply:current.main?'All 24 tests passed. The theme preference is saved.':'The first task is complete.'});
      current.history.push({user:text,reply:current.pending.queue?'I’ll start on that follow-up now.':'Got it. I’ll adjust the current changes.'});
      current.pending=null;
      if(s===current&&page==='chat') refreshThread();
      finishLater(current);
    },s.queue?4800:2500);
    updateComposer();bottom();
  } else {
    s.history.push({user:text});
    s.mode='running';s.age='Now';
    if(s.title==='New session')s.title=text.slice(0,42);
    timerStart=Date.now();
    chat();finishLater(s);
  }
}
function finishLater(current) {
  clearTimeout(current.finish);
  current.finish=deliverLater(current,()=>{
    if(current.mode!=='running'||current.pending)return;
    current.mode='done';
    if(current.main&&current.history.at(-1)?.user?.includes(sample))current.system=true;
    current.history.push({reply:current.main?`${current.system?'The default now follows the system theme. ':''}All 24 tests passed.`:'Done. The sample run finished on the host.'});
    if(s===current&&page==='chat')refreshThread();
    else if(page==='sessions')filterSessions();
  },4800);
}
function refreshThread() {
  $('.thread').innerHTML=thread();
  if($('.summary .diffstat'))$('.summary .diffstat').outerHTML=stat();
  motion($('.thread .reply:last-of-type')||$('.thread'),[{opacity:0,translate:'0 8px'},{opacity:1,translate:'0 0'}]);
  updateComposer(); bottom();
  if(!isBusy()&&scene===2)showScene(0);
}
function openSessions() {
  pageView('sessions',1,`<div class="bar">${btn('chat','arrow-left','Return to conversation')}
    <h2 class="grow">Sessions</h2>${btn('pair','scan-line','Pair another host')}</div>
    <div class="scroll pad"><div class="find row">${icon('search')}<input aria-label="Search sessions" placeholder="Search sessions" id="search" inputmode="none"></div>
    <div id="list"></div></div><div class="foot"><button data-do="new" class="solid wide">${icon('plus')}New session</button></div>`,true);
  filterSessions();
}
function filterSessions() {
  const term=$('#search').value.trim().toLowerCase();
  let html='';
  for(const [group,match] of [['Needs you',x=>x.mode==='waiting'],['Active',x=>x.mode==='running'],['Recent',x=>!['running','waiting'].includes(x.mode)]]){
    const rows=sessions.filter(x=>match(x)&&`${x.title} ${x.repo} ${x.host}`.toLowerCase().includes(term));
    if(!rows.length)continue;
    html+=`<div class="label">${group}</div>`+rows.map(x=>`<button class="item list-row" data-do="session:${sessions.indexOf(x)}">
      <i class="status ${x.mode==='waiting'?'waiting':x.mode==='running'?'':'off'}"></i>
      <span class="grow"><strong>${esc(x.title)}</strong><small>${x.repo} · ${paired?x.host+' · ':''}${x.mode==='waiting'?'Permission required':x.mode}</small></span><span class="meta">${x.age}</span></button>`).join('');
  }
  $('#list').innerHTML=html||'<p class="label">No matching sessions</p>';
}

function review(first) {
  selected=null; expanded=new Set(first===undefined?[]:[first]);
  pageView('review',3,`<div class="bar">${btn('chat','arrow-left','Back to conversation')}<h2 class="grow">Changes</h2>${stat()}<span></span></div>
    <div class="scroll"><div class="meta filetop">${icon('git-branch',16)} orbit-web / feat/dark-mode</div><div id="diff"></div></div>
    <div class="foot" id="reviewAction"></div>`);
  renderFiles();
}
function renderFiles() {
  $('#diff').innerHTML=patchFiles().map((f,i)=>{
    let line=f.start-1,old=line;
    return `<button class="file" data-do="file:${i}" aria-expanded="${expanded.has(i)}">${icon('file-code-2',19)}
      <span class="grow">${baseName(f)}<small>${f.path.slice(0,-baseName(f).length)}</small></span>${stat([f])}${icon('chevron-down',16)}</button>
      ${expanded.has(i)?`<div>${f.lines.map((l,j)=>{
        const sign=l[0];
        if(sign!=='-')line++;
        if(sign!=='+')old++;
        const num=sign==='-'?old:line;
        return `<button class="code ${sign==='+'?'added':sign==='-'?'removed':''} ${selected?.id===`${i}:${j}`?'selected':''}" data-do="line:${i}:${j}:${num}" aria-label="Comment on ${sign==='-'?'deleted ':''}line ${num}"><span>${num}</span><span>${sign}</span><span>${esc(l.slice(1))}</span></button>`;
      }).join('')}</div>`:''}`;
  }).join('');
  $('#reviewAction').innerHTML=selected?`<button class="wide solid" data-do="comment">${icon('message-square-plus')}Comment on ${baseName(selected.file)}:${selected.line}</button>`:
    expanded.size?'<p class="muted">Tap a line to leave a comment</p>':'<button class="wide secondary" data-do="unfold">Expand all files</button>';
}
function permission() {
  if(offline)return hostInfo();
  sheet('permission','Allow this command?',`<div class="large-icon">${icon('shield-check',32)}</div>
    <p class="muted">The shell guard extension is asking to publish the beta branch.</p>
    <div class="tile"><div class="meta">${icon('monitor',16)}${host} · ${s.repo}</div><pre>$ git push origin beta</pre>
      <div class="meta">${icon('git-branch',15)}beta → origin/beta</div></div>
    <p class="muted">This sends local commits to the shared remote. Your choice applies to this command only.</p>
    <div class="row"><button class="wide secondary" data-do="deny">Deny</button><button class="wide solid" data-do="allow">Allow once</button></div>`);
}
function hostInfo() {
  sheet('host','Remote host',`<div class="tile"><div class="row">${icon('laptop',23)} <strong class="grow">${host}</strong><span class="status ${offline?'off':''}"></span>${offline?'Offline':'Connected'}</div>
  <p class="muted" style="margin:12px 0">${offline?'Last contact 1 minute ago. Run status is unknown. Your draft stays on this phone.':'Pi is running on your computer. Changes stay in its working directory.'}</p>
  <code>~/Projects/${s.repo}</code><div class="meta">${icon('git-branch',15)} ${s.main?'feat/dark-mode':s.repo==='pi-remote'?'beta':'main'}</div></div>
  ${offline?item('reconnect','wifi','Reconnect'):item('offline','wifi-off','Simulate connection loss')}
  ${paired?item('sessions','monitor','Sessions on both hosts'):''}
  ${item('pair','scan-line','Pair another host')}`);
}
function reconnect() {
  if(syncing||!offline)return;
  syncing=true;
  chat();
  reconnectTimer=setTimeout(()=>{
    resumeUpdates();syncing=false;
    if(isBusy()&&s.main&&!s.pending) {
      s.mode='done';s.history.push({reply:'All 24 tests passed while you were away. The theme changes are ready to review.'});
    }
    if(page==='chat')chat();
    toast(`Reconnected to ${host}`);
  },1400);
}
function pair() {
  pageView('pair',6,`<div class="bar">${btn('sessions','arrow-left','Back to sessions')}<h2>Pair a host</h2></div>
    <div class="scroll pad"><div class="large-icon">${icon('scan-qr-code',34)}</div>
    <h2 class="page-title">Link your computer</h2>
    <p class="muted">Open Pi Remote on your computer and scan the one-time code shown in the terminal.</p>
    <div class="scanbox">${icon('qr-code',140)}</div><p class="muted">Camera simulation · No access needed</p></div>
    <div class="foot"><button class="wide solid" data-do="scan">${icon('scan-line')}Simulate scan</button></div>`);
}
function modelSheet() {
  const levels=['Low','Medium','High'];
  sheet('models','Model',models.map((m,i)=>item(`model:${i}`,'zap',m,'',i===model?icon('check'):'')).join('')+
    `<div class="label">Thinking level</div><div class="segment">${levels.map(l=>`<button class="${thinking===l?'on':''}" data-do="think:${l}">${l}</button>`).join('')}</div>`);
}
function back() {
  if(panel)return dismiss();
  if(keyboard.firstChild)return closeKeyboard();
  if(page==='pair'||page==='chat')return openSessions();
  chat(true);
}
function doAction(action) {
  const [op,a,b,c]=action.split(':'), n=Number(a);
  switch(op) {
    case 'theme': document.body.classList.toggle('dark');controls();break;
    case 'reset': reset();toast('Prototype reset');break;
    case 'notes': $('#notes').showModal();break;
    case 'closeNotes': $('#notes').close();break;
    case 'tour': touring?endTour():tour();break;
    case 'scene': jump(n);break;
    case 'next': jump((scene+1)%scenes.length);break;
    case 'prev': jump((scene+scenes.length-1)%scenes.length);break;
    case 'pick': sheet('pick','Scenes',scenes.map(([ic,title],i)=>item('scene:'+i,ic,title,'',i===scene?icon('check'):'')).join(''));break;
    case 'dismiss': dismiss();break;
    case 'chat': chat(true);break;
    case 'host': hostInfo();break;
    case 'sessions': openSessions();break;
    case 'find': $('#search').focus({preventScroll:true});break;
    case 'session':
      s=sessions[n];host=s.host;chat();
      if(s.mode==='waiting'&&!offline)permission();
      break;
    case 'new':
      if(offline)return hostInfo();
      sheet('new','Choose a project',repos.map((r,i)=>item('project:'+i,'folder-git-2',r,`${host} · ~/Projects/${r}`,icon('chevron-right'))).join(''));break;
    case 'project':
      s={repo:repos[n],host,title:'New session',mode:'idle',age:'Now',history:[],draft:''};
      sessions.unshift(s);chat();compose();break;
    case 'models': modelSheet();break;
    case 'model': model=n;clearSheet();$('.model').innerHTML=`${models[n].replace('Claude ','')} ${icon('chevron-down',16)}`;toast(`${models[n]} selected`);break;
    case 'think':
      thinking=a;
      document.querySelectorAll('.sheet .segment button').forEach(button=>button.classList.toggle('on',button.textContent===thinking));break;
    case 'more': sheet('more','Session options',`${item('host','monitor','Remote host',host)}${item('models','sliders-horizontal','Model and thinking',models[model]+' · '+thinking)}
      ${s.main?item('review','file-diff','Review changes','3 files changed'):''}
      ${item('new','square-pen','New session')}${isBusy()&&!offline?item('stop','circle-stop','Stop run'):''}`);break;
    case 'add':
      sheet('add','Add context',(s.repo==='orbit-web'?changes.map((f,i)=>item('attach:'+i,'file-code-2',baseName(f),f.path)).join(''):'')+
        item('suggest','message-square-plus','Use a suggested prompt',suggestion()));break;
    case 'suggest':case 'attach':
      s.draft+=(s.draft?' ':'')+(op==='attach'?'@'+changes[n].path+' ':suggestion());
      clearSheet();$('#draft').value=s.draft;updateComposer();compose();break;
    case 'tool': expandTool(n);break;
    case 'steer':case 'queue': s.queue=op==='queue';updateComposer();motion($('.segment .on'),[{opacity:.2},{opacity:1}]);break;
    case 'stop':
      clearTimeout(s.timer);clearTimeout(s.finish);
      if(s.pending){s.draft=[s.pending.text,s.draft].filter(Boolean).join('\n');s.pending=null}
      s.mode='stopped';chat();bottom();toast('Run stopped');break;
    case 'send': send();break;
    case 'cancelPending':
      clearTimeout(s.timer);s.draft=[s.pending.text,s.draft].filter(Boolean).join('\n');s.pending=null;
      finishLater(s);$('#draft').value=s.draft;updateComposer();compose();break;
    case 'review': review(a===undefined?undefined:n);break;
    case 'file':
      if(expanded.has(n)){expanded.delete(n);if(selected?.file===changes[n])selected=null}
      else expanded.add(n);
      renderFiles();
      if(expanded.has(n))motion($(`[data-do="file:${n}"]`).nextElementSibling,[{opacity:0,translate:'0 -7px'},{opacity:1,translate:'0 0'}]);
      break;
    case 'fold':case 'unfold': expanded=new Set(op==='fold'?[]:[0,1,2]);selected=null;renderFiles();break;
    case 'line':
      selected=selected?.id===`${a}:${b}`?null:{id:`${a}:${b}`,file:changes[n],line:c,old:patchFiles()[n].lines[b][0]==='-'};
      renderFiles();break;
    case 'demoLine': expanded.add(0);selected=null;renderFiles();doAction('line:0:4:5');break;
    case 'comment':
      s.draft+=`${s.draft?'\n':''}@${selected.file.path}:${selected.line}${selected.old?' (removed)':''} `;
      chat(true);compose();break;
    case 'permission': permission();break;
    case 'allow':case 'deny':
      if(s.mode!=='waiting'||offline)return;
      s.mode='done';
      s.history.push({user:op==='allow'?'Allowed once':'Denied',reply:op==='allow'?'Pushed the beta branch to origin. The preview build is queued.':'I skipped the push. The commits are still local.'});
      chat();break;
    case 'offline': offline=true;chat();break;
    case 'reconnect': reconnect();break;
    case 'pair': pair();break;
    case 'scan':
      sheet('scan','Confirm pairing',`<p class="muted">Check that this code matches the one on <b>devbox</b> before pairing.</p><div class="tile mono" style="font-size:32px;text-align:center;letter-spacing:.1em">482 903</div>
        <div class="row"><button class="wide secondary" data-do="dismiss">Cancel</button><button class="wide solid" data-do="confirm">Pair host</button></div>`);break;
    case 'confirm':
      if(!paired)sessions.unshift({title:'Update API docs',repo:'atlas-api',host:'devbox',mode:'done',age:'8m',prompt:'Update the API docs.',answer:'I added examples for each endpoint.',history:[],draft:''});
      paired=true;openSessions();toast('devbox paired');break;
  }
}

// Run the walkthrough through the same controls as a manual tap.
const delay = ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function tap(action,id=tourId) {
  const button=screenEl.querySelector(`[data-do="${action}"]`);
  if(!button||button.disabled)return false;
  button.scrollIntoView({block:'nearest'});
  const r=button.getBoundingClientRect(), frame=screenEl.getBoundingClientRect();
  const point=$('#pointer');
  point.style.cssText=`display:block;left:${100*(r.left+r.width/2-frame.left)/frame.width}%;top:${100*(r.top+r.height/2-frame.top)/frame.height}%`;
  motion(point,[{scale:1.5,opacity:0},{scale:.8,opacity:1},{scale:1.1,opacity:.4}],420);
  await delay(320);
  point.style.display='none';
  if(id!==tourId||!button.isConnected)return false;
  button.click();return true;
}
async function tryAction(action) {
  if(panel&&panel!=='permission')clearSheet();
  if(action==='find'||action==='fold')return doAction(action);
  if(action==='demoLine') {
    doAction(action);
    $('.selected').scrollIntoView({block:'center'});
    return;
  }
  if(action==='steerSend'||action==='queueSend') {
    if(!s.draft||!isBusy()||s.pending)jump(2);
    await tap(action==='steerSend'?'steer':'queue');
    return tap('send');
  }
  if((action==='deny'||action==='allow')&&!panel)permission();
  if(action==='models'&&!$('.model'))jump(0);
  if(action==='tool:0'&&!$('.tool'))jump(0);
  await tap(action);
}
function endTour() {
  touring=false;tourId++;
  $('#pointer').style.display='none';
  controls();
}
async function tour() {
  touring=true;controls();reset();
  const id=++tourId;
  const steps=[
    'tool:0','tool:0','review','file:0','line:0:4:5','comment',
    async ()=>{
      for(const word of sample.split(' ')){
        if(tourId!==id)return;
        s.draft+=word+' ';$('#draft').value=s.draft;updateComposer();
        await delay(125);
      }
    },
    'queue','steer','send',3200,'sessions','session:1','allow','sessions',
    'session:0','host','offline','reconnect',1900,'sessions','pair','scan','confirm'
  ];
  for(const step of steps) {
    await delay(typeof step==='number'?step:1450);
    if(tourId!==id)return;
    if(typeof step==='function')await step();
    else if(typeof step==='string')await tap(step,id);
  }
  if(id===tourId){endTour();toast('Tour complete')}
}
document.addEventListener('focusin',event=>{
  if(event.target.id==='draft')compose();
  if(event.target.id==='search'&&!keyboard.firstChild) {
    mountKeyboard(keyboard,event.target);
    screenEl.classList.add('type');
  }
});
document.addEventListener('input',event=>{
  if(event.target.id==='draft'){s.draft=event.target.value;updateComposer()}
  if(event.target.id==='search')filterSessions();
});
document.addEventListener('click',event=>{
  const action=event.target.closest('[data-do]')?.dataset.do;
  if(event.isTrusted&&touring&&action!=='tour')endTour();
  if(action?.startsWith('try:'))return tryAction(action.slice(4));
  if(action)return doAction(action);
  if(event.target===overlay)return dismiss();
  if(event.target.closest('.thread,#list'))closeKeyboard();
});
document.addEventListener('keydown',event=>{
  if($('#notes').open)return;
  if(touring)endTour();
  if(event.key==='Escape'){event.preventDefault();return back()}
  if(event.target.matches('textarea,input')) {
    if(event.key==='Enter'&&!event.shiftKey&&event.target.id==='draft'){event.preventDefault();send()}
    return;
  }
  if(event.key==='ArrowRight')doAction('next');
  if(event.key==='ArrowLeft')doAction('prev');
});

// Preview Android Back only inside the simulated screen. Releasing early cancels.
let drag;
screenEl.addEventListener('pointerdown',e=>{
  if(e.button!==0||!e.isPrimary)return;
  if(touring)endTour();
  const bounds=screenEl.getBoundingClientRect(),scale=bounds.width/screenEl.offsetWidth;
  const x=(e.clientX-bounds.left)/scale;
  const down=!!e.target.closest('.handle');
  if(down)e.preventDefault();
  if(!down&&x>22&&x<screenEl.offsetWidth-22)return;
  drag={x:e.clientX,y:e.clientY,dir:x<100?1:-1,down,scale,node:$('.sheet')||keyboard.firstChild&&keyboard||app};
});
screenEl.addEventListener('pointermove',e=>{
  if(!drag)return;
  const {x,y,dir,scale,node,down}=drag;
  const dx=(e.clientX-x)*dir/scale,dy=(e.clientY-y)/scale;
  const amount=down?dy:dx;
  if(!drag.active&&(amount<5||(!down&&Math.abs(dy)>dx)))return;
  screenEl.setPointerCapture(e.pointerId);
  drag.active=true;
  drag.progress=Math.min(1,Math.max(0,amount/145));
  if(reduced.matches)return;
  node.style.transform=node===app?`translateX(${dir*drag.progress*28}px) scale(${1-drag.progress*.1})`:`translateY(${Math.max(0,amount)}px)`;
});
function release(e) {
  if(!drag)return;
  const {node,active,progress}=drag;
  drag=null;
  if(!active)return;
  const start=node.style.transform;
  node.style.transform='';
  if(e.type==='pointerup'&&progress>.42)back();
  else motion(node,[{transform:start},{transform:'none'}],180);
}
screenEl.addEventListener('pointerup',release);
screenEl.addEventListener('pointercancel',release);
controls();
reset();
