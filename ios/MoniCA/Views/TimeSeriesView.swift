import SwiftUI

private let timeSpanPresets: [(label: String, millis: Int64)] = [
    ("5m", 5 * 60 * 1000),
    ("15m", 15 * 60 * 1000),
    ("1h", 60 * 60 * 1000),
    ("6h", 6 * 60 * 60 * 1000),
    ("24h", 24 * 60 * 60 * 1000)
]

/// Time Series screen mirroring MoniCA Java GUI's `ATTimeSeries`.
struct TimeSeriesView: View {
    @ObservedObject var vm: MonicaViewModel

    @State private var editingConfig: TimeSeriesConfig? = nil
    @State private var scrubReadout: ScrubReadout? = nil

    var body: some View {
        ScrollView {
            VStack(spacing: 10) {
                // Saved graph selector bar
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(vm.timeSeriesList) { cfg in
                            let selected = cfg.id == vm.activeTimeSeries?.id
                            Button {
                                scrubReadout = nil
                                vm.selectTimeSeries(cfg.id)
                            } label: {
                                Text(cfg.title)
                                    .font(.subheadline.weight(selected ? .semibold : .regular))
                                    .lineLimit(1)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 6)
                                    .background(selected ? Color.accentColor.opacity(0.18) : Color(.secondarySystemBackground))
                                    .foregroundColor(selected ? .accentColor : .primary)
                                    .clipShape(Capsule())
                                    .overlay(
                                        Capsule().stroke(selected ? Color.accentColor : Color.gray.opacity(0.3), lineWidth: 1)
                                    )
                            }
                        }

                        Button {
                            editingConfig = TimeSeriesConfig(
                                id: "ts-\(UUID().uuidString.prefix(8))",
                                title: "New Graph",
                                pointNames: Array(vm.allPointNames.prefix(2))
                            )
                        } label: {
                            Label("New", systemImage: "plus")
                                .font(.subheadline)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .overlay(Capsule().stroke(Color.gray.opacity(0.4), lineWidth: 1))
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.top, 8)
                }

                if let active = vm.activeTimeSeries {
                    // Live / Refresh / Edit / Delete bar
                    HStack {
                        Button {
                            vm.toggleActiveTimeSeriesLive()
                        } label: {
                            Label(active.isLive ? "Live" : "Paused", systemImage: active.isLive ? "pause.fill" : "play.fill")
                                .font(.caption.weight(.semibold))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(active.isLive ? Color.accentColor.opacity(0.18) : Color(.tertiarySystemBackground))
                                .foregroundColor(active.isLive ? .accentColor : .secondary)
                                .clipShape(Capsule())
                        }

                        if !active.yAxisLabel.isEmpty {
                            Text("Y: \(active.yAxisLabel)")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }

                        Spacer()

                        Button { vm.refreshTimeSeriesNow() } label: {
                            Image(systemName: "arrow.clockwise")
                        }
                        Button { editingConfig = active } label: {
                            Image(systemName: "pencil")
                        }
                        .padding(.leading, 10)

                        if vm.timeSeriesList.count > 1 {
                            Button(role: .destructive) {
                                vm.deleteTimeSeries(active.id)
                            } label: {
                                Image(systemName: "trash")
                            }
                            .padding(.leading, 10)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(Color(.secondarySystemBackground).opacity(0.6))

                    // Time span & plot style chips
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(timeSpanPresets, id: \.label) { preset in
                                let selected = active.spanMillis == preset.millis
                                Button(preset.label) {
                                    vm.updateActiveTimeSeriesSpan(preset.millis)
                                }
                                .font(.caption.weight(selected ? .semibold : .regular))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(selected ? Color.accentColor.opacity(0.18) : Color(.secondarySystemBackground))
                                .foregroundColor(selected ? .accentColor : .primary)
                                .clipShape(Capsule())
                            }

                            Button(active.plotStyle.label) {
                                vm.cycleActiveTimeSeriesPlotStyle()
                            }
                            .font(.caption)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .overlay(Capsule().stroke(Color.gray.opacity(0.4), lineWidth: 1))

                            Button("0-base") {
                                vm.toggleActiveTimeSeriesIncludeZero()
                            }
                            .font(.caption.weight(active.includeZero ? .semibold : .regular))
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(active.includeZero ? Color.accentColor.opacity(0.18) : Color(.secondarySystemBackground))
                            .foregroundColor(active.includeZero ? .accentColor : .primary)
                            .clipShape(Capsule())
                        }
                        .padding(.horizontal, 12)
                    }

                    // Chart Card
                    ZStack {
                        RoundedRectangle(cornerRadius: 12)
                            .fill(Color(.secondarySystemBackground).opacity(0.45))

                        if vm.seriesLoading && vm.seriesData.isEmpty {
                            ProgressView("Loading archive...")
                        } else if let err = vm.seriesError, vm.seriesData.isEmpty {
                            Text(err)
                                .font(.caption)
                                .foregroundColor(.red)
                                .padding()
                        } else {
                            TimeSeriesChartView(
                                config: active,
                                seriesData: vm.seriesData,
                                onScrubChange: { scrubReadout = $0 }
                            )
                            .padding(8)
                        }
                    }
                    .frame(height: 290)
                    .padding(.horizontal, 12)

                    // Crosshair scrub readout card
                    if let readout = scrubReadout {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text("Cursor: \(BatTime.formatUtcFull(readout.timestampMillis))")
                                    .font(.caption.bold())
                                Spacer()
                                Button("Clear") { scrubReadout = nil }
                                    .font(.caption)
                            }
                            ForEach(Array(readout.values.enumerated()), id: \.offset) { _, item in
                                let units = vm.metadataCache[item.pointName]?.units ?? ""
                                HStack {
                                    Circle().fill(item.color).frame(width: 9, height: 9)
                                    Text(item.pointName).font(.caption).lineLimit(1)
                                    Spacer()
                                    Text("\(item.sample?.rawValue ?? "--") \(units)".trimmingCharacters(in: .whitespaces) + (item.sample?.isAlarm == true ? " [ALARM]" : ""))
                                        .font(.caption.monospaced().bold())
                                        .foregroundColor(item.sample?.isAlarm == true ? .red : .primary)
                                }
                            }
                        }
                        .padding(12)
                        .background(Color.accentColor.opacity(0.1))
                        .cornerRadius(10)
                        .padding(.horizontal, 12)
                    }

