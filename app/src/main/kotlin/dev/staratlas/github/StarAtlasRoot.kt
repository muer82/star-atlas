package dev.staratlas.github

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Base64
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.staratlas.github.core.data.AppSettings
import dev.staratlas.github.core.data.ThemeMode
import dev.staratlas.github.core.designsystem.StarAtlasTheme
import dev.staratlas.github.feature.detail.DetailScreen
import dev.staratlas.github.feature.detail.DetailViewModel
import dev.staratlas.github.feature.download.DownloadScreen
import dev.staratlas.github.feature.download.DownloadViewModel
import dev.staratlas.github.feature.feed.BrowseScreen
import dev.staratlas.github.feature.feed.BrowseViewModel
import dev.staratlas.github.feature.feed.FeedScreen
import dev.staratlas.github.feature.feed.FeedViewModel
import dev.staratlas.github.feature.onboarding.OnboardingScreen
import dev.staratlas.github.feature.onboarding.OnboardingViewModel
import dev.staratlas.github.feature.settings.AccountReposScreen
import dev.staratlas.github.feature.settings.AccountReposViewModel
import dev.staratlas.github.feature.settings.SettingsScreen
import dev.staratlas.github.feature.settings.SettingsViewModel

private const val ROUTE_ONBOARDING = "onboarding"
private const val ROUTE_HOME = "home"
private const val ROUTE_BROWSE = "browse"
private const val ROUTE_DOWNLOAD = "download"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_ACCOUNT_REPOS = "account/repos"
private const val ROUTE_DETAIL = "detail/{fullName}"
private val topLevelRoutes = setOf(ROUTE_HOME, ROUTE_BROWSE, ROUTE_DOWNLOAD, ROUTE_SETTINGS)

private data class DownloadPrefill(val url: String, val privateHint: Boolean)

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun StarAtlasRoot(container: AppContainer, initialSettings: AppSettings) {
    val settings by container.settingsStore.state.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (settings.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }
    StarAtlasTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
        SystemBarsEffect(darkTheme = darkTheme)
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route
        var downloadPrefill by remember { mutableStateOf<DownloadPrefill?>(null) }

        val navigateTab: (String) -> Unit = { target ->
            navController.navigate(target) {
                popUpTo(ROUTE_HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        val openDownload: (String, Boolean) -> Unit = { url, hintPrivate ->
            downloadPrefill = DownloadPrefill(url, hintPrivate)
            navController.navigate(ROUTE_DOWNLOAD) {
                popUpTo(ROUTE_HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (currentRoute in topLevelRoutes) {
                    AtlasBottomBar(currentRoute = currentRoute, onNavigate = navigateTab)
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = if (initialSettings.onboardingCompleted) ROUTE_HOME else ROUTE_ONBOARDING,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                composable(ROUTE_ONBOARDING) {
                    val vm: OnboardingViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                OnboardingViewModel(
                                    connectivityProbe = container.connectivityProbe,
                                    acceleratorManager = container.acceleratorManager,
                                    preferenceRepository = container.preferenceRepository,
                                    settingsStore = container.settingsStore,
                                )
                            }
                        },
                    )
                    OnboardingScreen(
                        viewModel = vm,
                        onFinished = {
                            navController.navigate(ROUTE_HOME) {
                                popUpTo(ROUTE_ONBOARDING) { inclusive = true }
                            }
                        },
                    )
                }

                composable(ROUTE_HOME) {
                    val vm: FeedViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                FeedViewModel(
                                    contentRepository = container.contentRepository,
                                    preferenceRepository = container.preferenceRepository,
                                    rateLimitFlow = container.requestExecutor.rateLimit,
                                )
                            }
                        },
                    )
                    FeedScreen(
                        viewModel = vm,
                        onOpenRepo = { fullName -> navController.navigate("detail/${encodeArg(fullName)}") },
                    )
                }

                composable(ROUTE_BROWSE) {
                    val vm: BrowseViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                BrowseViewModel(
                                    contentRepository = container.contentRepository,
                                    preferenceRepository = container.preferenceRepository,
                                    rateLimitFlow = container.requestExecutor.rateLimit,
                                )
                            }
                        },
                    )
                    BrowseScreen(
                        viewModel = vm,
                        onOpenRepo = { fullName -> navController.navigate("detail/${encodeArg(fullName)}") },
                    )
                }

                composable(ROUTE_DOWNLOAD) {
                    val vm: DownloadViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                DownloadViewModel(
                                    contentRepository = container.contentRepository,
                                    acceleratorManager = container.acceleratorManager,
                                    preferenceRepository = container.preferenceRepository,
                                    settingsStore = container.settingsStore,
                                    authRepository = container.authRepository,
                                    conversionService = container.conversionService,
                                )
                            }
                        },
                    )
                    LaunchedEffect(downloadPrefill) {
                        downloadPrefill?.let { prefill ->
                            vm.applyPrefill(prefill.url, prefill.privateHint)
                            downloadPrefill = null
                        }
                    }
                    DownloadScreen(
                        viewModel = vm,
                        onOpenSettings = { navigateTab(ROUTE_SETTINGS) },
                    )
                }

                composable(ROUTE_SETTINGS) {
                    val vm: SettingsViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                SettingsViewModel(
                                    settingsStore = container.settingsStore,
                                    preferenceRepository = container.preferenceRepository,
                                    acceleratorManager = container.acceleratorManager,
                                    connectivityProbe = container.connectivityProbe,
                                    authRepository = container.authRepository,
                                )
                            }
                        },
                    )
                    SettingsScreen(
                        viewModel = vm,
                        onOpenRepos = { navController.navigate(ROUTE_ACCOUNT_REPOS) },
                    )
                }

                composable(ROUTE_ACCOUNT_REPOS) {
                    val vm: AccountReposViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer { AccountReposViewModel(container.authRepository) }
                        },
                    )
                    AccountReposScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onOpenDownload = { url, hintPrivate -> openDownload(url, hintPrivate) },
                        onOpenDetail = { fullName -> navController.navigate("detail/${encodeArg(fullName)}") },
                    )
                }

                composable(ROUTE_DETAIL) { entry ->
                    val encoded = entry.arguments?.getString("fullName").orEmpty()
                    val fullName = decodeArg(encoded)
                    val vm: DetailViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                DetailViewModel(
                                    fullName = fullName,
                                    contentRepository = container.contentRepository,
                                    preferenceRepository = container.preferenceRepository,
                                )
                            }
                        },
                    )
                    DetailScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onOpenDownload = { url -> openDownload(url, false) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AtlasBottomBar(currentRoute: String?, onNavigate: (String) -> Unit) {
    val tabs = remember {
        listOf(
            BottomTab(ROUTE_HOME, "首页", Icons.Rounded.Home),
            BottomTab(ROUTE_BROWSE, "发现", Icons.Rounded.Explore),
            BottomTab(ROUTE_DOWNLOAD, "加速", Icons.Rounded.SwapHoriz),
            BottomTab(ROUTE_SETTINGS, "设置", Icons.Rounded.Settings),
        )
    }
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        tabs.forEach { tab ->
            NavigationBarItem(
                selected = currentRoute == tab.route,
                onClick = { onNavigate(tab.route) },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun SystemBarsEffect(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val activity = view.context.findActivity()
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun encodeArg(value: String): String =
    Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

private fun decodeArg(value: String): String = runCatching {
    String(Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8)
}.getOrDefault("")
