export const DEFAULT_SERVER_ID = 'atca';
export const DEFAULT_GATEWAY_URL = '/cgi-bin/obstools/web_monica/monicainterface_json.pl';

const KEYS = {
  SERVERS: 'monica_pwa_servers_v1',
  ACTIVE_SERVER: 'monica_pwa_active_server_v1',
  TABLES_PREFIX: 'monica_pwa_tables_v2_',
  TIMESERIES_PREFIX: 'monica_pwa_timeseries_v2_',
  ACTIVE_TABLE_PREFIX: 'monica_pwa_active_table_v1_',
  ACTIVE_SERIES_PREFIX: 'monica_pwa_active_series_v1_',
  THEME: 'monica_pwa_theme_v1'
};

export function defaultServers() {
  return [
    {
      id: 'atca',
      name: 'ATCA',
      serverHost: 'monhost-nar.atnf.csiro.au',
      gatewayUrl: DEFAULT_GATEWAY_URL
    },
    {
      id: 'mopra',
      name: 'Mopra',
      serverHost: 'monhost-mop.atnf.csiro.au',
      gatewayUrl: DEFAULT_GATEWAY_URL
    },
    {
      id: 'parkes',
      name: 'Parkes',
      serverHost: 'monhost-pks.atnf.csiro.au',
      gatewayUrl: DEFAULT_GATEWAY_URL
    }
  ];
}

function readJsonArray(key) {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : null;
  } catch (_) {
    return null;
  }
}

function resolveTelescopeKey(server) {
  if (!server) return null;
  const id = (server.id || '').toLowerCase();
  const host = (server.serverHost || '').toLowerCase();
  if (id === 'atca' || host.includes('monhost-nar')) return 'atca';
  if (id === 'mopra' || host.includes('monhost-mop')) return 'mopra';
  if (id === 'parkes' || host.includes('monhost-pks')) return 'parkes';
  return null;
}

const setupFetchCache = new Map();

async function fetchDefaultSetups(telKey) {
  if (!telKey) return { tables: [], graphs: [] };
  if (setupFetchCache.has(telKey)) return setupFetchCache.get(telKey);
  try {
    const resp = await fetch(`./data/setups-${telKey}.json`);
    if (!resp.ok) return { tables: [], graphs: [] };
    const data = await resp.json();
    const normalized = {
      tables: Array.isArray(data?.tables) ? data.tables : [],
      graphs: Array.isArray(data?.graphs) ? data.graphs : []
    };
    setupFetchCache.set(telKey, normalized);
    return normalized;
  } catch (_) {
    return { tables: [], graphs: [] };
  }
}

export const store = {
  loadServers: () => readJsonArray(KEYS.SERVERS) || defaultServers(),
  saveServers: (servers) => localStorage.setItem(KEYS.SERVERS, JSON.stringify(servers)),

  loadActiveServerId: () => localStorage.getItem(KEYS.ACTIVE_SERVER) || DEFAULT_SERVER_ID,
  saveActiveServerId: (id) => localStorage.setItem(KEYS.ACTIVE_SERVER, id),

  async loadServerSetups(server) {
    if (!server) return { tables: [], graphs: [] };
    const customTables = readJsonArray(KEYS.TABLES_PREFIX + server.id);
    const customGraphs = readJsonArray(KEYS.TIMESERIES_PREFIX + server.id);
    if (customTables !== null && customGraphs !== null) {
      return { tables: customTables, graphs: customGraphs };
    }
    const defaults = await fetchDefaultSetups(resolveTelescopeKey(server));
    return {
      tables: customTables !== null ? customTables : defaults.tables,
      graphs: customGraphs !== null ? customGraphs : defaults.graphs
    };
  },

  savePointTables: (serverId, tables) => {
    if (serverId) localStorage.setItem(KEYS.TABLES_PREFIX + serverId, JSON.stringify(tables));
  },

  saveTimeSeries: (serverId, series) => {
    if (serverId) localStorage.setItem(KEYS.TIMESERIES_PREFIX + serverId, JSON.stringify(series));
  },

  loadActiveTableId: (serverId) =>
    serverId ? localStorage.getItem(KEYS.ACTIVE_TABLE_PREFIX + serverId) || '' : '',
  saveActiveTableId: (serverId, tableId) => {
    if (serverId) localStorage.setItem(KEYS.ACTIVE_TABLE_PREFIX + serverId, tableId || '');
  },

  loadActiveTimeSeriesId: (serverId) =>
    serverId ? localStorage.getItem(KEYS.ACTIVE_SERIES_PREFIX + serverId) || '' : '',
  saveActiveTimeSeriesId: (serverId, seriesId) => {
    if (serverId) localStorage.setItem(KEYS.ACTIVE_SERIES_PREFIX + serverId, seriesId || '');
  },

  loadTheme: () => localStorage.getItem(KEYS.THEME) || 'auto',
  saveTheme: (theme) => localStorage.setItem(KEYS.THEME, theme),

  clearAllConfig() {
    const toRemove = [];
    for (let i = 0; i < localStorage.length; i++) {
      const k = localStorage.key(i);
      if (k && k.startsWith('monica_pwa_')) {
        toRemove.push(k);
      }
    }
    for (const k of toRemove) {
      localStorage.removeItem(k);
    }
  }
};
