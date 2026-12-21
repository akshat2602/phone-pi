// NODE_PATH=/tmp/opencode/pi-design/node_modules node qa/reference.cjs [base|nested|motion|images]
const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const fs = require('node:fs/promises');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const { chromium } = require('playwright');

const output = '/tmp/opencode/refs';
const scenes = {
  v1: [[0, 'live'], [1, 'sessions'], [2, 'steer-queue'], [3, 'review'], [4, 'permissions'], [5, 'offline'], [6, 'pair']],
  v2: [[0, 'live'], [2, 'composer'], [11, 'voice-images'], [9, 'skills'], [7, 'tree'], [8, 'context'], [1, 'sessions'], [3, 'review'], [10, 'gestures']],
};
const themes = { v1: ['light', 'dark'], v2: ['light', 'dark', 'oled'] };
const action = name => `[data-do="${name}"]`;
const act = (page, name) => page.locator(action(name)).click();
const named = (page, name) => page.locator(`#screen :is(.sheet, #app:not([inert]), #toast) ${action(name)}:visible`).first();
const click = (page, selector) => page.locator(selector).click();
const text = (selector, value) => async page => {
  assert.match(await page.locator(selector).innerText(), value);
};
const draft = value => async page => assert.match(await page.locator('#draft').inputValue(), value);
const fill = (selector, value) => async page => {
  await click(page, selector);
  await page.locator(selector).fill(value);
};
const esc = page => page.keyboard.press('Escape');
const has = selector => page => page.locator(selector).waitFor();
const absent = selector => page => page.locator(selector).waitFor({ state: 'detached' });
const viewport = { width: 1440, height: 970 };

async function drag(page, selector, dx, dy, { edge = false, hold = 0 } = {}) {
  const target = page.locator(selector).first();
  await target.scrollIntoViewIfNeeded();
  const { x, y, width, height } = await target.boundingBox();
  const startX = x + (edge ? 6 : width / 2);
  const startY = y + height / 2;
  await page.mouse.move(startX, startY);
  await page.mouse.down();
  if (hold) await page.waitForTimeout(hold);
  if (dx || dy) await page.mouse.move(startX + dx, startY + dy, { steps: 12 });
  await page.mouse.up();
}

const swipe = (selector, dx, dy, opts) => page => drag(page, selector, dx, dy, opts);
const longPress = swipe('.prompt-row .bubble', 0, 0, { hold: 550 });
const doubleTap = page => named(page, 'runDetails').dblclick();
const backSwipe = swipe('#screen', 110, 0, { edge: true });
const sheetSwipe = swipe('.sheet .handle', 0, 160);
const retryVoice = async page => {
  await named(page, 'media:retry').click();
  await page.locator('.media-ready').waitFor();
};

const live = {
  'tool-output': ['tool:0', text('.detail', /Header.tsx/)],
  'tool-patch': ['tool:1', 'review:0', has('.review')],
  options: ['more', has('.sheet[aria-label="Session options"]')],
  'model-picker': ['more', 'models', 'think:High', has('[data-do="think:High"].on')],
  'model-selected': ['more', 'models', 'model:1', text('.model', /Opus/)],
  'host-details': ['host', text('.sheet', /Connected/)],
  stopped: ['stop', text('.thread', /Run stopped/)],
};
const sessions = {
  search: [fill('#search', 'atlas'), text('#list', /Fix token refresh/)],
  'search-empty': [fill('#search', 'not-a-project'), text('#list', /No matching sessions/)],
  'projects-picker': ['new', has('.sheet[aria-label="Choose a project"]')],
  'new-empty': ['new', 'project:0', has('.welcome')],
  resumed: ['session:2', text('.thread', /12 authentication tests passed/)],
};
const review = {
  'file-list': ['file:0', has('#reviewAction [data-do="unfold"]')],
  'all-expanded': ['file:0', 'unfold', has('[data-do="file:2"][aria-expanded="true"]')],
  'line-selected': ['line:0:4:5', has('#reviewAction [data-do="comment"]')],
  'line-comment': ['line:0:4:5', 'comment', draft(/useTheme.ts:5/)],
  'removed-line-comment': ['file:1', page => page.locator('#diff .removed').first().click(), 'comment', draft(/\(removed\)/)],
};
const permission = {
  'permission-allow': ['allow', text('.thread', /Pushed the beta branch/)],
  'permission-deny': ['deny', text('.thread', /commits are still local/)],
  'permission-dismiss': ['dismiss', absent('.sheet'), has('[data-do="permission"]')],
};
const pair = {
  'pair-confirm': ['scan', text('.sheet', /482 903/)],
  'pair-cancel': ['scan', 'dismiss', absent('.sheet'), has('.pair')],
  'pair-paired': ['scan', 'confirm', text('#list', /devbox/)],
  'pair-host-details': ['scan', 'confirm', 'session:0', 'host', text('.sheet', /devbox/)],
};
const offline = {
  'offline-host-details': ['host', text('.sheet', /Last contact 1 minute ago/)],
  'offline-draft': [fill('#draft', 'Run the full test suite. Keep this draft.'), has('#screen.type #keyboard')],
  'offline-reconnecting': ['reconnect', text('.banner', /Reconnecting/)],
  'offline-reconnected': ['reconnect', has('.reply'), text('.thread', /finished|passed while you were away/), draft(/Run the full test suite/)],
};
const queue = {
  'steer-pending': ['steer', 'send', text('#pending', /Steer pending/)],
  queued: ['queue', 'send', text('#pending', /Queued follow-up/)],
  recalled: ['queue', 'send', 'cancelPending', draft(/Use the system theme/)],
};

