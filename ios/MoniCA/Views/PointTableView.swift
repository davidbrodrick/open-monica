import SwiftUI

/// Live MoniCA Point Table view mirroring `ATPointTable`:
/// sticky Point column, horizontally scrollable visible source columns, Units,
/// spacer rows (`-`), alarm highlighting, stale-data dimming, cell inspection,
/// and table configuration with toggleable source visibility buttons.
struct PointTableView: View {
    @ObservedObject var vm: MonicaViewModel
    @Environment(\.colorScheme) private var colorScheme

    @State private var editingTable: PointTableConfig? = nil
    @State private var inspectedPoint: String? = nil

    private let pointColWidth: CGFloat = 148
    private let sourceColWidth: CGFloat = 88
    private let unitsColWidth: CGFloat = 58

    var body: some View {
        VStack(spacing: 0) {
            // Saved table selector bar
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(vm.pointTables) { table in
                        let selected = table.id == vm.activeTable?.id
                        Button {
                            vm.selectPointTable(table.id)
                        } label: {
                            Text(table.title)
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
                        editingTable = PointTableConfig(
                            id: "table-\(UUID().uuidString.prefix(8))",
                            title: "New Table",
                            sources: ["ca01", "ca02"],
                            points: ["ant.az", "ant.el"]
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
                .padding(.vertical, 8)
            }

            // Active table toolbar
            if let activeTable = vm.activeTable {
                HStack {
                    Text(vm.tableLastUpdatedMs > 0 ? "Updated \(BatTime.formatUtcFull(vm.tableLastUpdatedMs))" : "Waiting for data...")
                        .font(.caption)
                        .foregroundColor(.secondary)
                    Spacer()
                    Button("\(vm.tablePollIntervalMs / 1000)s poll") {
                        vm.cycleTablePollInterval()
                    }
                    .font(.caption.weight(.medium))

                    Button {
                        editingTable = activeTable
                    } label: {
                        Image(systemName: "pencil")
                    }
                    .padding(.leading, 10)
                    .accessibilityLabel("Edit table")

                    if vm.pointTables.count > 1 {
                        Button(role: .destructive) {
                            vm.deletePointTable(activeTable.id)
                        } label: {
                            Image(systemName: "trash")
                        }
                        .padding(.leading, 8)
                        .accessibilityLabel("Delete table")
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Color(.secondarySystemBackground).opacity(0.6))
            }

            Divider()

            // Main table area
            if let activeTable = vm.activeTable {
                let visibleSources = activeTable.visibleSources
                if activeTable.sources.isEmpty || activeTable.points.isEmpty {
                    emptyPlaceholder("No points configured. Tap Edit or New to add sources and points.")
                } else if visibleSources.isEmpty {
                    emptyPlaceholder("All sources are currently hidden. Tap Edit to show sources.")
                } else {
                    tableContent(activeTable: activeTable, visibleSources: visibleSources)
                }
            } else {
                emptyPlaceholder("No tables configured.")
            }
        }
        .sheet(item: $editingTable) { initial in
            PointTableEditorSheet(
                initial: initial,
                availablePointNames: vm.allPointNames,
                onSave: { updated in
                    vm.savePointTable(updated)
                    editingTable = nil
                },
                onCancel: { editingTable = nil }
            )
        }
        .sheet(isPresented: Binding(
            get: { inspectedPoint != nil },
            set: { if !$0 { inspectedPoint = nil } }
        )) {
            if let fullName = inspectedPoint {
                PointInspectSheet(
                    fullName: fullName,
                    sample: vm.tableSamples[fullName],
                    metadata: vm.metadataCache[fullName],
                    onPlot: {
                        inspectedPoint = nil
                        vm.quickPlotPoint(fullName)
                    },
                    onClose: { inspectedPoint = nil }
                )
            }
        }
    }

    @ViewBuilder
    private func tableContent(activeTable: PointTableConfig, visibleSources: [String]) -> some View {
        let nowMs = BatTime.nowMillis()
        ScrollView(.vertical) {
            HStack(alignment: .top, spacing: 0) {
                // Sticky left column: Header + Point names
                VStack(alignment: .leading, spacing: 0) {
                    Text("Point")
                        .font(.caption.bold())
                        .frame(width: pointColWidth, height: 34, alignment: .leading)
                        .padding(.horizontal, 8)
                        .background(Color.accentColor.opacity(0.16))

                    Divider()

                    ForEach(Array(activeTable.points.enumerated()), id: \.offset) { idx, rawPt in
                        let pt = rawPt.trimmingCharacters(in: .whitespaces)
                        if pt.isEmpty || pt == "-" {
                            Color(.secondarySystemBackground).opacity(0.5)
                                .frame(width: pointColWidth + 16, height: 14)
                        } else {
                            let firstFull = "\(visibleSources[0]).\(pt)"
                            let desc = vm.metadataCache[firstFull]?.description ?? ""
                            let rowBg = idx % 2 == 0 ? Color(.systemBackground) : Color(.secondarySystemBackground).opacity(0.35)

                            VStack(alignment: .leading, spacing: 1) {
                                Text(pt)
                                    .font(.caption.weight(.medium))
                                    .lineLimit(1)
                                if !desc.isEmpty {
                                    Text(desc)
                                        .font(.system(size: 10))
                                        .foregroundColor(.secondary)
                                        .lineLimit(1)
                                }
                            }
                            .frame(width: pointColWidth, height: 38, alignment: .leading)
                            .padding(.horizontal, 8)
                            .background(rowBg)
                            .contentShape(Rectangle())
                            .onTapGesture { inspectedPoint = firstFull }

                            Divider()
                        }
                    }
                }

                // Horizontally scrollable right block: Source columns + Units
                ScrollView(.horizontal, showsIndicators: true) {
                    VStack(alignment: .leading, spacing: 0) {
                        // Header row
                        HStack(spacing: 0) {
                            ForEach(visibleSources, id: \.self) { src in
                                Text(src)
                                    .font(.caption.bold())
                                    .lineLimit(1)
                                    .frame(width: sourceColWidth, height: 34, alignment: .trailing)
                                    .padding(.horizontal, 4)
                            }
                            Text("Units")
                                .font(.caption.bold())
                                .frame(width: unitsColWidth, height: 34, alignment: .leading)
                                .padding(.horizontal, 6)
                        }
                        .background(Color.accentColor.opacity(0.16))

                        Divider()

                        // Data rows
                        ForEach(Array(activeTable.points.enumerated()), id: \.offset) { idx, rawPt in
                            let pt = rawPt.trimmingCharacters(in: .whitespaces)
                            if pt.isEmpty || pt == "-" {
                                Color(.secondarySystemBackground).opacity(0.5)
                                    .frame(height: 14)
                            } else {
                                let rowBg = idx % 2 == 0 ? Color(.systemBackground) : Color(.secondarySystemBackground).opacity(0.35)
                                let rowUnits = visibleSources.compactMap { src -> String? in
                                    let full = "\(src).\(pt)"
                                    if let u = vm.metadataCache[full]?.units, !u.isEmpty { return u }
                                    if let u = vm.tableSamples[full]?.units, !u.isEmpty { return u }
                                    return nil
                                }.first ?? ""

                                HStack(spacing: 0) {
                                    ForEach(visibleSources, id: \.self) { src in
                                        let fullName = "\(src).\(pt)"
                                        let sample = vm.tableSamples[fullName]
                                        let meta = vm.metadataCache[fullName]
                                        let stale = isSampleStale(sample: sample, meta: meta, nowMs: nowMs)
                                        let alarm = (sample?.isAlarm == true) && !stale

                                        Text(sample?.rawValue ?? "--")
                                            .font(.system(size: 13, weight: alarm ? .bold : .regular, design: .monospaced))
                                            .foregroundColor(cellTextColor(sample: sample, stale: stale, alarm: alarm))
                                            .lineLimit(1)
                                            .frame(width: sourceColWidth, height: 30, alignment: .trailing)
                                            .padding(.horizontal, 4)
                                            .background(cellBackground(alarm: alarm))
                                            .cornerRadius(4)
                                            .padding(.vertical, 4)
                                            .contentShape(Rectangle())
                                            .onTapGesture { inspectedPoint = fullName }
                                    }

                                    Text(rowUnits)
                                        .font(.caption2)
                                        .foregroundColor(.secondary)
                                        .lineLimit(1)
                                        .frame(width: unitsColWidth, height: 38, alignment: .leading)
                                        .padding(.horizontal, 6)
                                }
                                .background(rowBg)

                                Divider()
                            }
                        }
                    }
                }
            }
        }
    }

    private func emptyPlaceholder(_ message: String) -> some View {
        VStack {
            Spacer()
            Text(message)
                .font(.subheadline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
                .padding()
            Spacer()
        }
    }

    private func isSampleStale(sample: PointSample?, meta: PointMetadata?, nowMs: Int64) -> Bool {
        guard let sample, !sample.isMissing, sample.timestampMillis > 0,
              let periodSec = meta?.periodSeconds, periodSec > 0 else { return false }
        let ageMs = nowMs - sample.timestampMillis
        return ageMs > max(Int64(periodSec * 2_000.0), 10_000)
    }

    private func cellBackground(alarm: Bool) -> Color {
        guard alarm else { return .clear }
        return colorScheme == .dark ? Color(argb: 0xFF5C1A1B) : Color(argb: 0xFFFFF176)
    }

    private func cellTextColor(sample: PointSample?, stale: Bool, alarm: Bool) -> Color {
        if sample == nil || sample?.isMissing == true || stale {
            return .gray
        }
        if alarm {
            return colorScheme == .dark ? Color(argb: 0xFFFF8A80) : Color(argb: 0xFFC62828)
        }
        return .primary
    }
}

// MARK: - Point Inspection Sheet

private struct PointInspectSheet: View {
    let fullName: String
    let sample: PointSample?
    let metadata: PointMetadata?
    let onPlot: () -> Void
    let onClose: () -> Void

    var body: some View {
        NavigationStack {
            List {
                Section("Monitor Point") {
                    LabeledContent("Name", value: fullName)
                    if let desc = metadata?.description, !desc.isEmpty {
                        LabeledContent("Description", value: desc)
                    }
                    let units = sample?.units.isEmpty == false ? (sample?.units ?? "") : (metadata?.units ?? "")
                    LabeledContent("Value") {
                        Text("\(sample?.rawValue ?? "--") \(units)".trimmingCharacters(in: .whitespaces))
                            .font(.body.monospaced().bold())
                    }
                    LabeledContent("Status") {
                        Text(sample?.isAlarm == true ? "ALARM" : "OK")
                            .foregroundColor(sample?.isAlarm == true ? .red : .green)
                            .bold()
                    }
                    if let sample, sample.timestampMillis > 0 {
                        LabeledContent("UTC Time", value: BatTime.formatUtcFull(sample.timestampMillis))
                        LabeledContent("BAT") {
                            Text(BatTime.toHexBat(sample.timestampBat)).font(.caption.monospaced())
                        }
                    }
                    if let period = metadata?.periodSeconds, period > 0 {
                        LabeledContent("Update Period", value: "\(period)s")
                    }
                }

                Section {
                    Button {
                        onPlot()
                    } label: {
                        Label("Plot Time Series", systemImage: "chart.xyaxis.line")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
            .navigationTitle("Point Details")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close", action: onClose)
                }
            }
        }
        .presentationDetents([.medium])
    }
}

// MARK: - Point Table Editor Sheet (with Visible Sources toggle buttons)

private struct PointTableEditorSheet: View {
    let initial: PointTableConfig
    let availablePointNames: [String]
    let onSave: (PointTableConfig) -> Void
    let onCancel: () -> Void

    @State private var title: String
    @State private var sourcesText: String
    @State private var hiddenSources: Set<String>
    @State private var pointsText: String

    init(
        initial: PointTableConfig,
        availablePointNames: [String],
        onSave: @escaping (PointTableConfig) -> Void,
        onCancel: @escaping () -> Void
    ) {
        self.initial = initial
        self.availablePointNames = availablePointNames
        self.onSave = onSave
        self.onCancel = onCancel
        _title = State(initialValue: initial.title)
        _sourcesText = State(initialValue: initial.sources.joined(separator: ", "))
        _hiddenSources = State(initialValue: initial.hiddenSources)
        _pointsText = State(initialValue: initial.points.joined(separator: "\n"))
    }

    private var parsedSources: [String] {
        var seen = Set<String>()
        return sourcesText
            .components(separatedBy: CharacterSet(charactersIn: ",:\n"))
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty && seen.insert($0).inserted }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Table Title") {
                    TextField("Table Title", text: $title)
                }

                Section("Sources / Columns (comma-separated)") {
                    TextField("e.g. ca01, ca02, ca03", text: $sourcesText)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                }

                if !parsedSources.isEmpty {
                    Section("Visible Sources (tap to show/hide)") {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 84), spacing: 8)], spacing: 8) {
                            ForEach(parsedSources, id: \.self) { src in
                                let isVisible = !hiddenSources.contains(src)
                                Button {
                                    if isVisible {
                                        hiddenSources.insert(src)
                                    } else {
                                        hiddenSources.remove(src)
                                    }
                                } label: {
                                    HStack(spacing: 4) {
                                        if isVisible {
                                            Image(systemName: "checkmark")
                                                .font(.caption2.bold())
                                        }
                                        Text(src)
                                            .font(.subheadline.weight(isVisible ? .semibold : .regular))
                                            .lineLimit(1)
                                    }
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 7)
                                    .padding(.horizontal, 8)
                                    .background(isVisible ? Color.accentColor.opacity(0.2) : Color(.secondarySystemBackground))
                                    .foregroundColor(isVisible ? .accentColor : .secondary.opacity(0.65))
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 8)
                                            .stroke(isVisible ? Color.accentColor : Color.gray.opacity(0.35), lineWidth: 1)
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }

                Section("Point Rows (one per line, '-' for spacer)") {
                    TextEditor(text: $pointsText)
                        .font(.body.monospaced())
                        .frame(minHeight: 140)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)

                    Button("Insert Blank Spacer Row (-)") {
                        if pointsText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            pointsText = "-"
                        } else {
                            pointsText += "\n-"
                        }
                    }
                }
            }
            .navigationTitle("Configure Point Table")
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
                        guard !parsedSources.isEmpty, !pts.isEmpty else { return }
                        let cleanedHidden = hiddenSources.intersection(Set(parsedSources))
                        let updated = PointTableConfig(
                            id: initial.id,
                            title: title.trimmingCharacters(in: .whitespaces).isEmpty ? "Point Table" : title.trimmingCharacters(in: .whitespaces),
                            sources: parsedSources,
                            points: pts,
                            hiddenSources: cleanedHidden
                        )
                        onSave(updated)
                    }
                    .disabled(parsedSources.isEmpty || pointsText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}
