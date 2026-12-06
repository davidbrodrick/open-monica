package au.csiro.atnf.monica.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import au.csiro.atnf.monica.model.PlotStyle
import au.csiro.atnf.monica.model.TimeSeriesConfig
import au.csiro.atnf.monica.model.ValueMarker
import au.csiro.atnf.monica.protocol.BatTime
import au.csiro.atnf.monica.ui.MonicaUiState
import au.csiro.atnf.monica.ui.components.ScrubReadout
import au.csiro.atnf.monica.ui.components.TimeSeriesChart
import au.csiro.atnf.monica.ui.theme.SeriesPalette
import java.util.UUID

private val TIME_SPAN_PRESETS = listOf(
    "5m" to 5 * 60 * 1000L,
    "15m" to 15 * 60 * 1000L,
    "1h" to 60 * 60 * 1000L,
    "6h" to 6 * 60 * 60 * 1000L,
    "24h" to 24 * 60 * 60 * 1000L
)

/**
 * Time Series screen mirroring MoniCA Java GUI's `ATTimeSeries`.
 * Supports multiple overlaid points, live rolling updates or paused archival inspection,
 * time span presets, plot style switching, zero-inclusion, threshold markers, and touch scrubbing.
 */
@Composable
fun TimeSeriesScreen(
    state: MonicaUiState,
    onSelectSeries: (String) -> Unit,
    onSaveSeries: (TimeSeriesConfig) -> Unit,
    onDeleteSeries: (String) -> Unit,
    onSelectSpan: (Long) -> Unit,
    onToggleLive: () -> Unit,
    onSelectPlotStyle: (PlotStyle) -> Unit,
    onToggleIncludeZero: () -> Unit,
    onRefresh: () -> Unit
) {
    var editingConfig by remember { mutableStateOf<TimeSeriesConfig?>(null) }
    var scrubReadout by remember(state.activeTimeSeriesId) { mutableStateOf<ScrubReadout?>(null) }

    val active = state.activeTimeSeries

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // Saved Time Series selector bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.timeSeriesList.forEach { cfg ->
                FilterChip(
                    selected = cfg.id == active?.id,
                    onClick = { onSelectSeries(cfg.id) },
                    label = { Text(cfg.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
            OutlinedButton(
                onClick = {
                    editingConfig = TimeSeriesConfig(
                        id = "ts-${UUID.randomUUID().toString().take(8)}",
                        title = "New Graph",
                        pointNames = state.allPointNames.take(2)
                    )
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Graph", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New")
            }
        }

        if (active == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("No time series configured. Tap New to create one.")
            }
        } else {
            // Controls row: Live/Paused, Refresh, Edit, Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = active.isLive,
                        onClick = onToggleLive,
                        leadingIcon = {
                            Icon(
                                if (active.isLive) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(if (active.isLive) "Live" else "Paused") }
                    )
                    if (active.yAxisLabel.isNotEmpty()) {
                        Text(
                            text = "Y: ${active.yAxisLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh graph")
                    }
                    IconButton(onClick = { editingConfig = active }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit graph")
                    }
                    if (state.timeSeriesList.size > 1) {
                        IconButton(onClick = { onDeleteSeries(active.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete graph")
                        }
                    }
                }
            }

            // Time span & display option chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TIME_SPAN_PRESETS.forEach { (label, spanMs) ->
                    FilterChip(
                        selected = active.spanMillis == spanMs,
                        onClick = { onSelectSpan(spanMs) },
                        label = { Text(label) }
                    )
                }
                Spacer(Modifier.width(6.dp))
                val nextStyle = when (active.plotStyle) {
                    PlotStyle.LINES -> PlotStyle.LINES_AND_DOTS
                    PlotStyle.LINES_AND_DOTS -> PlotStyle.DOTS
                    PlotStyle.DOTS -> PlotStyle.LINES
                }
                OutlinedButton(onClick = { onSelectPlotStyle(nextStyle) }) {
                    Text(active.plotStyle.label, style = MaterialTheme.typography.labelSmall)
                }
                FilterChip(
                    selected = active.includeZero,
                    onClick = onToggleIncludeZero,
                    label = { Text("0-base") }
                )
            }

            // Main Chart Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .padding(8.dp)
                ) {
                    if (state.seriesLoading && state.seriesData.isEmpty()) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    } else if (state.seriesError != null && state.seriesData.isEmpty()) {
                        Text(
                            text = state.seriesError,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        TimeSeriesChart(
                            config = active,
                            seriesData = state.seriesData,
                            modifier = Modifier.fillMaxSize(),
                            onScrubChange = { scrubReadout = it }
                        )
                    }
                }
            }

            // Crosshair Scrub Readout Card (shown when user taps/drags on chart)
            scrubReadout?.let { readout ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    )
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cursor: ${BatTime.formatUtcFull(readout.timestampMillis)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(onClick = { scrubReadout = null }) {
                                Text("Clear", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        readout.values.forEach { (ptName, sample, color) ->
                            val units = state.metadataCache[ptName]?.units.orEmpty()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(ptName, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    text = "${sample?.rawValue ?: "--"} $units".trim() +
                                        if (sample?.isAlarm == true) " [ALARM]" else "",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (sample?.isAlarm == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            // Legend & Latest Values Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Plotted Series (drag chart to inspect, double-tap to clear)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    active.pointNames.forEachIndexed { idx, ptName ->
                        val color = SeriesPalette[idx % SeriesPalette.size]
                        val samples = state.seriesData[ptName].orEmpty()
                        val latest = samples.lastOrNull()
                        val meta = state.metadataCache[ptName]
                        val units = meta?.units.orEmpty()
                        val numericVals = samples.mapNotNull { it.numericValue }
                        val minStr = numericVals.minOrNull()?.let { "%.2f".format(it) } ?: "--"
                        val maxStr = numericVals.maxOrNull()?.let { "%.2f".format(it) } ?: "--"

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(color)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = ptName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${samples.size} pts | min $minStr | max $maxStr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = "${latest?.rawValue ?: "--"} $units".trim(),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (latest?.isAlarm == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    editingConfig?.let { initial ->
        TimeSeriesEditorDialog(
            initial = initial,
            onDismiss = { editingConfig = null },
            onSave = { updated ->
                onSaveSeries(updated)
                editingConfig = null
            }
        )
    }
}

@Composable
private fun TimeSeriesEditorDialog(
    initial: TimeSeriesConfig,
    onDismiss: () -> Unit,
    onSave: (TimeSeriesConfig) -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var pointsText by remember { mutableStateOf(initial.pointNames.joinToString("\n")) }
    var yAxisLabel by remember { mutableStateOf(initial.yAxisLabel) }
    var autoScale by remember { mutableStateOf(initial.autoScale) }
    var allowBreaks by remember { mutableStateOf(initial.allowLineBreaks) }
    var minYText by remember { mutableStateOf(initial.manualMinY?.toString().orEmpty()) }
    var maxYText by remember { mutableStateOf(initial.manualMaxY?.toString().orEmpty()) }
    var markerValueText by remember { mutableStateOf(initial.markers.firstOrNull()?.value?.toString().orEmpty()) }
    var markerLabelText by remember { mutableStateOf(initial.markers.firstOrNull()?.label ?: "Threshold") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Time Series") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Graph Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pointsText,
                    onValueChange = { pointsText = it },
                    label = { Text("Full Point Names (one per line, e.g. ca01.ant.az)") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = yAxisLabel,
                    onValueChange = { yAxisLabel = it },
                    label = { Text("Y-Axis Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = autoScale, onCheckedChange = { autoScale = it })
                    Text("Auto-Scale Y Axis")
                }
                if (!autoScale) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minYText,
                            onValueChange = { minYText = it },
                            label = { Text("Min Y") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxYText,
                            onValueChange = { maxYText = it },
                            label = { Text("Max Y") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowBreaks, onCheckedChange = { allowBreaks = it })
                    Text("Allow Line Breaks on Missing Data")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = markerLabelText,
                        onValueChange = { markerLabelText = it },
                        label = { Text("Marker Label") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = markerValueText,
                        onValueChange = { markerValueText = it },
                        label = { Text("Marker Y") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val points = pointsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val markerVal = markerValueText.trim().toDoubleOrNull()
                    val markers = if (markerVal != null) {
                        listOf(ValueMarker(label = markerLabelText.trim().ifEmpty { "Marker" }, value = markerVal))
                    } else {
                        emptyList()
                    }
                    if (points.isNotEmpty()) {
                        onSave(
                            initial.copy(
                                title = title.trim().ifEmpty { "Time Series" },
                                pointNames = points,
                                yAxisLabel = yAxisLabel.trim(),
                                autoScale = autoScale,
                                manualMinY = minYText.trim().toDoubleOrNull(),
                                manualMaxY = maxYText.trim().toDoubleOrNull(),
                                allowLineBreaks = allowBreaks,
                                markers = markers
                            )
                        )
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
