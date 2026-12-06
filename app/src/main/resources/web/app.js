const ACCOUNTS = {
  'admin@koshkavach.edu': { email: 'admin@koshkavach.edu', role: 'ADMIN', group: 'Admins' },
  'viewer@koshkavach.edu': { email: 'viewer@koshkavach.edu', role: 'VIEWER', group: 'Viewers' },
};
const SESSION_KEY = 'kavach_iam_user';

const money = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' });
const count = new Intl.NumberFormat('en-US');
const $ = (id) => document.getElementById(id);

let currentUser = null;
let accessToken = null;
let selectedMonth = null;
let lastEtag = null;
let lastState = null;
let nextCheckAt = 0;
let pollTimer = null;
let refreshInFlight = false;
let refreshAgain = false;
let viewGeneration = 0;

function isAdmin() {
  return currentUser && currentUser.role === 'ADMIN';
}

function el(tag, attrs, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs || {})) {
    if (key === 'class') node.className = value;
    else if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else if (value !== false && value !== null && value !== undefined) {
      node.setAttribute(key, value === true ? '' : value);
    }
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child.nodeType ? child : document.createTextNode(String(child)));
  }
  return node;
}

function svgEl(tag, attrs, ...children) {
  const node = document.createElementNS('http://www.w3.org/2000/svg', tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v !== null && v !== undefined && v !== false) node.setAttribute(k, String(v));
  }
  for (const child of children.flat()) {
    if (child) node.append(child);
  }
  return node;
}

async function api(path, options = {}) {
  const headers = Object.assign(
    accessToken ? { 'Authorization': 'Bearer ' + accessToken } : {},
    options.headers || {}
  );
  const init = { method: options.method || 'GET', headers };
  if (options.rawBody !== undefined) {
    init.body = options.rawBody;
  } else if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(options.body);
  }
  const response = await fetch('/api' + path, init);
  if (response.status === 304) return null;
  const text = await response.text();
  const data = text ? JSON.parse(text) : {};
  if (!response.ok) throw new Error(data.error || response.statusText);
  return { data, etag: response.headers.get('ETag') };
}

let toastTimer;
function toast(message, isError) {
  const box = $('toast');
  box.textContent = message;
  box.className = 'show' + (isError ? ' error' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { box.className = ''; }, 3000);
}

async function act(label, work, onError) {
  try {
    const res = await work();
    const d = res && res.data;
    const msg = typeof label === 'function' ? label(d) : (d && d.message ? d.message : label);
    toast(msg);
    lastEtag = null;
    await refresh();
  } catch (error) {
    if (onError) onError();
    toast(error.message, true);
    lastEtag = null;
    refresh();
  }
}

function applySession(account, token = null) {
  viewGeneration++;
  lastState = null;
  lastEtag = null;
  accessToken = token;
  currentUser = account;
  if (!account) {
    sessionStorage.removeItem(SESSION_KEY);
    $('login-view').hidden = false;
    $('app-view').hidden = true;
    if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
    return;
  }

  sessionStorage.setItem(SESSION_KEY, account.email);
  $('login-view').hidden = true;
  $('app-view').hidden = false;
  $('id-email').textContent = account.email;
  const badge = $('id-badge');
  badge.textContent = account.group;
  badge.className = 'badge ' + (account.role === 'ADMIN' ? 'admin' : 'viewer');

  document.querySelectorAll('[data-admin-only]').forEach((node) => {
    node.hidden = !isAdmin();
  });

  lastEtag = null;
  refresh();
  if (!pollTimer) {
    pollTimer = setInterval(() => {
      if (!document.hidden && currentUser) refresh();
    }, 2000);
  }
}

function secondsUntilNextCheck() {
  if (!nextCheckAt) return 0;
  return Math.max(0, Math.round((nextCheckAt - Date.now()) / 1000));
}

function renderMeta(state) {
  const checkedAt = state.evaluatedAt ? new Date(state.evaluatedAt).toLocaleTimeString() : '—';
  const parts = [
    el('span', { class: 'live-pill' },
      el('span', { class: 'live-dot' + (state.liveSimulation ? ' on' : '') }),
      state.liveSimulation ? 'live' : 'paused'),
    el('span', {}, 'month ', el('b', {}, state.month || 'none')),
    el('span', {}, 'records ', el('b', {}, count.format(state.ledgerRecords))),
    el('span', {}, 'next check ', el('b', {}, secondsUntilNextCheck() + 's')),
    el('span', {}, 'updated ', el('b', {}, checkedAt)),
  ];
  $('meta').replaceChildren(...parts);
}

