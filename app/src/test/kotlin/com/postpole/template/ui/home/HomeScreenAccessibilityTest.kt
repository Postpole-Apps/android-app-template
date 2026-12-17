package com.postpole.template.ui.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import com.postpole.template.data.BackupRepository
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertHasClickAction
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.hasClickAction
import com.postpole.template.R
import com.postpole.template.data.Item
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeScreenAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun show() = composeRule.setContent {
        HomeContent(items = emptyList(), onOpenSettings = {}, onOpenPro = {}, onAddItem = {})
    }

    @Test
    fun addAction_hasContentDescription() {
        show()
        composeRule.onNodeWithContentDescription(string(R.string.add_item)).assertExists()
    }

    @Test
    fun addDialog_fieldDoesNotGrowPastTheLimit() {
        composeRule.setContent { AddItemDialog(onDismiss = {}, onConfirm = {}) }
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("z".repeat(BackupRepository.MAX_TITLE_CHARS + 50))
        val text = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals(BackupRepository.MAX_TITLE_CHARS, text.length)
    }

    @Test
    fun addAction_touchBoundsAtLeast48dp() {
        show()
        composeRule.onNodeWithContentDescription(string(R.string.add_item))
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    private fun showWithItem() = composeRule.setContent {
        HomeContent(
            items = listOf(Item(id = 1, title = "Milk", createdAt = 0L)),
            onOpenSettings = {},
            onOpenPro = {},
            onAddItem = {},
        )
    }

    @Test
    fun deleteAction_namesTheItem_andMeets48dp() {
        showWithItem()
        val node = composeRule.onNodeWithContentDescription(string(R.string.item_delete_cd).format("Milk"))
            .assertHasClickAction()
            .fetchSemanticsNode()
        // The icon's layout may be 40dp; minimumInteractiveComponentSize expands the touch bounds.
        val density = composeRule.density.density
        val touch = node.touchBoundsInRoot
        assertTrue(touch.width / density >= 47.5f)
        assertTrue(touch.height / density >= 47.5f)
    }

    @Test
    fun tappingRow_showsPrefilledDialog_andConfirmUpdatesList() {
        composeRule.setContent {
            var items by remember { mutableStateOf(listOf(Item(id = 1, title = "Milk", createdAt = 0L))) }
            HomeContent(
                items = items,
                onOpenSettings = {},
                onOpenPro = {},
                onAddItem = {},
                onRenameItem = { item, title -> items = items.map { if (it.id == item.id) it.copy(title = title) else it } },
            )
        }
        composeRule.onNodeWithText("Milk").performClick()
        composeRule.onNodeWithText(string(R.string.edit_item)).assertExists()
        val field = composeRule.onNode(hasSetTextAction())
        assertEquals("Milk", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        field.performTextReplacement("Oat milk")
        composeRule.onNodeWithText(string(R.string.save)).performClick()
        composeRule.onNodeWithText("Oat milk").assertExists()
        composeRule.onNodeWithText(string(R.string.edit_item)).assertDoesNotExist()
    }

    @Test
    fun editDialog_cancelLeavesItemUntouched() {
        var renamed = false
        composeRule.setContent {
            HomeContent(
                items = listOf(Item(id = 1, title = "Milk", createdAt = 0L)),
                onOpenSettings = {},
                onOpenPro = {},
                onAddItem = {},
                onRenameItem = { _, _ -> renamed = true },
            )
        }
        composeRule.onNodeWithText("Milk").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Other")
        composeRule.onNodeWithText(string(R.string.cancel)).performClick()
        composeRule.onNodeWithText(string(R.string.edit_item)).assertDoesNotExist()
        composeRule.onNodeWithText("Milk").assertExists()
        assertEquals(false, renamed)
    }

    @Test
    fun allClickableNodes_haveLabelOrText() {
        showWithItem()
        val unlabelled = composeRule.onAllNodes(hasClickAction(), useUnmergedTree = false)
            .fetchSemanticsNodes()
            .filter {
                val c = it.config
                !c.contains(SemanticsProperties.ContentDescription) && !c.contains(SemanticsProperties.Text)
            }
        assertEquals(emptyList<Any>(), unlabelled)
    }

    @Test
    fun topBarActions_touchBoundsAtLeast48dp() {
        show()
        listOf(R.string.nav_pro, R.string.nav_settings).forEach {
            composeRule.onNodeWithText(string(it)).assertHeightIsAtLeast(48.dp)
        }
    }
}
