package com.breckneck.debtbook.finance.bank

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.csv.CsvImportedPeriod
import com.breckneck.deptbook.domain.bank.*
import repository.*
import java.util.Locale

@Composable
internal fun BanksScreen(
    vm: BankViewModel, insets: PaddingValues, analytics: EntryAnalytics, active: Boolean,
    shared: Uri?, handled: () -> Unit, back: () -> Unit, chooseCurrency: (String) -> Unit,
    period: (CsvImportedPeriod) -> Unit,
) {
    val book by vm.book.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.load(uri)
    }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(vm.error) { if (vm.error != 0) haptic.performHapticFeedback(HapticFeedbackType.Reject) }
    LaunchedEffect(shared, active, vm.busy) {
        if (shared != null && active && !vm.busy) {
            handled()
            vm.open(Page.HOME)
            vm.load(shared)
        }
    }
    RouteBackHandler(vm.page != Page.HOME || vm.busy, vm::back)
    val data = book
    LaunchedEffect(data?.epoch) {
        val epoch = data?.epoch ?: return@LaunchedEffect
        val expected = vm.review?.book?.epoch ?: vm.inspected?.epoch
        if (expected != null && expected != epoch) {
            vm.open(Page.HOME)
            vm.error = R.string.bank_changed
        }
    }
    if (data == null) {
        Text(stringResource(if (vm.error == 0) R.string.loading else vm.error), Modifier.padding(insets).padding(24.dp))
        return
    }
    Crossfade(vm.page, label = "Bank navigation") { page ->
        CompositionLocalProvider(LocalBankHost provides BankHost(insets, analytics, active && page == vm.page, vm.busy, vm.error)) {
            when (page) {
                Page.HOME -> BankPage(stringResource(R.string.bank_title), "bank_sources", back) {
                    item {
                        BankButton(stringResource(R.string.bank_load), "load") { picker.launch(arrayOf("*/*")) }
                    }
                    item { Text(stringResource(R.string.bank_formats), style = MaterialTheme.typography.bodyMedium, color = bubbleColors().muted) }
                    item {
                        BankOption(stringResource(R.string.bank_notifications), "notifications",
                            leading = { Icon(Icons.Outlined.Notifications, null) }) { vm.open(Page.PUSH) }
                    }
                    item {
                        BankOption(stringResource(R.string.bank_review), "review", stringResource(R.string.bank_pending),
                            data.pending.size.toString()) { vm.open(Page.PENDING) }
                    }
                    if (data.entries.isNotEmpty()) item {
                        BankOption(stringResource(R.string.bank_history), "history") { vm.open(Page.HISTORY) }
                    }
                    if (data.batches.any { it.source == "file" }) item {
                        BankOption(stringResource(R.string.bank_journal), "journal") { vm.open(Page.JOURNAL) }
                    }
                    item { BubbleSectionTitle(stringResource(R.string.bank_accounts)) }
                    items(data.accounts, key = { it.id }) { account ->
                        BankOption(account.alias, "edit_account", account.description(), account.currency) {
                            vm.account = account
                            vm.editing = true
                            vm.open(Page.ACCOUNT)
                        }
                    }
                    item {
                        BankOption(stringResource(R.string.bank_add), "add_account",
                            leading = { Icon(Icons.Outlined.Add, null) }) { vm.open(Page.BANK) }
                    }
                }
                Page.BANK -> ChooseBank(vm)
                Page.ACCOUNT -> AccountEditor(vm, data, chooseCurrency)
                Page.SELECT -> BankPage(stringResource(R.string.bank_select), "statement_account", vm::back) {
                    items(data.accounts.filterNot { it.hidden }) { account ->
                        BankOption(account.alias, "select_account", account.description(), account.currency) {
                            vm.account = account
                            vm.open(Page.MAP)
                        }
                    }
                    item { BankOption(stringResource(R.string.bank_add), "add_account") { vm.open(Page.BANK) } }
                }
                Page.MAP -> vm.bytes?.let { bytes ->
                    vm.account?.let { StatementMapping(bytes, it.currency, it.id, vm::preview, vm::back) }
                }
                Page.PREVIEW -> vm.review?.let { review ->
                    StatementPreview(vm, review) {
                        vm.commit(review) {
                            analytics.bankImportSaved()
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        }
                    }
                }
                Page.ITEM -> vm.selected?.let { row ->
                    vm.match?.let { match -> BankDetails(vm, vm.inspected ?: data, row, match) }
                }
                Page.HISTORY, Page.PENDING -> BankHistory(vm, data, page == Page.PENDING)
                Page.JOURNAL -> BankPage(stringResource(R.string.bank_journal), "bank_journal", vm::back) {
                    items(data.batches.filter { it.source == "file" }.sortedByDescending { it.created }) { batch ->
                        val rows = data.byBatch[batch.id].orEmpty()
                        BankOption(data.accountNames[batch.accountId].orEmpty(), "inspect_batch",
                            "${rows.minOfOrNull { it.day }.orEmpty()} – ${rows.maxOfOrNull { it.day }.orEmpty()}",
                            rows.size.toString()) {
                            vm.batch = batch
                            vm.open(Page.UNDO)
                        }
                    }
                }
                Page.UNDO -> vm.batch?.let { batch ->
                    val plan = remember(data, batch) { data.undo(batch) }
                    BankPage(stringResource(R.string.bank_undo), "bank_undo", vm::back) {
                        item {
                            BubbleNoticeCard(data.accountNames[batch.accountId].orEmpty(), if (plan.blocked > 0)
                                stringResource(R.string.bank_blocked) else stringResource(R.string.bank_undo_desc, plan.payments.size, plan.kept))
                        }
                        if (plan.blocked == 0) item {
                            BankButton(stringResource(R.string.bank_undo), "undo") { vm.undo(data, batch) }
                        }
                        items(data.byBatch[batch.id].orEmpty()) { row ->
                            BankLine(data, row, row.status(data)) { vm.inspect(data, row) }
                        }
                    }
                }
                Page.PUSH -> BankNotifications(data.accounts.filterNot { it.hidden }, vm::back) { vm.open(Page.BANK) }
                Page.SAVED -> BankPage(stringResource(R.string.bank_title), "statement_saved", vm::back) {
                    item { Text(if (vm.duplicate) stringResource(R.string.bank_repeated) else stringResource(R.string.bank_saved, vm.saved)) }
                    item { BankButton(stringResource(R.string.csv_view_period), "period") { vm.period?.let(period) } }
                    item { BankOption(stringResource(R.string.bank_review), "review", value = data.pending.size.toString()) { vm.open(Page.PENDING) } }
                }
            }
        }
    }
}

