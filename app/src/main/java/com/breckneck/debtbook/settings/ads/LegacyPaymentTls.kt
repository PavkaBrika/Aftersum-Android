package com.breckneck.debtbook.settings.ads

import java.io.IOException
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

internal fun legacyPaymentSocketFactory(rootCertificate: InputStream): SSLSocketFactory = try {
    val systemTrustManager = x509TrustManager(null)
    val letsEncryptRoot = CertificateFactory.getInstance("X.509").generateCertificate(rootCertificate)
    val paymentTrustStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null, null)
        setCertificateEntry("isrg-root-x1", letsEncryptRoot)
    }
    val paymentTrustManager = x509TrustManager(paymentTrustStore)
    val trustManager = object : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            // ISRG Root X1 first shipped with Android 7.1.1.
            try {
                systemTrustManager.checkServerTrusted(chain, authType)
            } catch (_: CertificateException) {
                paymentTrustManager.checkServerTrusted(chain, authType)
            }
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
            systemTrustManager.checkClientTrusted(chain, authType)
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            systemTrustManager.acceptedIssuers + paymentTrustManager.acceptedIssuers
    }
    SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }.socketFactory
} catch (error: GeneralSecurityException) {
    throw IOException("Could not initialize payment TLS", error)
}

private fun x509TrustManager(store: KeyStore?): X509TrustManager =
    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
        init(store)
    }.trustManagers.filterIsInstance<X509TrustManager>().single()
