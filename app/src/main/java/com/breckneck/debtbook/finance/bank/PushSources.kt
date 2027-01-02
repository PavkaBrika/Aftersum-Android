package com.breckneck.debtbook.finance.bank

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.util.AtomicFile
import com.breckneck.debtbook.BuildConfig
import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.PushExample
import com.breckneck.deptbook.domain.bank.PushRule
import com.breckneck.deptbook.domain.bank.bankDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal fun Context.hasBankAccess(): Boolean = runCatching {
    val service = ComponentName(this, BankAlertService::class.java)
    if (Build.VERSION.SDK_INT >= 27) {
        getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(service)
    } else {
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == service } == true
    }
}.getOrDefault(false)

// Production packages only. Source URLs and evidence boundaries are recorded in push.md.
private val publisherPins = mapOf(
    "co.uk.getmondo" to setOf("41b74ab3bbf3334b156e0080eeb18a85baf43ddee497d2663b75fb5566492b35"),
    "com.nu.production" to setOf("8265616bcce367464483e8d088b833ee4247b960b46fb743ae21f20ff24be953"),
    "com.revolut.revolut" to setOf(
        "9c9be07135e972780282c2e5d27da06ecb8ee3adfc75303917ddf66d6faaefa4",
        "11f25bd63060ceb4efec487cc81f6d3dd03a75c3e9d2c5323d69559dc17f6a23",
    ),
)

internal data class PushApp(val pkg: String, val signer: String, val verified: Boolean, val label: String) {
    fun verifiedFor(account: BankAccount): Boolean = verified && when (pkg) {
        "co.uk.getmondo" -> account.bank == "gb.monzo"
        "com.nu.production" -> account.bank == "br.nubank"
        "com.revolut.revolut" -> account.bank == "gb.revolut"
        else -> BuildConfig.DEBUG && pkg == "com.breckneck.bankfixture"
    }
}

// A financial name is only a picker filter, never proof of publisher identity.
private val financial = Regex(
    "bank|banco|банк|banka|finance|финанс|wallet|карта|card|money|pay|kaspi|halyk|сбер|sber|tinkoff|втб|vtb|псб|psb|приват|privat|chase|capital.?one|wells.?fargo|barclays|starling|santander|itau|itaú|garanti|bbva|banorte|n26|dkb|hdfc|icici|sbi|rbc|ing[. ]|td canada|銀行|银行|بنك",
    RegexOption.IGNORE_CASE,
)
private val excluded = Regex("mail|browser|firefox|messag|whatsapp|telegram|viber|signal|discord|messenger|sms|chrome|outlook|skype|wechat|chat|threema|webview|яндекс браузер|почта|сообщен", RegexOption.IGNORE_CASE)

@Suppress("DEPRECATION")
internal fun Context.bankApp(pkg: String): PushApp? {
    if (pkg == packageName || pkg == Telephony.Sms.getDefaultSmsPackage(this) || excluded.containsMatchIn(pkg)) return null
    val manager = packageManager
    if (listOf("https://example.org", "sms:0", "mailto:").any { address ->
            val action = if (address.startsWith("https")) Intent.ACTION_VIEW else Intent.ACTION_SENDTO
            manager.resolveActivity(Intent(action, Uri.parse(address)).setPackage(pkg), PackageManager.MATCH_DEFAULT_ONLY) != null
        }) return null
    val info = manager.getPackageInfo(pkg, if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
    val signer = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures)
        ?.singleOrNull()?.let { bankDigest(it.toByteArray()) } ?: return null
    val label = info.applicationInfo?.loadLabel(manager)?.toString()?.take(60)?.replace(Regex("""[\p{Cf}\p{Cc}]"""), "") ?: return null
    if (excluded.containsMatchIn(label)) return null
    if (pkg !in publisherPins && !financial.containsMatchIn("$pkg $label")) return null
    val verified = signer in publisherPins[pkg].orEmpty() ||
        BuildConfig.DEBUG && pkg == "com.breckneck.bankfixture" &&
            manager.checkSignatures(pkg, packageName) == PackageManager.SIGNATURE_MATCH
    // An impostor with a known package must not even supply drafts.
    if (pkg in publisherPins && !verified) return null
    return PushApp(pkg, signer, verified, label)
}

@Suppress("DEPRECATION")
internal fun Context.bankApps(): List<PushApp> {
    val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(launch, 0).map { it.activityInfo.packageName }.distinct()
        .mapNotNull { runCatching { bankApp(it) }.getOrNull() }.sortedBy { it.label.lowercase() }
}

