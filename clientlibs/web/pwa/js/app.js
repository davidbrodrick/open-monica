import { MonicaJsonClient } from './api.js';
import { TimeSeriesChartController } from './chart.js';
import {
  formatRelTimeIfApplicable,
  formatUtcFull,
  PLOT_STYLES,
  POLL_INTERVAL_PRESETS,
  SERIES_PALETTE,
  shortId,
  TIME_SPAN_PRESETS
} from './models.js';
import { buildPointTree, flattenTree, groupPoints } from './pointTree.js';
import { DEFAULT_GATEWAY_URL, store } from './store.js';

// Register Service Worker for offline shell & PWA installability
if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('./sw.js').catch(() => {});
  });
}

const state = {
  activeTab: 'tables',
  servers: store.loadServers(),
  activeServerId: store.loadActiveServerId(),
  connectionStatus: 'disconnected', // disconnected | connecting | connected | error
  connectionError: null,

  allPointNames: [],
  allPointNamesSet: new Set(),
  metadataCache: {},
  activeAlarms: [],
  alarmSinceCache: {}, // pointName -> { status: 'loading'|'found'|'before_window'|'unknown', sinceMs: number|null }

  pointTables: [],
  activeTableId: '',
  tableSamples: {},
  tableLastUpdatedMs: 0,
  tablePollIntervalMs: 10000,
  tablePolling: false,
  tableError: null,

  timeSeriesList: [],
  activeTimeSeriesId: '',
  seriesData: {},
  seriesLoading: false,
  seriesError: null,
  seriesLastUpdatedMs: 0,
  scrubReadout: null,

  pointQuery: '',
  expandedPaths: new Set(),
  dropdownOpen: false,

  theme: store.loadTheme()
};

let dataSource = null;
let tablePollTimer = null;
let seriesPollTimer = null;
let alarmPollTimer = null;
let chartController = null;

const mainEl = document.getElementById('main-content');
const statusDotEl = document.getElementById('status-dot');
const activeServerNameEl = document.getElementById('active-server-name');
const alarmBadgeBtn = document.getElementById('alarm-badge-btn');
const alarmBadgeCount = document.getElementById('alarm-badge-count');
const themeToggleBtn = document.getElementById('theme-toggle-btn');
const modalBackdrop = document.getElementById('modal-backdrop');
const modalCard = document.getElementById('modal-card');

function getActiveServer() {
  return state.servers.find((s) => s.id === state.activeServerId) || state.servers[0] || null;
}

function getActiveTable() {
  return state.pointTables.find((t) => t.id === state.activeTableId) || state.pointTables[0] || null;
}

function getActiveTimeSeries() {
  return state.timeSeriesList.find((t) => t.id === state.activeTimeSeriesId) || state.timeSeriesList[0] || null;
}

function applyTheme() {
  if (state.theme === 'light' || state.theme === 'dark') {
    document.documentElement.setAttribute('data-theme', state.theme);
  } else {
    document.documentElement.removeAttribute('data-theme');
  }
}

themeToggleBtn.addEventListener('click', () => {
  const next = state.theme === 'dark' ? 'light' : 'dark';
  state.theme = next;
  store.saveTheme(next);
  applyTheme();
  if (chartController) chartController.draw();
});

alarmBadgeBtn.addEventListener('click', () => {
  setActiveTab('alarms');
});

document.querySelectorAll('.nav-item').forEach((btn) => {
  btn.addEventListener('click', () => setActiveTab(btn.dataset.tab));
});

modalBackdrop.addEventListener('click', (e) => {
  if (e.target === modalBackdrop) closeModal();
});

function setActiveTab(tab) {
  state.dropdownOpen = false;
  state.activeTab = tab;
  mainEl.scrollTop = 0;
  document.querySelectorAll('.nav-item').forEach((b) => {
    b.classList.toggle('active', b.dataset.tab === tab);
  });
  render();
}

function updateTopBar() {
  const srv = getActiveServer();
  statusDotEl.className = `status-dot ${state.connectionStatus}`;
  activeServerNameEl.textContent = srv ? srv.name : 'No Server';
  if (state.activeAlarms.length > 0) {
    alarmBadgeBtn.classList.remove('hidden');
    alarmBadgeCount.textContent = String(state.activeAlarms.length);
  } else {
    alarmBadgeBtn.classList.add('hidden');
  }
}

function stopPolling() {
  clearInterval(tablePollTimer);
  clearInterval(seriesPollTimer);
  clearInterval(alarmPollTimer);
  tablePollTimer = null;
  seriesPollTimer = null;
  alarmPollTimer = null;
}

async function connectToActiveServer() {
  stopPolling();
  if (dataSource) {
    await dataSource.disconnect().catch(() => {});
  }
  const srv = getActiveServer();
  if (!srv) {
    state.connectionStatus = 'disconnected';
    render();
    return;
  }

  state.connectionStatus = 'connecting';
  state.connectionError = null;
  state.scrubReadout = null;
  const setups = await store.loadServerSetups(srv);
  state.pointTables = setups.tables;
  const savedTableId = store.loadActiveTableId(srv.id);
  state.activeTableId = setups.tables.some((t) => t.id === savedTableId)
    ? savedTableId
    : setups.tables[0]?.id || '';

  state.timeSeriesList = setups.graphs;
  const savedSeriesId = store.loadActiveTimeSeriesId(srv.id);
  state.activeTimeSeriesId = setups.graphs.some((g) => g.id === savedSeriesId)
    ? savedSeriesId
    : setups.graphs[0]?.id || '';
  updateTopBar();
  render();

  dataSource = new MonicaJsonClient(
    srv.gatewayUrl || DEFAULT_GATEWAY_URL,
    srv.serverHost
  );

  try {
    const names = await dataSource.connect();
    state.allPointNames = names;
    state.allPointNamesSet = new Set(names);
    state.connectionStatus = 'connected';
    state.connectionError = null;
    updateTopBar();
    render();

    startPolling();
  } catch (err) {
    state.connectionStatus = 'error';
    state.connectionError = err?.message || 'Connection failed';
    updateTopBar();
    render();
  }
}

