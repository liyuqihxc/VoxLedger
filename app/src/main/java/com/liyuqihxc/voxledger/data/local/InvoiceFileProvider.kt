package com.liyuqihxc.voxledger.data.local

import android.net.Uri
import androidx.core.content.FileProvider
import com.liyuqihxc.voxledger.data.backup.validInvoiceMime

class InvoiceFileProvider : FileProvider() {
    override fun getType(uri: Uri): String? =
        uri.getQueryParameter("mimeType")?.takeIf(::validInvoiceMime) ?: super.getType(uri)
}
