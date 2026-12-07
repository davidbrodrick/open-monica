package au.csiro.atnf.monica.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import au.csiro.atnf.monica.model.PointTableConfig
import au.csiro.atnf.monica.ui.MonicaUiState

/**
 * Hierarchical period-delimited accordion browser of monitor points (similar to the Java GUI tree),
 * with search filtering, source summaries at leaf nodes, and one-tap actions to plot all sources
 * or add a point (with all of its sources) to a new or existing Point Table.
 */
@Composable
fun PointBrowserScreen(
    state: MonicaUiState,
    onPlotPoint: (pointName: String, sources: List<String>) -> Unit,
    onAddPointToTable: (tableId: String, pointName: String, sources: List<String>) -> Unit,
    onCreateTableForPoint: (title: String, pointName: String, sources: List<String>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var expandedPaths by remember(state.activeServerId) { mutableStateOf(emptySet<String>()) }
    var tablePickerPoint by remember { mutableStateOf<GroupedPoint?>(null) }

    val groupedPoints = remember(state.allPointNames) {
        PointTreeBuilder.groupPoints(state.allPointNames)
    }

    val treeRoots = remember(groupedPoints, query) {
        PointTreeBuilder.buildTree(groupedPoints, query)
    }

    val isSearching = query.isNotBlank()
    val visibleRows = remember(treeRoots, expandedPaths, isSearching) {
        PointTreeBuilder.flattenVisible(
            roots = treeRoots,
            expandedPaths = expandedPaths,
            forceExpandAll = isSearching
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Active Alarms Banner (if any)
        if (state.activeAlarms.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = "Alarms",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${state.activeAlarms.size} Active Alarm(s)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    state.activeAlarms.take(4).forEach { alarm ->
                        Text(
                            text = alarm.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Search box
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Filter ${groupedPoints.size} monitor points...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear search")
                    }
                }
            } else {
                null
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )

        HorizontalDivider(modifier = Modifier.padding(top = 2.dp))

        if (visibleRows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (isSearching) "No monitor points match \"$query\"" else "No monitor points available",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(visibleRows, key = { it.key }) { row ->
                    when (row) {
                        is VisibleTreeRow.BranchRow -> {
                            val indent = (8 + (row.depth.coerceAtMost(6) * 16)).dp
                            val bgColor = when (row.depth) {
                                0 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                                else -> MaterialTheme.colorScheme.surface
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bgColor)
                                    .clickable(enabled = !isSearching) {
                                        expandedPaths = if (row.path in expandedPaths) {
                                            expandedPaths - row.path
                                        } else {
                                            expandedPaths + row.path
                                        }
                                    }
                                    .padding(start = indent, end = 12.dp, top = 11.dp, bottom = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (row.isExpanded) {
                                            Icons.Default.KeyboardArrowDown
                                        } else {
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                                        },
                                        contentDescription = if (row.isExpanded) "Collapse ${row.segment}" else "Expand ${row.segment}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = row.segment,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (row.depth == 0) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${row.pointCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }

                        is VisibleTreeRow.LeafRow -> {
                            val group = row.point
                            val indent = (16 + (row.depth.coerceAtMost(6) * 16)).dp
                            val desc = group.sources.firstNotNullOfOrNull { src ->
                                state.metadataCache["$src.${group.pointName}"]?.description?.takeIf { it.isNotEmpty() }
                            }
                            val sourcesSummary = when (group.sources.size) {
                                0 -> "No source prefix"
                                1 -> "Source: ${group.sources.first()}"
                                else -> "${group.sources.size} sources: ${group.sources.joinToString(", ")}"
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = indent, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = row.segment,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!desc.isNullOrEmpty()) {
                                        Text(
                                            text = desc,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = sourcesSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (group.sources.isNotEmpty()) {
                                        IconButton(onClick = { tablePickerPoint = group }) {
                                            Icon(
                                                Icons.Default.TableChart,
                                                contentDescription = "Add ${group.pointName} to table"
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onPlotPoint(group.pointName, group.sources) }) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ShowChart,
                                            contentDescription = "Plot ${group.pointName}"
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
            }
        }
    }

    tablePickerPoint?.let { group ->
        AddPointToTableDialog(
            group = group,
            existingTables = state.pointTables,
            onDismiss = { tablePickerPoint = null },
            onAddToExisting = { tableId ->
                tablePickerPoint = null
                onAddPointToTable(tableId, group.pointName, group.sources)
            },
            onCreateNew = { title ->
                tablePickerPoint = null
                onCreateTableForPoint(title, group.pointName, group.sources)
            }
        )
    }
}

@Composable
private fun AddPointToTableDialog(
    group: GroupedPoint,
    existingTables: List<PointTableConfig>,
    onDismiss: () -> Unit,
    onAddToExisting: (String) -> Unit,
    onCreateNew: (String) -> Unit
) {
    var creatingNew by remember { mutableStateOf(existingTables.isEmpty()) }
    var newTitle by remember(group.pointName) { mutableStateOf(group.pointName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add \"${group.pointName}\" to Table") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Includes all ${group.sources.size} source(s): ${group.sources.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!creatingNew) {
                    Text(
                        text = "Add to an existing table:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    existingTables.forEach { table ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAddToExisting(table.id) },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(table.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${table.sources.size} source(s) • ${table.points.count { it != "-" }} point(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { creatingNew = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create New Table")
                    }
                } else {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text("New Table Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (existingTables.isNotEmpty()) {
                        TextButton(onClick = { creatingNew = false }) {
                            Text("Back to existing tables")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creatingNew) {
                Button(
                    enabled = newTitle.isNotBlank(),
                    onClick = { onCreateNew(newTitle) }
                ) {
                    Text("Create Table")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
