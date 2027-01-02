package com.breckneck.debtbook.finance.bank

import android.content.Intent
import android.provider.Settings
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.compose.LocalActivity
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.bank.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import database.AppDataBase
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

private enum class Step(val screen: String) {
    HOME("bank_notifications"), APPS("bank_apps"), CHOOSE("bank_push_account"),
    CONSENT("bank_consent"), RULE("bank_rule_editor"), REMOVE("bank_disconnect"),
}

@Composable
internal fun BankNotifications(accounts: List<BankAccount>, onBack: () -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = LocalBankHost.current
    val settings by PushSources.state.collectAsState()
    val examples by PushSources.examples.collectAsState()
    var epoch by remember { mutableStateOf("") }
    var access by remember { mutableStateOf(context.hasBankAccess()) }
    var step by remember { mutableStateOf(Step.HOME) }
    var apps by remember { mutableStateOf<List<PushApp>?>(null) }
    var app by remember { mutableStateOf<PushApp?>(null) }
    var selected by remember { mutableStateOf<BankAccount?>(null) }
    var remove by remember { mutableStateOf<PushRule?>(null) }
    var categories by remember { mutableStateOf<List<FinanceCategory>>(emptyList()) }
    var lastFile by remember { mutableStateOf<Map<String?, Long>>(emptyMap()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = context.hasBankAccess() }
    LaunchedEffect(accounts) {
        try {
            val dao = AppDataBase(context.applicationContext).bankDao()
            val token = dao.epoch()
            withContext(Dispatchers.IO) { PushSources.load(context, token) }
            lastFile = withContext(Dispatchers.IO) {
                dao.batches().filter { it.source == "file" }.groupBy { it.accountId }
                    .mapValues { (_, files) -> files.maxOf { it.created } }
            }
            epoch = token
            categories = dao.categories().filterNot { it.archived }.map {
                FinanceCategory(it.id, it.name, FinanceCategoryState.valueOf(it.state.name),
                    it.color, it.image, preset = it.preset)
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true }
    }
    LaunchedEffect(step) {
        if (step == Step.APPS) {
            apps = null
            try {
                apps = withContext(Dispatchers.IO) { context.bankApps() }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failed = true; apps = emptyList() }
        }
    }

    fun back() {
        if (saving) return
        failed = false
        when (step) {
            Step.HOME -> onBack()
            Step.APPS, Step.REMOVE, Step.RULE -> step = Step.HOME
            Step.CHOOSE -> step = Step.APPS
            Step.CONSENT -> step = Step.CHOOSE
        }
    }

    fun openSettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure { failed = true }
    }
    fun change(requestAccess: Boolean = false, action: (PushState) -> PushState) {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    check(AppDataBase(context.applicationContext).bankDao().epoch() == epoch)
                    PushSources.update(context, epoch, action)
                }
                step = Step.HOME
                if (requestAccess && !access) openSettings()
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failed = true }
            finally { saving = false }
        }
    }
    fun update(source: PushSource, transform: (PushSource) -> PushSource?) = change { state ->
        state.copy(sources = state.sources.mapNotNull { current ->
            if (current.pkg != source.pkg) current else {
                check(current.since == source.since && current.rules == source.rules)
                transform(current)
            }
        })
    }
    val available = accounts.filterNot { it.hidden }
    val sources = settings.sources.takeIf { epoch == settings.epoch }.orEmpty()
    val source = sources.firstOrNull { it.pkg == app?.pkg }
    RouteBackHandler(enabled = host.active && (step != Step.HOME || saving)) { back() }
    AnimatedContent(step, label = "bankSource") { page ->
        val active = page == step && host.active
        CompositionLocalProvider(LocalBankHost provides host.copy(
            active = active, busy = saving, error = if (failed) R.string.error else host.error,
        )) {
            if (page == Step.RULE && app != null && selected != null && source != null) {
                RuleEditor(requireNotNull(app), requireNotNull(selected), source, examples[source.pkg], categories, ::back) { rule ->
                    update(source) { old ->
                        old.copy(rules = old.rules.filterNot { it.structure == rule.structure } + rule)
                    }
                }
            } else BankPage(stringResource(R.string.bank_push_title), page.screen, ::back) {
                when (page) {
                    Step.HOME -> {
                        item {
                            BubbleNoticeCard(stringResource(R.string.bank_push_access),
                                stringResource(R.string.bank_push_consent), icon = Icons.Outlined.Notifications)
                        }
                        if (epoch.isEmpty()) item { BubbleListProgress() }
                        if (settings.gap) item {
                            BubbleNoticeCard(stringResource(R.string.bank_push_gap), stringResource(R.string.bank_verify), action = {
                                BankButton(stringResource(R.string.confirm), "acknowledge_gap") { change { it.copy(gap = false) } }
                            })
                        }
                        if (available.isEmpty()) item {
                            BankButton(stringResource(R.string.bank_add), "add_account", onClick = onAdd)
                        } else item {
                            BankButton(stringResource(R.string.bank_push_select), "choose_app",
                                epoch.isNotEmpty()) { step = Step.APPS }
                        }
                        if (sources.isNotEmpty() || access) item {
                            BankOption(stringResource(R.string.bank_push_access), "notification_settings",
                                value = stringResource(if (access) R.string.reminder_on else R.string.reminder_off), onClick = ::openSettings)
                        }
                        if (sources.any { it.enabled }) item {
                            BankOption(stringResource(R.string.bank_push_stop), "pause_all") {
                                change { it.copy(sources = it.sources.map { row -> row.copy(enabled = false) }) }
                            }
                        }
                        sources.forEach { current ->
                            val account = available.singleOrNull { it.id == current.account }
                            item {
                                BubbleSectionTitle(account?.alias ?: stringResource(R.string.reminder_off))
                                Text(current.pkg)
                                if (current.last != 0L) Text(stringResource(R.string.bank_push_live) + " · " +
                                    DateFormat.getDateTimeInstance().format(Date(current.last)))
                                lastFile[current.account]?.let { time ->
                                    Text(stringResource(R.string.bank_file) + " · " + DateFormat.getDateTimeInstance().format(Date(time)))
                                }
                                if (current.enabled && current.rules.none { it.automatic }) Text(stringResource(R.string.bank_push_review))
                            }
                            if (account != null) {
                                item {
                                    BankOption(stringResource(if (current.enabled) R.string.reminder_disable else R.string.reminder_enable),
                                        if (current.enabled) "pause_source" else "resume_source") {
                                        update(current) { it.copy(enabled = !it.enabled, since = System.currentTimeMillis()) }
                                    }
                                }
                                item {
                                    BankOption(stringResource(R.string.bank_push_example), "teach") {
                                        scope.launch {
                                            saving = true
                                            val target = withContext(Dispatchers.IO) { runCatching { context.bankApp(current.pkg) }.getOrNull() }
                                            saving = false
                                            if (target == null || target.signer != current.signer) failed = true
                                            else {
                                                app = target
                                                selected = account
                                                step = Step.RULE
                                            }
                                        }
                                    }
                                }
                            }
                            current.rules.forEach { rule ->
                                item {
                                    val category = categories.find { it.id == rule.category }
                                    BubbleGroup {
                                        BubbleValueRow(stringResource(R.string.bank_push_rule, rule.anchor),
                                            category?.localizedName() ?: stringResource(R.string.csv_archived_category))
                                        BubbleValueRow(stringResource(R.string.bank_push_auto),
                                            stringResource(if (category != null && current.enabled && rule.automatic && access) R.string.reminder_on else R.string.reminder_off))
                                        BubbleValueRow(stringResource(R.string.confirm),
                                            when { rule.ready -> "2 / 2"; rule.confirmation.isNotEmpty() -> "1 / 2"; else -> "0 / 2" })
                                        if (rule.lastChecked != 0L) BubbleValueRow(stringResource(R.string.confirm),
                                            DateFormat.getDateTimeInstance().format(Date(rule.lastChecked)))
                                    }
                                }
                                if (rule.ready && categoryPresent(categories, rule) && current.enabled) item {
                                    BankOption(stringResource(if (rule.automatic) R.string.bank_push_review else R.string.bank_push_auto),
                                        if (rule.automatic) "pause_rule" else "enable_rule") {
                                        update(current) { old -> old.copy(rules = old.rules.map {
                                            if (it == rule) it.copy(automatic = !it.automatic) else it
                                        }) }
                                    }
                                }
                                item {
                                    BankOption(stringResource(R.string.delete) + " · " + rule.anchor, "remove_rule") {
                                        selected = account
                                        app = PushApp(current.pkg, current.signer, false, "")
                                        remove = rule
                                        step = Step.REMOVE
                                    }
                                }
                            }
                            item {
                                BankOption(stringResource(R.string.delete) + " · " + current.pkg, "disconnect") {
                                    selected = account
                                    app = PushApp(current.pkg, current.signer, false, "")
                                    remove = null
                                    step = Step.REMOVE
                                }
                            }
                        }
                    }
                    Step.APPS -> {
                        item { BubbleSectionTitle(stringResource(R.string.bank_push_select)) }
                        if (apps == null) item { BubbleListProgress() }
                        val choices = apps.orEmpty().filter { candidate -> sources.none { it.pkg == candidate.pkg } }
                        if (apps != null && choices.isEmpty()) item { Text(stringResource(R.string.bank_push_empty)) }
                        items(choices) { candidate ->
                            BankOption(candidate.label, "pick_app", candidate.pkg) {
                                app = candidate
                                step = Step.CHOOSE
                            }
                        }
                    }
                    Step.CHOOSE -> {
                        item { BubbleSectionTitle(stringResource(R.string.account)) }
                        items(available) { account ->
                            BankOption(account.alias, "pick_account", account.currency) {
                                selected = account
                                step = Step.CONSENT
                            }
                        }
                    }
                    Step.CONSENT -> {
                        val target = requireNotNull(app)
                        val account = requireNotNull(selected)
                        item {
                            BubbleSectionTitle(target.label)
                            Text(target.pkg)
                            Text(account.alias + " · " + account.currency)
                        }
                        item { BubbleNoticeCard(stringResource(if (target.verifiedFor(account)) R.string.bank_push_review else R.string.bank_push_unverified),
                            stringResource(R.string.bank_push_consent), icon = Icons.Outlined.Notifications) }
                        item {
                            BankButton(stringResource(R.string.reminder_enable), "consent") {
                                change(requestAccess = true) { state ->
                                    check(state.source(target.pkg) == null)
                                    state.copy(sources = state.sources + PushSource(target.pkg, target.signer, account.id, System.currentTimeMillis()))
                                }
                            }
                        }
                    }
                    Step.REMOVE -> if (source != null) {
                        val rule = remove
                        item { BubbleNoticeCard(source.pkg,
                            stringResource(if (rule == null) R.string.bank_push_disconnect else R.string.bank_push_forget)) }
                        item {
                            BankButton(stringResource(R.string.delete), "confirm_disconnect") {
                                update(source) { old -> if (rule == null) null else old.copy(rules = old.rules - rule) }
                            }
                        }
                    }
                    Step.RULE -> Unit
                }
            }
        }
    }
}

