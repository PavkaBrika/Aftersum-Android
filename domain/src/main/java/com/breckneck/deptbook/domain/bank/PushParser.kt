package com.breckneck.deptbook.domain.bank

import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Only allowlisted words, never an arbitrary substring of a notification. */
data class PushValue(val anchor: String, val amount: BigDecimal, val currency: String)

data class PushExample(
    val structure: String,
    val values: List<PushValue>,
    val suggested: PushValue?,
    val income: Boolean?,
    val kind: String,
    val day: String?,
    val card: String?,
    val final: Boolean,
) {
    fun solution(anchor: String): PushValue? = values.singleOrNull { it.anchor == anchor && anchor.isNotEmpty() }

    fun eligible(account: BankAccount, posted: String): Boolean =
        final && card != null && card in account.mask.split(',') &&
            day != null && abs(LedgerDate.pickerMillis(day) - LedgerDate.pickerMillis(posted)) <= 3 * 86_400_000L
}

/** Evidence here is an explicit confirmation of a distinct live event, never a pasted example. */
data class PushRule(
    val structure: String,
    val anchor: String,
    val income: Boolean,
    val category: Int,
    val confirmation: String = "",
    val valueDigest: String = "",
    val ready: Boolean = false,
    val automatic: Boolean = false,
    val lastChecked: Long = 0,
) {
    fun confirm(deliveryDigest: String, amountDigest: String, time: Long): PushRule {
        if (deliveryDigest.isBlank() || amountDigest.isBlank() ||
            confirmation == deliveryDigest || valueDigest == amountDigest) return this
        return copy(
            confirmation = deliveryDigest,
            valueDigest = amountDigest,
            ready = ready || confirmation.isNotEmpty(),
            lastChecked = time,
        )
    }

    fun applies(example: PushExample): Boolean =
        example.structure == structure && example.solution(anchor) != null &&
            (example.income == null || example.income == income)
}

data class PushProposal(val row: BankRow, val automaticCategory: Int?)

/** A date inferred from delivery is only a draft. Currency and direction must be known. */
fun PushExample.propose(
    account: BankAccount,
    posted: String,
    rules: List<PushRule>,
    trustedSender: Boolean,
): PushProposal? {
    if (account.hidden || card != null && account.mask.isNotEmpty() && card !in account.mask.split(',')) return null
    val rule = rules.singleOrNull { it.applies(this) }
    val amount = (rule?.let { solution(it.anchor) } ?: suggested) ?: return null
    val direction = income ?: rule?.income ?: return null
    if (amount.currency != account.currency) return null
    val auto = rule?.takeIf {
        trustedSender && it.ready && it.automatic && eligible(account, posted) &&
            income == it.income && amount == suggested && rules.count { r -> r.structure == structure } == 1
    }?.category
    return PushProposal(BankRow(day ?: posted, amount.amount, amount.currency, direction, kind = kind), auto)
}

/** Stateless parser. The original text must never be handed to the ledger, logs or saved state. */
object PushParser {
    private val invisible = Regex("[\u061C\u200B-\u200F\u202A-\u202E\u2066-\u2069\uFEFF]")
    private val spaces = Regex("\\s+")
    private val forbidden = Regex(
        """(?<![\p{L}])(?:otp|pin|code|passcode|password|verification|authenticate|authorization|authorisation|login|sign in|approve|confirm|declin\p{L}*|failed|failure|unsuccessful|not|never|denied|insufficient|attempt|discount|offer|loan|promo\p{L}*|код\p{L}*|парол\p{L}*|подтвер\p{L}*|авторизац\p{L}*|вход\p{L}*|не|нет|отклон\p{L}*|отказ\p{L}*|ошиб\p{L}*|недостат\p{L}*|попыт\p{L}*|кредит\p{L}*|скид\p{L}*|предлож\p{L}*|акци\p{L}*|código|senha|negad\p{L}*|falh\p{L}*|não|oferta|desconto|abgelehnt|nicht|rechazad\p{L}*|no|відхилено|odrzucon\p{L}*|reddedildi)(?![\p{L}])|https?://|3d[- ]?secure""",
    )
    private val outgoing = words("покупка оплата списано списание списаны потрачено purchase payment paid charged debited spent compra debitado pago kauf zahlung abgebucht zakup płatność покупку сплачено alışveriş harcama")
    private val incoming = words("зачисление зачислено зачислены поступление пополнение зарплата credited deposited salary received deposit crédito recebido creditado gutschrift eingang wpływ зараховано depósito abono")
    private val settled = words("списано списаны зачислено зачислены charged debited credited deposited debitado creditado abgebucht зараховано сплачено")
    private val balances = words("остаток доступно баланс лимит бонус бонусы кешбэк кэшбэк курс available balance limit rewards points saldo disponible limite kontostand залишок bakiye")
    private val fees = words("комиссия fee commission tarifa taxa gebühr")
    private val kinds = mapOf(
        "hold" to words("холд холдирование удержано заблокировано pending approved authorized hold aprovada aprovado reservado reserviert"),
        "reversal" to words("отмена отменаоперации отменено отменена cancelled canceled reversal reversed estorno cancelada"),
        "refund" to words("возврат возвращено refund refunded reembolso erstattung"),
        "transfer" to words("перевод переводом сбп transfer transferred pix transferência transferencia überweisung przelew переказ"),
        "review" to words("снятие банкомат withdrawal atm saque"),
    )
    private val actions = outgoing + incoming
    private val labels = actions + balances + fees + kinds.values.flatten() + words("сумма операция amount transaction valor importe betrag сумма платеж платёж")
    private val currencies = mapOf(
        "₽" to "RUB", "руб" to "RUB", "₸" to "KZT", "₴" to "UAH", "€" to "EUR",
        "£" to "GBP", "r$" to "BRL", "₹" to "INR", "₺" to "TRY", "zł" to "PLN",
    )
    private val dollar = words("USD AUD CAD MXN SGD HKD NZD")
    private val codes = words("RUB KZT UAH GBP USD EUR PLN BRL INR TRY MXN CAD JPY KWD AED BHD CHF CNY AUD SGD HKD NZD CZK SEK NOK DKK")
    private val mask = Regex("""(?:[*•x]{1,8}|ending in |карта )\s*(\d{4})(?!\d)""")
    private val date = Regex("""(?<!\d)(?:\d{4}-\d\d-\d\d|\d\d\.\d\d\.\d{4})(?!\d)""")
    private val word = Regex("""\p{L}+|\d+|[+-]""")
    private val currency = """(?:r\$|руб|zł|[₽₸₴€£₹₺$]|(?:${codes.joinToString("|").lowercase(Locale.ROOT)}))"""
    private const val NUMBER = """[+-]?\s*\d(?:[\d.,'٬ ]{0,39}\d)?"""
    private val money = Regex("""(?<![\p{L}\d.:,*•x+-])(?:($currency)\s*($NUMBER)|($NUMBER)\s*($currency))(?![\p{L}\d]|[,.]\d)""")

