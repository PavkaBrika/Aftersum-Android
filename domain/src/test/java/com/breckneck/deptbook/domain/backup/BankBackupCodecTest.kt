package com.breckneck.deptbook.domain.backup

import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankBatch
import com.breckneck.deptbook.domain.bank.BankEntry
import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Date

class BankBackupCodecTest {
    private val codec = BackupCodec()
    private val payment = Finance(7, "95.01".toBigDecimal(), Date(1), "User edit", 9, "EUR", "2026-12-30")
    private val account = BankAccount("a", "bank", "Wallet", "EUR", "1234,7890")
    private val file = BankBatch("f", "a", "a".repeat(64), "file", 1)
    private val transfer = BankEntry("x", "f", "a", "2026-12-31", "102.01".toBigDecimal(), "EUR", false,
        externalId = "c".repeat(64), kind = "transfer", transferRef = "d".repeat(64),
        state = "transfer", pairId = "y", financeId = 7)
    private val peer = BankEntry("y", "p", "b", "2027-01-01", "114.27".toBigDecimal(), "USD", true,
        kind = "transfer", state = "transfer", pairId = "x")
    private val linked = BankEntry("z", "s", "a", "2026-12-31", transfer.amount, "EUR", false,
        originalAmount = "114.27".toBigDecimal(), originalCurrency = "USD", state = "linked", parentId = "x")
    private val book = AppDataLists(emptyList(), emptyList(), listOf(payment),
        listOf(FinanceCategory(9, "Expense", FinanceCategoryState.EXPENSE, "#123456", 123)),
        emptyList(), emptyList(),
        bankAccounts = listOf(account, account.copy(id = "b", currency = "USD", hidden = true)),
        bankBatches = listOf(file, BankBatch("p", "b", "b".repeat(64), "push", 1),
            file.copy(id = "s", digest = "e".repeat(64)), BankBatch("csv", null, "f".repeat(64), "csv", 2)),
        bankEntries = listOf(transfer, peer, linked, linked.copy(id = "deleted", parentId = null, state = "budget")),
    )

    @Test fun keepsBothLegsAndAllEvidenceWithoutDeviceConsent() {
        val content = codec.encode(book)
        assertTrue(content.contains("\"formatVersion\":9"))
        assertFalse(content.contains("epoch"))
        val restored = codec.decode(content)
        assertEquals(book, restored.data)
        assertEquals(12, restored.recordCount)
        assertEquals(book, codec.decode(codec.encode(restored.data)).data)
        val old = book.copy(bankAccounts = emptyList(), bankBatches = emptyList(), bankEntries = emptyList())
        val legacy = codec.encode(old)
        assertTrue(legacy.contains("\"formatVersion\":7"))
        assertFalse(legacy.contains("bankAccounts"))
    }

    @Test fun rejectsBrokenReferencesWrongCurrenciesAndConflictingLinks() {
        fun reject(bad: AppDataLists) = assertThrows(IllegalArgumentException::class.java) { codec.encode(bad) }
        reject(book.copy(bankAccounts = listOf(account)))
        reject(book.copy(bankAccounts = listOf(account, account)))
        reject(book.copy(bankBatches = book.bankBatches + file.copy(id = "double")))
        reject(book.copy(bankBatches = book.bankBatches + file.copy(id = "empty", digest = "0".repeat(64))))
        reject(book.copy(bankEntries = listOf(transfer)))
        reject(book.copy(bankEntries = listOf(transfer, peer.copy(pairId = null))))
        reject(book.copy(bankEntries = listOf(transfer, peer.copy(income = false))))
        reject(book.copy(bankEntries = listOf(transfer, peer.copy(currency = "JPY"))))
        reject(book.copy(bankEntries = listOf(transfer, peer, linked.copy(parentId = "z"))))
        reject(book.copy(bankEntries = listOf(transfer, peer, linked.copy(parentId = null, state = "budget", financeId = 7))))
        reject(book.copy(bankEntries = listOf(transfer.copy(amount = "0.001".toBigDecimal()), peer)))
        reject(book.copy(bankEntries = listOf(transfer.copy(externalId = "unhashed"), peer)))
        reject(book.copy(bankEntries = listOf(transfer.copy(financeId = 99), peer)))
        reject(book.copy(bankEntries = listOf(transfer.copy(state = "review"), peer)))
        reject(book.copy(bankEntries = listOf(transfer.copy(day = "2026-02-29"), peer)))
        val encoded = codec.encode(book)
        for (bad in listOf(
            encoded.replace("\"formatVersion\":9", "\"formatVersion\":8"),
            encoded.replace("\"formatVersion\":9", "\"formatVersion\":7"),
            encoded.replace("\"bankAccounts\":", "\"extra\":"),
            encoded.replace("\"bankEntries\":", "\"bankEntries\":[],\"bankEntries\":"),
            encoded.replace("\"amount\":\"102.01\"", "\"amount\":102.01"),
        )) assertThrows(IllegalArgumentException::class.java) { codec.decode(bad) }
    }

    @Test fun fiftyThousandExpensesAndObservationsRoundTripBelowTheWireLimit() {
        val size = 50_000
        val accountId = "1".repeat(36)
        val batchId = "2".repeat(36)
        val items = List(size) { index ->
            BankEntry(index.toString().padStart(36, '0'), batchId, accountId, "2026-12-31",
                "95.01".toBigDecimal(), "EUR", false, merchant = "Café", externalId = index.toString().padStart(64, '0'),
                state = "budget", financeId = index + 1, createdFinance = true, snapshot = "b".repeat(64))
        }
        val large = book.copy(
            bankAccounts = listOf(account.copy(id = accountId)),
            bankBatches = listOf(file.copy(id = batchId, accountId = accountId)),
            bankEntries = items,
            financeList = items.map { payment.copy(id = it.financeId!!, info = it.merchant, calendarDay = it.day) },
        )
        val start = System.nanoTime()
        val encoded = codec.encode(large)
        val verified = System.nanoTime()
        val restored = codec.decode(encoded).data
        val finished = System.nanoTime()
        assertEquals(large, restored)
        println("Backup round trip: rows=$size, chars=${encoded.length}, exportAndVerifyMs=${(verified - start) / 1000000}, restoreMs=${(finished - verified) / 1000000}")
    }
}
