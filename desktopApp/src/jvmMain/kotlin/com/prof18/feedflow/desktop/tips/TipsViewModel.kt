package com.prof18.feedflow.desktop.tips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.prof18.feedflow.desktop.purchases.PurchaseResult
import com.prof18.feedflow.desktop.purchases.PurchaseStore
import com.prof18.feedflow.desktop.purchases.StorePackage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal class TipsViewModel(private val store: PurchaseStore) : ViewModel() {

    private val mutableState = MutableStateFlow<TipsState>(TipsState.Loading)
    val state: StateFlow<TipsState> = mutableState.asStateFlow()

    private var loadJob: Job? = null

    /** Runs each time the page opens. Loaded tips stay, with a running purchase or a result nobody saw yet. */
    fun load() {
        if (state.value is TipsState.Ready || loadJob?.isActive == true) return
        mutableState.value = TipsState.Loading
        loadJob = viewModelScope.launch {
            val packages = withTimeoutOrNull(LOAD_TIMEOUT) { store.loadPackages(TIPS_OFFERING) }.orEmpty()
            mutableState.value = if (packages.isEmpty()) TipsState.Unavailable else TipsState.Ready(packages)
        }
    }

    fun buy(tip: StorePackage) {
        val ready = state.value as? TipsState.Ready ?: return
        if (ready.buyingId != null) return
        mutableState.value = ready.copy(buyingId = tip.id, message = null)
        viewModelScope.launch {
            mutableState.value = when (store.buy(TIPS_OFFERING, tip.id)) {
                PurchaseResult.PURCHASED -> ready.copy(message = TipsMessage.THANK_YOU)
                PurchaseResult.PENDING -> ready.copy(message = TipsMessage.PENDING)
                PurchaseResult.CANCELLED -> ready.copy(message = null)
                PurchaseResult.UNAVAILABLE -> TipsState.Unavailable
                PurchaseResult.FAILED -> ready.copy(message = TipsMessage.FAILED)
            }
        }
    }

    fun onPageClosed() {
        mutableState.update { if (it is TipsState.Ready) it.copy(message = null) else it }
    }

    private companion object {
        const val TIPS_OFFERING = "support"
        val LOAD_TIMEOUT = 30.seconds
    }
}

internal sealed interface TipsState {
    data object Loading : TipsState
    data object Unavailable : TipsState
    data class Ready(
        val packages: List<StorePackage>,
        val buyingId: String? = null,
        val message: TipsMessage? = null,
    ) : TipsState
}

internal enum class TipsMessage { THANK_YOU, PENDING, FAILED }