function startPolling() {
  stopPolling();
  pollActiveTable();
  tablePollTimer = setInterval(pollActiveTable, state.tablePollIntervalMs);

  loadActiveTimeSeries();
  seriesPollTimer = setInterval(() => {
    const active = getActiveTimeSeries();
    if (active && active.isLive && state.activeTab === 'graphs') {
      loadActiveTimeSeries(true);
    }
  }, 10000);

  pollAlarms();
  alarmPollTimer = setInterval(pollAlarms, 10000);
}

async function ensureMetadata(pointNames) {
  if (!dataSource) return;
  const missing = pointNames.filter((p) => !state.metadataCache[p]);
  if (missing.length === 0) return;
  try {
    const details = await dataSource.fetchDetails(missing);
    Object.assign(state.metadataCache, details);
  } catch (_) {
    // Non-fatal
  }
}

async function pollActiveTable() {
  if (!dataSource || state.connectionStatus !== 'connected') return;
  if (state.dropdownOpen || state.tablePolling) return;
  const table = getActiveTable();
  if (!table) return;

  const fullPoints = [];
  for (const pt of table.points) {
    if (pt === '-') continue;
    for (const src of table.sources) {
      if ((table.hiddenSources || []).includes(src)) continue;
      const full = `${src}.${pt}`;
      if (state.allPointNamesSet.size === 0 || state.allPointNamesSet.has(full)) {
        fullPoints.push(full);
      }
    }
  }
  if (fullPoints.length === 0) return;

  state.tablePolling = true;
  try {
    await ensureMetadata(fullPoints);
    const samples = await dataSource.poll2(fullPoints, state.metadataCache);
    state.tableSamples = { ...state.tableSamples, ...samples };
    state.tableLastUpdatedMs = Date.now();
    state.tableError = null;
    if (state.activeTab === 'tables' && !state.dropdownOpen) render();
  } catch (err) {
    state.tableError = err?.message || 'Poll failed';
    state.connectionError = state.tableError;
    if (state.activeTab === 'tables' && !state.dropdownOpen) render();
  } finally {
    state.tablePolling = false;
  }
}

async function loadActiveTimeSeries(silent = false) {
  if (!dataSource || state.connectionStatus !== 'connected') return;
  const cfg = getActiveTimeSeries();
  if (!cfg || cfg.pointNames.length === 0) return;

  if (!silent) {
    state.seriesLoading = true;
    state.seriesError = null;
    if (state.activeTab === 'graphs') render();
  }

  try {
    await ensureMetadata(cfg.pointNames);
    const nextData = {};
    await Promise.all(
      cfg.pointNames.map(async (pt) => {
        if (!cfg.isLive && cfg.customStartMillis && cfg.customEndMillis) {
          nextData[pt] = await dataSource.fetchBetween(pt, cfg.customStartMillis, cfg.customEndMillis);
        } else {
          nextData[pt] = await dataSource.fetchSince(pt, 0, cfg.spanMillis);
        }
      })
    );
    state.seriesData = nextData;
    state.seriesLoading = false;
    state.seriesLastUpdatedMs = Date.now();
    if (state.activeTab === 'graphs' && !state.dropdownOpen) {
      if (chartController) {
        chartController.setData(cfg, state.seriesData);
      } else {
        render();
      }
    }
  } catch (err) {
    state.seriesLoading = false;
    state.seriesError = err?.message || 'Failed to load series';
    if (state.activeTab === 'graphs') render();
  }
}

async function pollAlarms() {
  if (!dataSource || state.connectionStatus !== 'connected') return;
  try {
    const alarms = await dataSource.fetchAlarms();
    state.activeAlarms = alarms;
    await ensureMetadata(alarms.map((a) => a.pointName));
    const activeNames = new Set(alarms.map((a) => a.pointName));
    for (const key of Object.keys(state.alarmSinceCache)) {
      if (!activeNames.has(key)) delete state.alarmSinceCache[key];
    }
    updateTopBar();
    if (state.activeTab === 'alarms') {
      render();
      resolveAlarmStartTimes(alarms);
    } else {
      resolveAlarmStartTimes(alarms);
    }
  } catch (_) {
    // Non-fatal
  }
}

const ALARM_LOOKBACK_24H_MS = 24 * 60 * 60 * 1000;
const ALARM_LOOKBACK_7D_MS = 7 * 24 * 60 * 60 * 1000;

function findAlarmBecameActive(samples) {
  const valid = (samples || [])
    .filter((s) => s.timestampMillis > 0)
    .sort((a, b) => a.timestampMillis - b.timestampMillis);
  if (valid.length === 0) return { status: 'unknown', sinceMs: null };

  // Walk backwards from the most recent sample to find the start of the current alarm run
  let idx = valid.length - 1;
  if (!valid[idx].isAlarm) {
    // Latest archived sample isn't alarmed yet; find most recent alarmed sample if any
    while (idx >= 0 && !valid[idx].isAlarm) idx--;
    if (idx < 0) return { status: 'unknown', sinceMs: null };
  }
  while (idx > 0 && valid[idx - 1].isAlarm) {
    idx--;
  }
  if (idx === 0) {
    return { status: 'before_window', sinceMs: valid[0].timestampMillis };
  }
  return { status: 'found', sinceMs: valid[idx].timestampMillis };
}

async function resolveAlarmStartTimes(alarms, force = false) {
  if (!dataSource || state.connectionStatus !== 'connected') return;
  const targets = (alarms || []).filter((a) => {
    if (!a.pointName) return false;
    if (force) return true;
    return !state.alarmSinceCache[a.pointName];
  });
  if (targets.length === 0) return;

  for (const a of targets) {
    state.alarmSinceCache[a.pointName] = { status: 'loading', sinceMs: null };
  }
  if (state.activeTab === 'alarms') render();

  await Promise.all(
    targets.map(async (a) => {
      try {
        let samples = await dataSource.fetchSince(a.pointName, 0, ALARM_LOOKBACK_24H_MS, 500);
        let res = findAlarmBecameActive(samples);
        if (res.status === 'before_window') {
          const wider = await dataSource.fetchSince(a.pointName, 0, ALARM_LOOKBACK_7D_MS, 500);
          const widerRes = findAlarmBecameActive(wider);
          if (widerRes.status !== 'unknown') res = widerRes;
        }
        state.alarmSinceCache[a.pointName] = res;
      } catch (_) {
        state.alarmSinceCache[a.pointName] = { status: 'unknown', sinceMs: null };
      }
      if (state.activeTab === 'alarms') render();
    })
  );
}

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function render() {
  updateTopBar();

  if (state.activeTab !== 'graphs' && chartController) {
    chartController.destroy();
    chartController = null;
  }

  switch (state.activeTab) {
    case 'tables':
      renderTablesTab();
      break;
    case 'graphs':
      renderGraphsTab();
      break;
    case 'points':
      renderPointsTab();
      break;
    case 'alarms':
      renderAlarmsTab();
      break;
    case 'servers':
      renderServersTab();
      break;
  }
}

