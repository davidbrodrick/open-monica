import SwiftUI

/// Period-delimited collapsible accordion browser of monitor points with search filtering,
/// active alarms banner, multi-source quick plot, and Add-to-Table sheet.
struct PointBrowserView: View {
    @ObservedObject var vm: MonicaViewModel

    @State private var query: String = ""
    @State private var expandedPaths: Set<String> = []
    @State private var tablePickerPoint: GroupedPoint? = nil

    private var groupedPoints: [GroupedPoint] {
        PointTreeBuilder.groupPoints(vm.allPointNames)
    }

    private var isSearching: Bool {
        !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var visibleRows: [VisibleTreeRow] {
        let roots = PointTreeBuilder.buildTree(points: groupedPoints, query: query)
        return PointTreeBuilder.flattenVisible(
            roots: roots,
            expandedPaths: expandedPaths,
            forceExpandAll: isSearching
        )
    }

    var body: some View {
        VStack(spacing: 0) {
            // Active Alarms Banner
            if !vm.activeAlarms.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundColor(.red)
                        Text("\(vm.activeAlarms.count) Active Alarm(s)")
                            .font(.subheadline.bold())
                            .foregroundColor(.red)
                    }
                    ForEach(vm.activeAlarms.prefix(4)) { alarm in
                        Text(alarm.summary)
                            .font(.caption)
                            .lineLimit(1)
                            .foregroundColor(.primary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(10)
                .background(Color.red.opacity(0.12))
                .cornerRadius(10)
                .padding(.horizontal, 12)
                .padding(.top, 8)
            }

            // Search bar
            HStack {
                Image(systemName: "magnifyingglass")
                    .foregroundColor(.secondary)
                TextField("Filter \(groupedPoints.count) monitor points...", text: $query)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                if !query.isEmpty {
                    Button { query = "" } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundColor(.secondary)
                    }
                }
            }
            .padding(10)
            .background(Color(.secondarySystemBackground))
            .cornerRadius(10)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)

            Divider()

            let rows = visibleRows
            if rows.isEmpty {
                VStack {
                    Spacer()
                    Text(isSearching ? "No monitor points match \"\(query)\"" : "No monitor points available")
                        .foregroundColor(.secondary)
                    Spacer()
                }
            } else {
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(rows) { row in
                            switch row {
                            case let .branch(path, segment, pointCount, isExpanded, depth):
                                branchRow(path: path, segment: segment, count: pointCount, isExpanded: isExpanded, depth: depth)
                            case let .leaf(segment, group, depth):
                                leafRow(segment: segment, group: group, depth: depth)
                            }
                            Divider()
                        }
                    }
                }
            }
        }
        .onChange(of: vm.activeServerId) { _ in
            expandedPaths = []
        }
        .sheet(item: $tablePickerPoint) { group in
            AddPointToTableSheet(
                group: group,
                existingTables: vm.pointTables,
                onAddToExisting: { tableId in
                    tablePickerPoint = nil
                    vm.addPointToExistingTable(tableId: tableId, pointName: group.pointName, sources: group.sources)
                },
                onCreateNew: { title in
                    tablePickerPoint = nil
                    vm.createTableForPoint(title: title, pointName: group.pointName, sources: group.sources)
                },
                onCancel: { tablePickerPoint = nil }
            )
        }
    }

    private func branchRow(path: String, segment: String, count: Int, isExpanded: Bool, depth: Int) -> some View {
        let indent = CGFloat(10 + min(depth, 6) * 16)
        let bg: Color = depth == 0
            ? Color(.secondarySystemBackground).opacity(0.6)
            : (depth == 1 ? Color(.secondarySystemBackground).opacity(0.3) : Color(.systemBackground))

        return HStack {
            Image(systemName: isExpanded ? "chevron.down" : "chevron.right")
                .font(.caption.bold())
                .foregroundColor(.accentColor)
                .frame(width: 16)
            Text(segment)
                .font(.subheadline.weight(depth == 0 ? .bold : .semibold))
                .lineLimit(1)
            Spacer()
            Text("\(count)")
                .font(.caption2.weight(.medium))
                .padding(.horizontal, 8)
                .padding(.vertical, 2)
                .background(Color.accentColor.opacity(0.15))
                .foregroundColor(.accentColor)
                .clipShape(Capsule())
        }
        .padding(.leading, indent)
        .padding(.trailing, 12)
        .padding(.vertical, 11)
        .background(bg)
        .contentShape(Rectangle())
        .onTapGesture {
            guard !isSearching else { return }
            if expandedPaths.contains(path) {
                expandedPaths.remove(path)
            } else {
                expandedPaths.insert(path)
            }
        }
    }

    private func leafRow(segment: String, group: GroupedPoint, depth: Int) -> some View {
        let indent = CGFloat(16 + min(depth, 6) * 16)
        let desc = group.sources.compactMap { vm.metadataCache["\($0).\(group.pointName)"]?.description }
            .first { !$0.isEmpty }
        let sourcesSummary: String
        switch group.sources.count {
        case 0: sourcesSummary = "No source prefix"
        case 1: sourcesSummary = "Source: \(group.sources[0])"
        default: sourcesSummary = "\(group.sources.count) sources: \(group.sources.joined(separator: ", "))"
        }

        return HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(segment)
                    .font(.subheadline.monospaced().weight(.medium))
                    .lineLimit(1)
                if let desc {
                    Text(desc)
                        .font(.caption2)
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                }
                Text(sourcesSummary)
                    .font(.caption2)
                    .foregroundColor(.secondary)
                    .lineLimit(1)
            }
            Spacer()
            if !group.sources.isEmpty {
                Button {
                    tablePickerPoint = group
                } label: {
                    Image(systemName: "tablecells")
                        .padding(6)
                }
                .accessibilityLabel("Add \(group.pointName) to table")
            }
            Button {
                vm.quickPlotPointForSources(pointName: group.pointName, sources: group.sources)
            } label: {
                Image(systemName: "chart.xyaxis.line")
                    .padding(6)
            }
            .accessibilityLabel("Plot \(group.pointName)")
        }
        .padding(.leading, indent)
        .padding(.trailing, 10)
        .padding(.vertical, 7)
    }
}