internal data class PushSource(
    val pkg: String,
    val signer: String,
    val account: String,
    val since: Long,
    val enabled: Boolean = true,
    val rules: List<PushRule> = emptyList(),
    val last: Long = 0L,
    val recentKeys: List<String> = emptyList(),
)

internal data class LiveExample(val sample: PushExample, val notificationKey: String, val received: Long)
internal data class PushState(val epoch: String, val sources: List<PushSource>, val gap: Boolean = false) {
    fun source(pkg: String) = sources.singleOrNull { it.pkg == pkg }
}

/** Authority, publisher pins and confirmations are device-local, even across in-app restore. */
internal object PushSources {
    private val mutable = MutableStateFlow(PushState("", emptyList()))
    val state = mutable.asStateFlow()
    private val live = MutableStateFlow<Map<String, LiveExample>>(emptyMap())
    val examples = live.asStateFlow()

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "bank-alerts-v1.json"))

    @Synchronized
    fun load(context: Context, epoch: String): PushState {
        if (mutable.value.epoch == epoch) return mutable.value
        live.value = emptyMap()
        val storage = file(context)
        val empty = PushState(epoch, emptyList())
        val loaded = runCatching {
            val json = JSONObject(storage.readFully().decodeToString())
            if (json.getString("epoch") != epoch) {
                storage.delete()
                empty
            } else PushState(epoch, json.getJSONArray("sources").mapObjects { obj ->
                val rules = obj.getJSONArray("rules").mapObjects {
                    PushRule(
                        it.getString("shape"), it.getString("anchor"), it.getBoolean("income"), it.getInt("category"),
                        it.getString("confirmation"), it.getString("value"), it.getBoolean("ready"), it.getBoolean("auto"),
                        it.getLong("time"),
                    )
                }
                val keys = obj.getJSONArray("keys")
                PushSource(
                    obj.getString("package"), obj.getString("signer"), obj.getString("account"),
                    obj.getLong("since"), obj.getBoolean("enabled"), rules, obj.getLong("last"),
                    List(keys.length()) { keys.getString(it) },
                )
            }, json.getBoolean("gap"))
        }.getOrElse { empty.copy(gap = storage.baseFile.exists()) }
        mutable.value = loaded
        return loaded
    }

    private fun <T> JSONArray.mapObjects(read: (JSONObject) -> T) = List(length()) { read(getJSONObject(it)) }

    /** Called on IO. Compare revisions inside the lock to avoid undoing pause from pending work. */
    @Synchronized
    fun update(context: Context, epoch: String, change: (PushState) -> PushState) {
        val current = mutable.value
        check(current.epoch == epoch && epoch.isNotEmpty())
        val next = change(current)
        if (next == current) return
        val json = JSONObject().put("epoch", epoch).put("gap", next.gap).put("sources", JSONArray(next.sources.map { source ->
            JSONObject().put("package", source.pkg).put("signer", source.signer).put("account", source.account)
                .put("since", source.since).put("enabled", source.enabled).put("last", source.last)
                .put("keys", JSONArray(source.recentKeys)).put("rules", JSONArray(source.rules.map { rule ->
                    JSONObject().put("shape", rule.structure).put("anchor", rule.anchor).put("income", rule.income)
                        .put("category", rule.category).put("confirmation", rule.confirmation).put("value", rule.valueDigest)
                        .put("ready", rule.ready).put("auto", rule.automatic).put("time", rule.lastChecked)
                }))
        }))
        val storage = file(context)
        val stream = storage.startWrite()
        try {
            stream.write(json.toString().encodeToByteArray())
            storage.finishWrite(stream)
        } catch (failure: Exception) {
            storage.failWrite(stream)
            throw failure
        }
        live.value = live.value.filterKeys { pkg ->
            next.source(pkg)?.let { it.enabled && it.since == current.source(pkg)?.since } == true
        }
        mutable.value = next
    }

    @Synchronized
    fun show(source: PushSource, example: LiveExample) {
        val current = mutable.value.source(source.pkg) ?: return
        if (current.enabled && current.since == source.since && current.last == example.received) {
            live.value += source.pkg to example
        }
    }

    @Synchronized
    fun expireExamples(now: Long) {
        live.value = live.value.filterValues { now - it.received in 0L until 15 * 60_000L }
    }

    @Synchronized
    fun clearExamples() { live.value = emptyMap() }
}
