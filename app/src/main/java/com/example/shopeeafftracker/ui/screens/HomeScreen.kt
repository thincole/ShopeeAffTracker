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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
            onDismiss = { viewModel.showImportTxtDialog(false) },
            onConfirmSelectFile = { region ->
                pendingImportRegion = region
                viewModel.showImportTxtDialog(false)
                txtFilePickerLauncher.launch("text/*")
            }
        )
    }

    if (uiState.showShopeeLoginDialog) {
        ShopeeLoginDialog(
            region = uiState.loginRegion,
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

    Scaffold(
        containerColor = ScreenBackground
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Section
            item {
                val appVersion = remember(context) { UpdateManager.getCurrentVersionName(context) }
                HeaderSection(
                    appVersion = appVersion,
                    isAmountVisible = uiState.isAmountVisible,
                    onToggleVisibility = { viewModel.toggleAmountVisibility() }
                )
            }

            // Market Filter Bar (🇻🇳 VN | 🇵🇭 PH | 🇮🇩 ID | 🇲🇾 MY)
            item {
                MarketFilterBar(
                    selectedFilter = uiState.selectedMarketFilter,
                    onFilterSelected = { filter -> viewModel.setMarketFilter(filter) }
                )
            }

            // Date Selection Card ("Kỳ: ...")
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
                            .height(48.dp),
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
                            .height(48.dp),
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
                                text = "Nhập TXT",
                                color = ShopeeOrange,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            exportTxtFilePickerLauncher.launch("ShopeeAccounts_Backup.txt")
                        },
                        modifier = Modifier
                            .weight(1.1f)
                            .height(48.dp),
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

            // Accounts Breakdown List Header
            val detailsMap = uiState.summaryReport?.accountDetails?.associateBy { it.accountId } ?: emptyMap()
            val dieCount = uiState.filteredAccounts.count { account ->
                val detail = detailsMap[account.id]
                val statusText = detail?.status ?: account.status
                statusText.contains("Die") || statusText.contains("Lỗi") || account.cookieOrToken.isBlank()
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "DANH SÁCH TÀI KHOẢN (${uiState.filteredAccounts.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextSecondaryGray
                        )
                        if (dieCount > 0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "▪ ⚠️ Die: $dieCount",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = ShopeeRed
                            )
                        }
                    }

                    IconButton(
                        onClick = { viewModel.refreshData() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Làm mới",
                            tint = ShopeeOrange
                        )
                    }
                }
            }

            // Account Items
            items(uiState.filteredAccounts, key = { it.id }) { account ->
                AccountItemCard(
                    account = account,
                    detail = detailsMap[account.id],
                    isAmountVisible = uiState.isAmountVisible,
                    onAccountClick = { viewModel.openAccountHistoryDialog(account) },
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
private fun HeaderSection(
    appVersion: String,
    isAmountVisible: Boolean,
    onToggleVisibility: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "Shopee Chuyển Đổi",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimaryDark
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Tác giả: Thinaptm ▪ Version $appVersion ▪ Đa Thị Trường",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondaryGray
            )
        }

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable { onToggleVisibility() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isAmountVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                contentDescription = "Ẩn/Hiện số tiền",
                tint = TextPrimaryDark,
                modifier = Modifier.size(24.dp)
            )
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
        colors = CardDefaults.cardColors(
            containerColor = ShopeeOrange
        )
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
    onAccountClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val formatter = DecimalFormat("#,###")
    val currency = detail?.currencySymbol ?: account.region.currencySymbol

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onAccountClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${account.name} ${account.region.flagEmoji}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = TextPrimaryDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val statusText = detail?.status ?: account.status
                    val isDie = statusText.contains("Die") || statusText.contains("Lỗi")
                    Text(
                        text = "($statusText)",
                        fontSize = 12.sp,
                        fontWeight = if (isDie) FontWeight.Bold else FontWeight.Normal,
                        color = if (isDie) ShopeeRed else TextSecondaryGray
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
                    fontSize = 13.sp,
                    color = TextSecondaryGray
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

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
                        fontSize = 14.sp,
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

            Row {
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Sửa tài khoản / Chỉ số",
                        tint = TextSecondaryGray,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Xóa tài khoản",
                        tint = TextSecondaryGray,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
