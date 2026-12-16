package com.postpole.template.update

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Play implementation. Create before the activity is STARTED (registers an activity-result launcher). */
class PlayUpdateGateway private constructor(
    private val manager: AppUpdateManager,
    activity: ComponentActivity,
) : UpdateGateway {
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        // Declining is fine; we'll offer again on a later launch.
    }

    private var info: AppUpdateInfo? = null
    private var listener: InstallStateUpdatedListener? = null

    override suspend fun check(): UpdateStatus {
        // Not installed from Play / no Play services: expected, not worth reporting.
        val found = suspendCancellableCoroutine<AppUpdateInfo?> { cont ->
            manager.appUpdateInfo
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        } ?: return UpdateStatus.NONE
        info = found
        return when {
            found.installStatus() == InstallStatus.DOWNLOADED -> UpdateStatus.DOWNLOADED
            found.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                found.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> UpdateStatus.AVAILABLE
            else -> UpdateStatus.NONE
        }
    }

    override fun startFlexibleUpdate() {
        val i = info ?: return
        manager.startUpdateFlowForResult(i, launcher, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build())
    }

    override fun registerListener(onDownloaded: () -> Unit) {
        val l = InstallStateUpdatedListener { state ->
            if (state.installStatus() == InstallStatus.DOWNLOADED) onDownloaded()
        }
        listener = l
        manager.registerListener(l)
    }

    override fun unregisterListener() {
        listener?.let { manager.unregisterListener(it) }
        listener = null
    }

    override fun completeUpdate() {
        manager.completeUpdate()
    }

    companion object {
        /** Null when the Play manager cannot be created. */
        fun create(activity: ComponentActivity): PlayUpdateGateway? =
            runCatching { PlayUpdateGateway(AppUpdateManagerFactory.create(activity), activity) }.getOrNull()
    }
}