function renderMonthSelector(state) {
  const select = $('month-select');
  if (!state.months || state.months.length <= 1) {
    select.hidden = true;
    return;
  }
  select.hidden = false;
  const active = state.month || state.months[state.months.length - 1];
  select.replaceChildren(...state.months.map((m) => el('option', { value: m, selected: m === active }, m)));
}

function renderIngest(state) {
  const box = $('ingest');
  const s = state.ingest;
  if (s.running) {
    box.hidden = false;
    box.className = 'ingest';
    box.textContent = 'Ingesting ' + s.label + ' · ' + count.format(s.records) + ' records' +
      (s.skipped ? ' (' + count.format(s.skipped) + ' skipped)' : '');
  } else if (s.error) {
    box.hidden = false;
    box.className = 'ingest failed';
    box.textContent = 'Ingest failed: ' + s.error;
  } else {
    box.hidden = true;
  }
  ['demo-early', 'demo-late', 'reset', 'file-go', 'file-browse'].forEach((id) => {
    if ($(id)) $(id).disabled = s.running;
  });
}

function renderTiles(state) {
  const t = state.totals;
  const tiles = [
    ['Spend this month', money.format(t.spend), ''],
    ['Total budgets', money.format(t.budget), ''],
    ['Projects', t.projects, ''],
    ['Warnings', t.warning, t.warning ? 'warn' : ''],
    ['Over budget', t.critical, t.critical ? 'crit' : ''],
    ['Spikes', t.spikes, t.spikes ? 'crit' : ''],
  ];
  $('tiles').replaceChildren(...tiles.map(([k, v, cls]) =>
    el('div', { class: 'tile ' + cls }, el('div', { class: 'k' }, k), el('div', { class: 'v' }, v))));
}

function sevColor(sev) {
  if (sev === 'CRITICAL') return '#e05252';
  if (sev === 'WARN') return '#d29922';
  if (sev === 'OK') return '#2ea072';
  return '#6e788a';
}

function shortLabel(text, maxLen = 16) {
  return text.length > maxLen ? text.slice(0, maxLen - 1) + '…' : text;
}

function renderBudgetChart(state) {
  const host = $('chart-budgets');
  const projects = state.projects || [];
  if (projects.length === 0) {
    host.replaceChildren(el('p', { class: 'empty' }, 'No spend data yet.'));
    return;
  }

  const maxVal = Math.max(
    1,
    ...projects.map((p) => Math.max(p.spend, p.limit || 0, p.forecast || 0))
  );
  const rowH = 28;
  const labelW = 128;
  const rightPad = 78;
  const width = 560;
  const barAreaW = width - labelW - rightPad;
  const height = projects.length * rowH + 10;

  const rows = projects.map((p, idx) => {
    const y = idx * rowH + 6;
    const spendW = Math.max(2, (p.spend / maxVal) * barAreaW);
    const limitX = p.limit ? labelW + (p.limit / maxVal) * barAreaW : null;
    const warnX = (p.limit && p.warnPercent) ? labelW + ((p.limit * p.warnPercent / 100) / maxVal) * barAreaW : null;
    const forecastX = p.forecast ? labelW + Math.min(barAreaW, (p.forecast / maxVal) * barAreaW) : null;
    const color = sevColor(p.limit !== null ? p.severity : 'NONE');

    const title = svgEl('title', {}, p.project + ': ' + money.format(p.spend) +
      (p.limit ? ' / ' + money.format(p.limit) + ' (' + p.percentUsed.toFixed(1) + '%)' : ' (no budget)'));

    return svgEl('g', {},
      title,
      svgEl('text', { x: 0, y: y + 13, fill: '#c8d1dc', 'font-size': 11, 'font-family': 'ui-monospace, monospace' }, shortLabel(p.project)),
      svgEl('rect', { x: labelW, y: y + 4, width: barAreaW, height: 11, rx: 3, fill: '#161c28' }),
      svgEl('rect', { x: labelW, y: y + 4, width: spendW, height: 11, rx: 3, fill: color }),
      warnX !== null && svgEl('line', { x1: warnX, y1: y + 2, x2: warnX, y2: y + 17, stroke: '#d29922', 'stroke-width': 1, 'stroke-dasharray': '2,2' }),
      limitX !== null && svgEl('line', { x1: limitX, y1: y + 1, x2: limitX, y2: y + 18, stroke: '#8b95a6', 'stroke-width': 1.5 }),
      forecastX !== null && svgEl('circle', { cx: forecastX, cy: y + 9.5, r: 2.5, fill: '#4c8bf5' }),
      svgEl('text', { x: labelW + barAreaW + 8, y: y + 13, fill: '#8b95a6', 'font-size': 11, 'font-family': 'ui-monospace, monospace' }, money.format(p.spend))
    );
  });

  host.replaceChildren(svgEl('svg', { viewBox: '0 0 ' + width + ' ' + height }, ...rows));
}

