package ua.kpi.windpower.ui.viewmodels

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ua.kpi.windpower.data.media.StationMediaRepository
import ua.kpi.windpower.data.pdf.GeneratedPdfInfo
import ua.kpi.windpower.data.pdf.PdfReportConfig
import ua.kpi.windpower.data.pdf.WindPdfReportGenerator
import ua.kpi.windpower.data.sensors.SensorTelemetryRepository
import java.io.File

/**
 * Стан екрана генерації та попереднього перегляду PDF-звітів (ПЗ №24).
 */
data class PdfReportsUiState(
    val reportTitle: String = "Аналітичний звіт роботи ВЕС",
    val stationName: String = "Приморська ВЕС",
    val pointsInput: String = "12",
    val maxPowerInput: String = "16.2",
    val minTempInput: String = "36.0",
    val includeTable: Boolean = true,
    val includeChart: Boolean = true,
    val includeAlerts: Boolean = true,
    val includeConclusions: Boolean = true,
    val confidentialWatermark: Boolean = true,
    val isGenerating: Boolean = false,
    val activeReport: GeneratedPdfInfo? = null,
    val previewBitmap: Bitmap? = null,
    val previewPageIndex: Int = 0,
    val previewTotalPages: Int = 0,
    val savedReports: List<GeneratedPdfInfo> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel підсистеми генерації багатосторінкових PDF-звітів (ПЗ №24).
 */
class PdfReportsViewModel(
    private val generator: WindPdfReportGenerator,
    private val sensorRepository: SensorTelemetryRepository,
    private val mediaRepository: StationMediaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfReportsUiState())
    val uiState: StateFlow<PdfReportsUiState> = _uiState.asStateFlow()

    init {
        refreshSavedReports()
    }

    fun updateTitle(value: String) = _uiState.update { it.copy(reportTitle = value, errorMessage = null) }
    fun updateStation(value: String) = _uiState.update { it.copy(stationName = value, errorMessage = null) }
    fun updatePoints(value: String) = _uiState.update { it.copy(pointsInput = value, errorMessage = null) }
    fun updateMaxPower(value: String) = _uiState.update { it.copy(maxPowerInput = value, errorMessage = null) }
    fun updateMinTemp(value: String) = _uiState.update { it.copy(minTempInput = value, errorMessage = null) }
    fun toggleTable(enabled: Boolean) = _uiState.update { it.copy(includeTable = enabled) }
    fun toggleChart(enabled: Boolean) = _uiState.update { it.copy(includeChart = enabled) }
    fun toggleAlerts(enabled: Boolean) = _uiState.update { it.copy(includeAlerts = enabled) }
    fun toggleConclusions(enabled: Boolean) = _uiState.update { it.copy(includeConclusions = enabled) }
    fun toggleWatermark(enabled: Boolean) = _uiState.update { it.copy(confidentialWatermark = enabled) }

    fun generatePdfReport() {
        val current = _uiState.value
        val points = current.pointsInput.trim().toIntOrNull()
        val maxPower = current.maxPowerInput.trim().replace(',', '.').toDoubleOrNull()
        val minTemp = current.minTempInput.trim().replace(',', '.').toDoubleOrNull()

        val validationError = when {
            points == null || points !in 4..24 -> "Кількість точок має бути від 4 до 24"
            maxPower == null || maxPower <= 0.0 || maxPower > 200.0 -> "Максимальна потужність має бути 1..200 МВт"
            minTemp == null || minTemp < -20.0 || minTemp > 85.0 -> "Мінімальна температура має бути -20..85 °C"
            else -> null
        }
        if (validationError != null) {
            _uiState.update { it.copy(errorMessage = validationError) }
            return
        }

        _uiState.update { it.copy(isGenerating = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch {
            try {
                val activeAlerts = sensorRepository.alerts.value
                    .take(5)
                    .map { "${it.sensorType?.title ?: it.title}: ${it.message}" }

                val config = PdfReportConfig(
                    reportTitle = current.reportTitle,
                    stationName = current.stationName,
                    pointsCount = points!!,
                    maxPowerMw = maxPower!!,
                    minTemperatureC = minTemp!!,
                    includeTable = current.includeTable,
                    includeChart = current.includeChart,
                    includeAlerts = current.includeAlerts,
                    includeConclusions = current.includeConclusions,
                    confidentialWatermark = current.confidentialWatermark
                )

                val generated = generator.generateReport(config, activeAlerts)
                val (bmp, total) = generator.renderPreviewPage(generated.filePath, pageIndex = 0)
                val allSaved = generator.listSavedReports()

                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        activeReport = generated,
                        previewBitmap = bmp,
                        previewPageIndex = 0,
                        previewTotalPages = total,
                        savedReports = allSaved,
                        statusMessage = "PDF сформовано: ${generated.fileName} (${generated.pageCount} стор., ${generated.formattedSize()})"
                    )
                }
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = "Помилка генерації PDF: ${ex.message}"
                    )
                }
            }
        }
    }

    fun selectSavedReport(info: GeneratedPdfInfo) {
        viewModelScope.launch {
            val (bmp, total) = generator.renderPreviewPage(info.filePath, pageIndex = 0)
            _uiState.update {
                it.copy(
                    activeReport = info,
                    previewBitmap = bmp,
                    previewPageIndex = 0,
                    previewTotalPages = total,
                    statusMessage = "Відкрито прев'ю ${info.fileName}"
                )
            }
        }
    }

    fun changePreviewPage(delta: Int) {
        val active = _uiState.value.activeReport ?: return
        val maxPage = (_uiState.value.previewTotalPages - 1).coerceAtLeast(0)
        val target = (_uiState.value.previewPageIndex + delta).coerceIn(0, maxPage)
        if (target == _uiState.value.previewPageIndex) return

        viewModelScope.launch {
            val (bmp, total) = generator.renderPreviewPage(active.filePath, pageIndex = target)
            _uiState.update {
                it.copy(
                    previewBitmap = bmp,
                    previewPageIndex = target,
                    previewTotalPages = total
                )
            }
        }
    }

    fun attachActiveToMediaVault() {
        val active = _uiState.value.activeReport ?: return
        viewModelScope.launch {
            mediaRepository.attachGeneratedPdf(
                sourcePdf = File(active.filePath),
                stationName = _uiState.value.stationName,
                displayName = "${_uiState.value.reportTitle} (${_uiState.value.stationName})"
            )
            _uiState.update {
                it.copy(statusMessage = "Звіт скопійовано у Медіа-архів ВЕС (ПЗ №23)")
            }
        }
    }

    fun deleteReport(info: GeneratedPdfInfo) {
        viewModelScope.launch {
            generator.deleteReport(info.filePath)
            val remaining = generator.listSavedReports()
            _uiState.update { state ->
                val clearActive = state.activeReport?.filePath == info.filePath
                state.copy(
                    savedReports = remaining,
                    activeReport = if (clearActive) null else state.activeReport,
                    previewBitmap = if (clearActive) null else state.previewBitmap,
                    statusMessage = "Видалено ${info.fileName}"
                )
            }
        }
    }

    fun getShareUri(filePath: String): Uri = generator.getShareUri(filePath)

    private fun refreshSavedReports() {
        viewModelScope.launch {
            val saved = generator.listSavedReports()
            val first = saved.firstOrNull()
            val preview = first?.let { generator.renderPreviewPage(it.filePath, 0) }
            _uiState.update {
                it.copy(
                    savedReports = saved,
                    activeReport = first,
                    previewBitmap = preview?.first,
                    previewPageIndex = 0,
                    previewTotalPages = preview?.second ?: 0
                )
            }
        }
    }

    class Factory(
        private val generator: WindPdfReportGenerator,
        private val sensorRepository: SensorTelemetryRepository,
        private val mediaRepository: StationMediaRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PdfReportsViewModel(generator, sensorRepository, mediaRepository) as T
        }
    }
}
