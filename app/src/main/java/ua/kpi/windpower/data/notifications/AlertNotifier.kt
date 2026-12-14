package ua.kpi.windpower.data.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ua.kpi.windpower.MainActivity
import ua.kpi.windpower.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Підсистема публікації локальних сповіщень SCADA.
 *
 * Клас підписується на потік нових подій репозиторію телеметрії та формує
 * системні сповіщення з діями «Підтвердити», «Відкласти» і «Деталі». Дії
 * реалізовано через [PendingIntent] на [AlertActionReceiver], тому оператор
 * може обробити подію, не відкриваючи застосунок. Стан події в журналі при
 * цьому змінюється в єдиному репозиторії, що забезпечує синхронізацію
 * сповіщення та інтерфейсу.
 */
class AlertNotifier(
    private val context: Context,
    private val repository: SensorTelemetryPublisher,
    private val settingsStore: AlertSettingsStore
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notificationManager = NotificationManagerCompat.from(context)

    /**
     * Створює канали та починає обробку потоку подій.
     */
    fun start() {
        NotificationChannels.create(context)
        scope.launch {
            repository.newAlerts.collect { alert ->
                if (settingsStore.settings.value.allows(alert.severity)) {
                    post(alert)
                }
            }
        }
        // Після підтвердження, відкладання або автоматичного закриття події
        // відповідне системне сповіщення знімається, щоб панель сповіщень
        // пристрою відображала той самий стан, що й журнал застосунку.
        scope.launch {
            repository.alerts.collect { alerts ->
                alerts
                    .filter { alert ->
                        alert.severity != AlertSeverity.INFO &&
                            alert.status != AlertStatus.ACTIVE
                    }
                    .forEach(::cancel)
            }
        }
    }

    /**
     * Публікує сповіщення для події журналу.
     *
     * Дозвіл перевіряється методом [canPostNotifications]; анотація потрібна,
     * оскільки статичний аналізатор не відстежує цю перевірку.
     */
    @SuppressLint("MissingPermission")
    fun post(alert: AlertEvent) {
        if (!canPostNotifications()) return

        val notificationId = notificationId(alert)
        val builder = NotificationCompat.Builder(context, NotificationChannels.channelFor(alert.severity))
            .setSmallIcon(R.drawable.ic_stat_wind)
            .setContentTitle(alert.title)
            .setContentText(alert.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.message))
            .setSubText(timeLabel(alert.timestampMs))
            .setWhen(alert.timestampMs)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(severityColor(alert.severity))
            .setPriority(priority(alert.severity))
            .setCategory(
                if (alert.severity == AlertSeverity.CRITICAL) {
                    NotificationCompat.CATEGORY_ALARM
                } else {
                    NotificationCompat.CATEGORY_STATUS
                }
            )
            .setContentIntent(detailsIntent(alert, notificationId))

        if (alert.severity != AlertSeverity.INFO) {
            builder.addAction(
                0,
                "Підтвердити",
                actionIntent(AlertActionReceiver.ACTION_ACKNOWLEDGE, alert, notificationId, 0)
            )
            builder.addAction(
                0,
                "Відкласти 5 хв",
                actionIntent(AlertActionReceiver.ACTION_POSTPONE, alert, notificationId, 1)
            )
        }
        builder.addAction(
            0,
            "Деталі",
            actionIntent(AlertActionReceiver.ACTION_OPEN_DETAILS, alert, notificationId, 2)
        )

        runCatching { notificationManager.notify(notificationId, builder.build()) }
    }

    /** Скасовує сповіщення, пов'язане з подією. */
    fun cancel(alert: AlertEvent) {
        notificationManager.cancel(notificationId(alert))
    }

    /**
     * Перевіряє системний дозвіл на публікацію сповіщень. На Android 13+
     * потрібен runtime-дозвіл POST_NOTIFICATIONS.
     */
    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return notificationManager.areNotificationsEnabled()
    }

    private fun detailsIntent(alert: AlertEvent, notificationId: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ALERTS, true)
            putExtra(EXTRA_ALERT_ID, alert.id)
        }
        return PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(
        action: String,
        alert: AlertEvent,
        notificationId: Int,
        actionIndex: Int
    ): PendingIntent {
        val intent = Intent(context, AlertActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_ALERT_ID, alert.id)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId * 10 + actionIndex,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificationId(alert: AlertEvent): Int =
        (alert.id.hashCode() and 0x7FFFFFFF) % 1_000_000

    private fun severityColor(severity: AlertSeverity): Int = when (severity) {
        AlertSeverity.CRITICAL -> Color.parseColor("#EF4444")
        AlertSeverity.WARNING -> Color.parseColor("#F59E0B")
        AlertSeverity.INFO -> Color.parseColor("#06B6D4")
    }

    private fun priority(severity: AlertSeverity): Int = when (severity) {
        AlertSeverity.CRITICAL -> NotificationCompat.PRIORITY_HIGH
        AlertSeverity.WARNING -> NotificationCompat.PRIORITY_DEFAULT
        AlertSeverity.INFO -> NotificationCompat.PRIORITY_LOW
    }

    private fun timeLabel(timestampMs: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))

    companion object {
        const val EXTRA_OPEN_ALERTS = "ua.kpi.windpower.extra.OPEN_ALERTS"
        const val EXTRA_ALERT_ID = "ua.kpi.windpower.extra.ALERT_ID"
        const val EXTRA_NOTIFICATION_ID = "ua.kpi.windpower.extra.NOTIFICATION_ID"
    }
}

/**
 * Мінімальний контракт джерела подій, потрібний підсистемі сповіщень.
 *
 * Виділення інтерфейсу дає змогу перевіряти формування сповіщень без запуску
 * повного репозиторію телеметрії.
 */
interface SensorTelemetryPublisher {
    val newAlerts: SharedFlow<AlertEvent>
    val alerts: StateFlow<List<AlertEvent>>
}
