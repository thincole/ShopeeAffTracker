package com.example.shopeeafftracker.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.shopeeafftracker.data.local.AccountDatabaseHelper
import com.example.shopeeafftracker.data.local.ActivationManager
import com.example.shopeeafftracker.data.local.AppUpdateInfo
import com.example.shopeeafftracker.data.local.PhoneSignPrefs
import com.example.shopeeafftracker.data.local.UpdateManager
import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.AccountGroups
import com.example.shopeeafftracker.data.model.FinanceSettingsConfig
import com.example.shopeeafftracker.data.model.GoogleSheetSyncConfig
import com.example.shopeeafftracker.data.model.PhoneSignConfig
import com.example.shopeeafftracker.data.model.ReportMode
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.data.model.SummaryCommissionReport
import com.example.shopeeafftracker.data.remote.ShopeeApiService
import com.example.shopeeafftracker.data.repository.ShopeeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun getYesterdayDateStr(): String {
    val format = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
    format.timeZone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
    val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))
    cal.add(Calendar.DAY_OF_YEAR, -1)
    return format.format(cal.time)
}

data class AccountMonthlyStats(
    val monthLabel: String,
    val dateRangeStr: String,
    val totalCommission: Long,
    val totalOrders: Int,
    val totalClicks: Int,
    val currencySymbol: String
)

