package ua.kpi.windpower.data.notifications

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import ua.kpi.windpower.di.AppContainer

/**
 * Фоновий працівник повторного показу відкладеної події.
 *
 * Після завершення інтервалу відкладання переводить подію назад у стан
 * «активне» та повторно публікує сповіщення. Якщо оператор уже підтвердив або
 * закрив подію, працівник завершується без побічних ефектів.
 */
class AlertReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result = runCatching {
        val alertId = inputData.getString(KEY_ALERT_ID)
        if (!alertId.isNullOrBlank()) {
            AppContainer.get(applicationContext).sensorRepository.reactivate(alertId)
        }
        Result.success()
    }.getOrElse {
        Result.retry()
    }

    companion object {
        const val KEY_ALERT_ID = "alert_id"
        const val TAG = "scada_alert_reminder"
    }
}