function group(id, prefix, variants, setup = []) {
  return Object.entries(variants).map(([name, steps]) => [id, `${prefix}${name}`, [...setup, ...steps]]);
}
const nested = {
  v1: [
    ...group(0, 'live-', live),
    ...group(1, 'sessions-', sessions),
    ...group(2, 'steer-queue-', queue),
    ...group(2, 'steer-queue-', {
      'add-context': ['add', has('.sheet[aria-label="Add context"]')],
      'file-attached': ['add', 'attach:0', draft(/@src\/hooks\/useTheme.ts/)],
    }),
    ...group(3, 'review-', review),
    ...group(4, '', permission),
    ...group(5, '', offline),
    ...group(6, '', pair),
  ],
  v2: [
    [0, 'display-feedback', [page => act(page, 'display'), has('.sheet [data-do="appearance:oled"]')]],
    ...group(0, 'live-', live),
    ...group(0, 'live-', {
      'run-details': ['runDetails', has('.sheet[aria-label="Run details"]')],
      'all-tools': [doubleTap, has('[data-do="tool:4"][aria-expanded="true"]')],
      'message-actions': [longPress, has('.sheet[aria-label="Message actions"]')],
      'copy-message': ['message:0', 'copy:0', has(':is(#toast:not(:empty), .sheet[aria-label="Select text to copy"])')],
      'quote-message': ['message:0', 'quote:0', draft(/^> Add a dark mode toggle/)],
      'reuse-message': ['message:0', 'reuse:0', draft(/^Add a dark mode toggle/)],
      'fork-message': ['message:0', 'forkMsg:0', draft(/^Add a dark mode toggle/)],
    }),
    ...group(2, 'composer-', queue),
    ...group(2, 'composer-', {
      expanded: [swipe('.grip', 0, -115), has('.writing')],
      collapsed: ['expand', 'collapse', absent('.writing')],
      paths: ['mention', text('#predictions', /Insert path/)],
      'path-inserted': ['mention', 'choose:0', draft(/src\/hooks\/useTheme.ts/)],
      slash: [fill('#draft', '/'), text('#predictions', /Commands/)],
      'slash-empty': [fill('#draft', '/xyz-no-match'), text('#predictions', /No matches/)],
      template: [fill('#draft', '/review'), 'choose:0', draft(/^Review the working changes/)],
      'add-menu': ['add', has('.sheet[aria-label="Add to prompt"]')],
      'image-pending': ['media:images', 'media:toggle:0', 'media:attach', 'queue', 'send', text('#pending', /Image attached/)],
      'image-recall': ['media:images', 'media:toggle:0', 'media:attach', 'queue', 'send', 'cancelPending', has('.media-chips .media-preview'), draft(/Use the system theme/)],
      discarded: ['queue', 'send', 'discardPending', draft(/^$/), absent('.pending')],
    }),
    ...group(11, 'voice-images-', {
      'voice-ready': [has('.media-ready')],
      'voice-retry': [retryVoice],
      'voice-cancel': ['media:cancel', absent('.sheet'), draft(/^$/)],
      'voice-edit': ['media:finish', draft(/chart labels brighter/), fill('#draft', 'Make the chart labels brighter.')],
      picker: ['media:cancel', 'media:images', has('.media-grid')],
      'picker-selected': ['media:cancel', 'media:images', 'media:toggle:0', 'media:toggle:1', text('.media-attach', /Attach 2 images/)],
      'attached': ['media:cancel', 'media:images', 'media:toggle:0', 'media:attach', has('.media-chips .media-preview')],
      preview: ['media:cancel', 'media:images', 'media:toggle:0', 'media:attach', 'media:view:0', has('.sheet[aria-label="Dark mode screenshot"]')],
      removed: ['media:cancel', 'media:images', 'media:toggle:0', 'media:attach', 'media:remove:0', absent('.media-chips')],
      'image-sent': ['media:cancel', esc, 'stop', 'add', 'media:images', 'media:toggle:0', 'media:attach', 'send', has('.media-sent')],
    }),
    ...group(9, 'skills-', {
      'skill-details': ['resource:0', text('.sheet', /skills\/accessibility\/SKILL.md/)],
      'skill-inserted': ['resource:0', 'use:0', draft(/\/skill:accessibility/)],
      templates: ['library:1', has('[data-do="resource:3"]')],
      'template-details': ['library:1', 'resource:3', text('.sheet', /prompts\/review.md/)],
      'template-inserted': ['library:1', 'resource:3', 'use:3', draft(/^Review the working changes/)],
      extensions: ['library:2', has('[data-do="resource:5"]')],
      'shell-guard': ['library:2', 'resource:5', text('.sheet', /Confirmation required/)],
      'test-status': ['library:2', 'resource:6', text('.sheet', /18 of 24 tests passed/)],
      'test-widget': ['library:2', 'resource:6', 'widget', has('.widget')],
      commands: ['library:3', has('[data-do="resource:10"]')],
      'model-command': ['library:3', 'resource:10', has('.sheet[aria-label="Model"]')],
    }),
    ...group(7, 'tree-', {
      'prompt-preview': ['tree:preview:2', text('.sheet', /account menu/)],
      'reply-preview': ['tree:preview:3', text('.sheet', /appearance settings/)],
      'continue-prompt': ['tree:preview:2', 'tree:continue:2', draft(/account menu/)],
      'continue-reply': ['tree:preview:3', 'tree:continue:3', text('.thread', /appearance settings/)],
      'fork-draft': ['tree:preview:2', 'tree:fork:2', draft(/account menu/), text('.heading', /Fork/)],
      'draft-guard': ['chat', fill('#draft', 'My existing draft'), esc, 'tree', 'tree:preview:2', text('.sheet', /Send or clear your existing draft/)],
      'current-reply': ['tree:preview:5', text('.sheet', /This is the current message/)],
    }),
    ...group(1, 'tree-', { empty: ['new', 'project:0', esc, 'tree', text('.tree', /No messages yet/)] }),
    ...group(8, 'context-', {
      'part-expanded': ['ctx:part:0', has('[data-do="ctx:part:0"][aria-expanded="true"]')],
      'session-totals': ['ctx:details', text('.sheet', /214,000/)],
      'compact-confirm': ['ctx:compact', has('.sheet[aria-label="Compact context?"]')],
      'compact-progress': ['ctx:compact', 'ctx:confirm', text('.sheet', /Summarizing/)],
      'compact-cancel': ['ctx:compact', 'ctx:confirm', 'dismiss', absent('.sheet'), text('.ctx-total', /64%/)],
      'compacted': ['ctx:compact', 'ctx:confirm', has('.context [role=status]'), text('.ctx-total', /22%/)],
    }),
    ...group(0, 'context-', { busy: ['context', 'ctx:compact', has('.sheet[aria-label="Pi is still working"]')] }),
    ...group(0, 'context-', { 'offline-guard': ['host', 'offline', 'context', 'ctx:compact', text('#toast', /Reconnect to compact context/)] }),
    ...group(1, 'sessions-', sessions),
    ...group(1, 'sessions-', {
      'row-menu': ['rowMenu:0', has('.sheet[aria-label="Session actions"]')],
      pinned: [swipe('[data-session="0"] .swipe-row', 110, 0), text('#list', /Pinned/)],
      archived: [swipe('[data-session="2"] .swipe-row', -110, 0), text('#list', /Archived/)],
      'archive-undo': ['rowMenu:2', 'archive:2', 'undoRow', text('#toast', /Undone/)],
    }),
    ...group(3, 'review-', review),
    ...group(3, 'review-', { 'adjacent-file': [swipe('#diff', -120, 0), text('#fileNumber', /2 \/ 3/)] }),
    ...group(10, 'gestures-', {
      'sheet-dismiss': ['chat', longPress, sheetSwipe, absent('.sheet')],
      'edge-back': ['chat', 'review', backSwipe, has('.chat')],
      'edge-cancelled': ['chat', 'review', swipe('#screen', 45, 0, { edge: true }), has('.review')],
    }),
    ...group(1, '', permission, ['session:1']),
    ...group(0, '', offline, ['host', 'offline', draft(/^$/), fill('#draft', 'Run the full test suite.'), esc]),
    ...group(1, '', { 'pair-entry': [has('.pair')], ...pair }, ['pair']),
  ],
};

