package ua.kpi.windpower

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ua.kpi.windpower.data.analytics.AnalyticsCodec
import ua.kpi.windpower.data.analytics.AnalyticsPeriodFilter
import ua.kpi.windpower.data.analytics.AnalyticsQueryEngine
import ua.kpi.windpower.data.analytics.AnalyticsSortOption
import ua.kpi.windpower.data.analytics.AnalyticsStatus
import ua.kpi.windpower.data.analytics.WindAnalyticsRecord
import ua.kpi.windpower.data.media.MediaFilterMode
import ua.kpi.windpower.data.media.MediaSortMode
import ua.kpi.windpower.data.media.MediaValidationPolicy
import ua.kpi.windpower.data.media.StationMediaItem
import ua.kpi.windpower.data.media.StationMediaType
import ua.kpi.windpower.data.pdf.PdfReportConfig
import ua.kpi.windpower.data.pdf.PdfReportDataBuilder
import ua.kpi.windpower.data.resources.DeviceResourceSnapshot
import ua.kpi.windpower.data.resources.ResourceHealthLevel
import ua.kpi.windpower.data.resources.ResourceHistoryPoint
import ua.kpi.windpower.data.resources.ResourceStatusEvaluator
import ua.kpi.windpower.data.visuals.DynamicVisualsCalculator
import ua.kpi.windpower.data.visuals.OperatingRegime

/**
 * Комплексний набір модульних, граничних та асинхронних тестів ЛР №6 (ПЗ №21–26).
 *
 * Перевіряє чисту бізнес-логіку модулів практичної роботи №6:
 * - взаємопов'язані фізичні розрахунки динамічної візуалізації (ПЗ №21);
 * - серіалізацію/десеріалізацію CSV (RFC-4180) та JSON (Gson), фільтри і сортування (ПЗ №22);
 * - валідацію MIME-типів, оптимізацію `inSampleSize`, фільтрацію медіа (ПЗ №23);
 * - формування багатосторінкових аналітичних наборів PDF-звітів (ПЗ №24);
 * - асинхронні сценарії на корутинах із тестовим фейковим сховищем (ПЗ №25);
 * - оцінювач стану системних ресурсів і ковзного буфера історії (ПЗ №26).
 */
class Lab6AnalyticsAndReleaseTest {

    // --- ПЗ №21: Динамічна візуалізація та взаємопов'язана фізика ВЕС ------

    @Test
    fun dynamicVisuals_classifiesAllFourOperatingRegimes() {
        assertEquals(OperatingRegime.CALM, DynamicVisualsCalculator.classifyRegime(1.8))
        assertEquals(OperatingRegime.OPTIMAL, DynamicVisualsCalculator.classifyRegime(9.5))
        assertEquals(OperatingRegime.PEAK, DynamicVisualsCalculator.classifyRegime(14.0))
        assertEquals(OperatingRegime.STORM, DynamicVisualsCalculator.classifyRegime(27.0))
    }

    @Test
    fun dynamicVisuals_pitchDeviationReducesOutputPower() {
        val optimal = DynamicVisualsCalculator.compute(windSpeedMps = 10.0, pitchAngleDeg = 2.0)
        val mispitched = DynamicVisualsCalculator.compute(windSpeedMps = 10.0, pitchAngleDeg = 28.0)

        assertTrue("Потужність при оптимальному куті має перевищувати відхилений", optimal.parkPowerMw > mispitched.parkPowerMw)
        assertTrue("ККД при оптимальному куті має бути вищим", optimal.efficiencyPct > mispitched.efficiencyPct)
    }

    @Test
    fun dynamicVisuals_stormRegimeDropsGenerationToZeroAndClampsInputs() {
        val storm = DynamicVisualsCalculator.compute(windSpeedMps = 99.0, pitchAngleDeg = 80.0)

        assertEquals(30.0, storm.windSpeedMps, 0.01)
        assertEquals(35.0, storm.pitchAngleDeg, 0.01)
        assertEquals(OperatingRegime.STORM, storm.regime)
        assertEquals(0.0, storm.parkPowerMw, 0.01)
        assertEquals(0.0, storm.efficiencyPct, 0.01)
    }