function renderTablesTab() {
  const active = getActiveTable();
  const prevMainScrollTop = mainEl.scrollTop;
  const prevTableScroll = mainEl.querySelector('.table-scroll');
  const prevTableScrollTop = prevTableScroll ? prevTableScroll.scrollTop : 0;
  const prevTableScrollLeft = prevTableScroll ? prevTableScroll.scrollLeft : 0;
  const preserveScroll = prevTableScroll && prevTableScroll.dataset.tableId === (active?.id || '');

  const optionsHtml = state.pointTables
    .map(
      (t) =>
        `<option value="${escapeHtml(t.id)}" ${t.id === active?.id ? 'selected' : ''}>${escapeHtml(t.title)}</option>`
    )
    .join('');

  const pollChips = POLL_INTERVAL_PRESETS.map(
    (p) =>
      `<button class="chip ${p.ms === state.tablePollIntervalMs ? 'selected' : ''}" data-poll-ms="${p.ms}">${p.label}</button>`
  ).join('');

  let tableHtml = '<div class="card meta-text">No Point Table selected.</div>';
  if (active) {
    const visibleSources = active.sources.filter((s) => !(active.hiddenSources || []).includes(s));
    const headCols = visibleSources.map((s) => `<th>${escapeHtml(s.toUpperCase())}</th>`).join('');
    const rowsHtml = active.points
      .map((pt) => {
        if (pt === '-') {
          return `<tr class="spacer-row"><td colspan="${visibleSources.length + 2}"></td></tr>`;
        }
        let units = '';
        let description = '';
        const cells = visibleSources
          .map((src) => {
            const full = `${src}.${pt}`;
            const sample = state.tableSamples[full];
            const meta = state.metadataCache[full];
            if (!units && (sample?.units || meta?.units)) {
              units = sample?.units || meta?.units || '';
            }
            if (!description && meta?.description) {
              description = meta.description;
            }
            if (!sample || sample.isMissing) {
              return `<td class="cell-val cell-stale">?</td>`;
            }
            const cls = sample.isAlarm ? 'cell-val cell-alarm' : 'cell-val';
            const displayVal = formatRelTimeIfApplicable(sample.rawValue);
            return `<td class="${cls}">${escapeHtml(displayVal)}</td>`;
          })
          .join('');
        const label = description || pt;
        return `<tr><td class="col-point" data-inspect-point="${escapeHtml(pt)}" title="${escapeHtml(pt)}">${escapeHtml(label)}</td>${cells}<td class="col-units">${escapeHtml(units)}</td></tr>`;
      })
      .join('');

    tableHtml = `
      <div class="table-scroll" data-table-id="${escapeHtml(active.id)}">
        <table class="monica-table">
          <thead>
            <tr>
              <th class="col-point">Point</th>
              ${headCols}
              <th>Units</th>
            </tr>
          </thead>
          <tbody>${rowsHtml}</tbody>
        </table>
      </div>
    `;
  }

  mainEl.innerHTML = `
    <div class="chip-bar">
      <select id="table-select" class="select" style="flex:1; min-width:0">
        ${optionsHtml || '<option value="">No tables</option>'}
      </select>
      <button id="new-table-btn" class="btn small">+ Table</button>
    </div>
    <div class="toolbar">
      <div class="toolbar-group">
        ${pollChips}
      </div>
      <div class="toolbar-group">
        ${
          state.tableError
            ? `<span class="meta-text" style="color:var(--error)">${escapeHtml(state.tableError)}</span>`
            : `<span class="meta-text">${state.tableLastUpdatedMs ? formatUtcFull(state.tableLastUpdatedMs) : 'Waiting...'}</span>`
        }
        ${active ? `<button id="edit-table-btn" class="btn small">Edit</button>` : ''}
        ${active ? `<button id="del-table-btn" class="btn small danger">Delete</button>` : ''}
      </div>
    </div>
    ${tableHtml}
  `;

  if (preserveScroll) {
    mainEl.scrollTop = prevMainScrollTop;
    const nextTableScroll = mainEl.querySelector('.table-scroll');
    if (nextTableScroll) {
      nextTableScroll.scrollTop = prevTableScrollTop;
      nextTableScroll.scrollLeft = prevTableScrollLeft;
    }
  }

  const tableSelect = document.getElementById('table-select');
  tableSelect?.addEventListener('pointerdown', () => {
    state.dropdownOpen = true;
  });
  tableSelect?.addEventListener('focus', () => {
    state.dropdownOpen = true;
  });
  tableSelect?.addEventListener('blur', () => {
    if (state.dropdownOpen) {
      state.dropdownOpen = false;
      pollActiveTable();
    }
  });
  tableSelect?.addEventListener('change', (e) => {
    state.dropdownOpen = false;
    state.activeTableId = e.target.value;
    store.saveActiveTableId(state.activeServerId, state.activeTableId);
    pollActiveTable();
    render();
  });
  mainEl.querySelectorAll('[data-poll-ms]').forEach((b) =>
    b.addEventListener('click', () => {
      state.tablePollIntervalMs = Number(b.dataset.pollMs);
      startPolling();
      render();
    })
  );
  mainEl.querySelectorAll('[data-inspect-point]').forEach((td) =>
    td.addEventListener('click', () => {
      const pt = td.dataset.inspectPoint;
      const activeTbl = getActiveTable();
      if (activeTbl) showPointInspectModal(pt, activeTbl.sources);
    })
  );
  document.getElementById('new-table-btn')?.addEventListener('click', () => {
    showTableEditorModal({
      id: shortId('table'),
      title: 'New Table',
      sources: ['ca01', 'ca02'],
      points: ['ant.az', 'ant.el'],
      hiddenSources: []
    });
  });
  document.getElementById('edit-table-btn')?.addEventListener('click', () => {
    if (active) showTableEditorModal({ ...active });
  });
  document.getElementById('del-table-btn')?.addEventListener('click', () => {
    if (!active) return;
    state.pointTables = state.pointTables.filter((t) => t.id !== active.id);
    state.activeTableId = state.pointTables[0]?.id || '';
    store.savePointTables(state.activeServerId, state.pointTables);
    store.saveActiveTableId(state.activeServerId, state.activeTableId);
    render();
  });
}

