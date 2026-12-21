import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {runInNewContext} from 'node:vm';

// changes.js is the checked-in group of diff fixtures, not a user-supplied script.
const files = runInNewContext(readFileSync(new URL('../changes.js', import.meta.url), 'utf8') + '\nchanges');
const paths = [...files.map(({path}) => path), 'src/App.tsx', 'src/components/', 'src/hooks/',
  'src/styles/', 'src/', 'package.json', 'README.md'];
const tools = [
  {name:'read', title:'Read 3 files', detail:'src/components/Header.tsx\nsrc/styles/theme.css\nsrc/App.tsx'},
  ...files.map(({path}, i) => ({
    name:i ? 'edit' : 'write', title:`${i ? 'Edited' : 'Created'} ${path.split('/').at(-1)}`, detail:path,
  })),
  {name:'bash', title:'Ran npm run lint', detail:'$ npm run lint\n✓ 0 errors · 0 warnings'},
];
const sample = 'Use the system theme by default.';
const baseModel = 'Claude Sonnet 4.6';
// Each fresh fixture represents a new history, even when the sample title repeats.
const mainId = crypto.randomUUID();
const starterSessions = [
  [mainId, 'Dashboard dark mode', 'orbit-web', 'feat/dark-mode', 0,
    'Add a dark mode toggle to the dashboard and remember my preference.',
    'I’ll add a theme toggle to the header and save your preference in local storage.'],
  ['publish-android-beta', 'Publish the Android beta', 'pi-remote', 'beta', 2,
    'Push the beta branch so the team can test it.',
    'The build passed. I’m ready to push the beta branch to origin.'],
  ['fix-token-refresh', 'Fix token refresh', 'atlas-api', 'main', 36,
    'Fix the sign-in loop when a token expires.',
    'The client now retries once after refreshing the token. All 12 authentication tests passed.'],
  ['improve-search-results', 'Improve search results', 'orbit-web', 'main', 120,
    'Make search handle partial names.',
    'Search now matches prefixes, with exact names first. I added coverage for partial matches.'],
  ['clean-up-build-warnings', 'Clean up build warnings', 'pi-remote', 'main', 1440,
    'Remove the new build warnings.',
    'Removed three unused imports. The debug build completed without warnings.'],
];
const permission = {id:'publish-beta-once', title:'The shell guard extension is asking to publish the beta branch.',
  message:'$ git push origin beta', branch:'beta → origin/beta'};
const models = [
  ['claude-sonnet-4-6', 'anthropic', baseModel], ['claude-opus-4-6', 'anthropic', 'Claude Opus 4.6'],
  ['gpt-5.4', 'openai', 'GPT-5.4'], ['gemini-3-pro', 'google', 'Gemini 3 Pro'],
].map(([id, provider, name]) => ({id, provider, name}));
const resources = [
  ['Skills', 'accessibility', 'Audit contrast, focus order, and touch targets.'],
  ['Skills', 'test-first', 'Write a failing regression test before fixing the bug.'],
  ['Skills', 'design-review', 'Check a UI change against the design system.'],
  ['Templates', 'review', 'Review the working changes. Flag regressions and missing tests.'],
  ['Templates', 'handoff', 'Summarize what changed, remaining risks, and next steps.'],
  ['Extensions', 'shell-guard', 'Check the rules for publishing changes.'],
  ['Extensions', 'test-status', 'Show a live test summary in the conversation.'],
  ['Commands', 'tree', 'Explore branches and fork a session.'],
  ['Commands', 'session', 'Inspect context, usage, and cost.'],
  ['Commands', 'compact', 'Summarize older context.'],
  ['Commands', 'model', 'Choose a model and thinking level.'],
].map(([group, name, description]) => ({
  group, name, description,
  ...(group === 'Extensions' && {control:name==='shell-guard'?'guard':'tests'}),
  ...(group === 'Skills' && {path:`.pi/skills/${name}/SKILL.md`}),
  ...(group === 'Templates' && {path:`.pi/prompts/${name}.md`, text:description}),
}));

