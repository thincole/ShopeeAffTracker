import Foundation

final class ShopeeRepository: @unchecked Sendable {
    private let storage: LocalStorage
    private let apiService: ShopeeApiService

    init(storage: LocalStorage = LocalStorage(), apiService: ShopeeApiService = ShopeeApiService()) {
        self.storage = storage
        self.apiService = apiService
    }

    func getAllAccounts() async -> [ShopeeAccount] {
        return await storage.getAllAccounts()
    }

    func getAccountById(_ accountId: Int64) async -> ShopeeAccount? {
        return await storage.getAccountById(accountId)
    }

    @discardableResult
    func addAccount(_ account: ShopeeAccount) async -> Int64 {
        return await storage.insertAccount(account)
    }

    func addAccountsBatch(_ accounts: [ShopeeAccount]) async -> Int {
        return await storage.insertAccountsBatch(accounts)
    }

    func updateAccount(_ account: ShopeeAccount) async {
        await storage.updateAccount(account)
    }

    func updateAccountCookie(accountId: Int64, newCookie: String) async {
        await storage.updateAccountCookie(accountId: accountId, newCookie: newCookie)
    }

    func deleteAccount(accountId: Int64) async {
        await storage.deleteAccount(accountId: accountId)
    }

    func renameGroup(oldName: String, newName: String) async {
        _ = await storage.renameGroup(oldName: oldName, newName: newName)
    }

    func deleteGroupMoveToDefault(_ groupName: String) async {
        _ = await storage.deleteGroupMoveToDefault(groupName)
    }

    func syncCredentialsFromGoogleSheet(
        sheetUrl: String,
        passwordOverride: String = "",
        onlyExisting: Bool = true,
        targetRegionForNew: ShopeeRegion = .ph,
        targetGroupFilter: String = AccountGroups.allFilter
    ) async -> GoogleSheetSyncResult {
        let parsed = await apiService.fetchGoogleSheetCredentials(
            rawSheetUrl: sheetUrl,
            passwordOverride: passwordOverride
        )
        guard parsed.success else {
            return GoogleSheetSyncResult(
                success: false,
                matchedCount: 0,
                insertedCount: 0,
                skippedCount: 0,
                detectedPassword: "",
                message: parsed.errorMessage
            )
        }

        func stripRegionPrefix(_ raw: String) -> String {
            let up = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            let prefixes = ["PH_", "MY_", "ID_", "VN_", "PH", "MY", "ID", "VN"]
            for prefix in prefixes {
                if up.hasPrefix(prefix) && up.count > prefix.count {
                    let rest = String(up.dropFirst(prefix.count))
                        .trimmingCharacters(in: CharacterSet(charactersIn: "_- "))
                    if rest.count >= 2 { return rest }
                }
            }
            return up
        }

        var byExactCode: [String: SheetCredentialRow] = [:]
        var bySuffix: [String: SheetCredentialRow] = [:]
        var byUsername: [ShopeeRegion: [String: String]] = [:]

        for row in parsed.rows {
            let normCode = row.code.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            if !normCode.isEmpty {
                if byExactCode[normCode] == nil { byExactCode[normCode] = row }
                let suffix = stripRegionPrefix(normCode)
                if suffix.count >= 2 && bySuffix[suffix] == nil {
                    bySuffix[suffix] = row
                }
            }
            for (reg, user) in row.usersByRegion {
                var regMap = byUsername[reg] ?? [:]
                regMap[user.lowercased()] = user
                byUsername[reg] = regMap
            }
        }

        let trimmedGrp = targetGroupFilter.trimmingCharacters(in: .whitespacesAndNewlines)
        let filterBySpecificGroup = !trimmedGrp.isEmpty && trimmedGrp != AccountGroups.allFilter
        let insertGroupName = filterBySpecificGroup ? trimmedGrp : AccountGroups.defaultGroup

        let allExisting = await storage.getAllAccounts()
        let scopedAccounts = filterBySpecificGroup
            ? allExisting.filter { $0.groupName == trimmedGrp }
            : allExisting

        var updates: [(accountId: Int64, username: String, password: String)] = []
        var matchedKeysForNew: Set<String> = []
        var skipped = 0

        for acc in scopedAccounts {
            let normName = acc.name.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            let suffix = stripRegionPrefix(normName)

            let matchedUser = byExactCode[normName]?.usersByRegion[acc.region]
                ?? bySuffix[suffix]?.usersByRegion[acc.region]
                ?? byUsername[acc.region]?[acc.name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()]

            if let user = matchedUser, !user.isEmpty {
                updates.append((accountId: acc.id, username: user, password: parsed.defaultPassword))
                if acc.region == targetRegionForNew {
                    matchedKeysForNew.insert(normName)
                    matchedKeysForNew.insert(suffix)
                    matchedKeysForNew.insert(user.lowercased())
                }
            } else {
                skipped += 1
            }
        }

        let updatedCount = await storage.updateAccountCredentialsBatch(updates)

        var insertedCount = 0
        if !onlyExisting {
            var toInsert: [ShopeeAccount] = []
            for row in parsed.rows {
                guard let user = row.usersByRegion[targetRegionForNew] else { continue }
                let trimmedCode = row.code.trimmingCharacters(in: .whitespacesAndNewlines)
                let code = trimmedCode.isEmpty ? user : trimmedCode
                let normCode = code.uppercased()
                let suffix = stripRegionPrefix(normCode)
                if matchedKeysForNew.contains(normCode)
                    || matchedKeysForNew.contains(suffix)
                    || matchedKeysForNew.contains(user.lowercased()) {
                    continue
                }
                toInsert.append(
                    ShopeeAccount(
                        name: code,
                        cookieOrToken: "",
                        region: targetRegionForNew,
                        groupName: insertGroupName,
                        loginUsername: user,
                        loginPassword: parsed.defaultPassword
                    )
                )
            }
            if !toInsert.isEmpty {
                insertedCount = await storage.insertAccountsBatch(toInsert)
            }
        }

        let scopeLabel = filterBySpecificGroup ? " [\(trimmedGrp)]" : ""
        var parts = ["Đã nạp User/Pass\(scopeLabel) cho \(updatedCount) TK (pass: \(parsed.defaultPassword))"]
        if insertedCount > 0 { parts.append("Thêm mới \(insertedCount) TK") }
        if skipped > 0 && onlyExisting { parts.append("Không khớp \(skipped) TK") }

        return GoogleSheetSyncResult(
            success: true,
            matchedCount: updatedCount,
            insertedCount: insertedCount,
            skippedCount: skipped,
            detectedPassword: parsed.defaultPassword,
            message: parts.joined(separator: " • ")
        )
    }

