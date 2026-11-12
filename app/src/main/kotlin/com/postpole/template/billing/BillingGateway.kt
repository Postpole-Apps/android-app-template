package com.postpole.template.billing

import android.app.Activity
import kotlinx.coroutines.flow.Flow

enum class PurchaseStatus { PURCHASED, PENDING, UNSPECIFIED }

data class OwnedPurchase(
    val token: String,
    val status: PurchaseStatus,
    val acknowledged: Boolean,
)

data class ProProduct(val formattedPrice: String)

/** Result of the purchase flow as reported by Play. */
sealed interface PurchaseUpdate {
    data class Purchases(val purchases: List<OwnedPurchase>) : PurchaseUpdate
    data object AlreadyOwned : PurchaseUpdate
    data object Canceled : PurchaseUpdate
    data class Error(val code: Int) : PurchaseUpdate
}

/** Thin seam over Play's BillingClient so [BillingRepository] can be unit tested with a fake. */
interface BillingGateway {
    val updates: Flow<PurchaseUpdate>

    /** Emits whenever the billing service connection drops. */
    val disconnects: Flow<Unit>

    /** Returns true when connected (no-op if already connected). */
    suspend fun connect(): Boolean

    suspend fun queryProduct(): ProProduct?

    /** Purchases of the Pro product currently owned, or null if the query failed. */
    suspend fun queryPurchases(): List<OwnedPurchase>?

    /** Launches the Play purchase sheet. Returns false if it could not be launched. */
    fun launchPurchase(activity: Activity): Boolean

    suspend fun acknowledge(token: String): Boolean
}
