import { parseNumericValue } from './models.js';

function buildCatalog() {
  const map = new Map();
  const antennas = ['ca01', 'ca02', 'ca03', 'ca04', 'ca05', 'ca06'];

  antennas.forEach((ant, idx) => {
    const phase = idx * 0.65;
    map.set(`${ant}.ant.az`, {
      fullName: `${ant}.ant.az`,
      units: 'deg',
      description: 'Antenna Azimuth',
      periodSeconds: 2.0,
      baseValue: 142.5 + idx * 0.02,
      amplitude: 35.0,
      freqRadPerSec: 0.0018,
      phase: 0.0,
      decimals: 3
    });
    map.set(`${ant}.ant.el`, {
      fullName: `${ant}.ant.el`,
      units: 'deg',
      description: 'Antenna Elevation',
      periodSeconds: 2.0,
      baseValue: 54.0 + idx * 0.01,
      amplitude: 18.0,
      freqRadPerSec: 0.0012,
      phase: 0.4,
      alarmLow: 15.0,
      decimals: 3
    });
    map.set(`${ant}.ant.driveState`, {
      fullName: `${ant}.ant.driveState`,
      units: '',
      description: 'Antenna Drive State',
      periodSeconds: 2.0,
      stringProvider: (epochMs) =>
        ant === 'ca06' && Math.floor(epochMs / 15000) % 4 === 0
          ? ['STOW', true]
          : ['TRACK', false]
    });
    map.set(`${ant}.cryo.stage1Temp`, {
      fullName: `${ant}.cryo.stage1Temp`,
      units: 'K',
      description: 'Cryo Stage 1 Temperature',
      periodSeconds: 5.0,
      baseValue: 68.0 + idx * 1.4,
      amplitude: 2.6,
      freqRadPerSec: 0.0045,
      phase,
      alarmHigh: 76.5,
      decimals: 2
    });
    map.set(`${ant}.cryo.stage2Temp`, {
      fullName: `${ant}.cryo.stage2Temp`,
      units: 'K',
      description: 'Cryo Stage 2 Temperature',
      periodSeconds: 5.0,
      baseValue: 14.8 + idx * 0.35,
      amplitude: 0.9,
      freqRadPerSec: 0.0032,
      phase: phase + 1.1,
      alarmHigh: 17.0,
      decimals: 2
    });
    map.set(`${ant}.rx.tsys`, {
      fullName: `${ant}.rx.tsys`,
      units: 'K',
      description: 'System Temperature (Tsys)',
      periodSeconds: 2.0,
      baseValue: 28.5 + idx * 1.1,
      amplitude: 4.2,
      freqRadPerSec: 0.0065,
      phase: phase + 0.3,
      alarmHigh: 37.0,
      decimals: 1
    });
    map.set(`${ant}.rx.loLock`, {
      fullName: `${ant}.rx.loLock`,
      units: '',
      description: 'Local Oscillator Lock',
      periodSeconds: 2.0,
      stringProvider: () => ['LOCKED', false]
    });
  });

  map.set('site.weather.temp', {
    fullName: 'site.weather.temp',
    units: 'C',
    description: 'Ambient Air Temperature',
    periodSeconds: 5.0,
    baseValue: 24.5,
    amplitude: 6.5,
    freqRadPerSec: 0.0006,
    phase: 0.2,
    alarmHigh: 38.0,
    decimals: 1
  });
  map.set('site.weather.humidity', {
    fullName: 'site.weather.humidity',
    units: '%',
    description: 'Relative Humidity',
    periodSeconds: 5.0,
    baseValue: 48.0,
    amplitude: 14.0,
    freqRadPerSec: 0.0005,
    phase: 1.7,
    alarmHigh: 85.0,
    decimals: 1
  });
  map.set('site.weather.windSpeed', {
    fullName: 'site.weather.windSpeed',
    units: 'km/h',
    description: 'Wind Speed (10m Mast)',
    periodSeconds: 2.0,
    baseValue: 19.0,
    amplitude: 12.5,
    freqRadPerSec: 0.005,
    phase: 0.8,
    alarmHigh: 30.0,
    decimals: 1
  });
  map.set('site.weather.pressure', {
    fullName: 'site.weather.pressure',
    units: 'hPa',
    description: 'Barometric Pressure',
    periodSeconds: 10.0,
    baseValue: 989.5,
    amplitude: 3.2,
    freqRadPerSec: 0.0002,
    phase: 2.1,
    decimals: 1
  });
  map.set('site.power.load', {
    fullName: 'site.power.load',
    units: 'kW',
    description: 'Site Mains Power Load',
    periodSeconds: 5.0,
    baseValue: 148.0,
    amplitude: 11.0,
    freqRadPerSec: 0.0022,
    phase: 0.9,
    alarmHigh: 175.0,
    decimals: 1
  });

  return map;
}

