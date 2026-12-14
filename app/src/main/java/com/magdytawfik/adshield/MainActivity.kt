package com.magdytawfik.adshield

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.lists.ListRepository
import com.magdytawfik.adshield.ui.AdShieldApp
import com.magdytawfik.adshield.ui.theme.AdShieldTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RootViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val lists: ListRepository
) : ViewModel() {

    val state: StateFlow<AppSettings> = settings.state

    init {
        // Build the first snapshot in the background: the UI is usable immediately and the engine
        // swaps in the compiled lists as soon as they are ready.
        viewModelScope.launch {
            lists.initialize()
            // First run: the big lists are enabled but not bundled, so pull them once in the
            // background. Blocking here would leave the app on a blank screen for a minute.
            lists.refreshMissing()
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { settings.setOnboardingDone(true) }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* the ongoing notification simply stays silent if this is denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: RootViewModel = androidx.hilt.navigation.compose.hiltViewModel()
            val state by viewModel.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.onboardingDone) {
                if (state.onboardingDone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            AdShieldTheme(themeMode = state.themeMode) {
                AdShieldApp(
                    startOnboarding = !state.onboardingDone,
                    onOnboardingDone = { viewModel.completeOnboarding() }
                )
            }
        }
    }
}
