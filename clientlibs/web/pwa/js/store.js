export const DEFAULT_SERVER_ID = 'atca';
export const DEFAULT_GATEWAY_URL = '/cgi-bin/obstools/web_monica/monicainterface_json.pl';

const KEYS = {
  SERVERS: 'monica_pwa_servers_v1',
  ACTIVE_SERVER: 'monica_pwa_active_server_v1',
  TABLES: 'monica_pwa_tables_v1',
  TIMESERIES: 'monica_pwa_timeseries_v1',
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

export function defaultPointTables() {
  return [
    {
      id: 'table-antennas',
      title: 'Antenna Summary',
      sources: ['ca01', 'ca02', 'ca03', 'ca04', 'ca05', 'ca06'],
      points: [
        'ant.driveState',
        'ant.az',
        'ant.el',
        '-',
        'cryo.stage1Temp',
        'cryo.stage2Temp',
        '-',
        'rx.tsys',
        'rx.loLock'
      ],
      hiddenSources: []
    },
    {
      id: 'table-weather',
      title: 'Site Weather & Power',
      sources: ['site'],
      points: [
        'weather.temp',
        'weather.humidity',
        'weather.windSpeed',
        'weather.pressure',
        '-',
        'power.load'
      ],
      hiddenSources: []
    }
  ];
}

export function defaultTimeSeries() {
  return [
    {
      id: 'ts-cryo',
      title: 'Cryo Stage 1 Temps',
      pointNames: [
        'ca01.cryo.stage1Temp',
        'ca02.cryo.stage1Temp',
        'ca03.cryo.stage1Temp'
      ],
      spanMillis: 15 * 60 * 1000,
      isLive: true,
      autoScale: true,
      includeZero: false,
      manualMinY: null,
      manualMaxY: null,
      plotStyle: 'LINES',
      yAxisLabel: 'K',
      markers: [{ label: 'Alarm High', value: 76.5, color: '#E53935' }]
    },
    {
      id: 'ts-weather',
      title: 'Site Wind & Temp',
      pointNames: ['site.weather.windSpeed', 'site.weather.temp'],
      spanMillis: 30 * 60 * 1000,
      isLive: true,
      autoScale: true,
      includeZero: true,
      manualMinY: null,
      manualMaxY: null,
      plotStyle: 'LINES_AND_DOTS',
      yAxisLabel: 'km/h / C',
      markers: [{ label: 'Wind Limit', value: 30.0, color: '#FF9800' }]
    }
  ];
}

function readJson(key, fallbackFn) {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallbackFn();
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed) && parsed.length > 0) return parsed;
  } catch (_) {
    // Ignore corrupt localStorage and fall back to defaults
  }
  return fallbackFn();
}

export const store = {
  loadServers: () => readJson(KEYS.SERVERS, defaultServers),
  saveServers: (servers) => localStorage.setItem(KEYS.SERVERS, JSON.stringify(servers)),

  loadActiveServerId: () => localStorage.getItem(KEYS.ACTIVE_SERVER) || DEFAULT_SERVER_ID,
  saveActiveServerId: (id) => localStorage.setItem(KEYS.ACTIVE_SERVER, id),

  loadPointTables: () => readJson(KEYS.TABLES, defaultPointTables),
  savePointTables: (tables) => localStorage.setItem(KEYS.TABLES, JSON.stringify(tables)),

  loadTimeSeries: () => readJson(KEYS.TIMESERIES, defaultTimeSeries),
  saveTimeSeries: (series) => localStorage.setItem(KEYS.TIMESERIES, JSON.stringify(series)),

  loadTheme: () => localStorage.getItem(KEYS.THEME) || 'auto',
  saveTheme: (theme) => localStorage.setItem(KEYS.THEME, theme)
};
