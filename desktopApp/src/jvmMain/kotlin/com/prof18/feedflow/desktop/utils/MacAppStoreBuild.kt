package com.prof18.feedflow.desktop.utils

import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isMacOs

internal fun isMacAppStoreBuild(): Boolean =
    getDesktopOS().isMacOs() && System.getenv("APP_SANDBOX_CONTAINER_ID") != null
