package dev.staratlas.github

import android.app.Application
import dev.staratlas.github.core.data.AppSettingsStore
import dev.staratlas.github.core.data.CacheDatabase
import dev.staratlas.github.core.data.CacheRepository
import dev.staratlas.github.core.data.ContentRepository
import dev.staratlas.github.core.data.DataStorePreferenceRepository
import dev.staratlas.github.core.data.GitHubApi
import dev.staratlas.github.core.data.GitHubAuthRepository
import dev.staratlas.github.core.data.LinkConversionService
import dev.staratlas.github.core.data.PreferenceRepository
import dev.staratlas.github.core.data.SearchThrottle
import dev.staratlas.github.core.data.SecureTokenVault
import dev.staratlas.github.core.network.AcceleratorManager
import dev.staratlas.github.core.network.AndroidConnectivityGateway
import dev.staratlas.github.core.network.ConnectivityProbe
import dev.staratlas.github.core.network.GitHubRequestExecutor
import dev.staratlas.github.core.network.HttpAcceleratorProber
import dev.staratlas.github.core.network.NetworkWatcher
import dev.staratlas.github.core.network.TokenAccess
import dev.staratlas.github.feature.download.DownloadCenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Manual dependency injection container. Keeping construction in one place makes the dependency
 * direction explicit (app -> features -> core) without an annotation-processor DI framework.
 */
class AppContainer(application: Application) {
    private val app: Application = application
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = true
        isLenient = true
    }

    private val baseHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val settingsStore = AppSettingsStore(app, applicationScope)
    val preferenceRepository: PreferenceRepository = DataStorePreferenceRepository(settingsStore, applicationScope)
    val tokenVault = SecureTokenVault(app)

    val acceleratorManager = AcceleratorManager(
        prober = HttpAcceleratorProber(baseHttpClient),
        policyStore = settingsStore,
        scope = applicationScope,
    )
    val connectivityProbe = ConnectivityProbe(
        gateway = AndroidConnectivityGateway(app, baseHttpClient),
        scope = applicationScope,
    )
    val requestExecutor = GitHubRequestExecutor(
        client = baseHttpClient,
        connectivityProbe = connectivityProbe,
        acceleratorManager = acceleratorManager,
        tokenAccess = {
            TokenAccess(
                token = tokenVault.readToken(),
                privateAccelerationEnabled = settingsStore.state.value.privateAccelerationEnabled,
            )
        },
    )
    val gitHubApi = GitHubApi(requestExecutor, json)
    val authRepository = GitHubAuthRepository(gitHubApi, tokenVault)
    val cacheDatabase: CacheDatabase = CacheDatabase.build(app)
    val cacheRepository = CacheRepository(cacheDatabase.cacheDao(), json)
    val contentRepository = ContentRepository(
        api = gitHubApi,
        cache = cacheRepository,
        throttle = SearchThrottle(),
    )
    val conversionService = LinkConversionService(acceleratorManager, authRepository)

    private val networkWatcher: NetworkWatcher = NetworkWatcher(app, applicationScope) {
        applicationScope.launch {
            runCatching {
                connectivityProbe.probe()
                acceleratorManager.resetForNetworkChange()
                acceleratorManager.probeAll(force = true)
            }
        }
    }

    init {
        // Must run before any download can be started; DownloadService.onCreate also calls this.
        DownloadCenter.initialize(app, baseHttpClient)
        networkWatcher.start()
        applicationScope.launch {
            runCatching { cacheRepository.pruneOlderThan(System.currentTimeMillis() - 7L * 86_400_000L) }
        }
    }

    /** First-run diagnostic and startup accelerator probe. Runtime results drive all routing. */
    fun warmUp() {
        applicationScope.launch {
            runCatching {
                connectivityProbe.probe()
                acceleratorManager.probeAll(force = false)
            }
        }
    }
}
