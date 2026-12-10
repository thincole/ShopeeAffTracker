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

    /// Default sync: COMMISSION ONLY (includeVideoCount = false) to protect cookies.
    func getSummaryReport(
        reportDate: String,
        mode: ReportMode,
        marketFilter: ShopeeRegion? = nil,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        includeVideoCount: Bool = false
    ) async -> SummaryCommissionReport {
        let allAccounts = await storage.getAllAccounts()
        let accounts: [ShopeeAccount]
        if let filter = marketFilter {
            accounts = allAccounts.filter { $0.region == filter }
        } else {
            accounts = allAccounts
        }

        var allDetails: [AccountCommissionDetail] = []
        let chunkSize = 3

        var startIndex = 0
        while startIndex < accounts.count {
            let endIndex = min(startIndex + chunkSize, accounts.count)
            let chunk = Array(accounts[startIndex..<endIndex])

            let chunkResults = await withTaskGroup(of: (Int, AccountCommissionDetail).self) { group -> [AccountCommissionDetail] in
                for (offset, account) in chunk.enumerated() {
                    group.addTask {
                        let detail = await self.fetchOrFallback(
                            account: account,
                            reportDate: reportDate,
                            mode: mode,
                            phoneSignConfig: phoneSignConfig,
                            includeVideoCount: includeVideoCount
                        )
                        return (offset, detail)
                    }
                }

                var ordered = [(Int, AccountCommissionDetail)]()
                for await pair in group {
                    ordered.append(pair)
                }
                return ordered.sorted { $0.0 < $1.0 }.map { $0.1 }
            }

            allDetails.append(contentsOf: chunkResults)
            startIndex = endIndex
            if startIndex < accounts.count {
                try? await Task.sleep(nanoseconds: 350_000_000)
            }
        }

        let totalCommission = allDetails.reduce(Int64(0)) { $0 + $1.totalCommission }
        let reconciledPayment = allDetails.reduce(Int64(0)) { $0 + $1.reconciledPayment }
        let lastUpdated = AppFormatters.currentTimestampString()

        return SummaryCommissionReport(
            reportDate: reportDate,
            totalCommission: totalCommission,
            reconciledPayment: reconciledPayment,
            receivedPayment: 0,
            totalAccounts: accounts.count,
            lastUpdatedTime: lastUpdated,
            isPaymentLoading: false,
            accountDetails: allDetails
        )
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

    /// ON-DEMAND ONLY: Fetch Video count + Clicks for active market.
    func refreshMarketVideoAndClicks(
        reportDate: String,
        marketFilter: ShopeeRegion,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        onProgress: (@MainActor (Int, Int) -> Void)? = nil
    ) async -> (Int, Int) {
        let allAccounts = await storage.getAllAccounts()
        let accounts = allAccounts.filter { $0.region == marketFilter }
        var ok = 0
        var fail = 0
        for (idx, account) in accounts.enumerated() {
            if let cb = onProgress {
                await cb(idx, accounts.count)
            }
            if account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                fail += 1
                continue
            }
            let (v, c) = await fetchSingleAccountVideoAndClicks(
                account: account,
                reportDate: reportDate,
                phoneSignConfig: phoneSignConfig
            )
            if v != nil || c != nil { ok += 1 } else { fail += 1 }
            if idx < accounts.count - 1 {
                try? await Task.sleep(nanoseconds: 350_000_000)
            }
        }
        if let cb = onProgress {
            await cb(accounts.count, accounts.count)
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
