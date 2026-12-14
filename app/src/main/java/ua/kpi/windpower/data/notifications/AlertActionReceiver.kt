package ua.kpi.windpower.data.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import ua.kpi.windpower.MainActivity
import ua.kpi.windpower.di.AppContainer

/**
 * Приймач дій із локальних сповіщень SCADA.
 *
 * Дозволяє оператору підтвердити подію, відкласти її на п'ять хвилин або
 * відкрити журнал сповіщень безпосередньо з системного повідомлення. Усі зміни
 * вносяться до єдиного репозиторію телеметрії, тому інтерфейс застосунку
 * автоматично відображає новий стан події.
 */
class AlertActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alertId = intent.getStringExtra(AlertNotifier.EXTRA_ALERT_ID) ?: return
        val notificationId = intent.getIntExtra(AlertNotifier.EXTRA_NOTIFICATION_ID, 0)
        val repository = AppContainer.get(context).sensorRepository

        when (intent.action) {
            ACTION_ACKNOWLEDGE -> {
                repository.acknowledge(alertId)
                cancelNotification(context, notificationId)
            }
            ACTION_POSTPONE -> {
                repository.postpone(alertId, POSTPONE_MINUTES)
                cancelNotification(context, notificationId)
                ScadaWorkScheduler.scheduleReminder(context, alertId, POSTPONE_MINUTES)
            }
            ACTION_OPEN_DETAILS -> {
                cancelNotification(context, notificationId)
                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(AlertNotifier.EXTRA_OPEN_ALERTS, true)
                    putExtra(AlertNotifier.EXTRA_ALERT_ID, alertId)
                }
                context.startActivity(launchIntent)
            }
        }
    }

    private fun cancelNotification(context: Context, notificationId: Int) {
        if (notificationId != 0) {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }

    companion object {
        const val ACTION_ACKNOWLEDGE = "ua.kpi.windpower.action.ACKNOWLEDGE_ALERT"
        const val ACTION_POSTPONE = "ua.kpi.windpower.action.POSTPONE_ALERT"
        const val ACTION_OPEN_DETAILS = "ua.kpi.windpower.action.OPEN_ALERT_DETAILS"

        /** Інтервал відкладання події, хв. */
        private const val POSTPONE_MINUTES = 5L
    }
}
