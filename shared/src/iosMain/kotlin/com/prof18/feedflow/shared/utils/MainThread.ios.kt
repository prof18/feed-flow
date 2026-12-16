package com.prof18.feedflow.shared.utils

import platform.Foundation.NSThread

internal actual fun isMainThread(): Boolean = NSThread.isMainThread
