package com.prof18.feedflow.shared.domain.network

interface NetworkConnectivity {
    /** Whether the device has a network that can reach the internet right now. */
    suspend fun isOnline(): Boolean
}
