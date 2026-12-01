package com.liyuqihxc.voxledger.data.local

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.liyuqihxc.voxledger.data.repository.TransactionRepository
import com.liyuqihxc.voxledger.model.TransactionDraft
import com.liyuqihxc.voxledger.model.TransactionType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AppDatabaseMigrationTest {
    @Test
    fun upgradesActualV1SchemaPreservingRowsAndSupportingInvoiceLinks() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "voxledger-migration-test.db"
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, 0, null).use { database ->
                createV1Ledger(database)
                database.version = 1
            }
            val database = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.migration1To2)
                .build()
            try {
                val transactions = database.transactionDao()
                val invoices = database.invoiceDao()
                val repository = TransactionRepository(database)
                val first = TransactionEntity(40, TransactionType.EXPENSE, 50_800, "lodging", "酒店",
                    20_000, "语音原文", true, " 北京出差 ", 7_000)
                val second = TransactionEntity(41, TransactionType.REFUND, 3_200, "other_income", "折扣",
                    20_001, "退款原文", false, null, 8_000)
                assertEquals(listOf(first, second), transactions.snapshot())

                val shared = InvoiceEntity("a".repeat(64), "酒店.pdf", "application/pdf", 256, 9_000)
                val other = InvoiceEntity("b".repeat(64), "附件.png", "image/png", 128, 9_001)
                invoices.insertRestored(listOf(shared, other))
                val links = listOf(InvoiceLink(40, shared.id), InvoiceLink(40, other.id), InvoiceLink(41, shared.id))
                invoices.link(links)
                assertEquals(links, invoices.linkSnapshot())

                repository.update(first.toDomain(), TransactionDraft(
                    TransactionType.EXPENSE, 51_000, "lodging", "改过的酒店",
                    LocalDate.ofEpochDay(20_000), true, "北京出差",
                ))
                val updated = first.copy(amountCents = 51_000, description = "改过的酒店", tripName = "北京出差")
                assertEquals(updated, transactions.getById(40))
                assertEquals(links, invoices.linkSnapshot())

                val deleted = requireNotNull(repository.delete(40))
                assertNull(transactions.getById(40))
                assertEquals(listOf(InvoiceLink(41, shared.id)), invoices.linkSnapshot())
                assertEquals(2, invoices.count())
                assertTrue(repository.undoDelete(deleted))
                assertEquals(updated, transactions.getById(40))
                assertEquals(links, invoices.linkSnapshot())
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createV1Ledger(database: SQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                type TEXT NOT NULL,
                amountCents INTEGER NOT NULL,
                category TEXT NOT NULL,
                description TEXT NOT NULL,
                dateEpochDay INTEGER NOT NULL,
                sourceText TEXT NOT NULL,
                reimbursable INTEGER NOT NULL,
                tripName TEXT,
                createdAtEpochMilli INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        database.execSQL(
            "INSERT INTO transactions VALUES (40, 'EXPENSE', 50800, 'lodging', '酒店', 20000, '语音原文', 1, ' 北京出差 ', 7000)",
        )
        database.execSQL(
            "INSERT INTO transactions VALUES (41, 'REFUND', 3200, 'other_income', '折扣', 20001, '退款原文', 0, NULL, 8000)",
        )
    }
}
