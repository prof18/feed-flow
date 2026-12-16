package com.prof18.feedflow.shared.utils

import android.os.Looper

internal actual fun isMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()
