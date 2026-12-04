package com.example.shopeeafftracker.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.shopeeafftracker.data.local.AccountDatabaseHelper
import com.example.shopeeafftracker.data.local.ActivationManager
import com.example.shopeeafftracker.data.local.AppUpdateInfo
import com.example.shopeeafftracker.data.local.UpdateManager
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
import java.util.Locale
import java.util.TimeZone

private fun getYesterdayDateStr(): String {
    val format = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
    format.timeZone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
    val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))
    cal.add(Calendar.DAY_OF_YEAR, -1) // Yesterday's Date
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
    val summaryReport: SummaryCommissionReport? = null,
    val accounts: List<ShopeeAccount> = emptyList(),
    val filteredAccounts: List<ShopeeAccount> = emptyList(),
    val isLoading: Boolean = false,
    val showAddAccountDialog: Boolean = false,
    val showImportTxtDialog: Boolean = false,
    val showShopeeLoginDialog: Boolean = false,
    val loginRegion: ShopeeRegion = ShopeeRegion.VN,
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
        _uiState.update { it.copy(isAppActivated = activated) }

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

    fun onActivationCompleted() {
        _uiState.update { it.copy(isAppActivated = true) }
        refreshData()
    }

    private fun observeAccounts() {
        viewModelScope.launch {
            repository.accountsFlow.collect { accountList ->
                val filter = _uiState.value.selectedMarketFilter
                val filtered = accountList.filter { it.region == filter }
                _uiState.update { it.copy(accounts = accountList, filteredAccounts = filtered) }
            }
        }
    }

    fun setMarketFilter(region: ShopeeRegion) {
        _uiState.update {
            val allAccs = it.accounts
            val filtered = allAccs.filter { acc -> acc.region == region }
            it.copy(selectedMarketFilter = region, filteredAccounts = filtered)
        }
        refreshData()
    }

    fun setReportMode(mode: ReportMode) {
        _uiState.update { it.copy(reportMode = mode) }
        refreshData()
    }

    fun refreshData() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val targetDate = _uiState.value.selectedReportDate
            val targetMode = _uiState.value.reportMode
            val targetMarket = _uiState.value.selectedMarketFilter

            _uiState.update { it.copy(isLoading = true) }
            try {
                val report = repository.getSummaryReport(
                    reportDate = targetDate,
                    mode = targetMode,
                    marketFilter = targetMarket
                )
                if (_uiState.value.selectedReportDate == targetDate &&
                    _uiState.value.selectedMarketFilter == targetMarket
                ) {
                    _uiState.update {
                        it.copy(
                            summaryReport = report,
                            isLoading = false
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage
                    )
                }
            }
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

            val detail = repository.getSummaryReport(
                reportDate = rangeStr,
                mode = ReportMode.CONVERSION,
                marketFilter = account.region
            ).accountDetails.find { it.accountId == account.id }

            val stats = AccountMonthlyStats(
                monthLabel = monthLabel,
                dateRangeStr = rangeStr,
                totalCommission = detail?.totalCommission ?: 0L,
                totalOrders = detail?.orderCount ?: 0,
                totalClicks = detail?.clickCount ?: 0,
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
        _uiState.update { it.copy(showImportTxtDialog = show) }
    }

    fun showShopeeLoginDialog(show: Boolean, region: ShopeeRegion = ShopeeRegion.VN) {
        _uiState.update { it.copy(showShopeeLoginDialog = show, loginRegion = region) }
    }

    fun onShopeeLoginSuccess(cookieStr: String, region: ShopeeRegion) {
        viewModelScope.launch {
            _uiState.update { it.copy(showShopeeLoginDialog = false, isLoading = true) }
            val username = apiService.fetchUserProfile(cookieStr, region) ?: "Shopee Account"
            val newAccount = ShopeeAccount(
                name = username,
                cookieOrToken = cookieStr,
                region = region
            )
            repository.addAccount(newAccount)
            refreshData()
        }
    }

    fun importAccountsFromTxtStream(
        inputStream: InputStream,
        targetRegion: ShopeeRegion = ShopeeRegion.VN,
        onResult: (Int) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val accountList = mutableListOf<ShopeeAccount>()
            try {
                val lines = inputStream.bufferedReader().readLines()
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.isNotBlank() && trimmed.contains("|")) {
                        val parts = trimmed.split("|")
                        if (parts.size >= 2) {
                            val username = parts[0].trim()
                            val cookie = parts[1].trim()
                            var region = targetRegion

                            if (parts.size >= 3) {
                                val regCode = parts[2].trim().uppercase()
                                try {
                                    region = ShopeeRegion.valueOf(regCode)
                                } catch (e: Exception) {
                                    // Fallback to targetRegion
                                }
                            }

                            if (username.isNotEmpty() && cookie.isNotEmpty()) {
                                accountList.add(
                                    ShopeeAccount(
                                        name = username,
                                        cookieOrToken = cookie,
                                        region = region
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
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
                    if (account.name.isNotBlank() && account.cookieOrToken.isNotBlank()) {
                        val line = "${account.name}|${account.cookieOrToken}|${account.region.name}"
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
