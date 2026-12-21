let haptics=false, undo, touch, suppressTap=false;
function feedback(){
  if(haptics&&navigator.vibrate)navigator.vibrate(12);
}
function switchVersion(version){
  const first=version==='v1',frame=$('#original');
  if(first&&!frame.src)frame.src='v1.html';
  frame.hidden=!first;
  document.body.classList.toggle('legacy',first);
  document.querySelectorAll('.versions button').forEach(b=>b.setAttribute('aria-pressed',b.dataset.do===version));
  for(const selector of ['main','footer','.compact','.controls'])$(selector).inert=first;
  if(first)return;
  const order=version==='v3'?v3Order:v2Order;
  if(order===sceneOrder)return;
  sceneOrder=order;
  $('nav .eyebrow').textContent='Explore '+version.toUpperCase();
  if(order===v3Order)studioChat();
  else chat();
}
function appearance(theme){
  document.body.classList.toggle('dark',theme!=='light');
  document.body.classList.toggle('oled',theme==='oled');
  controls();
}
function displayOptions(){
  const mode=document.body.classList.contains('oled')?'oled':document.body.classList.contains('dark')?'dark':'light';
  sheet('display','Display & feedback',`
    <div class="segment">${['light','dark','oled'].map(t=>`<button class="${t===mode?'on':''}" data-do="appearance:${t}">${t==='oled'?'OLED':t==='dark'?'Dark':'Light'}</button>`).join('')}</div>
    ${item('focus','maximize-2','Phone view','Hide the prototype controls')}
    ${item('haptics','smartphone','Touch feedback',navigator.vibrate?'Short vibrations on supported devices':'Vibration unavailable in this browser',haptics?'On':'Off')}
    ${sceneOrder===v3Order?item('scene:17','history','Interface history'):item('scene:10','hand','Gesture guide')}
    ${item('notes','book-open','Design notes')}`);
}
function restorePending(){
  const pending=s.pending;
  s.draft=[pending.text,s.draft].filter(Boolean).join('\n');
  s.images=[...new Set([...(pending.images||[]),...(s.images||[])])];
  s.queue=pending.queue;s.pending=null;
}
function messageText(i){
  return i?s.history[i-1].user||'':$('.bubble').innerText;
}
function messageMenu(i){
  feedback();
  sheet('message','Message actions',`<p class="tile excerpt">${esc(messageText(i))||'Screenshot'}</p>
    ${item('forkMsg:'+i,'git-fork','Fork & revise','Edit this prompt in a new session')}
    ${item('reuse:'+i,'pencil','Reuse in composer')}${item('quote:'+i,'message-square-quote','Quote in reply')}${item('copy:'+i,'copy','Copy message')}`);
}
async function useMessage(op,i){
  const text=messageText(i);
  clearSheet();
  if(op==='copy'){
    try{await navigator.clipboard.writeText(text);toast('Copied')}
    catch{sheet('copy','Select text to copy',`<p class="tile">${esc(text)}</p>`)}
  }else{
    if(i&&op==='reuse')s.images=[...new Set([...(s.images||[]),...(s.history[i-1].images||[])])];
    insertText(op==='quote'?'> '+text.replaceAll('\n','\n> ')+'\n':text);
  }
}
function rowMenu(i){
  const task=sessions[i];
  sheet('row','Session actions',`<p class="tile excerpt">${esc(task.title)}</p>
    ${item('pin:'+i,task.pinned?'pin-off':'pin',task.pinned?'Unpin':'Pin session')}
    ${item('archive:'+i,task.archived?'archive-restore':'archive',task.archived?'Restore':'Archive','Only changes this list. Runs keep going.')}`);
}
function changeRow(op,i){
  const task=sessions[i];
  if(!task)return;
  undo={task,pinned:task.pinned,archived:task.archived};
  if(op==='pin'){task.pinned=!task.pinned;task.archived=false}
  else{task.archived=!task.archived;task.pinned=false}
  clearSheet();filterSessions();feedback();
  const row=$(`[data-session="${i}"]`);
  if(row)motion(row,[{opacity:0,translate:'0 -10px'},{opacity:1,translate:'0 0'}]);
  toast(op==='pin'?task.pinned?'Pinned':'Unpinned':task.archived?'Archived':'Restored');
  $('#toast').insertAdjacentHTML('beforeend','<button data-do="undoRow">Undo</button>');
  clearTimeout(toastTimer);
  toastTimer=setTimeout(()=>$('#toast').replaceChildren(),5500);
}
function undoRow(){
  if(!undo)return;
  Object.assign(undo.task,{pinned:undo.pinned,archived:undo.archived});
  undo=null;if(page==='sessions')filterSessions();toast('Undone');
}
function stepFile(direction){
  const index=expanded.size===1?[...expanded][0]+direction:direction>0?0:changes.length-1;
  if(index<0||index>=changes.length)return;
  expanded=new Set([index]);selected=null;renderFiles();
  const el=$(`[data-do="file:${index}"]`);
  $('.review .scroll').scrollTop=el.offsetTop-$('#diff').offsetTop;
  motion($('#diff'),[{translate:`${direction*60}px 0`,opacity:.4},{translate:'0 0',opacity:1}]);
  feedback();
}
function runDetails(){
  sheet('run','Run details',`<div class="row">${wave} ${s.main?'Running tests':'Working'} · ${elapsed()}</div>
    ${s.main?`<pre>$ npm test\n18 passed · 6 running</pre>${item('expandTools','list-collapse',$('.detail')?'Collapse tool output':'Expand all tool output')}`:''}
    ${item('context','chart-pie','Context & usage')}${item('stop','circle-stop','Stop run')}`);
}
function toggleTools(){
  const close=!!$('.detail');
  document.querySelectorAll('.tool').forEach((el,i)=>{
    if((el.getAttribute('aria-expanded')==='true')===close)expandTool(i);
  });
}
const demos=[
  ['hold','hand','Hold a prompt','Copy, quote, or fork a message'],
  ['pull','maximize-2','Pull the composer up','Open the full editor'],
  ['pin','pin','Swipe right on a session','Pin a task for quick access'],
  ['archive','archive','Swipe left on a session','Archive with Undo'],
  ['diff','file-diff','Swipe across a patch','Move to the adjacent file'],
  ['double','pointer','Double-tap the run status','Expand all tool output'],
  ['back','arrow-left','Swipe inward from an edge','Go back without losing a draft']
];
function gestureGuide(){
  pageView('gestures',10,`<div class="bar">${btn('chat','arrow-left','Back to chat')}<h2>Gesture guide</h2></div>
    <div class="pad scroll"><p class="muted">Tap a gesture to play a demonstration. Each action is also available from a button or menu.</p>
    ${demos.map(([id,ic,title,sub])=>item('demo:'+id,ic,title,sub,icon('circle-play',21))).join('')}</div>`);
}
async function demoGesture(id){
  if(id==='slash'){jump(0);return insertText('/')}
  if(id==='fork')return forkMessage(0);
  const table={
    hold:[0,'.bubble',0,0],pull:[2,'.grip',0,-160],pin:[1,'[data-session="0"] .swipe-row',110,0],
    archive:[1,'[data-session="2"] .swipe-row',-110,0],diff:[3,'#diff',-125,0],
    double:[0,'.working',0,0],back:[3,'.review',105,0]
  };
  const [i,selector,dx,dy]=table[id];
  if(id==='pull'&&page==='chat')compose();
  else if(id==='hold'&&$('.bubble')&&!panel)closeKeyboard();
  else if(id==='diff'||id==='back'){if(!s.main)jump(3);else review(0)}
  else if(id==='pin'||id==='archive')openSessions();
  else jump(i);
  const target=$(selector);
  target.scrollIntoView({block:'nearest'});
  await delay(360);
  if(!target.isConnected)return;
  const box=target.getBoundingClientRect(), frame=screenEl.getBoundingClientRect(), scale=frame.width/screenEl.offsetWidth;
  const x=id==='back'?9:(box.left-frame.left+box.width*.5)/scale;
  const y=Math.min(460,(box.top-frame.top+box.height*.5)/scale);
  const point=$('#pointer');
  point.style.cssText=`display:block;left:${x}px;top:${dy||id==='double'?(box.top-frame.top+box.height*.5)/scale:y}px`;
  if(dx||dy)motion(point,[{translate:'0 0'},{translate:`${dx}px ${dy}px`}],650);
  else motion(point,id==='double'?[{scale:1},{scale:.65},{scale:1},{scale:.65},{scale:1}]:[{scale:1.3},{scale:.7}],650);
  if(dx)motion(target,[{translate:'0 0'},{translate:`${dx*.62}px 0`}],650);
  await delay(640);
  point.style.display='none';
  if(!target.isConnected||panel)return;
  if(id==='hold')messageMenu(Number(target.dataset.message));
  if(id==='pull')toggleEditor(true);
  if(id==='pin')changeRow('pin',0);
  if(id==='archive')changeRow('archive',2);
  if(id==='diff')stepFile(1);
  if(id==='double')toggleTools();
  if(id==='back')back();
}
// Keep the outer 22dp on both sides for Android Back.
document.addEventListener('click',e=>{
  if(suppressTap&&e.isTrusted&&e.detail){
    e.preventDefault();e.stopImmediatePropagation();suppressTap=false;
  }
},true);
document.addEventListener('pointerdown',e=>{
  suppressTap=false;
  if(!e.isPrimary||e.button!==0||panel||drag)return;
  const node=e.target.closest('.prompt-row .bubble,.swipe-row,#diff,.grip,.quotable');
  if(!node)return;
  touch={node,x:e.clientX,y:e.clientY,scale:screenEl.getBoundingClientRect().width/screenEl.offsetWidth};
  if(node.matches('.bubble')){
    touch.timer=setTimeout(()=>{
      if(node.isConnected){suppressTap=true;messageMenu(+node.dataset.message)}
      touch=null;
    },480);
  }
});
document.addEventListener('pointermove',e=>{
  if(!touch)return;
  const {node,x,y,scale}=touch,dx=(e.clientX-x)/scale,dy=(e.clientY-y)/scale;
  if(Math.hypot(dx,dy)<8&&!touch.active)return;
  clearTimeout(touch.timer);
  const vertical=node.matches('.grip');
  if(node.matches('.bubble')||!touch.active&&vertical!==(Math.abs(dy)>Math.abs(dx))){touch=null;return}
  touch.active=true;touch.d=vertical?dy:dx;
  screenEl.setPointerCapture(e.pointerId);
  if(reduced.matches)return;
  const el=vertical?$('.composer'):node;
  el.style.translate=vertical?`0 ${dy*.55}px`:`${Math.max(-105,Math.min(105,dx*.8))}px 0`;
});
function endTouch(e){
  if(!touch)return;
  const {node,d,active,timer}=touch;
  touch=null;clearTimeout(timer);
  if(!active||!node.isConnected)return;
  suppressTap=true;
  const vertical=node.matches('.grip'),el=vertical?$('.composer'):node;
  const start=el.style.translate;
  el.style.translate='';
  if(e.type==='pointercancel'||Math.abs(d)<58){
    if(start)motion(el,[{translate:start},{translate:'0 0'}],160);
  }else if(vertical)toggleEditor(d<0);
  else if(node.matches('.quotable')){if(d>0)studioAction('quote')}
  else if(node.id==='diff')stepFile(d<0?1:-1);
  else changeRow(d>0?'pin':'archive',+node.parentElement.dataset.session);
}
document.addEventListener('pointerup',endTouch);
document.addEventListener('pointercancel',endTouch);
