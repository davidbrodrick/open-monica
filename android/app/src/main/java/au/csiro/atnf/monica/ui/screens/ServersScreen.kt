package au.csiro.atnf.monica.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import au.csiro.atnf.monica.model.ConnectionStatus
import au.csiro.atnf.monica.model.ServerProfile
import au.csiro.atnf.monica.ui.MonicaUiState

private const val MIN_PORT = 1
private const val MAX_PORT = 65535

/**
 * Manages MoniCA server connections (TCP ASCII interface on port 8051 by default,
 * plus the built-in simulated observatory demo server).
 */
@Composable
fun ServersScreen(
    state: MonicaUiState,
    onSelectServer: (String) -> Unit,
    onAddServer: (name: String, host: String, port: Int) -> Unit,
    onEditServer: (ServerProfile) -> Unit,
    onDeleteServer: (String) -> Unit,
    onReconnect: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<ServerProfile?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active Connection Summary Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Connection Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = onReconnect) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reconnect")
                    }
                }
                Text(
                    text = when (state.connectionStatus) {
                        ConnectionStatus.CONNECTED -> "Connected to ${state.activeServer?.name ?: ""} (${state.allPointNames.size} points)"
                        ConnectionStatus.CONNECTING -> "Connecting to ${state.activeServer?.host}:${state.activeServer?.port}..."
                        ConnectionStatus.ERROR -> "Error: ${state.connectionError ?: "Connection failed"}"
                        ConnectionStatus.DISCONNECTED -> "Disconnected"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.connectionStatus == ConnectionStatus.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = "Connects directly to MoniCA's built-in ASCII socket interface (ASCIIPort, default 8051).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Saved Servers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Button(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Server")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.servers, key = { it.id }) { srv ->
                val isSelected = srv.id == state.activeServerId
                Card(
                    onClick = { onSelectServer(srv.id) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(srv.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (srv.isDemo) "Built-in ATCA simulator" else "${srv.host}:${srv.port}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isSelected) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Active",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (!srv.isDemo) {
                                IconButton(onClick = { editingServer = srv }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit server")
                                }
                                if (state.servers.size > 1) {
                                    IconButton(onClick = { onDeleteServer(srv.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete server")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        ServerEditorDialog(
            title = "Add MoniCA Server",
            confirmLabel = "Connect",
            initialName = "",
            initialHost = "",
            initialPort = 8051,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, host, port ->
                onAddServer(name, host, port)
                showAddDialog = false
            }
        )
    }

    editingServer?.let { srv ->
        ServerEditorDialog(
            title = "Edit MoniCA Server",
            confirmLabel = "Save",
            initialName = srv.name,
            initialHost = srv.host,
            initialPort = srv.port,
            onDismiss = { editingServer = null },
            onConfirm = { name, host, port ->
                onEditServer(srv.copy(name = name, host = host, port = port))
                editingServer = null
            }
        )
    }
}

@Composable
private fun ServerEditorDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    initialHost: String,
    initialPort: Int,
    onDismiss: () -> Unit,
    onConfirm: (name: String, host: String, port: Int) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var host by remember(initialHost) { mutableStateOf(initialHost) }
    var portText by remember(initialPort) { mutableStateOf(initialPort.toString()) }
    var hostTouched by remember { mutableStateOf(false) }

    val parsedPort = portText.trim().toIntOrNull()
    val isPortValid = parsedPort != null && parsedPort in MIN_PORT..MAX_PORT
    val isHostValid = host.isNotBlank()
    val showHostError = hostTouched && !isHostValid
    val showPortError = !isPortValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    placeholder = { Text("e.g. ATCA Narrabri") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = {
                        host = it
                        hostTouched = true
                    },
                    label = { Text("Hostname or IP") },
                    placeholder = { Text("e.g. monhost-nar.atnf.csiro.au") },
                    isError = showHostError,
                    supportingText = if (showHostError) {
                        { Text("Enter a hostname or IP address") }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { input ->
                        // Allow only digits (up to 5 characters for 1..65535)
                        portText = input.filter { it.isDigit() }.take(5)
                    },
                    label = { Text("ASCII Port") },
                    placeholder = { Text("8051") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = showPortError,
                    supportingText = if (showPortError) {
                        { Text("Port must be between $MIN_PORT and $MAX_PORT") }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isHostValid && isPortValid,
                onClick = {
                    val port = parsedPort ?: return@Button
                    onConfirm(name, host, port)
                }
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
