package com.prof18.feedflow.shared.domain.network

import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_unsatisfied
import platform.darwin.dispatch_get_global_queue
import platform.posix.QOS_CLASS_UTILITY
import kotlin.coroutines.resume

internal class IosNetworkConnectivity : NetworkConnectivity {
    // Only an unsatisfied path is offline: a satisfiable one brings the network up on the first request.
    override suspend fun isOnline(): Boolean = suspendCancellableCoroutine { continuation ->
        val monitor = nw_path_monitor_create()
        nw_path_monitor_set_update_handler(monitor) { path ->
            nw_path_monitor_cancel(monitor)
            if (continuation.isActive) {
                continuation.resume(nw_path_get_status(path) != nw_path_status_unsatisfied)
            }
        }
        nw_path_monitor_set_queue(monitor, dispatch_get_global_queue(QOS_CLASS_UTILITY.toLong(), 0u))
        continuation.invokeOnCancellation { nw_path_monitor_cancel(monitor) }
        nw_path_monitor_start(monitor)
    }
}
