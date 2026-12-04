package com.postpole.template.ui.pro

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.postpole.template.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private val lockedText get() = string(R.string.pro_locked)
    private val upgradeText get() = string(R.string.upgrade_to_pro)

    @Test
    fun free_showsDefaultLockAndDoesNotComposeContent() {
        var contentComposed = false
        composeRule.setContent {
            ProGate(isPro = false, onUpgrade = {}) {
                contentComposed = true
                Text("pro content")
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(lockedText).assertExists()
        composeRule.onNodeWithText(upgradeText).assertExists()
        composeRule.onNodeWithText("pro content").assertDoesNotExist()
        assertFalse(contentComposed)
    }

    @Test
    fun pro_showsContentWithoutLockOrUpgrade() {
        composeRule.setContent {
            ProGate(isPro = true, onUpgrade = {}) { Text("pro content") }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("pro content").assertExists()
        composeRule.onNodeWithText(lockedText).assertDoesNotExist()
        composeRule.onNodeWithText(upgradeText).assertDoesNotExist()
    }

    @Test
    fun upgradeClick_invokesOnUpgradeOnce() {
        var upgrades = 0
        composeRule.setContent {
            ProGate(isPro = false, onUpgrade = { upgrades++ }) { Text("pro content") }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(upgradeText).performClick()
        composeRule.waitForIdle()

        assertEquals(1, upgrades)
    }

    @Test
    fun customLocked_replacesDefaultLock() {
        composeRule.setContent {
            ProGate(
                isPro = false,
                onUpgrade = {},
                locked = { Text("custom lock") },
            ) { Text("pro content") }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("custom lock").assertExists()
        composeRule.onNodeWithText(lockedText).assertDoesNotExist()
        composeRule.onNodeWithText(upgradeText).assertDoesNotExist()
        composeRule.onNodeWithText("pro content").assertDoesNotExist()
    }

    @Test
    fun flippingIsPro_swapsLockForContent() {
        var isPro by mutableStateOf(false)
        composeRule.setContent {
            ProGate(isPro = isPro, onUpgrade = {}) { Text("pro content") }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(lockedText).assertExists()
        composeRule.onNodeWithText("pro content").assertDoesNotExist()

        isPro = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("pro content").assertExists()
        composeRule.onNodeWithText(lockedText).assertDoesNotExist()
        composeRule.onNodeWithText(upgradeText).assertDoesNotExist()
    }
}
