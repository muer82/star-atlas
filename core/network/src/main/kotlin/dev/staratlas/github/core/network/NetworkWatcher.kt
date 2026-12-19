package dev.staratlas.github.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Debounced default-network watcher. The first callback is treated as the startup baseline so the
 * warm-up probe is not duplicated; later network/validation changes trigger re-probing.
 */
class NetworkWatcher(
    context: Context,
    private val scope: CoroutineScope,
    private val onChange: () -> Unit,
) {
    private val connectivityManager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    // Android emits onAvailable + onCapabilitiesChanged (and sometimes onLost for a switching
    // network) during registration. Treat callbacks in this short window as the startup baseline so
    // they never trigger a second probe right after the warm-up probe.
    private val startupDeadline = SystemClock.uptimeMillis() + 1_500L
    private var wasValidated = false
    private var scheduled: Job? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!inStartupWindow()) schedule()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (inStartupWindow()) {
                wasValidated = validated
                return
            } else if (validated != wasValidated) {
                wasValidated = validated
                schedule()
            }
        }

        override fun onLost(network: Network) {
            if (!inStartupWindow()) {
                wasValidated = false
                schedule()
            }
        }
    }

    fun start() {
        try {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // A missing callback capability must not crash the app; manual refresh still works.
        }
    }

    private fun schedule() {
        scheduled?.cancel()
        scheduled = scope.launch {
            delay(900)
            onChange()
        }
    }

    private fun inStartupWindow(): Boolean = SystemClock.uptimeMillis() < startupDeadline
}
