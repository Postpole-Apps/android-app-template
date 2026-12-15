package com.postpole.template.ui.pro

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.template.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProScreenAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun show() = composeRule.setContent {
        ProContent(
            isPro = false,
            price = "$1.99",
            pending = false,
            unavailable = false,
            canPurchase = true,
            onBack = {},
            onBuy = {},
            onRestore = {},
        )
    }

    @Test
    fun featuresTitle_isHeading() {
        show()
        composeRule.onNodeWithText(string(R.string.pro_features_title))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun clickableNodes_haveTextAndAtLeast48dp() {
        show()
        val nodes = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        nodes.forEach { node ->
            val config = node.config
            val hasText = config.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true
            val hasDescription = config.getOrNull(SemanticsProperties.ContentDescription)?.isNotEmpty() == true
            // Buttons merge their child text into the node; otherwise look at descendants.
            val childText = node.children.any {
                it.config.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true
            }
            assertTrue("Clickable node without label: $config", hasText || hasDescription || childText)
        }
        listOf(R.string.pro_restore, R.string.back).forEach {
            composeRule.onNodeWithText(string(it)).assertHeightIsAtLeast(48.dp)
        }
    }
}