    @Test
    fun dynamicVisuals_computesWindAndPowerDeltasFromPreviousSnapshot() {
        val first = DynamicVisualsCalculator.compute(windSpeedMps = 7.0, pitchAngleDeg = 2.0)
        val second = DynamicVisualsCalculator.compute(windSpeedMps = 11.0, pitchAngleDeg = 2.0, previous = first)

        assertEquals(4.0, second.windDeltaMps, 0.01)
        assertTrue("При зростанні вітру з 7 до 11 м/с дельта потужності має бути додатною", second.powerDeltaMw > 0.0)
    }

    // --- ПЗ №22: Робота з файлами CSV та JSON ------------------------------

    @Test
    fun csvCodec_roundTripPreservesRecordsWithCommasAndQuotes() {
        val original = listOf(
            WindAnalyticsRecord(
                id = "VES-201",
                timestampMs = 1_760_000_000_000L,
                dateIso = "2026-12-14 09:00",
                stationName = "Приморська ВЕС, блок \"А\"",
                windSpeedMps = 11.25,
                powerMw = 13.75,
                temperatureC = 68.4,
                efficiencyPct = 46.5,
                status = AnalyticsStatus.OPTIMAL,
                notes = "Швидкість у нормі, перевірено \"SCADA\""
            ),
            WindAnalyticsRecord(
                id = "VES-202",
                timestampMs = 1_760_003_600_000L,
                dateIso = "2026-12-14 10:00",
                stationName = "Тилігульська ВЕС",
                windSpeedMps = 26.4,
                powerMw = 0.0,
                temperatureC = 48.0,
                efficiencyPct = 0.0,
                status = AnalyticsStatus.STORM_STOP,
                notes = "Штормова зупинка"
            )
        )

        val csv = AnalyticsCodec.toCsv(original)
        val parsed = AnalyticsCodec.fromCsv(csv)

        assertEquals(0, parsed.skippedRows)
        assertEquals(2, parsed.records.size)
        assertEquals(original[0].stationName, parsed.records[0].stationName)
        assertEquals(original[0].notes, parsed.records[0].notes)
        assertEquals(AnalyticsStatus.STORM_STOP, parsed.records[1].status)
    }

    @Test
    fun csvCodec_skipsMalformedAndNegativeRowsSafely() {
        val raw = """
            id,timestamp_ms,date_iso,station_name,wind_speed_mps,power_mw,temperature_c,efficiency_pct,status,notes
            BAD_ROW,only_two_cols
            VES-ERR,1760000000000,2026-12-14 10:00,Приморська ВЕС,-5.0,10.0,55.0,40.0,OPTIMAL,Negative wind
            VES-OK,1760000000000,2026-12-14 11:00,Ботієвська ВЕС,9.5,10.2,60.0,45.0,OPTIMAL,Valid
        """.trimIndent()

        val parsed = AnalyticsCodec.fromCsv(raw)

        assertEquals(1, parsed.records.size)
        assertEquals(2, parsed.skippedRows)
        assertEquals("VES-OK", parsed.records.first().id)
        assertEquals(2, parsed.warnings.size)
    }

    @Test
    fun csvCodec_emptyInputReturnsWarningWithoutCrash() {
        val parsed = AnalyticsCodec.fromCsv("   \n  ")
        assertTrue(parsed.records.isEmpty())
        assertTrue(parsed.warnings.isNotEmpty())
    }

    @Test
    fun jsonCodec_roundTripEnvelopePreservesSchemaAndRecords() {
        val sample = listOf(
            WindAnalyticsRecord(
                id = "VES-301",
                timestampMs = 1_760_100_000_000L,
                dateIso = "2026-12-14 12:00",
                stationName = "Приморська ВЕС",
                windSpeedMps = 12.0,
                powerMw = 15.1,
                temperatureC = 71.2,
                efficiencyPct = 45.8,
                status = AnalyticsStatus.LIMITED,
                notes = "Диспетчерський ліміт"
            )
        )

        val json = AnalyticsCodec.toJson(sample, "2026-12-14 12:05")
        val restored = AnalyticsCodec.fromJson(json)

        assertEquals(2, restored.schemaVersion)
        assertEquals(1, restored.records.size)
        assertEquals(sample.first(), restored.records.first())
    }

