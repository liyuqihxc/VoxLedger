package com.liyuqihxc.voxledger.logic

import com.liyuqihxc.voxledger.model.Transaction
import com.liyuqihxc.voxledger.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class LedgerSummaryTest {
    @Test
    fun excludesOnlyBusinessExpensesAndRefunds() {
        val transactions = listOf(
            transaction(TransactionType.EXPENSE, 1_000),
            transaction(TransactionType.EXPENSE, 5_000, business = true),
            transaction(TransactionType.REFUND, 200),
            transaction(TransactionType.REFUND, 400, business = true),
            transaction(TransactionType.INCOME, 10_000),
            transaction(TransactionType.INCOME, 1_000, business = true),
            transaction(TransactionType.TRANSFER, 99_000, business = true),
        )
        val all = summarizeMonth(transactions, includeBusiness = true)
        assertEquals(6_000L, all.expenseCents)
        assertEquals(11_600L, all.incomeCents)
        assertEquals(5_600L, all.balanceCents)

        val personal = summarizeMonth(transactions, includeBusiness = false)
        assertEquals(1_000L, personal.expenseCents)
        assertEquals(11_200L, personal.incomeCents)
        assertEquals(10_200L, personal.balanceCents)
    }

    private fun transaction(type: TransactionType, amount: Long, business: Boolean = false) = Transaction(
        type = type, amountCents = amount, category = "other", description = "",
        date = LocalDate.of(2026, 1, 1), sourceText = "", reimbursable = business,
    )
}