function renderGraphsTab() {
  const active = getActiveTimeSeries();
  const optionsHtml = state.timeSeriesList
    .map(
      (cfg) =>
        `<option value="${escapeHtml(cfg.id)}" ${cfg.id === active?.id ? 'selected' : ''}>${escapeHtml(cfg.title)}</option>`
    )
    .join('');

  const spanHtml = TIME_SPAN_PRESETS.map(
    (p) =>
      `<button class="chip ${active?.spanMillis === p.ms ? 'selected' : ''}" data-span-ms="${p.ms}">${p.label}</button>`
  ).join('');

  const styleHtml = PLOT_STYLES.map(
    (s) =>
      `<button class="chip ${active?.plotStyle === s.id ? 'selected' : ''}" data-plot-style="${s.id}">${s.label}</button>`
  ).join('');

  const legendHtml = (active?.pointNames || [])
    .map((pt, idx) => {
      const color = SERIES_PALETTE[idx % SERIES_PALETTE.length];
      const label = state.metadataCache[pt]?.description || pt;
      return `<span class="legend-item" title="${escapeHtml(pt)}"><span class="legend-swatch" style="background:${color}"></span>${escapeHtml(label)}</span>`;
    })
    .join('');

  const scrubHtml = state.scrubReadout
    ? `<div class="scrub-banner">
        <strong>${formatUtcFull(state.scrubReadout.timestampMillis)}</strong>
        <div>${state.scrubReadout.values
          .map(
            (v) =>
              `<span style="margin-right:10px" title="${escapeHtml(v.pointName)}">${escapeHtml(state.metadataCache[v.pointName]?.description || v.pointName)}: <strong class="mono">${escapeHtml(v.sample ? v.sample.rawValue : '--')}</strong></span>`
          )
          .join('')}</div>
      </div>`
    : '';

  mainEl.innerHTML = `
    <div class="chip-bar">
      <select id="series-select" class="select" style="flex:1; min-width:0">
        ${optionsHtml || '<option value="">No graphs</option>'}
      </select>
      <button id="new-series-btn" class="btn small">+ Graph</button>
    </div>
    ${
      active
        ? `
      <div class="toolbar">
        <div class="toolbar-group">
          <button id="toggle-live-btn" class="btn small ${active.isLive ? 'primary' : ''}">${active.isLive ? '⏸ Live' : '▶ Paused'}</button>
          <button id="refresh-series-btn" class="btn small">↻ Refresh</button>
          <button id="toggle-zero-btn" class="chip ${active.includeZero ? 'selected' : ''}">0-base</button>
        </div>
        <div class="toolbar-group">
          <button id="edit-series-btn" class="btn small">Edit</button>
          <button id="del-series-btn" class="btn small danger">Delete</button>
        </div>
      </div>
      <div class="chip-bar">${spanHtml} ${styleHtml}</div>
      ${scrubHtml}
      <div class="chart-card">
        ${state.seriesError ? `<div class="meta-text" style="color:var(--error)">${escapeHtml(state.seriesError)}</div>` : ''}
        <div class="chart-canvas-wrap">
          <canvas id="ts-canvas" class="chart-canvas"></canvas>
        </div>
        <div class="legend-list">${legendHtml}</div>
      </div>
    `
        : '<div class="card meta-text">No Time Series configured.</div>'
    }
  `;

  const seriesSelect = document.getElementById('series-select');
  seriesSelect?.addEventListener('pointerdown', () => {
    state.dropdownOpen = true;
  });
  seriesSelect?.addEventListener('focus', () => {
    state.dropdownOpen = true;
  });
  seriesSelect?.addEventListener('blur', () => {
    if (state.dropdownOpen) {
      state.dropdownOpen = false;
    }
  });
  seriesSelect?.addEventListener('change', (e) => {
    state.dropdownOpen = false;
    state.activeTimeSeriesId = e.target.value;
    store.saveActiveTimeSeriesId(state.activeServerId, state.activeTimeSeriesId);
    state.scrubReadout = null;
    loadActiveTimeSeries();
    render();
  });
  mainEl.querySelectorAll('[data-span-ms]').forEach((b) =>
    b.addEventListener('click', () => {
      if (!active) return;
      updateActiveSeries({ spanMillis: Number(b.dataset.spanMs), isLive: true });
    })
  );
  mainEl.querySelectorAll('[data-plot-style]').forEach((b) =>
    b.addEventListener('click', () => {
      if (!active) return;
      updateActiveSeries({ plotStyle: b.dataset.plotStyle }, false);
    })
  );

  document.getElementById('toggle-live-btn')?.addEventListener('click', () => {
    if (active) updateActiveSeries({ isLive: !active.isLive });
  });
  document.getElementById('toggle-zero-btn')?.addEventListener('click', () => {
    if (active) updateActiveSeries({ includeZero: !active.includeZero }, false);
  });
  document.getElementById('refresh-series-btn')?.addEventListener('click', () => loadActiveTimeSeries());
  document.getElementById('new-series-btn')?.addEventListener('click', () => {
    showSeriesEditorModal({
      id: shortId('ts'),
      title: 'New Graph',
      pointNames: state.allPointNames.slice(0, 2),
      spanMillis: 15 * 60 * 1000,
      isLive: true,
      autoScale: true,
      includeZero: false,
      manualMinY: null,
      manualMaxY: null,
      plotStyle: 'LINES',
      yAxisLabel: '',
      markers: []
    });
  });
  document.getElementById('edit-series-btn')?.addEventListener('click', () => {
    if (active) showSeriesEditorModal({ ...active });
  });
  document.getElementById('del-series-btn')?.addEventListener('click', () => {
    if (!active) return;
    state.timeSeriesList = state.timeSeriesList.filter((s) => s.id !== active.id);
    state.activeTimeSeriesId = state.timeSeriesList[0]?.id || '';
    store.saveTimeSeries(state.activeServerId, state.timeSeriesList);
    store.saveActiveTimeSeriesId(state.activeServerId, state.activeTimeSeriesId);
    loadActiveTimeSeries();
    render();
  });

  const canvas = document.getElementById('ts-canvas');
  if (canvas && active) {
    chartController = new TimeSeriesChartController(canvas, (readout) => {
      state.scrubReadout = readout;
      const existing = mainEl.querySelector('.scrub-banner');
      if (!readout && existing) existing.remove();
      else if (readout) renderGraphsTab();
    });
    chartController.setData(active, state.seriesData);
  }
}