    @Test
    fun jsonCodec_supportsLegacyRawArrayAndRejectsBrokenJson() {
        val legacyJson = """
            [{"id":"J1","timestampMs":1000,"dateIso":"2026-12-10","stationName":"Орлівська ВЕС","windSpeedMps":8.5,"powerMw":7.2,"temperatureC":55.0,"efficiencyPct":44.0,"status":"OPTIMAL","notes":""}]
        """.trimIndent()
        val parsed = AnalyticsCodec.fromJson(legacyJson)
        assertEquals(1, parsed.schemaVersion)
        assertEquals(1, parsed.records.size)

        try {
            AnalyticsCodec.fromJson("{ broken json ::::")
            fail("Очікувався виняток IllegalArgumentException для пошкодженого JSON")
        } catch (_: IllegalArgumentException) {
            // Очікувана поведінка
        }
    }

    @Test
    fun analyticsQuery_filtersByPeriodAndStatusAndSortsCorrectly() {
        val now = 1_760_000_000_000L
        val hour = 3_600_000L
        val day = 24L * hour
        val records = listOf(
            WindAnalyticsRecord("A", now - 2 * hour, "d1", "Тилігульська", 14.0, 15.8, 75.0, 45.0, AnalyticsStatus.OPTIMAL),
            WindAnalyticsRecord("B", now - 3 * day, "d2", "Ботієвська", 9.0, 9.4, 60.0, 46.0, AnalyticsStatus.LIMITED),
            WindAnalyticsRecord("C", now - 20 * day, "d3", "Приморська", 11.0, 13.0, 67.0, 46.0, AnalyticsStatus.OPTIMAL)
        )

        val last24h = AnalyticsQueryEngine.filterAndSort(
            records, AnalyticsPeriodFilter.LAST_24H, null, "", AnalyticsSortOption.DATE_DESC, now
        )
        assertEquals(listOf("A"), last24h.map { it.id })

        val last7d = AnalyticsQueryEngine.filterAndSort(
            records, AnalyticsPeriodFilter.LAST_7D, null, "", AnalyticsSortOption.POWER_DESC, now
        )
        assertEquals(listOf("A", "B"), last7d.map { it.id })

        val byStation = AnalyticsQueryEngine.filterAndSort(
            records, AnalyticsPeriodFilter.ALL, AnalyticsStatus.OPTIMAL, "", AnalyticsSortOption.STATION_ASC, now
        )
        assertEquals(listOf("C", "A"), byStation.map { it.id })

        val summary = AnalyticsQueryEngine.summarize(records)
        assertEquals(3, summary.recordCount)
        assertEquals(15.8, summary.peakPowerMw, 0.01)
    }

    // --- ПЗ №23: Медіа-архів фотографій та документів ----------------------

    @Test
    fun mediaPolicy_validatesSupportedTypesAndRejectsExecutables() {
        assertEquals(StationMediaType.PHOTO, MediaValidationPolicy.classifyMediaType("image/jpeg", "rotor.jpg"))
        assertEquals(StationMediaType.PHOTO, MediaValidationPolicy.classifyMediaType(null, "diagram.png"))
        assertEquals(StationMediaType.PDF_DOCUMENT, MediaValidationPolicy.classifyMediaType("application/pdf", "passport.pdf"))
        assertEquals(
            StationMediaType.DOCX_DOCUMENT,
            MediaValidationPolicy.classifyMediaType(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "act.docx"
            )
        )
        assertNull(MediaValidationPolicy.classifyMediaType("application/octet-stream", "malware.exe"))
        assertNull(MediaValidationPolicy.classifyMediaType("application/vnd.android.package-archive", "app.apk"))
    }

