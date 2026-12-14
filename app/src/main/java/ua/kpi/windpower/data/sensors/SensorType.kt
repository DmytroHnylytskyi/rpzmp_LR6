package ua.kpi.windpower.data.sensors

/**
 * Категорія джерела телеметрії.
 *
 * Розподіл використовується під час фільтрації панелі моніторингу та під час
 * вибору каналу сповіщень для відповідної події.
 */
enum class SensorCategory(val title: String) {
    MOTION("Рух"),
    ENVIRONMENT("Довкілля"),
    CPS("Кіберфізичні")
}

/**
 * Перелік давачів, що застосовуються в системі моніторингу вітрової
 * електростанції.
 *
 * Частина показників надходить від апаратних сенсорів мобільного пристрою
 * ([phoneSensor] = true), інша частина — від імітаційної моделі кіберфізичного
 * об'єкта, яка відтворює температуру генератора, струм і напругу колекторних
 * шин. Для кожного типу задано одиницю вимірювання, кількість знаків після
 * коми та діапазон, у якому доцільно задавати порогові значення.
 */
enum class SensorType(
    val title: String,
    val unit: String,
    val category: SensorCategory,
    val phoneSensor: Boolean,
    val decimals: Int,
    val configurableMin: Double,
    val configurableMax: Double
) {
    ACCELEROMETER(
        title = "Акселерометр",
        unit = "м/с²",
        category = SensorCategory.MOTION,
        phoneSensor = true,
        decimals = 2,
        configurableMin = 0.0,
        configurableMax = 60.0
    ),
    GYROSCOPE(
        title = "Гіроскоп",
        unit = "рад/с",
        category = SensorCategory.MOTION,
        phoneSensor = true,
        decimals = 2,
        configurableMin = 0.0,
        configurableMax = 20.0
    ),
    LIGHT(
        title = "Освітленість",
        unit = "лк",
        category = SensorCategory.ENVIRONMENT,
        phoneSensor = true,
        decimals = 0,
        configurableMin = 0.0,
        configurableMax = 20_000.0
    ),
    MAGNETIC_FIELD(
        title = "Магнітне поле",
        unit = "мкТл",
        category = SensorCategory.ENVIRONMENT,
        phoneSensor = true,
        decimals = 1,
        configurableMin = 0.0,
        configurableMax = 250.0
    ),
    PROXIMITY(
        title = "Наближення",
        unit = "см",
        category = SensorCategory.ENVIRONMENT,
        phoneSensor = true,
        decimals = 0,
        configurableMin = 0.0,
        configurableMax = 10.0
    ),
    AMBIENT_TEMPERATURE(
        title = "Температура довкілля",
        unit = "°C",
        category = SensorCategory.ENVIRONMENT,
        phoneSensor = true,
        decimals = 1,
        configurableMin = -20.0,
        configurableMax = 70.0
    ),
    WIND_SPEED(
        title = "Швидкість вітру",
        unit = "м/с",
        category = SensorCategory.CPS,
        phoneSensor = false,
        decimals = 1,
        configurableMin = 0.0,
        configurableMax = 35.0
    ),
    GENERATOR_TEMPERATURE(
        title = "Температура генератора",
        unit = "°C",
        category = SensorCategory.CPS,
        phoneSensor = false,
        decimals = 1,
        configurableMin = 0.0,
        configurableMax = 130.0
    ),
    CURRENT(
        title = "Струм колекторних шин",
        unit = "А",
        category = SensorCategory.CPS,
        phoneSensor = false,
        decimals = 0,
        configurableMin = 0.0,
        configurableMax = 500.0
    ),
    VOLTAGE(
        title = "Напруга шин 35 кВ",
        unit = "В",
        category = SensorCategory.CPS,
        phoneSensor = false,
        decimals = 0,
        configurableMin = 30_000.0,
        configurableMax = 40_000.0
    )
}

/**
 * Якісна оцінка показника відносно налаштованих порогів.
 *
 * Значення [UNAVAILABLE] використовується для давачів, відсутніх на пристрої,
 * або для некоректних відліків (NaN, нескінченність).
 */
enum class ReadingQuality(val title: String) {
    NORMAL("У нормі"),
    WARNING("Попередження"),
    CRITICAL("Аварія"),
    UNAVAILABLE("Недоступно")
}

/**
 * Один відлік давача.
 *
 * @param type Тип давача.
 * @param value Узагальнене значення (для векторних сенсорів — модуль вектора).
 * @param timestampMs Мітка часу отримання відліку, мс від початку епохи.
 * @param quality Результат перевірки відносно порогових значень.
 * @param axes Компоненти вектора для акселерометра, гіроскопа та магнітометра.
 */
data class SensorReading(
    val type: SensorType,
    val value: Double,
    val timestampMs: Long,
    val quality: ReadingQuality = ReadingQuality.NORMAL,
    val axes: List<Double> = emptyList()
) {
    /** Відформатоване значення з урахуванням точності давача. */
    fun formattedValue(): String = "%.${type.decimals}f".format(java.util.Locale.US, value)
}
