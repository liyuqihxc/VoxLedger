package com.liyuqihxc.voxledger.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.liyuqihxc.voxledger.data.repository.MonthSummary
import com.liyuqihxc.voxledger.data.repository.SettingsRepository
import com.liyuqihxc.voxledger.data.repository.TransactionRepository
import com.liyuqihxc.voxledger.di.AppContainer
import com.liyuqihxc.voxledger.logic.summarizeMonth
import com.liyuqihxc.voxledger.model.Transaction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    repository: TransactionRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val displayedMonth = MutableStateFlow(YearMonth.now())

    val yearMonth: StateFlow<YearMonth> = displayedMonth

    val transactions: StateFlow<List<Transaction>> = displayedMonth
        .flatMapLatest { ym ->
            repository.observeBetween(ym.atDay(1), ym.atEndOfMonth())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val includeBusiness = settings.includeBusiness.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), true,
    )

    val summary = combine(transactions, includeBusiness, ::summarizeMonth)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthSummary(0, 0))

    fun setIncludeBusiness(include: Boolean) {
        viewModelScope.launch { settings.setIncludeBusiness(include) }
    }

    fun previousMonth() {
        displayedMonth.value = displayedMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        displayedMonth.value = displayedMonth.value.plusMonths(1)
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(container.transactionRepository, container.settingsRepository) }
        }
    }
}