export class DemoMonicaDataSource {
  constructor() {
    this.connected = false;
    this.catalog = buildCatalog();
  }

  async connect() {
    this.connected = true;
    return this.fetchAllPointNames();
  }

  async disconnect() {
    this.connected = false;
  }

  isConnected() {
    return this.connected;
  }

  async fetchAllPointNames() {
    return Array.from(this.catalog.keys()).sort();
  }

  async fetchDetails(pointNames) {
    const out = {};
    for (const name of pointNames) {
      const def = this.catalog.get(name);
      if (def) {
        out[name] = {
          fullName: def.fullName,
          periodSeconds: def.periodSeconds,
          units: def.units,
          description: def.description
        };
      }
    }
    return out;
  }

  _sampleAt(def, epochMs) {
    if (def.stringProvider) {
      const [raw, isAlarm] = def.stringProvider(epochMs);
      return {
        pointName: def.fullName,
        timestampMillis: epochMs,
        rawValue: raw,
        numericValue: parseNumericValue(raw),
        units: def.units,
        isAlarm,
        isMissing: false
      };
    }
    const tSec = epochMs / 1000;
    const wave =
      Math.sin(tSec * def.freqRadPerSec + def.phase) +
      0.22 * Math.cos(tSec * def.freqRadPerSec * 2.7 + def.phase);
    const val = def.baseValue + def.amplitude * wave;
    const isAlarm =
      (def.alarmHigh !== undefined && val >= def.alarmHigh) ||
      (def.alarmLow !== undefined && val <= def.alarmLow);
    return {
      pointName: def.fullName,
      timestampMillis: epochMs,
      rawValue: val.toFixed(def.decimals ?? 2),
      numericValue: val,
      units: def.units,
      isAlarm,
      isMissing: false
    };
  }

  async poll2(pointNames) {
    const now = Date.now();
    const out = {};
    for (const name of pointNames) {
      const def = this.catalog.get(name);
      out[name] = def
        ? this._sampleAt(def, now)
        : {
            pointName: name,
            timestampMillis: 0,
            rawValue: '?',
            numericValue: null,
            units: '',
            isAlarm: false,
            isMissing: true
          };
    }
    return out;
  }

  async fetchBetween(pointName, startMs, endMs) {
    const def = this.catalog.get(pointName);
    if (!def || endMs <= startMs) return [];
    const span = endMs - startMs;
    const step = Math.max(Math.round(def.periodSeconds * 1000), Math.floor(span / 180), 2000);
    const out = [];
    for (let t = startMs; t <= endMs; t += step) {
      out.push(this._sampleAt(def, t));
    }
    return out;
  }

  async fetchSince(pointName, sinceMs, spanMs) {
    const now = Date.now();
    const start = sinceMs > 0 ? sinceMs : now - spanMs;
    return this.fetchBetween(pointName, start, now);
  }

  async fetchAlarms() {
    const now = Date.now();
    const alarms = [];
    for (const def of this.catalog.values()) {
      const sample = this._sampleAt(def, now);
      if (sample.isAlarm) {
        alarms.push({
          pointName: def.fullName,
          priority: 1,
          isAlarmed: true,
          acknowledged: false,
          shelved: false,
          guidance: `Value ${sample.rawValue} ${def.units}`.trim(),
          summary: `${def.fullName} = ${sample.rawValue} ${def.units}`.trim()
        });
      }
    }
    return alarms;
  }
}
