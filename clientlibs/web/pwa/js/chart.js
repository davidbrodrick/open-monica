import { formatUtcAxis, SERIES_PALETTE } from './models.js';

function formatAxisNum(v) {
  const av = Math.abs(v);
  if (av >= 1000) return v.toFixed(0);
  if (av >= 100) return v.toFixed(1);
  if (av >= 1) return v.toFixed(2);
  return v.toFixed(3);
}

export class TimeSeriesChartController {
  constructor(canvas, onScrubChange) {
    this.canvas = canvas;
    this.onScrubChange = onScrubChange;
    this.touchX = null;
    this.lastTapMs = 0;
    this.config = null;
    this.seriesData = {};
    this.bounds = null;

    this._onPointerDown = this._onPointerDown.bind(this);
    this._onPointerMove = this._onPointerMove.bind(this);
    this._onResize = () => this.draw();

    canvas.addEventListener('pointerdown', this._onPointerDown);
    canvas.addEventListener('pointermove', this._onPointerMove);
    window.addEventListener('resize', this._onResize);
  }

  destroy() {
    this.canvas.removeEventListener('pointerdown', this._onPointerDown);
    this.canvas.removeEventListener('pointermove', this._onPointerMove);
    window.removeEventListener('resize', this._onResize);
  }

  setData(config, seriesData) {
    this.config = config;
    this.seriesData = seriesData || {};
    this.draw();
  }

  clearScrub() {
    this.touchX = null;
    this.draw();
    if (this.onScrubChange) this.onScrubChange(null);
  }

  _onPointerDown(e) {
    const now = Date.now();
    if (now - this.lastTapMs < 300) {
      this.clearScrub();
      this.lastTapMs = 0;
      return;
    }
    this.lastTapMs = now;
    const rect = this.canvas.getBoundingClientRect();
    this._updateScrub(e.clientX - rect.left);
  }

  _onPointerMove(e) {
    if (e.buttons === 0 && e.pointerType === 'mouse') return;
    const rect = this.canvas.getBoundingClientRect();
    this._updateScrub(e.clientX - rect.left);
  }

  _updateScrub(x) {
    if (!this.bounds || !this.config) return;
    this.touchX = x;
    const { leftPad, plotWidth, minTimeMs, timeSpanMs } = this.bounds;
    const clamped = Math.max(leftPad, Math.min(leftPad + plotWidth, x));
    const frac = plotWidth > 0 ? (clamped - leftPad) / plotWidth : 0;
    const targetMs = Math.round(minTimeMs + frac * timeSpanMs);

    const values = this.config.pointNames.map((pointName, idx) => {
      const samples = (this.seriesData[pointName] || []).filter((s) => s.timestampMillis > 0);
      let nearest = null;
      let bestDist = Infinity;
      for (const s of samples) {
        const d = Math.abs(s.timestampMillis - targetMs);
        if (d < bestDist) {
          bestDist = d;
          nearest = s;
        }
      }
      if (bestDist > Math.max(timeSpanMs / 10, 60000)) {
        nearest = null;
      }
      return {
        pointName,
        sample: nearest,
        color: SERIES_PALETTE[idx % SERIES_PALETTE.length]
      };
    });

    this.draw();
    if (this.onScrubChange) {
      this.onScrubChange({ timestampMillis: targetMs, values });
    }
  }

