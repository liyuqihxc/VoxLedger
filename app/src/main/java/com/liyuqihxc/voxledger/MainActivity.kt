package com.liyuqihxc.voxledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.liyuqihxc.voxledger.ui.business.BusinessScreen
import com.liyuqihxc.voxledger.ui.business.InvoiceDetailScreen
import com.liyuqihxc.voxledger.ui.business.InvoiceLibraryScreen
import com.liyuqihxc.voxledger.ui.history.HistoryScreen
import com.liyuqihxc.voxledger.ui.home.HomeScreen
import com.liyuqihxc.voxledger.ui.record.RecordScreen
import com.liyuqihxc.voxledger.ui.rememberAppContainer
import com.liyuqihxc.voxledger.ui.settings.SettingsScreen
import com.liyuqihxc.voxledger.ui.theme.VoxLedgerTheme
import com.liyuqihxc.voxledger.ui.transactions.DeleteTransactionViewModel
import com.liyuqihxc.voxledger.ui.transactions.TransactionEditorScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VoxLedgerTheme {
                VoxLedgerRoot()
            }
        }
    }
}

private data class BottomDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val bottomDestinations = listOf(
    BottomDestination("home", "首页", Icons.Default.Home),
    BottomDestination("history", "明细", Icons.AutoMirrored.Filled.List),
    BottomDestination("business", "出差", Icons.Default.Place),
    BottomDestination("settings", "设置", Icons.Default.Settings),
)

@Composable
private fun VoxLedgerRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val container = rememberAppContainer()
    val deletion: DeleteTransactionViewModel = viewModel(
        factory = DeleteTransactionViewModel.factory(container.transactionRepository),
    )
    val snackbar = remember { SnackbarHostState() }
    val back: () -> Unit = { navController.popBackStack() }
    val openTransaction: (Long) -> Unit = { navController.navigate("transaction/$it") }
    val openTransactionInvoices: (Long) -> Unit = { navController.navigate("transaction-invoices/$it") }
    val openInvoice: (String) -> Unit = { navController.navigate("invoice/$it") }
    LaunchedEffect(deletion) {
        deletion.messages.collect { message ->
            val deleted = message.deleted
            val result = snackbar.showSnackbar(
                message = message.text,
                actionLabel = if (deleted == null) null else "撤销",
                withDismissAction = deleted != null,
                duration = if (deleted == null) SnackbarDuration.Short else SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed && deleted != null) deletion.undo(deleted)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (currentRoute in bottomDestinations.map { it.route }) {
                NavigationBar {
                    bottomDestinations.forEach { destination ->
                        NavigationBarItem(
                            selected = currentRoute == destination.route,
                            onClick = {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(destination.icon, contentDescription = destination.label) },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(padding),
        ) {
            composable("home") {
                HomeScreen(onRecord = { navController.navigate("record") }, onTransaction = openTransaction)
            }
            composable("history") {
                HistoryScreen(onTransaction = openTransaction, onDelete = { deletion.delete(it) })
            }
            composable("business") {
                BusinessScreen(
                    onTransaction = openTransaction,
                    onInvoiceLibrary = { navController.navigate("invoices") },
                    onTransactionInvoices = openTransactionInvoices,
                )
            }
            composable("settings") { SettingsScreen() }
            composable("record") {
                RecordScreen(
                    onBack = back,
                    onSaved = back,
                    onManual = { navController.navigate("manual") },
                )
            }
            composable("manual") { entry ->
                TransactionEditorScreen(
                    id = null,
                    onBack = back,
                    onDelete = {},
                    onManageInvoices = {},
                    onInvoice = openInvoice,
                    onSaved = {
                        if (navController.currentBackStackEntry == entry) {
                            navController.popBackStack("home", inclusive = false)
                        }
                    },
                )
            }
            composable("transaction/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                val id = requireNotNull(entry.arguments).getLong("id")
                TransactionEditorScreen(
                    id = id,
                    onBack = back,
                    onDelete = {
                        deletion.delete(id) {
                            if (navController.currentBackStackEntry == entry) back()
                        }
                    },
                    onManageInvoices = { openTransactionInvoices(id) },
                    onInvoice = openInvoice,
                    onSaved = { if (navController.currentBackStackEntry == entry) back() },
                )
            }
            composable("invoices") {
                InvoiceLibraryScreen(transactionId = null, onBack = back, onInvoice = openInvoice)
            }
            composable(
                "transaction-invoices/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                InvoiceLibraryScreen(requireNotNull(entry.arguments).getLong("id"), back, openInvoice)
            }
            composable("invoice/{id}") { entry ->
                InvoiceDetailScreen(requireNotNull(entry.arguments?.getString("id")), onBack = {
                    if (navController.currentBackStackEntry == entry) back()
                })
            }
        }
    }
}
