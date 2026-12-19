package dev.staratlas.github

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dev.staratlas.github.core.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as StarAtlasApplication).container
        lifecycleScope.launch {
            // Read the persisted start destination and theme before the first Compose frame, so an
            // onboarded user never sees a flash of onboarding (and a fresh install never sees Home).
            val initialSettings = withContext(Dispatchers.IO) {
                runCatching { container.settingsStore.current() }.getOrDefault(AppSettings())
            }
            setContent {
                StarAtlasRoot(container = container, initialSettings = initialSettings)
            }
        }
    }
}
