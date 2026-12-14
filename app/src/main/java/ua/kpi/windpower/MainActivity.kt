package ua.kpi.windpower

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ua.kpi.windpower.data.notifications.AlertNotifier
import ua.kpi.windpower.di.AppContainer
import ua.kpi.windpower.navigation.Screen
import ua.kpi.windpower.ui.screens.AnalyticsFilesScreen
import ua.kpi.windpower.ui.screens.AuthProfileScreen
import ua.kpi.windpower.ui.screens.CalculatorScreen
import ua.kpi.windpower.ui.screens.ChartsScreen
import ua.kpi.windpower.ui.screens.DashboardScreen
import ua.kpi.windpower.ui.screens.DatabaseHistoryScreen
import ua.kpi.windpower.ui.screens.DeviceResourcesScreen
import ua.kpi.windpower.ui.screens.DynamicVisualsScreen
import ua.kpi.windpower.ui.screens.MediaVaultScreen
import ua.kpi.windpower.ui.screens.NotificationsScreen
import ua.kpi.windpower.ui.screens.PdfReportsScreen
import ua.kpi.windpower.ui.screens.SensorPanelScreen
import ua.kpi.windpower.ui.screens.StationDetailScreen
import ua.kpi.windpower.ui.screens.StationRegistrationScreen
import ua.kpi.windpower.ui.screens.StationsMapScreen
import ua.kpi.windpower.ui.screens.TelemetryMvvmScreen
import ua.kpi.windpower.ui.screens.TurbineFleetScreen
import ua.kpi.windpower.ui.screens.WindDetailsScreen
import ua.kpi.windpower.ui.screens.WindForecastScreen
import ua.kpi.windpower.ui.theme.WindPowerPlantTheme
import ua.kpi.windpower.ui.viewmodels.WindStationsMapViewModel

/**
 * Головна точка входу мобільного застосунку «AeroGrid 6.0 • ВЕС Моніторинг».
 *
 * Об'єднує повний функціонал практичних занять №1–27:
 * - навігацію на 19 типізованих маршрутів Jetpack Navigation Compose;
 * - SCADA-телеметрію, карти OSM, GPS, REST API, JWT, Room, сенсори, сповіщення й графіки (ПЗ №1–20);
 * - анімації та динамічну візуалізацію змін даних ВЕС (ПЗ №21);
 * - аналітику файлів CSV/JSON із фільтрацією, сортуванням і графіками (ПЗ №22);
 * - фотографії та технічні документи енергетичних об'єктів (ПЗ №23);
 * - генерацію та перегляд багатосторінкових PDF-звітів (ПЗ №24);
 * - модульні та інструментальні UI-тести (ПЗ №25);
 * - моніторинг ресурсів пристрою й динамічну адаптацію тем інтерфейсу (ПЗ №26);
 * - релізну збірку APK/AAB із keystore, build flavors та R8 (ПЗ №27).
 */
class MainActivity : ComponentActivity() {

    private val pendingRoute = mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (intent.getBooleanExtra(AlertNotifier.EXTRA_OPEN_ALERTS, false)) {
            pendingRoute.value = Screen.Alerts.route
        }

