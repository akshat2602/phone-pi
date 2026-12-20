const mediaWords = 'In dark mode, make the chart labels brighter and soften the grid lines.'.split(' ');
const mediaNames = ['Dark mode','Light mode'];

function mediaVoice() {
  const bars = Array.from({length:51},(_,i)=>{
    const envelope = Math.sin(Math.PI*i/50)**.7;
    const height = 5+envelope*(13+43*Math.sin(i*.47)**2+14*Math.cos(i*1.73)**2);
    return `<i style="height:${Math.round(height)}px;animation-delay:-${i*93}ms"></i>`;
  }).join('');
  sheet('voice','Dictate a message',`<div class="media-voice">
    <div class="media-status"><span role="status">Listening</span><time>0:00</time></div>
    <div class="media-wave" aria-hidden="true">${bars}</div>
    <p class="media-transcript"></p>
    <div class="meta">Simulation · No microphone access</div>
    <div class="row"><button class="secondary wide" data-do="media:cancel">Cancel</button>
      <button class="secondary wide" data-do="media:retry">${icon('rotate-ccw',17)}Retry</button>
      <button class="solid wide" data-do="media:finish">Finish</button></div></div>`);
  const voice=$('.media-voice');
  let count=0;
  function tick() {
    if(!voice.isConnected)return;
    voice.querySelector('time').textContent='0:'+String(Math.floor(count*.4)).padStart(2,'0');
    voice.querySelector('p').textContent=mediaWords.slice(0,++count).join(' ');
    if(count<mediaWords.length)return setTimeout(tick,400);
    voice.classList.add('media-ready');
    voice.querySelector('.media-status span').textContent='Transcript ready';
  }
  tick();
}

function mediaShot(i) {
  const trend='M31 202L54 193L77 199L100 174L123 189L146 183L169 190L192 169L215 176L238 163L261 171L289 154';
  return `<svg class="media-shot ${i?'media-light':''}" viewBox="0 0 320 308" role="img" aria-label="Orbit dashboard in ${mediaNames[i].toLowerCase()}" fill="currentColor">
    <ellipse cx="32" cy="28" rx="16" ry="8" transform="rotate(-38 32 28)" stroke="var(--chart)" stroke-width="4" fill="none"/>
    <circle cx="32" cy="28" r="5" fill="var(--chart)"/>
    <g font-size="17" font-weight="660"><text x="56" y="34">Orbit</text><text x="18" y="78">Overview</text></g>
    <circle cx="288" cy="28" r="14" fill="#f1b99d"/><text x="288" y="32" font-size="11" font-weight="650" text-anchor="middle" fill="#532f25">AJ</text>
    <path d="M0 54H320" stroke="currentColor" opacity=".12"/>
    <g fill="var(--card)"><rect x="16" y="94" width="288" height="134" rx="13"/><rect x="16" y="240" width="138" height="52" rx="12"/><rect x="166" y="240" width="138" height="52" rx="12"/></g>
    <g font-size="11" opacity=".75"><text x="236" y="77">Last 7 days</text><text x="31" y="116">Total visits</text>
      <text x="31" y="260">Visitors</text><text x="181" y="260">Bounce rate</text></g>
    <text x="31" y="143" font-size="23" font-weight="650">24,805</text>
    <text x="289" y="141" font-weight="600" text-anchor="end" font-size="13" fill="var(--chart)">+18.2%</text>
    <path d="M31 158H289 M31 185H289 M31 212H289" fill="none" stroke="currentColor" opacity=".15" stroke-dasharray="3 3"/>
    <path d="${trend}V212H31Z" fill="var(--chart)" opacity=".13"/>
    <path d="${trend}" fill="none" stroke="var(--chart)" stroke-width="3.5" stroke-linejoin="round"/>
    <circle cx="289" cy="154" r="4.5" fill="var(--chart)"/>
    <g font-size="16" font-weight="620"><text x="31" y="281">9,412</text><text x="181" y="281">32%</text></g>
    <path d="M103 280v-10m10 10v-20m10 20v-14m10 14v-26" stroke="#a890f2" stroke-width="6"/>
    <circle cx="275" cy="267" r="13" fill="none" stroke="var(--chart)" stroke-width="6" stroke-dasharray="57 25"/>
  </svg>`;
}

function mediaPreview(i) {
  return `<button class="media-preview" data-do="media:view:${i}" aria-label="View ${mediaNames[i]} screenshot">${mediaShot(i)}</button>`;
}
function sentImages(images) {
  return images?.length?`<span class="media-sent">${images.map(mediaPreview).join('')}</span>`:'';
}
function renderAttachments() {
  const el=$('#attachments'), images=s.images||[];
  if(!el||el.dataset.images===images.join())return;
  el.dataset.images=images.join();
  el.innerHTML=images.length?`<div class="media-chips">${images.map(i=>`<div>${mediaPreview(i)}
    <button class="media-remove" data-do="media:remove:${i}" aria-label="Remove ${mediaNames[i]} screenshot">${icon('x',20)}</button></div>`).join('')}</div>`:'';
}
function mediaSelection() {
  return Array.from(document.querySelectorAll('.media-grid [aria-pressed=true]'),button=>Number(button.value));
}
function mediaCount() {
  const count=mediaSelection().length, attach=$('.media-attach');
  attach.disabled=!count&&!s.images?.length;
  attach.textContent=s.images?.length?'Update attachments':count?`Attach ${count} image${count===1?'':'s'}`:'Attach images';
}
function mediaAction(action) {
  const [,op,id]=action.split(':'), i=Number(id);
  switch(op) {
    case 'voice':case 'retry':return mediaVoice();
    case 'finish':
      s.draft+=(s.draft&&!/\s$/.test(s.draft)?' ':'')+mediaWords.join(' ');
      $('#draft').value=s.draft;
      break;
    case 'images':
      sheet('images','Attach images',`<p class="muted">Sample screenshots · Nothing is uploaded</p>
        <div class="media-grid">${mediaNames.map((name,j)=>`<button data-do="media:toggle:${j}" value="${j}" aria-pressed="${!!s.images?.includes(j)}">
          ${mediaShot(j)}<span>${name}${icon('check',18)}</span></button>`).join('')}</div>
        <button class="wide solid media-attach" data-do="media:attach"></button>`);
      return mediaCount();
    case 'toggle': {
      const choice=$(`[data-do="media:toggle:${i}"]`);
      choice.ariaPressed=choice.ariaPressed!=='true';
      return mediaCount();
    }
    case 'attach':s.images=mediaSelection();break;
    case 'remove':
      s.images=s.images.filter(n=>n!==i);
      if(keyboard.firstChild)$('#draft').focus({preventScroll:true});
      break;
    case 'view':return sheet('image',mediaNames[i]+' screenshot',mediaShot(i));
    case 'cancel':break;
    default:return;
  }
  clearSheet();
  updateComposer();
  compose();
}
