import SwiftUI

@main
struct MoniCAApp: App {
    @StateObject private var viewModel = MonicaViewModel()

    var body: some Scene {
        WindowGroup {
            ContentView(vm: viewModel)
        }
    }
}

struct ContentView: View {
    @ObservedObject var vm: MonicaViewModel

    private var statusColor: Color {
        switch vm.connectionStatus {
        case .connected: return .green
        case .connecting: return .orange
        case .error: return .red
        case .disconnected: return .gray
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            // Compact status header across all tabs
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("MoniCA")
                        .font(.headline.bold())
                    HStack(spacing: 6) {
                        Circle()
                            .fill(statusColor)
                            .frame(width: 8, height: 8)
                        Text(vm.activeServer?.name ?? "No Server")
                            .font(.caption)
                            .foregroundColor(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(Color(.systemBackground))

            Divider()

            TabView(selection: $vm.selectedTab) {
                PointTableView(vm: vm)
                    .tabItem {
                        Label("Tables", systemImage: "tablecells")
                    }
                    .tag(MonicaTab.tables)

                TimeSeriesView(vm: vm)
                    .tabItem {
                        Label("Graphs", systemImage: "chart.xyaxis.line")
                    }
                    .tag(MonicaTab.graphs)

                PointBrowserView(vm: vm)
                    .tabItem {
                        Label("Points", systemImage: "list.bullet.indent")
                    }
                    .tag(MonicaTab.points)

                ServersView(vm: vm)
                    .tabItem {
                        Label("Servers", systemImage: "server.rack")
                    }
                    .tag(MonicaTab.servers)
            }
        }
    }
}
