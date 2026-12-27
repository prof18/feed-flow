package com.prof18.feedflow.desktop.purchases

/** In-app purchases of the Mac App Store build. A null offering means RevenueCat's current one. */
internal interface PurchaseStore {
    suspend fun start()
    suspend fun loadPackages(offeringId: String?): List<StorePackage>
    suspend fun buy(offeringId: String?, packageId: String): PurchaseResult
}

internal data class StorePackage(val id: String, val title: String, val price: String)

internal enum class PurchaseResult {
    PURCHASED,
    PENDING,
    CANCELLED,

    /** The purchase never started, so nothing was charged. */
    UNAVAILABLE,

    /** Something went wrong, possibly after the App Store took the payment. */
    FAILED,
}
