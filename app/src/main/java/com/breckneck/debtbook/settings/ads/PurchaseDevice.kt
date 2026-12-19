package com.breckneck.debtbook.settings.ads

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONObject

internal data class ActivatedDevice(val slot: String, val model: String, val activatedAt: Long)
internal data class TransferOptions(val devices: List<ActivatedDevice>, val retryAt: Long)

internal class TransferRequired(val options: TransferOptions) : IOException("Device limit reached")

// Distinct product namespaces. Never use an advertising identifier or depend on analytics.
internal enum class DeviceProduct(val namespace: String, val transferScreen: String) {
    ADS("remove-ads", "purchase_transfer"), PLUS("plus", "plus_transfer"),
}

internal fun purchaseDeviceHash(androidId: String, product: DeviceProduct = DeviceProduct.ADS): String {
    val digest = MessageDigest.getInstance("SHA-256").digest("aftersum:${product.namespace}:v1:$androidId".toByteArray())
    return digest.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

@SuppressLint("HardwareIds") // The same Android profile must keep its slot across reinstalls.
internal fun purchaseDevice(context: Context, product: DeviceProduct = DeviceProduct.ADS): JSONObject {
    val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
    if (id.isNullOrBlank()) throw IOException("Device ID unavailable")
    return JSONObject()
        .put("hash", purchaseDeviceHash(id, product))
        .put("model", Build.MODEL.trim().take(80).ifBlank { "Android" })
}

// Never display a minute in which the server would still reject the transfer.
internal fun nextTransferMinute(millis: Long) = (millis + 59_999L) / 60_000L * 60_000L

internal fun readTransferOptions(body: JSONObject): TransferOptions {
    val devices = body.getJSONArray("devices")
    if (devices.length() !in 1..2) throw CheckoutRequestException(CheckoutError.InvalidResponse)
    val slots = List(devices.length()) { index ->
        val device = devices.getJSONObject(index)
        ActivatedDevice(device.getString("slot"), device.getString("model"), device.getLong("activatedAt") * 1000)
    }
    return TransferOptions(slots, body.getLong("retryAt") * 1000)
}