function renderServicesChart(state) {
  const host = $('chart-services');
  const totals = new Map();
  for (const p of state.projects || []) {
    for (const s of p.topServices || []) {
      totals.set(s.service, (totals.get(s.service) || 0) + s.spend);
    }
  }
  const entries = Array.from(totals.entries()).sort((a, b) => b[1] - a[1]).slice(0, 6);
  if (entries.length === 0) {
    host.replaceChildren(el('p', { class: 'empty' }, 'No service breakdown yet.'));
    return;
  }

  const maxSvc = Math.max(1, entries[0][1]);
  const totalSvc = entries.reduce((acc, [, v]) => acc + v, 0) || 1;
  const rowH = 26;
  const labelW = 132;
  const rightPad = 78;
  const width = 420;
  const barAreaW = width - labelW - rightPad;
  const height = entries.length * rowH + 8;

  const rows = entries.map(([svc, val], idx) => {
    const y = idx * rowH + 5;
    const w = Math.max(2, (val / maxSvc) * barAreaW);
    const pct = (val / totalSvc * 100).toFixed(1) + '%';
    return svgEl('g', {},
      svgEl('title', {}, svc + ': ' + money.format(val) + ' (' + pct + ')'),
      svgEl('text', { x: 0, y: y + 12, fill: '#c8d1dc', 'font-size': 11, 'font-family': 'ui-monospace, monospace' }, shortLabel(svc, 17)),
      svgEl('rect', { x: labelW, y: y + 3, width: barAreaW, height: 10, rx: 3, fill: '#161c28' }),
      svgEl('rect', { x: labelW, y: y + 3, width: w, height: 10, rx: 3, fill: '#4c8bf5', opacity: String(1 - idx * 0.1) }),
      svgEl('text', { x: labelW + barAreaW + 8, y: y + 12, fill: '#8b95a6', 'font-size': 11, 'font-family': 'ui-monospace, monospace' }, money.format(val))
    );
  });

  host.replaceChildren(svgEl('svg', { viewBox: '0 0 ' + width + ' ' + height }, ...rows));
}

function projectSparkline(p) {
  const daily = p.daily || [];
  if (daily.length === 0) return null;

  const spikeDays = new Set((p.spikes || []).map((s) => s.day));
  const maxCost = Math.max(1, ...daily.map((d) => d.cost));
  const w = 280;
  const h = 48;
  const padY = 4;
  const innerH = h - padY * 2;

  const firstMonth = daily[0].day.slice(0, 7);
  const singleMonth = daily.every((d) => d.day.startsWith(firstMonth) && /^\d{4}-\d{2}-\d{2}$/.test(d.day));
  let totalSlots = daily.length;
  if (singleMonth) {
    const [yy, mm] = firstMonth.split('-').map(Number);
    totalSlots = Math.max(daily.length, new Date(yy, mm, 0).getDate());
  }
  const step = w / totalSlots;
  const barW = Math.max(2, step - 1.5);

  const baseline = (p.spikes && p.spikes.length > 0) ? p.spikes[0].baseline : null;
  const baselineY = baseline !== null ? padY + innerH - (baseline / maxCost) * innerH : null;

  const slotFor = (d, idx) => (singleMonth ? parseInt(d.day.slice(8, 10), 10) - 1 : idx);

  const bars = daily.map((d, idx) => {
    const bh = Math.max(1.5, (d.cost / maxCost) * innerH);
    const x = slotFor(d, idx) * step;
    const y = padY + innerH - bh;
    const isSpike = spikeDays.has(d.day);
    return svgEl('rect', {
      x: x.toFixed(1),
      y: y.toFixed(1),
      width: barW.toFixed(1),
      height: bh.toFixed(1),
      rx: 1.5,
      fill: isSpike ? '#e05252' : '#4c8bf5',
      opacity: isSpike ? '1' : '0.78',
    }, svgEl('title', {}, d.day + ': ' + money.format(d.cost) + (isSpike ? ' (spike)' : '')));
  });

  const points = daily.map((d, idx) => {
    const cx = slotFor(d, idx) * step + barW / 2;
    const cy = padY + innerH - (d.cost / maxCost) * innerH;
    return cx.toFixed(1) + ',' + cy.toFixed(1);
  }).join(' ');

  const svg = svgEl('svg', { viewBox: '0 0 ' + w + ' ' + h, preserveAspectRatio: 'none' },
    svgEl('line', {
      x1: 0, y1: padY + innerH, x2: w, y2: padY + innerH,
      stroke: '#222a38', 'stroke-width': 1
    }),
    ...bars,
    baselineY !== null && svgEl('line', {
      x1: 0, y1: baselineY.toFixed(1), x2: w, y2: baselineY.toFixed(1),
      stroke: '#8b95a6', 'stroke-width': 1, 'stroke-dasharray': '3,2'
    }),
    daily.length > 1 && svgEl('polyline', {
      fill: 'none', stroke: '#9ec3ff', 'stroke-width': 1.2, points
    })
  );

  const lastCost = daily[daily.length - 1].cost;
  return el('div', { class: 'spark-wrap' },
    el('div', { class: 'spark-head' },
      el('span', {}, 'Daily spend (' + daily.length + 'd)'),
      el('span', { class: 'mono' }, 'last ' + money.format(lastCost) + ' · peak ' + money.format(maxCost))),
    svg);
}

