package com.liyuqihxc.voxledger.data.backup

import com.liyuqihxc.voxledger.data.local.InvoiceEntity
import com.liyuqihxc.voxledger.data.local.InvoiceLink
import com.liyuqihxc.voxledger.data.local.TransactionEntity
import com.liyuqihxc.voxledger.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class LedgerBackupFormatTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun roundTripPreservesOriginalAndManyToManyInvoiceLinks() {
        val first = invoice("北京住宿.pdf", "%PDF-1")
        val second = invoice("行程单.pdf", "%PDF-2")
        val manifest = backup(
            invoices = listOf(first.first, second.first),
            links = listOf(
                InvoiceLink(1, first.first.id), InvoiceLink(2, first.first.id), InvoiceLink(2, second.first.id),
            ),
        )
        val zipped = write(manifest, first, second)
        assertEquals(manifest, LedgerBackupFormat.read(zipped))
        ZipFile(zipped).use { zip ->
            val entry = zip.getEntry(LedgerBackupFormat.invoiceEntry(first.first.id))
            assertEquals("%PDF-1", zip.getInputStream(entry).bufferedReader().use { it.readText() })
            assertEquals(3, zip.size())
        }
    }

    @Test
    fun acceptsEmptyLedgerForAFullRestore() {
        val empty = backup().copy(transactions = emptyList())
        assertEquals(empty, LedgerBackupFormat.read(write(empty)))
    }

    @Test
    fun rejectsInvoiceWithWrongContentsEvenWhenSizeAndZipAreValid() {
        val source = invoice("hotel.pdf", "%PDF-1")
        val valid = write(backup(invoices = listOf(source.first)), source)
        val corrupted = files.newFile()
        ZipFile(valid).use { zip ->
            ZipOutputStream(corrupted.outputStream()).use { output ->
                for (entry in zip.entries()) {
                    output.putNextEntry(ZipEntry(entry.name))
                    if (entry.name.startsWith("invoices/")) output.write("%PDF-2".toByteArray())
                    else zip.getInputStream(entry).use { it.copyTo(output) }
                    output.closeEntry()
                }
            }
        }
        assertThrows(InvalidLedgerBackup::class.java) { LedgerBackupFormat.read(corrupted) }
    }

    @Test
    fun rejectsMissingOriginalAndDanglingLinks() {
        val source = invoice("hotel.pdf", "%PDF-1")
        val valid = write(backup(invoices = listOf(source.first)), source)
        val missing = files.newFile()
        ZipFile(valid).use { zip ->
            val manifest = zip.getEntry("ledger.json")
            ZipOutputStream(missing.outputStream()).use { output ->
                output.putNextEntry(ZipEntry(manifest.name))
                zip.getInputStream(manifest).use { it.copyTo(output) }
            }
        }
        assertThrows(InvalidLedgerBackup::class.java) { LedgerBackupFormat.read(missing) }

        val dangling = write(backup(invoices = listOf(source.first), links = listOf(InvoiceLink(999, source.first.id))), source)
        assertThrows(InvalidLedgerBackup::class.java) { LedgerBackupFormat.read(dangling) }
    }

    @Test
    fun rejectsUnsupportedVersionAndDuplicateIds() {
        val valid = backup()
        assertThrows(InvalidLedgerBackup::class.java) {
            LedgerBackupFormat.read(write(valid.copy(formatVersion = 2)))
        }
        assertThrows(InvalidLedgerBackup::class.java) {
            LedgerBackupFormat.read(write(valid.copy(transactions = valid.transactions + valid.transactions.first())))
        }
    }

    private fun backup(
        invoices: List<InvoiceEntity> = emptyList(),
        links: List<InvoiceLink> = emptyList(),
    ) = LedgerBackup(
        formatVersion = LedgerBackupFormat.VERSION,
        createdAt = 2_000L,
        transactions = listOf(transaction(1), transaction(2)),
        invoices = invoices,
        links = links,
    )

    private fun transaction(id: Long) = TransactionEntity(
        id, TransactionType.EXPENSE, 12_300L, "lodging", "住宿", LocalDate.of(2026, 1, 1).toEpochDay(),
        "出差住宿", true, "北京出差", 1_000L,
    )

    private fun invoice(name: String, contents: String): Pair<InvoiceEntity, File> {
        val file = files.newFile().apply { writeText(contents) }
        val hash = file.inputStream().use { fingerprint(it, limit = MAX_INVOICE_BYTES) }
        return InvoiceEntity(hash.id, name, "application/pdf", hash.size, 1_000L) to file
    }

    private fun write(backup: LedgerBackup, vararg invoices: Pair<InvoiceEntity, File>): File {
        val originals = invoices.associate { (invoice, file) -> invoice.id to file }
        return files.newFile().apply {
            outputStream().use { LedgerBackupFormat.write(it, backup, originals::getValue) }
        }
    }
}
