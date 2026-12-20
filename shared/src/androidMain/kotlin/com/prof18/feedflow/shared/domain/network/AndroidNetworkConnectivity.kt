package com.prof18.feedflow.shared.domain.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal class AndroidNetworkConnectivity(private val context: Context) : NetworkConnectivity {
    override suspend fun isOnline(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        // Not NET_CAPABILITY_VALIDATED: validation can lag behind a working network.
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
