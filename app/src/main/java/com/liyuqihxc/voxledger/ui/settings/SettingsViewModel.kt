package com.liyuqihxc.voxledger.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.liyuqihxc.voxledger.data.repository.SettingsRepository
import com.liyuqihxc.voxledger.data.backup.InvalidLedgerBackup
import com.liyuqihxc.voxledger.data.repository.BackupRepository
import com.liyuqihxc.voxledger.data.repository.PreparedBackup
import com.liyuqihxc.voxledger.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val backups: BackupRepository,
) : ViewModel() {

    val apiKey: StateFlow<String?> = settings.apiKey
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val model: StateFlow<String> = settings.model
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsRepository.DEFAULT_MODEL)

    val speechEngine: StateFlow<String> = settings.speechEngine
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsRepository.ENGINE_SYSTEM)

    private val _apiKeyInput = MutableStateFlow("")
    val apiKeyInput: StateFlow<String> = _apiKeyInput.asStateFlow()

    private val _modelInput = MutableStateFlow("")
    val modelInput: StateFlow<String> = _modelInput.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _backupProgress = MutableStateFlow<String?>(null)
    val backupProgress = _backupProgress.asStateFlow()
    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage = _backupMessage.asStateFlow()
    private val _prepared = MutableStateFlow<PreparedBackup?>(null)
    val prepared = _prepared.asStateFlow()
    private var restoring = false

    fun exportBackup(uri: Uri) = runBackupOperation("正在导出备份…", "导出失败，请检查文件位置和可用空间") {
        val counts = backups.export(uri)
        _backupMessage.value = "已导出 ${counts.transactions} 笔账目、${counts.invoices} 份发票"
    }

    fun prepareRestore(uri: Uri) = runBackupOperation("正在读取和校验备份…", "无法读取备份文件") {
        _prepared.value?.close()
        _prepared.value = null
        _prepared.value = backups.prepareRestore(uri)
    }

    fun confirmRestore() {
        val backup = _prepared.value ?: return
        if (_backupProgress.value != null) return
        restoring = true
        runBackupOperation("正在恢复备份…", "恢复失败，当前账目已保留。请检查可用空间后重试") {
            try {
                backups.restore(backup)
                _backupMessage.value = "已恢复 ${backup.counts.transactions} 笔账目、${backup.counts.invoices} 份发票"
            } finally {
                _prepared.value = null
                backup.close()
                restoring = false
            }
        }
    }

    fun cancelRestore() {
        if (_backupProgress.value != null) return
        _prepared.value?.close()
        _prepared.value = null
    }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }

    private fun runBackupOperation(progress: String, failure: String, action: suspend () -> Unit) {
        if (_backupProgress.value != null) return
        _backupProgress.value = progress
        _backupMessage.value = null
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: InvalidLedgerBackup) {
                _backupMessage.value = error.message
            } catch (_: Exception) {
                _backupMessage.value = failure
            } finally {
                _backupProgress.value = null
            }
        }
    }

    override fun onCleared() {
        if (!restoring) _prepared.value?.close()
    }
    fun updateApiKeyInput(value: String) {
        _apiKeyInput.value = value
    }

    fun updateModelInput(value: String) {
        _modelInput.value = value
    }

    fun saveApiKey() {
        viewModelScope.launch {
            settings.setApiKey(_apiKeyInput.value)
            _apiKeyInput.value = ""
            _message.value = "API Key 已保存"
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            settings.setApiKey("")
            _message.value = "API Key 已清除"
        }
    }

    fun saveModel() {
        viewModelScope.launch {
            settings.setModel(_modelInput.value.ifBlank { SettingsRepository.DEFAULT_MODEL })
            _message.value = "模型已保存"
        }
    }

    fun selectSpeechEngine(engine: String) {
        viewModelScope.launch {
            settings.setSpeechEngine(engine)
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container.settingsRepository, container.backupRepository) }
        }
    }
}
