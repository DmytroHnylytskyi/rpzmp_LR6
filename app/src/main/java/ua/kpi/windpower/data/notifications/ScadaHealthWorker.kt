package ua.kpi.windpower.data.notifications

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import ua.kpi.windpower.di.AppContainer

/**
 * Фоновий працівник планового опитування телеметрії.
 *
 * Виконує один цикл зчитування модельованих сенсорів, перевіряє пороги та
 * формує службове сповіщення з результатом перевірки. Запускається
 * періодично (кожні 15 хвилин) і за запитом оператора.
 */
class ScadaHealthWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result = runCatching {
        AppContainer.get(applicationContext).sensorRepository.performScheduledCheck()
        Result.success()
    }.getOrElse {
        // Тимчасовий збій читання давачів не вважається фатальним:
        // WorkManager повторить спробу згідно з політикою повторів.
        Result.retry()
    }
}
