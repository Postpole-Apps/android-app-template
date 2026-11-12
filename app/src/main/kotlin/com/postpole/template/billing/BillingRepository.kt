package com.postpole.template.billing

import android.app.Activity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the Pro entitlement. [isPro] is cached in DataStore for instant startup but is
 * reconciled with Play on every connect, so refunds/revocations remove access.
 */
class BillingRepository(
    private val gateway: BillingGateway,
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope,
    private val maxConnectAttempts: Int = 5,
    private val initialBackoffMs: Long = 1_000,
) {
    val isPro: StateFlow<Boolean> = dataStore.data
        .map { it[IS_PRO] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val _price = MutableStateFlow<String?>(null)

    /** Localized price from ProductDetails, null until loaded. */
    val price: StateFlow<String?> = _price.asStateFlow()

    private val _pending = MutableStateFlow(false)

    /** True while a purchase is PENDING (not yet paid); Pro is not granted. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    private val refreshLock = Mutex()
    private var started = false

    /** Call once at app start. Connects, loads product, restores purchases. */
    fun start() {
        if (started) return
        started = true
        scope.launch { gateway.updates.collect(::onUpdate) }
        scope.launch { gateway.disconnects.collect { refresh() } }
        scope.launch { refresh() }
    }

    /** Reconnects if needed, then re-queries product details and owned purchases. */
    suspend fun refresh(): Boolean = refreshLock.withLock {
        if (!connectWithRetry()) return false
        gateway.queryProduct()?.let { _price.value = it.formattedPrice }
        val owned = gateway.queryPurchases() ?: return false
        applyPurchases(owned, revokeIfAbsent = true)
        true
    }

    /** User-initiated restore. */
    suspend fun restore(): Boolean = refresh()

    fun launchPurchase(activity: Activity): Boolean = gateway.launchPurchase(activity)

    private suspend fun onUpdate(update: PurchaseUpdate) {
        when (update) {
            is PurchaseUpdate.Purchases -> applyPurchases(update.purchases, revokeIfAbsent = false)
            PurchaseUpdate.AlreadyOwned -> refresh()
            PurchaseUpdate.Canceled, is PurchaseUpdate.Error -> Unit
        }
    }

    private suspend fun applyPurchases(purchases: List<OwnedPurchase>, revokeIfAbsent: Boolean) {
        val purchased = purchases.filter { it.status == PurchaseStatus.PURCHASED }
        _pending.value = purchased.isEmpty() && purchases.any { it.status == PurchaseStatus.PENDING }
        if (purchased.isNotEmpty()) {
            setPro(true)
            // A failed acknowledge is retried on the next connect (the purchase is returned again).
            purchased.filter { !it.acknowledged }.forEach { gateway.acknowledge(it.token) }
        } else if (revokeIfAbsent) {
            setPro(false)
        }
    }

    private suspend fun connectWithRetry(): Boolean {
        var backoff = initialBackoffMs
        repeat(maxConnectAttempts) { attempt ->
            if (gateway.connect()) return true
            if (attempt < maxConnectAttempts - 1) {
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF_MS)
            }
        }
        return false
    }

    private suspend fun setPro(value: Boolean) {
        dataStore.edit { it[IS_PRO] = value }
    }

    private companion object {
        val IS_PRO = booleanPreferencesKey("is_pro")
        const val MAX_BACKOFF_MS = 15_000L
    }
}