function updateActiveSeries(patch, reload = true) {
  const active = getActiveTimeSeries();
  if (!active) return;
  const updated = { ...active, ...patch };
  state.timeSeriesList = state.timeSeriesList.map((s) => (s.id === updated.id ? updated : s));
  store.saveTimeSeries(state.activeServerId, state.timeSeriesList);
  if (reload) loadActiveTimeSeries();
  render();
}

function renderPointsTab() {
  const grouped = groupPoints(state.allPointNames);
  const tree = buildPointTree(grouped, state.pointQuery);
  const isSearching = state.pointQuery.trim().length > 0;
  const rows = flattenTree(tree, state.expandedPaths, isSearching);

  const rowsHtml = rows
    .map(({ node, depth, hasChildren, expanded }) => {
      const indent = 12 + depth * 18;
      if (hasChildren) {
        return `<div class="tree-row" style="padding-left:${indent}px" data-toggle-path="${escapeHtml(node.path)}">
          <div class="tree-left">
            <span>${expanded ? '▾' : '▸'}</span>
            <span class="tree-label">${escapeHtml(node.segment)}</span>
          </div>
        </div>`;
      }
      const gp = node.leaf;
      const fullList = gp ? gp.sources.map((s) => `${s}.${gp.pointName}`) : [node.path];
      return `<div class="tree-row" style="padding-left:${indent}px">
        <div class="tree-left">
          <span class="tree-label">${escapeHtml(node.segment)}</span>
          <span class="meta-text">(${gp ? gp.sources.length : 1})</span>
        </div>
        <div class="tree-actions">
          <button class="btn small" data-plot-leaf="${escapeHtml(gp ? gp.pointName : node.path)}" data-leaf-sources="${escapeHtml((gp?.sources || []).join(','))}">Plot</button>
          <button class="btn small" data-table-leaf="${escapeHtml(gp ? gp.pointName : node.path)}" data-leaf-sources="${escapeHtml((gp?.sources || []).join(','))}">+ Table</button>
        </div>
      </div>`;
    })
    .join('');

  mainEl.innerHTML = `
    <div class="search-box">
      <input id="point-search-input" class="input" type="search" placeholder="Filter ${state.allPointNames.length} points..." value="${escapeHtml(state.pointQuery)}" />
    </div>
    <div class="card" style="padding:0; overflow:hidden">
      ${rowsHtml || '<div class="card meta-text" style="border:none">No matching points.</div>'}
    </div>
  `;

  const searchInput = document.getElementById('point-search-input');
  searchInput?.addEventListener('input', (e) => {
    state.pointQuery = e.target.value;
    renderPointsTab();
    const el = document.getElementById('point-search-input');
    if (el) {
      el.focus();
      el.setSelectionRange(el.value.length, el.value.length);
    }
  });

  mainEl.querySelectorAll('[data-toggle-path]').forEach((row) =>
    row.addEventListener('click', () => {
      const p = row.dataset.togglePath;
      if (state.expandedPaths.has(p)) state.expandedPaths.delete(p);
      else state.expandedPaths.add(p);
      renderPointsTab();
    })
  );

  mainEl.querySelectorAll('[data-plot-leaf]').forEach((btn) =>
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      const pt = btn.dataset.plotLeaf;
      const srcs = btn.dataset.leafSources ? btn.dataset.leafSources.split(',').filter(Boolean) : [];
      const fullNames = srcs.length > 0 ? srcs.map((s) => `${s}.${pt}`) : [pt];
      plotPointsAsNewGraph(pt, fullNames);
    })
  );

  mainEl.querySelectorAll('[data-table-leaf]').forEach((btn) =>
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      const pt = btn.dataset.tableLeaf;
      const srcs = btn.dataset.leafSources ? btn.dataset.leafSources.split(',').filter(Boolean) : [];
      showAddPointToTableModal(pt, srcs);
    })
  );
}

function plotPointsAsNewGraph(title, pointNames) {
  const newCfg = {
    id: shortId('ts'),
    title,
    pointNames: pointNames.slice(0, 8),
    spanMillis: 15 * 60 * 1000,
    isLive: true,
    autoScale: true,
    includeZero: false,
    manualMinY: null,
    manualMaxY: null,
    plotStyle: 'LINES',
    yAxisLabel: '',
    markers: []
  };
  state.timeSeriesList = [...state.timeSeriesList, newCfg];
  state.activeTimeSeriesId = newCfg.id;
  store.saveTimeSeries(state.activeServerId, state.timeSeriesList);
  store.saveActiveTimeSeriesId(state.activeServerId, state.activeTimeSeriesId);
  setActiveTab('graphs');
  loadActiveTimeSeries();
}

