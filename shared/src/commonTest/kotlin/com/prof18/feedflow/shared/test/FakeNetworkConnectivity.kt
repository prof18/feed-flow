package com.prof18.feedflow.shared.test

import com.prof18.feedflow.shared.domain.network.NetworkConnectivity

class FakeNetworkConnectivity(var online: Boolean = true) : NetworkConnectivity {
    override suspend fun isOnline(): Boolean = online
}
