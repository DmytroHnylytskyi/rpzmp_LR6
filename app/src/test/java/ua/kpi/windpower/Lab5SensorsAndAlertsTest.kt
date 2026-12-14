package ua.kpi.windpower

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.kpi.windpower.data.WindParkModel
import ua.kpi.windpower.data.charts.ChartTimeRange
import ua.kpi.windpower.data.charts.EnergySeriesBuilder
import ua.kpi.windpower.data.notifications.AlertEvent
import ua.kpi.windpower.data.notifications.AlertPolicy
import ua.kpi.windpower.data.notifications.AlertSeverity
import ua.kpi.windpower.data.notifications.AlertStatus
import ua.kpi.windpower.data.sensors.CpsTelemetrySimulator
import ua.kpi.windpower.data.sensors.ReadingQuality
import ua.kpi.windpower.data.sensors.SensorCategory
import ua.kpi.windpower.data.sensors.SensorPanelFilter
import ua.kpi.windpower.data.sensors.SensorReading
import ua.kpi.windpower.data.sensors.SensorSortOption
import ua.kpi.windpower.data.sensors.SensorThreshold
import ua.kpi.windpower.data.sensors.SensorThresholdCodec
import ua.kpi.windpower.data.sensors.SensorThresholdEvaluator
import ua.kpi.windpower.data.sensors.SensorThresholds
import ua.kpi.windpower.data.sensors.SensorType
import kotlin.math.abs

/**
 * Модульні тести підсистеми сенсорів, порогів, сповіщень і графіків (ЛР №5).
 *
 * Перевіряють чисту логіку, що не залежить від Android SDK: оцінювання
 * порогів, кодування конфігурації, детермінованість моделі телеметрії,
 * агрегування часових рядів, фільтрацію панелі та правила формування подій.
 */
class Lab5SensorsAndAlertsTest {

    // --- Порогові значення -------------------------------------------------

    @Test
    fun thresholdEvaluator_detectsWarningAndCriticalBands() {
        val threshold = SensorThreshold(
            type = SensorType.GENERATOR_TEMPERATURE,
            warningHigh = 80.0,
            criticalHigh = 95.0
        )

        assertEquals(
            ReadingQuality.NORMAL,
            SensorThresholdEvaluator.evaluate(72.0, threshold)
        )
        assertEquals(
            ReadingQuality.WARNING,
            SensorThresholdEvaluator.evaluate(86.5, threshold)
        )
        assertEquals(
            ReadingQuality.CRITICAL,
            SensorThresholdEvaluator.evaluate(97.0, threshold)
        )
    }

    @Test
    fun thresholdEvaluator_respectsLowerBounds() {
        val threshold = SensorThreshold(
            type = SensorType.WIND_SPEED,
            warningLow = 3.0,
            criticalLow = 1.5,
            warningHigh = 24.0,
            criticalHigh = 25.5
        )

        assertEquals(ReadingQuality.CRITICAL, SensorThresholdEvaluator.evaluate(1.0, threshold))
        assertEquals(ReadingQuality.WARNING, SensorThresholdEvaluator.evaluate(2.2, threshold))
        assertEquals(ReadingQuality.NORMAL, SensorThresholdEvaluator.evaluate(9.5, threshold))
        assertEquals(ReadingQuality.WARNING, SensorThresholdEvaluator.evaluate(24.5, threshold))
        assertEquals(ReadingQuality.CRITICAL, SensorThresholdEvaluator.evaluate(26.0, threshold))
    }

    @Test
    fun thresholdEvaluator_disabledThresholdAndInvalidValue() {
        val disabled = SensorThreshold(type = SensorType.CURRENT, enabled = false)
        assertEquals(ReadingQuality.NORMAL, SensorThresholdEvaluator.evaluate(10_000.0, disabled))

        val enabled = SensorThreshold(type = SensorType.CURRENT, warningHigh = 330.0)
        assertEquals(
            ReadingQuality.UNAVAILABLE,
            SensorThresholdEvaluator.evaluate(Double.NaN, enabled)
        )
    }

    @Test
    fun thresholdCodec_roundTripPreservesConfiguration() {
        val encoded = SensorThresholdCodec.encode(SensorThresholds.DEFAULT)
        val restored = SensorThresholdCodec.decode(encoded)

        assertEquals(SensorThresholds.DEFAULT, restored)
        assertEquals(
            SensorThresholds.DEFAULT.getValue(SensorType.GENERATOR_TEMPERATURE),
            restored.getValue(SensorType.GENERATOR_TEMPERATURE)
        )
    }

