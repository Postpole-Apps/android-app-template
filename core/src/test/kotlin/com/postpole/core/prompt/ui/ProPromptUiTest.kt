package com.postpole.core.prompt.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.core.R
import com.postpole.core.prompt.ProPromptDismissMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config
import java.io.File

/** Runs every test in light and dark, at 200% font. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34])
class ProPromptUiTest(private val dark: Boolean) {

    companion object {
        @JvmStatic
        @Parameters(name = "dark={0}")
        fun themes(): List<Array<Any>> = listOf(arrayOf(false), arrayOf(true))
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // Real :core strings stand in for an app's copy, chosen so no two nodes share the same text.
    private val titleRes = R.string.core_privacy_options
    private val bodyRes = R.string.core_pro_prompt_benefit_cd // "...: %1$s", so it takes the price
    private val bodyNoPriceRes = R.string.core_privacy_options_unavailable
    private val benefitRes = R.string.core_privacy_options_summary

    private val content = ProPromptContent(
        title = titleRes,
        body = bodyRes,
        bodyNoPrice = bodyNoPriceRes,
        benefits = listOf(benefitRes),
    )

    private val dismissals = mutableListOf<ProPromptDismissMethod>()
    private var unlocks = 0

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    @Composable
    private fun Themed(body: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), content = body)
        }
    }

    private fun showSheet(price: String? = "PRICE") = rule.setContent {
        Themed { ProPromptSheet(content, price, onUnlock = { unlocks++ }, onDismiss = { dismissals += it }) }
    }

    private fun showCard(price: String? = "PRICE") = rule.setContent {
        Themed { ProPromptCard(content, price, onSeePro = { unlocks++ }, onDismiss = { dismissals += it }) }
    }

    @Test fun sheet_hasCloseAndNotNow_48dp() {
        showSheet()
        rule.onNodeWithContentDescription(string(R.string.core_pro_prompt_close_sheet_cd)).assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText(string(R.string.core_pro_prompt_not_now)).performScrollTo().assertHeightIsAtLeast(48.dp)
    }

    @Test fun sheet_ctaIsAtLeast56dp() {
        showSheet()
        rule.onNodeWithText(string(R.string.core_pro_prompt_unlock_price, "PRICE")).performScrollTo().assertHeightIsAtLeast(56.dp)
    }

    @Test fun sheet_closeLogsClose() {
        showSheet()
        rule.onNodeWithContentDescription(string(R.string.core_pro_prompt_close_sheet_cd)).performClick()
        rule.waitUntil(10_000) { dismissals.isNotEmpty() }
        assertEquals(listOf(ProPromptDismissMethod.CLOSE), dismissals)
    }

    @Test fun sheet_notNowLogsNotNow() {
        showSheet()
        rule.onNodeWithText(string(R.string.core_pro_prompt_not_now)).performScrollTo().performClick()
        rule.waitUntil(10_000) { dismissals.isNotEmpty() }
        assertEquals(listOf(ProPromptDismissMethod.NOT_NOW), dismissals)
    }

    // Not covered here: scrim tap, drag and system back all arrive through the sheet's single
    // onDismissRequest (-> SWIPE). Robolectric can't drive them into the sheet's own window, so that
    // path is verified by reading the code only (see the PR's "still unverified" list).

    @Test fun sheet_ctaCallsUnlock_withoutDismissing() {
        showSheet()
        rule.onNodeWithText(string(R.string.core_pro_prompt_unlock_price, "PRICE")).performScrollTo().performClick()
        assertEquals(1, unlocks)
        assertTrue(dismissals.isEmpty())
    }

    @Test fun sheet_scrollsAt200Percent() {
        showSheet()
        // performScrollTo throws if the node cannot be brought into view.
        rule.onNodeWithText(string(R.string.core_pro_prompt_unlock_price, "PRICE")).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(string(R.string.core_pro_prompt_not_now)).performScrollTo().assertIsDisplayed()
    }

    @Test fun sheet_noPrice_usesNoPriceString() {
        showSheet(price = null)
        rule.onNodeWithText(string(R.string.core_pro_prompt_unlock_no_price)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(string(bodyNoPriceRes)).assertExists()
        rule.onNode(hasText("PRICE", substring = true)).assertDoesNotExist()
    }

    @Test fun sheet_withPrice_showsPriceInBodyAndCta() {
        showSheet()
        rule.onNodeWithText(string(bodyRes, "PRICE")).assertExists()
    }

    @Test fun card_buttonsWrap_notClipped_at200Percent() {
        showCard()
        rule.onNodeWithText(string(R.string.core_pro_prompt_see_pro)).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText(string(R.string.core_pro_prompt_not_now)).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test fun card_closeHasContentDescription() {
        showCard()
        rule.onNodeWithContentDescription(string(R.string.core_pro_prompt_close_card_cd)).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test fun card_logsCloseNotNow_andSeeProCallsBack() {
        showCard()
        rule.onNodeWithContentDescription(string(R.string.core_pro_prompt_close_card_cd)).performClick()
        rule.onNodeWithText(string(R.string.core_pro_prompt_not_now)).performClick()
        rule.onNodeWithText(string(R.string.core_pro_prompt_see_pro)).performClick()
        assertEquals(listOf(ProPromptDismissMethod.CLOSE, ProPromptDismissMethod.NOT_NOW), dismissals)
        assertEquals(1, unlocks)
    }

    @Test fun benefitRow_mergedSemantics_readsIncludedWithPro() {
        showSheet()
        val expected = string(R.string.core_pro_prompt_benefit_cd, string(benefitRes))
        val node = rule.onNode(hasContentDescription(expected))
        node.assertExists()
        val description = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertEquals(listOf(expected), description)
        assertFalse(
            "the check icon is decorative",
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes()
                .any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Check") == true },
        )
    }

    @Test fun copy_neverContainsBannedWords() {
        val banned = Regex("offline|no ads|ad-free|limited time|% off|₹|\\$[0-9]", RegexOption.IGNORE_CASE)
        val strings = File("src/main/res").walkTopDown().filter { it.name.endsWith(".xml") }.toList()
        assertTrue("core string resources not found from ${File(".").absolutePath}", strings.isNotEmpty())
        strings.forEach { file ->
            Regex("<string[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(file.readText()).forEach {
                assertFalse("${file.name}: banned wording in '${it.groupValues[1]}'", banned.containsMatchIn(it.groupValues[1]))
            }
        }
        // And nothing in the compiled resources either.
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        listOf(
            R.string.core_pro_prompt_not_now, R.string.core_pro_prompt_see_pro, R.string.core_pro_prompt_unlock_price,
            R.string.core_pro_prompt_unlock_no_price, R.string.core_pro_prompt_close_sheet_cd,
            R.string.core_pro_prompt_close_card_cd, R.string.core_pro_prompt_benefit_cd, R.string.core_privacy_options,
            R.string.core_privacy_options_summary, R.string.core_privacy_options_unavailable,
        ).forEach { assertFalse(banned.containsMatchIn(ctx.getString(it, "x"))) }
    }
}
