package au.csiro.atnf.monica.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import au.csiro.atnf.monica.model.PointMetadata
import au.csiro.atnf.monica.model.PointSample
import au.csiro.atnf.monica.model.PointTableConfig
import au.csiro.atnf.monica.protocol.BatTime
import au.csiro.atnf.monica.ui.MonicaUiState
import au.csiro.atnf.monica.ui.theme.MonicaAlarmBgDark
import au.csiro.atnf.monica.ui.theme.MonicaAlarmBgLight
import au.csiro.atnf.monica.ui.theme.MonicaAlarmTextDark
import au.csiro.atnf.monica.ui.theme.MonicaAlarmTextLight
import au.csiro.atnf.monica.ui.theme.MonicaStaleText
import java.util.UUID

/**
 * Displays live MoniCA monitor points in a grid (rows = point names, columns = sources, right = units),
 * mirroring the Java GUI's `ATPointTable` / `PointTableModel`.
 */
@Composable
fun PointTableScreen(
    state: MonicaUiState,
    onSelectTable: (String) -> Unit,
    onSaveTable: (PointTableConfig) -> Unit,
    onDeleteTable: (String) -> Unit,
    onSetPollInterval: (Long) -> Unit,
    onPlotPoint: (String) -> Unit
) {
    var editingTable by remember { mutableStateOf<PointTableConfig?>(null) }
    var inspectedPoint by remember { mutableStateOf<String?>(null) }

    val activeTable = state.activeTable
    val isDark = isSystemInDarkTheme()
    val horizontalScrollState = rememberScrollState()

    Column(modifier = Modifier.fillMaxSize()) {
        // Saved Point Table selector bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.pointTables.forEach { table ->
                FilterChip(
                    selected = table.id == activeTable?.id,
                    onClick = { onSelectTable(table.id) },
                    label = { Text(table.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
            OutlinedButton(
                onClick = {
                    editingTable = PointTableConfig(
                        id = "table-${UUID.randomUUID().toString().take(8)}",
                        title = "New Table",
                        sources = listOf("ca01", "ca02"),
                        points = listOf("ant.az", "ant.el")
                    )
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Table", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New")
            }
        }

        // Toolbar for active table: last updated, poll rate, edit/delete
        if (activeTable != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.tableLastUpdatedMs > 0L) {
                            "Updated ${BatTime.formatUtcFull(state.tableLastUpdatedMs)}"
                        } else {
                            "Waiting for data..."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val nextRate = when (state.tablePollIntervalMs) {
                        1_000L -> 2_000L
                        2_000L -> 5_000L
                        5_000L -> 10_000L
                        else -> 1_000L
                    }
                    TextButton(onClick = { onSetPollInterval(nextRate) }) {
                        Text("${state.tablePollIntervalMs / 1000}s poll", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = { editingTable = activeTable }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit table")
                    }
                    if (state.pointTables.size > 1) {
                        IconButton(onClick = { onDeleteTable(activeTable.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete table")
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        val visibleSources = activeTable?.visibleSources.orEmpty()
        if (activeTable == null || activeTable.sources.isEmpty() || activeTable.points.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No points configured. Tap Edit or New to add sources and points.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (visibleSources.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "All sources are currently hidden. Tap Edit to show sources.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val pointColWidth = 148.dp
            val sourceColWidth = 92.dp
            val unitsColWidth = 64.dp
            val nowMs = System.currentTimeMillis()

            // Sticky Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    text = "Point",
                    modifier = Modifier
                        .width(pointColWidth)
                        .padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Row(modifier = Modifier.horizontalScroll(horizontalScrollState)) {
                    visibleSources.forEach { src ->
                        Text(
                            text = src,
                            modifier = Modifier
                                .width(sourceColWidth)
                                .padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Units",
                        modifier = Modifier
                            .width(unitsColWidth)
                            .padding(horizontal = 6.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Start,
                        maxLines = 1
                    )
                }
            }

            HorizontalDivider()

            // Data Rows
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(activeTable.points) { rowIdx, rawPoint ->
                    val pt = rawPoint.trim()
                    if (pt.isEmpty() || pt == "-") {
                        // Spacer row matching ATPointTable's "-" divider
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                        )
                    } else {
                        val rowBg = if (rowIdx % 2 == 0) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                        }

                        // Resolve units from the first visible source that has metadata or sample units
                        val firstFullName = "${visibleSources.first()}.$pt"
                        val rowUnits = visibleSources.firstNotNullOfOrNull { src ->
                            val full = "$src.$pt"
                            state.metadataCache[full]?.units?.takeIf { it.isNotEmpty() }
                                ?: state.tableSamples[full]?.units?.takeIf { it.isNotEmpty() }
                        }.orEmpty()

                        val rowDesc = state.metadataCache[firstFullName]?.description.orEmpty()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Sticky left point name cell
                            Column(
                                modifier = Modifier
                                    .width(pointColWidth)
                                    .clickable { inspectedPoint = firstFullName }
                                    .padding(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = pt,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (rowDesc.isNotEmpty()) {
                                    Text(
                                        text = rowDesc,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 10.sp
                                    )
                                }
                            }

                            // Horizontally synchronized source value cells + units
                            Row(
                                modifier = Modifier.horizontalScroll(horizontalScrollState),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                visibleSources.forEach { src ->
                                    val fullName = "$src.$pt"
                                    val sample = state.tableSamples[fullName]
                                    val meta = state.metadataCache[fullName]
                                    val isStale = isSampleStale(sample, meta, nowMs)
                                    val isAlarm = sample?.isAlarm == true && !isStale

                                    val cellBg = when {
                                        isAlarm && isDark -> MonicaAlarmBgDark
                                        isAlarm && !isDark -> MonicaAlarmBgLight
                                        else -> Color.Transparent
                                    }
                                    val cellTextColor = when {
                                        sample == null || sample.isMissing -> MonicaStaleText
                                        isStale -> MonicaStaleText
                                        isAlarm && isDark -> MonicaAlarmTextDark
                                        isAlarm && !isDark -> MonicaAlarmTextLight
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(sourceColWidth)
                                            .padding(horizontal = 2.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(cellBg)
                                            .clickable { inspectedPoint = fullName }
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Text(
                                            text = sample?.rawValue ?: "--",
                                            color = cellTextColor,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = if (isAlarm) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Text(
                                    text = rowUnits,
                                    modifier = Modifier
                                        .width(unitsColWidth)
                                        .padding(horizontal = 6.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }

    // Point Inspection Dialog with quick "Plot Time Series" action
    inspectedPoint?.let { fullName ->
        val sample = state.tableSamples[fullName]
        val meta = state.metadataCache[fullName]
        AlertDialog(
            onDismissRequest = { inspectedPoint = null },
            title = { Text(fullName, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!meta?.description.isNullOrEmpty()) {
                        Text(meta.description, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        "Value: ${sample?.rawValue ?: "--"} ${sample?.units?.ifEmpty { meta?.units.orEmpty() } ?: ""}".trim(),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Status: ${if (sample?.isAlarm == true) "ALARM" else "OK"}",
                        color = if (sample?.isAlarm == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    )
                    if (sample != null && sample.timestampMillis > 0L) {
                        Text("Time: ${BatTime.formatUtcFull(sample.timestampMillis)}", style = MaterialTheme.typography.bodySmall)
                        Text("BAT: ${BatTime.toHexBat(sample.timestampBat)}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    }
                    if (meta != null && meta.periodSeconds > 0.0) {
                        Text("Update period: ${meta.periodSeconds}s", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    inspectedPoint = null
                    onPlotPoint(fullName)
                }) {
                    Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Plot Time Series")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedPoint = null }) { Text("Close") }
            }
        )
    }

    // Point Table Editor Dialog
    editingTable?.let { initial ->
        PointTableEditorDialog(
            initial = initial,
            availablePointNames = state.allPointNames,
            onDismiss = { editingTable = null },
            onSave = { updated ->
                onSaveTable(updated)
                editingTable = null
            }
        )
    }
}

private fun isSampleStale(sample: PointSample?, meta: PointMetadata?, nowMs: Long): Boolean {
    if (sample == null || sample.isMissing || sample.timestampMillis <= 0L) return false
    val periodSec = meta?.periodSeconds ?: return false
    if (periodSec <= 0.0) return false
    val ageMs = nowMs - sample.timestampMillis
    return ageMs > (periodSec * 2_000.0).toLong().coerceAtLeast(10_000L)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PointTableEditorDialog(
    initial: PointTableConfig,
    availablePointNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (PointTableConfig) -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var sourcesText by remember { mutableStateOf(initial.sources.joinToString(", ")) }
    var hiddenSources by remember { mutableStateOf(initial.hiddenSources) }
    var pointsText by remember { mutableStateOf(initial.points.joinToString("\n")) }

    val parsedSources = remember(sourcesText) {
        sourcesText.split(',', ':', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    val discoveredSources = remember(availablePointNames) {
        availablePointNames.map { it.substringBefore('.', "") }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Point Table") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Table Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sourcesText,
                    onValueChange = { sourcesText = it },
                    label = { Text("Sources / Columns (comma-separated)") },
                    supportingText = {
                        if (discoveredSources.isNotEmpty()) {
                            Text("Available: ${discoveredSources.take(8).joinToString(", ")}")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (parsedSources.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Visible Sources (tap to show/hide)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            parsedSources.forEach { src ->
                                val isVisible = src !in hiddenSources
                                FilterChip(
                                    selected = isVisible,
                                    onClick = {
                                        hiddenSources = if (isVisible) {
                                            hiddenSources + src
                                        } else {
                                            hiddenSources - src
                                        }
                                    },
                                    leadingIcon = if (isVisible) {
                                        {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    label = { Text(src) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = pointsText,
                    onValueChange = { pointsText = it },
                    label = { Text("Point Rows (one per line, '-' for spacer)") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        pointsText = if (pointsText.isBlank()) "-" else "$pointsText\n-"
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Insert Blank Spacer Row (-)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val points = pointsText.lines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    if (parsedSources.isNotEmpty() && points.isNotEmpty()) {
                        val cleanedHidden = hiddenSources.intersect(parsedSources.toSet())
                        onSave(
                            initial.copy(
                                title = title.trim().ifEmpty { "Point Table" },
                                sources = parsedSources,
                                hiddenSources = cleanedHidden,
                                points = points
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