const LABELS = { OK: 'On track', WARN: 'Warning', CRITICAL: 'Over budget', NONE: 'No budget' };

function projectCard(p) {
  const hasBudget = p.limit !== null;
  const level = hasBudget ? p.severity : 'NONE';
  const scale = 120;
  const fill = hasBudget ? Math.min(p.percentUsed, scale) / scale * 100 : 0;

  let editControls = null;
  if (isAdmin()) {
    const limitInput = el('input', {
      type: 'number',
      min: '1',
      step: '10',
      value: hasBudget ? p.limit : '',
      placeholder: 'monthly limit',
    });
    const save = () => act('Budget saved', () => api('/budgets/' + encodeURIComponent(p.project), {
      method: 'PUT',
      body: { limit: Number(limitInput.value), warnPercent: p.warnPercent || 80, criticalPercent: p.criticalPercent || 100 },
    }));
    const remove = () => act('Budget removed', () => api('/budgets/' + encodeURIComponent(p.project), { method: 'DELETE' }));
    editControls = el('div', { class: 'edit' },
      limitInput,
      el('button', { class: 'small', onclick: save }, hasBudget ? 'Update' : 'Set budget'),
      hasBudget && el('button', { class: 'small ghost danger', onclick: remove }, 'Remove'));
  }

  return el('article', { class: 'card sev-' + level },
    el('header', {}, el('h3', {}, p.project), el('span', { class: 'chip ' + level }, LABELS[level])),
    el('div', { class: 'amounts' },
      el('span', { class: 'big' }, money.format(p.spend)),
      el('span', { class: 'pct' }, hasBudget ? 'of ' + money.format(p.limit) + ' · ' + p.percentUsed.toFixed(1) + '%' : 'no budget set')),
    hasBudget && el('div', { class: 'bar' },
      el('div', { class: 'fill', style: 'width:' + fill + '%' }),
      el('div', { class: 'tick', style: 'left:' + (p.warnPercent / scale * 100) + '%' }),
      el('div', { class: 'tick', style: 'left:' + (p.criticalPercent / scale * 100) + '%' })),
    projectSparkline(p),
    p.overage > 0 && el('p', { class: 'note' }, el('b', {}, money.format(p.overage)), ' over the limit'),
    p.forecast !== null && el('p', { class: 'note' }, 'Projected ', el('b', {}, money.format(p.forecast)), ' by month end'),
    p.spikes.map((s) => el('p', { class: 'note spike' },
      'Spike on ' + s.day + ': ' + money.format(s.cost) + ' vs ' + money.format(s.baseline) + ' baseline (' + s.ratio.toFixed(1) + '×)')),
    p.topServices.length > 0 && el('ul', { class: 'services' },
      p.topServices.slice(0, 3).map((s) => el('li', {}, el('span', {}, s.service), el('span', {}, s.sharePercent.toFixed(1) + '%')))),
    editControls);
}

