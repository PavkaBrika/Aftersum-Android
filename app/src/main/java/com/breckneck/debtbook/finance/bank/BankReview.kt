package com.breckneck.debtbook.finance.bank

import androidx.compose.foundation.layout.*
import androidx.compose.animation.AnimatedVisibility
import com.breckneck.deptbook.domain.util.MoneyPolicy
import com.breckneck.deptbook.domain.util.LedgerDate
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.bank.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import repository.*

private val BankMatch.label get() = when (reason) {
    BankReason.NEW -> R.string.bank_new
    BankReason.REPEAT -> R.string.bank_matched
    BankReason.OWN -> R.string.bank_own
    BankReason.SIMILAR -> R.string.bank_maybe
    BankReason.CONFLICT -> R.string.bank_conflict
    BankReason.POSSIBLE_TRANSFER -> R.string.bank_possible
    BankReason.STATUS -> R.string.bank_verify
}

private fun BankEntry.signed() = (if (income) amount else -amount).financeMoney(currency, signed = true)

@Composable
internal fun BankEntry.status(book: BankBook): String = stringResource(when (state) {
    "budget" -> when {
        financeId == null -> R.string.bank_deleted
        book.sources[batchId]?.source == "push" &&
            book.evidence[id].orEmpty().none { book.sources[it.batchId]?.source == "file" } -> R.string.bank_unverified
        else -> if (income) R.string.revenues else R.string.expenses
    }
    "skip" -> R.string.bank_skipped
    "transfer" -> if (pairId == null) R.string.bank_missing else R.string.bank_excluded
    "linked" -> R.string.bank_matched
    else -> when (kind) {
        "hold", "reversal" -> R.string.bank_hold
        "refund" -> R.string.bank_refund
        "own", "transfer" -> R.string.bank_possible
        else -> R.string.bank_pending
    }
})

@Composable
internal fun BankLine(book: BankBook, row: BankEntry, message: String, onClick: () -> Unit) {
    val name = book.accountNames[row.accountId].orEmpty()
    val peer = book.byId[row.pairId]
    val category = book.payments[row.financeId]?.financeCategoryId?.let { id -> book.categories.find { it.id == id } }
    val title = when {
        peer != null -> if (row.income) "${book.accountNames[peer.accountId]} → $name" else "$name → ${book.accountNames[peer.accountId]}"
        row.state == "transfer" -> stringResource(R.string.bank_own)
        row.merchant.isNotEmpty() -> row.merchant
        category != null -> category.toDomain().localizedName()
        else -> name
    }
    val extra = if (peer != null || name == title) message else "$name · $message"
    val actual = book.payments[row.financeId]?.takeIf { row.state == "budget" }
    val amount = actual?.let { (if (row.income) it.sum else -it.sum).financeMoney(it.currency, signed = true) } ?: row.signed()
    BankOption(title, "inspect", extra, amount, leading = category?.let { { CategoryBadge(it.toDomain()) } }, onClick = onClick)
}

private fun LazyListScope.categories(book: BankBook, income: Boolean, action: String = "select_category", onSelected: (Int) -> Unit) {
    val categories = book.categories.filterNot { it.archived }.map { it.toDomain() }
        .filter { (it.state == FinanceCategoryState.INCOME) == income }
    items(categories) { category ->
        BankOption(category.localizedName(), action, leading = { CategoryBadge(category) }) { onSelected(category.id) }
    }
}

