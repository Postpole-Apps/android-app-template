package com.postpole.template.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.postpole.template.analytics.Analytics
import com.postpole.template.analytics.createAnalytics
import com.google.android.ump.UserMessagingPlatform
import com.postpole.core.analytics.CoreAnalytics
import com.postpole.core.consent.AdsInitializer
import com.postpole.core.consent.ConsentManager
import com.postpole.core.consent.UmpConsentForms
import com.postpole.core.prompt.DataStoreProPromptStateStore
import com.postpole.core.prompt.ProPromptAppConfig
import com.postpole.core.prompt.ProPromptConfigSource
import com.postpole.core.prompt.ProPromptCoordinator
import com.postpole.core.prompt.ProPromptPolicy
import com.postpole.core.prompt.createProPromptConfig
import com.postpole.core.review.ReviewPolicy
import com.postpole.core.review.ReviewPrompter
import com.postpole.template.prompt.ProPrice
import com.postpole.template.prompt.ProTriggers
import com.postpole.template.prompt.TemplateProPromptConfig
import com.postpole.template.review.PaywallTracker
import com.postpole.template.review.TemplateSessionInfo
import com.postpole.template.billing.BillingGateway
import com.postpole.template.billing.BillingRepository
import com.postpole.template.billing.PlayBillingGateway
import com.postpole.template.data.AppDatabase
import com.postpole.template.data.ItemDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "app.db")
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()

    @Provides
    fun provideItemDao(db: AppDatabase): ItemDao = db.itemDao()

    @Provides
    @Singleton
    fun provideBillingGateway(@ApplicationContext context: Context): BillingGateway =
        PlayBillingGateway(context)

    @Provides
    @Singleton
    fun provideBillingRepository(
        gateway: BillingGateway,
        dataStore: DataStore<Preferences>,
        analytics: Analytics,
    ): BillingRepository = BillingRepository(
        gateway = gateway,
        dataStore = dataStore,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        analytics = analytics,
    )

    @Provides
    @Singleton
    fun provideAnalytics(@ApplicationContext context: Context): Analytics = createAnalytics(context)

    @Provides
    @Singleton
    fun provideCoreAnalytics(analytics: Analytics): CoreAnalytics = analytics

    @Provides
    @Singleton
    fun provideProPromptAppConfig(): ProPromptAppConfig = TemplateProPromptConfig

    @Provides
    @Singleton
    fun provideProPromptPolicy(dataStore: DataStore<Preferences>, app: ProPromptAppConfig): ProPromptPolicy =
        ProPromptPolicy(
            clock = System::currentTimeMillis,
            store = DataStoreProPromptStateStore(dataStore, app.triggers.map { it.id }),
            app = app,
        )

    @Provides
    @Singleton
    fun provideProTriggers(
        policy: ProPromptPolicy,
        billing: BillingRepository,
        analytics: CoreAnalytics,
    ): ProTriggers = ProTriggers(policy::qualify, billing.access, analytics)

    @Provides
    @Singleton
    fun provideProPromptConfigSource(@ApplicationContext context: Context): ProPromptConfigSource =
        createProPromptConfig(context)

    @Provides
    @Singleton
    fun provideProPromptCoordinator(
        policy: ProPromptPolicy,
        source: ProPromptConfigSource,
        analytics: CoreAnalytics,
        billing: BillingRepository,
    ): ProPromptCoordinator = ProPromptCoordinator(policy, source, analytics, billing.access)

    @Provides
    fun provideProPrice(billing: BillingRepository): ProPrice = ProPrice(billing.price)

    @Provides
    @Singleton
    fun providePaywallTracker(): PaywallTracker = PaywallTracker()

    @Provides
    @Singleton
    fun provideReviewPolicy(
        dataStore: DataStore<Preferences>,
        policy: ProPromptPolicy,
        paywall: PaywallTracker,
        analytics: CoreAnalytics,
    ): ReviewPolicy = ReviewPolicy(
        dataStore = dataStore,
        clock = System::currentTimeMillis,
        sessionInfo = TemplateSessionInfo(policy, paywall),
        analytics = analytics,
    )

    @Provides
    fun provideReviewPrompter(policy: ReviewPolicy): ReviewPrompter = policy

    /** The template has no ads, so the initializer does nothing. An app with ads wraps the Mobile Ads SDK here. */
    @Provides
    @Singleton
    fun provideConsentManager(@ApplicationContext context: Context, analytics: CoreAnalytics): ConsentManager =
        ConsentManager(
            info = UserMessagingPlatform.getConsentInformation(context),
            forms = UmpConsentForms,
            ads = AdsInitializer { },
            analytics = analytics,
        )

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }
}
