package com.liyuqihxc.voxledger.ui.business

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.liyuqihxc.voxledger.data.local.InvoiceEntity
import com.liyuqihxc.voxledger.data.local.InvoiceLink
import com.liyuqihxc.voxledger.data.repository.InvoiceRepository
import com.liyuqihxc.voxledger.data.repository.TransactionRepository
import com.liyuqihxc.voxledger.di.AppContainer
import com.liyuqihxc.voxledger.model.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

class InvoicesViewModel(
    private val repository: InvoiceRepository,
    transactions: TransactionRepository,
) : ViewModel() {
    val library = combine(repository.invoices, repository.links, ::InvoiceLibrary)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val transactions = transactions.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<Transaction>())
    val edits = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    fun importInvoice(uri: Uri, transactionId: Long?) = change("导入发票失败") {
        val reused = repository.import(uri, transactionId)
        message.value = when {
            reused && transactionId != null -> "文件已在发票库，已关联这笔账目"
            reused -> "这份文件已在发票库"
            transactionId != null -> "发票已导入并关联"
            else -> "发票已导入"
        }
    }

    fun setLink(id: String, transactionId: Long, linked: Boolean) = change("更新关联失败") {
        val ids = setOf(transactionId)
        repository.changeLinks(id, ids.takeIf { linked }.orEmpty(), ids.takeUnless { linked }.orEmpty())
        message.value = if (linked) "已关联发票" else "已解除关联"
    }

    fun editLink(transactionId: Long, checked: Boolean, wasLinked: Boolean) {
        edits.value = if (checked == wasLinked) edits.value - transactionId else edits.value + (transactionId to checked)
    }

    fun saveLinks(id: String) = change("保存关联失败") {
        val changes = edits.value
        repository.changeLinks(id, changes.filterValues { it }.keys, changes.filterValues { !it }.keys)
        edits.value = emptyMap()
        message.value = "已保存发票关联"
    }

    fun deleteInvoice(id: String, onDeleted: () -> Unit) = change("删除发票失败") {
        repository.delete(id)
        onDeleted()
    }

    fun viewUri(invoice: InvoiceEntity): Uri = repository.viewUri(invoice)

    private fun change(failure: String, action: suspend () -> Unit) {
        if (busy.value) return
        message.value = null
        busy.value = true
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                message.value = error.message ?: failure
            } catch (_: Exception) {
                message.value = failure
            } finally {
                busy.value = false
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { InvoicesViewModel(container.invoiceRepository, container.transactionRepository) }
        }
    }
}

data class InvoiceLibrary(val invoices: List<InvoiceEntity>, val links: List<InvoiceLink>)