    func saveDailyReport(accountId: Int64, reportDate: String, commission: Int64, clicks: Int, orders: Int) async {
        await storage.saveDailyReport(
            accountId: accountId,
            reportDate: reportDate,
            commission: commission,
            clicks: clicks,
            orders: orders
        )
    }

    func silentRefreshAccountCookie(
        account: ShopeeAccount,
        phoneSignConfig: PhoneSignConfig
    ) async -> SilentRefreshResult {
        let res = await apiService.silentRefreshCookie(account: account, phoneSignConfig: phoneSignConfig)
        if res.success, let updated = res.updatedCookie, !updated.isEmpty {
            await storage.updateAccountCookie(accountId: account.id, newCookie: updated)
        }
        return res
    }

    private func filterAccounts(
        _ allAccounts: [ShopeeAccount],
        marketFilter: ShopeeRegion?,
        groupFilter: String?
    ) -> [ShopeeAccount] {
        let byMarket: [ShopeeAccount]
        if let filter = marketFilter {
            byMarket = allAccounts.filter { $0.region == filter }
        } else {
            byMarket = allAccounts
        }
        let grp = (groupFilter ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !grp.isEmpty && grp != AccountGroups.allFilter {
            return byMarket.filter { $0.groupName == grp }
        }
        return byMarket
    }

    /// Load cached daily report immediately so UI shows last known numbers
    /// instead of flashing 0 while live refresh runs.
    func getCachedSummaryReport(
        reportDate: String,
        marketFilter: ShopeeRegion? = nil,
        groupFilter: String? = nil
    ) async -> SummaryCommissionReport {
        let allAccounts = await storage.getAllAccounts()
        let accounts = filterAccounts(allAccounts, marketFilter: marketFilter, groupFilter: groupFilter)

        var details: [AccountCommissionDetail] = []
        details.reserveCapacity(accounts.count)
        for acc in accounts {
            if let stored = await storage.getDailyReport(
                accountId: acc.id,
                accountName: acc.name,
                currencySymbol: acc.region.currencySymbol,
                reportDate: reportDate
            ) {
                details.append(AccountCommissionDetail(
                    accountId: stored.accountId,
                    accountName: stored.accountName,
                    reportDate: stored.reportDate,
                    totalCommission: stored.totalCommission,
                    currencySymbol: acc.region.currencySymbol,
                    reconciledPayment: stored.reconciledPayment,
                    clickCount: stored.clickCount,
                    orderCount: stored.orderCount,
                    itemsSoldCount: stored.itemsSoldCount,
                    videoCount: acc.videoCount,
                    status: stored.status,
                    errorMessage: stored.errorMessage
                ))
            } else {
                let hasCookie = !acc.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                details.append(AccountCommissionDetail(
                    accountId: acc.id,
                    accountName: acc.name,
                    reportDate: reportDate,
                    totalCommission: 0,
                    currencySymbol: acc.region.currencySymbol,
                    videoCount: acc.videoCount,
                    status: hasCookie ? acc.status : "Chưa dán Cookie"
                ))
            }
        }

        let totalCommission = details.reduce(Int64(0)) { $0 + $1.totalCommission }
        return SummaryCommissionReport(
            reportDate: reportDate,
            totalCommission: totalCommission,
            reconciledPayment: 0,
            receivedPayment: 0,
            totalAccounts: accounts.count,
            lastUpdatedTime: "",
            isPaymentLoading: false,
            accountDetails: details
        )
    }

    /// Fast sliding worker pool (8 concurrent slots, zero chunk barrier, zero artificial sleep)
    /// with progressive callback so UI updates smoothly as accounts finish.
    func getSummaryReport(
        reportDate: String,
        mode: ReportMode,
        marketFilter: ShopeeRegion? = nil,
        groupFilter: String? = nil,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        includeVideoCount: Bool = false,
        onProgress: (@MainActor (Int, Int, SummaryCommissionReport) -> Void)? = nil
    ) async -> SummaryCommissionReport {
        let allAccounts = await storage.getAllAccounts()
        let accounts = filterAccounts(allAccounts, marketFilter: marketFilter, groupFilter: groupFilter)
        let totalCount = accounts.count

        // Pre-fill map with cached values so partial snapshots stay complete
        var resultsById: [Int64: AccountCommissionDetail] = [:]
        resultsById.reserveCapacity(totalCount)
        for acc in accounts {
            if let cached = await storage.getDailyReport(
                accountId: acc.id,
                accountName: acc.name,
                currencySymbol: acc.region.currencySymbol,
                reportDate: reportDate
            ) {
                resultsById[acc.id] = AccountCommissionDetail(
                    accountId: cached.accountId,
                    accountName: cached.accountName,
                    reportDate: cached.reportDate,
                    totalCommission: cached.totalCommission,
                    currencySymbol: acc.region.currencySymbol,
                    reconciledPayment: cached.reconciledPayment,
                    clickCount: cached.clickCount,
                    orderCount: cached.orderCount,
                    itemsSoldCount: cached.itemsSoldCount,
                    videoCount: acc.videoCount,
                    status: cached.status,
                    errorMessage: cached.errorMessage
                )
            } else {
                let hasCookie = !acc.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                resultsById[acc.id] = AccountCommissionDetail(
                    accountId: acc.id,
                    accountName: acc.name,
                    reportDate: reportDate,
                    totalCommission: 0,
                    currencySymbol: acc.region.currencySymbol,
                    videoCount: acc.videoCount,
                    status: hasCookie ? "Đang tải..." : "Chưa dán Cookie"
                )
            }
        }

        func buildSnapshot(_ results: [Int64: AccountCommissionDetail]) -> SummaryCommissionReport {
            let ordered = accounts.compactMap { results[$0.id] }
            let totalCommission = ordered.reduce(Int64(0)) { $0 + $1.totalCommission }
            let reconciledPayment = ordered.reduce(Int64(0)) { $0 + $1.reconciledPayment }
            return SummaryCommissionReport(
                reportDate: reportDate,
                totalCommission: totalCommission,
                reconciledPayment: reconciledPayment,
                receivedPayment: 0,
                totalAccounts: totalCount,
                lastUpdatedTime: AppFormatters.currentTimestampString(),
                isPaymentLoading: false,
                accountDetails: ordered
            )
        }

        let maxConcurrent = 8
        var nextIndex = 0
        var doneCount = 0

        await withTaskGroup(of: (Int64, AccountCommissionDetail).self) { group in
            let initialCount = min(maxConcurrent, totalCount)
            while nextIndex < initialCount {
                let acc = accounts[nextIndex]
                nextIndex += 1
                group.addTask {
                    let detail = await self.fetchOrFallback(
                        account: acc,
                        reportDate: reportDate,
                        mode: mode,
                        phoneSignConfig: phoneSignConfig,
                        includeVideoCount: includeVideoCount
                    )
                    return (acc.id, detail)
                }
            }

            for await (accId, detail) in group {
                resultsById[accId] = detail
                doneCount += 1

                if !Task.isCancelled && nextIndex < totalCount {
                    let nextAcc = accounts[nextIndex]
                    nextIndex += 1
                    group.addTask {
                        let d = await self.fetchOrFallback(
                            account: nextAcc,
                            reportDate: reportDate,
                            mode: mode,
                            phoneSignConfig: phoneSignConfig,
                            includeVideoCount: includeVideoCount
                        )
                        return (nextAcc.id, d)
                    }
                }

                if !Task.isCancelled, let cb = onProgress, (doneCount % 3 == 0 || doneCount == totalCount) {
                    let snapshot = buildSnapshot(resultsById)
                    await cb(doneCount, totalCount, snapshot)
                }
            }
        }

        return buildSnapshot(resultsById)
    }

    func fetchSingleAccountReport(
        account: ShopeeAccount,
        reportDate: String,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        includeVideoCount: Bool = false
    ) async -> AccountCommissionDetail {
        return await fetchOrFallback(
            account: account,
            reportDate: reportDate,
            mode: .CONVERSION,
            phoneSignConfig: phoneSignConfig,
            includeVideoCount: includeVideoCount
        )
    }

    /// ON-DEMAND ONLY: Fetch Video count + Clicks for one account.
    func fetchSingleAccountVideoAndClicks(
        account: ShopeeAccount,
        reportDate: String,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig()
    ) async -> (Int?, Int?) {
        let trimmed = account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return (nil, nil) }

        let accountId = account.id
        let onCookieUpdated: @Sendable (String) async -> Void = { newCookie in
            await self.storage.updateAccountCookie(accountId: accountId, newCookie: newCookie)
        }

        async let videoTask = apiService.fetchPostedVideoCount(account: account, onCookieUpdated: onCookieUpdated)
        async let clicksTask = apiService.fetchDashboardClicks(
            account: account,
            reportDateStr: reportDate,
            phoneSignConfig: phoneSignConfig,
            onCookieUpdated: onCookieUpdated
        )

        let liveVideo = await videoTask
        let liveClicks = await clicksTask

        if let v = liveVideo {
            await storage.updateAccountVideoCount(accountId: account.id, videoCount: v)
        }
        if let c = liveClicks {
            await storage.updateDailyReportClicks(accountId: account.id, reportDate: reportDate, clicks: c)
        }
        return (liveVideo, liveClicks)
    }