                    // Series legend & latest values card
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Plotted Series (drag chart to inspect, double-tap to clear)")
                            .font(.caption)
                            .foregroundColor(.secondary)
                        Divider()

                        ForEach(Array(active.pointNames.enumerated()), id: \.offset) { idx, ptName in
                            let color = Color.seriesPalette[idx % Color.seriesPalette.count]
                            let samples = vm.seriesData[ptName] ?? []
                            let latest = samples.last
                            let units = vm.metadataCache[ptName]?.units ?? ""
                            let nums = samples.compactMap(\.numericValue)
                            let minStr = nums.min().map { String(format: "%.2f", $0) } ?? "--"
                            let maxStr = nums.max().map { String(format: "%.2f", $0) } ?? "--"

                            HStack {
                                RoundedRectangle(cornerRadius: 3)
                                    .fill(color)
                                    .frame(width: 12, height: 12)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(ptName)
                                        .font(.subheadline.weight(.medium))
                                        .lineLimit(1)
                                    Text("\(samples.count) pts | min \(minStr) | max \(maxStr)")
                                        .font(.caption2)
                                        .foregroundColor(.secondary)
                                }
                                Spacer()
                                Text("\(latest?.rawValue ?? "--") \(units)".trimmingCharacters(in: .whitespaces))
                                    .font(.subheadline.monospaced().bold())
                                    .foregroundColor(latest?.isAlarm == true ? .red : .primary)
                            }
                        }
                    }
                    .padding(12)
                    .background(Color(.secondarySystemBackground).opacity(0.45))
                    .cornerRadius(12)
                    .padding(.horizontal, 12)
                    .padding(.bottom, 12)
                } else {
                    Text("No time series configured. Tap New to create one.")
                        .foregroundColor(.secondary)
                        .padding(.top, 40)
                }
            }
        }
        .sheet(item: $editingConfig) { initial in
            TimeSeriesEditorSheet(
                initial: initial,
                onSave: { updated in
                    vm.saveTimeSeries(updated)
                    editingConfig = nil
                },
                onCancel: { editingConfig = nil }
            )
        }
    }
}

