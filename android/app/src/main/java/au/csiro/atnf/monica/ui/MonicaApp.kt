package au.csiro.atnf.monica.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.csiro.atnf.monica.model.ConnectionStatus
import au.csiro.atnf.monica.ui.screens.PointBrowserScreen
import au.csiro.atnf.monica.ui.screens.PointTableScreen
import au.csiro.atnf.monica.ui.screens.ServersScreen
import au.csiro.atnf.monica.ui.screens.TimeSeriesScreen

private enum class MonicaTab(val label: String, val icon: ImageVector) {
    TABLES("Tables", Icons.Default.TableChart),
    GRAPHS("Graphs", Icons.AutoMirrored.Filled.ShowChart),
    POINTS("Points", Icons.AutoMirrored.Filled.List),
    SERVERS("Servers", Icons.Default.Dns)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonicaApp(viewModel: MonicaViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf(MonicaTab.TABLES) }

    val statusColor = when (state.connectionStatus) {
        ConnectionStatus.CONNECTED -> Color(0xFF00C853)
        ConnectionStatus.CONNECTING -> Color(0xFFFFB300)
        ConnectionStatus.ERROR -> Color(0xFFE53935)
        ConnectionStatus.DISCONNECTED -> Color(0xFF9E9E9E)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MoniCA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = state.activeServer?.name ?: "No Server",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar {
                MonicaTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (activeTab) {
                MonicaTab.TABLES -> PointTableScreen(
                    state = state,
                    onSelectTable = viewModel::selectPointTable,
                    onSaveTable = viewModel::savePointTable,
                    onDeleteTable = viewModel::deletePointTable,
                    onSetPollInterval = viewModel::setTablePollInterval,
                    onPlotPoint = { fullName ->
                        viewModel.quickPlotPoint(fullName)
                        activeTab = MonicaTab.GRAPHS
                    }
                )

                MonicaTab.GRAPHS -> TimeSeriesScreen(
                    state = state,
                    onSelectSeries = viewModel::selectTimeSeries,
                    onSaveSeries = viewModel::saveTimeSeries,
                    onDeleteSeries = viewModel::deleteTimeSeries,
                    onSelectSpan = viewModel::updateActiveTimeSeriesSpan,
                    onToggleLive = viewModel::toggleActiveTimeSeriesLive,
                    onSelectPlotStyle = viewModel::updateActiveTimeSeriesPlotStyle,
                    onToggleIncludeZero = viewModel::toggleActiveTimeSeriesIncludeZero,
                    onRefresh = viewModel::refreshTimeSeriesNow
                )

                MonicaTab.POINTS -> PointBrowserScreen(
                    state = state,
                    onPlotPoint = { pointName, sources ->
                        viewModel.quickPlotPointForSources(pointName, sources)
                        activeTab = MonicaTab.GRAPHS
                    },
                    onAddPointToTable = { tableId, pointName, sources ->
                        viewModel.addPointToExistingTable(tableId, pointName, sources)
                        activeTab = MonicaTab.TABLES
                    },
                    onCreateTableForPoint = { title, pointName, sources ->
                        viewModel.createTableForPoint(title, pointName, sources)
                        activeTab = MonicaTab.TABLES
                    }
                )

                MonicaTab.SERVERS -> ServersScreen(
                    state = state,
                    onSelectServer = viewModel::selectServer,
                    onAddServer = viewModel::addServer,
                    onEditServer = viewModel::updateServer,
                    onDeleteServer = viewModel::deleteServer,
                    onReconnect = viewModel::connectToActiveServer
                )
            }
        }
    }
}
