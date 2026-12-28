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
import com.example.shopeeafftracker.data.model.AccountSortOrder
import com.example.shopeeafftracker.data.model.FinanceSettingsConfig
import com.example.shopeeafftracker.data.model.GoogleSheetSyncConfig
import com.example.shopeeafftracker.data.model.PhoneSignConfig
import com.example.shopeeafftracker.data.model.ReportMode
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.data.model.SummaryCommissionReport
import com.example.shopeeafftracker.data.remote.ShopeeApiService
import com.example.shopeeafftracker.data.repository.ShopeeRepository
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
    val searchQuery: String = "",
    val sortOrder: AccountSortOrder = AccountSortOrder.DEFAULT,
    val isSelectionMode: Boolean = false,
    val selectedAccountIds: Set<Long> = emptySet(),
    val summaryReport: SummaryCommissionReport? = null,
    val accounts: List<ShopeeAccount> = emptyList(),
    val filteredAccounts: List<ShopeeAccount> = emptyList(),
    val isLoading: Boolean = false,
    val isFetchingVideoClicks: Boolean = false,
    val isBatchRefreshingDeadCookies: Boolean = false,
    val batchSilentProgressText: String = "",
    val batchCookieQueue: List<ShopeeAccount> = emptyList(),
    val batchCookieIndex: Int = 0,
    val batchCookieSuccessCount: Int = 0,
    val batchCookieSkippedCount: Int = 0,
    val batchCookieNotice: String? = null,
    val busyAccountId: Long? = null,
    val statusBanner: String? = null,
    val phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
    val showPhoneSignDialog: Boolean = false,
    val phoneSignTestStatus: String = "",
    val financeSettings: FinanceSettingsConfig = FinanceSettingsConfig(),
    val isFetchingRates: Boolean = false,
    val rateFetchStatus: String = "",
    val isBackupBusy: Boolean = false,
    val backupStatusMessage: String = "",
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
    private var batchCookieJob: kotlinx.coroutines.Job? = null
    private var batchDeadSnapshot: List<ShopeeAccount> = emptyList()
    private val batchSilentRevivedIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val syncedScopesInSession: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val sessionDetailsCache = ConcurrentHashMap<String, AccountCommissionDetail>()
    private val sessionUpdatedTimeByScope = ConcurrentHashMap<String, String>()

    private fun scopeSessionKey(date: String, market: ShopeeRegion, group: String): String =
        "$date|${market.code}|$group"

    private fun isScopeSyncedInSession(date: String, market: ShopeeRegion, group: String): Boolean {
        return syncedScopesInSession.contains(scopeSessionKey(date, market, AccountGroups.ALL_FILTER)) ||
            syncedScopesInSession.contains(scopeSessionKey(date, market, group))
    }

    private fun buildSessionSummary(
        cached: SummaryCommissionReport,
        accountsInScope: List<ShopeeAccount>,
        date: String,
        market: ShopeeRegion,
        group: String
    ): SummaryCommissionReport {
        val cachedById = cached.accountDetails.associateBy { it.accountId }
        val details = accountsInScope.map { acc ->
            val mem = sessionDetailsCache["$date|${acc.id}"]
            if (mem != null) {
                mem.copy(
                    accountName = acc.name,
                    currencySymbol = acc.region.currencySymbol,
                    videoCount = acc.videoCount ?: mem.videoCount
                )
            } else {
                cachedById[acc.id] ?: AccountCommissionDetail(
                    accountId = acc.id,
                    accountName = acc.name,
                    reportDate = date,
                    totalCommission = 0L,
                    currencySymbol = acc.region.currencySymbol,
                    videoCount = acc.videoCount,
                    status = if (acc.cookieOrToken.isBlank()) "Chưa dán Cookie" else acc.status
                )
            }
        }
        val lastTime = sessionUpdatedTimeByScope[scopeSessionKey(date, market, group)]
            ?: sessionUpdatedTimeByScope[scopeSessionKey(date, market, AccountGroups.ALL_FILTER)]
            ?: cached.lastUpdatedTime
        return SummaryCommissionReport(
            reportDate = date,
            totalCommission = details.sumOf { it.totalCommission },
            reconciledPayment = 0L,
            receivedPayment = 0L,
            totalAccounts = accountsInScope.size,
            lastUpdatedTime = lastTime,
            accountDetails = details
        )
    }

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
        merged.addAll(saved)
        for (acc in accountList) {
            val g = acc.groupName.trim()
            if (g.isNotEmpty() && g != AccountGroups.ALL_FILTER) merged.add(g)
        }
        return if (merged.isEmpty()) listOf(AccountGroups.DEFAULT_GROUP) else merged.toList()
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
                onlyDeadFilter = false,
                selectedAccountIds = emptySet()
            )
        }
        refreshData(force = false)
    }

    fun setGroupFilter(group: String) {
        val sheetCfg = PhoneSignPrefs.loadSheetConfig(getApplication(), group)
        _uiState.update {
            val filtered = filterAccountsForUi(it.accounts, it.selectedMarketFilter, group)
            it.copy(
                selectedGroupFilter = group,
                filteredAccounts = filtered,
                googleSheetConfig = sheetCfg,
                onlyDeadFilter = false,
                selectedAccountIds = emptySet()
            )
        }
        refreshData(force = false)
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSortOrder(order: AccountSortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun toggleSelectionMode() {
        _uiState.update {
            val next = !it.isSelectionMode
            it.copy(isSelectionMode = next, selectedAccountIds = emptySet())
        }
    }

    fun exitSelectionMode() {
        _uiState.update { it.copy(isSelectionMode = false, selectedAccountIds = emptySet()) }
    }

    fun toggleSelectAccount(accountId: Long) {
        _uiState.update { state ->
            val next = if (state.selectedAccountIds.contains(accountId)) {
                state.selectedAccountIds - accountId
            } else {
                state.selectedAccountIds + accountId
            }
            state.copy(selectedAccountIds = next)
        }
    }

    fun selectAllVisible(accountIds: List<Long>) {
        _uiState.update { it.copy(selectedAccountIds = accountIds.toSet()) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedAccountIds = emptySet()) }
    }

    fun moveSelectedAccountsToGroup(targetGroup: String) {
        val ids = _uiState.value.selectedAccountIds
        val cleanGrp = targetGroup.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
        if (ids.isEmpty()) return
        val currentSaved = PhoneSignPrefs.loadSavedGroups(getApplication())
        if (!currentSaved.contains(cleanGrp)) {
            PhoneSignPrefs.saveSavedGroups(getApplication(), currentSaved + cleanGrp)
        }
        viewModelScope.launch {
            val moved = repository.moveAccountsToGroup(ids, cleanGrp)
            _uiState.update {
                it.copy(
                    isSelectionMode = false,
                    selectedAccountIds = emptySet(),
                    statusBanner = "Đã chuyển $moved TK sang nhóm \"$cleanGrp\""
                )
            }
            refreshData(force = false)
        }
    }

    fun deleteSelectedAccounts() {
        val ids = _uiState.value.selectedAccountIds
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val deleted = repository.deleteAccountsBatch(ids)
            _uiState.update {
                it.copy(
                    isSelectionMode = false,
                    selectedAccountIds = emptySet(),
                    statusBanner = "Đã xóa $deleted tài khoản"
                )
            }
            refreshData(force = false)
        }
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
        refreshData(force = false)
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
        val oldSheetCfg = PhoneSignPrefs.loadSheetConfig(getApplication(), oldTrim)
        PhoneSignPrefs.saveSheetConfig(getApplication(), oldSheetCfg, newTrim)
        val updatedList = _uiState.value.availableGroups.map { if (it == oldTrim) newTrim else it }.distinct()
        PhoneSignPrefs.saveSavedGroups(getApplication(), updatedList)
        val wasSelected = _uiState.value.selectedGroupFilter == oldTrim
        val nextSelected = if (wasSelected) newTrim else _uiState.value.selectedGroupFilter
        viewModelScope.launch {
            repository.renameGroup(oldTrim, newTrim)
            _uiState.update {
                val filtered = filterAccountsForUi(it.accounts, it.selectedMarketFilter, nextSelected)
                it.copy(
                    availableGroups = updatedList.ifEmpty { listOf(AccountGroups.DEFAULT_GROUP) },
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
        val remaining = _uiState.value.availableGroups.filter { it != trimmed }
        if (trimmed.isEmpty() || remaining.isEmpty()) return
        val fallback = remaining.first()
        PhoneSignPrefs.saveSavedGroups(getApplication(), remaining)
        val wasSelected = _uiState.value.selectedGroupFilter == trimmed
        val nextSelected = if (wasSelected) AccountGroups.ALL_FILTER else _uiState.value.selectedGroupFilter
        viewModelScope.launch {
            repository.deleteGroupMoveToTarget(trimmed, fallback)
            _uiState.update {
                val filtered = filterAccountsForUi(it.accounts, it.selectedMarketFilter, nextSelected)
                it.copy(
                    availableGroups = remaining,
                    selectedGroupFilter = nextSelected,
                    filteredAccounts = filtered,
                    statusBanner = "Đã xóa nhóm \"$trimmed\" (chuyển TK về \"$fallback\")"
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
        return if (sel == AccountGroups.ALL_FILTER) {
            _uiState.value.availableGroups.firstOrNull() ?: AccountGroups.DEFAULT_GROUP
        } else {
            sel
        }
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

    fun fetchLiveExchangeRates(onDone: (Boolean, String) -> Unit = { _, _ -> }) {
        if (_uiState.value.isFetchingRates) return
        _uiState.update { it.copy(isFetchingRates = true, rateFetchStatus = "Đang lấy tỷ giá hôm nay...") }
        viewModelScope.launch {
            val res = repository.fetchLiveExchangeRates()
            if (res.success) {
                val updated = _uiState.value.financeSettings.copy(
                    phRateVnd = res.phRateVnd,
                    idRateVnd = res.idRateVnd,
                    myRateVnd = res.myRateVnd,
                    thRateVnd = res.thRateVnd
                )
                PhoneSignPrefs.saveFinanceSettings(getApplication(), updated)
                _uiState.update {
                    it.copy(
                        financeSettings = updated,
                        isFetchingRates = false,
                        rateFetchStatus = res.message
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isFetchingRates = false,
                        rateFetchStatus = res.message
                    )
                }
            }
            onDone(res.success, res.message)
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
                config = config,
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

    fun refreshData(force: Boolean = true) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val targetDate = _uiState.value.selectedReportDate
            val targetMode = _uiState.value.reportMode
            val targetMarket = _uiState.value.selectedMarketFilter
            val targetGroup = _uiState.value.selectedGroupFilter
            val signCfg = _uiState.value.phoneSignConfig
            val scopeLabel = if (targetGroup == AccountGroups.ALL_FILTER) targetMarket.code else "${targetMarket.code} • $targetGroup"

            // Skip network re-scan when switching markets/groups already synced in this session
            if (!force && isScopeSyncedInSession(targetDate, targetMarket, targetGroup)) {
                val cached = repository.getCachedSummaryReport(targetDate, targetMarket, targetGroup)
                val accountsInScope = filterAccountsForUi(repository.getAllAccounts(), targetMarket, targetGroup)
                val sessionSummary = buildSessionSummary(cached, accountsInScope, targetDate, targetMarket, targetGroup)
                if (_uiState.value.selectedReportDate == targetDate &&
                    _uiState.value.selectedMarketFilter == targetMarket &&
                    _uiState.value.selectedGroupFilter == targetGroup
                ) {
                    _uiState.update {
                        it.copy(
                            summaryReport = sessionSummary,
                            isLoading = false,
                            statusBanner = null
                        )
                    }
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isLoading = true,
                    statusBanner = "Đang đồng bộ hoa hồng $scopeLabel..."
                )
            }
            try {
                // Show cached totals immediately so screen never flashes 0
                val cached = repository.getCachedSummaryReport(targetDate, targetMarket, targetGroup)
                val accountsInScope = filterAccountsForUi(repository.getAllAccounts(), targetMarket, targetGroup)
                val initialSummary = buildSessionSummary(cached, accountsInScope, targetDate, targetMarket, targetGroup)
                if (_uiState.value.selectedReportDate == targetDate &&
                    _uiState.value.selectedMarketFilter == targetMarket &&
                    _uiState.value.selectedGroupFilter == targetGroup
                ) {
                    _uiState.update { it.copy(summaryReport = initialSummary) }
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
                for (d in report.accountDetails) {
                    sessionDetailsCache["$targetDate|${d.accountId}"] = d
                }
                val sKey = scopeSessionKey(targetDate, targetMarket, targetGroup)
                syncedScopesInSession.add(sKey)
                if (report.lastUpdatedTime.isNotBlank()) {
                    sessionUpdatedTimeByScope[sKey] = report.lastUpdatedTime
                }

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
                    batchCookieQueue = emptyList(),
                    batchCookieIndex = 0,
                    batchCookieNotice = null,
                    loginTargetAccount = account,
                    loginRegion = account.region,
                    showShopeeLoginDialog = true
                )
            }
        }
    }

    // --- Batch Get All Dead Cookies (Phase 1: 6-worker Silent Refresh -> Phase 2: Sequential WebView Queue) ---

    fun startBatchGetDeadCookies(candidates: List<ShopeeAccount>) {
        val state = _uiState.value
        if (state.isLoading || state.isFetchingVideoClicks || state.isBatchRefreshingDeadCookies) return
        if (candidates.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Không có tài khoản Die Cookie nào!") }
            return
        }

        batchCookieJob?.cancel()
        batchDeadSnapshot = candidates
        batchSilentRevivedIds.clear()

        val withCookie = candidates.filter { it.cookieOrToken.isNotBlank() }
        if (withCookie.isEmpty()) {
            launchBatchWebViewPhase(candidates, silentRevivedCount = 0)
            return
        }

        val signCfg = state.phoneSignConfig
        val targetDate = state.selectedReportDate
        val totalSilent = withCookie.size
        val doneCount = AtomicInteger(0)
        val revivedCount = AtomicInteger(0)

        _uiState.update {
            it.copy(
                isBatchRefreshingDeadCookies = true,
                batchSilentProgressText = "Hồi cookie ngầm 0/$totalSilent (sống: 0)...",
                statusBanner = "Đang thử hồi cookie ngầm cho $totalSilent/${candidates.size} TK Die..."
            )
        }

        batchCookieJob = viewModelScope.launch {
            try {
                val sem = Semaphore(6)
                coroutineScope {
                    withCookie.map { acc ->
                        async(Dispatchers.IO) {
                            sem.withPermit {
                                val silent = repository.silentRefreshAccountCookie(acc, signCfg)
                                if (silent.success) {
                                    batchSilentRevivedIds.add(acc.id)
                                    val freshAcc = repository.getAccountById(acc.id) ?: acc.copy(
                                        cookieOrToken = silent.updatedCookie ?: acc.cookieOrToken
                                    )
                                    val detail = repository.fetchSingleAccountReport(
                                        account = freshAcc,
                                        reportDate = targetDate,
                                        phoneSignConfig = signCfg,
                                        includeVideoCount = false
                                    )
                                    replaceSingleAccountDetail(detail)
                                    revivedCount.incrementAndGet()
                                }
                                val d = doneCount.incrementAndGet()
                                val rev = revivedCount.get()
                                _uiState.update {
                                    it.copy(batchSilentProgressText = "Hồi cookie ngầm $d/$totalSilent (sống: $rev)...")
                                }
                            }
                        }
                    }.awaitAll()
                }

                val remaining = candidates.filter { it.id !in batchSilentRevivedIds }
                val totalRevived = batchSilentRevivedIds.size
                if (remaining.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isBatchRefreshingDeadCookies = false,
                            batchSilentProgressText = "",
                            statusBanner = "Đã tự hồi sống lại toàn bộ $totalRevived/${candidates.size} Cookie Die!"
                        )
                    }
                } else {
                    launchBatchWebViewPhase(remaining, silentRevivedCount = totalRevived)
                }
            } catch (_: CancellationException) {
                // Handled by stopBatchGetDeadCookies() or openBatchWebViewNow()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBatchRefreshingDeadCookies = false,
                        batchSilentProgressText = "",
                        statusBanner = "Lỗi lấy Cookie Die: ${e.localizedMessage ?: "Không rõ"}"
                    )
                }
            }
        }
    }

    fun openBatchWebViewNow() {
        if (!_uiState.value.isBatchRefreshingDeadCookies) return
        batchCookieJob?.cancel()
        batchCookieJob = null
        val remaining = batchDeadSnapshot.filter { it.id !in batchSilentRevivedIds }
        val revived = batchSilentRevivedIds.size
        if (remaining.isEmpty()) {
            _uiState.update {
                it.copy(
                    isBatchRefreshingDeadCookies = false,
                    batchSilentProgressText = "",
                    statusBanner = "Đã tự hồi sống lại $revived TK!"
                )
            }
        } else {
            launchBatchWebViewPhase(remaining, silentRevivedCount = revived)
        }
    }

    private fun launchBatchWebViewPhase(remaining: List<ShopeeAccount>, silentRevivedCount: Int) {
        // Put accounts with saved username/password (UP) first for fastest WebView login
        val ordered = remaining.sortedByDescending { it.hasCredentials }
        val first = ordered.first()
        val notice = if (silentRevivedCount > 0) {
            "Đã tự hồi ngầm $silentRevivedCount TK • Còn ${ordered.size} TK cần đăng nhập"
        } else {
            null
        }
        _uiState.update {
            it.copy(
                isBatchRefreshingDeadCookies = false,
                batchSilentProgressText = "",
                batchCookieQueue = ordered,
                batchCookieIndex = 0,
                batchCookieSuccessCount = silentRevivedCount,
                batchCookieSkippedCount = 0,
                batchCookieNotice = notice,
                loginTargetAccount = first,
                loginRegion = first.region,
                showShopeeLoginDialog = true,
                statusBanner = "Hàng đợi Get Cookie: 1/${ordered.size} (${first.name})"
            )
        }
    }

    fun skipCurrentBatchCookieAccount() {
        val state = _uiState.value
        val queue = state.batchCookieQueue
        if (queue.isEmpty()) return
        val skippedName = queue.getOrNull(state.batchCookieIndex)?.name ?: ""
        val nextSkipped = state.batchCookieSkippedCount + 1
        val nextIdx = state.batchCookieIndex + 1

        if (nextIdx < queue.size) {
            val nextAcc = queue[nextIdx]
            _uiState.update {
                it.copy(
                    batchCookieIndex = nextIdx,
                    batchCookieSkippedCount = nextSkipped,
                    batchCookieNotice = "Đã bỏ qua $skippedName → ${nextAcc.name} (${nextIdx + 1}/${queue.size})",
                    loginTargetAccount = nextAcc,
                    loginRegion = nextAcc.region
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    showShopeeLoginDialog = false,
                    loginTargetAccount = null,
                    batchCookieQueue = emptyList(),
                    batchCookieIndex = 0,
                    batchCookieNotice = null,
                    statusBanner = "Hoàn tất lấy Cookie Die: sống lại ${state.batchCookieSuccessCount} TK, bỏ qua $nextSkipped TK"
                )
            }
        }
    }

    fun stopBatchGetDeadCookies() {
        val state = _uiState.value
        val wasSilent = state.isBatchRefreshingDeadCookies
        val wasQueue = state.batchCookieQueue.isNotEmpty()
        batchCookieJob?.cancel()
        batchCookieJob = null
        val revived = if (wasSilent) batchSilentRevivedIds.size else state.batchCookieSuccessCount
        val skipped = state.batchCookieSkippedCount
        _uiState.update {
            it.copy(
                isBatchRefreshingDeadCookies = false,
                batchSilentProgressText = "",
                showShopeeLoginDialog = false,
                loginTargetAccount = null,
                batchCookieQueue = emptyList(),
                batchCookieIndex = 0,
                batchCookieNotice = null,
                statusBanner = when {
                    wasSilent -> "Đã dừng hồi cookie ngầm (sống lại $revived TK)"
                    wasQueue -> "Đã dừng hàng đợi Cookie Die (sống lại $revived TK, bỏ qua $skipped TK)"
                    else -> it.statusBanner
                }
            )
        }
    }

    private fun replaceSingleAccountDetail(newDetail: AccountCommissionDetail) {
        sessionDetailsCache["${newDetail.reportDate}|${newDetail.accountId}"] = newDetail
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
                if (it.accountId == accountId) {
                    val patched = transform(it)
                    sessionDetailsCache["${patched.reportDate}|${patched.accountId}"] = patched
                    patched
                } else {
                    it
                }
            }
            state.copy(summaryReport = current.copy(accountDetails = updatedList))
        }
    }

    fun toggleAmountVisibility() {
        _uiState.update { it.copy(isAmountVisible = !it.isAmountVisible) }
    }

    fun setSelectedDate(date: String) {
        _uiState.update { it.copy(selectedReportDate = date, showDatePickerDialog = false) }
        refreshData(force = false)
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
        if (!show && _uiState.value.batchCookieQueue.isNotEmpty()) {
            stopBatchGetDeadCookies()
            return
        }
        _uiState.update {
            it.copy(
                showShopeeLoginDialog = show,
                loginRegion = region,
                loginTargetAccount = if (show) targetAccount else null,
                batchCookieQueue = if (show) emptyList() else it.batchCookieQueue,
                batchCookieIndex = 0,
                batchCookieNotice = null
            )
        }
    }

    fun onShopeeLoginSuccess(cookieStr: String, region: ShopeeRegion) {
        val state = _uiState.value
        val target = state.loginTargetAccount
        val queue = state.batchCookieQueue

        // Batch Queue Mode: save & sync current account in background, immediately advance to next dead account
        if (queue.isNotEmpty() && target != null && target.id > 0) {
            val nextSuccess = state.batchCookieSuccessCount + 1
            val nextIdx = state.batchCookieIndex + 1
            val reportDate = state.selectedReportDate
            val signCfg = state.phoneSignConfig

            viewModelScope.launch {
                repository.updateAccountCookie(target.id, cookieStr)
                val updated = repository.getAccountById(target.id) ?: target.copy(cookieOrToken = cookieStr)
                val detail = repository.fetchSingleAccountReport(
                    account = updated,
                    reportDate = reportDate,
                    phoneSignConfig = signCfg,
                    includeVideoCount = false
                )
                replaceSingleAccountDetail(detail)
            }

            if (nextIdx < queue.size) {
                val nextAcc = queue[nextIdx]
                _uiState.update {
                    it.copy(
                        batchCookieIndex = nextIdx,
                        batchCookieSuccessCount = nextSuccess,
                        batchCookieNotice = "✓ Đã lưu ${target.name} • Chuyển sang ${nextAcc.name} (${nextIdx + 1}/${queue.size})",
                        loginTargetAccount = nextAcc,
                        loginRegion = nextAcc.region,
                        statusBanner = "Cookie Die: đã lưu ${target.name} ($nextSuccess sống lại)"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        showShopeeLoginDialog = false,
                        loginTargetAccount = null,
                        batchCookieQueue = emptyList(),
                        batchCookieIndex = 0,
                        batchCookieSuccessCount = nextSuccess,
                        batchCookieNotice = null,
                        statusBanner = "Hoàn tất lấy Cookie Die: sống lại $nextSuccess TK, bỏ qua ${state.batchCookieSkippedCount} TK!"
                    )
                }
            }
            return
        }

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

    // --- Full JSON Backup & Restore (#1 — cross-compatible Android <-> iOS) ---

    fun exportFullBackupJsonStream(outputStream: OutputStream?, onResult: (Boolean, String) -> Unit) {
        if (outputStream == null) {
            onResult(false, "Không mở được file lưu")
            return
        }
        _uiState.update { it.copy(isBackupBusy = true, backupStatusMessage = "Đang xuất file sao lưu JSON...") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val accountList = repository.getAllAccounts()
                val accById = accountList.associateBy { it.id }
                val reports = repository.getAllDailyReports()
                val savedGroups = PhoneSignPrefs.loadSavedGroups(app)
                val finance = PhoneSignPrefs.loadFinanceSettings(app)
                val phoneSign = PhoneSignPrefs.load(app)

                var exportedReports = 0
                JsonWriter(OutputStreamWriter(outputStream, Charsets.UTF_8).buffered()).use { w ->
                    w.beginObject()
                    w.name("version").value(1)
                    w.name("exportedAt").value(SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date()))

                    w.name("savedGroups").beginArray()
                    savedGroups.forEach { w.value(it) }
                    w.endArray()

                    w.name("financeSettings").beginObject()
                    w.name("sharePercent").value(finance.sharePercent)
                    w.name("phRateVnd").value(finance.phRateVnd)
                    w.name("idRateVnd").value(finance.idRateVnd)
                    w.name("myRateVnd").value(finance.myRateVnd)
                    w.name("thRateVnd").value(finance.thRateVnd)
                    w.endObject()

                    w.name("phoneSignConfig").beginObject()
                    w.name("enabled").value(phoneSign.enabled)
                    w.name("baseUrl").value(phoneSign.baseUrl)
                    w.name("apiKey").value(phoneSign.apiKey)
                    w.endObject()

                    w.name("sheetConfigs").beginObject()
                    val allSheetKeys = (listOf(AccountGroups.ALL_FILTER) + savedGroups).distinct()
                    for (k in allSheetKeys) {
                        val cfg = PhoneSignPrefs.loadSheetConfig(app, k)
                        w.name(k).beginObject()
                        w.name("sheetUrl").value(cfg.sheetUrl)
                        w.name("defaultPassword").value(cfg.defaultPassword)
                        w.name("onlyExisting").value(cfg.onlyExisting)
                        w.name("codeCol").value(cfg.codeCol)
                        w.name("vnCol").value(cfg.vnCol)
                        w.name("phCol").value(cfg.phCol)
                        w.name("idCol").value(cfg.idCol)
                        w.name("myCol").value(cfg.myCol)
                        w.name("thCol").value(cfg.thCol)
                        w.endObject()
                    }
                    w.endObject()

                    w.name("accounts").beginArray()
                    for (acc in accountList) {
                        w.beginObject()
                        w.name("name").value(acc.name)
                        w.name("cookieOrToken").value(acc.cookieOrToken)
                        w.name("region").value(acc.region.name)
                        w.name("groupName").value(acc.groupName.ifBlank { AccountGroups.DEFAULT_GROUP })
                        w.name("loginUsername").value(acc.loginUsername)
                        w.name("loginPassword").value(acc.loginPassword)
                        w.name("status").value(acc.status)
                        if (acc.videoCount != null) w.name("videoCount").value(acc.videoCount)
                        w.endObject()
                    }
                    w.endArray()

                    // Skip all-zero filler rows to keep backup compact & fast
                    w.name("dailyReports").beginArray()
                    for (r in reports) {
                        if (r.totalCommission == 0L && r.clickCount == 0 && r.orderCount == 0 && r.itemsSold == 0) continue
                        val acc = accById[r.accountId] ?: continue
                        w.beginObject()
                        w.name("accountName").value(acc.name)
                        w.name("region").value(acc.region.name)
                        w.name("groupName").value(acc.groupName.ifBlank { AccountGroups.DEFAULT_GROUP })
                        w.name("reportDate").value(r.reportDate)
                        w.name("totalCommission").value(r.totalCommission)
                        w.name("clickCount").value(r.clickCount)
                        w.name("orderCount").value(r.orderCount)
                        w.name("itemsSold").value(r.itemsSold)
                        w.endObject()
                        exportedReports++
                    }
                    w.endArray()
                    w.endObject()
                }
                val msg = "Đã sao lưu ${accountList.size} TK, $exportedReports báo cáo ngày & cấu hình ra file JSON!"
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isBackupBusy = false, backupStatusMessage = msg, statusBanner = msg) }
                    onResult(true, msg)
                }
            } catch (e: Exception) {
                val msg = "Lỗi sao lưu JSON: ${e.localizedMessage ?: "Không rõ"}"
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isBackupBusy = false, backupStatusMessage = msg) }
                    onResult(false, msg)
                }
            }
        }
    }

    fun importFullBackupJsonStream(inputStream: InputStream?, onResult: (Boolean, String) -> Unit) {
        if (inputStream == null) {
            val msg = "Không đọc được file sao lưu"
            _uiState.update { it.copy(isBackupBusy = false, backupStatusMessage = msg) }
            onResult(false, msg)
            return
        }
        _uiState.update { it.copy(isBackupBusy = true, backupStatusMessage = "Đang đọc & khôi phục file JSON...") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val restoredGroups = LinkedHashSet<String>()
                restoredGroups.addAll(PhoneSignPrefs.loadSavedGroups(app))
                val parsedAccounts = ArrayList<ShopeeAccount>()

                data class RawBackupReport(
                    val accountName: String,
                    val region: String,
                    val groupName: String,
                    val reportDate: String,
                    val totalCommission: Long,
                    val clickCount: Int,
                    val orderCount: Int,
                    val itemsSold: Int
                )
                val rawReports = ArrayList<RawBackupReport>()
                var parsedFin: FinanceSettingsConfig? = null
                var parsedSign: PhoneSignConfig? = null
                val parsedSheets = LinkedHashMap<String, GoogleSheetSyncConfig>()

                fun nextStringSafe(reader: JsonReader): String {
                    return when (reader.peek()) {
                        JsonToken.NULL -> { reader.nextNull(); "" }
                        JsonToken.STRING -> reader.nextString()
                        JsonToken.NUMBER -> reader.nextString()
                        JsonToken.BOOLEAN -> reader.nextBoolean().toString()
                        else -> { reader.skipValue(); "" }
                    }
                }

                fun nextLongSafe(reader: JsonReader): Long {
                    return when (reader.peek()) {
                        JsonToken.NULL -> { reader.nextNull(); 0L }
                        JsonToken.NUMBER -> runCatching { reader.nextLong() }.getOrElse { runCatching { reader.nextDouble().toLong() }.getOrDefault(0L) }
                        JsonToken.STRING -> reader.nextString().trim().toDoubleOrNull()?.toLong() ?: 0L
                        else -> { reader.skipValue(); 0L }
                    }
                }

                fun nextDoubleSafe(reader: JsonReader, fallback: Double): Double {
                    return when (reader.peek()) {
                        JsonToken.NULL -> { reader.nextNull(); fallback }
                        JsonToken.NUMBER -> runCatching { reader.nextDouble() }.getOrDefault(fallback)
                        JsonToken.STRING -> reader.nextString().trim().replace(',', '.').toDoubleOrNull() ?: fallback
                        else -> { reader.skipValue(); fallback }
                    }
                }

                fun nextBoolSafe(reader: JsonReader, fallback: Boolean): Boolean {
                    return when (reader.peek()) {
                        JsonToken.NULL -> { reader.nextNull(); fallback }
                        JsonToken.BOOLEAN -> reader.nextBoolean()
                        JsonToken.NUMBER -> reader.nextInt() != 0
                        JsonToken.STRING -> reader.nextString().equals("true", ignoreCase = true)
                        else -> { reader.skipValue(); fallback }
                    }
                }

                // Stream-parse directly from InputStream (constant low RAM even for 10+ MB backups)
                JsonReader(InputStreamReader(inputStream, Charsets.UTF_8).buffered()).use { reader ->
                    reader.isLenient = true
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "savedGroups" -> {
                                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        val g = nextStringSafe(reader).trim()
                                        if (g.isNotEmpty() && g != AccountGroups.ALL_FILTER) restoredGroups.add(g)
                                    }
                                    reader.endArray()
                                } else reader.skipValue()
                            }
                            "accounts" -> {
                                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                                            reader.skipValue()
                                            continue
                                        }
                                        var name = ""
                                        var cookie = ""
                                        var regStr = "VN"
                                        var grp = AccountGroups.DEFAULT_GROUP
                                        var loginU = ""
                                        var loginP = ""
                                        var status = "Hoạt động"
                                        var videoCount: Int? = null
                                        reader.beginObject()
                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "name" -> name = nextStringSafe(reader).trim()
                                                "cookieOrToken" -> cookie = nextStringSafe(reader)
                                                "region" -> regStr = nextStringSafe(reader).trim().uppercase(Locale.US)
                                                "groupName" -> grp = nextStringSafe(reader).trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
                                                "loginUsername" -> loginU = nextStringSafe(reader)
                                                "loginPassword" -> loginP = nextStringSafe(reader)
                                                "status" -> status = nextStringSafe(reader).ifBlank { "Hoạt động" }
                                                "videoCount" -> {
                                                    if (reader.peek() == JsonToken.NULL) reader.nextNull()
                                                    else videoCount = nextLongSafe(reader).toInt()
                                                }
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                        if (name.isNotEmpty()) {
                                            val region = runCatching { ShopeeRegion.valueOf(regStr) }.getOrDefault(ShopeeRegion.VN)
                                            restoredGroups.add(grp)
                                            parsedAccounts.add(
                                                ShopeeAccount(
                                                    name = name,
                                                    cookieOrToken = cookie,
                                                    region = region,
                                                    groupName = grp,
                                                    loginUsername = loginU,
                                                    loginPassword = loginP,
                                                    status = status,
                                                    videoCount = videoCount
                                                )
                                            )
                                        }
                                    }
                                    reader.endArray()
                                } else reader.skipValue()
                            }
                            "dailyReports" -> {
                                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                                            reader.skipValue()
                                            continue
                                        }
                                        var aName = ""
                                        var regStr = "VN"
                                        var grp = AccountGroups.DEFAULT_GROUP
                                        var rDate = ""
                                        var comm = 0L
                                        var clicks = 0
                                        var orders = 0
                                        var items = 0
                                        reader.beginObject()
                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "accountName" -> aName = nextStringSafe(reader).trim()
                                                "region" -> regStr = nextStringSafe(reader).trim().uppercase(Locale.US)
                                                "groupName" -> grp = nextStringSafe(reader).trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
                                                "reportDate" -> rDate = nextStringSafe(reader).trim()
                                                "totalCommission" -> comm = nextLongSafe(reader)
                                                "clickCount" -> clicks = nextLongSafe(reader).toInt()
                                                "orderCount" -> orders = nextLongSafe(reader).toInt()
                                                "itemsSold" -> items = nextLongSafe(reader).toInt()
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                        // Skip all-zero filler rows to speed up large restores
                                        if (aName.isNotEmpty() && rDate.isNotEmpty() && (comm != 0L || clicks != 0 || orders != 0 || items != 0)) {
                                            rawReports.add(RawBackupReport(aName, regStr, grp, rDate, comm, clicks, orders, items))
                                        }
                                    }
                                    reader.endArray()
                                } else reader.skipValue()
                            }
                            "financeSettings" -> {
                                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                    var share = 63.0
                                    var phR = 446.0
                                    var idR = 1.56
                                    var myR = 6918.0
                                    var thR = 842.0
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        when (reader.nextName()) {
                                            "sharePercent" -> share = nextDoubleSafe(reader, 63.0)
                                            "phRateVnd" -> phR = nextDoubleSafe(reader, 446.0)
                                            "idRateVnd" -> idR = nextDoubleSafe(reader, 1.56)
                                            "myRateVnd" -> myR = nextDoubleSafe(reader, 6918.0)
                                            "thRateVnd" -> thR = nextDoubleSafe(reader, 842.0)
                                            else -> reader.skipValue()
                                        }
                                    }
                                    reader.endObject()
                                    parsedFin = FinanceSettingsConfig(
                                        sharePercent = share.coerceIn(0.1, 100.0),
                                        phRateVnd = if (phR > 0) phR else 446.0,
                                        idRateVnd = if (idR > 0) idR else 1.56,
                                        myRateVnd = if (myR > 0) myR else 6918.0,
                                        thRateVnd = if (thR > 0) thR else 842.0
                                    )
                                } else reader.skipValue()
                            }
                            "phoneSignConfig" -> {
                                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                    var en = true
                                    var url = "https://sign.aptm.io.vn"
                                    var key = ""
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        when (reader.nextName()) {
                                            "enabled" -> en = nextBoolSafe(reader, true)
                                            "baseUrl" -> url = nextStringSafe(reader).trim().ifEmpty { "https://sign.aptm.io.vn" }
                                            "apiKey" -> key = nextStringSafe(reader).trim()
                                            else -> reader.skipValue()
                                        }
                                    }
                                    reader.endObject()
                                    parsedSign = PhoneSignConfig(enabled = en, baseUrl = url, apiKey = key)
                                } else reader.skipValue()
                            }
                            "sheetConfigs" -> {
                                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        val grpKey = reader.nextName()
                                        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                                            reader.skipValue()
                                            continue
                                        }
                                        var sUrl = GoogleSheetSyncConfig.DEFAULT_GOOGLE_SHEET_URL
                                        var sPass = ""
                                        var sOnly = true
                                        var cCode = ""
                                        var cVn = ""
                                        var cPh = ""
                                        var cId = ""
                                        var cMy = ""
                                        var cTh = ""
                                        reader.beginObject()
                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "sheetUrl" -> sUrl = nextStringSafe(reader).trim().ifEmpty { GoogleSheetSyncConfig.DEFAULT_GOOGLE_SHEET_URL }
                                                "defaultPassword" -> sPass = nextStringSafe(reader).trim()
                                                "onlyExisting" -> sOnly = nextBoolSafe(reader, true)
                                                "codeCol" -> cCode = GoogleSheetSyncConfig.normalizeColumnInput(nextStringSafe(reader))
                                                "vnCol" -> cVn = GoogleSheetSyncConfig.normalizeColumnInput(nextStringSafe(reader))
                                                "phCol" -> cPh = GoogleSheetSyncConfig.normalizeColumnInput(nextStringSafe(reader))
                                                "idCol" -> cId = GoogleSheetSyncConfig.normalizeColumnInput(nextStringSafe(reader))
                                                "myCol" -> cMy = GoogleSheetSyncConfig.normalizeColumnInput(nextStringSafe(reader))
                                                "thCol" -> cTh = GoogleSheetSyncConfig.normalizeColumnInput(nextStringSafe(reader))
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                        parsedSheets[grpKey] = GoogleSheetSyncConfig(
                                            sheetUrl = sUrl,
                                            defaultPassword = sPass,
                                            onlyExisting = sOnly,
                                            codeCol = cCode,
                                            vnCol = cVn,
                                            phCol = cPh,
                                            idCol = cId,
                                            myCol = cMy,
                                            thCol = cTh
                                        )
                                    }
                                    reader.endObject()
                                } else reader.skipValue()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }

                PhoneSignPrefs.saveSavedGroups(app, restoredGroups.toList())
                val accCount = if (parsedAccounts.isNotEmpty()) repository.addAccountsBatch(parsedAccounts) else 0

                val currentAccounts = repository.getAllAccounts()
                val idByKey = HashMap<String, Long>(currentAccounts.size * 2)
                for (a in currentAccounts) {
                    val key = "${a.name}|${a.region.name}|${a.groupName.ifBlank { AccountGroups.DEFAULT_GROUP }}"
                    idByKey[key] = a.id
                }

                val toSaveReports = ArrayList<AccountDatabaseHelper.StoredDailyReport>(rawReports.size)
                for (r in rawReports) {
                    val accId = idByKey["${r.accountName}|${r.region}|${r.groupName}"] ?: continue
                    toSaveReports.add(
                        AccountDatabaseHelper.StoredDailyReport(
                            accountId = accId,
                            reportDate = r.reportDate,
                            totalCommission = r.totalCommission,
                            clickCount = r.clickCount,
                            orderCount = r.orderCount,
                            itemsSold = r.itemsSold
                        )
                    )
                }
                val repCount = repository.saveDailyReportsBatch(toSaveReports)

                parsedFin?.let { PhoneSignPrefs.saveFinanceSettings(app, it) }
                parsedSign?.let { PhoneSignPrefs.save(app, it) }
                for ((k, cfg) in parsedSheets) {
                    PhoneSignPrefs.saveSheetConfig(app, cfg, k)
                }

                val reloadedFin = PhoneSignPrefs.loadFinanceSettings(app)
                val reloadedSign = PhoneSignPrefs.load(app)
                val reloadedSheet = PhoneSignPrefs.loadSheetConfig(app, _uiState.value.selectedGroupFilter)
                syncedScopesInSession.clear()
                sessionDetailsCache.clear()
                sessionUpdatedTimeByScope.clear()
                val cached = repository.getCachedSummaryReport(
                    _uiState.value.selectedReportDate,
                    _uiState.value.selectedMarketFilter,
                    _uiState.value.selectedGroupFilter
                )
                val msg = "Đã khôi phục $accCount TK, $repCount báo cáo có số liệu & toàn bộ cài đặt!"

                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            isBackupBusy = false,
                            backupStatusMessage = msg,
                            financeSettings = reloadedFin,
                            phoneSignConfig = reloadedSign,
                            googleSheetConfig = reloadedSheet,
                            summaryReport = cached,
                            statusBanner = msg
                        )
                    }
                    onResult(true, msg)
                }
            } catch (e: Exception) {
                val msg = "Lỗi khôi phục JSON: ${e.localizedMessage ?: e.javaClass.simpleName}"
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isBackupBusy = false, backupStatusMessage = msg) }
                    onResult(false, msg)
                }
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
