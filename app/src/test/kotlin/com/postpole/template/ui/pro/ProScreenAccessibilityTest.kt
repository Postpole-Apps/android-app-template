package com.postpole.template.ui.pro

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.template.R
import org.junit.Assert.assertEquals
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
            canBuy = true,
            onBack = {},
            onBuy = {},
            onRestore = {},
        )
    }

    @Test
    fun allClickableNodes_haveText() {
        show()
        val unlabelled = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter {
            !it.config.contains(SemanticsProperties.Text) &&
                !it.config.contains(SemanticsProperties.ContentDescription)
        }
        assertEquals(emptyList<Any>(), unlabelled)
    }

    @Test
    fun sectionTitle_isHeading() {
        show()
        val node = composeRule.onNodeWithText(string(R.string.pro_features_title)).fetchSemanticsNode()
        assertTrue(node.config.contains(SemanticsProperties.Heading))
    }

    @Test
    fun actions_touchBoundsAtLeast48dp() {
        show()
        composeRule.onNodeWithText(string(R.string.back)).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(string(R.string.pro_restore)).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(string(R.string.pro_buy).replace("%1\$s", "$1.99"))
            .assertHeightIsAtLeast(48.dp)
    }
}
