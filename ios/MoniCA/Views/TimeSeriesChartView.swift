import SwiftUI

struct ScrubReadout {
    let timestampMillis: Int64
    let values: [(pointName: String, sample: PointSample?, color: Color)]
}

/// Interactive multi-series Time Series chart rendered on SwiftUI `Canvas`.
/// Mirrors `ATTimeSeries`: lines/dots, discontinuous line breaks on missing data,
/// alarm point highlights, dashed horizontal threshold markers, auto/manual Y scale,
/// UTC time axis, and drag/tap crosshair scrubbing.
struct TimeSeriesChartView: View {
    let config: TimeSeriesConfig
    let seriesData: [String: [PointSample]]
    var onScrubChange: (ScrubReadout?) -> Void = { _ in }

    @State private var touchX: CGFloat? = nil

    private let leftPad: CGFloat = 52
    private let rightPad: CGFloat = 14
    private let topPad: CGFloat = 14
    private let bottomPad: CGFloat = 26

    private var allValidSamples: [PointSample] {
        seriesData.values.flatMap { $0 }.filter { $0.numericValue != nil && $0.timestampMillis > 0 }
    }

    private var timeBounds: (minMs: Int64, maxMs: Int64) {
        let nowMs = BatTime.nowMillis()
        let maxMs: Int64
        if !config.isLive, let customEnd = config.customEndMillis {
            maxMs = customEnd
        } else {
            let dataMax = allValidSamples.map(\.timestampMillis).max() ?? nowMs
            maxMs = max(dataMax, nowMs)
        }
        let minMs: Int64
        if !config.isLive, let customStart = config.customStartMillis {
            minMs = customStart
        } else {
            minMs = maxMs - config.spanMillis
        }
        return (minMs, max(maxMs, minMs + 1_000))
    }

    private var yBounds: (minY: Double, maxY: Double) {
        if !config.autoScale,
           let lo = config.manualMinY,
           let hi = config.manualMaxY,
           hi > lo {
            return (lo, hi)
        }
        let numericValues = allValidSamples.compactMap(\.numericValue) + config.markers.map(\.value)
        guard var lo = numericValues.min(), var hi = numericValues.max() else {
            return (0.0, 1.0)
        }
        if config.includeZero {
            lo = min(lo, 0.0)
            hi = max(hi, 0.0)
        }
        if abs(hi - lo) < 1e-9 {
            let pad = abs(lo) > 1e-6 ? abs(lo) * 0.1 : 1.0
            return (lo - pad, hi + pad)
        }
        let pad = (hi - lo) * 0.08
        return (lo - pad, hi + pad)
    }

