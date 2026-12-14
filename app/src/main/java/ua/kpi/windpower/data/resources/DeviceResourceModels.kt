package ua.kpi.windpower.data.resources

import kotlin.math.roundToInt

/**
 * Акцентна кольорова схема інтерфейсу користувача (ПЗ №26).
 */
enum class AccentPalette(val title: String) {
    EMERALD_ECO("Смарагд (Eco)"),
    CYAN_SCADA("Ціан (SCADA)"),
    AMBER_SOLAR("Бурштин"),
    COBALT_GRID("Кобальт");

    companion object {
        fun fromWire(value: String?): AccentPalette =
            entries.firstOrNull { it.name == value } ?: EMERALD_ECO
    }
}

/**
 * Збережені налаштування теми та моніторингу інтерфейсу (ПЗ №26).
 */
data class UiThemeSettings(
    val darkTheme: Boolean = true,
    val accentPalette: AccentPalette = AccentPalette.EMERALD_ECO,
    val compactMode: Boolean = false,
    val pollingIntervalMs: Long = 1000L
)

/**
 * Рівень навантаження ресурсу пристрою для колірної індикації.
 */
enum class ResourceHealthLevel(val label: String) {
    OPTIMAL("Норма"),
    ELEVATED("Підвищено"),
    CRITICAL("Високе")
}

/**
 * Миттєвий зріз системних ресурсів Android-пристрою (ПЗ №26).
 */
data class DeviceResourceSnapshot(
    val cpuUsagePct: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 1L,
    val ramUsagePct: Float = 0f,
    val jvmHeapUsedMb: Long = 0L,
    val jvmHeapMaxMb: Long = 1L,
    val batteryLevelPct: Int = 100,
    val batteryTempC: Float = 25f,
    val isCharging: Boolean = false,
    val networkRxKbps: Float = 0f,
    val networkTxKbps: Float = 0f,
    val storageUsedPct: Float = 0f,
    val storageFreeGb: Float = 0f,
    val timestampMs: Long = 0L
) {
    val totalNetworkKbps: Float get() = networkRxKbps + networkTxKbps
}

/**
 * Точка часового ряду для Canvas-графіка історії ресурсів пристрою.
 */
data class ResourceHistoryPoint(
    val cpuPct: Float,
    val ramPct: Float,
    val batteryPct: Float,
    val networkKbps: Float
)

/**
 * Чистий оцінювач навантаження ресурсів і буфера історії (ПЗ №26).
 */
object ResourceStatusEvaluator {

    const val MAX_HISTORY_SIZE = 30

    fun evaluateCpu(cpuPct: Float): ResourceHealthLevel = when {
        cpuPct >= 80f -> ResourceHealthLevel.CRITICAL
        cpuPct >= 55f -> ResourceHealthLevel.ELEVATED
        else -> ResourceHealthLevel.OPTIMAL
    }

    fun evaluateRam(ramPct: Float): ResourceHealthLevel = when {
        ramPct >= 85f -> ResourceHealthLevel.CRITICAL
        ramPct >= 65f -> ResourceHealthLevel.ELEVATED
        else -> ResourceHealthLevel.OPTIMAL
    }

    fun evaluateBattery(levelPct: Int): ResourceHealthLevel = when {
        levelPct <= 15 -> ResourceHealthLevel.CRITICAL
        levelPct <= 35 -> ResourceHealthLevel.ELEVATED
        else -> ResourceHealthLevel.OPTIMAL
    }

    fun evaluateStorage(usedPct: Float): ResourceHealthLevel = when {
        usedPct >= 90f -> ResourceHealthLevel.CRITICAL
        usedPct >= 75f -> ResourceHealthLevel.ELEVATED
        else -> ResourceHealthLevel.OPTIMAL
    }

    /**
     * Додає новий зріз до ковзного вікна історії (максимум [MAX_HISTORY_SIZE] точок).
     */
    fun appendHistory(
        current: List<ResourceHistoryPoint>,
        snapshot: DeviceResourceSnapshot,
        maxPoints: Int = MAX_HISTORY_SIZE
    ): List<ResourceHistoryPoint> {
        val next = current + ResourceHistoryPoint(
            cpuPct = snapshot.cpuUsagePct.coerceIn(0f, 100f),
            ramPct = snapshot.ramUsagePct.coerceIn(0f, 100f),
            batteryPct = snapshot.batteryLevelPct.toFloat().coerceIn(0f, 100f),
            networkKbps = snapshot.totalNetworkKbps.coerceAtLeast(0f)
        )
        return if (next.size > maxPoints) next.takeLast(maxPoints) else next
    }

    fun averageCpu(history: List<ResourceHistoryPoint>): Float {
        if (history.isEmpty()) return 0f
        return ((history.map { it.cpuPct }.average()) * 10.0).roundToInt() / 10f
    }

    fun peakRam(history: List<ResourceHistoryPoint>): Float {
        if (history.isEmpty()) return 0f
        return ((history.maxOf { it.ramPct }) * 10.0).roundToInt() / 10f
    }
}