    /// ON-DEMAND ONLY: Fetch Video count + Clicks for active market/group (4-worker sliding pool).
    func refreshMarketVideoAndClicks(
        reportDate: String,
        marketFilter: ShopeeRegion,
        groupFilter: String? = nil,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        onProgress: (@MainActor (Int, Int) -> Void)? = nil
    ) async -> (Int, Int) {
        let allAccounts = await storage.getAllAccounts()
        let accounts = filterAccounts(allAccounts, marketFilter: marketFilter, groupFilter: groupFilter)
        let total = accounts.count
        var ok = 0
        var fail = 0
        var done = 0
        var nextIndex = 0
        let maxConcurrent = 4

        await withTaskGroup(of: Bool.self) { group in
            let initialCount = min(maxConcurrent, total)
            while nextIndex < initialCount {
                let acc = accounts[nextIndex]
                nextIndex += 1
                group.addTask {
                    if acc.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        return false
                    }
                    let (v, c) = await self.fetchSingleAccountVideoAndClicks(
                        account: acc,
                        reportDate: reportDate,
                        phoneSignConfig: phoneSignConfig
                    )
                    return v != nil || c != nil
                }
            }

            for await succeeded in group {
                if succeeded { ok += 1 } else { fail += 1 }
                done += 1

                if nextIndex < total {
                    let nextAcc = accounts[nextIndex]
                    nextIndex += 1
                    group.addTask {
                        if nextAcc.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            return false
                        }
                        let (v, c) = await self.fetchSingleAccountVideoAndClicks(
                            account: nextAcc,
                            reportDate: reportDate,
                            phoneSignConfig: phoneSignConfig
                        )
                        return v != nil || c != nil
                    }
                }

                if let cb = onProgress {
                    await cb(done, total)
                }
            }
        }
        return (ok, fail)
    }

    private func fetchOrFallback(
        account: ShopeeAccount,
        reportDate: String,
        mode: ReportMode,
        phoneSignConfig: PhoneSignConfig,
        includeVideoCount: Bool
    ) async -> AccountCommissionDetail {
        let hasCookie = !account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty

        if hasCookie {
            let accountId = account.id
            let onCookieUpdated: @Sendable (String) async -> Void = { newCookie in
                await self.storage.updateAccountCookie(accountId: accountId, newCookie: newCookie)
            }

            let apiReport = await apiService.fetchAccountCommission(
                account: account,
                reportDate: reportDate,
                mode: mode,
                phoneSignConfig: phoneSignConfig,
                onCookieUpdated: onCookieUpdated
            )

            var resolvedVideoCount = account.videoCount
            if includeVideoCount && apiReport.status == "Thành công" {
                if let liveVideo = await apiService.fetchPostedVideoCount(account: account, onCookieUpdated: onCookieUpdated) {
                    await storage.updateAccountVideoCount(accountId: account.id, videoCount: liveVideo)
                    resolvedVideoCount = liveVideo
                }
            }

            if apiReport.status == "Thành công" {
                let prevStored = await storage.getDailyReport(
                    accountId: account.id,
                    accountName: account.name,
                    currencySymbol: account.region.currencySymbol,
                    reportDate: reportDate
                )
                let resolvedClicks = apiReport.clickCount > 0 ? apiReport.clickCount : (prevStored?.clickCount ?? 0)
                await storage.saveDailyReport(
                    accountId: account.id,
                    reportDate: reportDate,
                    commission: apiReport.totalCommission,
                    clicks: resolvedClicks,
                    orders: apiReport.orderCount,
                    itemsSold: apiReport.itemsSoldCount
                )
                return AccountCommissionDetail(
                    accountId: apiReport.accountId,
                    accountName: apiReport.accountName,
                    reportDate: apiReport.reportDate,
                    totalCommission: apiReport.totalCommission,
                    currencySymbol: apiReport.currencySymbol,
                    reconciledPayment: apiReport.reconciledPayment,
                    clickCount: resolvedClicks,
                    orderCount: apiReport.orderCount,
                    itemsSoldCount: apiReport.itemsSoldCount,
                    videoCount: resolvedVideoCount,
                    status: apiReport.status,
                    errorMessage: apiReport.errorMessage
                )
            }

            if let stored = await storage.getDailyReport(
                accountId: account.id,
                accountName: account.name,
                currencySymbol: account.region.currencySymbol,
                reportDate: reportDate
            ) {
                return AccountCommissionDetail(
                    accountId: stored.accountId,
                    accountName: stored.accountName,
                    reportDate: stored.reportDate,
                    totalCommission: stored.totalCommission,
                    currencySymbol: stored.currencySymbol,
                    reconciledPayment: stored.reconciledPayment,
                    clickCount: stored.clickCount,
                    orderCount: stored.orderCount,
                    itemsSoldCount: stored.itemsSoldCount,
                    videoCount: resolvedVideoCount,
                    status: apiReport.status,
                    errorMessage: apiReport.errorMessage
                )
            }

            return AccountCommissionDetail(
                accountId: apiReport.accountId,
                accountName: apiReport.accountName,
                reportDate: apiReport.reportDate,
                totalCommission: 0,
                currencySymbol: apiReport.currencySymbol,
                videoCount: resolvedVideoCount,
                status: apiReport.status,
                errorMessage: apiReport.errorMessage
            )
        }

        if let stored = await storage.getDailyReport(
            accountId: account.id,
            accountName: account.name,
            currencySymbol: account.region.currencySymbol,
            reportDate: reportDate
        ) {
            return AccountCommissionDetail(
                accountId: stored.accountId,
                accountName: stored.accountName,
                reportDate: stored.reportDate,
                totalCommission: stored.totalCommission,
                currencySymbol: stored.currencySymbol,
                reconciledPayment: stored.reconciledPayment,
                clickCount: stored.clickCount,
                orderCount: stored.orderCount,
                itemsSoldCount: stored.itemsSoldCount,
                videoCount: account.videoCount,
                status: "Chưa dán Cookie",
                errorMessage: stored.errorMessage
            )
        }

        return AccountCommissionDetail(
            accountId: account.id,
            accountName: account.name,
            reportDate: reportDate,
            totalCommission: 0,
            currencySymbol: account.region.currencySymbol,
            videoCount: account.videoCount,
            status: "Chưa dán Cookie"
        )
    }
}
