package ua.kpi.windpower.di

import android.content.Context
import kotlinx.coroutines.runBlocking
import ua.kpi.windpower.data.analytics.AnalyticsFileRepository
import ua.kpi.windpower.data.auth.AuthDataStore
import ua.kpi.windpower.data.auth.RemoteAuthRepository
import ua.kpi.windpower.data.datasource.RemoteWindDataSource
import ua.kpi.windpower.data.datasource.RoomLocalWindDataSource
import ua.kpi.windpower.data.db.WindStationDatabase
import ua.kpi.windpower.data.db.WindStationSeedCatalog
import ua.kpi.windpower.data.db.entities.WindStation
import ua.kpi.windpower.data.db.repository.DispatcherAuthRepository
import ua.kpi.windpower.data.db.repository.WindStationRepository
import ua.kpi.windpower.data.media.StationMediaRepository
import ua.kpi.windpower.data.network.AndroidNetworkMonitor
import ua.kpi.windpower.data.network.FileErrorLogSink
import ua.kpi.windpower.data.network.NetworkErrorHandler
import ua.kpi.windpower.data.notifications.AlertNotifier
import ua.kpi.windpower.data.notifications.AlertSettingsStore
import ua.kpi.windpower.data.notifications.ScadaWorkScheduler
import ua.kpi.windpower.data.pdf.WindPdfReportGenerator
import ua.kpi.windpower.data.remote.MockUserAccount
import ua.kpi.windpower.data.remote.MockWindBackendInterceptor
import ua.kpi.windpower.data.remote.RetrofitClient
import ua.kpi.windpower.data.remote.dto.RemoteWindStationDto
import ua.kpi.windpower.data.repository.WindForecastRepository
import ua.kpi.windpower.data.resources.DeviceResourceMonitor
import ua.kpi.windpower.data.resources.ThemePreferencesStore
import ua.kpi.windpower.data.sensors.CpsTelemetrySimulator
import ua.kpi.windpower.data.sensors.PhoneSensorSource
import ua.kpi.windpower.data.sensors.SensorTelemetryRepository

/**
 * Потокобезпечний контейнер впровадження залежностей (Service Locator) для «AeroGrid 6.0».
 *
 * Гарантує, що всі ViewModel та екрани працюють із єдиними екземплярами:
 * - бази даних Room ([WindStationDatabase]) та спільним репозиторієм станцій [WindStationRepository];
 * - мережевого клієнта Retrofit2 + AuthInterceptor ([RetrofitClient]);
 * - контролера мережі ([AndroidNetworkMonitor]) і журналу помилок ([FileErrorLogSink]);
 * - репозиторіїв [WindForecastRepository] та [RemoteAuthRepository].
 */
class AppContainer private constructor(context: Context) {

    private val appContext = context.applicationContext

    val database: WindStationDatabase = WindStationDatabase.getInstance(appContext)
    val windStationRepository = WindStationRepository(database.windStationDao())
    private val networkServices = RetrofitClient.getInstance(appContext)

