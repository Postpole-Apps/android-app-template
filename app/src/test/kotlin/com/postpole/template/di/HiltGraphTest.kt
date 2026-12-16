package com.postpole.template.di

import android.app.Activity
import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.postpole.template.MainActivity
import com.postpole.template.R
import com.postpole.template.analytics.Analytics
import com.postpole.template.analytics.NoOpAnalytics
import com.postpole.template.billing.BillingGateway
import com.postpole.template.billing.BillingRepository
import com.postpole.template.billing.OwnedPurchase
import com.postpole.template.billing.ProductResult
import com.postpole.template.billing.PurchaseUpdate
import com.postpole.template.data.BackupRepository
import com.postpole.template.data.SettingsRepository
import com.postpole.template.prompt.ProTriggers
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.testing.TestInstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.inject.Inject
import javax.inject.Singleton

/** Never talks to Play: reports "not connected" and no purchases. */
private class OfflineBillingGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = false
    override suspend fun queryProduct(): ProductResult = ProductResult.Failed
    override suspend fun queryPurchases(): List<OwnedPurchase>? = null
    override fun launchPurchase(activity: Activity) = false
    override suspend fun acknowledge(token: String) = false
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [BillingModule::class])
object FakeBillingModule {
    @Provides
    @Singleton
    fun provideBillingGateway(): BillingGateway = OfflineBillingGateway()
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AnalyticsModule::class])
object FakeAnalyticsModule {
    @Provides
    @Singleton
    fun provideAnalytics(): Analytics = NoOpAnalytics
}

/**
 * Launches MainActivity against the real Hilt graph (AppModule, :core bindings, Room, DataStore) with only
 * Play Billing and Firebase Analytics replaced. A missing or broken @Provides fails here, not at app launch.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HiltTestApplication::class)
class HiltGraphTest {

    private val hiltRule = HiltAndroidRule(this)
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(hiltRule).around(composeRule)

    @Inject lateinit var proTriggers: ProTriggers
    @Inject lateinit var billingRepository: BillingRepository
    @Inject lateinit var backupRepository: BackupRepository
    @Inject lateinit var settingsRepository: SettingsRepository

    @Test
    fun graphInjects_andHomeIsShown() {
        hiltRule.inject()
        val context = ApplicationProvider.getApplicationContext<Context>()
        composeRule.onNodeWithText(context.getString(R.string.empty_items)).assertExists()
        assertNotNull(proTriggers)
        assertNotNull(billingRepository)
        assertNotNull(backupRepository)
        assertNotNull(settingsRepository)
    }
}
