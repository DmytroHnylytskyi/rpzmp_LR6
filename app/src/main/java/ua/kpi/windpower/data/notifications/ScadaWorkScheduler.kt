package ua.kpi.windpower.data.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Планувальник фонових завдань підсистеми сповіщень.
 *
 * Використовується WorkManager, що гарантує виконання завдань навіть після
 * перезапуску пристрою та враховує обмеження енергозбереження. Передбачено два
 * сценарії:
 * - періодичне опитування телеметрії кожні 15 хвилин (мінімальний інтервал
 *   WorkManager) для контролю стану обладнання у фоновому режимі;
 * - одноразове відкладене нагадування про подію, яку оператор відклав.
 */
object ScadaWorkScheduler {

    /** Унікальне ім'я періодичного завдання. */
    const val PERIODIC_WORK_NAME = "scada_periodic_health_check"

    /** Тег одноразових перевірок, ініційованих із інтерфейсу. */
    const val ONE_TIME_WORK_TAG = "scada_manual_health_check"

    /**
     * Реєструє періодичну перевірку телеметрії. Політика
     * [ExistingPeriodicWorkPolicy.KEEP] запобігає створенню дублювальних
     * завдань під час повторного запуску застосунку.
     */
    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<ScadaHealthWorker>(
            15,
            TimeUnit.MINUTES
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /**
     * Ставить одноразову перевірку з заданою затримкою.
     *
     * @return Ідентифікатор завдання для відображення стану в інтерфейсі.
     */
    fun scheduleHealthCheck(context: Context, delayMinutes: Long): UUID {
        val request = OneTimeWorkRequestBuilder<ScadaHealthWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .addTag(ONE_TIME_WORK_TAG)
            .build()

        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }

    /**
     * Планує повторне сповіщення про відкладену подію.
     */
    fun scheduleReminder(context: Context, alertId: String, delayMinutes: Long = 5L): UUID {
        val request = OneTimeWorkRequestBuilder<AlertReminderWorker>()
            .setInputData(workDataOf(AlertReminderWorker.KEY_ALERT_ID to alertId))
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .addTag(AlertReminderWorker.TAG)
            .build()

        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }
}
