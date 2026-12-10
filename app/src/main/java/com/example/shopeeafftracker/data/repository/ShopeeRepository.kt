package com.example.shopeeafftracker.data.repository

import com.example.shopeeafftracker.data.local.AccountDatabaseHelper
import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.PhoneSignConfig
import com.example.shopeeafftracker.data.model.ReportMode
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.data.model.SilentRefreshResult
import com.example.shopeeafftracker.data.model.SummaryCommissionReport
import com.example.shopeeafftracker.data.remote.ShopeeApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ShopeeRepository(
    private val dbHelper: AccountDatabaseHelper,
    private val apiService: ShopeeApiService
) {

    private val _accountsFlow = MutableStateFlow<List<ShopeeAccount>>(emptyList())
    val accountsFlow: Flow<List<ShopeeAccount>> = _accountsFlow.asStateFlow()

    suspend fun getAllAccounts(): List<ShopeeAccount> = withContext(Dispatchers.IO) {
        dbHelper.getAllAccounts()
    }

    suspend fun getAccountById(accountId: Long): ShopeeAccount? = withContext(Dispatchers.IO) {
        dbHelper.getAccountById(accountId)
    }

    suspend fun refreshAccountsList() = withContext(Dispatchers.IO) {
        val accounts = dbHelper.getAllAccounts()
        _accountsFlow.value = accounts
    }

    suspend fun initializeDefaultAccountsIfEmpty() = withContext(Dispatchers.IO) {
        refreshAccountsList()
    }

    suspend fun addAccount(account: ShopeeAccount): Long = withContext(Dispatchers.IO) {
        val id = dbHelper.insertAccount(account)
        refreshAccountsList()
        id
    }

    suspend fun addAccountsBatch(accounts: List<ShopeeAccount>): Int = withContext(Dispatchers.IO) {
        val count = dbHelper.insertAccountsBatch(accounts)
        refreshAccountsList()
        count
    }

    suspend fun updateAccount(account: ShopeeAccount) = withContext(Dispatchers.IO) {
        dbHelper.updateAccount(account)
        refreshAccountsList()
    }

    suspend fun updateAccountCookie(accountId: Long, newCookie: String) = withContext(Dispatchers.IO) {
        dbHelper.updateAccountCookie(accountId, newCookie)
        refreshAccountsList()
    }

    suspend fun saveDailyReport(accountId: Long, reportDate: String, commission: Long, clicks: Int, orders: Int) = withContext(Dispatchers.IO) {
        dbHelper.saveDailyReport(accountId, reportDate, commission, clicks, orders)
    }

    suspend fun deleteAccount(accountId: Long) = withContext(Dispatchers.IO) {
        dbHelper.deleteAccount(accountId)
        refreshAccountsList()
    }

    suspend fun silentRefreshAccountCookie(
        account: ShopeeAccount,
        phoneSignConfig: PhoneSignConfig
    ): SilentRefreshResult = withContext(Dispatchers.IO) {
        val res = apiService.silentRefreshCookie(account, phoneSignConfig)
        if (res.success && !res.updatedCookie.isNullOrBlank()) {
            dbHelper.updateAccountCookie(account.id, res.updatedCookie)
            refreshAccountsList()
        }
        res
    }

    /**
     * Default summary sync: COMMISSION ONLY (includeVideoCount = false) so we never
     * hammer creator.shopee.* on routine refreshes and maximize cookie longevity.
     */
    suspend fun getSummaryReport(
        reportDate: String,
        mode: ReportMode,
        marketFilter: ShopeeRegion? = null,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        includeVideoCount: Boolean = false
    ): SummaryCommissionReport = withContext(Dispatchers.IO) {
        val allAccounts = dbHelper.getAllAccounts()
        val accounts = if (marketFilter != null) allAccounts.filter { it.region == marketFilter } else allAccounts
        val details = mutableListOf<AccountCommissionDetail>()

        // Paced chunks of 3 (gentle on Shopee anti-bot)
        val chunkedAccounts = accounts.chunked(3)
        for ((chunkIdx, chunk) in chunkedAccounts.withIndex()) {
            val deferreds = chunk.map { account ->
                async {
                    fetchSingleAccountInternal(
                        account = account,
                        reportDate = reportDate,
                        mode = mode,
                        phoneSignConfig = phoneSignConfig,
                        includeVideoCount = includeVideoCount
                    )
                }
            }
            details.addAll(deferreds.awaitAll())
            if (chunkIdx < chunkedAccounts.size - 1) {
                delay(350L)
            }
        }

        refreshAccountsList()

        val totalCommission = details.sumOf { it.totalCommission }
        val reconciledPayment = details.sumOf { it.reconciledPayment }
        val timeFormat = SimpleDateFormat("HH:mm dd-MM", Locale.getDefault())
        val lastUpdated = timeFormat.format(Date())

        SummaryCommissionReport(
            reportDate = reportDate,
            totalCommission = totalCommission,
            reconciledPayment = reconciledPayment,
            receivedPayment = 0L,
            totalAccounts = accounts.size,
            lastUpdatedTime = lastUpdated,
            accountDetails = details
        )
    }

    suspend fun fetchSingleAccountReport(
        account: ShopeeAccount,
        reportDate: String,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        includeVideoCount: Boolean = false
    ): AccountCommissionDetail = withContext(Dispatchers.IO) {
        val detail = fetchSingleAccountInternal(
            account = account,
            reportDate = reportDate,
            mode = ReportMode.CONVERSION,
            phoneSignConfig = phoneSignConfig,
            includeVideoCount = includeVideoCount
        )
        refreshAccountsList()
        detail
    }

    /**
     * ON-DEMAND ONLY: Fetch Video count (creator.shopee.*) + Clicks (affiliate dashboard)
     * for one account.
     */
    suspend fun fetchSingleAccountVideoAndClicks(
        account: ShopeeAccount,
        reportDate: String,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig()
    ): Pair<Int?, Int?> = withContext(Dispatchers.IO) {
        if (account.cookieOrToken.isBlank()) return@withContext null to null
        val onCookieUpdated: (String) -> Unit = { newCookie ->
            dbHelper.updateAccountCookie(account.id, newCookie)
        }
        val videoDeferred = async { apiService.fetchPostedVideoCount(account, onCookieUpdated) }
        val clicksDeferred = async { apiService.fetchDashboardClicks(account, reportDate, phoneSignConfig, onCookieUpdated) }

        val liveVideoCount = videoDeferred.await()
        val liveClicks = clicksDeferred.await()

        if (liveVideoCount != null) {
            dbHelper.updateAccountVideoCount(account.id, liveVideoCount)
        }
        if (liveClicks != null) {
            dbHelper.updateDailyReportClicks(account.id, reportDate, liveClicks)
        }
        refreshAccountsList()
        liveVideoCount to liveClicks
    }

    /**
     * ON-DEMAND ONLY: Fetch Video count + Clicks for all accounts in the active market.
     */
    suspend fun refreshMarketVideoAndClicks(
        reportDate: String,
        marketFilter: ShopeeRegion,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val accounts = dbHelper.getAllAccounts().filter { it.region == marketFilter }
        var ok = 0
        var fail = 0
        for ((index, account) in accounts.withIndex()) {
            onProgress?.invoke(index, accounts.size)
            if (account.cookieOrToken.isBlank()) {
                fail++
                continue
            }
            val (video, clicks) = fetchSingleAccountVideoAndClicks(account, reportDate, phoneSignConfig)
            if (video != null || clicks != null) ok++ else fail++
            if (index < accounts.size - 1) delay(350L)
        }
        onProgress?.invoke(accounts.size, accounts.size)
        refreshAccountsList()
        ok to fail
    }

    private suspend fun fetchSingleAccountInternal(
        account: ShopeeAccount,
        reportDate: String,
        mode: ReportMode,
        phoneSignConfig: PhoneSignConfig,
        includeVideoCount: Boolean
    ): AccountCommissionDetail {
        if (account.cookieOrToken.isBlank()) {
            val storedReport = dbHelper.getDailyReport(account.id, account.name, reportDate)
            return storedReport?.copy(
                currencySymbol = account.region.currencySymbol,
                videoCount = account.videoCount
            ) ?: AccountCommissionDetail(
                accountId = account.id,
                accountName = account.name,
                reportDate = reportDate,
                totalCommission = 0L,
                currencySymbol = account.region.currencySymbol,
                videoCount = account.videoCount,
                status = "Chưa dán Cookie"
            )
        }

        val onCookieUpdated: (String) -> Unit = { newCookie ->
            dbHelper.updateAccountCookie(account.id, newCookie)
        }

        val apiReport = apiService.fetchAccountCommission(
            account = account,
            reportDate = reportDate,
            mode = mode,
            phoneSignConfig = phoneSignConfig,
            onCookieUpdated = onCookieUpdated
        )

        var resolvedVideoCount = account.videoCount
        if (includeVideoCount && apiReport.status == "Thành công") {
            val liveVideoCount = apiService.fetchPostedVideoCount(account, onCookieUpdated)
            if (liveVideoCount != null) {
                dbHelper.updateAccountVideoCount(account.id, liveVideoCount)
                resolvedVideoCount = liveVideoCount
            }
        }

        if (apiReport.status == "Thành công") {
            val prevStored = dbHelper.getDailyReport(account.id, account.name, reportDate)
            val resolvedClicks = if (apiReport.clickCount > 0) apiReport.clickCount else (prevStored?.clickCount ?: 0)
            dbHelper.saveDailyReport(
                accountId = account.id,
                reportDate = reportDate,
                commission = apiReport.totalCommission,
                clicks = resolvedClicks,
                orders = apiReport.orderCount,
                itemsSold = apiReport.itemsSoldCount
            )
            return apiReport.copy(
                clickCount = resolvedClicks,
                videoCount = resolvedVideoCount
            )
        }

        // Preserve accurate failure status ("Die Cookie", "418 - Chờ", "Lỗi mạng")
        val storedReport = dbHelper.getDailyReport(account.id, account.name, reportDate)
        return if (storedReport != null) {
            storedReport.copy(
                currencySymbol = account.region.currencySymbol,
                videoCount = resolvedVideoCount,
                status = apiReport.status,
                errorMessage = apiReport.errorMessage
            )
        } else {
            apiReport.copy(videoCount = resolvedVideoCount)
        }
    }
}
