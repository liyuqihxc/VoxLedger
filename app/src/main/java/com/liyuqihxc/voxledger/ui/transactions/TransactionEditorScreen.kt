package com.liyuqihxc.voxledger.ui.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liyuqihxc.voxledger.ui.components.DetailTopBar
import com.liyuqihxc.voxledger.ui.record.TransactionDraftCard
import com.liyuqihxc.voxledger.ui.rememberAppContainer

@Composable
fun TransactionEditorScreen(
    id: Long?,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onManageInvoices: () -> Unit,
    onInvoice: (String) -> Unit,
    onSaved: () -> Unit = onBack,
    viewModel: TransactionEditorViewModel = viewModel(factory = TransactionEditorViewModel.factory(rememberAppContainer(), id)),
) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val missing by viewModel.missing.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val tripNames by viewModel.tripNames.collectAsStateWithLifecycle()
    val attachments by viewModel.attachments.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { DetailTopBar(if (id == null) "手动记一笔" else "账目详情", onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                loading -> CircularProgressIndicator()
                missing -> Text("这笔账目已不存在")
                else -> draft?.let { current ->
                    TransactionDraftCard(current, tripNames, onChange = { viewModel.draft.value = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !saving && current.isReadyToSave(),
                            onClick = { viewModel.save(onSaved) },
                        ) { Text(if (saving) "保存中…" else "保存账目") }
                        if (id != null) {
                            TextButton(enabled = !saving, onClick = onDelete) {
                                Text("删除账目", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (id != null && (current.reimbursable || attachments.isNotEmpty())) {
                        HorizontalDivider()
                        Text("发票", style = MaterialTheme.typography.titleMedium)
                        if (attachments.isEmpty()) Text("尚未关联发票")
                        attachments.forEach { invoice ->
                            TextButton(onClick = { onInvoice(invoice.id) }) { Text(invoice.fileName) }
                        }
                        OutlinedButton(onClick = onManageInvoices) {
                            Text(if (attachments.isEmpty()) "添加发票" else "管理关联发票")
                        }
                    }
                }
            }
        }
    }
}