    @Test
    fun thresholdCodec_toleratesCorruptedRecords() {
        val restored = SensorThresholdCodec.decode(
            raw = "UNKNOWN_TYPE,1,10,20,,;CURRENT,not-a-number,1,2,3,4;VOLTAGE,1,,36500,,37500"
        )

        assertEquals(
            SensorThresholds.DEFAULT.getValue(SensorType.CURRENT),
            restored.getValue(SensorType.CURRENT)
        )
        assertEquals(36_500.0, restored.getValue(SensorType.VOLTAGE).warningHigh)
        assertEquals(37_500.0, restored.getValue(SensorType.VOLTAGE).criticalHigh)
    }

    // --- Модель телеметрії -------------------------------------------------

    @Test
    fun simulator_isDeterministicForSameMomentAndMode() {
        val simulator = CpsTelemetrySimulator()
        val first = simulator.frameAt(elapsedSeconds = 742.5, stressMode = false, nowMs = 1_000L)
        val second = simulator.frameAt(elapsedSeconds = 742.5, stressMode = false, nowMs = 1_000L)

        assertEquals(first, second)
    }

    @Test
    fun simulator_stressModeRaisesLoadAndTemperature() {
        val simulator = CpsTelemetrySimulator()
        val normal = simulator.frameAt(elapsedSeconds = 600.0, stressMode = false, nowMs = 1L)
        val stress = simulator.frameAt(elapsedSeconds = 600.0, stressMode = true, nowMs = 1L)

        assertTrue(stress.generatorTemperatureC > normal.generatorTemperatureC)
        assertTrue(stress.currentA > normal.currentA)
        assertTrue(stress.voltageV < normal.voltageV)
        assertTrue(stress.windSpeed > normal.windSpeed)
    }

    @Test
    fun simulator_valuesStayWithinPhysicalRanges() {
        val simulator = CpsTelemetrySimulator()
        (0..120).forEach { step ->
            val frame = simulator.frameAt(
                elapsedSeconds = step * 37.0,
                stressMode = step % 2 == 0,
                nowMs = step.toLong()
            )
            assertTrue(frame.windSpeed in 0.0..32.0)
            assertTrue(frame.powerMw in 0.0..WindParkModel.RATED_PARK_POWER_MW)
            assertTrue(frame.generatorTemperatureC > 0.0)
            assertTrue(frame.currentA >= 0.0)
            assertTrue(frame.voltageV > 30_000.0)
            assertTrue(frame.windDirectionDeg in 0.0..360.0)
        }
    }

    // --- Часові ряди графіків ---------------------------------------------

    @Test
    fun chartSeries_hasExpectedPointCountPerInterval() {
        val now = 1_770_000_000_000L
        assertEquals(25, EnergySeriesBuilder.build(ChartTimeRange.SIX_HOURS, now).points.size)
        assertEquals(25, EnergySeriesBuilder.build(ChartTimeRange.DAY, now).points.size)
        assertEquals(29, EnergySeriesBuilder.build(ChartTimeRange.WEEK, now).points.size)
        assertEquals(31, EnergySeriesBuilder.build(ChartTimeRange.MONTH, now).points.size)
    }

    @Test
    fun chartSeries_aggregatesMatchUnderlyingPoints() {
        val series = EnergySeriesBuilder.build(
            range = ChartTimeRange.DAY,
            nowMs = 1_770_000_000_000L
        )

        assertEquals(
            series.points.map { it.powerMw }.average(),
            series.averagePowerMw,
            1e-9
        )
        assertEquals(series.points.maxOf { it.powerMw }, series.peakPowerMw, 1e-9)
        assertEquals(
            series.points.sumOf { it.energyMwh },
            series.totalEnergyMwh,
            1e-9
        )
        assertTrue(series.capacityFactor in 0.0..1.0)
        assertEquals(5, series.stationShares.size)
    }

    @Test
    fun chartSeries_isReproducibleForFixedSeedAndTime() {
        val now = 1_770_000_000_000L
        val first = EnergySeriesBuilder.build(ChartTimeRange.WEEK, now, seed = 42L)
        val second = EnergySeriesBuilder.build(ChartTimeRange.WEEK, now, seed = 42L)

        assertEquals(first, second)
        assertTrue(first.points.all { abs(it.windSpeed) <= 30.0 })
    }

    // --- Фільтрація панелі -------------------------------------------------

