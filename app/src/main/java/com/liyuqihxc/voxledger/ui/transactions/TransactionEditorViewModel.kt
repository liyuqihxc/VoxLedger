package com.liyuqihxc.voxledger.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.liyuqihxc.voxledger.data.local.InvoiceEntity
import com.liyuqihxc.voxledger.data.repository.InvoiceRepository
import com.liyuqihxc.voxledger.data.repository.TransactionRepository
import com.liyuqihxc.voxledger.di.AppContainer
import com.liyuqihxc.voxledger.model.Transaction
import com.liyuqihxc.voxledger.model.TransactionDraft
import com.liyuqihxc.voxledger.model.TransactionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class TransactionEditorViewModel(
    private val id: Long?,
    private val repository: TransactionRepository,
    invoices: InvoiceRepository,
) : ViewModel() {
    val draft = MutableStateFlow<TransactionDraft?>(if (id == null) emptyDraft() else null)
    val loading = MutableStateFlow(id != null)
    val missing = MutableStateFlow(false)
    val saving = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val tripNames = repository.observeTripNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val attachments = (id?.let(invoices::observeForTransaction) ?: flowOf(emptyList<InvoiceEntity>()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var original: Transaction? = null

    init {
        if (id != null) viewModelScope.launch {
            repository.observe(id).collect { transaction ->
                if (original == null && transaction != null) {
                    draft.value = TransactionDraft(
                        type = transaction.type,
                        amountCents = transaction.amountCents,
                        category = transaction.category,
                        description = transaction.description,
                        date = transaction.date,
                        reimbursable = transaction.reimbursable,
                        tripName = transaction.tripName,
                    )
                }
                original = transaction
                missing.value = transaction == null
                loading.value = false
            }
        }
    }

    fun save(onSaved: () -> Unit) {
        val edited = draft.value ?: return
        if (saving.value || missing.value || !edited.isReadyToSave()) return
        saving.value = true
        message.value = null
        viewModelScope.launch {
            try {
                val existing = original
                if (id == null) repository.addManual(edited)
                else if (existing != null) repository.update(existing, edited)
                onSaved()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                message.value = "保存账目失败，请重试"
            } finally {
                saving.value = false
            }
        }
    }

    companion object {
        fun factory(container: AppContainer, id: Long?): ViewModelProvider.Factory = viewModelFactory {
            initializer { TransactionEditorViewModel(id, container.transactionRepository, container.invoiceRepository) }
        }
    }
}

private fun emptyDraft() = TransactionDraft(
    type = TransactionType.EXPENSE, amountCents = null, category = "food",
    description = "", date = LocalDate.now(),
)

internal fun TransactionDraft.isReadyToSave(): Boolean = (amountCents ?: 0L) > 0 && date != null
