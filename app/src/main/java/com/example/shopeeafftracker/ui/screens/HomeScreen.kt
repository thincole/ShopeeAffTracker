package com.example.shopeeafftracker.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shopeeafftracker.data.local.UpdateManager
import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.AccountGroups
import com.example.shopeeafftracker.data.model.AccountSortOrder
import com.example.shopeeafftracker.data.model.FinanceSettingsConfig
import com.example.shopeeafftracker.data.model.PhoneSignConfig
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.ui.theme.CardBackgroundLightYellow
import com.example.shopeeafftracker.ui.theme.CardBorderYellow
import com.example.shopeeafftracker.ui.theme.ScreenBackground
import com.example.shopeeafftracker.ui.theme.ShopeeOrange
import com.example.shopeeafftracker.ui.theme.ShopeeOrangeLight
import com.example.shopeeafftracker.ui.theme.ShopeeRed
import com.example.shopeeafftracker.ui.theme.TextPrimaryDark
import com.example.shopeeafftracker.ui.theme.TextSecondaryGray
import com.example.shopeeafftracker.ui.viewmodel.MainViewModel
import java.text.DecimalFormat

@Composable
fun HomeScreen(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var pendingImportRegion by remember { mutableStateOf(uiState.selectedMarketFilter) }
    var pendingImportGroup by remember { mutableStateOf(AccountGroups.DEFAULT_GROUP) }

    val txtFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                if (inputStream != null) {
                    viewModel.importAccountsFromTxtStream(inputStream, pendingImportRegion, pendingImportGroup) { count ->
                        if (count > 0) {
                            Toast.makeText(context, "Đã nhập $count TK ${pendingImportRegion.flagEmoji} vào nhóm \"$pendingImportGroup\"!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Không tìm thấy tài khoản hợp lệ trong file!", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Lỗi đọc file: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportTxtFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                viewModel.exportAccountsToTxtStream(outputStream) { count ->
                    if (count > 0) {
                        Toast.makeText(context, "Đã xuất thành công $count tài khoản ra file TXT!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Chưa có tài khoản nào để xuất!", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Lỗi xuất file: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportBackupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val os = context.contentResolver.openOutputStream(uri)
                viewModel.exportFullBackupJsonStream(os) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Lỗi sao lưu JSON: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importBackupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val ins = context.contentResolver.openInputStream(uri)
                viewModel.importFullBackupJsonStream(ins) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Lỗi đọc file JSON: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (!uiState.isAppActivated) {
        ActivationDialog(
            onActivationSuccess = { viewModel.onActivationCompleted() }
        )
    }

    if (uiState.updateInfo != null) {
        UpdateDialog(
            updateInfo = uiState.updateInfo!!,
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }

    if (uiState.showPhoneSignDialog) {
        PhoneSignSettingsDialog(
            config = uiState.phoneSignConfig,
            testStatus = uiState.phoneSignTestStatus,
            onTest = { cfg -> viewModel.testPhoneSignConnection(cfg) },
            onSave = { cfg -> viewModel.savePhoneSignConfig(cfg) },
            onDismiss = { viewModel.showPhoneSignDialog(false) }
        )
    }

    if (uiState.selectedAccountForHistory != null) {
        AccountHistoryDialog(
            account = uiState.selectedAccountForHistory!!,
            selectedMonthIndex = uiState.selectedHistoryMonthIndex,
            monthLabels = uiState.historyMonthLabels,
            stats = uiState.historyStats,
            isLoading = uiState.isHistoryLoading,
            onDismiss = { viewModel.dismissAccountHistoryDialog() },
            onSelectMonth = { index -> viewModel.setHistoryMonthIndex(index) },
            onEditAccount = { viewModel.editAccount(uiState.selectedAccountForHistory!!) }
        )
    }

    if (uiState.showManageGroupsDialog) {
        val marketAccounts = uiState.accounts.filter { it.region == uiState.selectedMarketFilter }
        ManageGroupsDialog(
            groups = uiState.availableGroups,
            marketAccountCounts = uiState.availableGroups.associateWith { grp ->
                marketAccounts.count { it.groupName == grp }
            },
            onCreateGroup = { name -> viewModel.createGroup(name) },
            onRenameGroup = { oldName, newName -> viewModel.renameGroup(oldName, newName) },
            onDeleteGroup = { name -> viewModel.deleteGroup(name) },
            onDismiss = { viewModel.showManageGroupsDialog(false) }
        )
    }

    if (uiState.showImportTxtDialog) {
        ImportTxtDialog(
            initialRegion = uiState.selectedMarketFilter,
            availableGroups = uiState.availableGroups,
            initialGroupFilter = uiState.selectedGroupFilter,
            initialSheetConfig = uiState.googleSheetConfig,
            loadSheetConfigForGroup = { grp -> viewModel.loadSheetConfigForGroup(grp) },
            isSyncingSheet = uiState.isSyncingSheet,
            sheetSyncStatus = uiState.sheetSyncStatus,
            onDismiss = { viewModel.showImportTxtDialog(false) },
            onConfirmSelectFile = { region, group ->
                pendingImportRegion = region
                pendingImportGroup = group
                viewModel.showImportTxtDialog(false)
                txtFilePickerLauncher.launch("text/*")
            },
            onSyncGoogleSheet = { cfg, region, groupFilter ->
                viewModel.syncCredentialsFromGoogleSheet(cfg, region, groupFilter) { ok, msg ->
                    if (ok) {
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    if (uiState.showShopeeLoginDialog) {
        ShopeeLoginDialog(
            region = uiState.loginRegion,
            targetAccount = uiState.loginTargetAccount,
            batchIndex = uiState.batchCookieIndex,
            batchTotal = uiState.batchCookieQueue.size,
            batchSuccessCount = uiState.batchCookieSuccessCount,
            batchSkippedCount = uiState.batchCookieSkippedCount,
            batchNotice = uiState.batchCookieNotice,
            onSkipBatchAccount = if (uiState.batchCookieQueue.isNotEmpty()) {
                { viewModel.skipCurrentBatchCookieAccount() }
            } else {
                null
            },
            onDismiss = { viewModel.showShopeeLoginDialog(false) },
            onLoginSuccess = { cookieStr -> viewModel.onShopeeLoginSuccess(cookieStr, uiState.loginRegion) }
        )
    }

    if (uiState.showAddAccountDialog) {
        val detailsMap = uiState.summaryReport?.accountDetails?.associateBy { it.accountId } ?: emptyMap()
        val currentEditingDetail = uiState.editingAccount?.let { detailsMap[it.id] }

        AddAccountDialog(
            existingAccount = uiState.editingAccount,
            currentReportDate = uiState.selectedReportDate,
            existingDetail = currentEditingDetail,
            defaultRegion = uiState.selectedMarketFilter,
            availableGroups = uiState.availableGroups,
            defaultGroup = viewModel.activeGroupForNewAccount(),
            onDismiss = { viewModel.showAddAccountDialog(false) },
            onOpenShopeeLogin = { region ->
                viewModel.showAddAccountDialog(false)
                viewModel.showShopeeLoginDialog(true, region)
            },
            onImportTxtFile = {
                viewModel.showAddAccountDialog(false)
                viewModel.showImportTxtDialog(true)
            },
            onSaveAccount = { account, comm, clicks, orders ->
                viewModel.saveAccount(account, comm, clicks, orders)
            }
        )
    }

    if (uiState.showDatePickerDialog) {
        SelectDateDialog(
            currentDate = uiState.selectedReportDate,
            onDismiss = { viewModel.showDatePickerDialog(false) },
            onDateSelected = { date -> viewModel.setSelectedDate(date) }
        )
    }

    val detailsMap = uiState.summaryReport?.accountDetails?.associateBy { it.accountId } ?: emptyMap()
    val deadAccountsInScope = remember(uiState.filteredAccounts, detailsMap, uiState.searchQuery) {
        val q = uiState.searchQuery.trim().lowercase()
        uiState.filteredAccounts.filter { account ->
            val detail = detailsMap[account.id]
            val statusText = detail?.status ?: account.status
            val isDead = statusText.contains("Die") || account.cookieOrToken.isBlank()
            val passSearch = q.isEmpty() ||
                account.name.lowercase().contains(q) ||
                account.loginUsername.lowercase().contains(q)
            isDead && passSearch
        }
    }
    val dieCount = uiState.filteredAccounts.count { account ->
        val detail = detailsMap[account.id]
        val statusText = detail?.status ?: account.status
        statusText.contains("Die") || account.cookieOrToken.isBlank()
    }
    val displayedAccounts = remember(
        uiState.filteredAccounts,
        detailsMap,
        uiState.onlyDeadFilter,
        uiState.searchQuery,
        uiState.sortOrder
    ) {
        val q = uiState.searchQuery.trim().lowercase()
        val filtered = uiState.filteredAccounts.filter { account ->
            val statusText = detailsMap[account.id]?.status ?: account.status
            val isDead = statusText.contains("Die") || account.cookieOrToken.isBlank()
            val passDead = !uiState.onlyDeadFilter || isDead
            val passSearch = q.isEmpty() ||
                account.name.lowercase().contains(q) ||
                account.loginUsername.lowercase().contains(q)
            passDead && passSearch
        }
        when (uiState.sortOrder) {
            AccountSortOrder.DEFAULT -> filtered
            AccountSortOrder.COMMISSION_DESC -> filtered.sortedByDescending { detailsMap[it.id]?.totalCommission ?: 0L }
            AccountSortOrder.ORDERS_DESC -> filtered.sortedByDescending { detailsMap[it.id]?.orderCount ?: 0 }
            AccountSortOrder.DIE_FIRST -> filtered.sortedBy { acc ->
                val st = detailsMap[acc.id]?.status ?: acc.status
                val dead = st.contains("Die") || acc.cookieOrToken.isBlank()
                if (dead) 0 else 1
            }
            AccountSortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    var showBulkMoveDialog by remember { mutableStateOf(false) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }

    if (showBulkMoveDialog) {
        BulkMoveGroupDialog(
            selectedCount = uiState.selectedAccountIds.size,
            groups = uiState.availableGroups,
            onMoveToGroup = { targetGrp ->
                showBulkMoveDialog = false
                viewModel.moveSelectedAccountsToGroup(targetGrp)
            },
            onDismiss = { showBulkMoveDialog = false }
        )
    }

    if (showBulkDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text("Xóa ${uiState.selectedAccountIds.size} tài khoản?", fontWeight = FontWeight.Bold) },
            text = { Text("Xóa toàn bộ các tài khoản đã chọn cùng lịch sử báo cáo của chúng?") },
            confirmButton = {
                TextButton(onClick = {
                    showBulkDeleteConfirm = false
                    viewModel.deleteSelectedAccounts()
                }) {
                    Text("Xóa", color = ShopeeRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) {
                    Text("Hủy")
                }
            }
        )
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Trang chủ, 1 = Cài đặt
    val appVersion = remember(context) { UpdateManager.getCurrentVersionName(context) }

    Scaffold(
        containerColor = ScreenBackground,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Trang chủ") },
                    label = { Text("Trang chủ", fontWeight = FontWeight.SemiBold, fontSize = 12.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ShopeeOrange,
                        selectedTextColor = ShopeeOrange,
                        indicatorColor = ShopeeOrangeLight
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Cài đặt") },
                    label = { Text("Cài đặt", fontWeight = FontWeight.SemiBold, fontSize = 12.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ShopeeOrange,
                        selectedTextColor = ShopeeOrange,
                        indicatorColor = ShopeeOrangeLight
                    )
                )
            }
        }
    ) { innerPadding ->
        if (selectedTab == 1) {
            SettingsTabScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                appVersion = appVersion,
                totalAccounts = uiState.accounts.size,
                totalGroups = uiState.availableGroups.size,
                financeSettings = uiState.financeSettings,
                isFetchingRates = uiState.isFetchingRates,
                rateFetchStatus = uiState.rateFetchStatus,
                phoneSignConfig = uiState.phoneSignConfig,
                phoneSignTestStatus = uiState.phoneSignTestStatus,
                isBackupBusy = uiState.isBackupBusy,
                backupStatusMessage = uiState.backupStatusMessage,
                onSaveFinance = { cfg ->
                    viewModel.saveFinanceSettings(cfg)
                    Toast.makeText(context, "Đã lưu tỷ giá & tỷ lệ hoa hồng!", Toast.LENGTH_SHORT).show()
                },
                onFetchLiveRates = {
                    viewModel.fetchLiveExchangeRates { ok, msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
                onSavePhoneSign = { cfg ->
                    viewModel.savePhoneSignConfig(cfg)
                    Toast.makeText(context, "Đã lưu cấu hình PhoneSign!", Toast.LENGTH_SHORT).show()
                },
                onTestPhoneSign = { cfg -> viewModel.testPhoneSignConnection(cfg) },
                onExportFullBackup = { exportBackupJsonLauncher.launch("ShopeeCD_FullBackup.json") },
                onImportFullBackup = { importBackupJsonLauncher.launch(arrayOf("*/*")) }
            )
        } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header Section
            item {
                HeaderSection(
                    appVersion = appVersion,
                    isAmountVisible = uiState.isAmountVisible,
                    phoneSignEnabled = uiState.phoneSignConfig.enabled,
                    onToggleVisibility = { viewModel.toggleAmountVisibility() },
                    onOpenPhoneSign = { selectedTab = 1 }
                )
            }

            // Compact Market + Group Filter Block (#6)
            item {
                val marketAccounts = uiState.accounts.filter { it.region == uiState.selectedMarketFilter }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MarketFilterBar(
                        selectedFilter = uiState.selectedMarketFilter,
                        onFilterSelected = { filter -> viewModel.setMarketFilter(filter) }
                    )
                    GroupFilterBar(
                        groups = uiState.availableGroups,
                        selectedGroup = uiState.selectedGroupFilter,
                        totalMarketCount = marketAccounts.size,
                        countsByGroup = uiState.availableGroups.associateWith { grp ->
                            marketAccounts.count { it.groupName == grp }
                        },
                        onGroupSelected = { grp -> viewModel.setGroupFilter(grp) },
                        onManageGroups = { viewModel.showManageGroupsDialog(true) }
                    )
                }
            }

            // Date Selection Card
            item {
                DateSelectorCard(
                    reportDate = uiState.selectedReportDate,
                    canShiftForward = viewModel.canShiftDateForward(uiState.selectedReportDate),
                    onPrevDay = { viewModel.shiftSelectedDate(-1) },
                    onNextDay = { viewModel.shiftSelectedDate(1) },
                    onChangeDate = { viewModel.showDatePickerDialog(true) }
                )
            }

            // Main Total Orange Card
            item {
                TotalCommissionCard(
                    reportDate = uiState.selectedReportDate,
                    totalCommission = uiState.summaryReport?.totalCommission ?: 0L,
                    totalAccounts = uiState.summaryReport?.totalAccounts ?: uiState.filteredAccounts.size,
                    lastUpdatedTime = uiState.summaryReport?.lastUpdatedTime ?: "",
                    isAmountVisible = uiState.isAmountVisible,
                    selectedFilter = uiState.selectedMarketFilter,
                    selectedGroupFilter = uiState.selectedGroupFilter,
                    financeSettings = uiState.financeSettings
                )
            }

            // Account Actions Row (+ Thêm, Nhập/Sheet, Xuất TXT)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = { viewModel.showAddAccountDialog(true) },
                        modifier = Modifier
                            .weight(1.15f)
                            .height(40.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Thêm TK",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.showImportTxtDialog(true) },
                        modifier = Modifier
                            .weight(1.1f)
                            .height(40.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.FileDownload,
                                contentDescription = null,
                                tint = ShopeeOrange,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Nhập/Sheet",
                                color = ShopeeOrange,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            exportTxtFilePickerLauncher.launch("ShopeeAccounts_Backup.txt")
                        },
                        modifier = Modifier
                            .weight(1.05f)
                            .height(40.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.FileUpload,
                                contentDescription = null,
                                tint = ShopeeOrange,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Xuất TXT",
                                color = ShopeeOrange,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Separated Commission Sync vs On-Demand Video & Click
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.refreshData() },
                        enabled = !uiState.isLoading && !uiState.isFetchingVideoClicks,
                        modifier = Modifier
                            .weight(1.25f)
                            .height(38.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2937))
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Đang lấy...", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Lấy Hoa Hồng", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.refreshMarketVideoAndClicks() },
                        enabled = !uiState.isLoading && !uiState.isFetchingVideoClicks,
                        modifier = Modifier
                            .weight(1.05f)
                            .height(38.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(11.dp)
                    ) {
                        if (uiState.isFetchingVideoClicks) {
                            CircularProgressIndicator(
                                color = ShopeeOrange,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Đang lấy...", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        } else {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ShopeeOrange, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Video & Click", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (!uiState.statusBanner.isNullOrBlank()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiState.statusBanner!!,
                            fontSize = 12.sp,
                            color = TextPrimaryDark,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng",
                            tint = TextSecondaryGray,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { viewModel.dismissStatusBanner() }
                        )
                    }
                }
            }

            // Compact Accounts List Header: count + Die pill + Search toggle + Sort menu + Chọn (#6)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "DANH SÁCH (${uiState.filteredAccounts.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = TextSecondaryGray
                        )
                        if (dieCount > 0) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (uiState.onlyDeadFilter) ShopeeRed else Color(0xFFFEE2E2))
                                    .clickable { viewModel.toggleOnlyDeadFilter() }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "⚠ Die: $dieCount" + if (uiState.onlyDeadFilter) " ✓" else "",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = if (uiState.onlyDeadFilter) Color.White else ShopeeRed
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                if (showSearchBar && uiState.searchQuery.isNotEmpty()) {
                                    viewModel.setSearchQuery("")
                                }
                                showSearchBar = !showSearchBar
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Tìm tài khoản",
                                tint = if (showSearchBar || uiState.searchQuery.isNotEmpty()) ShopeeOrange else TextSecondaryGray,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { sortMenuExpanded = true },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapVert,
                                    contentDescription = "Sắp xếp",
                                    tint = if (uiState.sortOrder != AccountSortOrder.DEFAULT) ShopeeOrange else TextSecondaryGray,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                AccountSortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = order.label,
                                                fontWeight = if (uiState.sortOrder == order) FontWeight.Bold else FontWeight.Normal,
                                                color = if (uiState.sortOrder == order) ShopeeOrange else TextPrimaryDark
                                            )
                                        },
                                        onClick = {
                                            viewModel.setSortOrder(order)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (uiState.isSelectionMode) Color(0xFF1F2937) else Color.White)
                                .border(1.dp, if (uiState.isSelectionMode) Color(0xFF1F2937) else Color(0xFFD1D5DB), RoundedCornerShape(9.dp))
                                .clickable { viewModel.toggleSelectionMode() }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (uiState.isSelectionMode) "Xong" else "Chọn",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (uiState.isSelectionMode) Color.White else TextPrimaryDark
                            )
                        }
                    }
                }
            }

            if (deadAccountsInScope.isNotEmpty() || uiState.isBatchRefreshingDeadCookies) {
                item {
                    if (uiState.isBatchRefreshingDeadCookies) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(Color(0xFF1F2937))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = uiState.batchSilentProgressText.ifBlank { "Đang hồi cookie ngầm..." },
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ShopeeOrange)
                                    .clickable { viewModel.openBatchWebViewNow() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Mở Web", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ShopeeRed)
                                    .clickable { viewModel.stopBatchGetDeadCookies() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Dừng", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Button(
                            onClick = { viewModel.startBatchGetDeadCookies(deadAccountsInScope) },
                            enabled = !uiState.isLoading && !uiState.isFetchingVideoClicks,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ShopeeRed)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Lấy toàn bộ Cookie Die (${deadAccountsInScope.size})",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            if (uiState.sortOrder != AccountSortOrder.DEFAULT && !showSearchBar && uiState.searchQuery.isEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ShopeeOrangeLight)
                                .clickable { viewModel.setSortOrder(AccountSortOrder.DEFAULT) }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Xếp: ${uiState.sortOrder.label} ✕",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ShopeeOrange
                            )
                        }
                    }
                }
            }

            // Expandable Search bar (collapsed by default to keep Home compact — #6)
            if (showSearchBar || uiState.searchQuery.isNotEmpty()) {
                item {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = { viewModel.setSearchQuery(it) },
                        placeholder = { Text("Tìm tên TK / user...", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondaryGray, modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    viewModel.setSearchQuery("")
                                    showSearchBar = false
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Đóng tìm", tint = TextSecondaryGray, modifier = Modifier.size(15.dp))
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Bulk Selection Action Bar (#1)
            if (uiState.isSelectionMode) {
                item {
                    val allVisibleIds = displayedAccounts.map { it.id }
                    val allSelected = allVisibleIds.isNotEmpty() && allVisibleIds.all { uiState.selectedAccountIds.contains(it) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1F2937))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chọn: ${uiState.selectedAccountIds.size}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                if (allSelected) viewModel.clearSelection()
                                else viewModel.selectAllVisible(allVisibleIds)
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text(if (allSelected) "Bỏ chọn" else "Chọn hết", color = Color(0xFF93C5FD), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { showBulkMoveDialog = true },
                            enabled = uiState.selectedAccountIds.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Chuyển nhóm", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { showBulkDeleteConfirm = true },
                            enabled = uiState.selectedAccountIds.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = ShopeeRed),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Xóa", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Account Items
            val showGroupBadge = uiState.selectedGroupFilter == AccountGroups.ALL_FILTER && uiState.availableGroups.size > 1
            items(displayedAccounts, key = { it.id }) { account ->
                AccountItemCard(
                    account = account,
                    detail = detailsMap[account.id],
                    isAmountVisible = uiState.isAmountVisible,
                    isBusy = uiState.busyAccountId == account.id,
                    showGroupBadge = showGroupBadge,
                    isSelectionMode = uiState.isSelectionMode,
                    isSelected = uiState.selectedAccountIds.contains(account.id),
                    onAccountClick = {
                        if (uiState.isSelectionMode) {
                            viewModel.toggleSelectAccount(account.id)
                        } else {
                            viewModel.openAccountHistoryDialog(account)
                        }
                    },
                    onGetCookie = { viewModel.triggerGetCookie(account) },
                    onFetchVideoClick = { viewModel.refreshSingleAccountVideoAndClicks(account) },
                    onEdit = { viewModel.editAccount(account) },
                    onDelete = { viewModel.deleteAccount(account.id) }
                )
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
        }
    }
}

@Composable
private fun SettingsTabScreen(
    modifier: Modifier = Modifier,
    appVersion: String,
    totalAccounts: Int,
    totalGroups: Int,
    financeSettings: FinanceSettingsConfig,
    isFetchingRates: Boolean,
    rateFetchStatus: String,
    phoneSignConfig: PhoneSignConfig,
    phoneSignTestStatus: String,
    isBackupBusy: Boolean,
    backupStatusMessage: String,
    onSaveFinance: (FinanceSettingsConfig) -> Unit,
    onFetchLiveRates: () -> Unit,
    onSavePhoneSign: (PhoneSignConfig) -> Unit,
    onTestPhoneSign: (PhoneSignConfig) -> Unit,
    onExportFullBackup: () -> Unit,
    onImportFullBackup: () -> Unit
) {
    var shareStr by remember(financeSettings) {
        mutableStateOf(
            if (financeSettings.sharePercent % 1.0 == 0.0) financeSettings.sharePercent.toInt().toString()
            else financeSettings.sharePercent.toString()
        )
    }
    var phRateStr by remember(financeSettings) {
        mutableStateOf(
            if (financeSettings.phRateVnd % 1.0 == 0.0) financeSettings.phRateVnd.toInt().toString()
            else financeSettings.phRateVnd.toString()
        )
    }
    var idRateStr by remember(financeSettings) { mutableStateOf(financeSettings.idRateVnd.toString()) }
    var myRateStr by remember(financeSettings) {
        mutableStateOf(
            if (financeSettings.myRateVnd % 1.0 == 0.0) financeSettings.myRateVnd.toInt().toString()
            else financeSettings.myRateVnd.toString()
        )
    }
    var thRateStr by remember(financeSettings) {
        mutableStateOf(
            if (financeSettings.thRateVnd % 1.0 == 0.0) financeSettings.thRateVnd.toInt().toString()
            else financeSettings.thRateVnd.toString()
        )
    }

    var signEnabled by remember(phoneSignConfig) { mutableStateOf(phoneSignConfig.enabled) }
    var signUrl by remember(phoneSignConfig) { mutableStateOf(phoneSignConfig.baseUrl) }
    var signApiKey by remember(phoneSignConfig) { mutableStateOf(phoneSignConfig.apiKey) }

    fun parsePositive(raw: String, fallback: Double): Double =
        raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: fallback

    val previewShare = parsePositive(shareStr, financeSettings.sharePercent).coerceIn(0.1, 100.0)
    val previewPhRate = parsePositive(phRateStr, financeSettings.phRateVnd)
    val previewSampleNet = kotlin.math.round(1000.0 * previewPhRate * (previewShare / 100.0)).toLong()
    val fmt = DecimalFormat("#,###")

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Cài Đặt",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimaryDark
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tỷ Lệ Hoa Hồng & Tỷ Giá Quy Đổi VNĐ",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextPrimaryDark
                )

                OutlinedTextField(
                    value = shareStr,
                    onValueChange = { shareStr = it },
                    label = { Text("Tỷ lệ hoa hồng tôi nhận được (%)") },
                    placeholder = { Text("63") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = phRateStr,
                    onValueChange = { phRateStr = it },
                    label = { Text("🇵🇭 Philippines: 1 ₱ = ? VNĐ") },
                    placeholder = { Text("446") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = idRateStr,
                    onValueChange = { idRateStr = it },
                    label = { Text("🇮🇩 Indonesia: 1 Rp = ? VNĐ") },
                    placeholder = { Text("1.56") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = myRateStr,
                    onValueChange = { myRateStr = it },
                    label = { Text("🇲🇾 Malaysia: 1 RM = ? VNĐ") },
                    placeholder = { Text("6918") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = thRateStr,
                    onValueChange = { thRateStr = it },
                    label = { Text("🇹🇭 Thái Lan: 1 ฿ = ? VNĐ") },
                    placeholder = { Text("842") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onFetchLiveRates,
                        enabled = !isFetchingRates,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (isFetchingRates) {
                            CircularProgressIndicator(
                                color = ShopeeOrange,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Đang lấy tỷ giá hôm nay...", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = ShopeeOrange, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Lấy tỷ giá hôm nay (+10% thực tế)", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                if (rateFetchStatus.isNotBlank()) {
                    Text(
                        text = rateFetchStatus,
                        fontSize = 11.sp,
                        color = if (rateFetchStatus.startsWith("Tỷ giá")) Color(0xFF15803D) else ShopeeRed
                    )
                }

                Text(
                    text = "🇻🇳 Việt Nam giữ nguyên hoa hồng gốc (không quy đổi) • VD: 1.000 ₱ × ${fmt.format(previewPhRate.toLong()).replace(',', '.')} × ${if (previewShare % 1.0 == 0.0) "${previewShare.toInt()}%" else "$previewShare%"} = ${fmt.format(previewSampleNet).replace(',', '.')} VNĐ",
                    fontSize = 11.sp,
                    color = TextSecondaryGray
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveFinance(
                                FinanceSettingsConfig(
                                    sharePercent = parsePositive(shareStr, 63.0).coerceIn(0.1, 100.0),
                                    phRateVnd = parsePositive(phRateStr, 446.0),
                                    idRateVnd = parsePositive(idRateStr, 1.56),
                                    myRateVnd = parsePositive(myRateStr, 6918.0),
                                    thRateVnd = parsePositive(thRateStr, 842.0)
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                    ) {
                        Text("Lưu tỷ giá & %", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            val def = FinanceSettingsConfig()
                            shareStr = "63"
                            phRateStr = "446"
                            idRateStr = "1.56"
                            myRateStr = "6918"
                            thRateStr = "842"
                            onSaveFinance(def)
                        },
                        modifier = Modifier.height(44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Mặc định", color = TextPrimaryDark, fontSize = 12.sp)
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dự phòng PhoneSign (chống 418)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimaryDark)
                        Text("Chỉ gọi /api/sign khi dính 418, không làm chậm đồng bộ", fontSize = 11.sp, color = TextSecondaryGray)
                    }
                    Switch(
                        checked = signEnabled,
                        onCheckedChange = { signEnabled = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = ShopeeOrange)
                    )
                }

                OutlinedTextField(
                    value = signUrl,
                    onValueChange = { signUrl = it },
                    label = { Text("URL Gateway") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = signApiKey,
                    onValueChange = { signApiKey = it },
                    label = { Text("X-API-Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onTestPhoneSign(PhoneSignConfig(signEnabled, signUrl.trim(), signApiKey.trim())) },
                        modifier = Modifier.height(42.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Test kết nối", color = ShopeeOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSavePhoneSign(PhoneSignConfig(signEnabled, signUrl.trim(), signApiKey.trim())) },
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2937))
                    ) {
                        Text("Lưu PhoneSign", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (phoneSignTestStatus.isNotBlank()) {
                    Text(
                        text = phoneSignTestStatus,
                        fontSize = 12.sp,
                        color = if (phoneSignTestStatus.contains("OK")) Color(0xFF15803D) else ShopeeRed
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Sao Lưu & Khôi Phục Toàn Bộ (.JSON)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = TextPrimaryDark
                )
                Text(
                    text = "Gom đủ tài khoản, cookie, nhóm, lịch sử doanh thu, số video, tỷ giá & link Google Sheet (dùng chung Android ↔ iPhone).",
                    fontSize = 11.sp,
                    color = TextSecondaryGray
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExportFullBackup,
                        enabled = !isBackupBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                    ) {
                        Text("Sao lưu .JSON", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onImportFullBackup,
                        enabled = !isBackupBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (isBackupBusy) {
                            CircularProgressIndicator(
                                color = ShopeeOrange,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Đang xử lý...", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        } else {
                            Text("Khôi phục .JSON", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
                if (backupStatusMessage.isNotBlank()) {
                    Text(
                        text = backupStatusMessage,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (backupStatusMessage.startsWith("Đã ")) Color(0xFF15803D) else if (backupStatusMessage.startsWith("Đang ")) TextSecondaryGray else ShopeeRed
                    )
                }
            }
        }

        Text(
            text = "Shopee Chuyển Đổi v$appVersion • $totalAccounts tài khoản • $totalGroups nhóm",
            fontSize = 12.sp,
            color = TextSecondaryGray,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
        )
    }
}

@Composable
private fun PhoneSignSettingsDialog(
    config: PhoneSignConfig,
    testStatus: String,
    onTest: (PhoneSignConfig) -> Unit,
    onSave: (PhoneSignConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var enabled by remember { mutableStateOf(config.enabled) }
    var url by remember { mutableStateOf(config.baseUrl) }
    var apiKey by remember { mutableStateOf(config.apiKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cấu hình PhoneSign", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Bật dự phòng PhoneSign", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Tự động ký dự phòng khi dính 418 (không làm chậm đồng bộ)", fontSize = 12.sp, color = TextSecondaryGray)
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = ShopeeOrange)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL Gateway") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("X-API-Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onTest(PhoneSignConfig(enabled, url.trim(), apiKey.trim())) }
                ) {
                    Text("Test kết nối sign.aptm.io.vn", color = ShopeeOrange, fontSize = 12.sp)
                }
                if (testStatus.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = testStatus,
                        fontSize = 12.sp,
                        color = if (testStatus.contains("OK")) Color(0xFF15803D) else ShopeeRed
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(PhoneSignConfig(enabled, url.trim(), apiKey.trim())) }) {
                Text("Lưu", fontWeight = FontWeight.Bold, color = ShopeeOrange)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
private fun HeaderSection(
    appVersion: String,
    isAmountVisible: Boolean,
    phoneSignEnabled: Boolean,
    onToggleVisibility: () -> Unit,
    onOpenPhoneSign: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Shopee Chuyển Đổi",
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimaryDark
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Thinaptm ▪ v$appVersion ▪ ${if (phoneSignEnabled) "PhoneSign ON" else "PhoneSign OFF"}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondaryGray
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { onOpenPhoneSign() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Cấu hình PhoneSign",
                    tint = if (phoneSignEnabled) ShopeeOrange else TextSecondaryGray,
                    modifier = Modifier.size(21.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { onToggleVisibility() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isAmountVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = "Ẩn/Hiện số tiền",
                    tint = TextPrimaryDark,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun MarketFilterBar(
    selectedFilter: ShopeeRegion,
    onFilterSelected: (ShopeeRegion) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val filterOptions = listOf(
            "🇻🇳 VN" to ShopeeRegion.VN,
            "🇵🇭 PH" to ShopeeRegion.PH,
            "🇮🇩 ID" to ShopeeRegion.ID,
            "🇲🇾 MY" to ShopeeRegion.MY,
            "🇹🇭 TH" to ShopeeRegion.TH
        )

        filterOptions.forEach { (label, region) ->
            val isSelected = selectedFilter == region
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isSelected) ShopeeOrange else Color(0xFFE8E8EC))
                    .clickable { onFilterSelected(region) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (isSelected) Color.White else TextPrimaryDark
                )
            }
        }
    }
}

@Composable
private fun GroupFilterBar(
    groups: List<String>,
    selectedGroup: String,
    totalMarketCount: Int,
    countsByGroup: Map<String, Int>,
    onGroupSelected: (String) -> Unit,
    onManageGroups: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val allSelected = selectedGroup == AccountGroups.ALL_FILTER
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (allSelected) Color(0xFF1F2937) else Color.White)
                .border(1.dp, if (allSelected) Color(0xFF1F2937) else Color(0xFFD1D5DB), RoundedCornerShape(14.dp))
                .clickable { onGroupSelected(AccountGroups.ALL_FILTER) }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Tất cả ($totalMarketCount)",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = if (allSelected) Color.White else TextPrimaryDark
            )
        }

        groups.forEach { grp ->
            val isSelected = selectedGroup == grp
            val cnt = countsByGroup[grp] ?: 0
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isSelected) Color(0xFF1F2937) else Color.White)
                    .border(1.dp, if (isSelected) Color(0xFF1F2937) else Color(0xFFD1D5DB), RoundedCornerShape(14.dp))
                    .clickable { onGroupSelected(grp) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$grp ($cnt)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = if (isSelected) Color.White else TextPrimaryDark
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(ShopeeOrangeLight)
                .border(1.dp, ShopeeOrange.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .clickable { onManageGroups() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "+ Nhóm",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = ShopeeOrange
            )
        }
    }
}

@Composable
private fun ManageGroupsDialog(
    groups: List<String>,
    marketAccountCounts: Map<String, Int>,
    onCreateGroup: (String) -> Boolean,
    onRenameGroup: (String, String) -> Boolean,
    onDeleteGroup: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newGroupName by remember { mutableStateOf("") }
    var renamingGroup by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quản lý Nhóm Tài Khoản", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        label = { Text("Tên nhóm mới (VD: Nhóm 2)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (onCreateGroup(newGroupName)) {
                                newGroupName = ""
                            }
                        },
                        enabled = newGroupName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(50.dp)
                    ) {
                        Text("Thêm", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))

                groups.forEach { grp ->
                    val cnt = marketAccountCounts[grp] ?: 0
                    if (renamingGroup == grp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = renameText,
                                onValueChange = { renameText = it },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                if (onRenameGroup(grp, renameText)) {
                                    renamingGroup = null
                                }
                            }) {
                                Text("Lưu", color = ShopeeOrange, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(grp, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimaryDark)
                                Text("$cnt TK ở thị trường hiện tại", fontSize = 11.sp, color = TextSecondaryGray)
                            }
                            IconButton(
                                onClick = {
                                    renamingGroup = grp
                                    renameText = grp
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Đổi tên", tint = TextSecondaryGray, modifier = Modifier.size(18.dp))
                            }
                            if (groups.size > 1) {
                                IconButton(
                                    onClick = { onDeleteGroup(grp) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Xóa nhóm", tint = ShopeeRed, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Bấm bút chì để đổi tên bất kỳ nhóm nào. Xóa nhóm chỉ chuyển TK sang nhóm đầu tiên, không mất TK.",
                    fontSize = 11.sp,
                    color = TextSecondaryGray
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Đóng", fontWeight = FontWeight.Bold, color = ShopeeOrange)
            }
        }
    )
}

@Composable
private fun DateSelectorCard(
    reportDate: String,
    canShiftForward: Boolean,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onChangeDate: () -> Unit
) {
    val isRange = reportDate.contains("~")
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = CardBorderYellow,
                shape = RoundedCornerShape(16.dp)
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardBackgroundLightYellow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Kỳ: $reportDate",
                fontWeight = FontWeight.Bold,
                fontSize = if (isRange) 12.sp else 15.sp,
                color = TextPrimaryDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, CardBorderYellow, RoundedCornerShape(10.dp))
                        .clickable { onPrevDay() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Trước",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = TextPrimaryDark
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = if (canShiftForward) 1f else 0.6f))
                        .border(
                            1.dp,
                            CardBorderYellow.copy(alpha = if (canShiftForward) 1f else 0.5f),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = canShiftForward) { onNextDay() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sau",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (canShiftForward) TextPrimaryDark else TextSecondaryGray.copy(alpha = 0.45f)
                    )
                }

                Text(
                    text = "Đổi",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = ShopeeRed,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .clickable { onChangeDate() }
                )
            }
        }
    }
}

@Composable
private fun TotalCommissionCard(
    reportDate: String,
    totalCommission: Long,
    totalAccounts: Int,
    lastUpdatedTime: String,
    isAmountVisible: Boolean,
    selectedFilter: ShopeeRegion,
    selectedGroupFilter: String = AccountGroups.ALL_FILTER,
    financeSettings: FinanceSettingsConfig = FinanceSettingsConfig()
) {
    val formatter = DecimalFormat("#,###")
    val currency = selectedFilter.currencySymbol
    val groupSuffix = if (selectedGroupFilter == AccountGroups.ALL_FILTER) "" else " • $selectedGroupFilter"
    val netVnd = financeSettings.netVnd(totalCommission, selectedFilter)
    val grossVnd = financeSettings.grossVnd(totalCommission, selectedFilter)
    val shareLabel = financeSettings.formattedSharePercent()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = ShopeeOrange)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "TỔNG HOA HỒNG CHUYỂN ĐỔI",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.9f)
            )
            Text(
                text = reportDate,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.85f)
            )

            Spacer(modifier = Modifier.height(6.dp))

            val formattedCommission = if (isAmountVisible) {
                "${formatter.format(totalCommission).replace(',', '.')} $currency"
            } else {
                "•••••••• $currency"
            }

            Text(
                text = "💰 $formattedCommission",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 26.sp,
                color = Color.White
            )

            if (selectedFilter != ShopeeRegion.VN) {
                Spacer(modifier = Modifier.height(8.dp))

                val netVndFormatted = if (isAmountVisible) {
                    "${formatter.format(netVnd).replace(',', '.')} VNĐ"
                } else {
                    "•••••••• VNĐ"
                }
                val grossVndFormatted = if (isAmountVisible) {
                    "${formatter.format(grossVnd).replace(',', '.')} VNĐ"
                } else {
                    "•••••••• VNĐ"
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Thực nhận ($shareLabel)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.92f)
                        )
                        Text(
                            text = netVndFormatted,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Quy đổi gốc: $grossVndFormatted (1 $currency = ${financeSettings.formattedRate(selectedFilter)} đ)",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.25f), thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "$totalAccounts tài khoản$groupSuffix" + if (lastUpdatedTime.isNotBlank()) " ▪ Cập nhật $lastUpdatedTime" else "",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun BulkMoveGroupDialog(
    selectedCount: Int,
    groups: List<String>,
    onMoveToGroup: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newGroupName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chuyển $selectedCount TK sang nhóm", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.forEach { grp ->
                    OutlinedButton(
                        onClick = { onMoveToGroup(grp) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(grp, color = TextPrimaryDark, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        label = { Text("Hoặc tạo nhóm mới...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newGroupName.isNotBlank()) onMoveToGroup(newGroupName.trim())
                        },
                        enabled = newGroupName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Chuyển", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
private fun AccountItemCard(
    account: ShopeeAccount,
    detail: AccountCommissionDetail?,
    isAmountVisible: Boolean,
    isBusy: Boolean,
    showGroupBadge: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onAccountClick: () -> Unit,
    onGetCookie: () -> Unit,
    onFetchVideoClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val formatter = DecimalFormat("#,###")
    val currency = detail?.currencySymbol ?: account.region.currencySymbol
    val statusText = detail?.status ?: account.status
    val isDie = statusText.contains("Die") || account.cookieOrToken.isBlank()
    val isWarn = statusText.contains("418") || statusText.contains("Lỗi")

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onAccountClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onAccountClick() },
                        colors = CheckboxDefaults.colors(checkedColor = ShopeeOrange),
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${account.name} ${account.region.flagEmoji}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = TextPrimaryDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "($statusText)",
                            fontSize = 12.sp,
                            fontWeight = if (isDie || isWarn) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isDie -> ShopeeRed
                                isWarn -> Color(0xFFD97706)
                                else -> TextSecondaryGray
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val commissionAmount = detail?.totalCommission ?: 0L
                    val displayAmount = if (isAmountVisible) {
                        "${formatter.format(commissionAmount).replace(',', '.')} $currency"
                    } else {
                        "•••••••• $currency"
                    }

                    Text(
                        text = "Hoa hồng chuyển đổi: $displayAmount",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = ShopeeOrange
                    )

                    Spacer(modifier = Modifier.height(2.dp))
                    val clicks = detail?.clickCount ?: 0
                    val orders = detail?.orderCount ?: 0
                    Text(
                        text = "Lượt click: $clicks | Đơn chuyển đổi: $orders",
                        fontSize = 12.sp,
                        color = TextSecondaryGray
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Tap badge to fetch Video & Click on demand for this single account
                val postedVideos = detail?.videoCount ?: account.videoCount
                val videoText = if (postedVideos != null) formatter.format(postedVideos.toLong()) else "--"
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ShopeeOrangeLight)
                        .border(
                            width = 1.dp,
                            color = ShopeeOrange.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = !isBusy) { onFetchVideoClick() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = ShopeeOrange,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = videoText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = TextPrimaryDark,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "video",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondaryGray
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Bottom action row: per-account Get Cookie + UP indicator + edit/delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isDie) {
                    Button(
                        onClick = onGetCookie,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                        } else {
                            Icon(Icons.Default.Key, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Get Cookie", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                } else {
                    OutlinedButton(
                        onClick = onGetCookie,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(color = ShopeeOrange, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                        } else {
                            Icon(Icons.Default.Key, contentDescription = null, tint = TextSecondaryGray, modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Get Cookie", color = TextPrimaryDark, fontSize = 12.sp)
                    }
                }

                if (account.hasCredentials) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFDBEAFE))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("UP", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1D4ED8))
                    }
                }

                if (showGroupBadge) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFF3F4F6))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = account.groupName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF374151),
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Sửa tài khoản / User Pass",
                        tint = TextSecondaryGray,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Xóa tài khoản",
                        tint = TextSecondaryGray,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}
