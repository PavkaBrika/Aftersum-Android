package com.breckneck.debtbook.core.notice

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class EmergencyNoticeViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("emergency_notices", Context.MODE_PRIVATE)
    private var refreshJob: Job? = null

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
        }
    }

    private companion object {
        const val DISMISSED_IDS = "dismissed_ids"
        const val MAX_RESPONSE_BYTES = 16_384L
        val request = Request.Builder()
            .url("https://pavkabrika.github.io/Aftersum-Android/notice.json")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()
        val http = OkHttpClient.Builder()
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }
}