function renderProjects(state) {
  const holder = $('projects');
  if (holder.contains(document.activeElement) && document.activeElement.tagName === 'INPUT') return;
  if (state.projects.length === 0) {
    holder.replaceChildren(el('p', { class: 'empty' },
      isAdmin() ? 'No projects yet. Click "Load days 1–22" to start.' : 'No project spend reported yet.'));
    return;
  }
  holder.replaceChildren(...state.projects.map(projectCard));
}

function renderAlerts(state) {
  $('sim-fail').checked = !!state.simulateDeliveryFailure;
  $('live-sim').checked = !!state.liveSimulation;
  const list = $('alerts');
  if (state.alerts.length === 0) {
    list.replaceChildren(el('li', { class: 'empty' }, 'Nothing raised yet.'));
    return;
  }
  list.replaceChildren(...state.alerts.map((a) => el('li', {},
    el('span', { class: 'sev ' + a.severity }, a.severity), a.message,
    el('time', {}, new Date(a.raisedAt).toLocaleString()))));
}

function renderDlq(state) {
  if (!isAdmin()) return;
  const items = state.dlq || [];
  const replayBtn = $('replay-dlq');
  replayBtn.hidden = items.length === 0;
  replayBtn.textContent = 'Replay (' + items.length + ')';

  const list = $('dlq');
  if (items.length === 0) {
    list.replaceChildren(el('li', { class: 'empty' }, 'Queue empty.'));
    return;
  }
  list.replaceChildren(...items.map((d) => el('li', {},
    el('span', { class: 'sev FAIL' }, 'DLQ ×' + d.attempts),
    d.project + ' (' + d.severity + '): ' + d.reason,
    el('time', {}, new Date(d.lastFailedAt).toLocaleString()))));
}

function renderAudit(state) {
  if (!isAdmin()) return;
  const items = state.audit || [];
  const list = $('audit');
  if (items.length === 0) {
    list.replaceChildren(el('li', { class: 'empty' }, 'No audit events yet.'));
    return;
  }
  list.replaceChildren(...items.map((e) => {
    const cls = e.action.includes('DENIED') || e.action.includes('FAIL') || e.action.includes('DLQ') ? 'FAIL' : 'OK';
    return el('li', {},
      el('span', { class: 'sev ' + cls }, e.action),
      '[' + e.actor + '] ' + e.detail,
      el('time', {}, new Date(e.at).toLocaleString()));
  }));
}

async function refresh() {
  if (!currentUser) return;
  if (refreshInFlight) { refreshAgain = true; return; }
  refreshInFlight = true;
  const generation = viewGeneration;
  const month = selectedMonth;
  try {
    if (lastState && lastState.ingest.running && lastState.stateVersion !== undefined) {
      const progress = (await api('/ingest/status')).data;
      if (generation !== viewGeneration || month !== selectedMonth) { refreshAgain = !!currentUser; return; }
      if (progress.ingest.running && progress.stateVersion === lastState.stateVersion && progress.reportVersion === lastState.reportVersion && progress.mutationVersion === lastState.mutationVersion) {
        lastState = Object.assign({}, lastState, { ingest: progress.ingest, ledgerRecords: progress.ledgerRecords });
        renderMeta(lastState);
        renderIngest(lastState);
        return;
      }
    }
    const query = selectedMonth ? '?month=' + encodeURIComponent(selectedMonth) : '';
    const headers = lastEtag ? { 'If-None-Match': lastEtag } : {};
    const res = await api('/state' + query, { headers });
    if (generation !== viewGeneration || month !== selectedMonth) { refreshAgain = !!currentUser; return; }
    if (!res) {
      if (lastState) renderMeta(lastState);
      return;
    }
    const state = res.data;
    lastEtag = res.etag;
    const previous = lastState;
    lastState = state;
    nextCheckAt = Date.now() + state.nextCheckInSeconds * 1000;
    renderMeta(state);
    renderMonthSelector(state);
    renderIngest(state);
    if (!previous || state.reportVersion === undefined || previous.reportVersion !== state.reportVersion || previous.month !== state.month) {
      renderTiles(state);
      renderBudgetChart(state);
      renderServicesChart(state);
      renderProjects(state);
    }
    for (const [key, render] of [['alerts', renderAlerts], ['dlq', renderDlq], ['audit', renderAudit]]) {
      if (!previous || JSON.stringify(previous[key]) !== JSON.stringify(state[key]) ||
          previous.simulateDeliveryFailure !== state.simulateDeliveryFailure || previous.liveSimulation !== state.liveSimulation) render(state);
    }
  } catch (error) {
    if (generation === viewGeneration && month === selectedMonth) $('meta').textContent = 'server unreachable: ' + error.message;
  } finally {
    refreshInFlight = false;
    if (refreshAgain) { refreshAgain = false; queueMicrotask(refresh); }
  }
}