const videos = {
  v1: [
    [0, 'live-tools', ['tool:0', '+700', 'tool:0', 'more', '+700', 'models', '+700', 'model:1']],
    [1, 'sessions', [fill('#search', 'atlas'), '+750', esc, 'session:2', '+700', 'sessions', 'new', '+650', 'project:0']],
    [6, 'pair', ['scan', '+1000', 'dismiss', '+500', 'scan', '+700', 'confirm']],
    [5, 'offline', ['host', '+700', 'dismiss', absent('.sheet'), 'reconnect', has('.reply')]],
    [2, 'steer-queue', ['queue', '+450', 'send', '+800', 'cancelPending', '+700', 'steer', 'send', '+5200']],
    [3, 'review', ['line:0:4:5', '+650', 'comment']],
    [4, 'permission', ['deny']],
  ],
  v2: [
    [0, 'live-tools', ['tool:0', '+700', 'tool:0', doubleTap, '+700', 'runDetails', has('.sheet')]],
    [2, 'composer', [swipe('.grip', 0, -125), '+650', 'mention', '+850', 'choose:0', 'collapse', 'queue', 'send', '+700', 'cancelPending']],
    [11, 'voice-images', [has('.media-ready'), 'media:finish', '+600', 'media:images', 'media:toggle:0', '+700', 'media:attach']],
    [9, 'skills', ['library:1', '+650', 'resource:3', '+750', 'use:3']],
    [7, 'tree', ['tree:preview:2', '+1000', 'tree:fork:2']],
    [8, 'context', ['ctx:compact', '+700', 'ctx:confirm', has('.context [role=status]')]],
    [1, 'sessions', [swipe('[data-session="0"] .swipe-row', 110, 0), '+650', swipe('[data-session="2"] .swipe-row', -110, 0), '+650', 'undoRow']],
    [3, 'review', [swipe('#diff', -120, 0), '+850', 'filePrev', '+550', 'line:0:4:5', '+600', 'comment']],
    [10, 'gestures', ['chat', longPress, '+700', sheetSwipe, absent('.sheet'), 'review', '+700', backSwipe]],
  ],
};

