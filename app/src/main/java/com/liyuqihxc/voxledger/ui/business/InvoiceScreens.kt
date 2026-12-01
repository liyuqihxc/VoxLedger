package com.liyuqihxc.voxledger.ui.business

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liyuqihxc.voxledger.model.matchesTrip
import com.liyuqihxc.voxledger.model.normalizedTripName
import com.liyuqihxc.voxledger.ui.components.DetailTopBar
import com.liyuqihxc.voxledger.ui.components.TransactionRow
import com.liyuqihxc.voxledger.ui.rememberAppContainer
import java.io.IOException

@Composable
fun InvoiceLibraryScreen(
    transactionId: Long?,
    onBack: () -> Unit,
    onInvoice: (String) -> Unit,
    viewModel: InvoicesViewModel = viewModel(factory = InvoicesViewModel.factory(rememberAppContainer())),
) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val transaction = transactions.firstOrNull { it.id == transactionId }
    val snackbar = invoiceSnackbar(viewModel)
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importInvoice(it, transactionId) }
    }

    Scaffold(
        topBar = { DetailTopBar(if (transactionId == null) "发票库" else "关联发票", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val current = library
        val counts = current?.links.orEmpty().groupingBy { it.invoiceId }.eachCount()
        val linkedIds = current?.links.orEmpty().filter { it.transactionId == transactionId }.mapTo(mutableSetOf()) { it.invoiceId }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                transaction?.let {
                    TransactionRow(tx = it, onClick = onBack)
                }
                Button(
                    enabled = !busy && (transactionId == null || transaction != null),
                    onClick = { import.launch(arrayOf("application/pdf", "image/*")) },
                ) { Text("导入 PDF 或图片") }
                if (busy || current == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
            if (current != null && current.invoices.isEmpty()) {
                item { Text("发票库还没有文件", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(current?.invoices.orEmpty(), key = { it.id }) { invoice ->
                val linked = invoice.id in linkedIds
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        TextButton(onClick = { onInvoice(invoice.id) }) {
                            Text(invoice.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            "已关联 ${counts[invoice.id] ?: 0} 笔账目",
                            modifier = Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (transactionId != null && transaction != null) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { viewModel.setLink(invoice.id, transactionId, !linked) },
                        ) { Text(if (linked) "解除关联" else "关联") }
                    }
                }
            }
        }
    }
}

@Composable
fun InvoiceDetailScreen(
    id: String,
    onBack: () -> Unit,
    viewModel: InvoicesViewModel = viewModel(factory = InvoicesViewModel.factory(rememberAppContainer())),
) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val edits by viewModel.edits.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = invoiceSnackbar(viewModel)
    val context = LocalContext.current
    val invoice = library?.invoices?.firstOrNull { it.id == id }
    val linked = library?.links.orEmpty().filter { it.invoiceId == id }.mapTo(mutableSetOf()) { it.transactionId }
    val candidates = transactions.filter { it.reimbursable || it.id in linked }
    val trips = candidates.map { it.tripName.normalizedTripName().orEmpty() }.distinct()
    var selectedTrip by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val activeTrip = selectedTrip?.takeIf { it in trips }

    if (confirmDelete && invoice != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除发票文件？") },
            text = { Text("「${invoice.fileName}」及其 ${linked.size} 条关联将被删除。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteInvoice(id, onBack)
                }) { Text("删除发票", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }

    Scaffold(
        topBar = { DetailTopBar("发票详情", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (invoice != null && edits.isNotEmpty()) {
                Button(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    enabled = !busy,
                    onClick = { viewModel.saveLinks(id) },
                ) { Text("保存关联（${edits.size} 笔更改）") }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                library == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                invoice == null -> item { Text("这份发票已不存在") }
                else -> {
                    item {
                        Text(invoice.fileName, style = MaterialTheme.typography.titleLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !busy, onClick = {
                                try {
                                    val uri = viewModel.viewUri(invoice)
                                    context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, invoice.mimeType)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    })
                                } catch (_: ActivityNotFoundException) {
                                    viewModel.message.value = "手机上没有可打开此格式的应用"
                                } catch (_: IOException) {
                                    viewModel.message.value = "找不到发票原件"
                                } catch (_: SecurityException) {
                                    viewModel.message.value = "无法打开此发票文件"
                                }
                            }) { Text("打开原件") }
                            TextButton(enabled = !busy, onClick = { confirmDelete = true }) {
                                Text("删除发票", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("关联账目 · 已关联 ${linked.size} 笔", style = MaterialTheme.typography.titleMedium)
                    }
                    if (candidates.isEmpty()) {
                        item { Text("暂无可关联的出差账目", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        item { TripFilters(trips, activeTrip) { selectedTrip = it } }
                        items(
                            candidates.filter { it.tripName.matchesTrip(activeTrip) },
                            key = { it.id },
                        ) { transaction ->
                            val wasLinked = transaction.id in linked
                            val checked = edits[transaction.id] ?: wasLinked
                            val toggle = { viewModel.editLink(transaction.id, !checked, wasLinked) }
                            TransactionRow(tx = transaction, onClick = { if (!busy) toggle() }, trailing = {
                                Checkbox(checked = checked, enabled = !busy, onCheckedChange = { toggle() })
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun invoiceSnackbar(viewModel: InvoicesViewModel): SnackbarHostState {
    val snackbar = remember { SnackbarHostState() }
    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.message.value = null
        }
    }
    return snackbar
}
