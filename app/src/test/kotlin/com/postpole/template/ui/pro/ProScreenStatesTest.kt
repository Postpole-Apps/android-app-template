package com.postpole.template.ui.pro

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.postpole.template.R
import com.postpole.template.billing.BillingMessage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProScreenStatesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun show(
        isPro: Boolean = false,
        price: String? = null,
        pending: Boolean = false,
        unavailable: Boolean = false,
        canBuy: Boolean = true,
        onRestore: () -> Unit = {},
    ) = composeRule.setContent {
        ProContent(
            isPro = isPro,
            price = price,
            pending = pending,
            unavailable = unavailable,
            canBuy = canBuy,
            onBack = {},
            onBuy = {},
            onRestore = onRestore,
        )
    }

    private fun buyText(price: String) = string(R.string.pro_buy).replace("%1\$s", price)

    @Test
    fun loading_buttonDisabled_noUnavailableText() {
        show(price = null, unavailable = false)
        composeRule.onNodeWithText(string(R.string.pro_loading)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.pro_unavailable)).assertDoesNotExist()
    }

    @Test
    fun unavailable_showsText_andNoBuyButton() {
        show(price = null, unavailable = true)
        composeRule.onNodeWithText(string(R.string.pro_unavailable)).assertExists()
        composeRule.onNodeWithText(string(R.string.pro_loading)).assertDoesNotExist()
    }

    @Test
    fun priceKnown_isShownOnEnabledButton() {
        show(price = "$1.99")
        composeRule.onNodeWithText(buyText("$1.99")).assertIsEnabled()
        composeRule.onNodeWithText(string(R.string.pro_unavailable)).assertDoesNotExist()
    }

    @Test
    fun priceKnown_butNoActivity_buttonDisabled() {
        show(price = "$1.99", canBuy = false)
        composeRule.onNodeWithText(buyText("$1.99")).assertIsNotEnabled()
    }

    @Test
    fun priceKnown_winsOverUnavailable() {
        show(price = "$1.99", unavailable = true)
        composeRule.onNodeWithText(buyText("$1.99")).assertIsEnabled()
        composeRule.onNodeWithText(string(R.string.pro_unavailable)).assertDoesNotExist()
    }

    @Test
    fun pending_showsPendingText_andNoBuyButton() {
        show(price = "$1.99", pending = true)
        composeRule.onNodeWithText(string(R.string.pro_pending)).assertExists()
        composeRule.onNodeWithText(buyText("$1.99")).assertDoesNotExist()
    }

    @Test
    fun proActive_replacesBuyButton_andRestoreStaysReachable() {
        var restored = 0
        show(isPro = true, price = "$1.99", onRestore = { restored++ })
        composeRule.onNodeWithText(string(R.string.pro_active)).assertExists()
        composeRule.onNodeWithText(buyText("$1.99")).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pro_restore)).assertIsEnabled().performClick()
        assertEquals(1, restored)
    }

    @Test
    fun billingMessages_mapToTheirStringExactlyOnce() {
        val expected = mapOf(
            BillingMessage.PURCHASE_ERROR to R.string.pro_error_purchase,
            BillingMessage.LAUNCH_FAILED to R.string.pro_error_launch,
        )
        assertEquals(BillingMessage.entries.toSet(), expected.keys)
        BillingMessage.entries.forEach { assertEquals(expected.getValue(it), it.stringRes()) }
        val resolved = BillingMessage.entries.map { it.stringRes() }
        assertEquals(resolved.size, resolved.toSet().size)
    }
}
