package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.ActionType
import com.example.scanner.AppEntry
import com.example.scanner.SafetyLevel
import com.example.ui.components.AppDetailActionSheet
import com.example.ui.components.AppIconImage
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SafetyBadge
import com.example.ui.components.VitalWarningDialog
import com.example.ui.components.formatApkSize
import com.example.ui.components.safetyAccentColor
import com.example.ui.state.AppFilter
import com.example.ui.state.PendingSingleAction
import com.example.ui.state.SortOption
import com.example.ui.theme.LocalSafetyColors

@Composable
fun AppsScreen(
    allApps: List<AppEntry>,
    filteredApps: List<AppEntry>,
    isLoading: Boolean,
    searchQuery: String,
    activeFilter: AppFilter,
    sortOption: SortOption,
    selectedPackages: Set<String>,
    onSearchChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onRefresh: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onSingleAction: (AppEntry, ActionType) -> Unit,
    onBulkAction: (ActionType) -> Unit,
    modifier: Modifier = Modifier
) {
    var inspectedApp by remember { mutableStateOf<AppEntry?>(null) }
    var vitalWarning by remember { mutableStateOf<PendingSingleAction?>(null) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val bloatCount = remember(allApps) {
        allApps.count { it.isSystemApp && it.safetyLevel == SafetyLevel.SAFE && !it.isUninstalledForUser0 }
    }
    val removedCount = remember(allApps) {
        allApps.count { it.isUninstalledForUser0 || !it.isEnabled }
    }
    val safety = LocalSafetyColors.current

    val handleActionRequest: (AppEntry, ActionType) -> Unit = { entry, action ->
        if (entry.safetyLevel == SafetyLevel.VITAL && action != ActionType.RESTORED) {
            vitalWarning = PendingSingleAction(entry, action)
        } else {
            onSingleAction(entry, action)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact stats summary bar
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                StatCard(
                    title = "Total",
                    value = allApps.size.toString(),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "Bloatware",
                    value = bloatCount.toString(),
                    accent = safety.safeAccent,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "Nonaktif",
                    value = removedCount.toString(),
                    accent = safety.cautionAccent,
                    modifier = Modifier.weight(1f)
                )
            }

            // Live search input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = {
                    Text(
                        "Cari nama aplikasi atau package…",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("apps_search_input")
            )

            // Horizontal filter chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                AppFilter.entries.forEach { filter ->
                    val selected = filter == activeFilter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterChange(filter) },
                        label = { Text(filter.labelId, maxLines = 1) },
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                    )
                }
            }

            // Utility action bar: count, sort, select all, refresh
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp)
            ) {
                Text(
                    text = "${filteredApps.size} aplikasi",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                Box {
                    TextButton(
                        onClick = { sortMenuExpanded = true },
                        modifier = Modifier.testTag("sort_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sort,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(sortOption.labelId, maxLines = 1)
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        SortOption.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.labelId) },
                                onClick = {
                                    onSortChange(opt)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = if (selectedPackages.isNotEmpty()) onClearSelection else onSelectAll,
                    modifier = Modifier.testTag("select_all_button")
                ) {
                    Icon(
                        imageVector = if (selectedPackages.isNotEmpty()) {
                            Icons.Rounded.CheckBox
                        } else {
                            Icons.Rounded.SelectAll
                        },
                        contentDescription = if (selectedPackages.isNotEmpty()) {
                            "Bersihkan pilihan"
                        } else {
                            "Pilih semua non-vital"
                        },
                        tint = if (selectedPackages.isNotEmpty()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_apps_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Pindai ulang aplikasi",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // List Content
            if (isLoading && allApps.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Memindai paket aplikasi…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (filteredApps.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.SearchOff,
                    title = "Tidak ada aplikasi ditemukan",
                    subtitle = "Coba ubah filter atau kata kunci pencarian."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = if (selectedPackages.isNotEmpty()) 112.dp else 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("apps_list")
                ) {
                    items(
                        items = filteredApps,
                        key = { it.packageName }
                    ) { app ->
                        AppItemCard(
                            app = app,
                            isSelected = app.packageName in selectedPackages,
                            onCardClick = {
                                if (selectedPackages.isNotEmpty()) {
                                    onToggleSelect(app.packageName)
                                } else {
                                    inspectedApp = app
                                }
                            },
                            onToggleSelect = { onToggleSelect(app.packageName) }
                        )
                    }
                }
            }
        }

        // Floating Bulk Action Bar
        AnimatedVisibility(
            visible = selectedPackages.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 8.dp,
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bulk_action_bar")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Batal pilih")
                        }
                        Text(
                            text = "${selectedPackages.size} dipilih",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = { onBulkAction(ActionType.RESTORED) },
                            modifier = Modifier.testTag("bulk_restore_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = "Pulihkan massal",
                                tint = safety.safeAccent
                            )
                        }
                        IconButton(
                            onClick = { onBulkAction(ActionType.DISABLED) },
                            modifier = Modifier.testTag("bulk_disable_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AcUnit,
                                contentDescription = "Bekukan massal",
                                tint = safety.cautionAccent
                            )
                        }
                        IconButton(
                            onClick = { onBulkAction(ActionType.UNINSTALLED) },
                            modifier = Modifier.testTag("bulk_uninstall_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Hapus massal",
                                tint = safety.vitalAccent
                            )
                        }
                    }
                }
            }
        }
    }

    inspectedApp?.let { app ->
        AppDetailActionSheet(
            app = app,
            onDismiss = { inspectedApp = null },
            onActionRequested = handleActionRequest
        )
    }

    vitalWarning?.let { pending ->
        VitalWarningDialog(
            app = pending.app,
            actionType = pending.actionType,
            onConfirm = {
                val target = pending
                vitalWarning = null
                onSingleAction(target.app, target.actionType)
            },
            onDismiss = { vitalWarning = null }
        )
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(accent)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun AppItemCard(
    app: AppEntry,
    isSelected: Boolean,
    onCardClick: () -> Unit,
    onToggleSelect: () -> Unit
) {
    val accent = safetyAccentColor(app.safetyLevel)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onCardClick)
            .testTag("app_card_${app.packageName}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
        ) {
            // Subtle vertical safety accent indicator
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent.copy(alpha = 0.85f))
            )
            Spacer(Modifier.width(10.dp))

            AppIconImage(
                packageName = app.packageName,
                contentDescription = app.appName,
                size = 44.dp
            )
            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SafetyBadge(level = app.safetyLevel)
                    if (app.isUninstalledForUser0) {
                        StatusMiniTag("Dihapus")
                    } else if (!app.isEnabled) {
                        StatusMiniTag("Dibekukan")
                    }
                    if (app.apkSizeBytes > 0L) {
                        Text(
                            text = formatApkSize(app.apkSizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.testTag("app_checkbox_${app.packageName}")
            )
        }
    }
}

@Composable
private fun StatusMiniTag(label: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}
