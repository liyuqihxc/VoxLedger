package com.liyuqihxc.voxledger.ui.business

import com.liyuqihxc.voxledger.data.local.InvoiceLink
import com.liyuqihxc.voxledger.model.Transaction
import com.liyuqihxc.voxledger.model.TransactionType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class BusinessLedgerTest {
    @Test
    fun tappingTripRecalculatesRowsAndTotalWithoutDatabaseChange() = runTest {
        val rows = MutableStateFlow(listOf(row(1, " 北京 "), row(2, "北京"), row(3, "上海"), row(4, " ")))
        val links = MutableStateFlow(emptyList<InvoiceLink>())
        val trip = MutableStateFlow<String?>(null)
        val missing = MutableStateFlow(false)
        val state = observeBusinessLedger(rows, links, trip, missing)
            .stateIn(backgroundScope, SharingStarted.Eagerly, BusinessLedger())
        runCurrent()
        assertEquals(1_000L, state.value.totalCents)
        assertEquals(listOf("北京", "上海", ""), state.value.trips)

        trip.value = "北京"
        runCurrent()
        assertEquals(listOf(1L, 2L), state.value.transactions.map { it.id })
        assertEquals(300L, state.value.totalCents)

        missing.value = true
        links.value = listOf(InvoiceLink(1, "invoice"))
        runCurrent()
        assertEquals(listOf(2L), state.value.transactions.map { it.id })
        assertEquals(200L, state.value.totalCents)
        assertEquals(1, state.value.invoiceCounts[1])

        trip.value = ""
        runCurrent()
        assertEquals(listOf(4L), state.value.transactions.map { it.id })

        trip.value = null
        missing.value = false
        runCurrent()
        assertEquals(4, state.value.transactions.size)
    }

    private fun row(id: Long, name: String) = Transaction(
        id = id, type = TransactionType.EXPENSE, amountCents = id * 100, category = "travel",
        description = "", date = LocalDate.of(2026, 1, 1), sourceText = "",
        reimbursable = true, tripName = name,
    )
}
