package com.liyuqihxc.voxledger.data.local

import android.net.Uri
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.liyuqihxc.voxledger.data.backup.MAX_INVOICE_BYTES
import com.liyuqihxc.voxledger.data.backup.fingerprint
import com.liyuqihxc.voxledger.data.repository.BackupRepository
import com.liyuqihxc.voxledger.data.repository.InvoiceRepository
import com.liyuqihxc.voxledger.data.repository.LedgerCounts
import com.liyuqihxc.voxledger.data.repository.TransactionRepository
import com.liyuqihxc.voxledger.model.TransactionType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.UUID

class BackupRestoreTest {
    @Test
    fun restoresAWholeLedgerWithOriginalAndInvalidatesUndoFromEarlierLedger() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repository = TransactionRepository(database)
        val files = InvoiceRepository(context, database, repository)
        val backup = BackupRepository(context, database, repository, files)
        val archive = File.createTempFile("ledger-test-", ".zip", context.cacheDir)
        val bytes = "%PDF-1.7\n${UUID.randomUUID()}".encodeToByteArray()
        val hash = bytes.inputStream().use { fingerprint(it, limit = MAX_INVOICE_BYTES) }
        val invoice = InvoiceEntity(hash.id, "发票.pdf", "application/pdf", hash.size, 1_000)
        val original = files.fileFor(invoice.id)
        val first = TransactionEntity(
            1, TransactionType.EXPENSE, 5_800, "lodging", "酒店", 20_000, "酒店消费", true, "出差", 1_000,
        )
        val second = first.copy(id = 2, amountCents = 6_300)
        val links = listOf(InvoiceLink(1, invoice.id), InvoiceLink(2, invoice.id))
        val transactionDao = database.transactionDao()
        val invoiceDao = database.invoiceDao()
        try {
            val staged = files.stagingFile()
            try {
                staged.writeBytes(bytes)
                files.install(staged, invoice.id)
            } finally {
                staged.delete()
            }
            transactionDao.insertRestored(listOf(first, second))
            invoiceDao.insert(invoice)
            invoiceDao.link(links)
            val uri = Uri.fromFile(archive)
            assertEquals(LedgerCounts(2, 1), backup.export(uri))

            files.delete(invoice.id)
            transactionDao.clear()
            transactionDao.insertRestored(listOf(first.copy(id = 90), first.copy(id = 91)))
            val pendingUndo = requireNotNull(repository.delete(90))
            backup.prepareRestore(uri).use {
                assertEquals(LedgerCounts(1, 0), it.current)
                assertEquals(LedgerCounts(2, 1), it.counts)
                backup.restore(it)
            }

            assertEquals(listOf(first, second), transactionDao.snapshot())
            assertEquals(listOf(invoice), invoiceDao.snapshot())
            assertEquals(links, invoiceDao.linkSnapshot())
            assertArrayEquals(bytes, original.readBytes())
            assertFalse(repository.undoDelete(pendingUndo))
            assertNull(transactionDao.getById(91))
        } finally {
            database.close()
            original.delete()
            archive.delete()
        }
    }
}
