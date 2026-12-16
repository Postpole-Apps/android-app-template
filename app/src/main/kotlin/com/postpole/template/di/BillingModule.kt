package com.postpole.template.di

import android.content.Context
import com.postpole.template.billing.BillingGateway
import com.postpole.template.billing.PlayBillingGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Play Billing client, in its own module so tests can replace it with `@TestInstallIn`. */
@Module
@InstallIn(SingletonComponent::class)
object BillingModule {

    @Provides
    @Singleton
    fun provideBillingGateway(@ApplicationContext context: Context): BillingGateway =
        PlayBillingGateway(context)
}
