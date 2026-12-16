package com.postpole.template

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.postpole.core.consent.ConsentManager
import com.postpole.core.consent.buildConsentRequestParameters
import com.postpole.template.analytics.Analytics
import com.postpole.template.data.ItemDao
import com.postpole.template.data.ThemeMode
import com.postpole.template.debug.DebugSeedHook
import com.postpole.template.ui.AppNavHost
import com.postpole.template.ui.MainViewModel
import com.postpole.template.ui.theme.TemplateTheme
import com.postpole.template.update.InAppUpdate
import com.postpole.template.update.PlayUpdateGateway
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    @Inject lateinit var analytics: Analytics
    @Inject lateinit var consentManager: ConsentManager
    @Inject lateinit var itemDao: ItemDao

    private lateinit var update: InAppUpdate

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        update = InAppUpdate(PlayUpdateGateway.create(this), lifecycleScope, onError = analytics::recordNonFatal)
        if (savedInstanceState == null) {
            update.check()
            // Debug builds only seed demo data (no-op in release); see docs/NEW_APP.md "Screenshots".
            lifecycleScope.launch { DebugSeedHook.onLaunch(intent, itemDao) }
        }
        // UMP consent. Never blocks the app; the form only appears where one is required.
        consentManager.gatherConsent(
            this,
            buildConsentRequestParameters(this, debugGeographyEea = BuildConfig.DEBUG && BuildConfig.UMP_DEBUG_EEA),
        )
        setContent {
            val theme by viewModel.theme.collectAsStateWithLifecycle()
            val updateReady by update.readyToInstall.collectAsStateWithLifecycle()
            var dismissed by rememberSaveable { mutableStateOf(false) }
            val dark = when (theme.mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            TemplateTheme(darkTheme = dark, dynamicColor = theme.dynamicColor) {
                AppNavHost(onScreen = { route, trigger -> viewModel.onScreen(route, trigger) })
                if (updateReady && !dismissed) {
                    AlertDialog(
                        onDismissRequest = { dismissed = true },
                        title = { Text(stringResource(R.string.update_ready_title)) },
                        text = { Text(stringResource(R.string.update_ready_message)) },
                        confirmButton = {
                            TextButton(onClick = update::completeUpdate) { Text(stringResource(R.string.update_restart)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.update_later)) }
                        },
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        update.release()
        super.onDestroy()
    }
}
