function treeIntro() {
  if(s.tree?.hideIntro)return {};
  return s.main?{
    prompt:'Add a dark mode toggle to the dashboard and remember my preference.',
    answer:'I’ll add a theme toggle to the header and save your preference in local storage.'
  }:s;
}

// Chat appends turns; keep each message linked to its predecessor across branch changes.
function sessionTree() {
  const t=s.tree??={nodes:[],tip:null,count:0};
  function append(parent,turn) {
    for(const key of ['user','reply'])if(turn[key]||key==='user'&&turn.images?.length) {
      parent={parent,turn,key,id:t.nodes.length};
      t.nodes.push(parent);
    }
    return parent;
  }
  if(!t.nodes.length) {
    const {prompt,answer}=treeIntro();
    if(prompt)t.intro=t.tip=append(null,{user:prompt,reply:answer});
    if(s.main) {
      append(t.tip,{user:'Move the switch into the account menu instead.',reply:'I’ll group it with the other appearance settings.'});
      if(!s.history.length)append(t.tip,{user:'Can I use it without a mouse?',reply:'Yes. Tab focuses the switch, and Space toggles the theme.'});
    }
  }
  for(const turn of s.history.slice(t.count)) t.tip=append(t.tip,turn);
  t.count=s.history.length;
  return t;
}
function treePath(node) {
  const path=[];
  for(;node;node=node.parent)path.push(node);
  return path.reverse();
}
function treeText({turn,key}) {
  const count=key==='user'&&turn.images?.length;
  return (count?`${count} screenshot${count>1?'s':''}${turn.user?' · ':''}`:'')+esc(turn[key]||'');
}
function treeRows() {
  const {tip,nodes}=sessionTree();
  if(!nodes.length)return `<div class="welcome">${icon('list-tree',36)}<h2>No messages yet</h2>
    <p class="muted">Send a message to start this tree.</p></div>`;
  const path=new Set(treePath(tip)), children=new Map();
  for(const node of nodes) {
    if(!children.has(node.parent))children.set(node.parent,[]);
    const group=children.get(node.parent);
    if(path.has(node))group.push(node);else group.unshift(node);
  }
  const start=!tip||children.get(null).length>1;
  function draw(node) {
    const group=children.get(node)||[], current=node===tip;
    const row=!node&&!start?'':`<button data-do="${node?`tree:preview:${node.id}`:'chat'}"
      class="tree-row ${!node?.parent&&(!node||!start)?'root':''} ${!group.length?'leaf':''}"
      ${current?'aria-current="true"':''}>
      <span class="tree-dot"></span>
      <span class="tree-copy grow">
        <span class="tree-role">${!node?'Start of session':node.key==='user'?'You':mark+'Pi'}${current?'<span>Current</span>':''}</span>
        ${node?`<span class="tree-text">${treeText(node)}</span>`:''}
      </span>${icon('chevron-right',17)}</button>`;
    const branches=group.map((child,i)=>i===group.length-1?draw(child):`<div class="tree-branch">${draw(child)}</div>`).join('');
    return row+(current?`<div class="tree-rest">${branches}</div>`:branches);
  }
  return draw(null);
}
function openTree() {
  pageView('tree',7,`<div class="bar">${btn('chat','arrow-left','Back to conversation')}
    <div class="heading grow"><strong>Session tree</strong><small>${esc(s.title)}</small></div></div>
    <div class="scroll">${treeRows()}</div>`);
  $('.tree [aria-current]')?.scrollIntoView({block:'nearest'});
}
function refreshTree() {
  $('.tree .scroll').innerHTML=treeRows();
  if(panel.startsWith('tree:preview:'))treeAction(panel);
}
function forkMessage(index) {
  if(offline)return toast('Reconnect to fork this message');
  const t=sessionTree(), turn=index===0&&!t.hideIntro?t.intro?.turn:s.history[index-1];
  const node=t.nodes.find(n=>n.turn===turn&&n.key==='user');
  if(node)treeAction('tree:fork:'+node.id);
}
function treeAction(action) {
  const [,op,id]=action.split(':'), t=sessionTree(), node=t.nodes[id];
  if(!node)return;
  const {turn,key}=node, user=key==='user', here=!user&&node===t.tip;
  const blocked=offline?'Reconnect to change branches.':
    isBusy()||s.pending?'Wait for the run to finish before branching.':
    s.mode==='waiting'?'Answer the permission request first.':
    user&&(s.draft||s.images?.length)?'Send or clear your existing draft first.':'';
  if(op==='preview') {
    const option=(name,ic,title,subtitle,reason)=>`<button class="item" data-do="tree:${name}:${id}" ${reason?'disabled':''}>
      ${icon(ic,21)}<span class="grow">${title}<small>${reason||subtitle}</small></span></button>`;
    sheet(action,user?'Your message':'Pi’s reply',`<div class="tile tree-message">${treeText(node)}</div>
      ${here?item('chat','messages-square','Return to chat','This is the current message.'):
        option('continue','git-branch','Continue from here',user?'Edit this draft on a new branch in this session.':'Start a branch after this reply in this session.',blocked)}
      ${user?option('fork','git-fork','Fork into new session','Copy earlier messages and edit this one as a draft.',offline?'Reconnect to fork this message.':''):''}
      <p class="muted tree-note">Other branches and files stay unchanged.</p>`);
    return;
  }
  const tip=user?node.parent:node, path=treePath(tip);
  const turns=path.filter(n=>n.key==='reply'||!n.turn.reply).map(n=>n.turn);
  if(op==='fork'&&user&&!offline) {
    s={title:`Fork · ${s.title}`,host:s.host,repo:s.repo,age:'Now',mode:'idle',
      draft:turn.user||'',images:turn.images?.slice(),history:structuredClone(turns)};
    sessions.unshift(s);
    host=s.host;
    chat();compose();toast('New session · Draft not sent');
  } else if(op==='continue'&&!blocked) {
    t.tip=tip;
    t.hideIntro=!path.includes(t.intro);
    s.history=t.hideIntro?turns:turns.slice(1);
    t.count=s.history.length;
    if(user){s.draft=turn.user||'';s.images=turn.images?.slice()}
    s.mode='idle';
    chat(true);compose();toast('Previous branch kept in this session');
  }
}