function renderAlarmsTab() {
  const prevMainScrollTop = mainEl.scrollTop;
  const alarms = state.activeAlarms || [];
  const cardsHtml = alarms
    .map((a) => {
      const info = state.alarmSinceCache[a.pointName];
      let sinceText = 'Checking history...';
      if (info) {
        if (info.status === 'found' && info.sinceMs) {
          sinceText = formatUtcFull(info.sinceMs);
        } else if (info.status === 'before_window' && info.sinceMs) {
          sinceText = `Before ${formatUtcFull(info.sinceMs)}`;
        } else if (info.status === 'unknown') {
          sinceText = 'Not found in recent history';
        }
      }
      const flags = [
        `P${a.priority}`,
        a.acknowledged ? 'Ack' : null,
        a.shelved ? 'Shelved' : null
      ]
        .filter(Boolean)
        .join(' • ');

      const alarmLabel = state.metadataCache[a.pointName]?.description || a.pointName;
      return `<div class="card" style="border-left: 4px solid var(--error)">
        <div style="display:flex; justify-content:space-between; align-items:flex-start; gap:8px">
          <div style="min-width:0">
            <div style="font-weight:700" title="${escapeHtml(a.pointName)}">${escapeHtml(alarmLabel)}</div>
            ${alarmLabel !== a.pointName ? `<div class="meta-text mono" style="word-break:break-all">${escapeHtml(a.pointName)}</div>` : ''}
            <div class="meta-text" style="margin-top:4px">Active since: <strong>${escapeHtml(sinceText)}</strong></div>
            <div class="meta-text" style="margin-top:2px">${escapeHtml(flags)}</div>
            ${a.guidance ? `<div class="meta-text" style="margin-top:4px">${escapeHtml(a.guidance)}</div>` : ''}
          </div>
          <button class="btn small" data-plot-alarm="${escapeHtml(a.pointName)}">Plot</button>
        </div>
      </div>`;
    })
    .join('');

  mainEl.innerHTML = `
    <div class="toolbar" style="padding-top:8px">
      <strong>${alarms.length} Active Alarm${alarms.length === 1 ? '' : 's'}</strong>
      <button id="refresh-alarms-btn" class="btn small">↻ Refresh</button>
    </div>
    ${cardsHtml || '<div class="card meta-text">No active alarms.</div>'}
  `;

  mainEl.scrollTop = prevMainScrollTop;

  document.getElementById('refresh-alarms-btn')?.addEventListener('click', async () => {
    await pollAlarms();
    await resolveAlarmStartTimes(state.activeAlarms, true);
  });

  mainEl.querySelectorAll('[data-plot-alarm]').forEach((btn) =>
    btn.addEventListener('click', () => {
      const pt = btn.dataset.plotAlarm;
      if (pt) plotPointsAsNewGraph(pt, [pt]);
    })
  );
}

function renderServersTab() {
  const srv = getActiveServer();
  let statusLine = 'Disconnected';
  if (state.connectionStatus === 'connected') {
    statusLine = `Connected to ${srv?.name || ''} (${state.allPointNames.length} points)`;
  } else if (state.connectionStatus === 'connecting') {
    statusLine = `Connecting to ${srv?.serverHost || ''} via ${srv?.gatewayUrl || ''}...`;
  } else if (state.connectionStatus === 'error') {
    statusLine = `Error: ${state.connectionError || 'Connection failed'}`;
  }

  const listHtml = state.servers
    .map((s) => {
      const isSelected = s.id === srv?.id;
      return `<div class="card" style="display:flex; justify-content:space-between; align-items:center; gap:10px; ${isSelected ? 'border-color:var(--primary)' : ''}">
        <div style="min-width:0; cursor:pointer; flex:1" data-select-server="${escapeHtml(s.id)}">
          <div style="font-weight:700">${escapeHtml(s.name)} ${isSelected ? '✓' : ''}</div>
          <div class="meta-text mono">${escapeHtml(s.serverHost)} → ${escapeHtml(s.gatewayUrl || DEFAULT_GATEWAY_URL)}</div>
        </div>
        <div class="toolbar-group">
          <button class="btn small" data-edit-server="${escapeHtml(s.id)}">Edit</button>
          ${state.servers.length > 1 ? `<button class="btn small danger" data-del-server="${escapeHtml(s.id)}">Delete</button>` : ''}
        </div>
      </div>`;
    })
    .join('');

  mainEl.innerHTML = `
    <div class="card">
      <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:6px">
        <strong>Connection Status</strong>
        <button id="reconnect-btn" class="btn small">↻ Reconnect</button>
      </div>
      <div style="${state.connectionStatus === 'error' ? 'color:var(--error)' : ''}">${escapeHtml(statusLine)}</div>
      <div class="meta-text" style="margin-top:6px">Connects via Apache CGI <span class="mono">monicainterface_json.pl</span>.</div>
    </div>
    <div class="toolbar" style="padding-top:8px">
      <strong>Saved Servers</strong>
      <div class="toolbar-group">
        <button
          id="clear-config-btn"
          class="btn danger small"
          title="Clears all custom tables, graphs, and servers that you have created and restores the defaults."
        >Clear local configuration</button>
        <button id="add-server-btn" class="btn primary small">+ Add Server</button>
      </div>
    </div>
    ${listHtml}
  `;

  document.getElementById('reconnect-btn')?.addEventListener('click', () => connectToActiveServer());
  document.getElementById('clear-config-btn')?.addEventListener('click', () => showClearConfigModal());
  document.getElementById('add-server-btn')?.addEventListener('click', () => showServerEditorModal(null));
  mainEl.querySelectorAll('[data-select-server]').forEach((el) =>
    el.addEventListener('click', () => {
      state.activeServerId = el.dataset.selectServer;
      store.saveActiveServerId(state.activeServerId);
      state.tableSamples = {};
      state.seriesData = {};
      state.allPointNames = [];
      state.allPointNamesSet = new Set();
      state.metadataCache = {};
      state.activeAlarms = [];
      state.alarmSinceCache = {};
      connectToActiveServer();
    })
  );
  mainEl.querySelectorAll('[data-edit-server]').forEach((btn) =>
    btn.addEventListener('click', () => {
      const target = state.servers.find((s) => s.id === btn.dataset.editServer);
      if (target) showServerEditorModal(target);
    })
  );
  mainEl.querySelectorAll('[data-del-server]').forEach((btn) =>
    btn.addEventListener('click', () => {
      if (state.servers.length <= 1) return;
      const id = btn.dataset.delServer;
      const wasActive = state.activeServerId === id;
      state.servers = state.servers.filter((s) => s.id !== id);
      store.saveServers(state.servers);
      if (wasActive) {
        state.activeServerId = state.servers[0]?.id || '';
        store.saveActiveServerId(state.activeServerId);
        connectToActiveServer();
      } else {
        render();
      }
    })
  );
}

