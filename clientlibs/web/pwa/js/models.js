export const SERIES_PALETTE = [
  '#00B4D8', // Cyan
  '#FF6D00', // Orange
  '#00C853', // Green
  '#AB47BC', // Purple
  '#FFD600', // Amber/Gold
  '#EF5350', // Red
  '#26A69A', // Teal
  '#EC407A'  // Pink
];

export const PLOT_STYLES = [
  { id: 'LINES', label: 'Lines' },
  { id: 'DOTS', label: 'Dots' },
  { id: 'LINES_AND_DOTS', label: 'Lines & Dots' }
];

export const TIME_SPAN_PRESETS = [
  { label: '5m', ms: 5 * 60 * 1000 },
  { label: '15m', ms: 15 * 60 * 1000 },
  { label: '1h', ms: 60 * 60 * 1000 },
  { label: '6h', ms: 6 * 60 * 60 * 1000 },
  { label: '24h', ms: 24 * 60 * 60 * 1000 }
];

export const POLL_INTERVAL_PRESETS = [
  { label: '5s', ms: 5000 },
  { label: '10s', ms: 10000 },
  { label: '20s', ms: 20000 },
  { label: '30s', ms: 30000 }
];

export function parseNumericValue(raw) {
  if (raw === null || raw === undefined) return null;
  if (typeof raw === 'number') return Number.isFinite(raw) ? raw : null;
  const trimmed = String(raw).trim();
  if (!trimmed || trimmed === '?' || trimmed.toLowerCase() === 'null') return null;
  if (trimmed.toLowerCase() === 'true') return 1.0;
  if (trimmed.toLowerCase() === 'false') return 0.0;
  const num = Number(trimmed);
  return Number.isFinite(num) ? num : null;
}

export function formatUtcFull(epochMs) {
  if (!epochMs || epochMs <= 0) return '--';
  const d = new Date(epochMs);
  return d.toISOString().replace('T', ' ').slice(0, 19) + ' UTC';
}

export function formatUtcAxis(epochMs, spanMs) {
  if (!epochMs || epochMs <= 0) return '';
  const iso = new Date(epochMs).toISOString();
  if (spanMs >= 24 * 60 * 60 * 1000) {
    return iso.slice(5, 10) + ' ' + iso.slice(11, 16);
  }
  return iso.slice(11, 19);
}

export function formatUtcCgiStart(epochMs) {
  const d = new Date(epochMs);
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}-${pad(d.getUTCDate())}:${pad(d.getUTCHours())}:${pad(d.getUTCMinutes())}:${pad(d.getUTCSeconds())}`;
}

export function formatRelTimeIfApplicable(raw) {
  if (typeof raw !== 'string') return raw;
  const trimmed = raw.trim();
  // MoniCA RelTime.Format.DECIMAL_BAT emits positive durations as "+<microseconds>"
  if (!/^\+\d+$/.test(trimmed)) return raw;
  const micros = Number(trimmed.slice(1));
  if (!Number.isFinite(micros)) return raw;

  const totalMs = Math.floor(micros / 1000);
  const ms = totalMs % 1000;
  const totalSec = Math.floor(totalMs / 1000);
  const s = totalSec % 60;
  const totalMin = Math.floor(totalSec / 60);
  const m = totalMin % 60;
  const totalHours = Math.floor(totalMin / 60);
  const h = totalHours % 24;
  const d = Math.floor(totalHours / 24);

  const pad2 = (n) => String(n).padStart(2, '0');
  const pad3 = (n) => String(n).padStart(3, '0');
  const frac = ms > 0 ? `.${pad3(ms)}` : '';

  if (d === 0 && h === 0 && m === 0) {
    return `${pad2(s)}${frac}`;
  }
  if (d === 0) {
    return `${pad2(h)}:${pad2(m)}:${pad2(s)}${frac}`;
  }
  return `${d}d ${pad2(h)}:${pad2(m)}:${pad2(s)}${frac}`;
}

export function shortId(prefix) {
  return `${prefix}-${Math.random().toString(36).slice(2, 10)}`;
}
