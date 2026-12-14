package ua.kpi.windpower.data.notifications

import ua.kpi.windpower.data.sensors.ReadingQuality
import ua.kpi.windpower.data.sensors.SensorType

/**
 * Рівень важливості події журналу SCADA.
 *
 * [INFO] використовується для службових повідомлень (результат планового
 * опитування), [WARNING] — для виходу показника за межу попередження,
 * [CRITICAL] — для аварійного відхилення, що потребує підтвердження оператором.
 */
enum class AlertSeverity(val title: String) {
    INFO("Інформація"),
    WARNING("Попередження"),
    CRITICAL("Аварія");

    companion object {
        /** Зіставляє якісну оцінку відліку з рівнем важливості події. */
        fun fromQuality(quality: ReadingQuality): AlertSeverity = when (quality) {
            ReadingQuality.CRITICAL -> CRITICAL
            ReadingQuality.WARNING -> WARNING
            else -> INFO
        }
    }
}

/**
 * Стан обробки події оператором.
 *
 * Життєвий цикл: [ACTIVE] → [ACKNOWLEDGED] або [POSTPONED] → [RESOLVED].
 * Подія переходить у [RESOLVED] автоматично, коли показник повертається до
 * норми, або вручну після підтвердження оператором.
 */
enum class AlertStatus(val title: String) {
    ACTIVE("Активне"),
    ACKNOWLEDGED("Підтверджено"),
    POSTPONED("Відкладено"),
    RESOLVED("Вирішено")
}

/**
 * Подія журналу сповіщень кіберфізичної системи.
 *
 * @param id Унікальний ідентифікатор події; використовується як ключ
 * сповіщення та для адресації дій із панелі сповіщень.
 * @param sensorType Давач, відхилення якого спричинило подію.
 * @param severity Рівень важливості.
 * @param title Короткий заголовок для сповіщення.
 * @param message Пояснювальний текст із поточним значенням і межею.
 * @param valueText Відформатоване значення показника.
 * @param thresholdText Опис порогу, який було перевищено.
 * @param timestampMs Час виникнення події.
 * @param status Поточний стан обробки.
 * @param postponedUntilMs Момент завершення інтервалу відкладання, якщо подію
 * відкладено оператором.
 */
data class AlertEvent(
    val id: String,
    val sensorType: SensorType?,
    val severity: AlertSeverity,
    val title: String,
    val message: String,
    val valueText: String,
    val thresholdText: String,
    val timestampMs: Long,
    val status: AlertStatus = AlertStatus.ACTIVE,
    val postponedUntilMs: Long? = null
) {
    /** Ознака події, що ще потребує уваги оператора. */
    val isUnresolved: Boolean
        get() = status == AlertStatus.ACTIVE ||
            status == AlertStatus.ACKNOWLEDGED ||
            status == AlertStatus.POSTPONED
}