// --- Modals ---
function openModal(html) {
  modalCard.innerHTML = html;
  modalBackdrop.classList.remove('hidden');
}

function closeModal() {
  modalBackdrop.classList.add('hidden');
  modalCard.innerHTML = '';
}

function showPointInspectModal(pointName, sources) {
  const firstFull = sources[0] ? `${sources[0]}.${pointName}` : pointName;
  const meta = state.metadataCache[firstFull];
  openModal(`
    <h3 class="modal-title mono">${escapeHtml(pointName)}</h3>
    <div class="meta-text">${escapeHtml(meta?.description || 'No description available')}</div>
    <div class="meta-text">Units: <strong>${escapeHtml(meta?.units || '--')}</strong> • Update: ${meta?.periodSeconds || '?'}s</div>
    <div class="modal-actions">
      <button id="inspect-plot-btn" class="btn primary">Plot All Sources</button>
      <button id="inspect-close-btn" class="btn">Close</button>
    </div>
  `);
  document.getElementById('inspect-close-btn').addEventListener('click', closeModal);
  document.getElementById('inspect-plot-btn').addEventListener('click', () => {
    closeModal();
    plotPointsAsNewGraph(
      pointName,
      sources.map((s) => `${s}.${pointName}`)
    );
  });
}

function showTableEditorModal(table) {
  const hiddenSet = new Set(table.hiddenSources || []);

  function parseSourcesInput(raw) {
    const seen = new Set();
    const out = [];
    for (const part of String(raw || '').split(/[,:\n]/)) {
      const s = part.trim();
      if (s && !seen.has(s)) {
        seen.add(s);
        out.push(s);
      }
    }
    return out;
  }

  openModal(`
    <h3 class="modal-title">Edit Point Table</h3>
    <div>
      <label class="field-label">Title</label>
      <input id="tbl-title" class="input" value="${escapeHtml(table.title)}" />
    </div>
    <div>
      <label class="field-label">Sources (comma-separated)</label>
      <input id="tbl-sources" class="input mono" value="${escapeHtml(table.sources.join(', '))}" />
    </div>
    <div id="tbl-visible-sources-wrap">
      <label class="field-label">Visible Sources (tap to show/hide)</label>
      <div id="tbl-visible-sources" style="display:flex; flex-wrap:wrap; gap:6px"></div>
    </div>
    <div>
      <label class="field-label">Points (one per line; '-' for spacer)</label>
      <textarea id="tbl-points" class="textarea">${escapeHtml(table.points.join('\n'))}</textarea>
    </div>
    <div class="modal-actions">
      <button id="tbl-cancel" class="btn">Cancel</button>
      <button id="tbl-save" class="btn primary">Save</button>
    </div>
  `);

  const sourcesInput = document.getElementById('tbl-sources');
  const visibleWrap = document.getElementById('tbl-visible-sources-wrap');
  const visibleContainer = document.getElementById('tbl-visible-sources');

  function renderSourceChips() {
    const parsed = parseSourcesInput(sourcesInput.value);
    if (parsed.length === 0) {
      visibleWrap.classList.add('hidden');
      visibleContainer.innerHTML = '';
      return;
    }
    visibleWrap.classList.remove('hidden');
    visibleContainer.innerHTML = parsed
      .map((src) => {
        const isVisible = !hiddenSet.has(src);
        return `<button type="button" class="chip ${isVisible ? 'selected' : ''}" data-toggle-src="${escapeHtml(src)}">${isVisible ? '✓ ' : ''}${escapeHtml(src.toUpperCase())}</button>`;
      })
      .join('');
    visibleContainer.querySelectorAll('[data-toggle-src]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const src = btn.dataset.toggleSrc;
        if (hiddenSet.has(src)) hiddenSet.delete(src);
        else hiddenSet.add(src);
        renderSourceChips();
      });
    });
  }

  renderSourceChips();
  sourcesInput.addEventListener('input', renderSourceChips);

  document.getElementById('tbl-cancel').addEventListener('click', closeModal);
  document.getElementById('tbl-save').addEventListener('click', () => {
    const title = document.getElementById('tbl-title').value.trim() || 'Untitled Table';
    const sources = parseSourcesInput(sourcesInput.value);
    const cleanedHidden = Array.from(hiddenSet).filter((s) => sources.includes(s));
    const points = document
      .getElementById('tbl-points')
      .value.split('\n')
      .map((s) => s.trim())
      .filter(Boolean);
    const updated = { ...table, title, sources, hiddenSources: cleanedHidden, points };
    const exists = state.pointTables.some((t) => t.id === updated.id);
    state.pointTables = exists
      ? state.pointTables.map((t) => (t.id === updated.id ? updated : t))
      : [...state.pointTables, updated];
    state.activeTableId = updated.id;
    store.savePointTables(state.activeServerId, state.pointTables);
    store.saveActiveTableId(state.activeServerId, state.activeTableId);
    closeModal();
    pollActiveTable();
    render();
  });
}

