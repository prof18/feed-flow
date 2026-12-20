package com.prof18.feedflow.shared.domain.network

/** Desktop has no reliable system "online" signal, so a refresh always runs as before. */
internal class DesktopNetworkConnectivity : NetworkConnectivity {
    override suspend fun isOnline(): Boolean = true
}