// MARK: - Time Series Editor Sheet

private struct TimeSeriesEditorSheet: View {
    let initial: TimeSeriesConfig
    let onSave: (TimeSeriesConfig) -> Void
    let onCancel: () -> Void

    @State private var title: String
    @State private var pointsText: String
    @State private var yAxisLabel: String
    @State private var autoScale: Bool
    @State private var allowBreaks: Bool
    @State private var minYText: String
    @State private var maxYText: String
    @State private var markerLabel: String
    @State private var markerValueText: String

    init(
        initial: TimeSeriesConfig,
        onSave: @escaping (TimeSeriesConfig) -> Void,
        onCancel: @escaping () -> Void
    ) {
        self.initial = initial
        self.onSave = onSave
        self.onCancel = onCancel
        _title = State(initialValue: initial.title)
        _pointsText = State(initialValue: initial.pointNames.joined(separator: "\n"))
        _yAxisLabel = State(initialValue: initial.yAxisLabel)
        _autoScale = State(initialValue: initial.autoScale)
        _allowBreaks = State(initialValue: initial.allowLineBreaks)
        _minYText = State(initialValue: initial.manualMinY.map { String($0) } ?? "")
        _maxYText = State(initialValue: initial.manualMaxY.map { String($0) } ?? "")
        _markerLabel = State(initialValue: initial.markers.first?.label ?? "Threshold")
        _markerValueText = State(initialValue: initial.markers.first.map { String($0.value) } ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Graph") {
                    TextField("Graph Title", text: $title)
                    TextField("Y-Axis Label (optional)", text: $yAxisLabel)
                }

                Section("Full Point Names (one per line, e.g. ca01.ant.az)") {
                    TextEditor(text: $pointsText)
                        .font(.body.monospaced())
                        .frame(minHeight: 110)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                }

                Section("Y Axis & Rendering") {
                    Toggle("Auto-Scale Y Axis", isOn: $autoScale)
                    if !autoScale {
                        HStack {
                            TextField("Min Y", text: $minYText).keyboardType(.decimalPad)
                            TextField("Max Y", text: $maxYText).keyboardType(.decimalPad)
                        }
                    }
                    Toggle("Allow Line Breaks on Missing Data", isOn: $allowBreaks)
                }

                Section("Horizontal Threshold Marker (optional)") {
                    TextField("Marker Label", text: $markerLabel)
                    TextField("Marker Y Value", text: $markerValueText).keyboardType(.decimalPad)
                }
            }
            .navigationTitle("Configure Time Series")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let pts = pointsText
                            .components(separatedBy: .newlines)
                            .map { $0.trimmingCharacters(in: .whitespaces) }
                            .filter { !$0.isEmpty }
                        guard !pts.isEmpty else { return }
                        var markers: [ValueMarker] = []
                        if let mv = Double(markerValueText.trimmingCharacters(in: .whitespaces)) {
                            let lbl = markerLabel.trimmingCharacters(in: .whitespaces)
                            markers.append(ValueMarker(label: lbl.isEmpty ? "Marker" : lbl, value: mv))
                        }
                        var updated = initial
                        updated.title = title.trimmingCharacters(in: .whitespaces).isEmpty ? "Time Series" : title.trimmingCharacters(in: .whitespaces)
                        updated.pointNames = pts
                        updated.yAxisLabel = yAxisLabel.trimmingCharacters(in: .whitespaces)
                        updated.autoScale = autoScale
                        updated.manualMinY = Double(minYText.trimmingCharacters(in: .whitespaces))
                        updated.manualMaxY = Double(maxYText.trimmingCharacters(in: .whitespaces))
                        updated.allowLineBreaks = allowBreaks
                        updated.markers = markers
                        onSave(updated)
                    }
                }
            }
        }
    }
}
