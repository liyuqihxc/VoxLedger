package com.liyuqihxc.voxledger.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.liyuqihxc.voxledger.data.backup.LedgerBackup
import com.liyuqihxc.voxledger.data.backup.LedgerBackupFormat
import com.liyuqihxc.voxledger.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

class BackupRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val transactions: TransactionRepository,
    private val invoices: InvoiceRepository,
) {
    private val transactionDao = database.transactionDao()
    private val invoiceDao = database.invoiceDao()
    private val resolver = context.contentResolver

    suspend fun export(uri: Uri): LedgerCounts = withContext(Dispatchers.IO) {
        transactions.withLedgerLock {
            val backup = database.withTransaction {
                LedgerBackup(
                    formatVersion = LedgerBackupFormat.VERSION,
                    createdAt = System.currentTimeMillis(),
                    transactions = transactionDao.snapshot(),
                    invoices = invoiceDao.snapshot(),
                    links = invoiceDao.linkSnapshot(),
                )
            }
            val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("无法写入备份文件")
            output.use { LedgerBackupFormat.write(it, backup, invoices::fileFor) }
            LedgerCounts(backup.transactions.size, backup.invoices.size)
        }
    }

    suspend fun prepareRestore(uri: Uri): PreparedBackup {
        var archive: File? = null
        try {
            return withContext(Dispatchers.IO) {
                val file = File.createTempFile("restore-", ".zip", context.cacheDir).also { archive = it }
                val input = resolver.openInputStream(uri) ?: throw IOException("无法打开备份文件")
                input.use { source -> file.outputStream().buffered().use { source.copyTo(it) } }
                val backup = LedgerBackupFormat.read(file)
                val current = database.withTransaction {
                    LedgerCounts(transactionDao.count(), invoiceDao.count())
                }
                PreparedBackup(file, backup, current)
            }
        } catch (error: Exception) {
            archive?.delete()
            throw error
        }
    }

    suspend fun restore(prepared: PreparedBackup) = withContext(Dispatchers.IO) {
        transactions.withLedgerLock {
            withContext(NonCancellable) {
                val backup = prepared.backup
                val oldIds = invoiceDao.snapshot().mapTo(mutableSetOf()) { it.id }
                val newIds = backup.invoices.mapTo(mutableSetOf()) { it.id }
                val installedIds = mutableSetOf<String>()
                try {
                    ZipFile(prepared.archive).use { archive ->
                        for (invoice in backup.invoices) {
                            val staged = invoices.stagingFile()
                            try {
                                val entry = archive.getEntry(LedgerBackupFormat.invoiceEntry(invoice.id))
                                archive.getInputStream(entry).use { input ->
                                    staged.outputStream().buffered().use { input.copyTo(it) }
                                }
                                invoices.install(staged, invoice.id)
                                installedIds.add(invoice.id)
                            } finally {
                                staged.delete()
                            }
                        }
                    }
                    database.withTransaction {
                        transactionDao.clear()
                        invoiceDao.clear()
                        transactionDao.insertRestored(backup.transactions)
                        invoiceDao.insertRestored(backup.invoices)
                        invoiceDao.link(backup.links)
                    }
                } catch (error: Exception) {
                    (installedIds - oldIds).forEach { invoices.fileFor(it).delete() }
                    throw error
                }
                transactions.advanceRestoreGeneration()
                (oldIds - newIds).forEach { invoices.fileFor(it).delete() }
            }
        }
    }
}

data class LedgerCounts(val transactions: Int, val invoices: Int)

class PreparedBackup internal constructor(
    internal val archive: File,
    internal val backup: LedgerBackup,
    val current: LedgerCounts,
) : Closeable {
    val createdAt: Long get() = backup.createdAt
    val counts = LedgerCounts(backup.transactions.size, backup.invoices.size)

    override fun close() {
        archive.delete()
    }
}
