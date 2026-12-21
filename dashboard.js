// Sample durations in seconds, oldest build first.
const dashRuns = [[108,48],[96,39],[112,44],[83,36],[89,50],[73,38],[88,41],
  [99,43],[82,30],[89,39],[70,33],[76,25],[104,46],[78,32]];
const dashTime = t => t<60 ? `${t}s` : `${Math.floor(t/60)}m ${t%60}s`;

function showDashboard() {
  const s=studio.release;
  pageView('dashboard',16,`<div class="bar">${btn('chat','arrow-left','Back to conversation')}
    <div class="heading grow"><h2>orbit-web</h2><small>${icon('git-branch',14)}feat/dark-mode</small></div>
    <span class="meta">${mark}Created by Pi</span></div>
    <div class="scroll pad">
      <h2 class="page-title">Release dashboard</h2>
      <div class="row"><h3 class="grow">Run times</h3>
        <div class="segment" role="group" aria-label="Build history">
          <button data-do="dash:7">7 builds</button><button data-do="dash:14">14 builds</button>
        </div>
      </div>
      <div id="dashMetrics" class="row" role="status"></div>
      <div id="dashPlot" role="group" aria-label="Select a build to inspect its run times"></div>
      <div class="row dash-latest"><h3 class="grow">Latest run <span class="mono sub">#128</span></h3>
        <button class="secondary" data-do="dash:rerun">${icon('refresh-cw',16)}Rerun tests</button>
      </div>
      <div id="dashChecks" role="status"></div>
    </div>
    <div class="foot">
      <button class="wide solid" data-do="dash:deploy">
        ${s.deploying?`<span class="spin">${icon('loader-circle')}</span>Deploying…`:s.deployed?
          icon('circle-check')+'Deployed to staging':icon('arrow-up-from-line')+'Deploy to staging'}
      </button>
      <p class="meta">${s.deployed?'Staging preview is ready.':s.deploying?'Preparing the preview…':
        icon('shield-check',16)+'Review the command before it runs.'}</p>
    </div>`);
  dashPlot(s.dashRange||7);
  dashChecks();
}

function dashPlot(count) {
  const s=studio.release;
  s.dashRange=count;
  for(const button of document.querySelectorAll('.dashboard .segment button')) {
    const on=button.dataset.do===`dash:${count}`;
    button.classList.toggle('on',on);
    button.setAttribute('aria-pressed',on);
  }
  const runs=dashRuns.slice(-count), step=312/(count-1);
  const x=i=>44+i*step, y=t=>146-t*1.1, build=i=>129-count+i;
  function series(k,color) {
    let d=`M${x(0)} ${y(runs[0][k])}`;
    for(let i=1;i<count;i++) {
      const mid=x(i)-step/2;
      d+=` C${mid} ${y(runs[i-1][k])} ${mid} ${y(runs[i][k])} ${x(i)} ${y(runs[i][k])}`;
    }
    return `<g color="var(--${color})">
      <linearGradient id="dashFill${k}" x2="0" y2="1"><stop stop-color="currentColor" stop-opacity=".2"/>
        <stop offset="1" stop-color="currentColor" stop-opacity="0"/></linearGradient>
      <path d="${d} V146 H${x(0)}Z" fill="url(#dashFill${k})"/>
      <path class="dash-line" d="${d}" pathLength="1" stroke="currentColor" fill="none" stroke-width="2.6"/>
      ${runs.map((run,i)=>`<circle cx="${x(i)}" cy="${y(run[k])}" r="3" fill="currentColor"/>`).join('')}</g>`;
  }
  $('#dashPlot').innerHTML=`<svg viewBox="0 0 372 180" aria-hidden="true">
    ${[0,30,60,90,120].map(t=>`<path d="M40 ${y(t)}H364" stroke="var(--line)" stroke-dasharray="${t?'3 4':'none'}"/>
      <text x="0" y="${y(t)+4}">${t}s</text>`).join('')}
    ${(count===7?[0,2,4,6]:[0,4,9,13]).map(i=>`<text x="${x(i)}" y="170" text-anchor="middle">#${build(i)}</text>`).join('')}
    ${series(0,'green')}${series(1,'ink')}
    ${runs.map(([b,t],i)=>`<g class="dash-point" transform="translate(${x(i)} 0)">
      <path d="M0 10V146" stroke="var(--sub)" stroke-dasharray="3 3"/>
      <circle cy="${y(b)}" r="6" fill="var(--green)"/><circle cy="${y(t)}" r="6" fill="var(--ink)"/></g>`).join('')}
    </svg>
    ${runs.map(([b,t],i)=>`<button data-do="dash:point:${build(i)}" style="left:${x(i)/372*100}%;width:${step/372*100}%"
      aria-label="Run ${build(i)}, build ${dashTime(b)}, tests ${dashTime(t)}"></button>`).join('')}`;
  dashSelect(128);
}

function dashSelect(id) {
  const s=studio.release;
  if(!Number.isInteger(id)||id<129-s.dashRange||id>128)return;
  const [b,t]=dashRuns[id-115];
  $('#dashMetrics').innerHTML=`<div class="grow"><span class="meta"><i class="status"></i>Build</span>${dashTime(b)}</div>
    <div class="grow"><span class="meta"><i class="status"></i>Tests</span>${dashTime(t)}</div>
    <div><span class="mono">#${id}</span><span class="meta">Tap a point</span></div>`;
  const points=document.querySelectorAll('.dash-point');
  document.querySelectorAll('#dashPlot button').forEach((button,i)=>{
    const active=button.dataset.do===`dash:point:${id}`;
    button.setAttribute('aria-pressed',active);
    points[i].classList.toggle('on',active);
  });
}

function dashChecks() {
  const s=studio.release;
  const running=s.dashTesting;
  $('[data-do="dash:rerun"]').disabled=running||s.deploying;
  $('[data-do="dash:deploy"]').disabled=running||s.deploying||s.deployed;
  $('#dashChecks').innerHTML=[
    ['Lint','No warnings','4s'],['Tests',running?'Running…':s.dashRetested?'24 passed again':'24 passed','32s'],
    ['Build','Ready','1m 18s']
  ].map(([name,result,time],i)=>`<div class="row">
    <span class="hot ${running&&i===1?'spin':''}">${icon(running&&i===1?'loader-circle':'circle-check')}</span>
    ${name}<span class="muted grow">${result}</span><span class="mono sub">${running&&i===1?'':time}</span></div>`).join('');
}

function dashAction(action) {
  const s=studio.release;
  if(page!=='dashboard'||panel)return;
  const [,op,id]=action.split(':');
  if(op==='7'||op==='14')return dashPlot(Number(op));
  if(op==='point')return dashSelect(Number(id));
  if(s.dashTesting||s.deploying)return;
  if(op==='deploy'&&!s.deployed)return requestDeployment();
  if(op!=='rerun')return;
  s.dashTesting=true;
  dashChecks();
  setTimeout(()=>{
    s.dashTesting=false;
    s.dashRetested=true;
    if(s===studio.release&&page==='dashboard')dashChecks();
  },2200);
}
