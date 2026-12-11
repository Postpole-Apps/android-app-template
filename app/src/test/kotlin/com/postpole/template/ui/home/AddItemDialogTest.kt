package com.postpole.template.ui.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.postpole.template.data.BackupRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddItemDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun field_doesNotGrowPastTheLimit() {
        var confirmed: String? = null
        composeRule.setContent { AddItemDialog(onDismiss = {}, onConfirm = { confirmed = it }) }

        composeRule.onNodeWithText("Title").performTextInput("a".repeat(BackupRepository.MAX_TITLE_CHARS + 100))
        composeRule.onNodeWithText("Add").performClick()

        assertEquals(BackupRepository.MAX_TITLE_CHARS, confirmed?.length)
    }

    @Test
    fun counter_showsOnlyNearTheLimit() {
        composeRule.setContent { AddItemDialog(onDismiss = {}, onConfirm = {}) }
        val max = BackupRepository.MAX_TITLE_CHARS

        composeRule.onNodeWithText("Title").performTextInput("a".repeat(10))
        composeRule.onNodeWithText("10 / $max").assertDoesNotExist()
        composeRule.onNodeWithText("Title").performTextInput("a".repeat(max))
        composeRule.onNodeWithText("$max / $max").assertExists()
    }
}
