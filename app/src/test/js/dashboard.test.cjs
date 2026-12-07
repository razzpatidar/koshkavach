// traces: REQ-UI-001 REQ-UI-002
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

function setup() {
  const nodes = new Map();
  const node = () => ({ nodeType: 1, hidden: false, children: [], addEventListener() {}, setAttribute() {}, append(...c) { this.children.push(...c); }, replaceChildren(...c) { this.children = c; }, contains() { return false; } });
  const context = vm.createContext({
    Intl, Date, JSON, Map, Set, Math, Number, String, Object, Array, encodeURIComponent,
    document: { hidden: false, activeElement: null, addEventListener() {}, querySelectorAll() { return []; },
      getElementById(id) { if (!nodes.has(id)) nodes.set(id, node()); return nodes.get(id); },
      createElement: node, createElementNS: node, createTextNode: (text) => ({ nodeType: 3, text }) },
    sessionStorage: { getItem() { return null; }, setItem() {}, removeItem() {} },
    setInterval() { return 1; }, clearInterval() {}, setTimeout() { return 1; }, clearTimeout() {},
    queueMicrotask,
  });
  vm.runInContext(fs.readFileSync('app/src/main/resources/web/app.js', 'utf8'), context);
  vm.runInContext(`
    currentUser = ACCOUNTS['admin@koshkavach.edu'];
    calls = [];
    for (const name of ['renderMeta','renderMonthSelector','renderIngest','renderTiles','renderBudgetChart','renderServicesChart','renderProjects','renderAlerts','renderDlq','renderAudit']) {
      globalThis[name] = () => calls.push(name);
    }
    responses = [];
    paths = [];
    api = async (path) => { paths.push(path); return responses.shift(); };
  `, context);
  return context;
}
const run = (context, code) => vm.runInContext(code, context);
const state = (extra = {}) => ({ month: '2026-12', reportVersion: 1, stateVersion: 1, mutationVersion: 1, nextCheckInSeconds: 15,
  ingest: { running: false }, alerts: [], dlq: [], audit: [], ...extra });

test('unchanged reports are not rendered again when progress changes', async () => {
  const c = setup();
  c.responses = [{ data: state(), etag: 'a' }, { data: state({ ledgerRecords: 100 }), etag: 'b' }];
  await run(c, 'refresh()');
  c.calls = [];
  await run(c, 'refresh()');
  assert(!c.calls.includes('renderProjects'));
  assert(!c.calls.includes('renderBudgetChart'));
  assert(c.calls.includes('renderMeta'));
});

test('active ingestion uses lightweight progress and notices alert revision changes', async () => {
  const c = setup();
  c.responses = [{ data: state({ ingest: { running: true } }), etag: 'a' }];
  await run(c, 'refresh()');
  c.calls = [];
  c.responses = [{ data: state({ ingest: { running: true, records: 50 }, ledgerRecords: 50 }) }];
  await run(c, 'refresh()');
  assert.equal(c.paths.at(-1), '/ingest/status');
  assert.deepEqual(Array.from(c.calls), ['renderMeta', 'renderIngest']);
  c.responses = [{ data: state({ ingest: { running: true }, stateVersion: 2 }) },
    { data: state({ ingest: { running: true }, stateVersion: 2, alerts: [{ id: 'new' }] }), etag: 'b' }];
  c.calls = [];
  await run(c, 'refresh()');
  assert.equal(c.paths.at(-1), '/state');
  assert(c.calls.includes('renderAlerts'));
  assert(!c.calls.includes('renderProjects'));
});

test('refresh is single flight and stale month responses are discarded', async () => {
  const c = setup();
  run(c, 'api = (path) => { paths.push(path); return new Promise(resolve => { resolveRequest = resolve; }); };');
  const first = run(c, 'refresh()');
  await run(c, 'refresh()');
  assert.equal(c.paths.length, 1);
  run(c, "selectedMonth = '2026-11'; resolveRequest({data: " + JSON.stringify(state()) + ", etag: 'old'});");
  await first;
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(c.calls.length, 0);
  assert.equal(c.paths.length, 2);
  assert.equal(c.paths[1], '/state?month=2026-11');
  run(c, 'currentUser = null; resolveRequest({data: {}, etag: "discard"});');
});

test('responses arriving after logout cannot render or restore session state', async () => {
  const c = setup();
  run(c, 'api = () => new Promise(resolve => { resolveRequest = resolve; });');
  const request = run(c, 'refresh()');
  run(c, 'applySession(null)');
  c.calls = [];
  c.response = { data: state(), etag: 'old' };
  run(c, 'resolveRequest(response)');
  await request;
  assert.equal(c.calls.length, 0);
  assert.equal(run(c, 'lastState'), null);
});

test('older state payloads without revisions retain full-state polling', async () => {
  const c = setup();
  const older = state({ ingest: { running: true } });
  delete older.stateVersion;
  delete older.reportVersion;
  c.responses = [{ data: older, etag: 'old1' }, { data: older, etag: 'old2' }];
  await run(c, 'refresh()');
  c.calls = [];
  await run(c, 'refresh()');
  assert.equal(c.paths.at(-1), '/state');
  assert(c.calls.includes('renderProjects'));
});

// traces: SEC-AUTH-001
test('sign-in uses server role and holds the access token only in memory', async () => {
  const c = setup();
  const saved = [];
  c.sessionStorage.setItem = (key, value) => saved.push([key, value]);
  c.fetch = async (path, options) => {
    assert.equal(path, '/api/session');
    assert.equal(options.headers.Authorization, 'Bearer test-credential');
    return { ok: true, json: async () => ({ role: 'VIEWER' }) };
  };
  await run(c, "signIn('test-credential')");
  assert.equal(run(c, 'currentUser.role'), 'VIEWER');
  assert.equal(run(c, 'accessToken'), 'test-credential');
  assert(!JSON.stringify(saved).includes('test-credential'));
  run(c, 'applySession(null)');
  assert.equal(run(c, 'accessToken'), null);
});
