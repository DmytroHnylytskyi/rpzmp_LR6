package ua.kpi.windpower.data.sensors

import java.util.Locale

/**
 * Порогові значення контролю показника давача.
 *
 * Кожен давач може мати нижню та верхню межу попередження й аварії. Відсутнє
 * значення (null) означає, що відповідна межа не контролюється. Перевірка
 * виконується у такій послідовності: аварійні межі, межі попередження, норма.
 *
 * @param type Тип давача, до якого належить конфігурація.
 * @param warningLow Нижня межа попередження.
 * @param warningHigh Верхня межа попередження.
 * @param criticalLow Нижня аварійна межа.
 * @param criticalHigh Верхня аварійна межа.
 * @param enabled Ознака активної участі порогів у формуванні сповіщень.
 */
data class SensorThreshold(
    val type: SensorType,
    val warningLow: Double? = null,
    val warningHigh: Double? = null,
    val criticalLow: Double? = null,
    val criticalHigh: Double? = null,
    val enabled: Boolean = true
) {
    /**
     * Повертає стислий опис налаштованих меж для відображення в інтерфейсі.
     */
    fun describe(): String {
        if (!enabled) return "контроль вимкнено"
        val parts = buildList {
            warningLow?.let { add("попередження < ${format(it)}") }
            criticalLow?.let { add("аварія < ${format(it)}") }
            warningHigh?.let { add("попередження > ${format(it)}") }
            criticalHigh?.let { add("аварія > ${format(it)}") }
        }
        return if (parts.isEmpty()) "межі не задано" else parts.joinToString(" • ")
    }

    private fun format(value: Double): String =
        "%.${type.decimals}f %s".format(Locale.US, value, type.unit)
}

/**
 * Фабрика типових порогів для вітрової електростанції.
 *
 * Значення визначено за паспортними режимами обладнання: температура генератора
 * контролюється на рівні 80/95 °C, струм колекторних шин — 330/370 А, напруга шин
 * 35 кВ — у попереджувальному коридорі ±1,5 кВ та аварійному ±2,5 кВ від номіналу. Давачі довкілля, що не впливають на
 * аварійні сценарії, за замовчуванням виключені з контролю.
 */
object SensorThresholds {

    val DEFAULT: Map<SensorType, SensorThreshold> = mapOf(
        SensorType.ACCELEROMETER to SensorThreshold(
            type = SensorType.ACCELEROMETER,
            warningHigh = 25.0,
            criticalHigh = 40.0
        ),
        SensorType.GYROSCOPE to SensorThreshold(
            type = SensorType.GYROSCOPE,
            warningHigh = 8.0,
            criticalHigh = 12.0
        ),
        SensorType.LIGHT to SensorThreshold(
            type = SensorType.LIGHT,
            enabled = false
        ),
        SensorType.MAGNETIC_FIELD to SensorThreshold(
            type = SensorType.MAGNETIC_FIELD,
            warningHigh = 120.0,
            criticalHigh = 180.0
        ),
        SensorType.PROXIMITY to SensorThreshold(
            type = SensorType.PROXIMITY,
            enabled = false
        ),
        SensorType.AMBIENT_TEMPERATURE to SensorThreshold(
            type = SensorType.AMBIENT_TEMPERATURE,
            warningHigh = 45.0,
            criticalHigh = 55.0,
            enabled = false
        ),
        SensorType.WIND_SPEED to SensorThreshold(
            type = SensorType.WIND_SPEED,
            warningLow = 3.0,
            warningHigh = 24.0,
            criticalHigh = 25.5
        ),
        SensorType.GENERATOR_TEMPERATURE to SensorThreshold(
            type = SensorType.GENERATOR_TEMPERATURE,
            warningHigh = 80.0,
            criticalHigh = 95.0
        ),
        SensorType.CURRENT to SensorThreshold(
            type = SensorType.CURRENT,
            warningHigh = 330.0,
            criticalHigh = 370.0
        ),
        SensorType.VOLTAGE to SensorThreshold(
            type = SensorType.VOLTAGE,
            warningLow = 33_500.0,
            warningHigh = 36_500.0,
            criticalLow = 32_500.0,
            criticalHigh = 37_500.0
        )
    )
}

