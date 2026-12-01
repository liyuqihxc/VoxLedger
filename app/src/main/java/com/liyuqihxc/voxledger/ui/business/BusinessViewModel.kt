package com.liyuqihxc.voxledger.ui.business

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.liyuqihxc.voxledger.data.local.InvoiceLink
import com.liyuqihxc.voxledger.data.repository.InvoiceRepository
import com.liyuqihxc.voxledger.data.repository.TransactionRepository
import com.liyuqihxc.voxledger.di.AppContainer
import com.liyuqihxc.voxledger.model.Transaction
import com.liyuqihxc.voxledger.model.matchesTrip
import com.liyuqihxc.voxledger.model.normalizedTripName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class BusinessViewModel(
    transactions: TransactionRepository,
    invoices: InvoiceRepository,
) : ViewModel() {

    private val selectedTrip = MutableStateFlow<String?>(null)

    private val missingOnly = MutableStateFlow(false)

    val state = observeBusinessLedger(transactions.observeReimbursable(), invoices.links, selectedTrip, missingOnly)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BusinessLedger())

    fun selectTrip(trip: String?) {
        selectedTrip.value = trip
    }

    fun setMissingOnly(missing: Boolean) {
        missingOnly.value = missing
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { BusinessViewModel(container.transactionRepository, container.invoiceRepository) }
        }
    }
}

data class BusinessLedger(
    val trips: List<String> = emptyList(),
    val selectedTrip: String? = null,
    val missingOnly: Boolean = false,
    val transactions: List<Transaction> = emptyList(),
    val invoiceCounts: Map<Long, Int> = emptyMap(),
) {
    val totalCents: Long get() = transactions.sumOf { it.amountCents }
}

internal fun observeBusinessLedger(
    transactions: Flow<List<Transaction>>,
    links: Flow<List<InvoiceLink>>,
    selectedTrip: Flow<String?>,
    missingOnly: Flow<Boolean>,
): Flow<BusinessLedger> = combine(transactions, links, selectedTrip, missingOnly) { rows, invoiceLinks, trip, missing ->
    val trips = rows.map { it.tripName.normalizedTripName().orEmpty() }.distinct()
    val activeTrip = trip?.takeIf { it in trips }
    val counts = invoiceLinks.groupingBy { it.transactionId }.eachCount()
    val filtered = rows.filter {
        it.tripName.matchesTrip(activeTrip) && (!missing || it.id !in counts)
    }
    BusinessLedger(trips, activeTrip, missing, filtered, counts)
}
