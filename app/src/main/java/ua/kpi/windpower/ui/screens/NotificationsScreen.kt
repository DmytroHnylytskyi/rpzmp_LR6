package ua.kpi.windpower.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.kpi.windpower.data.notifications.AlertEvent
import ua.kpi.windpower.data.notifications.AlertNotificationSettings
import ua.kpi.windpower.data.notifications.AlertSeverity
import ua.kpi.windpower.data.notifications.AlertStatus
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.MaintenanceSlate
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.AlertFilter
import ua.kpi.windpower.ui.viewmodels.NotificationCenterUiState
import ua.kpi.windpower.ui.viewmodels.NotificationCenterViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Центр локальних сповіщень SCADA (ПЗ №18).
 *
 * Екран надає оператору повний цикл роботи з подіями: перегляд журналу з
 * фільтрацією за станом, підтвердження, відкладання та закриття подій,
 * керування каналами й важливістю, а також перевірку системного дозволу на
 * публікацію сповіщень. Дії, виконані зі списку або з системного сповіщення,
 * змінюють єдиний стан репозиторію, тому інтерфейс оновлюється автоматично.
 */
@Composable
fun NotificationsScreen(viewModel: NotificationCenterViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermission()
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPermission()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!state.canPostNotifications) {
            PermissionCard(
                onRequestPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        runCatching {
                            val settingsIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            } else {
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            }
                            context.startActivity(settingsIntent)
                        }
                    }
                }
            )
        }

        SummaryCard(state)
        ChannelsCard(state, viewModel)
        TestActionsCard(viewModel)
        FilterRow(state, viewModel)
        AlertsList(state, viewModel)
    }
}

/**
 * Картка запиту runtime-дозволу на публікацію сповіщень.
 */
@Composable
private fun PermissionCard(onRequestPermission: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = AmberWarning.copy(alpha = 0.14f)),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Сповіщення вимкнено",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Для інформування про аварійні відхилення телеметрії надайте " +
                    "застосунку дозвіл на публікацію сповіщень.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onRequestPermission) {
                Text("Надати дозвіл")
            }
        }
    }
}

/**
 * Зведення за журналом подій.
 */
@Composable
private fun SummaryCard(state: NotificationCenterUiState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ЖУРНАЛ СПОВІЩЕНЬ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusChip(
                    text = if (state.criticalCount > 0) "АВАРІЯ" else "КОНТРОЛЬ",
                    color = if (state.criticalCount > 0) StormAlert else EmeraldLight
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SummaryMetric("Активні", state.activeCount.toString(), EmeraldLight)
                SummaryMetric("Аварії", state.criticalCount.toString(), StormAlert)
                SummaryMetric("Попередження", state.warningCount.toString(), AmberWarning)
                SummaryMetric("У фільтрі", state.alerts.size.toString(), CyanAccent)
            }
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Картка керування каналами сповіщень.
 */
@Composable
private fun ChannelsCard(
    state: NotificationCenterUiState,
    viewModel: NotificationCenterViewModel
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Канали та важливість",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Кожен канал має власний пріоритет, звук і поведінку на екрані блокування.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            SettingRow(
                title = "Усі сповіщення",
                subtitle = "Головний перемикач підсистеми",
                checked = state.settings.masterEnabled,
                onCheckedChange = viewModel::setMasterEnabled
            )
            SettingRow(
                title = "Аварійні події",
                subtitle = "Канал високого пріоритету зі звуком",
                checked = state.settings.criticalEnabled,
                onCheckedChange = { viewModel.setSeverityEnabled(AlertSeverity.CRITICAL, it) }
            )
            SettingRow(
                title = "Попередження",
                subtitle = "Канал стандартного пріоритету",
                checked = state.settings.warningEnabled,
                onCheckedChange = { viewModel.setSeverityEnabled(AlertSeverity.WARNING, it) }
            )
            SettingRow(
                title = "Службові повідомлення",
                subtitle = "Результати планових перевірок",
                checked = state.settings.systemEnabled,
                onCheckedChange = { viewModel.setSeverityEnabled(AlertSeverity.INFO, it) }
            )
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Картка тестових дій і планування фонової перевірки.
 */
@Composable
private fun TestActionsCard(viewModel: NotificationCenterViewModel) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Перевірка каналів",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Тестові події дають змогу перевірити звук, пріоритет і дії без очікування відхилення.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.postTestAlert(AlertSeverity.WARNING) },
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Попередження", style = MaterialTheme.typography.labelSmall)
                }
                Button(
                    onClick = { viewModel.postTestAlert(AlertSeverity.CRITICAL) },
                    colors = ButtonDefaults.buttonColors(containerColor = StormAlert),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Аварія", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { viewModel.scheduleHealthCheck(delayMinutes = 1) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Планова перевірка через 1 хв (WorkManager)")
            }
        }
    }
}

/**
 * Рядок фільтрів журналу.
 */
@Composable
private fun FilterRow(
    state: NotificationCenterUiState,
    viewModel: NotificationCenterViewModel
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AlertFilter.entries.forEach { filter ->
            FilterChip(
                selected = state.filter == filter,
                onClick = { viewModel.setFilter(filter) },
                label = { Text(filter.title, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

/**
 * Список подій журналу з діями оператора.
 */
@Composable
private fun AlertsList(
    state: NotificationCenterUiState,
    viewModel: NotificationCenterViewModel
) {
    if (state.alerts.isEmpty()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Подій за вибраним фільтром немає",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Увімкніть стресовий сценарій на панелі сенсорів або надішліть тестове сповіщення.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    state.alerts.forEach { alert ->
        AlertCard(alert, viewModel)
    }

    if (state.alerts.any { it.isUnresolved }) {
        OutlinedButton(
            onClick = viewModel::resolveAll,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Закрити всі активні події")
        }
    }
}

/**
 * Картка однієї події журналу.
 */
@Composable
private fun AlertCard(alert: AlertEvent, viewModel: NotificationCenterViewModel) {
    val severityColor = when (alert.severity) {
        AlertSeverity.CRITICAL -> StormAlert
        AlertSeverity.WARNING -> AmberWarning
        AlertSeverity.INFO -> CyanAccent
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = severityColor.copy(alpha = 0.08f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(severityColor)
            )
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = alert.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusChip(text = alert.status.title.uppercase(), color = statusColor(alert.status))
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = alert.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${formatTime(alert.timestampMs)} • ${alert.sensorType?.title ?: "система"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (alert.isUnresolved) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (alert.status != AlertStatus.ACKNOWLEDGED) {
                            TextButton(onClick = { viewModel.acknowledge(alert.id) }) {
                                Text("Підтвердити", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (alert.status != AlertStatus.POSTPONED) {
                            TextButton(onClick = { viewModel.postpone(alert.id) }) {
                                Text("Відкласти", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        TextButton(onClick = { viewModel.resolve(alert.id) }) {
                            Text("Закрити", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

private fun statusColor(status: AlertStatus): Color = when (status) {
    AlertStatus.ACTIVE -> StormAlert
    AlertStatus.ACKNOWLEDGED -> EmeraldLight
    AlertStatus.POSTPONED -> AmberWarning
    AlertStatus.RESOLVED -> MaintenanceSlate
}

private fun formatTime(timestampMs: Long): String =
    SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
