package com.postpole.template.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Play In-App Update, flexible flow: checks once per [check] call, downloads in the background and
 * exposes [readyToInstall] so the UI can offer a restart. Never throws into the app: failures go to
 * [onError]. A null [gateway] means Play's update manager is unavailable.
 */
class InAppUpdate(
    private val gateway: UpdateGateway?,
    private val scope: CoroutineScope,
    private val onError: (Throwable) -> Unit = {},
) {
    private val _readyToInstall = MutableStateFlow(false)
    val readyToInstall: StateFlow<Boolean> = _readyToInstall.asStateFlow()

    private val released = AtomicBoolean(false)

    /** Starts a flexible update if one is available, or surfaces an already-downloaded one. */
    fun check() {
        val g = gateway
        if (g == null) {
            onError(IllegalStateException("In-app update gateway unavailable"))
            return
        }
        scope.launch {
            try {
                g.registerListener { _readyToInstall.value = true }
                when (g.check()) {
                    UpdateStatus.DOWNLOADED -> _readyToInstall.value = true
                    UpdateStatus.AVAILABLE -> g.startFlexibleUpdate()
                    UpdateStatus.NONE -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
        }
    }

    fun completeUpdate() {
        try {
            gateway?.completeUpdate()
        } catch (e: Exception) {
            onError(e)
        }
    }

    /** Unregisters the install listener; safe to call more than once. */
    fun release() {
        if (!released.compareAndSet(false, true)) return
        try {
            gateway?.unregisterListener()
        } catch (e: Exception) {
            onError(e)
        }
    }
}