async function run(page, steps) {
  for (const step of steps) {
    if (typeof step === 'function') await step(page);
    else if (step.startsWith('+')) await page.waitForTimeout(Number(step.slice(1)));
    else await named(page, step).click();
  }
}

async function open(page, version, theme, scene) {
  await page.goto(pathToFileURL(path.resolve(__dirname, '..', version === 'v1' ? 'v1.html' : 'index.html')).href);
  await page.addStyleTag({ content: '#device { zoom: 1 !important }' });
  if (version === 'v2') {
    await act(page, 'v2');
    if (theme !== 'light') {
      await act(page, 'display');
      await act(page, `appearance:${theme}`);
      await act(page, 'dismiss');
      await page.locator('.sheet').waitFor({ state: 'detached' });
    }
  } else if (theme === 'dark') {
    await act(page, 'theme');
  }
  await act(page, `scene:${scene}`);
  await page.mouse.move(5, 5);
  await page.evaluate(() => document.fonts.ready);
  assert.equal(await page.locator('body').evaluate(el => el.classList.contains('dark')), theme !== 'light');
  assert.equal(await page.locator('body').evaluate(el => el.classList.contains('oled')), theme === 'oled');
  return screenBounds(page);
}

async function screenBounds(page) {
  const rect = await page.locator('#screen').boundingBox();
  assert.equal(rect.width, 412);
  assert.equal(rect.height, 884);
  assert.ok(rect.x >= 0 && rect.y >= 0 && rect.x + rect.width <= viewport.width && rect.y + rect.height <= viewport.height, JSON.stringify(rect));
  return rect;
}

