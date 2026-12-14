package ua.kpi.windpower.data.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Color
import android.os.Build

/**
 * Канали локальних сповіщень SCADA.
 *
 * Починаючи з Android 8.0 кожне сповіщення належить каналу, який визначає його
 * важливість, звук і поведінку на екрані блокування. Розподіл на три канали
 * дає змогу оператору окремо керувати аварійними, попереджувальними та
 * службовими повідомленнями.
 */
object NotificationChannels {

    /** Канал аварійних подій із високим пріоритетом і звуковим сигналом. */
    const val CRITICAL = "scada_critical_alerts"

    /** Канал попереджень із стандартним пріоритетом. */
    const val WARNING = "scada_warnings"

    /** Канал службових повідомлень і результатів планових перевірок. */
    const val SYSTEM = "scada_system_events"

    /**
     * Повертає ідентифікатор каналу, що відповідає важливості події.
     */
    fun channelFor(severity: AlertSeverity): String = when (severity) {
        AlertSeverity.CRITICAL -> CRITICAL
        AlertSeverity.WARNING -> WARNING
        AlertSeverity.INFO -> SYSTEM
    }

    /**
     * Створює канали під час старту застосунку. Повторний виклик безпечний:
     * платформа оновлює лише назву та опис наявних каналів.
     */
    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val critical = NotificationChannel(
            CRITICAL,
            "Аварійні події ВЕС",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Відхилення температури, струму та напруги, що потребують негайної реакції"
            enableVibration(true)
            enableLights(true)
            lightColor = Color.parseColor("#EF4444")
        }

        val warning = NotificationChannel(
            WARNING,
            "Попередження телеметрії",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Показники, що наблизилися до технологічних меж"
            enableVibration(true)
        }

        val system = NotificationChannel(
            SYSTEM,
            "Службові повідомлення SCADA",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Результати планових опитувань сенсорів і стан каналів зв'язку"
        }

        manager.createNotificationChannels(listOf(critical, warning, system))
    }
}