data class MainUiState(
    val isAppActivated: Boolean = false,
    val isAmountVisible: Boolean = true,
    val selectedReportDate: String = getYesterdayDateStr(),
    val reportMode: ReportMode = ReportMode.CONVERSION,
    val selectedMarketFilter: ShopeeRegion = ShopeeRegion.VN,
    val selectedGroupFilter: String = AccountGroups.ALL_FILTER,
    val availableGroups: List<String> = listOf(AccountGroups.DEFAULT_GROUP),
    val showManageGroupsDialog: Boolean = false,
    val onlyDeadFilter: Boolean = false,
    val summaryReport: SummaryCommissionReport? = null,
    val accounts: List<ShopeeAccount> = emptyList(),
    val filteredAccounts: List<ShopeeAccount> = emptyList(),
    val isLoading: Boolean = false,
    val isFetchingVideoClicks: Boolean = false,
    val busyAccountId: Long? = null,
    val statusBanner: String? = null,
    val phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
    val showPhoneSignDialog: Boolean = false,
    val phoneSignTestStatus: String = "",
    val financeSettings: FinanceSettingsConfig = FinanceSettingsConfig(),
    val googleSheetConfig: GoogleSheetSyncConfig = GoogleSheetSyncConfig(),
    val isSyncingSheet: Boolean = false,
    val sheetSyncStatus: String = "",
    val showAddAccountDialog: Boolean = false,
    val showImportTxtDialog: Boolean = false,
    val showShopeeLoginDialog: Boolean = false,
    val loginRegion: ShopeeRegion = ShopeeRegion.VN,
    val loginTargetAccount: ShopeeAccount? = null,
    val editingAccount: ShopeeAccount? = null,
    val showDatePickerDialog: Boolean = false,
    val updateInfo: AppUpdateInfo? = null,
    val selectedAccountForHistory: ShopeeAccount? = null,
    val selectedHistoryMonthIndex: Int = 0,
    val historyMonthLabels: List<String> = emptyList(),
    val historyStats: AccountMonthlyStats? = null,
    val isHistoryLoading: Boolean = false,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: ShopeeRepository
    private val apiService = ShopeeApiService()
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    private var refreshJob: kotlinx.coroutines.Job? = null

    init {
        val dbHelper = AccountDatabaseHelper(application)
        repository = ShopeeRepository(dbHelper, apiService)

        val activated = ActivationManager.isAppActivated(application)
        val signConfig = PhoneSignPrefs.load(application)
        val financeConfig = PhoneSignPrefs.loadFinanceSettings(application)
        val sheetConfig = PhoneSignPrefs.loadSheetConfig(application)
        val savedGroups = PhoneSignPrefs.loadSavedGroups(application)
        _uiState.update {
            it.copy(
                isAppActivated = activated,
                phoneSignConfig = signConfig,
                financeSettings = financeConfig,
                googleSheetConfig = sheetConfig,
                availableGroups = savedGroups
            )
        }

        viewModelScope.launch {
            repository.initializeDefaultAccountsIfEmpty()
            observeAccounts()
            refreshData()
            checkForAppUpdates()
        }
    }

    fun checkForAppUpdates() {
        viewModelScope.launch {
            val result = UpdateManager.checkForUpdates(getApplication())
            result.onSuccess { info ->
                if (info != null) {
                    _uiState.update { it.copy(updateInfo = info) }
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(updateInfo = null) }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun onActivationCompleted() {
        _uiState.update { it.copy(isAppActivated = true) }
        refreshData()
    }

    private fun mergeGroups(accountList: List<ShopeeAccount>): List<String> {
        val saved = PhoneSignPrefs.loadSavedGroups(getApplication())
        val merged = LinkedHashSet<String>()
        merged.add(AccountGroups.DEFAULT_GROUP)
        merged.addAll(saved)
        for (acc in accountList) {
            val g = acc.groupName.trim()
            if (g.isNotEmpty() && g != AccountGroups.ALL_FILTER) merged.add(g)
        }
        return merged.toList()
    }

    private fun filterAccountsForUi(
        accountList: List<ShopeeAccount>,
        market: ShopeeRegion,
        group: String
    ): List<ShopeeAccount> {
        return accountList.filter { acc ->
            acc.region == market && (group == AccountGroups.ALL_FILTER || acc.groupName == group)
        }
    }

    private fun observeAccounts() {
        viewModelScope.launch {
            repository.accountsFlow.collect { accountList ->
                val state = _uiState.value
                val groups = mergeGroups(accountList)
                val activeGroup = if (state.selectedGroupFilter != AccountGroups.ALL_FILTER &&
                    !groups.contains(state.selectedGroupFilter)
                ) {
                    AccountGroups.ALL_FILTER
                } else {
                    state.selectedGroupFilter
                }
                val filtered = filterAccountsForUi(accountList, state.selectedMarketFilter, activeGroup)
                _uiState.update {
                    it.copy(
                        accounts = accountList,
                        availableGroups = groups,
                        selectedGroupFilter = activeGroup,
                        filteredAccounts = filtered
                    )
                }
            }
        }
    }

    fun setMarketFilter(region: ShopeeRegion) {
        _uiState.update {
            val filtered = filterAccountsForUi(it.accounts, region, it.selectedGroupFilter)
            it.copy(
                selectedMarketFilter = region,
                filteredAccounts = filtered,
                onlyDeadFilter = false
            )
        }
        refreshData()
    }

    fun setGroupFilter(group: String) {
        val sheetCfg = PhoneSignPrefs.loadSheetConfig(getApplication(), group)
        _uiState.update {
            val filtered = filterAccountsForUi(it.accounts, it.selectedMarketFilter, group)
            it.copy(
                selectedGroupFilter = group,
                filteredAccounts = filtered,
                googleSheetConfig = sheetCfg,
                onlyDeadFilter = false
            )
        }
        refreshData()
    }

    fun showManageGroupsDialog(show: Boolean) {
        _uiState.update { it.copy(showManageGroupsDialog = show) }
    }

    fun createGroup(rawName: String): Boolean {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty() || trimmed == AccountGroups.ALL_FILTER || trimmed.equals("Tất cả", ignoreCase = true)) {
            return false
        }
        val current = _uiState.value.availableGroups
        if (current.any { it.equals(trimmed, ignoreCase = true) }) {
            val existing = current.first { it.equals(trimmed, ignoreCase = true) }
            setGroupFilter(existing)
            return true
        }
        val updated = current + trimmed
        PhoneSignPrefs.saveSavedGroups(getApplication(), updated)
        val sheetCfg = PhoneSignPrefs.loadSheetConfig(getApplication(), trimmed)
        _uiState.update {
            val filtered = filterAccountsForUi(it.accounts, it.selectedMarketFilter, trimmed)
            it.copy(
                availableGroups = updated,
                selectedGroupFilter = trimmed,
                filteredAccounts = filtered,
                googleSheetConfig = sheetCfg,
                onlyDeadFilter = false,
                statusBanner = "Đã tạo nhóm \"$trimmed\""
            )
        }
        refreshData()
        return true
    }

    fun renameGroup(oldName: String, rawNewName: String): Boolean {
        val oldTrim = oldName.trim()
        val newTrim = rawNewName.trim()
        if (oldTrim.isEmpty() || newTrim.isEmpty() || oldTrim == newTrim ||
            newTrim == AccountGroups.ALL_FILTER || newTrim.equals("Tất cả", ignoreCase = true)
        ) {
            return false
        }
        val updatedList = _uiState.value.availableGroups.map { if (it == oldTrim) newTrim else it }.distinct()
        PhoneSignPrefs.saveSavedGroups(getApplication(), updatedList)
        val wasSelected = _uiState.value.selectedGroupFilter == oldTrim
        val nextSelected = if (wasSelected) newTrim else _uiState.value.selectedGroupFilter
        viewModelScope.launch {
            repository.renameGroup(oldTrim, newTrim)
            _uiState.update {
                val filtered = filterAccountsForUi(it.accounts, it.selectedMarketFilter, nextSelected)
                it.copy(
                    availableGroups = mergeGroups(it.accounts),
                    selectedGroupFilter = nextSelected,
                    filteredAccounts = filtered,
                    statusBanner = "Đã đổi tên nhóm \"$oldTrim\" → \"$newTrim\""
                )
            }
            if (wasSelected) refreshData()
        }
        return true
    }

    fun deleteGroup(groupName: String) {
        val trimmed = groupName.trim()
        if (trimmed.isEmpty() || trimmed == AccountGroups.DEFAULT_GROUP) return
        val updatedList = _uiState.value.availableGroups.filter { it != trimmed }
        PhoneSignPrefs.saveSavedGroups(getApplication(), updatedList)
        val wasSelected = _uiState.value.selectedGroupFilter == trimmed
        val nextSelected = if (wasSelected) AccountGroups.ALL_FILTER else _uiState.value.selectedGroupFilter
        viewModelScope.launch {
            repository.deleteGroupMoveToDefault(trimmed)
            _uiState.update {
                val filtered = filterAccountsForUi(it.accounts, it.selectedMarketFilter, nextSelected)
                it.copy(
                    availableGroups = updatedList.ifEmpty { listOf(AccountGroups.DEFAULT_GROUP) },
                    selectedGroupFilter = nextSelected,
                    filteredAccounts = filtered,
                    statusBanner = "Đã xóa nhóm \"$trimmed\" (chuyển TK về Mặc định)"
                )
            }
            if (wasSelected) refreshData()
        }
    }

    fun loadSheetConfigForGroup(groupKey: String): GoogleSheetSyncConfig {
        return PhoneSignPrefs.loadSheetConfig(getApplication(), groupKey)
    }

    fun activeGroupForNewAccount(): String {
        val sel = _uiState.value.selectedGroupFilter
        return if (sel == AccountGroups.ALL_FILTER) AccountGroups.DEFAULT_GROUP else sel
    }

    fun toggleOnlyDeadFilter() {
        _uiState.update { it.copy(onlyDeadFilter = !it.onlyDeadFilter) }
    }

    fun setReportMode(mode: ReportMode) {
        _uiState.update { it.copy(reportMode = mode) }
        refreshData()
    }

    // --- PhoneSign Config ---

    fun showPhoneSignDialog(show: Boolean) {
        _uiState.update { it.copy(showPhoneSignDialog = show, phoneSignTestStatus = "") }
    }

    fun savePhoneSignConfig(config: PhoneSignConfig) {
        PhoneSignPrefs.save(getApplication(), config)
        _uiState.update {
            it.copy(
                phoneSignConfig = config,
                showPhoneSignDialog = false,
                statusBanner = if (config.enabled) "Đã bật PhoneSign (${config.baseUrl})" else "Đã tắt PhoneSign"
            )
        }
    }

    fun testPhoneSignConnection(config: PhoneSignConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(phoneSignTestStatus = "Đang kiểm tra kết nối...") }
            val (_, msg) = apiService.testPhoneSign(config)
            _uiState.update { it.copy(phoneSignTestStatus = msg) }
        }
    }

    fun saveFinanceSettings(config: FinanceSettingsConfig) {
        PhoneSignPrefs.saveFinanceSettings(getApplication(), config)
        _uiState.update {
            it.copy(
                financeSettings = config,
                statusBanner = "Đã lưu cài đặt: Thực nhận ${config.formattedSharePercent()} • 1₱=${config.formattedRate(ShopeeRegion.PH)}đ"
            )
        }
    }

    // --- Google Sheet User/Pass Sync ---

    fun syncCredentialsFromGoogleSheet(
        config: GoogleSheetSyncConfig,
        targetRegionForNew: ShopeeRegion,
        targetGroupFilter: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        if (_uiState.value.isSyncingSheet) return
        PhoneSignPrefs.saveSheetConfig(getApplication(), config, targetGroupFilter)
        _uiState.update {
            it.copy(
                googleSheetConfig = config,
                isSyncingSheet = true,
                sheetSyncStatus = "Đang tải Google Sheet..."
            )
        }
        viewModelScope.launch {
            val result = repository.syncCredentialsFromGoogleSheet(
                sheetUrl = config.sheetUrl,
                passwordOverride = config.defaultPassword,
                onlyExisting = config.onlyExisting,
                targetRegionForNew = targetRegionForNew,
                targetGroupFilter = targetGroupFilter
            )
            _uiState.update {
                it.copy(
                    isSyncingSheet = false,
                    sheetSyncStatus = result.message,
                    statusBanner = if (result.success) result.message else it.statusBanner,
                    showImportTxtDialog = if (result.success) false else it.showImportTxtDialog
                )
            }
            onComplete(result.success, result.message)
        }
    }

    // --- Commission Sync (Default: COMMISSION ONLY) ---

    fun refreshData() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val targetDate = _uiState.value.selectedReportDate
            val targetMode = _uiState.value.reportMode
            val targetMarket = _uiState.value.selectedMarketFilter
            val targetGroup = _uiState.value.selectedGroupFilter
            val signCfg = _uiState.value.phoneSignConfig
            val scopeLabel = if (targetGroup == AccountGroups.ALL_FILTER) targetMarket.code else "${targetMarket.code} • $targetGroup"

            _uiState.update {
                it.copy(
                    isLoading = true,
                    statusBanner = "Đang đồng bộ hoa hồng $scopeLabel..."
                )
            }
            try {
                // Show cached totals immediately so screen never flashes 0
                val cached = repository.getCachedSummaryReport(targetDate, targetMarket, targetGroup)
                if (_uiState.value.selectedReportDate == targetDate &&
                    _uiState.value.selectedMarketFilter == targetMarket &&
                    _uiState.value.selectedGroupFilter == targetGroup
                ) {
                    _uiState.update { it.copy(summaryReport = cached) }
                }

                val report = repository.getSummaryReport(
                    reportDate = targetDate,
                    mode = targetMode,
                    marketFilter = targetMarket,
                    groupFilter = targetGroup,
                    phoneSignConfig = signCfg,
                    includeVideoCount = false,
                    onProgress = { done, total, partial ->
                        if (_uiState.value.selectedReportDate == targetDate &&
                            _uiState.value.selectedMarketFilter == targetMarket &&
                            _uiState.value.selectedGroupFilter == targetGroup
                        ) {
                            _uiState.update {
                                it.copy(
                                    summaryReport = partial,
                                    statusBanner = "Hoa hồng $scopeLabel: $done/$total..."
                                )
                            }
                        }
                    }
                )
                if (_uiState.value.selectedReportDate == targetDate &&
                    _uiState.value.selectedMarketFilter == targetMarket &&
                    _uiState.value.selectedGroupFilter == targetGroup
                ) {
                    val okCount = report.accountDetails.count { it.status == "Thành công" }
                    val dieCount = report.accountDetails.count { it.status == "Die Cookie" }
                    val rateCount = report.accountDetails.count { it.status.contains("418") }
                    val parts = mutableListOf("$okCount OK")
                    if (dieCount > 0) parts.add("$dieCount Die Cookie")
                    if (rateCount > 0) parts.add("$rateCount dính 418")

                    _uiState.update {
                        it.copy(
                            summaryReport = report,
                            isLoading = false,
                            statusBanner = "Hoa hồng $scopeLabel: ${parts.joinToString(" • ")}"
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage,
                        statusBanner = "Lỗi đồng bộ: ${e.localizedMessage ?: "Không rõ"}"
                    )
                }
            }
        }
    }

    // --- ON-DEMAND ONLY: Video & Click ---

    fun refreshMarketVideoAndClicks() {
        if (_uiState.value.isLoading || _uiState.value.isFetchingVideoClicks) return
        viewModelScope.launch {
            val targetDate = _uiState.value.selectedReportDate
            val targetMarket = _uiState.value.selectedMarketFilter
            val targetGroup = _uiState.value.selectedGroupFilter
            val signCfg = _uiState.value.phoneSignConfig
            val scopeLabel = if (targetGroup == AccountGroups.ALL_FILTER) targetMarket.code else "${targetMarket.code} • $targetGroup"

            _uiState.update {
                it.copy(
                    isFetchingVideoClicks = true,
                    statusBanner = "Đang lấy Video & Click ($scopeLabel)..."
                )
            }
            try {
                val (ok, fail) = repository.refreshMarketVideoAndClicks(
                    reportDate = targetDate,
                    marketFilter = targetMarket,
                    groupFilter = targetGroup,
                    phoneSignConfig = signCfg,
                    onProgress = { done, total ->
                        _uiState.update {
                            it.copy(statusBanner = "Video & Click $scopeLabel: $done/$total")
                        }
                    }
                )
                // Reload stored details so updated video/click values show immediately
                val updatedAccounts = filterAccountsForUi(repository.getAllAccounts(), targetMarket, targetGroup)
                val currentSummary = _uiState.value.summaryReport
                if (currentSummary != null) {
                    val accMap = updatedAccounts.associateBy { it.id }
                    val newDetails = currentSummary.accountDetails.map { d ->
                        val acc = accMap[d.accountId]
                        d.copy(videoCount = acc?.videoCount ?: d.videoCount)
                    }
                    _uiState.update {
                        it.copy(
                            summaryReport = currentSummary.copy(accountDetails = newDetails),
                            isFetchingVideoClicks = false,
                            statusBanner = "Video & Click xong: $ok thành công, $fail bỏ qua/lỗi"
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isFetchingVideoClicks = false,
                            statusBanner = "Video & Click xong: $ok thành công, $fail bỏ qua/lỗi"
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isFetchingVideoClicks = false,
                        statusBanner = "Lỗi lấy Video & Click: ${e.localizedMessage ?: "Không rõ"}"
                    )
                }
            }
        }
    }

    fun refreshSingleAccountVideoAndClicks(account: ShopeeAccount) {
        if (_uiState.value.busyAccountId != null) return
        viewModelScope.launch {
            val targetDate = _uiState.value.selectedReportDate
            val signCfg = _uiState.value.phoneSignConfig
            _uiState.update {
                it.copy(
                    busyAccountId = account.id,
                    statusBanner = "Đang lấy Video & Click cho ${account.name}..."
                )
            }
            try {
                val (videoCount, clicks) = repository.fetchSingleAccountVideoAndClicks(
                    account = account,
                    reportDate = targetDate,
                    phoneSignConfig = signCfg
                )
                patchSingleAccountSummary(account.id) { detail ->
                    detail.copy(
                        videoCount = videoCount ?: detail.videoCount,
                        clickCount = clicks ?: detail.clickCount
                    )
                }
                _uiState.update {
                    it.copy(
                        busyAccountId = null,
                        statusBanner = if (videoCount != null || clicks != null) {
                            "${account.name}: ${videoCount ?: account.videoCount ?: "--"} video" +
                                if (clicks != null) " • $clicks click" else ""
                        } else {
                            "${account.name}: Không lấy được Video/Click"
                        }
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        busyAccountId = null,
                        statusBanner = "${account.name}: Lỗi lấy Video/Click"
                    )
                }
            }
        }
    }

    // --- Per-Account Get Cookie (Step 1 Silent Refresh -> Step 2 WebView auto-fill user/pass) ---

    fun triggerGetCookie(account: ShopeeAccount, forceWebView: Boolean = false) {
        if (_uiState.value.busyAccountId != null) return
        viewModelScope.launch {
            val signCfg = _uiState.value.phoneSignConfig
            if (!forceWebView && account.cookieOrToken.isNotBlank()) {
                _uiState.update {
                    it.copy(
                        busyAccountId = account.id,
                        statusBanner = "${account.name}: Đang thử tự hồi cookie ngầm..."
                    )
                }
                val silent = repository.silentRefreshAccountCookie(account, signCfg)
                if (silent.success) {
                    val freshAcc = repository.getAccountById(account.id) ?: account.copy(
                        cookieOrToken = silent.updatedCookie ?: account.cookieOrToken
                    )
                    val detail = repository.fetchSingleAccountReport(
                        account = freshAcc,
                        reportDate = _uiState.value.selectedReportDate,
                        phoneSignConfig = signCfg,
                        includeVideoCount = false
                    )
                    replaceSingleAccountDetail(detail)
                    _uiState.update {
                        it.copy(
                            busyAccountId = null,
                            statusBanner = "${account.name}: ${silent.message} & đồng bộ xong!"
                        )
                    }
                    return@launch
                }
            }

            // Step 2: Open WebView bound to this exact account (with SPC_F anchor + user/pass auto-fill)
            _uiState.update {
                it.copy(
                    busyAccountId = null,
                    loginTargetAccount = account,
                    loginRegion = account.region,
                    showShopeeLoginDialog = true
                )
            }
        }
    }

    private fun replaceSingleAccountDetail(newDetail: AccountCommissionDetail) {
        _uiState.update { state ->
            val current = state.summaryReport ?: return@update state
            val updatedList = current.accountDetails.toMutableList()
            val idx = updatedList.indexOfFirst { it.accountId == newDetail.accountId }
            if (idx >= 0) {
                updatedList[idx] = newDetail
            } else {
                updatedList.add(newDetail)
            }
            val newTotal = updatedList.sumOf { it.totalCommission }
            val timeFormat = SimpleDateFormat("HH:mm dd-MM", Locale.getDefault())
            state.copy(
                summaryReport = current.copy(
                    totalCommission = newTotal,
                    lastUpdatedTime = timeFormat.format(Date()),
                    accountDetails = updatedList
                )
            )
        }
    }

    private fun patchSingleAccountSummary(
        accountId: Long,
        transform: (AccountCommissionDetail) -> AccountCommissionDetail
    ) {
        _uiState.update { state ->
            val current = state.summaryReport ?: return@update state
            val updatedList = current.accountDetails.map {
                if (it.accountId == accountId) transform(it) else it
            }
            state.copy(summaryReport = current.copy(accountDetails = updatedList))
        }
    }

    fun toggleAmountVisibility() {
        _uiState.update { it.copy(isAmountVisible = !it.isAmountVisible) }
    }

    fun setSelectedDate(date: String) {
        _uiState.update { it.copy(selectedReportDate = date, showDatePickerDialog = false) }
        refreshData()
    }

    fun canShiftDateForward(dateStr: String): Boolean {
        val vnTz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
        val anchor = parseAnchorCalendar(dateStr, vnTz)
        val today = Calendar.getInstance(vnTz).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return anchor.before(today)
    }

    fun shiftSelectedDate(deltaDays: Int) {
        val vnTz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
        val anchor = parseAnchorCalendar(_uiState.value.selectedReportDate, vnTz)
        anchor.add(Calendar.DAY_OF_YEAR, deltaDays)

        val today = Calendar.getInstance(vnTz).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (deltaDays > 0 && anchor.after(today)) {
            return
        }

        val fmt = SimpleDateFormat("dd-MM-yyyy", Locale.US).apply { timeZone = vnTz }
        setSelectedDate(fmt.format(anchor.time))
    }

    private fun parseAnchorCalendar(dateStr: String, tz: TimeZone): Calendar {
        val fmt = SimpleDateFormat("dd-MM-yyyy", Locale.US).apply { timeZone = tz }
        val cal = Calendar.getInstance(tz)
        try {
            val raw = if (dateStr.contains("~")) {
                dateStr.split("~").getOrNull(1)?.trim() ?: dateStr.trim()
            } else {
                dateStr.trim()
            }
            val parsed = fmt.parse(raw)
            if (parsed != null) cal.time = parsed
        } catch (_: Exception) {
        }
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal
    }

    fun openAccountHistoryDialog(account: ShopeeAccount) {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))
        val formatLabel = SimpleDateFormat("MM/yyyy", Locale.getDefault())

        val labels = mutableListOf<String>()
        labels.add("Tháng Này")

        val cal1 = cal.clone() as Calendar
        cal1.add(Calendar.MONTH, -1)
        labels.add("Tháng ${formatLabel.format(cal1.time)}")

        val cal2 = cal.clone() as Calendar
        cal2.add(Calendar.MONTH, -2)
        labels.add("Tháng ${formatLabel.format(cal2.time)}")

        _uiState.update {
            it.copy(
                selectedAccountForHistory = account,
                selectedHistoryMonthIndex = 0,
                historyMonthLabels = labels,
                historyStats = null,
                isHistoryLoading = true
            )
        }
        fetchHistoryForAccount(account, 0)
    }

    fun setHistoryMonthIndex(index: Int) {
        val account = _uiState.value.selectedAccountForHistory ?: return
        _uiState.update {
            it.copy(
                selectedHistoryMonthIndex = index,
                isHistoryLoading = true,
                historyStats = null
            )
        }
        fetchHistoryForAccount(account, index)
    }

    private fun fetchHistoryForAccount(account: ShopeeAccount, monthIndex: Int) {
        viewModelScope.launch {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))
            cal.add(Calendar.MONTH, -monthIndex)

            val monthLabel = SimpleDateFormat("MM/yyyy", Locale.getDefault()).format(cal.time)

            cal.set(Calendar.DAY_OF_MONTH, 1)
            val startDay = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(cal.time)

            cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
            val endDay = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(cal.time)

            val rangeStr = "$startDay ~ $endDay"

            val detail = repository.fetchSingleAccountReport(
                account = account,
                reportDate = rangeStr,
                phoneSignConfig = _uiState.value.phoneSignConfig,
                includeVideoCount = false
            )

            val stats = AccountMonthlyStats(
                monthLabel = monthLabel,
                dateRangeStr = rangeStr,
                totalCommission = detail.totalCommission,
                totalOrders = detail.orderCount,
                totalClicks = detail.clickCount,
                currencySymbol = account.region.currencySymbol
            )

            _uiState.update {
                it.copy(
                    historyStats = stats,
                    isHistoryLoading = false
                )
            }
        }
    }

    fun dismissAccountHistoryDialog() {
        _uiState.update {
            it.copy(
                selectedAccountForHistory = null,
                historyStats = null,
                isHistoryLoading = false
            )
        }
    }

    fun showAddAccountDialog(show: Boolean) {
        _uiState.update { it.copy(showAddAccountDialog = show, editingAccount = null) }
    }

    fun showImportTxtDialog(show: Boolean) {
        _uiState.update {
            it.copy(
                showImportTxtDialog = show,
                sheetSyncStatus = if (show) "" else it.sheetSyncStatus
            )
        }
    }

    fun showShopeeLoginDialog(show: Boolean, region: ShopeeRegion = ShopeeRegion.VN, targetAccount: ShopeeAccount? = null) {
        _uiState.update {
            it.copy(
                showShopeeLoginDialog = show,
                loginRegion = region,
                loginTargetAccount = if (show) targetAccount else null
            )
        }
    }

    fun onShopeeLoginSuccess(cookieStr: String, region: ShopeeRegion) {
        val target = _uiState.value.loginTargetAccount
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showShopeeLoginDialog = false,
                    loginTargetAccount = null,
                    busyAccountId = target?.id
                )
            }

            if (target != null && target.id > 0) {
                repository.updateAccountCookie(target.id, cookieStr)
                val updated = repository.getAccountById(target.id) ?: target.copy(cookieOrToken = cookieStr)
                val detail = repository.fetchSingleAccountReport(
                    account = updated,
                    reportDate = _uiState.value.selectedReportDate,
                    phoneSignConfig = _uiState.value.phoneSignConfig,
                    includeVideoCount = false
                )
                replaceSingleAccountDetail(detail)
                _uiState.update {
                    it.copy(
                        busyAccountId = null,
                        statusBanner = "${target.name}: Đã Get Cookie mới (${detail.status})"
                    )
                }
            } else {
                _uiState.update { it.copy(isLoading = true) }
                val username = apiService.fetchUserProfile(cookieStr, region) ?: "Shopee Account"
                val newAccount = ShopeeAccount(
                    name = username,
                    cookieOrToken = cookieStr,
                    region = region,
                    groupName = activeGroupForNewAccount()
                )
                repository.addAccount(newAccount)
                refreshData()
            }
        }
    }

    /**
     * Flexible TXT import supporting:
     * - name|cookie
     * - name|cookie|REGION
     * - name|cookie|REGION|loginUser|loginPass
     * - name|cookie|REGION|loginUser|loginPass|GROUP
     * - name|cookie|loginUser|loginPass
     * - name||REGION|loginUser|loginPass (ready for Get Cookie)
     */
    fun importAccountsFromTxtStream(
        inputStream: InputStream,
        targetRegion: ShopeeRegion = ShopeeRegion.VN,
        targetGroup: String = AccountGroups.DEFAULT_GROUP,
        onResult: (Int) -> Unit
    ) {
        val defaultGrp = targetGroup.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
        viewModelScope.launch(Dispatchers.IO) {
            val accountList = mutableListOf<ShopeeAccount>()
            val discoveredGroups = LinkedHashSet<String>()
            discoveredGroups.add(defaultGrp)
            try {
                val lines = inputStream.bufferedReader().readLines()
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.isBlank() || trimmed.startsWith("#") || !trimmed.contains("|")) continue
                    val parts = trimmed.split("|").map { it.trim() }
                    if (parts.size < 2) continue

                    val name = parts[0]
                    val cookie = parts[1]
                    var region = targetRegion
                    var loginUser = ""
                    var loginPass = ""
                    var grp = defaultGrp

                    if (parts.size >= 3) {
                        val parsedRegion = runCatching {
                            ShopeeRegion.valueOf(parts[2].uppercase(Locale.US))
                        }.getOrNull()
                        if (parsedRegion != null) {
                            region = parsedRegion
                            if (parts.size >= 4) loginUser = parts[3]
                            if (parts.size >= 5) loginPass = parts[4]
                            if (parts.size >= 6 && parts[5].isNotEmpty()) {
                                grp = parts[5]
                                discoveredGroups.add(grp)
                            }
                        } else {
                            // Format: name|cookie|user|pass
                            loginUser = parts[2]
                            if (parts.size >= 4) loginPass = parts[3]
                        }
                    }

                    if (name.isNotEmpty() && (cookie.isNotEmpty() || loginUser.isNotEmpty())) {
                        accountList.add(
                            ShopeeAccount(
                                name = name,
                                cookieOrToken = cookie,
                                region = region,
                                groupName = grp,
                                loginUsername = loginUser,
                                loginPassword = loginPass
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            if (discoveredGroups.isNotEmpty()) {
                val currentSaved = PhoneSignPrefs.loadSavedGroups(getApplication())
                PhoneSignPrefs.saveSavedGroups(getApplication(), (currentSaved + discoveredGroups).distinct())
            }

            val insertedCount = if (accountList.isNotEmpty()) {
                repository.addAccountsBatch(accountList)
            } else 0

            withContext(Dispatchers.Main) {
                onResult(insertedCount)
                refreshData()
            }
        }
    }

    fun exportAccountsToTxtStream(outputStream: OutputStream?, onResult: (Int) -> Unit) {
        if (outputStream == null) {
            onResult(0)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            var count = 0
            try {
                val accountList = repository.getAllAccounts()
                val writer = outputStream.bufferedWriter()
                for (account in accountList) {
                    if (account.name.isNotBlank() && (account.cookieOrToken.isNotBlank() || account.loginUsername.isNotBlank())) {
                        val grp = account.groupName.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
                        val line = when {
                            grp != AccountGroups.DEFAULT_GROUP ->
                                "${account.name}|${account.cookieOrToken}|${account.region.name}|${account.loginUsername}|${account.loginPassword}|$grp"
                            account.loginUsername.isNotBlank() || account.loginPassword.isNotBlank() ->
                                "${account.name}|${account.cookieOrToken}|${account.region.name}|${account.loginUsername}|${account.loginPassword}"
                            else ->
                                "${account.name}|${account.cookieOrToken}|${account.region.name}"
                        }
                        writer.write(line)
                        writer.newLine()
                        count++
                    }
                }
                writer.flush()
                writer.close()
            } catch (e: Exception) {
                e.printStackTrace()
            }
            withContext(Dispatchers.Main) {
                onResult(count)
            }
        }
    }

    fun editAccount(account: ShopeeAccount) {
        _uiState.update { it.copy(editingAccount = account, showAddAccountDialog = true) }
    }

    fun showDatePickerDialog(show: Boolean) {
        _uiState.update { it.copy(showDatePickerDialog = show) }
    }

    fun saveAccount(account: ShopeeAccount, commission: Long?, clicks: Int?, orders: Int?) {
        viewModelScope.launch {
            val accountId = if (account.id > 0) {
                repository.updateAccount(account)
                account.id
            } else {
                repository.addAccount(account)
            }

            if (commission != null || clicks != null || orders != null) {
                repository.saveDailyReport(
                    accountId = accountId,
                    reportDate = _uiState.value.selectedReportDate,
                    commission = commission ?: 0L,
                    clicks = clicks ?: 0,
                    orders = orders ?: 0
                )
            }

            _uiState.update { it.copy(showAddAccountDialog = false, editingAccount = null) }
            refreshData()
        }
    }

    fun deleteAccount(accountId: Long) {
        viewModelScope.launch {
            repository.deleteAccount(accountId)
            refreshData()
        }
    }
}