    @Test
    fun mediaPolicy_sanitizesDisplayNamesAndComputesInSampleSize() {
        assertEquals(
            "Паспорт ВЕС 01",
            MediaValidationPolicy.sanitizeDisplayName("  Паспорт/ВЕС:01*?  ")
        )
        assertEquals("Вкладення ВЕС", MediaValidationPolicy.sanitizeDisplayName("///   "))

        assertEquals(1, MediaValidationPolicy.computeInSampleSize(800, 600, 1280, 1280))
        assertEquals(2, MediaValidationPolicy.computeInSampleSize(4000, 3000, 1000, 1000))
        assertEquals(4, MediaValidationPolicy.computeInSampleSize(8000, 6000, 800, 800))
    }

    @Test
    fun mediaPolicy_filtersAndSortsStationMediaItems() {
        val items = listOf(
            StationMediaItem("1", "Приморська ВЕС", "Б_Схема", "1.jpg", StationMediaType.PHOTO, "image/jpeg", 100, 1000L),
            StationMediaItem("2", "Ботієвська ВЕС", "А_Паспорт", "2.pdf", StationMediaType.PDF_DOCUMENT, "application/pdf", 200, 3000L),
            StationMediaItem("3", "Приморська ВЕС", "В_Акт", "3.docx", StationMediaType.DOCX_DOCUMENT, "application/msword", 300, 2000L)
        )

        val docsOnly = MediaValidationPolicy.filterAndSort(items, MediaFilterMode.DOCUMENTS, null, MediaSortMode.DATE_DESC)
        assertEquals(listOf("2", "3"), docsOnly.map { it.id })

        val byName = MediaValidationPolicy.filterAndSort(items, MediaFilterMode.ALL, null, MediaSortMode.NAME_ASC)
        assertEquals(listOf("2", "1", "3"), byName.map { it.id })

        val stationFiltered = MediaValidationPolicy.filterAndSort(items, MediaFilterMode.ALL, "Приморська ВЕС", MediaSortMode.TYPE)
        assertEquals(listOf("1", "3"), stationFiltered.map { it.id })
    }

    // --- ПЗ №24: Генерація багатосторінкових PDF-звітів --------------------

    @Test
    fun pdfDataBuilder_buildsMultiPageDatasetWithinUserBounds() {
        val config = PdfReportConfig(
            reportTitle = "Контрольний звіт ВЕС",
            stationName = "Ботієвська ВЕС",
            pointsCount = 16,
            maxPowerMw = 20.0,
            minTemperatureC = 32.0,
            includeTable = true,
            includeChart = true,
            includeAlerts = true,
            includeConclusions = true
        )

        val dataset = PdfReportDataBuilder.build(config, "14.12.2026 02:30")

        assertEquals(16, dataset.rows.size)
        assertEquals(3, dataset.plannedPageCount)
        assertTrue("Усі значення потужності не мають перевищувати Pmax", dataset.rows.all { it.powerMw <= 20.0 })
        assertTrue("Усі значення температури не мають бути нижчими за Tmin", dataset.rows.all { it.generatorTempC >= 32.0 })
        assertEquals(5, dataset.turbineOutputMw.size)
        assertTrue(dataset.conclusions.size >= 3)
    }

    @Test
    fun pdfDataBuilder_clampsExtremeParametersAndCalculatesDynamicPageCount() {
        val compactConfig = PdfReportConfig(
            pointsCount = 999,
            maxPowerMw = -5.0,
            minTemperatureC = 150.0,
            includeTable = true,
            includeChart = false,
            includeAlerts = false,
            includeConclusions = false
        )

        val dataset = PdfReportDataBuilder.build(compactConfig, "14.12.2026 02:30")

        assertEquals(PdfReportDataBuilder.MAX_POINTS, dataset.rows.size)
        assertEquals(1.0, dataset.config.maxPowerMw, 0.01)
        assertEquals(85.0, dataset.config.minTemperatureC, 0.01)
        assertEquals(1, dataset.plannedPageCount)
    }

    // --- ПЗ №25: Асинхронний інтеграційний тест із фейковим сховищем -------

    private interface AnalyticsExportGateway {
        suspend fun saveCsvPayload(payload: String): Int
        suspend fun loadCsvPayload(): String
    }