    @Test
    fun sensorFilter_appliesSelectionCategoryAndAbnormalFlag() {
        val readings = mapOf(
            SensorType.WIND_SPEED to reading(SensorType.WIND_SPEED, 9.0, ReadingQuality.NORMAL),
            SensorType.GENERATOR_TEMPERATURE to reading(
                SensorType.GENERATOR_TEMPERATURE,
                102.0,
                ReadingQuality.CRITICAL
            ),
            SensorType.CURRENT to reading(SensorType.CURRENT, 350.0, ReadingQuality.WARNING),
            SensorType.ACCELEROMETER to reading(
                SensorType.ACCELEROMETER,
                28.0,
                ReadingQuality.WARNING
            )
        )
        val selected = readings.keys

        val cpsOnly = SensorPanelFilter.apply(
            readings = readings,
            selectedTypes = selected,
            category = SensorCategory.CPS,
            onlyAbnormal = false,
            sort = SensorSortOption.NAME
        )
        assertEquals(3, cpsOnly.size)
        assertTrue(cpsOnly.all { it.type.category == SensorCategory.CPS })

        val abnormalOnly = SensorPanelFilter.apply(
            readings = readings,
            selectedTypes = selected,
            category = null,
            onlyAbnormal = true,
            sort = SensorSortOption.SEVERITY
        )
        assertEquals(3, abnormalOnly.size)
        assertEquals(ReadingQuality.CRITICAL, abnormalOnly.first().quality)
    }

    @Test
    fun sensorFilter_sortsByValueDescending() {
        val readings = mapOf(
            SensorType.WIND_SPEED to reading(SensorType.WIND_SPEED, 7.0, ReadingQuality.NORMAL),
            SensorType.CURRENT to reading(SensorType.CURRENT, 300.0, ReadingQuality.NORMAL),
            SensorType.LIGHT to reading(SensorType.LIGHT, 450.0, ReadingQuality.NORMAL)
        )

        val sorted = SensorPanelFilter.apply(
            readings = readings,
            selectedTypes = readings.keys,
            category = null,
            onlyAbnormal = false,
            sort = SensorSortOption.VALUE_DESC
        )
        assertEquals(SensorType.LIGHT, sorted.first().type)
        assertEquals(SensorType.WIND_SPEED, sorted.last().type)
    }

    // --- Правила сповіщень ------------------------------------------------

    @Test
    fun alertPolicy_raisesFirstAndEscalatedEventsOnly() {
        assertTrue(AlertPolicy.shouldRaise(ReadingQuality.WARNING, emptyList()))
        assertFalse(
            AlertPolicy.shouldRaise(
                ReadingQuality.WARNING,
                listOf(alert(AlertSeverity.WARNING))
            )
        )
        assertTrue(
            AlertPolicy.shouldRaise(
                ReadingQuality.CRITICAL,
                listOf(alert(AlertSeverity.WARNING))
            )
        )
        assertFalse(
            AlertPolicy.shouldRaise(
                ReadingQuality.WARNING,
                listOf(alert(AlertSeverity.CRITICAL))
            )
        )
        assertFalse(AlertPolicy.shouldRaise(ReadingQuality.NORMAL, emptyList()))
        assertFalse(AlertPolicy.shouldRaise(ReadingQuality.UNAVAILABLE, emptyList()))
    }

    @Test
    fun alertPolicy_resolvesOnlyOnNormalReading() {
        assertTrue(AlertPolicy.shouldResolve(ReadingQuality.NORMAL))
        assertFalse(AlertPolicy.shouldResolve(ReadingQuality.WARNING))
        assertFalse(AlertPolicy.shouldResolve(ReadingQuality.CRITICAL))
    }

    @Test
    fun alertSeverity_mapsReadingQuality() {
        assertEquals(AlertSeverity.CRITICAL, AlertSeverity.fromQuality(ReadingQuality.CRITICAL))
        assertEquals(AlertSeverity.WARNING, AlertSeverity.fromQuality(ReadingQuality.WARNING))
        assertEquals(AlertSeverity.INFO, AlertSeverity.fromQuality(ReadingQuality.NORMAL))
    }

    // --- Допоміжні фабрики -------------------------------------------------

    private fun reading(
        type: SensorType,
        value: Double,
        quality: ReadingQuality
    ) = SensorReading(
        type = type,
        value = value,
        timestampMs = 1_000L,
        quality = quality
    )

    private fun alert(
        severity: AlertSeverity,
        status: AlertStatus = AlertStatus.ACTIVE
    ) = AlertEvent(
        id = "test-alert",
        sensorType = SensorType.GENERATOR_TEMPERATURE,
        severity = severity,
        title = "Тестова подія",
        message = "Перевірка правил формування подій",
        valueText = "100 °C",
        thresholdText = "80/95 °C",
        timestampMs = 1_000L,
        status = status
    )
}