@Composable
internal fun StatementPreview(vm: BankViewModel, data: StatementReview, commit: () -> Unit) {
    val rows = data.rows
    val currency = rows.first().currency
    val book = data.book
    val groups = remember(data) { data.matches.indices.groupBy { data.matches[it].reason } }
    val newByDirection = remember(data) { groups[BankReason.NEW].orEmpty().groupBy { rows[it].income } }
    val period = remember(data) { "${rows.minOf { it.day }} – ${rows.maxOf { it.day }}" }
    var bulk by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val decisions = vm.decisions.toMap()
    val chosen = remember(decisions) { decisions.values.count { it is BankChoice.Record } }
    BankPage(stringResource(R.string.bank_file), "statement_preview", vm::back) {
        item {
            BubbleGroup {
                BubbleValueRow(book.accountNames[data.batch.accountId].orEmpty(), currency)
                BubbleValueRow(stringResource(R.string.date), period)
                BubbleValueRow(stringResource(R.string.csv_operations), rows.size.toString())
            }
        }
        if (data.existing != null) {
            item { BubbleNoticeCard(stringResource(R.string.bank_repeated),
                stringResource(R.string.bank_review) + " · " + rows.count { it.state == "review" }) }
            item { BankButton(stringResource(R.string.bank_review), "review") {
                vm.open(Page.HOME)
                vm.open(Page.PENDING)
            } }
            return@BankPage
        }
        for (income in listOf(false,true)) {
            val new = newByDirection[income].orEmpty()
            if (new.isEmpty()) continue
            item {
                val label = stringResource(if (income) R.string.revenues else R.string.expenses)
                BankOption("$label · ${new.size}", "bulk", stringResource(R.string.bank_bulk),
                    remember(new) { new.sumOf { rows[it].amount } }.financeMoney(currency)) {
                    bulk = if (bulk == income) null else income
                }
            }
            if (bulk == income) categories(book, income) { category ->
                vm.assign(new, category)
                bulk = null
            }
        }
        item {
            Text(stringResource(R.string.bank_pending) + " · " + rows.indices.count {
                vm.decisions[it] == BankChoice.Defer || vm.decisions[it] == null &&
                    data.matches[it].reason !in setOf(BankReason.REPEAT, BankReason.OWN)
            }, color = bubbleColors().muted)
        }
        item {
            val label = when {
                chosen > 0 -> stringResource(R.string.bank_apply, chosen)
                groups.keys.all { it == BankReason.REPEAT } -> stringResource(R.string.bank_matched)
                groups[BankReason.OWN] != null || decisions.values.any { it != BankChoice.Defer } -> stringResource(R.string.confirm)
                else -> stringResource(R.string.bank_queue)
            }
            BankButton(label, "save", onClick = commit)
        }
        groups.forEach { (_, indexes) ->
            item {
                BubbleSectionTitle("${stringResource(data.matches[indexes.first()].label)} · ${indexes.size}")
                for (income in listOf(false, true)) {
                    val sum = remember(indexes, income) { indexes.filter { rows[it].income == income }.sumOf { rows[it].amount } }
                    if (sum.signum() != 0) Text((if (income) sum else -sum).financeMoney(currency, signed = true),
                        color = bubbleColors().muted)
                }
            }
            items(indexes, key = { rows[it].id }) { index ->
                val row = rows[index]
                val status = when (val decision = vm.decisions[index]) {
                    is BankChoice.Record -> book.categories.single { it.id == decision.category }.toDomain().localizedName()
                    is BankChoice.Transfer -> stringResource(R.string.bank_own)
                    is BankChoice.Attach, is BankChoice.Link -> stringResource(R.string.bank_matched)
                    BankChoice.Skip -> stringResource(R.string.bank_skipped)
                    BankChoice.Defer -> stringResource(R.string.bank_pending)
                    null -> stringResource(data.matches[index].label)
                }
                val choice = decisions[index] as? BankChoice.Record
                val shown = row.copy(day = choice?.day ?: row.day, amount = choice?.amount ?: row.amount, income = choice?.income ?: row.income)
                BankLine(book, shown, "${shown.day} · $status") { vm.inspect(book, row, index) }
            }
        }
    }
}

