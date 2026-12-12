import { formatUtcCgiStart, parseNumericValue } from './models.js';

function parseBool(v) {
  return v === true || v === 'true' || v === 1 || v === '1';
}

/**
 * HTTP/JSON client backed by Apache CGI `monicainterface_json.pl`.
 */
export class MonicaJsonClient {
  constructor(gatewayUrl, serverHost) {
    this.gatewayUrl = gatewayUrl;
    this.serverHost = serverHost;
    this.connected = false;
  }

  async _post(params) {
    const body = new URLSearchParams({
      server: this.serverHost,
      ...params
    });
    const resp = await fetch(this.gatewayUrl, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8'
      },
      body: body.toString(),
      cache: 'no-store'
    });
    if (!resp.ok) {
      throw new Error(`HTTP ${resp.status} ${resp.statusText}`);
    }
    const text = await resp.text();
    if (!text || !text.trim()) {
      throw new Error(`Empty response from CGI (${params.action})`);
    }
    let data;
    try {
      data = JSON.parse(text);
    } catch (e) {
      throw new Error(`Invalid JSON from CGI (${params.action}): ${e.message} [${text.slice(0, 160)}]`);
    }
    if (data && data.error) {
      throw new Error(data.error);
    }
    return data;
  }

  async connect() {
    const names = await this.fetchAllPointNames();
    this.connected = true;
    return names;
  }

  async disconnect() {
    this.connected = false;
  }

  isConnected() {
    return this.connected;
  }

  async fetchAllPointNames() {
    const data = await this._post({ action: 'names' });
    return Array.isArray(data?.monitoringPointNames) ? data.monitoringPointNames : [];
  }

  async fetchDetails(pointNames) {
    if (!pointNames || pointNames.length === 0) return {};
    const out = {};
    // Chunk requests so CGI calls remain fast and manageable
    const chunkSize = 150;
    for (let i = 0; i < pointNames.length; i += chunkSize) {
      const chunk = pointNames.slice(i, i + chunkSize);
      const data = await this._post({
        action: 'descriptions',
        points: chunk.join(';')
      });
      const rows = Array.isArray(data?.data) ? data.data : [];
      for (const row of rows) {
        if (!row?.pointName) continue;
        out[row.pointName] = {
          fullName: row.pointName,
          periodSeconds: Number(row.updateTime) || 0,
          units: row.units || '',
          description: row.description || ''
        };
      }
    }
    return out;
  }

  async poll2(pointNames, metadataCache = {}) {
    if (!pointNames || pointNames.length === 0) return {};
    const out = {};
    const chunkSize = 50;
    for (let i = 0; i < pointNames.length; i += chunkSize) {
      const chunk = pointNames.slice(i, i + chunkSize);
      const encoded = chunk.map((p) => `${p}...TD`).join(';');
      const data = await this._post({
        action: 'points',
        points: encoded
      });
      const rows = Array.isArray(data?.pointData) ? data.pointData : [];
      for (const row of rows) {
        const name = row?.pointName;
        if (!name) continue;
        const raw = row.value !== undefined && row.value !== null ? String(row.value) : '?';
        const ts = Number(row.time) || 0;
        const isMissing = raw === '?' || ts <= 0;
        const isOk =
          row.errorState === undefined || row.errorState === null
            ? true
            : parseBool(row.errorState);
        out[name] = {
          pointName: name,
          timestampMillis: ts,
          rawValue: raw,
          numericValue: parseNumericValue(raw),
          units: metadataCache[name]?.units || '',
          // monpoll2 reports okBool (true = good state, false = bad/alarm state)
          isAlarm: !isOk,
          isMissing
        };
      }
    }
    return out;
  }

  async fetchBetween(pointName, startMs, endMs, maxPoints = 400) {
    const intervalMin = Math.max(1, (endMs - startMs) / 60000);
    const startStr = formatUtcCgiStart(startMs);
    const data = await this._post({
      action: 'intervals',
      points: `${pointName},${startStr},${intervalMin.toFixed(3)},${maxPoints}`
    });
    return this._parseIntervalSeries(data, pointName);
  }

  async fetchSince(pointName, sinceMs, spanMs, maxPoints = 400) {
    const intervalMin = Math.max(1, Math.ceil(spanMs / 60000));
    const startParam = sinceMs > 0 ? `-${Math.floor(sinceMs)}` : '-1';
    const data = await this._post({
      action: 'intervals',
      points: `${pointName},${startParam},${intervalMin},${maxPoints}`
    });
    return this._parseIntervalSeries(data, pointName);
  }

  _parseIntervalSeries(data, fallbackName) {
    const seriesList = Array.isArray(data?.intervalData) ? data.intervalData : [];
    const first = seriesList[0];
    if (!first || !Array.isArray(first.data)) return [];
    const name = first.name || fallbackName;
    return first.data.map((tuple) => {
      const ts = Number(tuple[0]) || 0;
      const raw = tuple[1] !== undefined && tuple[1] !== null ? String(tuple[1]) : '?';
      return {
        pointName: name,
        timestampMillis: ts,
        rawValue: raw,
        numericValue: parseNumericValue(raw),
        units: '',
        isAlarm: parseBool(tuple[2]),
        isMissing: raw === '?'
      };
    });
  }

  async fetchAlarms() {
    const data = await this._post({ action: 'alarms' });
    const rows = Array.isArray(data?.alarmStates) ? data.alarmStates : [];
    return rows.map((a) => ({
      pointName: a.pointName || '',
      priority: Number(a.priority) || 0,
      isAlarmed: parseBool(a.isAlarmed),
      acknowledged: parseBool(a.acknowledged),
      shelved: parseBool(a.shelved),
      guidance: a.guidance || '',
      summary: `${a.pointName || 'Unknown'}${a.guidance ? ` — ${a.guidance}` : ''}`
    }));
  }
}