    var body: some View {
        let tBounds = timeBounds
        let timeSpan = max(tBounds.maxMs - tBounds.minMs, 1_000)
        let yRange = yBounds
        let ySpan = max(yRange.maxY - yRange.minY, 1e-9)

        GeometryReader { geo in
            let width = geo.size.width
            let height = geo.size.height
            let plotWidth = max(width - leftPad - rightPad, 1)
            let plotHeight = max(height - topPad - bottomPad, 1)

            Canvas { context, size in
                func timeToX(_ tMs: Int64) -> CGFloat {
                    let frac = Double(tMs - tBounds.minMs) / Double(timeSpan)
                    return leftPad + CGFloat(frac) * plotWidth
                }

                func valueToY(_ v: Double) -> CGFloat {
                    let frac = min(max((v - yRange.minY) / ySpan, -0.2), 1.2)
                    return topPad + plotHeight * CGFloat(1.0 - frac)
                }

                let gridColor = Color.gray.opacity(0.28)
                let labelColor = Color.secondary

                // Horizontal grid lines & Y axis labels (5 ticks)
                let yTicks = 4
                for i in 0...yTicks {
                    let frac = Double(i) / Double(yTicks)
                    let y = topPad + plotHeight * CGFloat(frac)
                    let v = yRange.maxY - frac * ySpan

                    var line = Path()
                    line.move(to: CGPoint(x: leftPad, y: y))
                    line.addLine(to: CGPoint(x: leftPad + plotWidth, y: y))
                    context.stroke(line, with: .color(gridColor), lineWidth: 1)

                    let label = Text(formatAxisValue(v)).font(.system(size: 10)).foregroundColor(labelColor)
                    context.draw(label, at: CGPoint(x: leftPad - 6, y: y), anchor: .trailing)
                }

                // Vertical grid lines & UTC X axis labels (4 ticks)
                let xTicks = 3
                for i in 0...xTicks {
                    let frac = Double(i) / Double(xTicks)
                    let x = leftPad + plotWidth * CGFloat(frac)
                    let tMs = tBounds.minMs + Int64(frac * Double(timeSpan))

                    var line = Path()
                    line.move(to: CGPoint(x: x, y: topPad))
                    line.addLine(to: CGPoint(x: x, y: topPad + plotHeight))
                    context.stroke(line, with: .color(gridColor), lineWidth: 1)

                    let labelText = BatTime.formatUtcAxis(tMs, spanMillis: timeSpan)
                    let label = Text(labelText).font(.system(size: 10)).foregroundColor(labelColor)
                    let anchor: UnitPoint = i == 0 ? .leading : (i == xTicks ? .trailing : .center)
                    context.draw(label, at: CGPoint(x: x, y: size.height - 10), anchor: anchor)
                }

                // Axes border
                var border = Path()
                border.move(to: CGPoint(x: leftPad, y: topPad))
                border.addLine(to: CGPoint(x: leftPad, y: topPad + plotHeight))
                border.addLine(to: CGPoint(x: leftPad + plotWidth, y: topPad + plotHeight))
                context.stroke(border, with: .color(Color.gray.opacity(0.45)), lineWidth: 1.2)

                // Horizontal value markers
                for marker in config.markers where marker.value >= yRange.minY && marker.value <= yRange.maxY {
                    let my = valueToY(marker.value)
                    var mPath = Path()
                    mPath.move(to: CGPoint(x: leftPad, y: my))
                    mPath.addLine(to: CGPoint(x: leftPad + plotWidth, y: my))
                    context.stroke(
                        mPath,
                        with: .color(marker.swiftUIColor.opacity(0.85)),
                        style: StrokeStyle(lineWidth: 1.6, dash: [6, 4])
                    )
                    let mText = Text("\(marker.label) (\(formatAxisValue(marker.value)))")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundColor(marker.swiftUIColor)
                    context.draw(mText, at: CGPoint(x: leftPad + 6, y: my - 4), anchor: .bottomLeading)
                }

                // Series traces
                for (idx, pointName) in config.pointNames.enumerated() {
                    let color = Color.seriesPalette[idx % Color.seriesPalette.count]
                    let samples = (seriesData[pointName] ?? []).filter {
                        $0.numericValue != nil && $0.timestampMillis >= tBounds.minMs && $0.timestampMillis <= tBounds.maxMs
                    }
                    guard !samples.isEmpty else { continue }

                    // Gap break threshold
                    let gapThresholdMs: Int64
                    if config.allowLineBreaks && samples.count >= 3 {
                        var deltas: [Int64] = []
                        for i in 1..<samples.count {
                            let d = samples[i].timestampMillis - samples[i - 1].timestampMillis
                            if d > 0 { deltas.append(d) }
                        }
                        deltas.sort()
                        let median = deltas.isEmpty ? (timeSpan / 50) : deltas[deltas.count / 2]
                        gapThresholdMs = max(median * 4, timeSpan / 12)
                    } else {
                        gapThresholdMs = Int64.max
                    }

                    if config.plotStyle == .lines || config.plotStyle == .linesAndDots {
                        var path = Path()
                        var prevT: Int64? = nil
                        for s in samples {
                            let x = timeToX(s.timestampMillis)
                            let y = valueToY(s.numericValue!)
                            if let prev = prevT, (s.timestampMillis - prev) <= gapThresholdMs {
                                path.addLine(to: CGPoint(x: x, y: y))
                            } else {
                                path.move(to: CGPoint(x: x, y: y))
                            }
                            prevT = s.timestampMillis
                        }
                        context.stroke(
                            path,
                            with: .color(color),
                            style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round)
                        )
                    }

                    let drawAllDots = config.plotStyle == .dots || config.plotStyle == .linesAndDots
                    let dotR: CGFloat = config.plotStyle == .dots ? 3.0 : 2.2
                    for s in samples {
                        let x = timeToX(s.timestampMillis)
                        let y = valueToY(s.numericValue!)
                        if drawAllDots {
                            let rect = CGRect(x: x - dotR, y: y - dotR, width: dotR * 2, height: dotR * 2)
                            context.fill(Path(ellipseIn: rect), with: .color(color))
                        }
                        if s.isAlarm {
                            let alarmR: CGFloat = 4.0
                            let rect = CGRect(x: x - alarmR, y: y - alarmR, width: alarmR * 2, height: alarmR * 2)
                            context.fill(Path(ellipseIn: rect), with: .color(.red))
                        }
                    }
                }

                // Touch crosshair
                if let rawX = touchX {
                    let clamped = min(max(rawX, leftPad), leftPad + plotWidth)
                    var ch = Path()
                    ch.move(to: CGPoint(x: clamped, y: topPad))
                    ch.addLine(to: CGPoint(x: clamped, y: topPad + plotHeight))
                    context.stroke(ch, with: .color(Color.accentColor.opacity(0.85)), lineWidth: 1.5)
                }
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        touchX = value.location.x
                        updateScrub(x: value.location.x, plotWidth: plotWidth, minMs: tBounds.minMs, timeSpan: timeSpan)
                    }
            )
            .onTapGesture(count: 2) {
                touchX = nil
                onScrubChange(nil)
            }
        }
    }

    private func updateScrub(x: CGFloat, plotWidth: CGFloat, minMs: Int64, timeSpan: Int64) {
        let frac = min(max(Double((x - leftPad) / plotWidth), 0.0), 1.0)
        let targetMs = minMs + Int64(frac * Double(timeSpan))
        let values = config.pointNames.enumerated().map { idx, name -> (String, PointSample?, Color) in
            let color = Color.seriesPalette[idx % Color.seriesPalette.count]
            let samples = seriesData[name] ?? []
            let nearest = samples.min { abs($0.timestampMillis - targetMs) < abs($1.timestampMillis - targetMs) }
            return (name, nearest, color)
        }
        onScrubChange(ScrubReadout(timestampMillis: targetMs, values: values))
    }

    private func formatAxisValue(_ v: Double) -> String {
        let a = abs(v)
        if a >= 1000 { return String(format: "%.0f", v) }
        if a >= 10 { return String(format: "%.1f", v) }
        if a >= 1 { return String(format: "%.2f", v) }
        return String(format: "%.3f", v)
    }
}