        setContent {
            val context = LocalContext.current
            val container = AppContainer.get(context)
            val themeSettings by container.themeStore.settings.collectAsState()

            WindPowerPlantTheme(
                darkTheme = themeSettings.darkTheme,
                accentPalette = themeSettings.accentPalette
            ) {
                val activeSession by container.tokenStorage.sessionFlow
                    .collectAsState(initial = null)
                val alerts by container.sensorRepository.alerts.collectAsState()
                val unresolvedAlerts = alerts.count { it.isUnresolved }
                val activeDispatcherName = activeSession?.fullName
                    ?.substringBefore(" (")
                    ?.replace("/", "-")
                    ?.trim()
                    ?.ifBlank { "Головний_Диспетчер" }
                    ?: "Головний_Диспетчер"

                val navController = rememberNavController()
                val stationsMapViewModel: WindStationsMapViewModel = viewModel()

                val pending by pendingRoute
                LaunchedEffect(pending) {
                    pending?.let { route ->
                        navController.navigate(route) { launchSingleTop = true }
                        pendingRoute.value = null
                    }
                }

                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                val bottomNavItems = listOf(
                    BottomNavigationItem(
                        route = Screen.Dashboard.route,
                        title = "Пульт",
                        icon = "⚡",
                        tag = "nav_dashboard"
                    ),
                    BottomNavigationItem(
                        route = Screen.DynamicVisuals.route,
                        title = "Динаміка",
                        icon = "✨",
                        tag = "nav_dynamic"
                    ),
                    BottomNavigationItem(
                        route = Screen.AnalyticsFiles.route,
                        title = "CSV/JSON",
                        icon = "📂",
                        tag = "nav_analytics"
                    ),
                    BottomNavigationItem(
                        route = Screen.MediaVault.route,
                        title = "Медіа",
                        icon = "🖼",
                        tag = "nav_media"
                    ),
                    BottomNavigationItem(
                        route = Screen.DeviceResources.route,
                        title = "Система",
                        icon = "⚙",
                        tag = "nav_resources"
                    )
                )

                val appTitle = if (BuildConfig.IS_DEMO_MODE) {
                    "AeroGrid 6.0 • DEMO"
                } else {
                    "AeroGrid 6.0 • ВЕС"
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = appTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            },
                            actions = {
                                TextButton(
                                    onClick = {
                                        navController.navigate(Screen.PdfReports.route) {
                                            launchSingleTop = true
                                        }
                                    },
                                    modifier = Modifier.testTag("topbar_pdf")
                                ) {
                                    Text(
                                        text = "📄 PDF",
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (currentRoute == Screen.PdfReports.route) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        navController.navigate(Screen.Alerts.route) {
                                            launchSingleTop = true
                                        }
                                    },
                                    modifier = Modifier.testTag("topbar_alerts")
                                ) {
                                    Text(
                                        text = if (unresolvedAlerts > 0) "🔔 $unresolvedAlerts" else "🔔",
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (currentRoute == Screen.Alerts.route) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 8.dp
                        ) {
                            bottomNavItems.forEach { item ->
                                val isSelected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = isSelected,
                                    onClick = {
                                        navController.navigate(item.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    modifier = Modifier.testTag(item.tag),
                                    icon = {
                                        Text(
                                            text = item.icon,
                                            fontSize = if (isSelected) 20.sp else 16.sp
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.title,
                                            fontSize = 10.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = Screen.Dashboard.route
                        ) {
                            // 1. Оперативний моніторинг і головне меню модулів
                            composable(Screen.Dashboard.route) {
                                DashboardScreen(
                                    onNavigateToFleet = { navController.navigate(Screen.Fleet.route) },
                                    onNavigateToCalculator = { navController.navigate(Screen.Calculator.route) },
                                    onNavigateToMap = { navController.navigate(Screen.StationsMap.route) },
                                    onNavigateToDatabase = { navController.navigate(Screen.DatabaseHistory.route) },
                                    onNavigateToTelemetry = { navController.navigate(Screen.ScadaMvvm.route) },
                                    onNavigateToForecast = {
                                        navController.navigate(
                                            Screen.WindForecast.createRoute(activeDispatcherName)
                                        )
                                    },
                                    onNavigateToSensors = { navController.navigate(Screen.SensorPanel.route) },
                                    onNavigateToCharts = { navController.navigate(Screen.Charts.route) },
                                    onNavigateToAlerts = { navController.navigate(Screen.Alerts.route) },
                                    onNavigateToDynamicVisuals = { navController.navigate(Screen.DynamicVisuals.route) },
                                    onNavigateToAnalyticsFiles = { navController.navigate(Screen.AnalyticsFiles.route) },
                                    onNavigateToMediaVault = { navController.navigate(Screen.MediaVault.route) },
                                    onNavigateToPdfReports = { navController.navigate(Screen.PdfReports.route) },
                                    onNavigateToDeviceResources = { navController.navigate(Screen.DeviceResources.route) },
                                    onNavigateToProfile = { navController.navigate(Screen.AuthProfile.route) }
                                )
                            }

                            // 2–14. Модулі ЛР №1–5
                            composable(Screen.ScadaMvvm.route) { TelemetryMvvmScreen() }
                            composable(Screen.StationsMap.route) {
                                StationsMapScreen(navController = navController, viewModel = stationsMapViewModel)
                            }
                            composable(
                                route = Screen.StationDetail.route,
                                arguments = listOf(navArgument("stationId") { type = NavType.IntType })
                            ) { backStackEntry ->
                                val stationId = backStackEntry.arguments?.getInt("stationId") ?: 1
                                StationDetailScreen(
                                    navController = navController,
                                    stationId = stationId,
                                    viewModel = stationsMapViewModel
                                )
                            }
                            composable(
                                route = "wind_forecast/{userName}",
                                arguments = listOf(navArgument("userName") { type = NavType.StringType })
                            ) { backStackEntry ->
                                val userName = backStackEntry.arguments?.getString("userName") ?: "Диспетчер"
                                WindForecastScreen(navController, userName)
                            }
                            composable(
                                route = "wind_details/{turbinesCount}",
                                arguments = listOf(navArgument("turbinesCount") { type = NavType.IntType })
                            ) { backStackEntry ->
                                val count = backStackEntry.arguments?.getInt("turbinesCount") ?: 6
                                WindDetailsScreen(navController, count)
                            }
                            composable(Screen.AuthProfile.route) { AuthProfileScreen() }
                            composable(Screen.DatabaseHistory.route) {
                                DatabaseHistoryScreen(
                                    onNavigateToRegisterStation = {
                                        navController.navigate(Screen.StationRegistration.route)
                                    }
                                )
                            }
                            composable(Screen.StationRegistration.route) {
                                StationRegistrationScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable(Screen.Fleet.route) {
                                TurbineFleetScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable(Screen.Calculator.route) {
                                CalculatorScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable(Screen.SensorPanel.route) {
                                SensorPanelScreen(
                                    onNavigateToAlerts = {
                                        navController.navigate(Screen.Alerts.route) { launchSingleTop = true }
                                    }
                                )
                            }
                            composable(Screen.Charts.route) { ChartsScreen() }
                            composable(Screen.Alerts.route) { NotificationsScreen() }

                            // 15. Анімація та динамічна візуалізація змін даних ВЕС (ПЗ №21)
                            composable(Screen.DynamicVisuals.route) {
                                DynamicVisualsScreen()
                            }

                            // 16. Робота з аналітичними файлами CSV та JSON (ПЗ №22)
                            composable(Screen.AnalyticsFiles.route) {
                                AnalyticsFilesScreen()
                            }

                            // 17. Фотографії та документи енергетичних об'єктів (ПЗ №23)
                            composable(Screen.MediaVault.route) {
                                MediaVaultScreen(
                                    onOpenPdfGenerator = {
                                        navController.navigate(Screen.PdfReports.route) {
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }

                            // 18. Генерація та перегляд PDF-звітів (ПЗ №24)
                            composable(Screen.PdfReports.route) {
                                PdfReportsScreen()
                            }

                            // 19. Моніторинг ресурсів пристрою, тем UI та релізних параметрів (ПЗ №26–27)
                            composable(Screen.DeviceResources.route) {
                                DeviceResourcesScreen()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(AlertNotifier.EXTRA_OPEN_ALERTS, false)) {
            pendingRoute.value = Screen.Alerts.route
        }
    }
}

private data class BottomNavigationItem(
    val route: String,
    val title: String,
    val icon: String,
    val tag: String
)