  draw() {
    const canvas = this.canvas;
    const config = this.config;
    if (!canvas || !config) return;

    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;

    const dpr = window.devicePixelRatio || 1;
    canvas.width = Math.round(rect.width * dpr);
    canvas.height = Math.round(rect.height * dpr);

    const ctx = canvas.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    const styles = getComputedStyle(document.documentElement);
    const gridColor = styles.getPropertyValue('--grid-line').trim() || 'rgba(148,163,184,0.3)';
    const textColor = styles.getPropertyValue('--on-surface-variant').trim() || '#64748B';
    const primaryColor = styles.getPropertyValue('--primary').trim() || '#00B4D8';

    const w = rect.width;
    const h = rect.height;
    const leftPad = 56;
    const rightPad = 14;
    const topPad = 14;
    const bottomPad = 28;
    const plotWidth = Math.max(10, w - leftPad - rightPad);
    const plotHeight = Math.max(10, h - topPad - bottomPad);

    ctx.clearRect(0, 0, w, h);

    const allValid = Object.values(this.seriesData)
      .flat()
      .filter((s) => s.numericValue !== null && s.timestampMillis > 0);

    const nowMs = Date.now();
    const maxTimeMs =
      !config.isLive && config.customEndMillis
        ? config.customEndMillis
        : Math.max(nowMs, ...allValid.map((s) => s.timestampMillis));
    const minTimeMs =
      !config.isLive && config.customStartMillis
        ? config.customStartMillis
        : maxTimeMs - (config.spanMillis || 15 * 60 * 1000);
    const timeSpanMs = Math.max(1000, maxTimeMs - minTimeMs);

    let minY = 0;
    let maxY = 1;
    if (!config.autoScale && config.manualMinY !== null && config.manualMaxY !== null && config.manualMaxY > config.manualMinY) {
      minY = config.manualMinY;
      maxY = config.manualMaxY;
    } else {
      const nums = [
        ...allValid.map((s) => s.numericValue),
        ...(config.markers || []).map((m) => m.value)
      ];
      if (nums.length > 0) {
        let lo = Math.min(...nums);
        let hi = Math.max(...nums);
        if (config.includeZero) {
          lo = Math.min(lo, 0);
          hi = Math.max(hi, 0);
        }
        if (Math.abs(hi - lo) < 1e-9) {
          const pad = Math.abs(lo) > 1e-6 ? Math.abs(lo) * 0.1 : 1;
          minY = lo - pad;
          maxY = hi + pad;
        } else {
          const pad = (hi - lo) * 0.08;
          minY = lo - pad;
          maxY = hi + pad;
        }
      }
    }
    const ySpan = Math.max(1e-9, maxY - minY);

    this.bounds = { leftPad, plotWidth, minTimeMs, timeSpanMs };

    const toX = (ms) => leftPad + ((ms - minTimeMs) / timeSpanMs) * plotWidth;
    const toY = (val) => topPad + plotHeight - ((val - minY) / ySpan) * plotHeight;

    // Horizontal grid & Y labels
    ctx.font = '11px ui-monospace, monospace';
    ctx.textBaseline = 'middle';
    const ySteps = 4;
    for (let i = 0; i <= ySteps; i++) {
      const frac = i / ySteps;
      const y = topPad + plotHeight - frac * plotHeight;
      const val = minY + frac * ySpan;
      ctx.strokeStyle = gridColor;
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(leftPad, y);
      ctx.lineTo(leftPad + plotWidth, y);
      ctx.stroke();

      ctx.fillStyle = textColor;
      ctx.textAlign = 'right';
      ctx.fillText(formatAxisNum(val), leftPad - 6, y);
    }

    // Vertical grid & X labels
    const xSteps = 4;
    ctx.textBaseline = 'top';
    for (let i = 0; i <= xSteps; i++) {
      const frac = i / xSteps;
      const x = leftPad + frac * plotWidth;
      const tMs = minTimeMs + frac * timeSpanMs;
      ctx.strokeStyle = gridColor;
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(x, topPad);
      ctx.lineTo(x, topPad + plotHeight);
      ctx.stroke();

      ctx.fillStyle = textColor;
      ctx.textAlign = i === 0 ? 'left' : i === xSteps ? 'right' : 'center';
      ctx.fillText(formatUtcAxis(tMs, timeSpanMs), x, topPad + plotHeight + 6);
    }

    // Value markers
    for (const marker of config.markers || []) {
      if (marker.value < minY || marker.value > maxY) continue;
      const y = toY(marker.value);
      ctx.save();
      ctx.strokeStyle = marker.color || '#E53935';
      ctx.lineWidth = 1.4;
      ctx.setLineDash([6, 4]);
      ctx.beginPath();
      ctx.moveTo(leftPad, y);
      ctx.lineTo(leftPad + plotWidth, y);
      ctx.stroke();
      ctx.restore();

      ctx.fillStyle = marker.color || '#E53935';
      ctx.textAlign = 'left';
      ctx.textBaseline = 'bottom';
      ctx.fillText(marker.label, leftPad + 4, y - 2);
    }

    // Plot series
    const gapThresholdMs = Math.max(timeSpanMs / 25, 20000);
    const drawLines = config.plotStyle === 'LINES' || config.plotStyle === 'LINES_AND_DOTS';
    const drawDots = config.plotStyle === 'DOTS' || config.plotStyle === 'LINES_AND_DOTS';

    config.pointNames.forEach((pointName, idx) => {
      const color = SERIES_PALETTE[idx % SERIES_PALETTE.length];
      const samples = (this.seriesData[pointName] || [])
        .filter((s) => s.numericValue !== null && s.timestampMillis >= minTimeMs && s.timestampMillis <= maxTimeMs)
        .sort((a, b) => a.timestampMillis - b.timestampMillis);

      if (samples.length === 0) return;

      if (drawLines) {
        ctx.strokeStyle = color;
        ctx.lineWidth = 2;
        ctx.lineJoin = 'round';
        ctx.lineCap = 'round';
        ctx.beginPath();
        let prevTs = null;
        for (const s of samples) {
          const x = toX(s.timestampMillis);
          const y = toY(s.numericValue);
          if (prevTs === null || s.timestampMillis - prevTs > gapThresholdMs) {
            ctx.moveTo(x, y);
          } else {
            ctx.lineTo(x, y);
          }
          prevTs = s.timestampMillis;
        }
        ctx.stroke();
      }

      if (drawDots) {
        for (const s of samples) {
          const x = toX(s.timestampMillis);
          const y = toY(s.numericValue);
          ctx.fillStyle = s.isAlarm ? '#E53935' : color;
          ctx.beginPath();
          ctx.arc(x, y, s.isAlarm ? 3.5 : 2.5, 0, Math.PI * 2);
          ctx.fill();
        }
      }
    });

    // Crosshair
    if (this.touchX !== null) {
      const cx = Math.max(leftPad, Math.min(leftPad + plotWidth, this.touchX));
      ctx.save();
      ctx.strokeStyle = primaryColor;
      ctx.lineWidth = 1.2;
      ctx.setLineDash([4, 3]);
      ctx.beginPath();
      ctx.moveTo(cx, topPad);
      ctx.lineTo(cx, topPad + plotHeight);
      ctx.stroke();
      ctx.restore();
    }
  }
}