async function signIn(token) {
  const generation = ++viewGeneration;
  try {
    const response = await fetch('/api/session', { headers: { 'Authorization': 'Bearer ' + token }, cache: 'no-store' });
    if (generation !== viewGeneration) return;
    if (!response.ok) throw new Error('Access denied. Enter a configured access token; demo buttons require demo mode.');
    const session = await response.json();
    if (generation !== viewGeneration) return;
    const account = Object.values(ACCOUNTS).find((candidate) => candidate.role === session.role);
    if (!account) throw new Error('Unknown account role');
    $('login-error').hidden = true;
    $('login-pass').value = '';
    applySession(account, token);
  } catch (error) {
    if (generation !== viewGeneration) return;
    $('login-error').hidden = false;
    $('login-error').textContent = error.message;
  }
}

document.querySelectorAll('.preset').forEach((btn) => {
  btn.addEventListener('click', () => {
    const account = ACCOUNTS[btn.getAttribute('data-email')];
    if (account) signIn('mock-' + account.role.toLowerCase());
  });
});

$('login-form').addEventListener('submit', (event) => {
  event.preventDefault();
  const token = $('login-pass').value;
  if (token) signIn(token);
});

$('logout-btn').addEventListener('click', () => applySession(null));

$('demo-early').addEventListener('click', () => {
  selectedMonth = null;
  act('Demo loading', () => api('/demo', { method: 'POST', body: { fromDay: 1, toDay: 22, reset: true, live: true } }));
});
$('demo-late').addEventListener('click', () =>
  act('Demo loading', () => api('/demo', { method: 'POST', body: { fromDay: 23, toDay: 31, reset: false, live: true } })));
$('run-check').addEventListener('click', () => act('Check completed', () => api('/check', { method: 'POST' })));
$('reset').addEventListener('click', () => {
  selectedMonth = null;
  act('Reset', () => api('/reset', { method: 'POST' }));
});
$('month-select').addEventListener('change', (event) => {
  selectedMonth = event.target.value || null;
  lastEtag = null;
  refresh();
});
$('live-sim').addEventListener('change', (event) => {
  const enabled = event.target.checked;
  act(
    enabled ? 'Live usage stream enabled' : 'Live usage stream paused',
    () => api('/sim/live', { method: 'POST', body: { enabled } }),
    () => { event.target.checked = !enabled; }
  );
});
$('sim-fail').addEventListener('change', (event) => {
  const fail = event.target.checked;
  act(
    fail ? 'SNS outage simulation enabled' : 'SNS outage simulation disabled',
    () => api('/dlq/simulate', { method: 'POST', body: { fail } }),
    () => { event.target.checked = !fail; }
  );
});
$('replay-dlq').addEventListener('click', () =>
  act((d) => 'Replayed ' + d.replayed + ', failed ' + d.failed, () => api('/dlq/replay', { method: 'POST' })));
$('file-form').addEventListener('submit', (event) => {
  event.preventDefault();
  const path = $('file-path').value.trim();
  if (!path) { toast('Enter a file path first', true); return; }
  selectedMonth = null;
  act('Ingesting', () => api('/ingest/file', { method: 'POST', body: { path, reset: $('file-replace').checked } }));
});
$('file-browse').addEventListener('click', () => $('file-upload').click());
$('file-upload').addEventListener('change', async (event) => {
  const file = event.target.files[0];
  event.target.value = '';
  if (!file) return;
  selectedMonth = null;
  const reset = $('file-replace').checked;
  await act('Uploaded ' + file.name, () =>
    api('/ingest/upload?name=' + encodeURIComponent(file.name) + '&reset=' + reset, {
      method: 'POST',
      rawBody: file,
    }));
});

document.addEventListener('visibilitychange', () => {
  if (!document.hidden && currentUser) refresh();
});

// Credentials live only in memory; reload always requires authentication again.
applySession(null);

$('projects').addEventListener('focusout', () => {
  queueMicrotask(() => { if (currentUser && lastState && !$('projects').contains(document.activeElement)) renderProjects(lastState); });
});