/**
 * Перевірка відліку давача відносно налаштованих порогів.
 *
 * Логіка винесена в окремий об'єкт без залежностей від Android SDK, що дає
 * змогу покрити її модульними тестами та повторно використовувати як у
 * репозиторії телеметрії, так і у фоновому працівнику WorkManager.
 */
object SensorThresholdEvaluator {

    /**
     * Визначає якісний стан показника.
     *
     * @param value Поточне значення давача.
     * @param threshold Налаштовані межі контролю.
     * @return [ReadingQuality.CRITICAL], [ReadingQuality.WARNING],
     * [ReadingQuality.NORMAL] або [ReadingQuality.UNAVAILABLE] для некоректних
     * числових значень.
     */
    fun evaluate(value: Double, threshold: SensorThreshold): ReadingQuality {
        if (!value.isFinite()) return ReadingQuality.UNAVAILABLE
        if (!threshold.enabled) return ReadingQuality.NORMAL

        val criticalLow = threshold.criticalLow
        val criticalHigh = threshold.criticalHigh
        if (criticalLow != null && value < criticalLow) return ReadingQuality.CRITICAL
        if (criticalHigh != null && value > criticalHigh) return ReadingQuality.CRITICAL

        val warningLow = threshold.warningLow
        val warningHigh = threshold.warningHigh
        if (warningLow != null && value < warningLow) return ReadingQuality.WARNING
        if (warningHigh != null && value > warningHigh) return ReadingQuality.WARNING

        return ReadingQuality.NORMAL
    }
}

/**
 * Кодування та відновлення конфігурації порогів для збереження у
 * SharedPreferences.
 *
 * Формат рядка: `ТИП,прапорець,нижнєПопередження,верхнєПопередження,
 * нижняАварія,верхняАварія;...`. Порожнє поле відповідає відсутній межі.
 * Декодер стійкий до пошкоджених записів: невідомі типи та некоректні числа
 * пропускаються, а для решти застосовуються типові значення.
 */
object SensorThresholdCodec {

    private const val ENTRY_SEPARATOR = ";"
    private const val FIELD_SEPARATOR = ","

    fun encode(thresholds: Map<SensorType, SensorThreshold>): String =
        thresholds.values.joinToString(ENTRY_SEPARATOR) { threshold ->
            listOf(
                threshold.type.name,
                if (threshold.enabled) "1" else "0",
                threshold.warningLow?.toString().orEmpty(),
                threshold.warningHigh?.toString().orEmpty(),
                threshold.criticalLow?.toString().orEmpty(),
                threshold.criticalHigh?.toString().orEmpty()
            ).joinToString(FIELD_SEPARATOR)
        }

    fun decode(
        raw: String?,
        defaults: Map<SensorType, SensorThreshold> = SensorThresholds.DEFAULT
    ): Map<SensorType, SensorThreshold> {
        if (raw.isNullOrBlank()) return defaults

        val restored = mutableMapOf<SensorType, SensorThreshold>()
        raw.split(ENTRY_SEPARATOR).forEach { entry ->
            val fields = entry.split(FIELD_SEPARATOR)
            if (fields.size != 6) return@forEach
            val type = runCatching { SensorType.valueOf(fields[0]) }.getOrNull() ?: return@forEach
            if (fields[1] != "0" && fields[1] != "1") return@forEach

            val numericFields = fields.subList(2, 6)
            val invalid = numericFields.any { field ->
                field.isNotBlank() && field.toDoubleOrNull() == null
            }
            if (invalid) return@forEach

            val fallback = defaults[type] ?: SensorThreshold(type)
            restored[type] = fallback.copy(
                enabled = fields[1] == "1",
                warningLow = fields[2].toDoubleOrNull(),
                warningHigh = fields[3].toDoubleOrNull(),
                criticalLow = fields[4].toDoubleOrNull(),
                criticalHigh = fields[5].toDoubleOrNull()
            )
        }
        return defaults + restored
    }
}
