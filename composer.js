const resources = [
  ['Skills','accessibility','Audit contrast, focus order, and touch targets.','scan-eye'],
  ['Skills','test-first','Write a failing regression test before fixing the bug.','file-code-2'],
  ['Skills','design-review','Check a UI change against the design system.','layers'],
  ['Templates','review','Review the working changes. Flag regressions and missing tests.','file-diff'],
  ['Templates','handoff','Summarize what changed, remaining risks, and next steps.','notebook-pen'],
  ['Extensions','shell-guard','Check the rules for publishing changes.','shield-check'],
  ['Extensions','test-status','Show a live test summary in the conversation.','activity'],
  ['Commands','tree','Explore branches and fork a session.','list-tree','tree'],
  ['Commands','session','Inspect context, usage, and cost.','chart-pie','context'],
  ['Commands','compact','Summarize older context.','layers','context'],
  ['Commands','model','Choose a model and thinking level.','sliders-horizontal','models'],
];
const resourceName=([type,name])=>`/${type==='Skills'?'skill:':''}${name}`;
const resourceGroups=['Skills','Templates','Extensions','Commands'];
function library(group=0) {
  pageView('library',9,`<div class="bar">${btn('chat','arrow-left','Back to chat')}<h2>Skills & commands</h2></div>
    <div class="scroll pad">
      <div class="meta">${icon('folder-git-2',16)} ${host} / ${s.repo}</div>
      <h2 class="page-title">Available to Pi</h2>
      <div class="categories">${resourceGroups.map((name,i)=>`<button aria-pressed="${i===group}" data-do="library:${i}">${name}</button>`).join('')}</div>
      <p class="muted">${['Select a skill to add it to your prompt. Pi loads its instructions when you send.','Start with a reusable prompt. You can edit the expanded text before sending.','These extensions run on the host. Open one to see its controls.','These commands open controls for the current session.'][group]}</p>
      ${resources.map(([type,name,desc,ic],i)=>type===resourceGroups[group]?item('resource:'+i,ic,resourceName(resources[i]),desc,icon('chevron-right',16)):'').join('')}
      <p class="meta">${icon('info',15)} Type / in the composer to search everything.</p>
    </div>`);
}
function resourceInfo(i) {
  const entry=resources[i], [type,name,desc,ic,cmd]=entry;
  if(cmd) {
    if(page!=='chat')chat(true);
    return doAction(cmd);
  }
  let action;
  if(type==='Extensions'){
    action=name==='shell-guard'?`<div class="tile">Confirmation required<pre>git push · git reset --hard</pre></div><button class="wide solid" data-do="scene:4">Preview permission request</button>`:
      `<div class="tile">${icon('activity')} 18 of 24 tests passed · 6 running</div><button class="wide solid" data-do="widget">${s.widget?'Hide':'Show'} test widget</button>`;
  } else {
    action=`<div class="tile mono">${type==='Skills'?`.pi/skills/${name}/SKILL.md`:`.pi/prompts/${name}.md`}</div><button data-do="use:${i}" class="wide solid">${icon('plus')}${type==='Skills'?'Add to prompt':'Insert template'}</button>`;
  }
  sheet('resource',resourceName(entry),`<div class="large-icon">${icon(ic,32)}</div><p>${desc}</p>${action}`);
}
function draftControls() {
  return `<div class="editor-bar"><button data-do="collapse">${icon('chevron-down')} Collapse</button><strong>Draft</strong><button data-do="hideKeys">Done</button></div>
    <div id="predictions"></div>
    <div class="composer">
      <button class="grip" data-do="grip" aria-label="Toggle full editor"></button>
      <div id="attachments"></div>
      <div class="entry"><textarea id="draft" aria-label="Message Pi" rows="1" inputmode="none" placeholder="${offline?'Draft a message…':isBusy()?'Steer Pi or queue a follow-up…':'Message Pi…'}">${esc(s.draft)}</textarea>
        ${btn('expand','maximize-2','Expand composer')}</div>
      <div class="shortcuts-row">
        <button data-do="mention">${icon('at-sign',17)} File</button><button data-do="slash">${icon('slash',15)} Command</button>
        <button data-do="media:images">${icon('image',17)} Image</button>
      </div>
      <div class="row">${btn('add','plus','Add context')}
        <button class="model" data-do="models">${modelLabel()}</button>
        <span class="grow"></span>${btn('media:voice','mic','Dictate a message')}<div id="action"></div>
      </div>
    </div>`;
}
function modelLabel(){
  return `${models[model].replace('Claude ','')}${icon('chevron-down',15)}`;
}
function addMenu() {
  sheet('add','Add to prompt',`${item('mention','at-sign','Files & folders','Insert a path from '+s.repo)}
    ${item('media:images','image-plus','Screenshots','Attach an example image')}
    ${item('library','blocks','Skills & commands','Browse installed tools and templates')}
    ${item('suggest','message-square-plus','Suggested prompt',suggestion())}`);
}
function toggleEditor(expand){
  const view=$('.view.chat'), el=$('#draft');
  if(!view)return;
  const start=el.getBoundingClientRect().top;
  const [a,b]=[el.selectionStart,el.selectionEnd];
  view.classList.toggle('writing',expand);
  if(expand||keyboard.firstChild)el.focus({preventScroll:true});
  updateComposer();
  el.setSelectionRange(a,b);
  const dy=(start-el.getBoundingClientRect().top)/(screenEl.getBoundingClientRect().width/screenEl.offsetWidth);
  motion($('.composer'),[{translate:`0 ${dy}px`},{translate:'0 0'}],290);
}
function insertText(text,start,end) {
  if(page!=='chat')chat(true);
  clearSheet();
  const el=$('#draft');
  start??=el.selectionStart;end??=el.selectionEnd;
  const gap=start&&!/\s$/.test(el.value.slice(0,start))?' ':'';
  el.setRangeText(gap+text,start,end,'end');
  s.draft=el.value;
  const cursor=el.selectionEnd;
  compose();el.focus({preventScroll:true});el.setSelectionRange(cursor,cursor);
  updateComposer();
}
let matches=[], trigger;
function suggestions(){
  const el=$('#draft'),box=$('#predictions');
  if(!el)return;
  box.replaceChildren();
  matches=[];trigger=null;
  if(!keyboard.firstChild||el.selectionStart!==el.selectionEnd)return;
  const hit=/(?:^|\s)([@/])([^\s]*)$/.exec(el.value.slice(0,el.selectionStart));
  if(!hit)return;
  const files=hit[1]==='@',query=hit[2].toLowerCase();
  trigger={start:el.selectionStart-query.length-1,end:el.selectionStart,files};
  const paths=s.repo==='orbit-web'?[...changes.map(f=>f.path),'src/App.tsx','src/components/','src/hooks/','src/styles/','src/','package.json','README.md']:['src/','README.md','AGENTS.md','package.json','tests/'];
  const pool=files?paths.map(path=>[path.endsWith('/')?'folder':'file-code-2',path,-1]):resources.map((r,i)=>[r[3],resourceName(r),i]);
  matches=pool.filter(([,label])=>label.toLowerCase().includes(query))
    .sort((a,b)=>Number(b[1].toLowerCase()===hit[1]+query)-Number(a[1].toLowerCase()===hit[1]+query));
  box.innerHTML=`<div class="pred-head"><strong>${files?'Insert path':'Commands'}</strong><span>${matches.length} matches</span><button data-do="closePred" aria-label="Cancel completion">${icon('x',16)}</button></div><div class="pred-list scroll">${matches.map(([ic,label,id],j)=>`<button data-do="choose:${j}">${icon(ic,18)}<code class="grow">${esc(label)}</code>${files?icon('corner-down-left',15):`<small>${resources[id][0]}</small>`}</button>`).join('')||'<div class="muted">No matches. Keep typing or dismiss.</div>'}</div>`;
}
function choose(j){
  const hit=trigger,result=matches[j];
  if(!hit||!result)return;
  const [,label,id]=result;
  if(hit.files)return insertText(`${label} `,hit.start,hit.end);
  const [type,,desc]=resources[id];
  if(type==='Skills'||type==='Templates')return insertText(`${type==='Skills'?label:desc} `,hit.start,hit.end);
  const el=$('#draft');
  el.setRangeText('',hit.start,hit.end,'end');s.draft=el.value;
  updateComposer();resourceInfo(id);
}
document.addEventListener('selectionchange',()=>{
  const el=$('#draft');
  if(trigger&&el&&document.activeElement===el&&(trigger.end!==el.selectionStart||trigger.end!==el.selectionEnd))suggestions();
});
function composeAction(action,n){
  switch(action.split(':')[0]){
    case 'grip':return toggleEditor(!$('.writing'));
    case 'expand':return toggleEditor(true);
    case 'collapse':return toggleEditor(false);
    case 'hideKeys':closeKeyboard();if($('.writing'))toggleEditor(false);return;
    case 'add':return addMenu();
    case 'suggest':return insertText(suggestion());
    case 'mention':return insertText('@');
    case 'slash':return insertText('/');
    case 'choose':return choose(n);
    case 'closePred':matches=[];trigger=null;$('#predictions').replaceChildren();$('#draft').focus({preventScroll:true});return;
    case 'library':return library(n||0);
    case 'resource':return resourceInfo(n);
    case 'use':return insertText((resources[n][0]==='Skills'?resourceName(resources[n]):resources[n][2])+' ');
    case 'widget':s.widget=!s.widget;chat(true);bottom();return;
  }
}