@Composable
internal fun BankDetails(vm: BankViewModel, book: BankBook, row: BankEntry, match: BankMatch) {
    val preview = vm.rowIndex >= 0
    val occupied = vm.decisions.filterKeys { it != vm.rowIndex }.values
    val previous = vm.decisions[vm.rowIndex] as? BankChoice.Record
    var correcting by remember(row.id) { mutableStateOf(previous?.amount != null) }
    var day by remember(row.id) { mutableStateOf(previous?.day ?: row.day) }
    var amount by remember(row.id) { mutableStateOf((previous?.amount ?: row.amount).toPlainString()) }
    var income by remember(row.id) { mutableStateOf(previous?.income ?: row.income) }
    val current = book.byId[row.id]
    val live = preview || row == current
    val category = book.payments[row.financeId]?.financeCategoryId
    var pairing by rememberSaveable(row.id) { mutableStateOf(false) }
    var expanded by remember(row.id) { mutableStateOf(false) }
    var showAllPeers by rememberSaveable(row.id) { mutableStateOf(false) }
    val peers = remember(book, row, match, showAllPeers) {
        if (showAllPeers) book.entries.filter { it.canPair(row) } else match.opposite
    }
    BankPage(stringResource(R.string.bank_review), "bank_review", vm::back) {
        item {
            BubbleGroup {
                BubbleValueRow(book.accountNames[row.accountId].orEmpty(), row.signed())
                BubbleValueRow(stringResource(if (book.sources[row.batchId]?.source == "push") R.string.bank_push else R.string.bank_file), row.day)
                if (row.originalCurrency != null) BubbleValueRow(stringResource(R.string.sum),
                    row.originalAmount!!.financeMoney(requireNotNull(row.originalCurrency)))
                if (row.merchant.isNotBlank()) BubbleValueRow(stringResource(R.string.comment), row.merchant)
                if (category != null) BubbleValueRow(stringResource(R.string.category),
                    book.categories.single { it.id == category }.toDomain().localizedName())
            }
        }
        if (!live) {
            item { Text(stringResource(R.string.bank_changed)) }
            return@BankPage
        }
        item { Text(if (row.state == "review" && match.reason != BankReason.NEW) stringResource(match.label) else row.status(book)) }
        if (row.state == "transfer" || match.reason == BankReason.OWN) {
            book.byId[row.pairId ?: match.target]?.let { peer ->
                item { BubbleGroup { BubbleValueRow("${book.accountNames[peer.accountId]} · ${peer.day}", peer.signed()) } }
            }
        }
        if (row.state in setOf("transfer", "skip", "linked") || row.state == "budget" && row.financeId == null) {
            item { BankOption(stringResource(R.string.bank_reopen), "reopen") { vm.reopen(book, row) } }
        }
        if (preview && match.reason == BankReason.REPEAT) {
            item { Text(stringResource(R.string.bank_matched)) }
            return@BankPage
        }
        if (row.state == "review") {
            if (!expanded && (match.same.size == 40 || match.manual.size == 40)) item {
                BankOption(stringResource(R.string.show_all), "show_more") {
                    expanded = true
                    vm.expandMatches(book, row)
                }
            }
            val targets = match.same.filter {
                row.id !in book.evidence &&
                it.income == row.income && it.batchId != row.batchId && BankChoice.Link(it.id) !in occupied &&
                    book.evidence[it.id].orEmpty().none { evidence -> evidence.batchId == row.batchId }
            }
            if (targets.isNotEmpty() || match.manual.isNotEmpty()) item { BubbleSectionTitle(stringResource(R.string.bank_link)) }
            items(targets) { peer ->
                BankOption(peer.merchant.ifBlank { book.accountNames[peer.accountId].orEmpty() }, "link",
                    "${peer.day} · ${peer.status(book)}", peer.signed()) { vm.decide(book, row, BankChoice.Link(peer.id)) }
            }
            items(match.manual.filter { BankChoice.Attach(it) !in occupied }) { id ->
                val payment = book.payments.getValue(id)
                val name = book.categories.single { it.id == payment.financeCategoryId }.toDomain().localizedName()
                BankOption(name, "attach", listOfNotNull(payment.calendarDay, payment.info).joinToString(" · "),
                    payment.sum.financeMoney(payment.currency)) { vm.decide(book, row, BankChoice.Attach(id)) }
            }
        }
        if (row.pairId == null && (row.state == "review" || row.state == "budget" && row.financeId != null || row.state == "transfer") &&
            row.kind !in setOf("hold","reversal","refund")) {
            item {
                BankOption(stringResource(R.string.bank_own), "pair", stringResource(R.string.bank_transfer_hint)) { pairing = !pairing }
            }
            if (pairing) {
                if (row.state != "transfer") item {
                    BankOption(stringResource(R.string.bank_missing), "one_side") { vm.decide(book, row, BankChoice.Transfer()) }
                }
                if (!showAllPeers) item {
                    BankOption(stringResource(R.string.show_all), "show_more") { showAllPeers = true }
                }
                items(peers.filter { BankChoice.Transfer(it.id) !in occupied }) { peer ->
                    BankOption(book.accountNames[peer.accountId].orEmpty(), "confirm_pair", "${peer.day} · ${peer.merchant}",
                        peer.signed()) { vm.decide(book, row, BankChoice.Transfer(peer.id)) }
                }
            }
        }
        if (row.state == "review") {
            item { BankOption(stringResource(R.string.bank_skip), "skip") { vm.decide(book, row, BankChoice.Skip) } }
            if (preview) item { BankOption(stringResource(R.string.bank_defer), "defer") { vm.decide(book, row, BankChoice.Defer) } }
            if (row.kind in setOf("hold","reversal")) item { Text(stringResource(R.string.bank_hold)) }
            else {
                val parsed = MoneyPolicy.parse(amount, row.currency)?.takeIf { it.signum() > 0 }
                val valid = day.length == 10 && LedgerDate.canonical(day) == day && parsed != null
                item {
                    BankOption(stringResource(if (correcting) R.string.cancel else R.string.edit), "edit_fields") {
                        correcting = !correcting
                    }
                }
                item {
                    AnimatedVisibility(correcting, enter = inlineEnter(), exit = inlineExit) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(amount, { amount = it.take(26) }, Modifier.fillMaxWidth(),
                                singleLine = true, isError = parsed == null, label = { Text(stringResource(R.string.sum) + " · " + row.currency) })
                            OutlinedTextField(day, { day = it.take(10) }, Modifier.fillMaxWidth(),
                                singleLine = true, isError = day.length != 10 || LedgerDate.canonical(day) != day,
                                label = { Text(stringResource(R.string.date) + " · YYYY-MM-DD") })
                            if (row.id !in book.evidence) BankOption(stringResource(if (income) R.string.revenues else R.string.expenses), "change_direction",
                                value = "⇄") { income = !income }
                        }
                    }
                }
                item { BubbleSectionTitle(stringResource(R.string.bank_budget)) }
                if (!correcting || valid) categories(book, if (correcting) income else row.income,
                    if (correcting) "apply_correction" else "select_category") {
                    val choice = if (correcting) BankChoice.Record(it, parsed, day, income) else BankChoice.Record(it)
                    vm.decide(book, row, choice)
                }
            }
        }
    }
}

