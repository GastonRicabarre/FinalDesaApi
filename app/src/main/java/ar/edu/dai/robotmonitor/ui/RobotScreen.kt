package ar.edu.dai.robotmonitor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
private fun hora(ms: Long) = timeFormat.format(Instant.ofEpochMilli(ms))

private val ColorError = Color(0xFFB3261E)
private val ColorOk = Color(0xFF1B6E3A)
private val ColorWarn = Color(0xFF8A5A00)

@Composable
fun RobotScreen(
    state: RobotUiState,
    search: String,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onCriticalOnlyChange: (Boolean) -> Unit,
    onRequestOperation: (String) -> Unit,
    onDismissNotice: () -> Unit,
    onQueryOperator: () -> Unit
) {
    Scaffold { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Robot Operations Monitor", style = MaterialTheme.typography.headlineSmall)
                Text("DAI · MVVM + Repository + Room", style = MaterialTheme.typography.labelMedium)
            }
            item { OperatorCard(state.operator, onQueryOperator) }
            item {
                OutlinedTextField(
                    value = search, onValueChange = onSearchChange,
                    label = { Text("Buscar por nombre o ID") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Solo robots críticos", style = MaterialTheme.typography.titleSmall)
                        Text("Estado ERROR o batería < 20%", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = state.criticalOnly, onCheckedChange = onCriticalOnlyChange)
                }
            }
            item {
                Button(
                    onClick = onRefresh, enabled = !state.isRefreshing,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (state.isRefreshing) "Actualizando..." else "Actualizar") }
                if (state.isRefreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            item { FleetStatusCard(state) }
            state.notice?.let { msg ->
                item { NoticeCard(msg, onDismissNotice) }
            }
            if (state.totalRobots > 0) {
                item {
                    Text(
                        "Mostrando ${state.visibleRobots.size} de ${state.totalRobots} robots " +
                            "(${state.criticalCount} críticos)",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (state.visibleRobots.isEmpty()) {
                    item {
                        Text(
                            if (state.criticalOnly) "Ningún robot cumple el filtro crítico/búsqueda."
                            else "Ningún robot coincide con la búsqueda.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            items(state.visibleRobots, key = { it.robot.id }) { row ->
                RobotCard(row, onRequest = { onRequestOperation(row.robot.id) })
            }
        }
    }
}

@Composable
private fun OperatorCard(state: OperatorUiState, onQuery: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Operador (directorio ficticio, no autentica)", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = onQuery, enabled = state !is OperatorUiState.Loading) {
                Text("Consultar operador")
            }
            if (state is OperatorUiState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val text = when (state) {
                OperatorUiState.Idle -> "Sin consulta"
                OperatorUiState.Loading -> "Consultando operador..."
                is OperatorUiState.Loaded -> "${state.info.origin}: ${state.info.name} (${state.info.username})"
                is OperatorUiState.Error -> state.message
            }
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun FleetStatusCard(state: RobotUiState) {
    val (title, detail, color) = when (val s = state.fleetStatus) {
        FleetStatus.InitialLoading -> Triple("Cargando flota...", "Primera consulta en curso; aún no hay datos almacenados.", Color.Unspecified)
        FleetStatus.Content -> Triple("Flota actualizada", null, ColorOk)
        FleetStatus.EmptyConfirmed -> Triple("Flota vacía confirmada", "La última consulta exitosa no devolvió robots.", ColorWarn)
        is FleetStatus.ErrorWithoutData -> Triple("Error sin datos", "${s.message}. No hay información almacenada para mostrar.", ColorError)
        is FleetStatus.ErrorWithStoredData -> Triple(
            "Error: se muestran datos almacenados",
            "${s.message}. Se conserva la última flota válida" +
                (if (state.totalRobots == 0) " (vacía)." else "."),
            ColorError
        )
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = color)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                state.lastSuccessAt?.let { "Última consulta exitosa: ${hora(it)}" } ?: "Sin consultas exitosas",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun NoticeCard(message: String, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}

@Composable
private fun RobotCard(item: RobotItemUi, onRequest: () -> Unit) {
    val robot = item.robot
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("${robot.id} · ${robot.name}", style = MaterialTheme.typography.titleMedium)
            if (item.critical) Text("⚠ CRÍTICO", color = ColorError, style = MaterialTheme.typography.labelLarge)
            Text("Sector: ${robot.sector}")
            Text("Estado: ${robot.status} · Batería: ${robot.battery}%")
            LinearProgressIndicator(
                progress = { (robot.battery / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text("Antigüedad de telemetría: ${item.ageSeconds}s", style = MaterialTheme.typography.bodySmall)
            Button(onClick = onRequest, enabled = item.canRequest, modifier = Modifier.fillMaxWidth()) {
                Text(if (item.operation is OperationState.InProgress) "Solicitud en curso..." else "Solicitar operación")
            }
            if (!item.canRequest) {
                Text(
                    "No se puede solicitar: " + item.blockReasons.joinToString("; "),
                    style = MaterialTheme.typography.bodySmall, color = ColorWarn
                )
            }
            item.operation?.let { OperationResult(it) }
        }
    }
}

@Composable
private fun OperationResult(op: OperationState) {
    val (text, color) = when (op) {
        is OperationState.InProgress ->
            "Solicitud en curso (enviada ${hora(op.at)})" to Color.Unspecified
        is OperationState.Accepted ->
            "Aceptada por el gateway ${hora(op.at)}: ${op.detail}. La aceptación no confirma la ejecución física." to ColorOk
        is OperationState.Rejected ->
            "Rechazada explícitamente ${hora(op.at)}: ${op.detail}" to ColorError
        is OperationState.Unknown ->
            "Resultado desconocido ${hora(op.at)} (${op.reason}). No se reenvía automáticamente; " +
                "verificar el estado del robot antes de volver a solicitar." to ColorWarn
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}
