package com.postpole.template.di

import android.content.Context
import com.postpole.template.analytics.Analytics
import com.postpole.template.analytics.createAnalytics
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Firebase-backed analytics, in its own module so tests can replace it with `@TestInstallIn`. */
@Module
@InstallIn(SingletonComponent::class)
object AnalyticsModule {

    @Provides
    @Singleton
    fun provideAnalytics(@ApplicationContext context: Context): Analytics = createAnalytics(context)
}
