package ua.kpi.windpower.data.sensors

/**
 * Режим сортування таблиці показників панелі сенсорів.
 */
enum class SensorSortOption(val title: String) {
    NAME("За назвою"),
    VALUE_DESC("За значенням"),
    SEVERITY("За станом")
}

/**
 * Прикладна логіка фільтрації та сортування відліків панелі сенсорів.
 *
 * Виокремлена з ViewModel для повторного використання та модульного
 * тестування. Функція не залежить від Android SDK і працює з незмінними
 * колекціями.
 */
object SensorPanelFilter {

    /**
     * Фільтрує відліки за вибраними давачами, категорією та ознакою
     * відхилення, після чого впорядковує результат.
     *
     * @param readings Поточні відліки за типами давачів.
     * @param selectedTypes Типи, вибрані користувачем для відображення.
     * @param category Категорія джерела або null для показу всіх категорій.
     * @param onlyAbnormal Показувати лише показники поза нормою.
     * @param sort Режим сортування.
     */
    fun apply(
        readings: Map<SensorType, SensorReading>,
        selectedTypes: Set<SensorType>,
        category: SensorCategory?,
        onlyAbnormal: Boolean,
        sort: SensorSortOption
    ): List<SensorReading> {
        val filtered = readings.values.filter { reading ->
            reading.type in selectedTypes &&
                (category == null || reading.type.category == category) &&
                (!onlyAbnormal || reading.quality == ReadingQuality.WARNING ||
                    reading.quality == ReadingQuality.CRITICAL)
        }

        return when (sort) {
            SensorSortOption.NAME -> filtered.sortedBy { it.type.title }
            SensorSortOption.VALUE_DESC -> filtered.sortedByDescending { it.value }
            SensorSortOption.SEVERITY -> filtered.sortedWith(
                compareByDescending<SensorReading> { severityWeight(it.quality) }
                    .thenBy { it.type.title }
            )
        }
    }

    /**
     * Вага якісного стану для сортування: аварія, попередження, недоступність,
     * норма.
     */
    fun severityWeight(quality: ReadingQuality): Int = when (quality) {
        ReadingQuality.CRITICAL -> 3
        ReadingQuality.WARNING -> 2
        ReadingQuality.UNAVAILABLE -> 1
        ReadingQuality.NORMAL -> 0
    }
}
