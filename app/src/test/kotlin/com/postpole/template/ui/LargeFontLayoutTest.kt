package com.postpole.template.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.postpole.template.R
import com.postpole.template.data.Item
import com.postpole.template.data.ThemeMode
import com.postpole.template.ui.home.HomeContent
import com.postpole.template.ui.pro.ProContent
import com.postpole.template.ui.settings.SettingsContent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders Home, Settings and Pro at normal and 200% font scale and checks key content is reachable. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LargeFontLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

    private fun show(fontScale: Float, content: @Composable () -> Unit) = composeRule.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) { content() }
    }

    private fun SemanticsNodeInteraction.assertReachable() {
        performScrollTo()
        assertIsDisplayed()
    }

    private fun checkHome(fontScale: Float) {
        show(fontScale) {
            HomeContent(
                items = listOf(Item(id = 1, title = "Milk", createdAt = 0L)),
                onOpenSettings = {},
                onOpenPro = {},
                onAddItem = {},
            )
        }
        composeRule.onNodeWithText(string(R.string.nav_pro)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.nav_settings)).assertIsDisplayed()
        composeRule.onNodeWithText("Milk").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.add_item)).assertIsDisplayed()
    }

    private fun checkHomeEmpty(fontScale: Float) {
        show(fontScale) {
            HomeContent(items = emptyList(), onOpenSettings = {}, onOpenPro = {}, onAddItem = {})
        }
        composeRule.onNodeWithText(string(R.string.empty_items)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.add_item)).assertIsDisplayed()
    }

    private fun checkSettings(fontScale: Float) {
        show(fontScale) {
            SettingsContent(
                isPro = false,
                themeMode = ThemeMode.SYSTEM,
                dynamicColor = false,
                currency = "USD",
                privacyOptionsRequired = true,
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
        composeRule.onNodeWithText(string(R.string.back)).assertIsDisplayed()
        listOf(
            R.string.settings_theme,
            R.string.settings_currency,
            R.string.backup_export_json,
            R.string.backup_import_json,
            R.string.backup_export_csv,
            R.string.upgrade_to_pro,
            R.string.pro_restore,
            R.string.settings_version,
            R.string.settings_privacy_policy,
            R.string.settings_feedback,
        ).forEach { composeRule.onNodeWithText(string(it)).assertReachable() }
    }

    private fun checkPro(fontScale: Float) {
        show(fontScale) {
            ProContent(
                isPro = false,
                price = "$1.99",
                pending = false,
                unavailable = false,
                canBuy = true,
                onBack = {},
                onBuy = {},
                onRestore = {},
            )
        }
        composeRule.onNodeWithText(string(R.string.back)).assertIsDisplayed()
        listOf(R.string.pro_features_title, R.string.pro_feature_1, R.string.pro_feature_2, R.string.pro_feature_3)
            .forEach { composeRule.onNodeWithText(string(it), substring = true).assertReachable() }
        composeRule.onNodeWithText(string(R.string.pro_buy, "$1.99")).assertReachable()
        composeRule.onNodeWithText(string(R.string.pro_restore)).assertReachable()
    }

    @Test fun home_normalFont() = checkHome(1f)
    @Test fun home_largeFont() = checkHome(2f)
    @Test fun homeEmpty_normalFont() = checkHomeEmpty(1f)
    @Test fun homeEmpty_largeFont() = checkHomeEmpty(2f)
    @Test fun settings_normalFont() = checkSettings(1f)
    @Test fun settings_largeFont() = checkSettings(2f)
    @Test fun pro_normalFont() = checkPro(1f)
    @Test fun pro_largeFont() = checkPro(2f)
}
