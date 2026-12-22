package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.BulkProgressDialog
import com.example.ui.components.ConnectionStatusChip
import com.example.ui.components.PairingBottomSheet
import com.example.ui.state.AppsRoute
import com.example.ui.state.DeBloatXViewModel
import com.example.ui.state.HistoryRoute
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeBloatXRoot(
    viewModel: DeBloatXViewModel,
    isDarkTheme: Boolean
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val discoveredServices by viewModel.discoveredServices.collectAsStateWithLifecycle()
    val isNsdScanning by viewModel.isNsdScanning.collectAsStateWithLifecycle()
    val allApps by viewModel.allApps.collectAsStateWithLifecycle()
    val filteredApps by viewModel.filteredApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val activeFilter by viewModel.activeFilter.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val selectedPackages by viewModel.selectedPackages.collectAsStateWithLifecycle()
    val historyList by viewModel.historyList.collectAsStateWithLifecycle()
    val showPairingSheet by viewModel.showPairingSheet.collectAsStateWithLifecycle()
    val bulkOperation by viewModel.bulkOperation.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val onAppsTab = currentDest?.hasRoute(AppsRoute::class) != false

    val navigateTo: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Column {
                            Text(
                                text = "DeBloatX",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    actions = {
                        ConnectionStatusChip(
                            state = connectionState,
                            onChipClick = { viewModel.setShowPairingSheet(true) },
                            onReconnectClick = { viewModel.reconnectLastEndpoint() }
                        )
                        Spacer(Modifier.width(2.dp))
                        IconButton(
                            onClick = { viewModel.toggleThemeMode() },
                            modifier = Modifier.testTag("theme_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isDarkTheme) {
                                    Icons.Rounded.LightMode
                                } else {
                                    Icons.Rounded.DarkMode
                                },
                                contentDescription = if (isDarkTheme) {
                                    "Aktifkan mode terang"
                                } else {
                                    "Aktifkan mode gelap"
                                },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        NavigationBarItem(
                            selected = onAppsTab,
                            onClick = { navigateTo(AppsRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (onAppsTab) Icons.Rounded.Apps else Icons.Outlined.Apps,
                                    contentDescription = null
                                )
                            },
                            label = { Text("Aplikasi") },
                            modifier = Modifier.testTag("nav_apps_tab")
                        )
                        NavigationBarItem(
                            selected = !onAppsTab,
                            onClick = { navigateTo(HistoryRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (!onAppsTab) Icons.Rounded.History else Icons.Outlined.History,
                                    contentDescription = null
                                )
                            },
                            label = { Text("Riwayat & Pulihkan") },
                            modifier = Modifier.testTag("nav_history_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NavigationRailItem(
                            selected = onAppsTab,
                            onClick = { navigateTo(AppsRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (onAppsTab) Icons.Rounded.Apps else Icons.Outlined.Apps,
                                    contentDescription = null
                                )
                            },
                            label = { Text("Aplikasi") }
                        )
                        NavigationRailItem(
                            selected = !onAppsTab,
                            onClick = { navigateTo(HistoryRoute) },
                            icon = {
                                Icon(
                                    imageVector = if (!onAppsTab) Icons.Rounded.History else Icons.Outlined.History,
                                    contentDescription = null
                                )
                            },
                            label = { Text("Riwayat") }
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = AppsRoute,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        composable<AppsRoute> {
                            AppsScreen(
                                allApps = allApps,
                                filteredApps = filteredApps,
                                isLoading = isLoadingApps,
                                searchQuery = searchQuery,
                                activeFilter = activeFilter,
                                sortOption = sortOption,
                                selectedPackages = selectedPackages,
                                onSearchChange = viewModel::updateSearchQuery,
                                onFilterChange = viewModel::setFilter,
                                onSortChange = viewModel::setSortOption,
                                onRefresh = viewModel::refreshApps,
                                onToggleSelect = viewModel::togglePackageSelection,
                                onSelectAll = viewModel::selectAllVisible,
                                onClearSelection = viewModel::clearSelection,
                                onSingleAction = viewModel::performSingleAction,
                                onBulkAction = viewModel::performBulkAction
                            )
                        }

                        composable<HistoryRoute> {
                            HistoryScreen(
                                historyList = historyList,
                                onRestore = viewModel::restoreFromHistory,
                                onExportBackup = { uri -> viewModel.exportBackupToUri(context, uri) },
                                onImportBackup = { uri -> viewModel.importBackupFromUri(context, uri) },
                                onClearAll = viewModel::clearHistory
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPairingSheet) {
        PairingBottomSheet(
            connectionState = connectionState,
            preferences = preferences,
            discoveredServices = discoveredServices,
            isScanning = isNsdScanning,
            onDismiss = { viewModel.setShowPairingSheet(false) },
            onRescan = viewModel::rescanNsd,
            onConnect = viewModel::connectAdb,
            onTestPairing = viewModel::testPairing,
            onDisconnect = viewModel::disconnectAdb,
            onShowMessage = viewModel::showMessage
        )
    }

    bulkOperation?.let { op ->
        BulkProgressDialog(
            state = op,
            onDismiss = viewModel::dismissBulkDialog
        )
    }
}
