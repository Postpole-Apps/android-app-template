package com.postpole.template.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeUpdateGateway : UpdateGateway {
    var status = UpdateStatus.NONE
    var checkError: Throwable? = null
    var registered: (() -> Unit)? = null
    var startCalls = 0
    var unregisterCalls = 0
    var completeCalls = 0

    override suspend fun check(): UpdateStatus {
        checkError?.let { throw it }
        return status
    }

    override fun startFlexibleUpdate() {
        startCalls++
    }

    override fun registerListener(onDownloaded: () -> Unit) {
        registered = onDownloaded
    }

    override fun unregisterListener() {
        unregisterCalls++
    }

    override fun completeUpdate() {
        completeCalls++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class InAppUpdateTest {
    private val errors = mutableListOf<Throwable>()

    private fun TestScope.update(gateway: UpdateGateway?) =
        InAppUpdate(gateway, TestScope(UnconfinedTestDispatcher(testScheduler)), onError = { errors += it })

    @Test
    fun noUpdate_staysNotReady_noError() = runTest {
        val gateway = FakeUpdateGateway()
        val update = update(gateway)
        update.check()
        assertFalse(update.readyToInstall.value)
        assertEquals(0, gateway.startCalls)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun availableUpdate_startsFlow_untilDownloaded() = runTest {
        val gateway = FakeUpdateGateway().apply { status = UpdateStatus.AVAILABLE }
        val update = update(gateway)
        update.check()
        assertEquals(1, gateway.startCalls)
        assertFalse(update.readyToInstall.value)
        gateway.registered!!.invoke()
        assertTrue(update.readyToInstall.value)
        update.completeUpdate()
        assertEquals(1, gateway.completeCalls)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun alreadyDownloaded_becomesReady() = runTest {
        val gateway = FakeUpdateGateway().apply { status = UpdateStatus.DOWNLOADED }
        val update = update(gateway)
        update.check()
        assertTrue(update.readyToInstall.value)
    }

    @Test
    fun gatewayThrows_reportsOnce_noCrash() = runTest {
        val boom = IllegalStateException("boom")
        val gateway = FakeUpdateGateway().apply { checkError = boom }
        val update = update(gateway)
        update.check()
        assertFalse(update.readyToInstall.value)
        assertEquals(listOf<Throwable>(boom), errors)
    }

    @Test
    fun nullGateway_reportsOnce_noCrash() = runTest {
        val update = update(null)
        update.check()
        update.completeUpdate()
        update.release()
        assertFalse(update.readyToInstall.value)
        assertEquals(1, errors.size)
    }

    @Test
    fun cancellation_isRethrown_notReported() = runTest {
        val gateway = FakeUpdateGateway().apply { checkError = CancellationException("cancelled") }
        val update = update(gateway)
        update.check()
        assertTrue(errors.isEmpty())
        assertFalse(update.readyToInstall.value)
    }

    @Test
    fun releaseTwice_unregistersOnce() = runTest {
        val gateway = FakeUpdateGateway()
        val update = update(gateway)
        update.release()
        update.release()
        assertEquals(1, gateway.unregisterCalls)
    }
}
