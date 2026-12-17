package com.prof18.feedflow.feedsync.networkcore

import java.security.cert.CertificateException
import javax.net.ssl.SSLPeerUnverifiedException

internal actual fun Throwable.isUntrustedCertificateError(): Boolean =
    generateSequence(this) { it.cause }.any { it is CertificateException || it is SSLPeerUnverifiedException }
