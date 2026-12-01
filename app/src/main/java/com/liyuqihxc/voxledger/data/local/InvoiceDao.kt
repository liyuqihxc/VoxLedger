package com.liyuqihxc.voxledger.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "invoices")
data class InvoiceEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val importedAt: Long,
)

@Serializable
@Entity(
    tableName = "invoice_links",
    primaryKeys = ["transactionId", "invoiceId"],
    foreignKeys = [
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"],
            childColumns = ["transactionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = InvoiceEntity::class, parentColumns = ["id"],
            childColumns = ["invoiceId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("invoiceId")],
)
data class InvoiceLink(val transactionId: Long, val invoiceId: String)

@Dao
interface InvoiceDao {
    @Query("SELECT * FROM invoices ORDER BY importedAt DESC, id")
    fun observeInvoices(): Flow<List<InvoiceEntity>>

    @Query(
        "SELECT invoices.* FROM invoices JOIN invoice_links ON invoices.id = invoice_links.invoiceId " +
            "WHERE invoice_links.transactionId = :transactionId ORDER BY importedAt DESC, id",
    )
    fun observeForTransaction(transactionId: Long): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoice_links")
    fun observeLinks(): Flow<List<InvoiceLink>>

    @Query("SELECT * FROM invoices ORDER BY id")
    suspend fun snapshot(): List<InvoiceEntity>

    @Query("SELECT * FROM invoice_links ORDER BY transactionId, invoiceId")
    suspend fun linkSnapshot(): List<InvoiceLink>

    @Query("SELECT invoiceId FROM invoice_links WHERE transactionId = :transactionId")
    suspend fun invoiceIdsForTransaction(transactionId: Long): List<String>

    @Query("SELECT * FROM invoices WHERE id = :id")
    suspend fun get(id: String): InvoiceEntity?

    @Query("SELECT COUNT(*) FROM invoices")
    suspend fun count(): Int

    @Insert
    suspend fun insert(invoice: InvoiceEntity)

    @Insert
    suspend fun insertRestored(invoices: List<InvoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun link(links: List<InvoiceLink>)

    @Query("DELETE FROM invoice_links WHERE invoiceId = :invoiceId AND transactionId IN (:transactionIds)")
    suspend fun unlink(invoiceId: String, transactionIds: List<Long>)

    @Query("DELETE FROM invoices WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM invoices")
    suspend fun clear()
}
