package com.breckneck.debtbook.core.notice

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class EmergencyNotice(
    val id: String,
    val title: String,
    val message: String,
    private val expiresAtMillis: Long?,
) {
    fun isCurrent(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expiresAtMillis == null || nowMillis < expiresAtMillis
}

internal object EmergencyNoticeConfig {
    private val jsonAdapter = Gson().getAdapter(JsonElement::class.java)
    private val utcTimestamp = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z")

    fun read(content: String, versionCode: Int, nowMillis: Long): EmergencyNotice? {
        return try {
            JsonReader(content.reader()).use { reader ->
                val root = jsonAdapter.read(reader) as? JsonObject ?: return null
                if (reader.peek() != JsonToken.END_DOCUMENT) return null
                val enabled = root.get("enabled") as? JsonPrimitive
                if (enabled?.isBoolean != true || !enabled.asBoolean) return null

                val minVersion = root.versionCode("minVersionCode") ?: 1
                val maxVersion = root.versionCode("maxVersionCode") ?: Int.MAX_VALUE
                if (versionCode !in minVersion..maxVersion) return null

                val id = root.text("id")?.takeIf { it.length in 1..100 } ?: return null
                val title = root.text("title")?.takeIf { it.length in 1..120 } ?: return null
                val message = root.text("message")?.takeIf { it.isNotEmpty() } ?: return null
                val expiresAt = root.get("expiresAt")?.takeUnless { it.isJsonNull }?.let {
                    readExpiry(requireNotNull(root.text("expiresAt")))
                }
                EmergencyNotice(id, title, message, expiresAt).takeIf { it.isCurrent(nowMillis) }
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.asString
        ?.trim()

    private fun JsonObject.versionCode(name: String): Int? = get(name)
        ?.takeUnless { it.isJsonNull }
        ?.let {
            require(it is JsonPrimitive && it.isNumber)
            requireNotNull(it.asString.toIntOrNull()?.takeIf { code -> code > 0 })
        }

    private fun readExpiry(value: String): Long {
        require(utcTimestamp.matches(value))
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        return requireNotNull(formatter.parse(value, ParsePosition(0))).time
    }
}
