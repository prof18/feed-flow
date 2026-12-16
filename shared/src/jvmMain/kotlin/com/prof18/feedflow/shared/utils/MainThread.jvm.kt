package com.prof18.feedflow.shared.utils

import java.awt.EventQueue

internal actual fun isMainThread(): Boolean = EventQueue.isDispatchThread()
