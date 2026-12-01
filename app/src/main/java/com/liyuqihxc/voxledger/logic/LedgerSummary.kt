package com.liyuqihxc.voxledger.logic

import com.liyuqihxc.voxledger.data.repository.MonthSummary
import com.liyuqihxc.voxledger.model.Transaction
import com.liyuqihxc.voxledger.model.TransactionType

fun summarizeMonth(transactions: List<Transaction>, includeBusiness: Boolean): MonthSummary {
    var income = 0L
    var expense = 0L
    for (transaction in transactions) {
        val includeCost = includeBusiness || !transaction.reimbursable
        when (transaction.type) {
            TransactionType.INCOME -> income += transaction.amountCents
            TransactionType.REFUND -> if (includeCost) income += transaction.amountCents
            TransactionType.EXPENSE -> if (includeCost) expense += transaction.amountCents
            TransactionType.TRANSFER -> Unit
        }
    }
    return MonthSummary(income, expense)
}
