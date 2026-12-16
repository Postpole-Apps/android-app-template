package com.postpole.template.update

/** What a check for a flexible update found. */
enum class UpdateStatus { NONE, AVAILABLE, DOWNLOADED }

/** Thin seam over Play's AppUpdateManager so [InAppUpdate] can be unit tested with a fake. */
interface UpdateGateway {
    /** Checks Play for a flexible update. Throws on failure; cancellation must propagate. */
    suspend fun check(): UpdateStatus

    /** Starts the flexible flow for the update found by the last [check] that returned AVAILABLE. */
    fun startFlexibleUpdate()

    /** [onDownloaded] is called when a started update finishes downloading. */
    fun registerListener(onDownloaded: () -> Unit)

    fun unregisterListener()

    /** Installs the downloaded update (restarts the app). */
    fun completeUpdate()
}
