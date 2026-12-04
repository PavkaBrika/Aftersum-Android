package com.breckneck.debtbook.core.notice

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

internal class EmergencyNoticeViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("emergency_notices", Context.MODE_PRIVATE)
    private var refreshJob: Job? = null
    private val http by lazy {
        OkHttpClient.Builder()
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false)
            .apply {
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.N_MR1) {
                    addLegacyPagesTrust(application)
                }
            }
            .build()
    }

    var current by mutableStateOf<EmergencyNotice?>(null)
        private set

    fun refresh() {
        if (refreshJob?.isActive == true) return
        current = null
        refreshJob = viewModelScope.launch {
            val notice = withContext(Dispatchers.IO) { fetchNotice() }
            val dismissedIds = preferences.getStringSet(DISMISSED_IDS, emptySet()).orEmpty()
            current = notice?.takeUnless { it.id in dismissedIds }
        }
    }

    fun dismiss(id: String) {
        if (current?.id != id) return
        val dismissedIds = preferences.getStringSet(DISMISSED_IDS, emptySet()).orEmpty()
        preferences.edit { putStringSet(DISMISSED_IDS, dismissedIds + id) }
        current = null
    }

    private fun fetchNotice(): EmergencyNotice? {
        return try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val source = response.body?.source() ?: return null
                if (source.request(MAX_RESPONSE_BYTES + 1)) return null
                EmergencyNoticeConfig.read(source.readUtf8(), BuildConfig.VERSION_CODE, System.currentTimeMillis())
            }
        } catch (_: IOException) {
            null
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private companion object {
        const val DISMISSED_IDS = "dismissed_ids"
        const val MAX_RESPONSE_BYTES = 16_384L
        val request = Request.Builder()
            .url("https://pavkabrika.github.io/Aftersum-Android/notice.json")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()
    }
}

private fun OkHttpClient.Builder.addLegacyPagesTrust(context: Context) {
    // Older Android trust stores can lack the root used by GitHub Pages.
    // https://letsencrypt.org/certificates/
    val root = context.resources.openRawResource(R.raw.isrg_root_x1).use { pem ->
        CertificateFactory.getInstance("X.509").generateCertificate(pem)
    }
    val systemRoots = trustManagerFor(null).acceptedIssuers
    if (root in systemRoots) return

    val roots = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null, null)
        systemRoots.forEachIndexed { index, certificate -> setCertificateEntry("system-$index", certificate) }
        setCertificateEntry("isrg-root-x1", root)
    }
    val manager = trustManagerFor(roots)
    val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }
    sslSocketFactory(tls.socketFactory, manager)
}

private fun trustManagerFor(roots: KeyStore?): X509TrustManager =
    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
        init(roots)
    }.trustManagers.filterIsInstance<X509TrustManager>().single()
