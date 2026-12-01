package com.liyuqihxc.voxledger.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.liyuqihxc.voxledger.data.backup.MAX_INVOICE_BYTES
import com.liyuqihxc.voxledger.data.backup.fingerprint
import com.liyuqihxc.voxledger.data.backup.invoiceIdPattern
import com.liyuqihxc.voxledger.data.backup.validInvoiceMime
import com.liyuqihxc.voxledger.data.backup.validInvoiceName
import com.liyuqihxc.voxledger.data.local.AppDatabase
import com.liyuqihxc.voxledger.data.local.InvoiceEntity
import com.liyuqihxc.voxledger.data.local.InvoiceLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class InvoiceRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val transactions: TransactionRepository,
) {
    private val dao = database.invoiceDao()
    private val resolver = context.contentResolver
    private val directory = File(context.filesDir, "invoices")

    val invoices = dao.observeInvoices()
    val links = dao.observeLinks()

    fun observeForTransaction(id: Long) = dao.observeForTransaction(id)

    suspend fun import(uri: Uri, transactionId: Long?): Boolean = withContext(Dispatchers.IO) {
        val originalName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        val fileName = originalName?.takeIf(::validInvoiceName) ?: "发票"
        val mimeType = resolver.getType(uri)?.lowercase()?.takeIf(::validInvoiceMime)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
                ?.takeIf(::validInvoiceMime)
            ?: throw IOException("请选择 PDF 或图片")
        val staged = stagingFile()
        try {
            val hash = resolver.openInputStream(uri)?.use { input ->
                staged.outputStream().buffered().use { fingerprint(input, it, MAX_INVOICE_BYTES) }
            } ?: throw IOException("无法读取发票文件")
            if (hash.size == 0L) throw IOException("发票文件为空")
            val invoice = InvoiceEntity(hash.id, fileName, mimeType, hash.size, System.currentTimeMillis())
            transactions.withLedgerLock {
                withContext(NonCancellable) {
                    val existing = dao.get(invoice.id)
                    val target = fileFor(invoice.id)
                    try {
                        install(staged, invoice.id)
                        database.withTransaction {
                            if (transactionId != null && database.transactionDao().getById(transactionId) == null) {
                                throw IOException("这笔账目已不存在")
                            }
                            if (existing == null) dao.insert(invoice)
                            if (transactionId != null) dao.link(listOf(InvoiceLink(transactionId, invoice.id)))
                        }
                    } catch (error: Exception) {
                        if (existing == null) target.delete()
                        throw error
                    }
                    existing != null
                }
            }
        } finally {
            staged.delete()
        }
    }

    suspend fun changeLinks(id: String, add: Set<Long>, remove: Set<Long>) = transactions.withLedgerLock {
        database.withTransaction {
            if (dao.get(id) == null) throw IOException("发票已不存在")
            val valid = add.filter { database.transactionDao().getById(it) != null }
            dao.link(valid.map { InvoiceLink(it, id) })
            remove.toList().chunked(500).forEach { dao.unlink(id, it) }
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        transactions.withLedgerLock {
            withContext(NonCancellable) {
                dao.delete(id)
                fileFor(id).delete()
            }
        }
    }

    fun viewUri(invoice: InvoiceEntity): Uri {
        val file = fileFor(invoice.id)
        if (!file.isFile) throw IOException("找不到发票原件")
        return FileProvider.getUriForFile(context, "${context.packageName}.invoices", file, invoice.fileName)
            .buildUpon().appendQueryParameter("mimeType", invoice.mimeType).build()
    }

    internal fun fileFor(id: String): File {
        require(invoiceIdPattern.matches(id))
        return File(directory, id)
    }

    internal fun stagingFile(): File {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("无法创建发票目录")
        }
        return File.createTempFile("import-", ".tmp", directory)
    }

    internal fun install(staged: File, id: String) {
        if (!staged.renameTo(fileFor(id))) {
            throw IOException("无法保存发票原件")
        }
    }
}