// MARK: - Add Point to Table Sheet

private struct AddPointToTableSheet: View {
    let group: GroupedPoint
    let existingTables: [PointTableConfig]
    let onAddToExisting: (String) -> Void
    let onCreateNew: (String) -> Void
    let onCancel: () -> Void

    @State private var creatingNew: Bool
    @State private var newTitle: String

    init(
        group: GroupedPoint,
        existingTables: [PointTableConfig],
        onAddToExisting: @escaping (String) -> Void,
        onCreateNew: @escaping (String) -> Void,
        onCancel: @escaping () -> Void
    ) {
        self.group = group
        self.existingTables = existingTables
        self.onAddToExisting = onAddToExisting
        self.onCreateNew = onCreateNew
        self.onCancel = onCancel
        _creatingNew = State(initialValue: existingTables.isEmpty)
        _newTitle = State(initialValue: group.pointName)
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text("Includes all \(group.sources.count) source(s): \(group.sources.joined(separator: ", "))")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }

                if !creatingNew {
                    Section("Add to Existing Table") {
                        ForEach(existingTables) { table in
                            Button {
                                onAddToExisting(table.id)
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(table.title).foregroundColor(.primary).font(.body.weight(.medium))
                                    Text("\(table.sources.count) source(s) • \(table.points.filter { $0 != "-" }.count) point(s)")
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                            }
                        }
                    }

                    Section {
                        Button {
                            creatingNew = true
                        } label: {
                            Label("Create New Table", systemImage: "plus")
                        }
                    }
                } else {
                    Section("New Table Title") {
                        TextField("Table Title", text: $newTitle)
                    }
                    if !existingTables.isEmpty {
                        Section {
                            Button("Back to Existing Tables") {
                                creatingNew = false
                            }
                        }
                    }
                }
            }
            .navigationTitle("Add \"\(group.pointName)\"")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
                if creatingNew {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Create") {
                            onCreateNew(newTitle)
                        }
                        .disabled(newTitle.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
