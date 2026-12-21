import {test} from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {mkdirSync, mkdtempSync, rmSync, symlinkSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {resources} from './resources.ts';

function isolated(t) {
  const root = mkdtempSync(join(tmpdir(), 'pi-resources-'));
  const cwd = process.cwd();
  t.after(() => {
    process.chdir(cwd);
    rmSync(root, {recursive: true, force: true});
  });
  const project = join(root, 'project');
  const dir = join(project, 'private');
  mkdirSync(dir, {recursive: true});
  process.chdir(project);
  return {root, project, dir};
}

test('paths stay relative to the project and exclude symlinks, private data and control characters', async t => {
  const {root, dir} = isolated(t);
  mkdirSync('src');
  mkdirSync('node_modules');
  for (const path of ['src/app.ts', 'README.md', '.env', 'bad\nname', 'node_modules/tool', 'private/paired'])
    writeFileSync(path, '');
  symlinkSync(root, 'escape');
  symlinkSync('private/paired', 'secret');
  const result = await resources('paths', {path: '..'}, {}, null, dir, true);
  assert.deepEqual(result.paths, ['README.md', 'src/', 'src/app.ts']);
});

test('Pi 1.10.0 get_commands maps installed resources without exposing local configuration', async t => {
  const {root, project, dir} = isolated(t);
  mkdirSync(join(dir, 'skills/verify'), {recursive: true});
  mkdirSync(join(dir, 'prompts'));
  writeFileSync(join(dir, 'skills/verify/SKILL.md'), '---\nname: verify\ndescription: Verify this\n---\nINSTRUCTIONS');
  writeFileSync(join(dir, 'prompts/check.md'), '---\ndescription: Short description\n---\nA longer prompt.\n');
  const extension = join(dir, 'local.mjs');
  writeFileSync(extension, `export default pi => pi.registerCommand('inspect', {description:'Inspect changes', handler:async () => {}});`);
  const child = spawnSync(join(import.meta.dirname, 'node_modules/.bin/pi'), [
    '--agent-dir', dir, '--mode', 'rpc', '--offline', '--no-mcp', '--no-approve', '--no-context-files',
    '--no-builtin-tools', '--no-extensions', '-e', extension, '-e', join(import.meta.dirname, 'branch.ts'),
  ], {
    cwd: project, env: {HOME: root, TMPDIR: root, PATH: process.env.PATH}, timeout: 15000,
    input: '{"type":"get_commands"}\n', encoding: 'utf8',
  });
  assert.equal(child.status, 0, child.stderr);
  const {data} = child.stdout.trim().split('\n').map(line => JSON.parse(line)).find(event => event.command === 'get_commands');
  const result = await resources('resources', {}, {}, async type => {
    assert.equal(type, 'get_commands');
    return data;
  }, dir, true);
  const item = name => result.resources.find(entry => entry.name === name);
  assert.equal(item('inspect').group, 'Extensions');
  assert.deepEqual(result.resources.filter(r => r.group === 'Extensions').map(r => [r.name, r.control]),
    [['inspect', undefined], ['shell-guard', 'guard'], ['test-status', 'tests']]);
  assert.equal(item('verify').group, 'Skills');
  assert.equal(item('verify').path, 'skills/verify/SKILL.md');
  assert.deepEqual(item('check'), {group: 'Templates', name: 'check', description: 'Short description',
    path: 'prompts/check.md', text: 'A longer prompt.'});
  assert.deepEqual(result.resources.filter(r => r.group === 'Commands').map(r => r.name), ['tree', 'session', 'compact', 'model']);
  assert.doesNotMatch(JSON.stringify(result), /INSTRUCTIONS|pi-resources-/);
});

test('native extension controls are available without plugins and cannot be assigned by Pi metadata', async t => {
  const {dir} = isolated(t);
  const rpc = async () => ({commands: []});
  const {resources: list} = await resources('resources', {}, {}, rpc, dir, true);
  assert.deepEqual(list.filter(r => r.control).map(r => r.control), ['guard', 'tests']);
  const plugin = {source: 'extension', name: 'inspect', control: 'guard', description: 'A host plugin'};
  const result = await resources('resources', {}, {}, async () => ({commands: [plugin]}), dir, true);
  assert.deepEqual(result.resources.find(r => r.name === 'inspect'),
    {group: 'Extensions', name: 'inspect', description: 'A host plugin'});
});

test('demo does not read project prompts or dereference template symlinks', async t => {
  const {project, dir} = isolated(t);
  mkdirSync('.pi/prompts', {recursive: true});
  mkdirSync(join(dir, 'prompts'));
  const path = join(project, '.pi/prompts/private.md');
  writeFileSync(path, 'Never expose this');
  const link = join(dir, 'prompts/link.md');
  symlinkSync(path, link);
  const rpc = async () => ({commands: [
    {source: 'prompt', name: 'private', sourceInfo: {path}},
    {source: 'prompt', name: 'link', sourceInfo: {path: link}},
  ]});
  const demo = await resources('resources', {path}, {}, rpc, dir, true);
  assert.ok(demo.resources.every(r => !r.text));
  assert.equal(demo.resources[0].path, undefined);
  const live = await resources('resources', {}, {}, rpc, dir, false);
  assert.equal(live.resources[0].text, 'Never expose this');
});

test('usage is scoped to the projection; compact waits for Pi and refreshes cumulative totals', async () => {
  const calls = [];
  const session = {status: 'idle'};
  const rpc = async type => {
    calls.push(type);
    switch (type) {
      case 'get_state': return {isStreaming: false, isCompacting: false, pendingMessageCount: 0};
      case 'compact': return {estimatedTokensAfter: 7};
      case 'get_session_stats': return {
        tokens: {input: 123, output: 17, cacheRead: 20, cacheWrite: 6}, cost: 0.12, toolCalls: 1,
        contextUsage: {tokens: calls.includes('compact') ? null : 12, contextWindow: 128000},
      };
      case 'get_messages': return {messages: [
        {role: 'system', content: 'test', timestamp: 100},
        {role: 'user', content: '12345678', timestamp: 200},
        {role: 'toolResult', content: [{type: 'text', text: 'text'}], timestamp: 2000},
      ]};
      default: assert.fail(type);
    }
  };
  const totals = {input: 123, output: 17, cacheRead: 20, cacheWrite: 6, cost: 0.12, tools: 1, duration: 1900, window: 128000};
  assert.deepEqual(await resources('usage', {}, session, rpc), {
    ...totals, used: 12, conversation: 6, results: 3, instructions: 3, estimated: false,
  });
  calls.length = 0;
  assert.deepEqual(await resources('compact', {}, session, rpc), {
    ...totals, used: 7, conversation: 4, results: 2, instructions: 1, estimated: true,
  });
  assert.deepEqual(calls, ['get_state', 'compact', 'get_session_stats', 'get_messages']);
});

test('compact never interrupts a run, pending prompt, approval, or another compaction', async () => {
  for (const state of [{isStreaming: true}, {isCompacting: true}, {pendingMessageCount: 1}, {race: true}]) {
    const session = {status: 'idle'};
    const rpc = async type => {
      assert.equal(type, 'get_state');
      if (state.race) session.status = 'running';
      return state;
    };
    await assert.rejects(resources('compact', {}, session, rpc), /Wait for Pi/);
  }
  for (const session of [{status: 'running'}, {status: 'idle', permission: {}}, {status: 'idle', pending: {}}])
    await assert.rejects(resources('compact', {}, session, assert.fail), /Wait for Pi/);
});
