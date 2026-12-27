package com.prof18.feedflow.desktop.tips

import com.prof18.feedflow.desktop.purchases.PurchaseResult
import com.prof18.feedflow.desktop.purchases.PurchaseStore
import com.prof18.feedflow.desktop.purchases.StorePackage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TipsViewModelTest {

    private val store = FakePurchaseStore()

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `tips that could not load appear after a retry`() = runTipsTest { viewModel ->
        store.packages = emptyList()
        viewModel.load()
        runCurrent()
        assertEquals(TipsState.Unavailable, viewModel.state.value)

        store.packages = listOf(smallTip, bigTip)
        viewModel.load()
        runCurrent()
        assertEquals(TipsState.Ready(listOf(smallTip, bigTip)), viewModel.state.value)
    }

    @Test
    fun `a store that never answers ends as unavailable`() = runTipsTest { viewModel ->
        store.packages = null
        viewModel.load()
        advanceTimeBy(31.seconds)

        assertEquals(TipsState.Unavailable, viewModel.state.value)
    }

    @Test
    fun `each purchase result shows its message`() = runTipsTest { viewModel ->
        viewModel.load()
        runCurrent()

        val messages = (PurchaseResult.entries - PurchaseResult.UNAVAILABLE).associateWith { result ->
            viewModel.buy(smallTip)
            runCurrent()
            store.finishPurchase(result)
            runCurrent()
            (viewModel.state.value as TipsState.Ready).message
        }

        assertEquals(
            mapOf(
                PurchaseResult.PURCHASED to TipsMessage.THANK_YOU,
                PurchaseResult.PENDING to TipsMessage.PENDING,
                PurchaseResult.CANCELLED to null,
                PurchaseResult.FAILED to TipsMessage.FAILED,
            ),
            messages,
        )
    }

    @Test
    fun `a purchase that could not start offers a retry instead of a failed tip`() = runTipsTest { viewModel ->
        viewModel.load()
        runCurrent()
        viewModel.buy(smallTip)
        runCurrent()
        store.finishPurchase(PurchaseResult.UNAVAILABLE)
        runCurrent()

        assertEquals(TipsState.Unavailable, viewModel.state.value)
    }

    @Test
    fun `a running purchase blocks another one, even when the page opens again`() = runTipsTest { viewModel ->
        viewModel.load()
        runCurrent()

        viewModel.buy(smallTip)
        runCurrent()
        viewModel.load()
        viewModel.buy(bigTip)
        runCurrent()

        assertEquals(TipsState.Ready(store.packages.orEmpty(), buyingId = smallTip.id), viewModel.state.value)
        assertEquals(listOf(smallTip.id), store.startedPurchases)
    }

    @Test
    fun `a result that arrives while the page is closed shows once when it opens again`() = runTipsTest { viewModel ->
        viewModel.load()
        runCurrent()
        viewModel.buy(smallTip)
        runCurrent()
        viewModel.onPageClosed()
        store.finishPurchase(PurchaseResult.FAILED)
        runCurrent()

        viewModel.load()
        runCurrent()
        assertEquals(TipsMessage.FAILED, (viewModel.state.value as TipsState.Ready).message)

        viewModel.onPageClosed()
        viewModel.load()
        runCurrent()
        assertEquals(null, (viewModel.state.value as TipsState.Ready).message)
    }

    private fun runTipsTest(block: suspend TestScope.(TipsViewModel) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        block(TipsViewModel(store))
    }

    private companion object {
        val smallTip = StorePackage(id = "small", title = "Nice Tip", price = "$1.99")
        val bigTip = StorePackage(id = "big", title = "Kind Tip", price = "$3.99")
    }

    /** Offers its packages only in the `support` offering. A null list never answers. */
    private class FakePurchaseStore : PurchaseStore {
        var packages: List<StorePackage>? = listOf(smallTip, bigTip)
        val startedPurchases = mutableListOf<String>()
        private var purchase = CompletableDeferred<PurchaseResult>()

        fun finishPurchase(result: PurchaseResult) {
            purchase.complete(result)
        }

        override suspend fun start() = Unit

        override suspend fun loadPackages(offeringId: String?): List<StorePackage> =
            if (offeringId == "support") packages ?: awaitCancellation() else emptyList()

        override suspend fun buy(offeringId: String?, packageId: String): PurchaseResult {
            startedPurchases += packageId
            purchase = CompletableDeferred()
            return purchase.await()
        }
    }
}
