package com.postpole.template.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.core.R as CoreR
import com.postpole.template.R
import com.postpole.template.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun showContent(isPro: Boolean = false, privacyOptionsRequired: Boolean = false) =
        composeRule.setContent {
            SettingsContent(
                isPro = isPro,
                themeMode = ThemeMode.SYSTEM,
                dynamicColor = false,
                currency = "USD",
                privacyOptionsRequired = privacyOptionsRequired,
                onBack = {},
                onOpenPro = {},
                onThemeClick = {},
                onDynamicColorChange = {},
                onCurrencyClick = {},
                onExportJson = {},
                onImportJson = {},
                onExportCsv = {},
                onRestore = {},
                onPrivacyOptions = {},
            )
        }

    @Test
    fun themeDialog_selectsMode_andCloses() {
        val selected = mutableListOf<ThemeMode>()
        composeRule.setContent {
            var show by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            SettingsDialogs(
                showTheme = show,
                onDismissTheme = { show = false },
                themeMode = ThemeMode.SYSTEM,
                onThemeSelected = { selected += it },
                showCurrency = false,
                onDismissCurrency = {},
                currency = null,
                onCurrencySelected = {},
                pendingImport = null,
                onDismissImport = {},
                onConfirmImport = {},
            )
        }
        composeRule.onNodeWithText(string(R.string.theme_dark)).assertExists().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ThemeMode.DARK), selected)
    }

    @Test
    fun themeDialog_closesAfterSelection() {
        var shown = true
        composeRule.setContent {
            var show by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            shown = show
            SettingsDialogs(
                showTheme = show,
                onDismissTheme = { show = false },
                themeMode = ThemeMode.SYSTEM,
                onThemeSelected = {},
                showCurrency = false,
                onDismissCurrency = {},
                currency = null,
                onCurrencySelected = {},
                pendingImport = null,
                onDismissImport = {},
                onConfirmImport = {},
            )
        }
        composeRule.onNodeWithText(string(R.string.theme_light)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.theme_light)).assertDoesNotExist()
        assertTrue(!shown)
    }

    @Test
    fun importConfirmation_cancelLeavesDataUnchanged() {
        var confirmed = false
        lateinit var state: SettingsDialogState
        composeRule.setContent {
            state = rememberSettingsDialogState()
            SettingsDialogs(
                showTheme = false,
                onDismissTheme = {},
                themeMode = ThemeMode.SYSTEM,
                onThemeSelected = {},
                showCurrency = false,
                onDismissCurrency = {},
                currency = null,
                onCurrencySelected = {},
                pendingImport = state.pendingImport,
                onDismissImport = { state.pendingImport = null },
                onConfirmImport = { confirmed = true },
            )
        }
        composeRule.runOnIdle { state.pendingImport = "content://backup" }
        composeRule.onNodeWithText(string(R.string.backup_import_confirm_title)).assertExists()
        composeRule.onNodeWithText(string(R.string.cancel)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.backup_import_confirm_title)).assertDoesNotExist()
        assertTrue("Cancel must not import", !confirmed)
    }

    @Test
    fun importConfirmation_confirmImportsPickedFile() {
        val imported = mutableListOf<String>()
        composeRule.setContent {
            SettingsDialogs(
                showTheme = false,
                onDismissTheme = {},
                themeMode = ThemeMode.SYSTEM,
                onThemeSelected = {},
                showCurrency = false,
                onDismissCurrency = {},
                currency = null,
                onCurrencySelected = {},
                pendingImport = "content://backup",
                onDismissImport = {},
                onConfirmImport = { imported += it },
            )
        }
        composeRule.onNodeWithText(string(R.string.backup_import_confirm_action)).performClick()
        assertEquals(listOf("content://backup"), imported)
    }

    @Test
    fun importConfirmation_survivesRotation() {
        val restorer = StateRestorationTester(composeRule)
        lateinit var state: SettingsDialogState
        restorer.setContent {
            state = rememberSettingsDialogState()
            SettingsDialogs(
                showTheme = false,
                onDismissTheme = {},
                themeMode = ThemeMode.SYSTEM,
                onThemeSelected = {},
                showCurrency = false,
                onDismissCurrency = {},
                currency = null,
                onCurrencySelected = {},
                pendingImport = state.pendingImport,
                onDismissImport = { state.pendingImport = null },
                onConfirmImport = {},
            )
        }
        composeRule.runOnIdle { state.pendingImport = "content://backup" }
        composeRule.onNodeWithText(string(R.string.backup_import_confirm_title)).assertExists()

        restorer.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(string(R.string.backup_import_confirm_title)).assertExists()
        composeRule.runOnIdle { assertEquals("content://backup", state.pendingImport) }
    }

    @Test
    fun proRow_showsUpgradeWhenNotPro() {
        showContent(isPro = false)
        composeRule.onNodeWithText(string(R.string.upgrade_to_pro)).assertExists()
        composeRule.onNodeWithText(string(R.string.pro_active)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pro_restore)).assertExists()
    }

    @Test
    fun proRow_showsActiveWhenPro() {
        showContent(isPro = true)
        composeRule.onNodeWithText(string(R.string.pro_active)).assertExists()
        composeRule.onNodeWithText(string(R.string.upgrade_to_pro)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pro_restore)).assertExists()
    }

    @Test
    fun privacyOptionsRow_shownOnlyWhenRequired() {
        showContent(privacyOptionsRequired = true)
        composeRule.onNodeWithText(string(CoreR.string.core_privacy_options)).assertExists()
    }

    @Test
    fun privacyOptionsRow_hiddenWhenNotRequired() {
        showContent(privacyOptionsRequired = false)
        composeRule.onNodeWithText(string(CoreR.string.core_privacy_options)).assertDoesNotExist()
    }

    @Test
    fun clickableRows_haveAtLeast48dpTouchTarget() {
        showContent(isPro = false, privacyOptionsRequired = true)
        listOf(
            string(R.string.settings_theme),
            string(R.string.settings_currency),
            string(R.string.backup_export_json),
            string(R.string.backup_import_json),
            string(R.string.backup_export_csv),
            string(R.string.upgrade_to_pro),
            string(R.string.pro_restore),
            string(CoreR.string.core_privacy_options),
            string(R.string.settings_privacy_policy),
            string(R.string.settings_feedback),
        ).forEach { label ->
            composeRule.onNodeWithText(label).assertHasClickAction().assertHeightIsAtLeast(48.dp)
        }
    }
}
