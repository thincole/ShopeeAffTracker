package com.example.shopeeafftracker.data.repository

import com.example.shopeeafftracker.data.local.AccountDatabaseHelper
import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.AccountGroups
import com.example.shopeeafftracker.data.model.GoogleSheetSyncConfig
import com.example.shopeeafftracker.data.model.GoogleSheetSyncResult
import com.example.shopeeafftracker.data.model.LiveExchangeRateResult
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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

    suspend fun getAllDailyReports(): List<AccountDatabaseHelper.StoredDailyReport> = withContext(Dispatchers.IO) {
        dbHelper.getAllDailyReports()
    }

    suspend fun saveDailyReportsBatch(reports: List<AccountDatabaseHelper.StoredDailyReport>): Int = withContext(Dispatchers.IO) {
        dbHelper.saveDailyReportsBatch(reports)
    }

    suspend fun deleteAccount(accountId: Long) = withContext(Dispatchers.IO) {
        dbHelper.deleteAccount(accountId)
        refreshAccountsList()
    }

    suspend fun renameGroup(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        dbHelper.renameGroup(oldName, newName)
        refreshAccountsList()
    }

    suspend fun deleteGroupMoveToTarget(groupName: String, fallbackGroup: String) = withContext(Dispatchers.IO) {
        dbHelper.deleteGroupMoveToTarget(groupName, fallbackGroup)
        refreshAccountsList()
    }

    suspend fun moveAccountsToGroup(accountIds: Collection<Long>, targetGroup: String): Int = withContext(Dispatchers.IO) {
        val count = dbHelper.moveAccountsToGroup(accountIds, targetGroup)
        refreshAccountsList()
        count
    }

    suspend fun deleteAccountsBatch(accountIds: Collection<Long>): Int = withContext(Dispatchers.IO) {
        val count = dbHelper.deleteAccountsBatch(accountIds)
        refreshAccountsList()
        count
    }

    suspend fun fetchLiveExchangeRates(): LiveExchangeRateResult {
        return apiService.fetchLiveExchangeRates()
    }

    suspend fun syncCredentialsFromGoogleSheet(
        config: GoogleSheetSyncConfig,
        targetRegionForNew: ShopeeRegion = ShopeeRegion.PH,
        targetGroupFilter: String = AccountGroups.ALL_FILTER
    ): GoogleSheetSyncResult = withContext(Dispatchers.IO) {
        val parsed = apiService.fetchGoogleSheetCredentials(
            rawSheetUrl = config.sheetUrl,
            passwordOverride = config.defaultPassword,
            columnConfig = config
        )
        val onlyExisting = config.onlyExisting
        if (!parsed.success) {
            return@withContext GoogleSheetSyncResult(
                success = false,
                message = parsed.errorMessage
            )
        }

        // Normalize account label by stripping region prefixes/suffixes (PH/MY/ID/VN/M/P) & punctuation
        fun extractCoreCode(raw: String): String {
            var s = raw.trim().uppercase(Locale.US)
                .replace("(", " ").replace(")", " ")
                .replace("[", " ").replace("]", " ")
                .trim()
            val tokens = listOf(
                "SHOPEE",
                "PH_", "MY_", "ID_", "VN_", "TH_",
                "PH-", "MY-", "ID-", "VN-", "TH-",
                "P_", "M_", "T_", "P-", "M-", "T-",
                "PH", "MY", "ID", "VN", "TH"
            )
            var changed = true
            while (changed) {
                changed = false
                for (tok in tokens) {
                    if (s.startsWith(tok) && s.length > tok.length) {
                        s = s.substring(tok.length).trimStart('_', '-', ' ', '.')
                        changed = true
                    }
                    if (s.endsWith(tok) && s.length > tok.length) {
                        s = s.substring(0, s.length - tok.length).trimEnd('_', '-', ' ', '.')
                        changed = true
                    }
                }
            }
            if (s.length >= 3 && (s[0] == 'M' || s[0] == 'P' || s[0] == 'T') && s[1].isDigit()) {
                s = s.substring(1)
            }
            return s.trim('_', '-', ' ', '.')
        }

        fun extractTrailingNumber(raw: String): String {
            val match = Regex("(\\d{2,})\\D*$").find(raw.trim()) ?: return ""
            val stripped = match.groupValues[1].trimStart('0')
            return stripped.ifEmpty { "0" }
        }

        // Batch zero-padding equivalence: MYPH4084 ("4084") <-> PH484 ("484"), MYPH4001 <-> PH401, etc.
        fun batchNumberVariants(numKey: String): List<String> {
            val out = ArrayList<String>(2)
            if (numKey.length == 4 && numKey[1] == '0') {
                out.add("${numKey[0]}${numKey.substring(2)}")
            } else if (numKey.length == 5 && numKey[1] == '0' && numKey[2] == '0') {
                out.add("${numKey[0]}${numKey.substring(3)}")
            } else if (numKey.length == 3) {
                out.add("${numKey[0]}0${numKey.substring(1)}")
            }
            return out
        }

        // Index per region so an empty MY cell in one row never shadows a filled MY cell
        val allSheetNumKeys = HashSet<String>()
        val byExactCode = HashMap<ShopeeRegion, HashMap<String, String>>()
        val byCoreCode = HashMap<ShopeeRegion, HashMap<String, String>>()
        val byNumKey = HashMap<ShopeeRegion, HashMap<String, String>>()
        val byUsername = HashMap<ShopeeRegion, HashMap<String, String>>()
        val byCrossRowUser = HashMap<ShopeeRegion, HashMap<String, String>>()
        val byAffId = HashMap<ShopeeRegion, HashMap<String, String>>()

        for (row in parsed.rows) {
            val normCode = row.code.trim().uppercase(Locale.US)
            val core = extractCoreCode(normCode)
            val numKey = extractTrailingNumber(normCode)
            if (numKey.length >= 2) allSheetNumKeys.add(numKey)

            for ((reg, user) in row.usersByRegion) {
                if (normCode.isNotEmpty()) {
                    byExactCode.getOrPut(reg) { HashMap() }.putIfAbsent(normCode, user)
                }
                if (core.length >= 2) {
                    byCoreCode.getOrPut(reg) { HashMap() }.putIfAbsent(core, user)
                }
                if (numKey.length >= 2) {
                    byNumKey.getOrPut(reg) { HashMap() }.putIfAbsent(numKey, user)
                }
                byUsername.getOrPut(reg) { HashMap() }[user.lowercase(Locale.US)] = user
                for ((_, otherUser) in row.usersByRegion) {
                    byCrossRowUser.getOrPut(reg) { HashMap() }.putIfAbsent(otherUser.lowercase(Locale.US), user)
                }
                row.affIdsByRegion[reg]?.let { affId ->
                    byAffId.getOrPut(reg) { HashMap() }.putIfAbsent(affId, user)
                }
            }
        }

        val filterBySpecificGroup = targetGroupFilter.isNotBlank() && targetGroupFilter != AccountGroups.ALL_FILTER
        val insertGroupName = if (filterBySpecificGroup) targetGroupFilter else AccountGroups.DEFAULT_GROUP

        val allExisting = dbHelper.getAllAccounts()
        val scopedAccounts = if (filterBySpecificGroup) {
            allExisting.filter { it.groupName == targetGroupFilter }
        } else {
            allExisting
        }

        val updates = ArrayList<Triple<Long, String, String>>()
        val matchedKeysForNew = HashSet<String>()
        val matchedByRegion = LinkedHashMap<ShopeeRegion, Int>()
        val unmatchedSamples = ArrayList<String>()
        var skipped = 0

        for (acc in scopedAccounts) {
            val normName = acc.name.trim().uppercase(Locale.US)
            val core = extractCoreCode(normName)
            val numKey = extractTrailingNumber(normName)
            val lowerName = acc.name.trim().lowercase(Locale.US)
            val digitsOnly = acc.name.filter { it.isDigit() }

            var matchedVariantNum = ""
            var matchedUser = byExactCode[acc.region]?.get(normName)
                ?: byCoreCode[acc.region]?.get(core)
                ?: byNumKey[acc.region]?.get(numKey)

            if (matchedUser == null && numKey.isNotEmpty() && !allSheetNumKeys.contains(numKey)) {
                for (variant in batchNumberVariants(numKey)) {
                    val found = byNumKey[acc.region]?.get(variant) ?: byCoreCode[acc.region]?.get(variant)
                    if (found != null) {
                        matchedUser = found
                        matchedVariantNum = variant
                        break
                    }
                }
            }

            if (matchedUser == null) {
                matchedUser = byUsername[acc.region]?.get(lowerName)
                    ?: byCrossRowUser[acc.region]?.get(lowerName)
                    ?: (if (digitsOnly.length >= 6) byAffId[acc.region]?.get(digitsOnly) else null)
            }

            if (!matchedUser.isNullOrBlank()) {
                updates.add(Triple(acc.id, matchedUser, parsed.defaultPassword))
                matchedByRegion[acc.region] = (matchedByRegion[acc.region] ?: 0) + 1
                if (acc.region == targetRegionForNew) {
                    matchedKeysForNew.add(normName)
                    if (core.length >= 2) matchedKeysForNew.add(core)
                    if (numKey.length >= 2) matchedKeysForNew.add(numKey)
                    if (matchedVariantNum.length >= 2) matchedKeysForNew.add(matchedVariantNum)
                    matchedKeysForNew.add(matchedUser.lowercase(Locale.US))
                }
            } else {
                skipped++
                if (unmatchedSamples.size < 3) unmatchedSamples.add("${acc.name}(${acc.region.code})")
            }
        }

        val updatedCount = dbHelper.updateAccountCredentialsBatch(updates)

        var insertedCount = 0
        if (!onlyExisting) {
            val toInsert = ArrayList<ShopeeAccount>()
            for (row in parsed.rows) {
                val user = row.usersByRegion[targetRegionForNew] ?: continue
                val rawCode = row.code.trim().ifEmpty { user }
                val normRaw = rawCode.uppercase(Locale.US)
                val core = extractCoreCode(normRaw)
                val numKey = extractTrailingNumber(normRaw)
                if (matchedKeysForNew.contains(normRaw) ||
                    (core.length >= 2 && matchedKeysForNew.contains(core)) ||
                    (numKey.length >= 2 && matchedKeysForNew.contains(numKey)) ||
                    matchedKeysForNew.contains(user.lowercase(Locale.US))
                ) {
                    continue
                }
                val displayCode = if (targetRegionForNew != ShopeeRegion.PH && normRaw.startsWith("PH")) {
                    targetRegionForNew.code + rawCode.substring(2)
                } else {
                    rawCode
                }
                toInsert.add(
                    ShopeeAccount(
                        name = displayCode,
                        cookieOrToken = "",
                        region = targetRegionForNew,
                        groupName = insertGroupName,
                        loginUsername = user,
                        loginPassword = parsed.defaultPassword
                    )
                )
            }
            if (toInsert.isNotEmpty()) {
                insertedCount = dbHelper.insertAccountsBatch(toInsert)
            }
        }

        refreshAccountsList()

        val scopeLabel = if (filterBySpecificGroup) " [$targetGroupFilter]" else ""
        val breakdown = matchedByRegion.entries.joinToString(", ") { "${it.value} ${it.key.code}" }
        val msg = buildString {
            append("Đã nạp User/Pass$scopeLabel cho $updatedCount TK")
            if (breakdown.isNotBlank()) append(" ($breakdown)")
            append(" • pass: ${parsed.defaultPassword}")
            if (insertedCount > 0) append(" • Thêm mới $insertedCount TK ${targetRegionForNew.code}")
            if (skipped > 0 && onlyExisting) {
                append(" • Không khớp $skipped TK")
                if (updatedCount == 0) {
                    if (unmatchedSamples.isNotEmpty()) {
                        append(" (vd: ${unmatchedSamples.joinToString(", ")})")
                    }
                    if (parsed.resolvedColumnsSummary.isNotBlank()) {
                        append(" • Cột đọc: ${parsed.resolvedColumnsSummary}")
                    }
                }
            }
        }

        GoogleSheetSyncResult(
            success = true,
            matchedCount = updatedCount,
            insertedCount = insertedCount,
            skippedCount = skipped,
            detectedPassword = parsed.defaultPassword,
            message = msg
        )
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

    private fun filterAccounts(
        allAccounts: List<ShopeeAccount>,
        marketFilter: ShopeeRegion?,
        groupFilter: String?
    ): List<ShopeeAccount> {
        val byMarket = if (marketFilter != null) allAccounts.filter { it.region == marketFilter } else allAccounts
        val grp = groupFilter?.trim().orEmpty()
        return if (grp.isNotEmpty() && grp != AccountGroups.ALL_FILTER) {
            byMarket.filter { it.groupName == grp }
        } else {
            byMarket
        }
    }

    /**
     * Load cached daily report immediately so UI shows last known numbers
     * instead of flashing 0 while live refresh runs.
     */
    suspend fun getCachedSummaryReport(
        reportDate: String,
        marketFilter: ShopeeRegion? = null,
        groupFilter: String? = null
    ): SummaryCommissionReport = withContext(Dispatchers.IO) {
        val accounts = filterAccounts(dbHelper.getAllAccounts(), marketFilter, groupFilter)
        val details = accounts.map { acc ->
            val stored = dbHelper.getDailyReport(acc.id, acc.name, reportDate)
            stored?.copy(
                currencySymbol = acc.region.currencySymbol,
                videoCount = acc.videoCount
            ) ?: AccountCommissionDetail(
                accountId = acc.id,
                accountName = acc.name,
                reportDate = reportDate,
                totalCommission = 0L,
                currencySymbol = acc.region.currencySymbol,
                videoCount = acc.videoCount,
                status = if (acc.cookieOrToken.isBlank()) "Chưa dán Cookie" else acc.status
            )
        }
        SummaryCommissionReport(
            reportDate = reportDate,
            totalCommission = details.sumOf { it.totalCommission },
            reconciledPayment = 0L,
            receivedPayment = 0L,
            totalAccounts = accounts.size,
            lastUpdatedTime = "",
            accountDetails = details
        )
    }

    /**
     * Fast sliding worker pool (8 concurrent slots, zero chunk barrier, zero artificial sleep)
     * with progressive callback so UI updates smoothly as accounts finish.
     */
    suspend fun getSummaryReport(
        reportDate: String,
        mode: ReportMode,
        marketFilter: ShopeeRegion? = null,
        groupFilter: String? = null,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        includeVideoCount: Boolean = false,
        onProgress: ((done: Int, total: Int, partial: SummaryCommissionReport) -> Unit)? = null
    ): SummaryCommissionReport = withContext(Dispatchers.IO) {
        val accounts = filterAccounts(dbHelper.getAllAccounts(), marketFilter, groupFilter)
        val totalCount = accounts.size

        // Pre-fill map with cached values so partial snapshots stay complete
        val resultsById = ConcurrentHashMap<Long, AccountCommissionDetail>()
        for (acc in accounts) {
            val cached = dbHelper.getDailyReport(acc.id, acc.name, reportDate)
            resultsById[acc.id] = cached?.copy(
                currencySymbol = acc.region.currencySymbol,
                videoCount = acc.videoCount
            ) ?: AccountCommissionDetail(
                accountId = acc.id,
                accountName = acc.name,
                reportDate = reportDate,
                totalCommission = 0L,
                currencySymbol = acc.region.currencySymbol,
                videoCount = acc.videoCount,
                status = if (acc.cookieOrToken.isBlank()) "Chưa dán Cookie" else "Đang tải..."
            )
        }

        val semaphore = Semaphore(8)
        val completed = AtomicInteger(0)

        fun buildSnapshot(): SummaryCommissionReport {
            val ordered = accounts.mapNotNull { resultsById[it.id] }
            val stamp = SimpleDateFormat("HH:mm dd-MM", Locale.getDefault()).format(Date())
            return SummaryCommissionReport(
                reportDate = reportDate,
                totalCommission = ordered.sumOf { it.totalCommission },
                reconciledPayment = ordered.sumOf { it.reconciledPayment },
                receivedPayment = 0L,
                totalAccounts = totalCount,
                lastUpdatedTime = stamp,
                accountDetails = ordered
            )
        }

        coroutineScope {
            accounts.map { account ->
                async {
                    semaphore.withPermit {
                        val detail = fetchSingleAccountInternal(
                            account = account,
                            reportDate = reportDate,
                            mode = mode,
                            phoneSignConfig = phoneSignConfig,
                            includeVideoCount = includeVideoCount
                        )
                        resultsById[account.id] = detail
                        val doneNow = completed.incrementAndGet()
                        if (onProgress != null && (doneNow % 3 == 0 || doneNow == totalCount)) {
                            onProgress(doneNow, totalCount, buildSnapshot())
                        }
                    }
                }
            }.awaitAll()
        }

        refreshAccountsList()
        buildSnapshot()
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

    suspend fun refreshMarketVideoAndClicks(
        reportDate: String,
        marketFilter: ShopeeRegion,
        groupFilter: String? = null,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val accounts = filterAccounts(dbHelper.getAllAccounts(), marketFilter, groupFilter)
        val total = accounts.size
        val semaphore = Semaphore(4)
        val done = AtomicInteger(0)
        val ok = AtomicInteger(0)
        val fail = AtomicInteger(0)

        coroutineScope {
            accounts.map { account ->
                async {
                    semaphore.withPermit {
                        if (account.cookieOrToken.isBlank()) {
                            fail.incrementAndGet()
                        } else {
                            val (video, clicks) = fetchSingleAccountVideoAndClicks(account, reportDate, phoneSignConfig)
                            if (video != null || clicks != null) ok.incrementAndGet() else fail.incrementAndGet()
                        }
                        onProgress?.invoke(done.incrementAndGet(), total)
                    }
                }
            }.awaitAll()
        }
        refreshAccountsList()
        ok.get() to fail.get()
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
