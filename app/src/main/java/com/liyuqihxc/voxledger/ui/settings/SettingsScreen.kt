package com.liyuqihxc.voxledger.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liyuqihxc.voxledger.BuildConfig
import com.liyuqihxc.voxledger.ui.rememberAppContainer
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(rememberAppContainer())),
) {
    val apiKey by viewModel.apiKey.collectAsStateWithLifecycle()
    val model by viewModel.model.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val apiKeyInput by viewModel.apiKeyInput.collectAsStateWithLifecycle()
    val modelInput by viewModel.modelInput.collectAsStateWithLifecycle()
    val progress by viewModel.backupProgress.collectAsStateWithLifecycle()
    val backupMessage by viewModel.backupMessage.collectAsStateWithLifecycle()
    val prepared by viewModel.prepared.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        it?.let(viewModel::exportBackup)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(viewModel::prepareRestore)
    }
    fun exportBackup() {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss"))
        export.launch("VoxLedger-$stamp.zip")
    }
    LaunchedEffect(backupMessage, prepared) {
        backupMessage?.takeIf { prepared == null }?.let {
            snackbar.showSnackbar(it)
            viewModel.clearBackupMessage()
        }
    }

    prepared?.takeIf { progress == null }?.let { backup ->
        val date = Instant.ofEpochMilli(backup.createdAt).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        val hasCurrentData = backup.current.transactions > 0 || backup.current.invoices > 0
        AlertDialog(
            onDismissRequest = viewModel::cancelRestore,
            title = { Text("恢复备份") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("$date 的备份包含 ${backup.counts.transactions} 笔账目、${backup.counts.invoices} 份发票。")
                    if (hasCurrentData) {
                        Text("恢复会替换本机的 ${backup.current.transactions} 笔账目、${backup.current.invoices} 份发票及其关联。")
                        OutlinedButton(onClick = ::exportBackup) { Text("先备份当前数据") }
                        backupMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            },
            confirmButton = {
                Button(onClick = viewModel::confirmRestore) {
                    Text(if (hasCurrentData) "替换并恢复" else "恢复")
                }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelRestore) { Text("取消") } },
        )
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("设置") }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("数据备份", style = MaterialTheme.typography.titleMedium)
            Text(
                "备份 ZIP 未加密，含账目、出差事由、发票原件及关联。换机后需重新填写 API Key。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = progress == null, onClick = ::exportBackup) { Text("导出备份") }
                OutlinedButton(enabled = progress == null, onClick = { restore.launch(arrayOf("*/*")) }) {
                    Text("从备份恢复")
                }
            }
            progress?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
            Text("DeepSeek 接入", style = MaterialTheme.typography.titleMedium)
            Text(
                "API Key 仅保存在本机，并用 Android Keystore 加密。记账文本会发送到 DeepSeek 云端处理。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = viewModel::updateApiKeyInput,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("API Key") },
                placeholder = { Text(if (apiKey != null) "已设置，输入新值可覆盖" else "sk-...") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::saveApiKey) { Text("保存") }
                OutlinedButton(onClick = viewModel::clearApiKey) { Text("清除") }
                if (apiKey != null) {
                    Text(
                        "已设置",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            OutlinedTextField(
                value = modelInput.ifEmpty { model },
                onValueChange = viewModel::updateModelInput,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("模型") },
                supportingText = { Text("默认 deepseek-chat，可改为 deepseek-reasoner 等") },
                singleLine = true,
            )
            Button(onClick = viewModel::saveModel) { Text("保存模型") }

            HorizontalDivider()

            Text("语音识别", style = MaterialTheme.typography.titleMedium)
            Text(
                "使用本地离线 SenseVoice 引擎识别，语音不出本机。首次使用时需在记账页下载模型（约 228MB）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider()

            Text("关于", style = MaterialTheme.typography.titleMedium)
            Text(
                "言账 VoxLedger v${BuildConfig.VERSION_NAME}\n自然语言语音记账 · 数据保存在本机",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