function showSeriesEditorModal(cfg) {
  openModal(`
    <h3 class="modal-title">Edit Time Series</h3>
    <div>
      <label class="field-label">Title</label>
      <input id="ts-title" class="input" value="${escapeHtml(cfg.title)}" />
    </div>
    <div>
      <label class="field-label">Full Point Names (one per line)</label>
      <textarea id="ts-points" class="textarea">${escapeHtml(cfg.pointNames.join('\n'))}</textarea>
    </div>
    <div>
      <label class="field-label">Y-Axis Label</label>
      <input id="ts-ylabel" class="input" value="${escapeHtml(cfg.yAxisLabel || '')}" />
    </div>
    <div class="modal-actions">
      <button id="ts-cancel" class="btn">Cancel</button>
      <button id="ts-save" class="btn primary">Save</button>
    </div>
  `);
  document.getElementById('ts-cancel').addEventListener('click', closeModal);
  document.getElementById('ts-save').addEventListener('click', () => {
    const title = document.getElementById('ts-title').value.trim() || 'Untitled Graph';
    const pointNames = document
      .getElementById('ts-points')
      .value.split('\n')
      .map((s) => s.trim())
      .filter(Boolean);
    const yAxisLabel = document.getElementById('ts-ylabel').value.trim();
    const updated = { ...cfg, title, pointNames, yAxisLabel };
    const exists = state.timeSeriesList.some((s) => s.id === updated.id);
    state.timeSeriesList = exists
      ? state.timeSeriesList.map((s) => (s.id === updated.id ? updated : s))
      : [...state.timeSeriesList, updated];
    state.activeTimeSeriesId = updated.id;
    store.saveTimeSeries(state.activeServerId, state.timeSeriesList);
    store.saveActiveTimeSeriesId(state.activeServerId, state.activeTimeSeriesId);
    closeModal();
    loadActiveTimeSeries();
    render();
  });
}

function showAddPointToTableModal(pointName, sources) {
  const btns = state.pointTables
    .map(
      (t) =>
        `<button class="btn" style="width:100%; justify-content:flex-start" data-add-to-table="${escapeHtml(t.id)}">${escapeHtml(t.title)}</button>`
    )
    .join('');
  openModal(`
    <h3 class="modal-title">Add <span class="mono">${escapeHtml(pointName)}</span> to Table</h3>
    <div style="display:flex; flex-direction:column; gap:8px">
      ${btns}
      <button id="create-tbl-for-pt" class="btn primary" style="width:100%; justify-content:center">+ Create New Table</button>
    </div>
    <div class="modal-actions">
      <button id="add-tbl-cancel" class="btn">Cancel</button>
    </div>
  `);
  document.getElementById('add-tbl-cancel').addEventListener('click', closeModal);
  modalCard.querySelectorAll('[data-add-to-table]').forEach((b) =>
    b.addEventListener('click', () => {
      const id = b.dataset.addToTable;
      state.pointTables = state.pointTables.map((t) => {
        if (t.id !== id) return t;
        const mergedSources = Array.from(new Set([...t.sources, ...sources]));
        const mergedPoints = t.points.includes(pointName) ? t.points : [...t.points, pointName];
        return { ...t, sources: mergedSources, points: mergedPoints };
      });
      state.activeTableId = id;
      store.savePointTables(state.activeServerId, state.pointTables);
      store.saveActiveTableId(state.activeServerId, state.activeTableId);
      closeModal();
      setActiveTab('tables');
      pollActiveTable();
    })
  );
  document.getElementById('create-tbl-for-pt').addEventListener('click', () => {
    const newTbl = {
      id: shortId('table'),
      title: pointName.split('.').pop() || pointName,
      sources,
      points: [pointName],
      hiddenSources: []
    };
    state.pointTables = [...state.pointTables, newTbl];
    state.activeTableId = newTbl.id;
    store.savePointTables(state.activeServerId, state.pointTables);
    store.saveActiveTableId(state.activeServerId, state.activeTableId);
    closeModal();
    setActiveTab('tables');
    pollActiveTable();
  });
}

function showClearConfigModal() {
  openModal(`
    <h3 class="modal-title">Clear Local Configuration</h3>
    <div class="meta-text">This will clear all custom tables, graphs, and servers that you have created and restore the default observatories and setups.</div>
    <div class="modal-actions">
      <button id="clr-cancel" class="btn">Cancel</button>
      <button id="clr-confirm" class="btn danger">Clear</button>
    </div>
  `);
  document.getElementById('clr-cancel').addEventListener('click', closeModal);
  document.getElementById('clr-confirm').addEventListener('click', () => {
    store.clearAllConfig();
    state.servers = store.loadServers();
    state.activeServerId = store.loadActiveServerId();
    state.theme = store.loadTheme();
    state.tableSamples = {};
    state.seriesData = {};
    state.allPointNames = [];
    state.allPointNamesSet = new Set();
    state.metadataCache = {};
    state.activeAlarms = [];
    state.alarmSinceCache = {};
    applyTheme();
    closeModal();
    connectToActiveServer();
  });
}

function showServerEditorModal(existing) {
  const isNew = !existing;
  openModal(`
    <h3 class="modal-title">${isNew ? 'Add MoniCA Server' : 'Edit Server'}</h3>
    <div>
      <label class="field-label">Display Name</label>
      <input id="srv-name" class="input" value="${escapeHtml(existing?.name || '')}" placeholder="ATCA Narrabri" />
    </div>
    <div>
      <label class="field-label">MoniCA Server Host</label>
      <input id="srv-host" class="input mono" value="${escapeHtml(existing?.serverHost || 'localhost')}" placeholder="narrabri.atnf.csiro.au" />
    </div>
    <div>
      <label class="field-label">Apache CGI Gateway URL</label>
      <input id="srv-gateway" class="input mono" value="${escapeHtml(existing?.gatewayUrl || DEFAULT_GATEWAY_URL)}" />
    </div>
    <div class="modal-actions">
      <button id="srv-cancel" class="btn">Cancel</button>
      <button id="srv-save" class="btn primary">Save</button>
    </div>
  `);
  document.getElementById('srv-cancel').addEventListener('click', closeModal);
  document.getElementById('srv-save').addEventListener('click', () => {
    const serverHost = document.getElementById('srv-host').value.trim() || 'localhost';
    const name = document.getElementById('srv-name').value.trim() || serverHost;
    const gatewayUrl = document.getElementById('srv-gateway').value.trim() || DEFAULT_GATEWAY_URL;
    if (isNew) {
      const srv = { id: shortId('srv'), name, serverHost, gatewayUrl };
      state.servers = [...state.servers, srv];
      state.activeServerId = srv.id;
      store.saveActiveServerId(srv.id);
    } else {
      state.servers = state.servers.map((s) =>
        s.id === existing.id ? { ...s, name, serverHost, gatewayUrl } : s
      );
    }
    store.saveServers(state.servers);
    closeModal();
    connectToActiveServer();
  });
}

// Boot
applyTheme();
render();
connectToActiveServer();
