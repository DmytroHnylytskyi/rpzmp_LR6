package ua.kpi.windpower.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ua.kpi.windpower.data.charts.ChartTimeRange
import ua.kpi.windpower.data.charts.EnergyChartSeries
import ua.kpi.windpower.data.charts.EnergySeriesBuilder

/**
 * Стан екрана графіків виробітку електроенергії.
 *
 * @param range Вибраний часовий інтервал.
 * @param series Підготовлений ряд точок і агрегати.
 * @param showPowerLine Ознака показу лінійного графіка потужності.
 * @param showWindBars Ознака показу стовпчиків швидкості вітру.
 */
data class ChartsUiState(
    val range: ChartTimeRange = ChartTimeRange.DAY,
    val series: EnergyChartSeries = EnergySeriesBuilder.build(ChartTimeRange.DAY),
    val showPowerLine: Boolean = true,
    val showWindBars: Boolean = true
)

/**
 * ViewModel екрана графіків і діаграм (ПЗ №19).
 *
 * Керує часовим інтервалом, видимістю шарів суміщеного графіка та повторним
 * розрахунком ряду. Підготовка даних виконується в [EnergySeriesBuilder], тому
 * ViewModel залишається тонким і не містить фізичної логіки.
 */
class ChartsViewModel : ViewModel() {

    private val range = MutableStateFlow(ChartTimeRange.DAY)
    private val showPowerLine = MutableStateFlow(true)
    private val showWindBars = MutableStateFlow(true)
    private val refreshToken = MutableStateFlow(0)

    val uiState: StateFlow<ChartsUiState> = combine(
        range,
        showPowerLine,
        showWindBars,
        refreshToken
    ) { currentRange, powerLine, windBars, _ ->
        ChartsUiState(
            range = currentRange,
            series = EnergySeriesBuilder.build(currentRange),
            showPowerLine = powerLine,
            showWindBars = windBars
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChartsUiState()
    )

    fun selectRange(value: ChartTimeRange) {
        range.value = value
    }

    fun setPowerLineVisible(visible: Boolean) {
        showPowerLine.value = visible
    }

    fun setWindBarsVisible(visible: Boolean) {
        showWindBars.value = visible
    }

    /** Повторно формує ряд відносно поточного моменту часу. */
    fun refresh() {
        refreshToken.value += 1
    }
}
