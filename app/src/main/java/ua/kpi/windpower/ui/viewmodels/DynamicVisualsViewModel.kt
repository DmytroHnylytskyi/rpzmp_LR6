package ua.kpi.windpower.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ua.kpi.windpower.data.sensors.SensorTelemetryRepository
import ua.kpi.windpower.data.sensors.SensorType
import ua.kpi.windpower.data.visuals.AnimationProfile
import ua.kpi.windpower.data.visuals.CoupledWindSnapshot
import ua.kpi.windpower.data.visuals.DynamicVisualsCalculator

/**
 * Стан екрана динамічної візуалізації та анімації ВЕС (ПЗ №21).
 */
data class DynamicVisualsUiState(
    val snapshot: CoupledWindSnapshot = DynamicVisualsCalculator.compute(
        windSpeedMps = 10.2,
        pitchAngleDeg = 4.0
    ),
    val autoStreamEnabled: Boolean = false,
    val animationProfile: AnimationProfile = AnimationProfile.SPRING,
    val expandedMetricKey: String? = "power",
    val interactionCount: Int = 0
)

/**
 * ViewModel інтерактивної анімованої панелі ВЕС (ПЗ №21).
 *
 * Поєднує потокові дані з [SensorTelemetryRepository] (швидкість вітру та
 * нахил акселерометра) із ручним інтерактивним керуванням користувача.
 * Усі зміни публікуються через реактивний [StateFlow], на який підписані
 * анімовані Compose-компоненти.
 */
class DynamicVisualsViewModel(
    private val sensorRepository: SensorTelemetryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DynamicVisualsUiState())
    val uiState: StateFlow<DynamicVisualsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            sensorRepository.readings.collect { readings ->
                val accel = readings[SensorType.ACCELEROMETER]
                val tiltX = accel?.axes?.getOrNull(0)?.toFloat() ?: 0f
                val tiltY = accel?.axes?.getOrNull(1)?.toFloat() ?: 0f
                val liveWind = readings[SensorType.WIND_SPEED]?.value

                _uiState.update { current ->
                    val targetWind = if (current.autoStreamEnabled && liveWind != null && !liveWind.isNaN()) {
                        liveWind
                    } else {
                        current.snapshot.windSpeedMps
                    }
                    current.copy(
                        snapshot = DynamicVisualsCalculator.compute(
                            windSpeedMps = targetWind,
                            pitchAngleDeg = current.snapshot.pitchAngleDeg,
                            previous = current.snapshot,
                            tiltX = tiltX,
                            tiltY = tiltY
                        )
                    )
                }
            }
        }
    }

    fun setWindSpeed(windSpeedMps: Double) {
        _uiState.update { current ->
            current.copy(
                autoStreamEnabled = false,
                interactionCount = current.interactionCount + 1,
                snapshot = DynamicVisualsCalculator.compute(
                    windSpeedMps = windSpeedMps,
                    pitchAngleDeg = current.snapshot.pitchAngleDeg,
                    previous = current.snapshot,
                    tiltX = current.snapshot.tiltX,
                    tiltY = current.snapshot.tiltY
                )
            )
        }
    }

    fun setPitchAngle(pitchAngleDeg: Double) {
        _uiState.update { current ->
            current.copy(
                interactionCount = current.interactionCount + 1,
                snapshot = DynamicVisualsCalculator.compute(
                    windSpeedMps = current.snapshot.windSpeedMps,
                    pitchAngleDeg = pitchAngleDeg,
                    previous = current.snapshot,
                    tiltX = current.snapshot.tiltX,
                    tiltY = current.snapshot.tiltY
                )
            )
        }
    }

    fun nudgeWindSpeed(delta: Double) {
        setWindSpeed(_uiState.value.snapshot.windSpeedMps + delta)
    }

    fun nudgePitchAngle(delta: Double) {
        setPitchAngle(_uiState.value.snapshot.pitchAngleDeg + delta)
    }

    fun toggleAutoStream() {
        _uiState.update { it.copy(autoStreamEnabled = !it.autoStreamEnabled) }
    }

    fun setAnimationProfile(profile: AnimationProfile) {
        _uiState.update { it.copy(animationProfile = profile) }
    }

    fun toggleExpandedMetric(metricKey: String) {
        _uiState.update { current ->
            current.copy(
                expandedMetricKey = if (current.expandedMetricKey == metricKey) null else metricKey
            )
        }
    }

    fun applyRegimePreset(windSpeedMps: Double, pitchAngleDeg: Double) {
        _uiState.update { current ->
            current.copy(
                autoStreamEnabled = false,
                interactionCount = current.interactionCount + 1,
                snapshot = DynamicVisualsCalculator.compute(
                    windSpeedMps = windSpeedMps,
                    pitchAngleDeg = pitchAngleDeg,
                    previous = current.snapshot,
                    tiltX = current.snapshot.tiltX,
                    tiltY = current.snapshot.tiltY
                )
            )
        }
    }

    class Factory(
        private val sensorRepository: SensorTelemetryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DynamicVisualsViewModel(sensorRepository) as T
        }
    }
}
