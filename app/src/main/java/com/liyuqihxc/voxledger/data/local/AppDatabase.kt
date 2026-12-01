package com.liyuqihxc.voxledger.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [TransactionEntity::class, InvoiceEntity::class, InvoiceLink::class],
    version = 2,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun invoiceDao(): InvoiceDao

    companion object {
        internal val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE invoices (
                        id TEXT NOT NULL PRIMARY KEY, fileName TEXT NOT NULL, mimeType TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL, importedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE invoice_links (
                        transactionId INTEGER NOT NULL, invoiceId TEXT NOT NULL,
                        PRIMARY KEY (transactionId, invoiceId),
                        FOREIGN KEY (transactionId) REFERENCES transactions(id) ON DELETE CASCADE,
                        FOREIGN KEY (invoiceId) REFERENCES invoices(id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX index_invoice_links_invoiceId ON invoice_links(invoiceId)")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "voxledger.db",
                ).addMigrations(migration1To2).build().also { instance = it }
            }
    }
}
