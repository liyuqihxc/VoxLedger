package com.liyuqihxc.voxledger.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.liyuqihxc.voxledger.data.repository.DeletedTransaction
import com.liyuqihxc.voxledger.data.repository.TransactionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class DeleteTransactionViewModel(private val repository: TransactionRepository) : ViewModel() {
    private val events = Channel<DeletionMessage>(Channel.UNLIMITED)
    val messages = events.receiveAsFlow()

    fun delete(id: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                val deleted = repository.delete(id) ?: return@launch
                onDeleted()
                events.send(DeletionMessage("已删除账目", deleted))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                events.send(DeletionMessage("删除失败，请重试"))
            }
        }
    }

    fun undo(deleted: DeletedTransaction) {
        viewModelScope.launch {
            try {
                val restored = repository.undoDelete(deleted)
                events.send(DeletionMessage(if (restored) "已恢复账目" else "该删除已无法撤销"))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                events.send(DeletionMessage("恢复账目失败"))
            }
        }
    }

    companion object {
        fun factory(repository: TransactionRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { DeleteTransactionViewModel(repository) }
        }
    }
}

data class DeletionMessage(val text: String, val deleted: DeletedTransaction? = null)