    val tokenStorage: AuthDataStore = networkServices.tokenStorage
    val mockBackend: MockWindBackendInterceptor = networkServices.mockBackend.apply {
        // Підключаємо локальну таблицю wind_dispatchers, щоб зареєстровані
        // інженери могли повторно авторизуватися навіть після перезапуску застосунку
        persistedUserLookup = { login ->
            runBlocking {
                database.windDispatcherDao().findByLogin(login)?.let { acc ->
                    MockUserAccount(
                        username = acc.email,
                        passwordHash = acc.passwordHash,
                        role = acc.role,
                        fullName = acc.fullName,
                        shift = acc.shift
                    )
                }
            }
        }
        // Підключаємо локальну таблицю wind_stations як єдине джерело станцій для API
        stationsProvider = {
            runBlocking {
                windStationRepository.getAllStationsOnce().map { st ->
                    RemoteWindStationDto(
                        id = st.id,
                        name = st.name,
                        location = st.location,
                        capacityMw = st.installedCapacityMw,
                        turbinesCount = st.turbinesCount
                    )
                }
            }
        }
        onStationCreatedFromApi = { dto ->
            runBlocking {
                val trimmed = dto.name.trim()
                if (windStationRepository.isStationNameTaken(trimmed)) {
                    throw IllegalArgumentException("ВЕС із назвою «$trimmed» вже зареєстрована у базі")
                }
                val loc = dto.location.trim().ifBlank { "Україна" }
                val (lat, lon) = WindStationSeedCatalog.approximateRegionCoordinates(loc)
                val (powers, speeds, voltages) = WindStationSeedCatalog.defaultTelemetryFor(dto.capacityMw)
                val newId = windStationRepository.insertStationWithTelemetry(
                    station = WindStation(
                        name = trimmed,
                        location = loc,
                        installedCapacityMw = dto.capacityMw,
                        turbinesCount = dto.turbinesCount.coerceAtLeast(1),
                        plantType = "Наземна ВЕС",
                        status = "Активна",
                        latitude = lat,
                        longitude = lon,
                        description = "Об'єкт додано через адміністративну панель SCADA."
                    ),
                    powers = powers,
                    speeds = speeds,
                    voltages = voltages
                )
                dto.copy(id = newId.toInt(), name = trimmed, location = loc)
            }
        }
    }
    val networkMonitor = AndroidNetworkMonitor(appContext)
    val errorLogSink = FileErrorLogSink(appContext)
    val errorHandler = NetworkErrorHandler(errorLogSink)

    private val localWindDataSource = RoomLocalWindDataSource(database.windForecastCacheDao())
    private val remoteWindDataSource = RemoteWindDataSource(
        api = networkServices.api,
        networkProvider = networkMonitor
    )

    val forecastRepository = WindForecastRepository(
        local = localWindDataSource,
        remote = remoteWindDataSource,
        errorHandler = errorHandler
    )

    val remoteAuthRepository = RemoteAuthRepository(
        api = networkServices.api,
        tokenStorage = tokenStorage,
        networkProvider = networkMonitor,
        errorHandler = errorHandler
    )

    val localDispatcherRepository = DispatcherAuthRepository(database.windDispatcherDao())

    /**
     * Підсистема сенсорів, порогів і локальних сповіщень (ЛР №5).
     *
     * Репозиторій телеметрії створюється один раз на застосунок, оскільки його
     * стан поділяють панель сенсорів, екран сповіщень і фонові працівники
     * WorkManager.
     */
    val alertSettingsStore = AlertSettingsStore(appContext)
    val phoneSensorSource = PhoneSensorSource(appContext)
    val sensorRepository = SensorTelemetryRepository(
        context = appContext,
        phoneSensors = phoneSensorSource,
        settingsStore = alertSettingsStore,
        simulator = CpsTelemetrySimulator()
    )
    val alertNotifier = AlertNotifier(appContext, sensorRepository, alertSettingsStore)

    /**
     * Підсистеми практичної роботи №6 (ПЗ №21–27):
     * - аналітика CSV/JSON ([AnalyticsFileRepository]);
     * - медіа-архів фотографій та документів ВЕС ([StationMediaRepository]);
     * - генератор багатосторінкових PDF-звітів ([WindPdfReportGenerator]);
     * - монітор ресурсів пристрою ([DeviceResourceMonitor]) і динамічні теми ([ThemePreferencesStore]).
     */
    val analyticsRepository = AnalyticsFileRepository(appContext)
    val mediaRepository = StationMediaRepository(appContext)
    val pdfReportGenerator = WindPdfReportGenerator(appContext)
    val themeStore = ThemePreferencesStore(appContext)
    val resourceMonitor = DeviceResourceMonitor(appContext)

    init {
        // Сповіщення підписується на потік подій до запуску опитування,
        // щоб не втратити перше відхилення телеметрії.
        alertNotifier.start()
        sensorRepository.start()
        ScadaWorkScheduler.ensurePeriodic(appContext)
    }

    companion object {
        @Volatile
        private var INSTANCE: AppContainer? = null

        fun get(context: Context): AppContainer =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppContainer(context).also { INSTANCE = it }
            }
    }
}
