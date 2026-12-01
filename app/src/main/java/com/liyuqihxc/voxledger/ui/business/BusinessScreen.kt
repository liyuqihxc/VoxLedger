package com.liyuqihxc.voxledger.ui.business

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liyuqihxc.voxledger.logic.Money
import com.liyuqihxc.voxledger.ui.components.TransactionRow
import com.liyuqihxc.voxledger.ui.rememberAppContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessScreen(
    onTransaction: (Long) -> Unit,
    onInvoiceLibrary: () -> Unit,
    onTransactionInvoices: (Long) -> Unit,
    viewModel: BusinessViewModel = viewModel(factory = BusinessViewModel.factory(rememberAppContainer())),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("出差报销") }, actions = {
                TextButton(onClick = onInvoiceLibrary) { Text("发票库") }
            })
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("出差支出合计", style = MaterialTheme.typography.labelMedium)
                        Text(
                            Money.formatYuan(state.totalCents),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            if (state.trips.isNotEmpty() || state.missingOnly) {
                item {
                    TripFilters(state.trips, state.selectedTrip, viewModel::selectTrip)
                    FilterChip(
                        selected = state.missingOnly,
                        onClick = { viewModel.setMissingOnly(!state.missingOnly) },
                        label = { Text("未关联发票") },
                    )
                }
            }

            if (state.transactions.isEmpty()) {
                item {
                    Text(
                        if (state.missingOnly) "当前筛选下没有未关联发票的记录"
                        else "暂无出差记录。记账时打开「出差」开关即可归入此处。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(state.transactions, key = { it.id }) { tx ->
                    val count = state.invoiceCounts[tx.id] ?: 0
                    TransactionRow(tx = tx, onClick = { onTransaction(tx.id) }, trailing = {
                        TextButton(onClick = { onTransactionInvoices(tx.id) }) {
                            Text(if (count == 0) "添加发票" else "$count 份发票")
                        }
                    })
                }
            }
        }
    }
}

@Composable
internal fun TripFilters(trips: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("全部") },
            )
        }
        items(trips, key = { it }) { trip ->
            FilterChip(
                selected = selected == trip,
                onClick = { onSelect(trip) },
                label = { Text(trip.ifEmpty { "未填写事由" }) },
            )
        }
    }
}
