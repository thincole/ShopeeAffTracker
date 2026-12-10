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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shopeeafftracker.data.local.UpdateManager
import com.example.shopeeafftracker.data.model.AccountCommissionDetail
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

    val txtFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                if (inputStream != null) {
                    viewModel.importAccountsFromTxtStream(inputStream, pendingImportRegion) { count ->
                        if (count > 0) {
                            Toast.makeText(context, "Đã nhập thành công $count tài khoản ${pendingImportRegion.flagEmoji} từ file TXT!", Toast.LENGTH_SHORT).show()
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

    if (uiState.showImportTxtDialog) {
        ImportTxtDialog(
            initialRegion = uiState.selectedMarketFilter,
            initialSheetConfig = uiState.googleSheetConfig,
            isSyncingSheet = uiState.isSyncingSheet,
            sheetSyncStatus = uiState.sheetSyncStatus,
            onDismiss = { viewModel.showImportTxtDialog(false) },
            onConfirmSelectFile = { region ->
                pendingImportRegion = region
                viewModel.showImportTxtDialog(false)
                txtFilePickerLauncher.launch("text/*")
            },
            onSyncGoogleSheet = { cfg, region ->
                viewModel.syncCredentialsFromGoogleSheet(cfg, region) { ok, msg ->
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
    val dieCount = uiState.filteredAccounts.count { account ->
        val detail = detailsMap[account.id]
        val statusText = detail?.status ?: account.status
        statusText.contains("Die") || account.cookieOrToken.isBlank()
    }
    val displayedAccounts = if (uiState.onlyDeadFilter) {
        uiState.filteredAccounts.filter { account ->
            val statusText = detailsMap[account.id]?.status ?: account.status
            statusText.contains("Die") || account.cookieOrToken.isBlank()
        }
    } else {
        uiState.filteredAccounts
    }

    Scaffold(
        containerColor = ScreenBackground
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Section
            item {
                val appVersion = remember(context) { UpdateManager.getCurrentVersionName(context) }
                HeaderSection(
                    appVersion = appVersion,
                    isAmountVisible = uiState.isAmountVisible,
                    phoneSignEnabled = uiState.phoneSignConfig.enabled,
                    onToggleVisibility = { viewModel.toggleAmountVisibility() },
                    onOpenPhoneSign = { viewModel.showPhoneSignDialog(true) }
                )
            }

            // Market Filter Bar
            item {
                MarketFilterBar(
                    selectedFilter = uiState.selectedMarketFilter,
                    onFilterSelected = { filter -> viewModel.setMarketFilter(filter) }
                )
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
                    selectedFilter = uiState.selectedMarketFilter
                )
            }

            // Account Actions Row (+ Thêm, Nhập TXT, Xuất TXT)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.showAddAccountDialog(true) },
                        modifier = Modifier
                            .weight(1.2f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Thêm TK",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.showImportTxtDialog(true) },
                        modifier = Modifier
                            .weight(1.1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.FileDownload,
                                contentDescription = null,
                                tint = ShopeeOrange,
                                modifier = Modifier.size(16.dp)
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
                            .weight(1.1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.FileUpload,
                                contentDescription = null,
                                tint = ShopeeOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Xuất TXT",
                                color = ShopeeOrange,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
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
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2937))
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Đang lấy...", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Lấy Hoa Hồng", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.refreshMarketVideoAndClicks() },
                        enabled = !uiState.isLoading && !uiState.isFetchingVideoClicks,
                        modifier = Modifier
                            .weight(1.05f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (uiState.isFetchingVideoClicks) {
                            CircularProgressIndicator(
                                color = ShopeeOrange,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Đang lấy...", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        } else {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ShopeeOrange, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Video & Click", color = ShopeeOrange, fontWeight = FontWeight.Bold, fontSize = 13.sp)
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

            // Accounts Breakdown List Header with clickable Die filter
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "DANH SÁCH TÀI KHOẢN (${uiState.filteredAccounts.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = TextSecondaryGray
                        )
                        if (dieCount > 0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (uiState.onlyDeadFilter) ShopeeRed else Color(0xFFFEE2E2))
                                    .clickable { viewModel.toggleOnlyDeadFilter() }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "⚠️ Die: $dieCount" + if (uiState.onlyDeadFilter) " (lọc)" else "",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (uiState.onlyDeadFilter) Color.White else ShopeeRed
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { viewModel.refreshData() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Làm mới hoa hồng",
                            tint = ShopeeOrange
                        )
                    }
                }
            }

            // Account Items
            items(displayedAccounts, key = { it.id }) { account ->
                AccountItemCard(
                    account = account,
                    detail = detailsMap[account.id],
                    isAmountVisible = uiState.isAmountVisible,
                    isBusy = uiState.busyAccountId == account.id,
                    onAccountClick = { viewModel.openAccountHistoryDialog(account) },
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
            "🇲🇾 MY" to ShopeeRegion.MY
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
                .padding(horizontal = 14.dp, vertical = 12.dp),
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
    selectedFilter: ShopeeRegion
) {
    val formatter = DecimalFormat("#,###")
    val currency = selectedFilter.currencySymbol

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ShopeeOrange)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                text = "TỔNG HOA HỒNG CHUYỂN ĐỔI",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.9f)
            )
            Text(
                text = reportDate,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.85f)
            )

            Spacer(modifier = Modifier.height(10.dp))

            val formattedCommission = if (isAmountVisible) {
                "${formatter.format(totalCommission).replace(',', '.')} $currency"
            } else {
                "•••••••• $currency"
            }

            Text(
                text = "💰 $formattedCommission",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.25f), thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "$totalAccounts tài khoản" + if (lastUpdatedTime.isNotBlank()) " ▪ Cập nhật $lastUpdatedTime" else "",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun AccountItemCard(
    account: ShopeeAccount,
    detail: AccountCommissionDetail?,
    isAmountVisible: Boolean,
    isBusy: Boolean,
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
