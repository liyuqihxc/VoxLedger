package com.liyuqihxc.voxledger.data.repository

import androidx.room.withTransaction
import com.liyuqihxc.voxledger.data.local.AppDatabase
import com.liyuqihxc.voxledger.data.local.InvoiceLink
import com.liyuqihxc.voxledger.data.local.TransactionEntity
import com.liyuqihxc.voxledger.data.local.toDomain
import com.liyuqihxc.voxledger.data.local.toEntity
import com.liyuqihxc.voxledger.model.Categories
import com.liyuqihxc.voxledger.model.Transaction
import com.liyuqihxc.voxledger.model.TransactionDraft
import com.liyuqihxc.voxledger.model.normalizedTripName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

class TransactionRepository(private val database: AppDatabase) {
    private val dao = database.transactionDao()
    private val invoices = database.invoiceDao()
    private val writes = Mutex()
    private var restoreGeneration = 0L

    internal suspend fun <T> withLedgerLock(action: suspend () -> T): T =
        writes.withLock { action() }

    internal fun advanceRestoreGeneration() {
        restoreGeneration++
    }

    fun observeAll(): Flow<List<Transaction>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeBetween(start: LocalDate, end: LocalDate): Flow<List<Transaction>> =
        dao.observeBetween(start.toEpochDay(), end.toEpochDay())
            .map { list -> list.map { it.toDomain() } }

    fun observeReimbursable(): Flow<List<Transaction>> =
        dao.observeReimbursable().map { list -> list.map { it.toDomain() } }

    fun observe(id: Long): Flow<Transaction?> = dao.observeById(id).map { it?.toDomain() }

    fun observeTripNames(): Flow<List<String>> =
        observeReimbursable().map { list -> list.mapNotNull { it.tripName.normalizedTripName() }.distinct() }

    suspend fun addAll(drafts: List<TransactionDraft>, sourceText: String): List<Long> {
        val entities = drafts
            .filter { it.isComplete }
            .map { it.toTransaction(sourceText).toEntity() }
        return if (entities.isEmpty()) emptyList() else withLedgerLock { dao.insertAll(entities) }
    }

    suspend fun addManual(draft: TransactionDraft) = withLedgerLock {
        dao.insertAll(listOf(draft.toTransaction("").toEntity()))
    }

    suspend fun update(tx: Transaction, draft: TransactionDraft) = withLedgerLock {
        val edited = draft.toTransaction(tx.sourceText)
        dao.update(edited.copy(id = tx.id, createdAt = tx.createdAt).toEntity())
    }

    suspend fun delete(id: Long): DeletedTransaction? = withLedgerLock {
        database.withTransaction {
            val transaction = dao.getById(id) ?: return@withTransaction null
            val linkedIds = invoices.invoiceIdsForTransaction(id)
            dao.deleteById(id)
            DeletedTransaction(transaction, linkedIds, restoreGeneration)
        }
    }

    suspend fun undoDelete(deleted: DeletedTransaction): Boolean = withLedgerLock {
        if (deleted.generation != restoreGeneration) return@withLedgerLock false
        database.withTransaction {
            val id = deleted.transaction.id
            if (dao.getById(id) != null) return@withTransaction false
            dao.insertRestored(listOf(deleted.transaction))
            invoices.link(deleted.invoiceIds.mapNotNull { invoiceId ->
                invoices.get(invoiceId)?.let { InvoiceLink(id, invoiceId) }
            })
            true
        }
    }

    private fun TransactionDraft.toTransaction(sourceText: String): Transaction = Transaction(
        type = type,
        amountCents = amountCents ?: 0L,
        category = Categories.validFor(type, category),
        description = description.ifBlank { sourceText },
        date = date ?: LocalDate.now(),
        sourceText = sourceText,
        reimbursable = reimbursable,
        tripName = tripName.normalizedTripName().takeIf { reimbursable },
    )
}

class DeletedTransaction internal constructor(
    internal val transaction: TransactionEntity,
    internal val invoiceIds: List<String>,
    internal val generation: Long,
)

data class MonthSummary(
    val incomeCents: Long,
    val expenseCents: Long,
) {
    val balanceCents: Long get() = incomeCents - expenseCents
}