    private fun words(text: String) = text.split(' ').toSet()

    fun parse(parts: List<String>, accountCurrency: String): PushExample? {
        if (parts.size > 16 || parts.any { it.length > 2048 }) return null
        val fields = parts.map {
            val normalized = Normalizer.normalize(it, Normalizer.Form.NFKC).replace(invisible, "")
            DecimalInput.normalize(normalized).lowercase(Locale.ROOT).replace(spaces, " ").trim()
        }.filter { it.isNotBlank() }.distinct()
        if (fields.any(forbidden::containsMatchIn)) return null
        val text = fields.filter { part -> fields.none { it != part && it.startsWith(part) } }.joinToString(" | ")
        if (text.length !in 1..2048) return null
        val cards = mask.findAll(text).toList()
        val days = date.findAll(text).toList()
        val day = days.singleOrNull()?.let { parseBankDay(it.value) }
        val body = text.replace(mask, " # ").replace(date, " @ ")
        val matches = money.findAll(body).take(9).toList()
        if (matches.size !in 1..8) return null
        val shape = mutableListOf("v1")
        val amounts = mutableListOf<PushValue>()
        val signs = mutableSetOf<Char>()
        val markers = mutableListOf<String>()
        var ambiguous = text.contains("...") || cards.size > 1 || days.size > 1
        fun scan(fragment: String): String {
            var label = ""
            for (token in word.findAll(fragment)) {
                val key = token.value
                if (key in labels) {
                    shape.add(key)
                    markers.add(key)
                    label = key
                } else {
                    if (key.first().isDigit() || key == "+" || key == "-") ambiguous = true
                    if (shape.last() != "_") shape.add("_")
                }
            }
            return label
        }
        var offset = 0
        for (match in matches) {
            val label = scan(body.substring(offset, match.range.first))
            val (left, after, before, right) = match.destructured
            val number = (after + before).trim()
            val unit = left + right
            val code = if (unit == "$") accountCurrency.takeIf { it in dollar } ?: return null
                else currencies[unit] ?: unit.uppercase(Locale.ROOT)
            val amount = parseBankAmount(number, code)?.abs() ?: return null
            amounts.add(PushValue(label, amount, code))
            val sign = number.first().takeIf { it == '+' || it == '-' }
            if (sign != null && label !in balances) signs.add(sign)
            shape.add("${if (left.isEmpty()) "s" else "p"}$code${sign ?: '='}")
            offset = match.range.last + 1
        }
        scan(body.substring(offset))
        if (markers.isEmpty() || shape.size > 64) return null
        val directions = buildSet {
            if (markers.any { it in incoming } || '+' in signs) add(true)
            if (markers.any { it in outgoing } || '-' in signs) add(false)
        }
        val kind = kinds.entries.firstOrNull { (_, keys) -> markers.any { it in keys } }?.key
            ?: if (markers.any { it in fees } || amounts.any { it.currency != accountCurrency }) "review" else "posted"
        val possible = amounts.filter { it.anchor !in balances && it.anchor !in fees && it.amount.signum() > 0 }
        val suggested = possible.singleOrNull()
        val final = !ambiguous && kind == "posted" && directions.size == 1 &&
            suggested != null && suggested.anchor in settled && markers.count { it in actions } == 1 &&
            amounts.all { it == suggested || it.anchor in balances }
        return PushExample(
            shape.joinToString("|"), amounts, suggested, directions.singleOrNull(), kind,
            day, cards.singleOrNull()?.groupValues?.get(1), final,
        )
    }
}
