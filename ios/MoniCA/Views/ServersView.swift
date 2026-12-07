import SwiftUI

private let minPort = 1
private let maxPort = 65535

/// Manages MoniCA server connections (TCP ASCII interface on port 8051 by default,
/// plus the built-in simulated observatory demo server).
struct ServersView: View {
    @ObservedObject var vm: MonicaViewModel

    @State private var showAddSheet = false
    @State private var editingServer: ServerProfile? = nil

    var body: some View {
        List {
            Section("Connection Status") {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text(statusSummary)
                            .font(.subheadline)
                            .foregroundColor(vm.connectionStatus == .error ? .red : .primary)
                        Spacer()
                        Button {
                            vm.connectToActiveServer()
                        } label: {
                            Label("Reconnect", systemImage: "arrow.clockwise")
                                .font(.caption.weight(.medium))
                        }
                        .buttonStyle(.bordered)
                    }
                    Text("Connects directly to MoniCA's built-in ASCII socket interface (ASCIIPort, default 8051).")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                .padding(.vertical, 4)
            }

            Section {
                ForEach(vm.servers) { srv in
                    let isSelected = srv.id == vm.activeServerId
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(srv.name)
                                .font(.subheadline.weight(.semibold))
                            Text(srv.isDemo ? "Built-in ATCA simulator" : "\(srv.host):\(srv.port)")
                                .font(.caption.monospaced())
                                .foregroundColor(.secondary)
                        }
                        Spacer()
                        if isSelected {
                            Image(systemName: "checkmark.circle.fill")
                                .foregroundColor(.accentColor)
                        }
                        if !srv.isDemo {
                            Button {
                                editingServer = srv
                            } label: {
                                Image(systemName: "pencil")
                            }
                            .buttonStyle(.borderless)
                            .padding(.leading, 8)
                            .accessibilityLabel("Edit server")

                            if vm.servers.count > 1 {
                                Button(role: .destructive) {
                                    vm.deleteServer(srv.id)
                                } label: {
                                    Image(systemName: "trash")
                                }
                                .buttonStyle(.borderless)
                                .padding(.leading, 8)
                                .accessibilityLabel("Delete server")
                            }
                        }
                    }
                    .contentShape(Rectangle())
                    .onTapGesture {
                        vm.selectServer(srv.id)
                    }
                }
            } header: {
                HStack {
                    Text("Saved Servers")
                    Spacer()
                    Button {
                        showAddSheet = true
                    } label: {
                        Label("Add Server", systemImage: "plus")
                            .font(.caption.bold())
                    }
                }
            }
        }
        .sheet(isPresented: $showAddSheet) {
            ServerEditorSheet(
                title: "Add MoniCA Server",
                confirmLabel: "Connect",
                initialName: "",
                initialHost: "",
                initialPort: 8051,
                onConfirm: { name, host, port in
                    vm.addServer(name: name, host: host, port: port)
                    showAddSheet = false
                },
                onCancel: { showAddSheet = false }
            )
        }
        .sheet(item: $editingServer) { srv in
            ServerEditorSheet(
                title: "Edit MoniCA Server",
                confirmLabel: "Save",
                initialName: srv.name,
                initialHost: srv.host,
                initialPort: srv.port,
                onConfirm: { name, host, port in
                    vm.updateServer(ServerProfile(id: srv.id, name: name, host: host, port: port, isDemo: false))
                    editingServer = nil
                },
                onCancel: { editingServer = nil }
            )
        }
    }

    private var statusSummary: String {
        switch vm.connectionStatus {
        case .connected:
            return "Connected to \(vm.activeServer?.name ?? "") (\(vm.allPointNames.count) points)"
        case .connecting:
            return "Connecting to \(vm.activeServer?.host ?? ""):\(vm.activeServer?.port ?? 8051)..."
        case .error:
            return "Error: \(vm.connectionError ?? "Connection failed")"
        case .disconnected:
            return "Disconnected"
        }
    }
}

// MARK: - Add / Edit Server Sheet with Numeric Keyboard & Port Validation (1..65535)

private struct ServerEditorSheet: View {
    let title: String
    let confirmLabel: String
    let onConfirm: (String, String, Int) -> Void
    let onCancel: () -> Void

    @State private var name: String
    @State private var host: String
    @State private var portText: String

    init(
        title: String,
        confirmLabel: String,
        initialName: String,
        initialHost: String,
        initialPort: Int,
        onConfirm: @escaping (String, String, Int) -> Void,
        onCancel: @escaping () -> Void
    ) {
        self.title = title
        self.confirmLabel = confirmLabel
        self.onConfirm = onConfirm
        self.onCancel = onCancel
        _name = State(initialValue: initialName)
        _host = State(initialValue: initialHost)
        _portText = State(initialValue: String(initialPort))
    }

    private var parsedPort: Int? {
        Int(portText.trimmingCharacters(in: .whitespaces))
    }

    private var isPortValid: Bool {
        guard let p = parsedPort else { return false }
        return p >= minPort && p <= maxPort
    }

    private var isHostValid: Bool {
        !host.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Server Details") {
                    TextField("Display Name (optional)", text: $name)
                    TextField("Hostname or IP (e.g. monhost.example.org)", text: $host)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .keyboardType(.URL)
                }

                Section {
                    TextField("ASCII Port (default 8051)", text: $portText)
                        .keyboardType(.numberPad)
                        .onChange(of: portText) { newValue in
                            let filtered = String(newValue.filter(\.isNumber).prefix(5))
                            if filtered != newValue {
                                portText = filtered
                            }
                        }
                    if !isPortValid {
                        Text("Port must be between \(minPort) and \(maxPort).")
                            .font(.caption)
                            .foregroundColor(.red)
                    }
                } header: {
                    Text("ASCII Port")
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(confirmLabel) {
                        if let port = parsedPort, isHostValid, isPortValid {
                            onConfirm(name, host, port)
                        }
                    }
                    .disabled(!isHostValid || !isPortValid)
                }
            }
        }
        .presentationDetents([.medium])
    }
}
