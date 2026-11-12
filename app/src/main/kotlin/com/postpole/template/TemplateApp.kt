package com.postpole.template

import android.app.Application
import com.postpole.template.billing.BillingRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TemplateApp : Application() {
    @Inject lateinit var billing: BillingRepository

    override fun onCreate() {
        super.onCreate()
        billing.start()
    }
}