    private class FakeInMemoryExportGateway : AnalyticsExportGateway {
        private var storage: String = ""
        override suspend fun saveCsvPayload(payload: String): Int {
            delay(15)
            storage = payload
            return payload.toByteArray(Charsets.UTF_8).size
        }

        override suspend fun loadCsvPayload(): String {
            delay(15)
            return storage
        }
    }

    @Test
    fun asyncPipeline_serializesPersistsAndRestoresViaMockedGateway() = runTest {
        val gateway: AnalyticsExportGateway = FakeInMemoryExportGateway()
        val input = listOf(
            WindAnalyticsRecord(
                id = "ASYNC-1",
                timestampMs = 1_760_500_000_000L,
                dateIso = "2026-12-14 14:00",
                stationName = "Приморська ВЕС",
                windSpeedMps = 10.8,
                powerMw = 12.6,
                temperatureC = 65.0,
                efficiencyPct = 46.8,
                status = AnalyticsStatus.OPTIMAL,
                notes = "Асинхронний тест"
            )
        )

        val bytesWritten = gateway.saveCsvPayload(AnalyticsCodec.toCsv(input))
        val restored = AnalyticsCodec.fromCsv(gateway.loadCsvPayload())

        assertTrue(bytesWritten > 50)
        assertEquals(1, restored.records.size)
        assertEquals("ASYNC-1", restored.records.first().id)
        assertEquals(12.6, restored.records.first().powerMw, 0.01)
    }

    // --- ПЗ №26: Моніторинг ресурсів пристрою ------------------------------

    @Test
    fun resourceEvaluator_classifiesCpuRamBatteryAndStorageThresholds() {
        assertEquals(ResourceHealthLevel.OPTIMAL, ResourceStatusEvaluator.evaluateCpu(32f))
        assertEquals(ResourceHealthLevel.ELEVATED, ResourceStatusEvaluator.evaluateCpu(64f))
        assertEquals(ResourceHealthLevel.CRITICAL, ResourceStatusEvaluator.evaluateCpu(89f))

        assertEquals(ResourceHealthLevel.OPTIMAL, ResourceStatusEvaluator.evaluateRam(45f))
        assertEquals(ResourceHealthLevel.ELEVATED, ResourceStatusEvaluator.evaluateRam(72f))
        assertEquals(ResourceHealthLevel.CRITICAL, ResourceStatusEvaluator.evaluateRam(92f))

        assertEquals(ResourceHealthLevel.CRITICAL, ResourceStatusEvaluator.evaluateBattery(10))
        assertEquals(ResourceHealthLevel.ELEVATED, ResourceStatusEvaluator.evaluateBattery(25))
        assertEquals(ResourceHealthLevel.OPTIMAL, ResourceStatusEvaluator.evaluateBattery(80))

        assertEquals(ResourceHealthLevel.CRITICAL, ResourceStatusEvaluator.evaluateStorage(95f))
    }

    @Test
    fun resourceEvaluator_capsHistoryBufferAndCalculatesAggregates() {
        var history = emptyList<ResourceHistoryPoint>()
        repeat(40) { idx ->
            history = ResourceStatusEvaluator.appendHistory(
                current = history,
                snapshot = DeviceResourceSnapshot(
                    cpuUsagePct = (20 + idx).toFloat(),
                    ramUsagePct = (40 + idx % 30).toFloat(),
                    batteryLevelPct = 90,
                    networkRxKbps = 12f,
                    networkTxKbps = 3f
                ),
                maxPoints = ResourceStatusEvaluator.MAX_HISTORY_SIZE
            )
        }

        assertEquals(ResourceStatusEvaluator.MAX_HISTORY_SIZE, history.size)
        assertEquals(30f, history.first().cpuPct, 0.01f)
        assertEquals(59f, history.last().cpuPct, 0.01f)
        assertTrue(ResourceStatusEvaluator.averageCpu(history) in 40f..50f)
        assertEquals(69f, ResourceStatusEvaluator.peakRam(history), 0.01f)
    }
}