private fun categoryPresent(categories: List<FinanceCategory>, rule: PushRule) =
    categories.any { it.id == rule.category && (it.state == FinanceCategoryState.INCOME) == rule.income }

@Composable
private fun RuleEditor(
    app: PushApp, account: BankAccount, source: PushSource, live: LiveExample?,
    categories: List<FinanceCategory>, onBack: () -> Unit, onSave: (PushRule) -> Unit,
) {
    // Never put the example in a saved-state bundle, the clipboard, logs, or a navigation argument.
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val protect = window != null && window.attributes.flags and FLAG_SECURE == 0
        if (protect) window?.addFlags(FLAG_SECURE)
        onDispose { if (protect) window?.clearFlags(FLAG_SECURE) }
    }
    var field by remember { mutableStateOf(TextFieldState()) }
    var manual by remember { mutableStateOf<PushExample?>(null) }
    var invalid by remember { mutableStateOf(false) }
    var selectedLive by remember { mutableStateOf<LiveExample?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        field = TextFieldState()
        manual = null
        selectedLive = null
    }
    LaunchedEffect(live) {
        if (live == null) selectedLive = null
    }
    val sample = selectedLive?.sample ?: manual
    val amounts = sample?.values.orEmpty().filter {
        it.currency == account.currency && it.amount.signum() > 0 && sample?.solution(it.anchor) == it
    }
    val existing = source.rules.singleOrNull { it.structure == sample?.structure }
    var chosen by remember(sample) {
        mutableStateOf(existing?.let { sample?.solution(it.anchor) }?.takeIf { it in amounts })
    }
    var direction by remember(sample) { mutableStateOf(existing?.income) }
    var category by remember(sample) { mutableIntStateOf(existing?.category ?: 0) }
    val selected = chosen
    val income = direction
    BankPage(stringResource(R.string.bank_push_example), Step.RULE.screen, onBack) {
        item {
            Text(app.label + " · " + account.alias + " · " + account.currency)
            BubbleNoticeCard(stringResource(if (app.verifiedFor(account)) R.string.bank_push_review else R.string.bank_push_unverified),
                stringResource(R.string.bank_push_learn), icon = Icons.Outlined.Notifications)
        }
        if (live != null) item {
            BankOption(stringResource(R.string.bank_push_live), "use_notification",
                DateFormat.getDateTimeInstance().format(Date(live.received))) {
                invalid = false
                manual = null
                field = TextFieldState()
                selectedLive = live
            }
        }
        item {
            BubbleGroup {
                BubbleTextFieldRow(Icons.Outlined.Notifications, stringResource(R.string.bank_push_text), field, "",
                    true, null, { it.length <= 2048 }, { invalid = false; manual = null; selectedLive = null },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done))
            }
        }
        item {
            BankButton(stringResource(R.string.bank_push_example), "parse_example", field.text.isNotBlank()) {
                val parsed = PushParser.parse(listOf(field.text.toString()), account.currency)
                selectedLive = null
                manual = parsed
                invalid = parsed == null
            }
        }
        if (sample != null) item {
            BubbleGroup {
                BubbleValueRow(stringResource(R.string.finance_entry_date), sample.day ?: "—")
                BubbleValueRow(stringResource(R.string.bank_account), sample.card?.let { "••$it" } ?: "—")
            }
        }
        if (invalid || sample != null && amounts.isEmpty()) item { Text(stringResource(R.string.bank_push_no_match)) }
        items(amounts) { value ->
            BankOption(value.amount.financeMoney(value.currency), "pick_amount", stringResource(R.string.bank_push_rule, value.anchor),
                if (selected == value) "✓" else "") { chosen = value }
        }
        if (selected != null && sample != null) {
            items(listOf(false, true)) { candidate ->
                BankOption(stringResource(if (candidate) R.string.operation_income else R.string.operation_expense),
                    if (candidate) "rule_income" else "rule_expense", value = if (income == candidate) "✓" else "") {
                    if (direction != candidate) category = 0
                    direction = candidate
                }
            }
            if (income != null) {
                val options = categories.filter { (it.state == FinanceCategoryState.INCOME) == income }
                item { BubbleSectionTitle(stringResource(R.string.you_must_select_category)) }
                items(options) { option ->
                    BankOption(option.localizedName(), "rule_category", value = if (category == option.id) "✓" else "",
                        leading = { CategoryBadge(option) }) { category = option.id }
                }
                item {
                    BankButton(stringResource(R.string.confirm), "save_rule", options.any { it.id == category }) {
                        val rule = existing?.takeIf { it.anchor == selected.anchor && it.income == income && it.category == category }
                            ?: PushRule(sample.structure, selected.anchor, income, category)
                        val event = selectedLive
                        val eligible = event != null && app.verifiedFor(account) && sample.income == income && sample.suggested == selected &&
                            sample.eligible(account, LedgerDate.fromDate(Date(event.received)))
                        onSave(if (event != null && eligible) rule.confirm(event.notificationKey,
                            bankKey(source.pkg, source.account, MoneyPolicy.stored(selected.amount)), System.currentTimeMillis()) else rule)
                    }
                }
            }
        }
    }
}