@Composable
private fun BankAccount.description(): String = listOfNotNull(
    (bankCatalog.find { it.id == bank }?.name ?: stringResource(R.string.bank_other)).takeUnless { it == alias },
    mask.takeIf { it.isNotBlank() }?.split(',')?.joinToString { "••$it" },
    stringResource(R.string.bank_hidden).takeIf { hidden },
).joinToString(" · ")

@Composable
private fun ChooseBank(vm: BankViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    val other = stringResource(R.string.bank_other)
    val results = bankCatalog.filter {
        it.name.contains(query, true) || it.id.contains(query, true) || Locale.Builder().setRegion(it.market).build().displayCountry.contains(query, true)
    }
    BankPage(stringResource(R.string.bank_choose), "bank_catalog", vm::back) {
        item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.enter_your_query)) }, singleLine = true) }
        item { Text(stringResource(R.string.bank_candidate), color = bubbleColors().muted) }
        item { BankOption(other, "other") { vm.addAccount(BankCandidate("other", "", "", "")) } }
        items(results, key = { it.id }) { candidate ->
            BankOption(candidate.name, "select_bank", Locale.Builder().setRegion(candidate.market).build().displayCountry) { vm.addAccount(candidate) }
        }
    }
}

@Composable
private fun AccountEditor(vm: BankViewModel, data: BankBook, chooseCurrency: (String) -> Unit) {
    val account = vm.account ?: return
    BankPage(stringResource(R.string.bank_account), "bank_account", vm::back) {
        item {
            OutlinedTextField(account.alias, { if (it.length <= 60) vm.account = account.copy(alias = it) },
                Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.bank_alias)) }, singleLine = true)
        }
        item {
            OutlinedTextField(account.mask, {
                if (it.length < 40 && it.all { ch -> ch in '0'..'9' || ch == ',' }) vm.account = account.copy(mask = it)
            }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.bank_mask)) }, singleLine = true)
        }
        if (!vm.editing) item {
            BankOption(stringResource(R.string.select_currency), "currency", value = account.currency) { chooseCurrency(account.currency) }
        }
        item {
            val valid = runCatching { account.validate() }.isSuccess && !Regex("\\d{5}").containsMatchIn(account.alias)
            BankButton(stringResource(R.string.save), "save_account", valid) { vm.save(data, account.copy(alias = account.alias.trim())) }
        }
        if (vm.editing) item {
            BankOption(stringResource(if (account.hidden) R.string.bank_show else R.string.bank_hide), "toggle_account") {
                val current = data.accounts.find { it.id == account.id }
                if (current != null) vm.save(data, current.copy(hidden = !account.hidden))
                else vm.error = R.string.bank_changed
            }
        }
    }
}