function usage(compacted) {
  return {
    used:compacted ? 44000 : 128000, window:200000, input:138000, output:12000,
    cacheRead:64000, cacheWrite:0, cost:0.61, tools:26, toolCounts:{read:14, edit:7, bash:5}, duration:1122000,
    conversation:compacted ? 24000 : 76000, results:compacted ? 8000 : 40000,
    instructions:12000, estimated:compacted,
  };
}

export function workspace(_dir, _demo, changed = () => {}, scene = 'mock') {
  const sessions = new Map();
  const timers = new Map();
  let closed = false, serial = 0;

  function add(id, title, repo, branch = 'main', updated = Date.now()) {
    const data = {id, title, repo, branch, directory:`~/Projects/${repo}`, updated, status:'idle', messages:[], partial:'',
      count:0, pinned:false, archived:false, model:baseModel, thinking:'medium'};
    const entry = {data, nodes:[], tip:null, system:false, compacted:false, compacting:false};
    sessions.set(id, entry);
    return entry;
  }
  function selectTip(entry, tip) {
    entry.tip = tip;
    const messages = [];
    for (let node = entry.nodes.find(n => n.id === tip); node; node = entry.nodes.find(n => n.id === node.parent)) {
      const {id, parent, ...message} = node;
      messages.push({...message, entryId:id});
    }
    entry.data.messages = messages.reverse();
    entry.data.count = messages.length;
  }
  function append(entry, role, text, {images, timestamp = Date.now()} = {}) {
    const id = `entry-${++serial}`;
    entry.nodes.push({id, parent:entry.tip, role, text, timestamp, ...(images?.length && {images})});
    selectTip(entry, id);
  }
  const now = Date.now();
  const introTime = new Date(now).setHours(9, 40, 0, 0);
  for (const [id, title, repo, branch, age, prompt, answer] of starterSessions) {
    const entry = add(id, title, repo, branch, now - age * 60000);
    append(entry, 'user', prompt, {timestamp:introTime});
    append(entry, 'assistant', answer, {timestamp:introTime});
    if (id === mainId) {
      Object.assign(entry.data, {status:'running', tools, toolsAfter:2, started:now - 38000, activity:'Running tests', suggestion:sample,
        testStatus:'18 of 24 tests passed · 6 running', runDetail:'$ npm test\n18 passed · 6 running'});
      const intro = entry.tip;
      append(entry, 'user', 'Move the switch into the account menu instead.', {timestamp:introTime});
      append(entry, 'assistant', 'I’ll group it with the other appearance settings.', {timestamp:introTime});
      selectTip(entry, intro);
      if (scene === 'tree') {
        append(entry, 'user', sample, {timestamp:introTime});
        append(entry, 'assistant', 'The default now follows the system theme. All 24 tests passed.', {timestamp:introTime});
        Object.assign(entry.data, {status:'idle', testStatus:'24 of 24 tests passed'});
        delete entry.data.activity;
        delete entry.data.runDetail;
        entry.system = true;
      } else {
        append(entry, 'user', 'Can I use it without a mouse?', {timestamp:introTime});
        append(entry, 'assistant', 'Yes. Tab focuses the switch, and Space toggles the theme.', {timestamp:introTime});
        selectTip(entry, intro);
      }
    }
    if (id === 'publish-android-beta') Object.assign(entry.data, {permission, waiting:true});
  }

  function clear(entry) {
    const pending = timers.get(entry);
    if (!pending) return;
    clearTimeout(pending.timer);
    timers.delete(entry);
    pending.cancel?.();
  }
  function later(entry, ms, callback, cancel) {
    clear(entry);
    const timer = setTimeout(() => {
      timers.delete(entry);
      callback();
    }, ms);
    timers.set(entry, {timer, cancel});
  }
  function finish(entry) {
    const s = entry.data;
    later(entry, 15000, () => {
      if (s.id === mainId && s.messages.at(-1)?.text.includes(sample)) entry.system = true;
      append(entry, 'assistant', s.id === mainId
        ? `${entry.system ? 'The default now follows the system theme. ' : ''}All 24 tests passed.`
        : 'Done. The sample run finished on the host.');
      Object.assign(s, {partial:'', status:'idle', updated:Date.now()});
      delete s.activity;
      delete s.runDetail;
      if (s.id === mainId) s.testStatus = '24 of 24 tests passed';
      changed();
    });
  }
  async function command(path, body = {}) {
    if (closed) return;
    if (path === '/new') {
      const repo = body.project ?? 'orbit-web';
      if (!starterSessions.some(row => row[2] === repo)) return;
      const id = add(crypto.randomUUID(), 'New session', repo).data.id;
      changed();
      return {id};
    }
    const entry = sessions.get(body.id);
    if (!entry) return;
    const s = entry.data;
    const idle = s.status === 'idle' && !s.permission && !entry.compacting;
    const main = s.id === mainId;
    let result = {id:s.id};
    switch (path) {
      case '/open':
        if (s.status === 'released') s.status = 'idle';
        break;
      case '/release':
        if (!idle) return;
        s.status = 'released';
        break;
      case '/pin':
      case '/archive': {
        if (typeof body.value !== 'boolean') return;
        const key = path === '/pin' ? 'pinned' : 'archived';
        s[key] = body.value;
        if (body.value) s[key === 'pinned' ? 'archived' : 'pinned'] = false;
        break;
      }
      case '/paths':
        return {paths:s.repo === 'orbit-web' ? [...paths] : ['src/', 'README.md', 'AGENTS.md', 'package.json', 'tests/']};
      case '/resources': return {resources:structuredClone(resources)};
      case '/models': return {models:structuredClone(models), levels:['low','medium','high']};
      case '/changes': {
        const patch = main ? structuredClone(files) : [];
        if (main && entry.system) patch[0].lines.splice(3, 3,
          '+  const [dark, setDark] = useState(() => {',
          '+    const saved = localStorage.theme',
          "+    if (saved) return saved === 'dark'",
          "+    const q = '(prefers-color-scheme: dark)'",
          '+    return matchMedia(q).matches',
          '+  })');
        return {files:patch};
      }
      case '/usage': return usage(entry.compacted);
      case '/compact':
        if (!idle || s.pending) return;
        entry.compacting = body.operation || true;
        return new Promise(resolve => {
          later(entry, 2000, () => {
            entry.compacting = false;
            entry.compacted = true;
            changed();
            resolve(usage(true));
          }, () => resolve({cancelled:true}));
        });
      case '/cancelCompact':
        if (!entry.compacting || body.operation !== entry.compacting) return;
        clear(entry);
        entry.compacting = false;
        break;
      case '/tree':
        return {nodes:structuredClone(entry.nodes.map(({timestamp, ...node}) => node)), tip:entry.tip};
      case '/branch':
      case '/fork': {
        if (path==='/branch' && (!idle || s.pending) || s.status==='released') return;
        const node = entry.nodes.find(n => n.id === body.entryId);
        if (!node || (path === '/fork' && node.role !== 'user')) return;
        const user = node.role === 'user';
        const tip = user ? node.parent : node.id;
        if (path === '/fork') {
          const fork = add(crypto.randomUUID(), `Fork · ${s.title}`, s.repo, s.branch);
          for (let id = tip; id;) {
            const ancestor = entry.nodes.find(n => n.id === id);
            fork.nodes.unshift(structuredClone(ancestor));
            id = ancestor.parent;
          }
          selectTip(fork, tip);
          result.id = fork.data.id;
        } else selectTip(entry, tip);
        if (user) Object.assign(result, {draft:node.text, images:structuredClone(node.images ?? [])});
        break;
      }
      case '/model': {
        if (s.status === 'released') return;
        const model = models.find(m => m.id === body.modelId && m.provider === body.provider);
        if (!model) return;
        s.model = model.name;
        break;
      }
      case '/thinking':
        if (s.status === 'released' || !['low', 'medium', 'high'].includes(body.level)) return;
        s.thinking = body.level;
        break;
      case '/permission':
        if (!s.permission || s.permission.id !== body.request || typeof body.allow !== 'boolean') return;
        delete s.permission;
        delete s.waiting;
        append(entry, 'user', body.allow ? 'Allowed once' : 'Denied');
        append(entry, 'assistant', body.allow
          ? 'Pushed the beta branch to origin. The preview build is queued.'
          : 'I skipped the push. The commits are still local.');
        s.updated = Date.now();
        break;
      case '/prompt': {
        if ((!idle && s.status !== 'running') || s.pending) return;
        const {mode, images = []} = body;
        const text = typeof body.text === 'string' ? body.text.trim() : '';
        if ((!text && !images?.length) || text.length > 4000 || !Array.isArray(images) || images.length > 4 ||
            images.some(id => typeof id !== 'string' || !/^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(id))) return;
        if (mode !== undefined && mode !== 'steer' && mode !== 'followUp') return;
        const attachments = images.slice();
        if (s.status === 'running') {
          if (!mode) return;
          const pending = {id:`pending-${++serial}`, text, images:attachments, mode};
          s.pending = pending;
          result.pendingId = pending.id;
          const queue = mode === 'followUp';
          later(entry, queue ? 10000 : 4200, () => {
            if (queue) append(entry, 'assistant', main
              ? 'All 24 tests passed. The theme preference is saved.' : 'The first task is complete.');
            append(entry, 'user', text, {images:attachments});
            append(entry, 'assistant', queue ? 'I’ll start on that follow-up now.' : 'Got it. I’ll adjust the current changes.');
            if (main && text.includes(sample)) entry.system = true;
            delete s.pending;
            s.activity = 'Working';
            changed();
            finish(entry);
          });
        } else {
          if (s.title === 'New session') s.title = text.slice(0, 42) || 'Screenshot review';
          append(entry, 'user', text, {images:attachments});
          Object.assign(s, {status:'running', started:Date.now(), activity:'Working', stopped:false});
          // Give the real channel a partial update before the one finalized reply.
          later(entry, 400, () => {
            s.partial = !main ? 'Done. The sample run'
              : entry.system || text.includes(sample) ? 'The default now follows' : 'All 24 tests';
            changed();
            finish(entry);
          });
        }
        s.updated = Date.now();
        break;
      }
      case '/cancelPending':
        if (!s.pending || s.pending.id !== body.pendingId) return;
        result.pending = s.pending;
        delete s.pending;
        finish(entry);
        break;
      case '/stop':
        if (s.status !== 'running') return;
        clear(entry);
        if (s.pending) result.pending = s.pending;
        delete s.pending;
        s.partial = '';
        s.status = 'idle';
        s.stopped = true;
        delete s.runDetail;
        s.updated = Date.now();
        break;
      default: return;
    }
    changed();
    return result;
  }
  return {
    directory:'~/Projects/orbit-web',
    finishOffline() {
      const entry = sessions.get(mainId);
      assert.equal(entry.data.status, 'running');
      assert.ok(!entry.data.pending);
      clear(entry);
      append(entry, 'assistant', 'All 24 tests passed while you were away. The theme changes are ready to review.',
        {timestamp:introTime});
      Object.assign(entry.data, {status:'idle', updated:Date.now(), testStatus:'24 of 24 tests passed'});
      delete entry.data.activity;
      delete entry.data.runDetail;
      changed();
    },
    list:() => structuredClone(Array.from(sessions.values(), ({data}) => data)),
    refresh:async () => {},
    command,
    close:() => {
      closed = true;
      for (const entry of timers.keys()) clear(entry);
    },
  };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  let updates = 0;
  const work = workspace(undefined, true, () => updates++);
  const isolated = workspace(undefined, true);
  try {
    await work.refresh();
    const [main, beta, atlas] = work.list();
    assert.equal(main.title, 'Dashboard dark mode');
    assert.equal(main.branch, 'feat/dark-mode');
    assert.equal(main.status, 'running');
    assert.ok(Date.now() - atlas.updated >= 36 * 60000);
    assert.equal(beta.permission.message, '$ git push origin beta');
    const call = (path, body = {}) => work.command(path, {id:main.id, ...body});
    assert.equal((await call('/changes')).files[0].lines[4], "+    () => localStorage.theme === 'dark'");
    assert.ok((await call('/paths')).paths.includes('src/hooks/'));
    assert.equal((await call('/resources')).resources[0].path, '.pi/skills/accessibility/SKILL.md');
    const [, opus] = (await call('/models')).models;
    await call('/model', {modelId:opus.id, provider:opus.provider});
    await call('/thinking', {level:'high'});
    assert.equal(work.list()[0].model, 'Claude Opus 4.6');
    assert.equal(work.list()[0].thinking, 'high');
    assert.equal(await call('/compact'), undefined);
    const images = ['11111111-1111-4111-8111-111111111111'];
    const {pendingId} = await call('/prompt', {text:sample, mode:'followUp', images});
    assert.equal(work.list()[0].pending.mode, 'followUp');
    assert.equal(await call('/cancelPending', {pendingId:'stale'}), undefined);
    const recalled = await call('/cancelPending', {pendingId});
    assert.equal(recalled.pending.text, sample);
    assert.deepEqual(recalled.pending.images, images);
    await call('/stop');
    const {nodes, tip} = await call('/tree');
    const {id:fork, draft} = await call('/fork', {entryId:nodes[2].id});
    assert.equal(draft, nodes[2].text);
    assert.equal((await call('/tree', {id:fork})).tip, tip);
    await call('/branch', {entryId:nodes[3].id});
    assert.equal((await call('/tree')).tip, nodes[3].id);
    assert.deepEqual((await call('/tree')).nodes, nodes);
    await call('/permission', {id:beta.id, request:beta.permission.id, allow:false});
    assert.equal(work.list()[1].messages.at(-1).text, 'I skipped the push. The commits are still local.');
    assert.equal(await call('/permission', {id:beta.id, request:beta.permission.id, allow:true}), undefined);
    await call('/pin', {id:atlas.id, value:true});
    await call('/archive', {id:atlas.id, value:true});
    assert.equal(work.list()[2].pinned, false);
    assert.equal(work.list()[2].archived, true);
    assert.equal(isolated.list()[2].archived, false);
    isolated.finishOffline();
    assert.equal(isolated.list()[0].status, 'idle');
    assert.match(isolated.list()[0].messages[2].text, /while you were away/);
    const {id:fresh} = await call('/new', {project:'atlas-api'});
    await call('/release', {id:fresh});
    assert.equal(work.list().at(-1).status, 'released');
    await call('/open', {id:fresh});
    const freshTree = await call('/tree', {id:fresh});
    assert.deepEqual(freshTree, {nodes:[], tip:null});
    await call('/prompt', {id:fresh, images});
    assert.deepEqual(work.list().at(-1).messages[0].images, images);
    await call('/stop', {id:fresh});
    const compacting = call('/compact', {operation:'current'});
    assert.equal(await call('/cancelCompact', {operation:'previous'}), undefined);
    await call('/cancelCompact', {operation:'current'});
    assert.deepEqual(await compacting, {cancelled:true});
    assert.equal((await call('/usage')).used, 128000);
    assert.equal((await call('/compact')).used, 44000);
    assert.equal((await call('/usage')).cost, 0.61);
    assert.ok(updates > 0);
  } finally {
    work.close();
    isolated.close();
  }
  console.log('QA workspace self-test passed');
}
