package au.csiro.atnf.monica.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import au.csiro.atnf.monica.data.MonicaPreferences
import au.csiro.atnf.monica.model.AlarmEntry
import au.csiro.atnf.monica.model.ConnectionStatus
import au.csiro.atnf.monica.model.PlotStyle
import au.csiro.atnf.monica.model.PointMetadata
import au.csiro.atnf.monica.model.PointSample
import au.csiro.atnf.monica.model.PointTableConfig
import au.csiro.atnf.monica.model.ServerProfile
import au.csiro.atnf.monica.model.TimeSeriesConfig
import au.csiro.atnf.monica.protocol.BatTime
import au.csiro.atnf.monica.protocol.DemoMonicaDataSource
import au.csiro.atnf.monica.protocol.MonicaAsciiClient
import au.csiro.atnf.monica.protocol.MonicaDataSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class MonicaUiState(
    val servers: List<ServerProfile> = emptyList(),
    val activeServerId: String = MonicaPreferences.DEFAULT_DEMO_ID,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val connectionError: String? = null,

    // Point catalog & metadata
    val allPointNames: List<String> = emptyList(),
    val metadataCache: Map<String, PointMetadata> = emptyMap(),

    // Point Tables
    val pointTables: List<PointTableConfig> = emptyList(),
    val activeTableId: String = "",
    val tableSamples: Map<String, PointSample> = emptyMap(),
    val tableLastUpdatedMs: Long = 0L,
    val tablePollIntervalMs: Long = 2_000L,

    // Time Series
    val timeSeriesList: List<TimeSeriesConfig> = emptyList(),
    val activeTimeSeriesId: String = "",
    val seriesData: Map<String, List<PointSample>> = emptyMap(),
    val seriesLoading: Boolean = false,
    val seriesError: String? = null,
    val seriesLastUpdatedMs: Long = 0L,

    // Active Alarms
    val activeAlarms: List<AlarmEntry> = emptyList()
) {
    val activeServer: ServerProfile?
        get() = servers.find { it.id == activeServerId } ?: servers.firstOrNull()

    val activeTable: PointTableConfig?
        get() = pointTables.find { it.id == activeTableId } ?: pointTables.firstOrNull()

    val activeTimeSeries: TimeSeriesConfig?
        get() = timeSeriesList.find { it.id == activeTimeSeriesId } ?: timeSeriesList.firstOrNull()
}

class MonicaViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = MonicaPreferences(application)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<MonicaUiState> = _uiState.asStateFlow()

    private var dataSource: MonicaDataSource? = null
    private var tablePollJob: Job? = null
    private var seriesPollJob: Job? = null
    private var alarmPollJob: Job? = null

    init {
        connectToActiveServer()
    }

    private fun loadInitialState(): MonicaUiState {
        val servers = prefs.loadServers()
        val activeServerId = prefs.loadActiveServerId()
        val tables = prefs.loadPointTables()
        val series = prefs.loadTimeSeries()
        return MonicaUiState(
            servers = servers,
            activeServerId = activeServerId,
            pointTables = tables,
            activeTableId = tables.firstOrNull()?.id.orEmpty(),
            timeSeriesList = series,
            activeTimeSeriesId = series.firstOrNull()?.id.orEmpty()
        )
    }

    fun selectServer(serverId: String) {
        if (_uiState.value.activeServerId == serverId &&
            _uiState.value.connectionStatus == ConnectionStatus.CONNECTED
        ) {
            return
        }
        prefs.saveActiveServerId(serverId)
        _uiState.update {
            it.copy(
                activeServerId = serverId,
                tableSamples = emptyMap(),
                seriesData = emptyMap(),
                allPointNames = emptyList(),
                metadataCache = emptyMap(),
                activeAlarms = emptyList(),
                connectionError = null
            )
        }
        connectToActiveServer()
    }

    fun addServer(name: String, host: String, port: Int) {
        val profile = ServerProfile(
            id = "srv-${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifEmpty { host.trim() },
            host = host.trim(),
            port = port,
            isDemo = false
        )
        val updated = _uiState.value.servers + profile
        prefs.saveServers(updated)
        _uiState.update { it.copy(servers = updated) }
        selectServer(profile.id)
    }

    fun updateServer(server: ServerProfile) {
        val cleaned = server.copy(
            name = server.name.trim().ifEmpty { server.host.trim() },
            host = server.host.trim()
        )
        val updated = _uiState.value.servers.map { if (it.id == cleaned.id) cleaned else it }
        prefs.saveServers(updated)
        _uiState.update { it.copy(servers = updated) }
        if (_uiState.value.activeServerId == cleaned.id) {
            connectToActiveServer()
        }
    }

    fun deleteServer(serverId: String) {
        val current = _uiState.value.servers
        if (current.size <= 1) return
        val wasActive = _uiState.value.activeServerId == serverId
        val updated = current.filterNot { it.id == serverId }
        prefs.saveServers(updated)
        val newActive = if (wasActive) updated.first().id else _uiState.value.activeServerId
        _uiState.update { it.copy(servers = updated, activeServerId = newActive) }
        if (wasActive || dataSource == null) {
            prefs.saveActiveServerId(newActive)
            connectToActiveServer()
        }
    }

    fun connectToActiveServer() {
        stopBackgroundPolling()
        viewModelScope.launch {
            val prev = dataSource
            dataSource = null
            runCatching { prev?.disconnect() }

            val profile = _uiState.value.activeServer ?: return@launch
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.CONNECTING,
                    connectionError = null
                )
            }

            val source: MonicaDataSource = if (profile.isDemo) {
                DemoMonicaDataSource()
            } else {
                MonicaAsciiClient(host = profile.host, port = profile.port)
            }

            try {
                source.connect()
                dataSource = source
                // Refresh leap seconds if available
                runCatching { source.fetchLeapSeconds() }
                val names = runCatching { source.fetchAllPointNames() }.getOrElse { emptyList() }

                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.CONNECTED,
                        connectionError = null,
                        allPointNames = names
                    )
                }

                startTablePolling()
                startTimeSeriesLoop()
                startAlarmPolling()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.ERROR,
                        connectionError = e.message ?: "Failed to connect to ${profile.host}:${profile.port}"
                    )
                }
            }
        }
    }

    private fun stopBackgroundPolling() {
        tablePollJob?.cancel()
        seriesPollJob?.cancel()
        alarmPollJob?.cancel()
    }

    // ---- Point Table management ----

    fun selectPointTable(tableId: String) {
        _uiState.update { it.copy(activeTableId = tableId) }
        startTablePolling()
    }

    fun savePointTable(config: PointTableConfig) {
        val current = _uiState.value.pointTables
        val exists = current.any { it.id == config.id }
        val updated = if (exists) {
            current.map { if (it.id == config.id) config else it }
        } else {
            current + config
        }
        prefs.savePointTables(updated)
        _uiState.update {
            it.copy(pointTables = updated, activeTableId = config.id)
        }
        startTablePolling()
    }

    fun deletePointTable(tableId: String) {
        val current = _uiState.value.pointTables
        if (current.size <= 1) return
        val updated = current.filterNot { it.id == tableId }
        prefs.savePointTables(updated)
        val nextId = if (_uiState.value.activeTableId == tableId) updated.first().id else _uiState.value.activeTableId
        _uiState.update { it.copy(pointTables = updated, activeTableId = nextId) }
        startTablePolling()
    }

    fun setTablePollInterval(intervalMs: Long) {
        _uiState.update { it.copy(tablePollIntervalMs = intervalMs.coerceIn(1_000L, 60_000L)) }
        startTablePolling()
    }

    private fun startTablePolling() {
        tablePollJob?.cancel()
        val source = dataSource ?: return
        tablePollJob = viewModelScope.launch {
            var fetchedMetadata = false
            while (isActive) {
                val table = _uiState.value.activeTable
                if (table != null) {
                    val fullNames = buildTableFullPointNames(table)
                    if (fullNames.isNotEmpty()) {
                        if (!fetchedMetadata) {
                            val missingMeta = fullNames.filterNot { _uiState.value.metadataCache.containsKey(it) }
                            if (missingMeta.isNotEmpty()) {
                                runCatching { source.fetchDetails(missingMeta) }.onSuccess { meta ->
                                    _uiState.update { st ->
                                        st.copy(metadataCache = st.metadataCache + meta)
                                    }
                                }
                            }
                            fetchedMetadata = true
                        }
                        runCatching { source.poll2(fullNames) }
                            .onSuccess { polled ->
                                _uiState.update { st ->
                                    st.copy(
                                        tableSamples = st.tableSamples + polled,
                                        tableLastUpdatedMs = System.currentTimeMillis()
                                    )
                                }
                            }
                            .onFailure { err ->
                                _uiState.update { st ->
                                    st.copy(
                                        connectionStatus = ConnectionStatus.ERROR,
                                        connectionError = err.message ?: "Polling error"
                                    )
                                }
                            }
                    }
                }
                delay(_uiState.value.tablePollIntervalMs)
            }
        }
    }

    private fun buildTableFullPointNames(table: PointTableConfig): List<String> {
        val names = ArrayList<String>()
        for (pt in table.points) {
            val trimmed = pt.trim()
            if (trimmed.isEmpty() || trimmed == "-") continue
            for (src in table.visibleSources) {
                val s = src.trim()
                if (s.isNotEmpty()) {
                    names.add("$s.$trimmed")
                }
            }
        }
        return names
    }

    // ---- Time Series management ----

    fun selectTimeSeries(seriesId: String) {
        _uiState.update { it.copy(activeTimeSeriesId = seriesId, seriesData = emptyMap(), seriesError = null) }
        startTimeSeriesLoop()
    }

    fun saveTimeSeries(config: TimeSeriesConfig) {
        val current = _uiState.value.timeSeriesList
        val exists = current.any { it.id == config.id }
        val updated = if (exists) {
            current.map { if (it.id == config.id) config else it }
        } else {
            current + config
        }
        prefs.saveTimeSeries(updated)
        _uiState.update {
            it.copy(
                timeSeriesList = updated,
                activeTimeSeriesId = config.id,
                seriesData = emptyMap(),
                seriesError = null
            )
        }
        startTimeSeriesLoop()
    }

    fun deleteTimeSeries(seriesId: String) {
        val current = _uiState.value.timeSeriesList
        if (current.size <= 1) return
        val updated = current.filterNot { it.id == seriesId }
        prefs.saveTimeSeries(updated)
        val nextId = if (_uiState.value.activeTimeSeriesId == seriesId) updated.first().id else _uiState.value.activeTimeSeriesId
        _uiState.update { it.copy(timeSeriesList = updated, activeTimeSeriesId = nextId, seriesData = emptyMap()) }
        startTimeSeriesLoop()
    }

    fun updateActiveTimeSeriesSpan(spanMillis: Long) {
        val active = _uiState.value.activeTimeSeries ?: return
        saveTimeSeries(active.copy(spanMillis = spanMillis, isLive = true))
    }

    fun toggleActiveTimeSeriesLive() {
        val active = _uiState.value.activeTimeSeries ?: return
        val now = System.currentTimeMillis()
        val updated = if (active.isLive) {
            active.copy(
                isLive = false,
                customStartMillis = now - active.spanMillis,
                customEndMillis = now
            )
        } else {
            active.copy(isLive = true, customStartMillis = null, customEndMillis = null)
        }
        saveTimeSeries(updated)
    }

    fun updateActiveTimeSeriesPlotStyle(style: PlotStyle) {
        val active = _uiState.value.activeTimeSeries ?: return
        saveTimeSeries(active.copy(plotStyle = style))
    }

    fun toggleActiveTimeSeriesIncludeZero() {
        val active = _uiState.value.activeTimeSeries ?: return
        saveTimeSeries(active.copy(includeZero = !active.includeZero, autoScale = true))
    }

    /**
     * Quick-plot a single monitor point (e.g., when tapping a cell in a Point Table).
     */
    fun quickPlotPoint(fullPointName: String) {
        val existing = _uiState.value.timeSeriesList.find {
            it.pointNames.size == 1 && it.pointNames.first() == fullPointName
        }
        if (existing != null) {
            selectTimeSeries(existing.id)
            return
        }
        val meta = _uiState.value.metadataCache[fullPointName]
        val newConfig = TimeSeriesConfig(
            id = "ts-${UUID.randomUUID().toString().take(8)}",
            title = fullPointName,
            pointNames = listOf(fullPointName),
            spanMillis = 15 * 60 * 1000L,
            isLive = true,
            yAxisLabel = meta?.units.orEmpty()
        )
        saveTimeSeries(newConfig)
    }

    /**
     * Quick-plot a monitor point across all of its sources (one trace per source).
     */
    fun quickPlotPointForSources(pointName: String, sources: List<String>) {
        val fullNames = if (sources.isEmpty()) {
            listOf(pointName)
        } else {
            sources.map { "$it.$pointName" }
        }
        val existing = _uiState.value.timeSeriesList.find { it.pointNames == fullNames }
        if (existing != null) {
            selectTimeSeries(existing.id)
            return
        }
        val units = fullNames.firstNotNullOfOrNull { _uiState.value.metadataCache[it]?.units?.takeIf { u -> u.isNotEmpty() } }
            .orEmpty()
        val newConfig = TimeSeriesConfig(
            id = "ts-${UUID.randomUUID().toString().take(8)}",
            title = pointName,
            pointNames = fullNames,
            spanMillis = 15 * 60 * 1000L,
            isLive = true,
            yAxisLabel = units
        )
        saveTimeSeries(newConfig)
    }

    /**
     * Add a monitor point (and all of its sources) to an existing Point Table.
     */
    fun addPointToExistingTable(tableId: String, pointName: String, sources: List<String>) {
        val existing = _uiState.value.pointTables.find { it.id == tableId } ?: return
        val mergedSources = (existing.sources + sources.filter { it.isNotBlank() }).distinct()
        val mergedPoints = if (existing.points.any { it.trim() == pointName }) {
            existing.points
        } else {
            existing.points + pointName
        }
        savePointTable(existing.copy(sources = mergedSources, points = mergedPoints))
    }

    /**
     * Create a new Point Table for a monitor point including all of its sources.
     */
    fun createTableForPoint(title: String, pointName: String, sources: List<String>) {
        val cleanSources = sources.filter { it.isNotBlank() }.distinct()
        if (cleanSources.isEmpty()) return
        val newTable = PointTableConfig(
            id = "table-${UUID.randomUUID().toString().take(8)}",
            title = title.trim().ifEmpty { pointName },
            sources = cleanSources,
            points = listOf(pointName)
        )
        savePointTable(newTable)
    }

    fun refreshTimeSeriesNow() {
        startTimeSeriesLoop()
    }

    private fun startTimeSeriesLoop() {
        seriesPollJob?.cancel()
        val source = dataSource ?: return
        seriesPollJob = viewModelScope.launch {
            val config = _uiState.value.activeTimeSeries ?: return@launch
            if (config.pointNames.isEmpty()) {
                _uiState.update { it.copy(seriesData = emptyMap(), seriesLoading = false) }
                return@launch
            }

            _uiState.update { it.copy(seriesLoading = true, seriesError = null) }

            // Fetch metadata if missing
            val missingMeta = config.pointNames.filterNot { _uiState.value.metadataCache.containsKey(it) }
            if (missingMeta.isNotEmpty()) {
                runCatching { source.fetchDetails(missingMeta) }.onSuccess { meta ->
                    _uiState.update { st -> st.copy(metadataCache = st.metadataCache + meta) }
                }
            }

            // Initial archive load via `between`
            val nowMs = System.currentTimeMillis()
            val endMs = if (config.isLive) nowMs else (config.customEndMillis ?: nowMs)
            val startMs = if (config.isLive) (nowMs - config.spanMillis) else (config.customStartMillis ?: (endMs - config.spanMillis))
            val startBat = BatTime.epochMillisToBat(startMs)
            val endBat = BatTime.epochMillisToBat(endMs)

            val loaded = LinkedHashMap<String, List<PointSample>>()
            try {
                for (pt in config.pointNames) {
                    val samples = source.fetchBetween(pt, startBat, endBat, withAlarms = true)
                    loaded[pt] = samples
                }
                _uiState.update {
                    it.copy(
                        seriesData = loaded,
                        seriesLoading = false,
                        seriesError = null,
                        seriesLastUpdatedMs = System.currentTimeMillis()
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        seriesLoading = false,
                        seriesError = e.message ?: "Failed to load archive data"
                    )
                }
                return@launch
            }

            // If Live mode, periodically append new samples via `since` and trim to rolling window
            if (!config.isLive) return@launch

            while (isActive) {
                delay(3_000L)
                val liveNowMs = System.currentTimeMillis()
                val cutoffMs = liveNowMs - config.spanMillis
                val currentMap = _uiState.value.seriesData.toMutableMap()

                for (pt in config.pointNames) {
                    val existing = currentMap[pt].orEmpty()
                    val lastBat = existing.lastOrNull()?.timestampBat
                        ?: BatTime.epochMillisToBat(cutoffMs)
                    runCatching { source.fetchSince(pt, lastBat + 1L, withAlarms = true) }
                        .onSuccess { delta ->
                            val merged = (existing + delta)
                                .distinctBy { it.timestampBat }
                                .filter { it.timestampMillis >= cutoffMs }
                                .sortedBy { it.timestampMillis }
                            currentMap[pt] = merged
                        }
                }

                _uiState.update {
                    it.copy(
                        seriesData = currentMap,
                        seriesLastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    // ---- Alarms polling ----

    private fun startAlarmPolling() {
        alarmPollJob?.cancel()
        val source = dataSource ?: return
        alarmPollJob = viewModelScope.launch {
            while (isActive) {
                runCatching { source.fetchAlarms() }.onSuccess { alarms ->
                    _uiState.update { it.copy(activeAlarms = alarms) }
                }
                delay(10_000L)
            }
        }
    }

    override fun onCleared() {
        stopBackgroundPolling()
        val src = dataSource
        dataSource = null
        if (src != null) {
            viewModelScope.launch { runCatching { src.disconnect() } }
        }
        super.onCleared()
    }
}
