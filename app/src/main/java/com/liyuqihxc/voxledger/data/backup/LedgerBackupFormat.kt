package com.liyuqihxc.voxledger.data.backup

import com.liyuqihxc.voxledger.data.local.InvoiceEntity
import com.liyuqihxc.voxledger.data.local.InvoiceLink
import com.liyuqihxc.voxledger.data.local.TransactionEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@Serializable
internal data class LedgerBackup(
    val formatVersion: Int,
    val createdAt: Long,
    val transactions: List<TransactionEntity>,
    val invoices: List<InvoiceEntity>,
    val links: List<InvoiceLink>,
)

internal class InvalidLedgerBackup(message: String) : IOException(message)

internal object LedgerBackupFormat {
    const val VERSION = 1
    private const val MANIFEST = "ledger.json"
    private const val MAX_MANIFEST_BYTES = 32L * 1024 * 1024
    private val headerJson = Json { ignoreUnknownKeys = true }

    fun write(output: OutputStream, backup: LedgerBackup, fileFor: (String) -> File) {
        val manifest = Json.encodeToString(LedgerBackup.serializer(), backup).encodeToByteArray()
        if (manifest.size > MAX_MANIFEST_BYTES) throw IOException("账目数据超出备份格式上限")
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest)
            zip.closeEntry()
            for (invoice in backup.invoices) {
                zip.putNextEntry(ZipEntry(invoiceEntry(invoice.id)))
                val fingerprint = fileFor(invoice.id).inputStream().use {
                    fingerprint(it, zip, invoice.sizeBytes)
                }
                if (fingerprint.id != invoice.id || fingerprint.size != invoice.sizeBytes) {
                    throw IOException("发票文件损坏")
                }
                zip.closeEntry()
            }
        }
    }

    fun read(archive: File): LedgerBackup = try {
        ZipFile(archive).use { zip ->
            val entries = zip.entries().toList()
            val names = entries.map { it.name }.toSet()
            val manifest = zip.getEntry(MANIFEST) ?: invalid("文件缺少账目数据")
            val bytes = ByteArrayOutputStream()
            val crc = CRC32()
            CheckedInputStream(zip.getInputStream(manifest), crc).use {
                fingerprint(it, bytes, MAX_MANIFEST_BYTES)
            }
            if (crc.value != manifest.crc) invalid("账目数据校验失败")
            val contents = bytes.toString(Charsets.UTF_8.name())
            val backup = decode(contents)
            validateManifest(backup)
            val expected = backup.invoices.mapTo(mutableSetOf(MANIFEST)) { invoiceEntry(it.id) }
            if (names.size != entries.size || names != expected) invalid("备份中的文件清单不匹配")
            for (invoice in backup.invoices) {
                val file = zip.getEntry(invoiceEntry(invoice.id))
                if (file.size != invoice.sizeBytes) invalid("发票文件大小不匹配")
                val hash = zip.getInputStream(file).use {
                    fingerprint(it, limit = invoice.sizeBytes)
                }
                if (hash.id != invoice.id || hash.size != invoice.sizeBytes) invalid("发票文件校验失败")
            }
            backup
        }
    } catch (error: InvalidLedgerBackup) {
        throw error
    } catch (_: IOException) {
        invalid("无法读取备份，文件可能不完整或已损坏")
    }

    fun invoiceEntry(id: String): String = "invoices/$id"

    private fun decode(contents: String): LedgerBackup {
        @Serializable
        data class Header(val formatVersion: Int)

        return try {
            val header = headerJson.decodeFromString<Header>(contents)
            if (header.formatVersion != VERSION) invalid("此版本的言账无法恢复该备份")
            Json.decodeFromString<LedgerBackup>(contents)
        } catch (_: SerializationException) {
            invalid("账目数据格式无效")
        } catch (_: IllegalArgumentException) {
            invalid("账目数据格式无效")
        }
    }

    private fun validateManifest(backup: LedgerBackup) {
        val transactions = backup.transactions.map { it.id }.toSet()
        val invoices = backup.invoices.map { it.id }.toSet()
        if (transactions.size != backup.transactions.size || invoices.size != backup.invoices.size ||
            backup.links.size != backup.links.toSet().size
        ) invalid("备份包含重复记录")
        val dateRange = LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()
        if (backup.transactions.any { it.id <= 0 || it.amountCents <= 0 || it.dateEpochDay !in dateRange }) {
            invalid("备份包含无效账目")
        }
        if (backup.invoices.any {
            !invoiceIdPattern.matches(it.id) || it.sizeBytes !in 1..MAX_INVOICE_BYTES ||
                !validInvoiceName(it.fileName) || !validInvoiceMime(it.mimeType)
        }) invalid("备份包含无效发票")
        if (backup.links.any { it.transactionId !in transactions || it.invoiceId !in invoices }) {
            invalid("备份包含无效发票关联")
        }
    }

    private fun invalid(message: String): Nothing = throw InvalidLedgerBackup(message)
}

internal const val MAX_INVOICE_BYTES = 50L * 1024 * 1024
internal val invoiceIdPattern = Regex("[a-f0-9]{64}")

internal fun validInvoiceMime(mimeType: String): Boolean =
    mimeType == "application/pdf" || Regex("image/[a-z0-9.+-]+").matches(mimeType)

internal fun validInvoiceName(name: String): Boolean =
    name.isNotBlank() && name.length <= 255 && name != "." && name != ".." &&
        name.none { it == '/' || it == '\\' || it.isISOControl() }

internal data class Fingerprint(val id: String, val size: Long)

internal fun fingerprint(input: InputStream, output: OutputStream? = null, limit: Long): Fingerprint {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var size = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        size += read
        if (size > limit) throw IOException("文件超过大小限制")
        digest.update(buffer, 0, read)
        output?.write(buffer, 0, read)
    }
    val hex = "0123456789abcdef"
    val id = buildString {
        for (byte in digest.digest()) {
            val value = byte.toInt() and 0xff
            append(hex[value shr 4])
            append(hex[value and 0xf])
        }
    }
    return Fingerprint(id, size)
}