async function still(page, version, theme, name) {
  const dir = path.join(output, version, theme);
  await fs.mkdir(dir, { recursive: true });
  await page.mouse.move(5, 5);
  await screenBounds(page);
  const png = await page.locator('#screen').screenshot({ path: path.join(dir, `${name}.png`), animations: 'disabled', caret: 'hide' });
  assert.equal(png.readUInt32BE(16), 412, name);
  assert.equal(png.readUInt32BE(20), 884, name);
  console.log(`${version}/${theme}/${name}.png`);
}

async function record(browser, version, id, name, steps) {
  const dir = path.join(output, version, 'motion');
  const page = await browser.newPage({ viewport, deviceScaleFactor: 1, reducedMotion: 'no-preference', recordVideo: { dir, size: viewport } });
  const errors = watch(page);
  let rect;
  let passed = false;
  try {
    rect = await open(page, version, 'light', id);
    await page.waitForTimeout(400);
    await run(page, steps);
    await page.waitForTimeout(900);
    assert.deepEqual(errors, []);
    passed = true;
  } finally {
    const video = page.video();
    await page.close();
    const source = await video.path();
    try {
      if (passed) {
        const target = path.join(dir, `${name}.mp4`);
        execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', source, '-an',
          '-vf', `crop=412:884:${Math.round(rect.x)}:${Math.round(rect.y)}:exact=1`,
          '-c:v', 'libx264', '-crf', '18', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', target]);
        console.log(`${version}/motion/${name}.mp4`);
      }
    } finally {
      await fs.rm(source);
    }
  }
}

function watch(page) {
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  page.setDefaultTimeout(6500);
  return errors;
}

async function main() {
  for (const version of Object.keys(scenes)) {
    const names = [...scenes[version], ...nested[version]].map(([, name]) => name);
    assert.equal(new Set(names).size, names.length, `Duplicate ${version} screenshot name`);
  }
  const [mode = 'base', filter = '', themeFilter = ''] = process.argv.slice(2);
  assert.ok(['base', 'nested', 'motion', 'images'].includes(mode), 'Expected base, nested, motion or images');
  assert.ok(!themeFilter || (mode !== 'motion' && themes.v2.includes(themeFilter)), 'Expected light, dark or oled for stills');
  const browser = await chromium.launch();
  try {
    const page = mode === 'motion' ? null : await browser.newPage({ viewport, deviceScaleFactor: 1, reducedMotion: 'reduce' });
    const errors = page ? watch(page) : [];
    if (mode === 'images') {
      await open(page, 'v2', 'light', 11);
      await run(page, ['media:cancel', 'media:images']);
      await page.addStyleTag({content: '.media-grid{display:block}.media-grid .media-shot{width:320px;border-radius:0;position:fixed;top:200px;left:40px;z-index:1000}'});
      for (const i of [0,1]) {
        const image=page.locator('.media-grid .media-shot').nth(i);
        await image.evaluate(el => el.style.zIndex = '1001');
        await image.screenshot({path:path.join(output, `orbit-${i}.png`)});
        await image.evaluate(el => el.style.zIndex = '1000');
      }
      assert.deepEqual(errors, []);
      return;
    }
    let failures = 0;
    let attempted = 0;
    for (const [version, entries] of Object.entries({ base: scenes, nested, motion: videos }[mode])) {
      for (const [id, name, steps] of entries) {
        if (!`${version}/${name}`.includes(filter)) continue;
        if (mode === 'motion') {
          attempted++;
          try { await record(browser, version, id, name, steps); }
          catch (error) { failures++; console.error(`${version}/motion/${name}: ${error.message}`); }
          continue;
        }
        for (const theme of themes[version]) {
          if (themeFilter && theme !== themeFilter) continue;
          attempted++;
          try {
            await open(page, version, theme, id);
            if (steps) await run(page, steps);
            await still(page, version, theme, name);
          } catch (error) {
            if (!browser.isConnected() || page.isClosed()) throw error;
            failures++;
            console.error(`${version}/${theme}/${name}: ${error.message}`);
          }
        }
      }
    }
    assert.ok(attempted, 'No matching captures');
    assert.deepEqual(errors, []);
    assert.equal(failures, 0, `${failures} captures failed`);
  } finally {
    await browser.close();
  }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
