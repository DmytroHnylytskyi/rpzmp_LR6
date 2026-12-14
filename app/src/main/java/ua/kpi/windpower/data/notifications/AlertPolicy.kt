package ua.kpi.windpower.data.notifications

import ua.kpi.windpower.data.sensors.ReadingQuality

/**
 * Правила формування подій журналу на основі якісної оцінки відліку.
 *
 * Політика винесена окремо від репозиторію, щоб її можна було перевірити
 * модульними тестами та повторно використати у фоновому працівнику.
 */
object AlertPolicy {

    /**
     * Визначає, чи потрібно створити нову подію для поточного відхилення.
     *
     * Нова подія формується, якщо для давача немає незакритих подій або якщо
     * важливість відхилення підвищилася (попередження → аварія). Повторне
     * відхилення тієї самої важливості не дублюється, доки попередня подія не
     * закрита.
     *
     * @param quality Поточна якісна оцінка відліку.
     * @param unresolved Незакриті події цього давача.
     */
    fun shouldRaise(quality: ReadingQuality, unresolved: List<AlertEvent>): Boolean {
        if (quality == ReadingQuality.NORMAL || quality == ReadingQuality.UNAVAILABLE) {
            return false
        }
        val severity = AlertSeverity.fromQuality(quality)
        val highest = unresolved.maxByOrNull { it.severity.ordinal }?.severity
            ?: return true
        return severity.ordinal > highest.ordinal
    }

    /**
     * Визначає, чи повернення показника до норми має закрити наявні події.
     */
    fun shouldResolve(quality: ReadingQuality): Boolean = quality == ReadingQuality.NORMAL
}