@Composable
internal fun BankHistory(vm: BankViewModel, book: BankBook, pending: Boolean) {
    val filter = vm.filter
    val state = vm.state
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rows = remember(book, pending, filter, state) {
        if (pending) book.pending.sortedByDescending { it.day }
        else book.entries.filter {
            (if (filter == null) it.pairId == null || !it.income else it.accountId == filter) &&
                (if (state == null) it.state in setOf("budget","transfer") else state == it.state)
        }.sortedByDescending { it.day }
    }
    val days = remember(book, rows) {
        rows.groupBy { row ->
            if (row.state == "budget") book.payments[row.financeId]?.calendarDay ?: row.day else row.day
        }.toSortedMap(reverseOrder())
    }
    val expenses = remember(book, rows) {
        rows.filter { !it.income && it.state == "budget" }.mapNotNull { book.payments[it.financeId] }
            .groupBy { it.currency }.mapValues { it.value.sumOf { payment -> payment.sum } }
    }
    BankPage(stringResource(if (pending) R.string.bank_review else R.string.bank_history),
        if (pending) "bank_pending" else "bank_history", vm::back) {
        if (!pending) {
            item {
                BankOption(book.accountNames[filter] ?: stringResource(R.string.bank_accounts), "filters",
                    stringResource(when (state) {
                        "transfer" -> R.string.bank_own
                        "skip" -> R.string.bank_skipped
                        "linked" -> R.string.bank_matched
                        else -> R.string.show_all
                    })) { expanded = !expanded }
            }
            if (expanded) {
                item { BankOption(stringResource(R.string.show_all), "reset") { vm.filter = null; vm.state = null; expanded = false } }
                items(book.accounts) { account -> BankOption(account.alias, "filter_account", value = account.currency) {
                    vm.filter = account.id
                    expanded = false
                } }
                items(listOf("transfer" to R.string.bank_own,"skip" to R.string.bank_skipped, "linked" to R.string.bank_matched)) {
                    BankOption(stringResource(it.second), "filter_state") { vm.state = it.first; expanded = false }
                }
            }
            expenses.forEach { (code, sum) ->
                item {
                    val colors = bubbleColors()
                    Surface(color = colors.hero, contentColor = colors.onHero, shape = MaterialTheme.shapes.extraLarge) {
                        Column(Modifier.fillMaxWidth().padding(20.dp)) {
                            Text(stringResource(R.string.bank_spending), style = MaterialTheme.typography.titleMedium)
                            AnimatedAmount(sum, sum.moneyLabel(code), style = MaterialTheme.typography.headlineLarge)
                        }
                    }
                }
            }
        }
        if (rows.isEmpty()) item { Text(stringResource(R.string.bank_empty)) }
        days.forEach { (day, group) ->
            item { BubbleSectionTitle(com.breckneck.deptbook.domain.util.LedgerDate.display(day)) }
            items(group, key = { it.id }) { row -> BankLine(book, row, row.status(book)) { vm.inspect(book, row) } }
        }
    }
}
