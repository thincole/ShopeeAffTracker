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

    func getSummaryReport(
        reportDate: String,
        mode: ReportMode,
        marketFilter: ShopeeRegion? = nil
    ) async -> SummaryCommissionReport {
        let allAccounts = await storage.getAllAccounts()
        let accounts: [ShopeeAccount]
        if let filter = marketFilter {
            accounts = allAccounts.filter { $0.region == filter }
        } else {
            accounts = allAccounts
        }

        var allDetails: [AccountCommissionDetail] = []
        let chunkSize = 10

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
                            includeVideoCount: true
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

    func fetchSingleAccountReport(account: ShopeeAccount, reportDate: String) async -> AccountCommissionDetail {
        return await fetchOrFallback(
            account: account,
            reportDate: reportDate,
            mode: .CONVERSION,
            includeVideoCount: false
        )
    }

    private func fetchOrFallback(
        account: ShopeeAccount,
        reportDate: String,
        mode: ReportMode,
        includeVideoCount: Bool
    ) async -> AccountCommissionDetail {
        let hasCookie = !account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty

        if hasCookie {
            async let apiReportTask = apiService.fetchAccountCommission(account: account, reportDate: reportDate, mode: mode)
            async let videoCountTask: Int? = includeVideoCount ? apiService.fetchPostedVideoCount(account: account) : nil

            let apiReport = await apiReportTask
            let liveVideoCount = await videoCountTask
            if let liveVideoCount = liveVideoCount {
                await storage.updateAccountVideoCount(accountId: account.id, videoCount: liveVideoCount)
            }
            let resolvedVideoCount = liveVideoCount ?? account.videoCount

            if apiReport.status == "Thành công" {
                await storage.saveDailyReport(
                    accountId: account.id,
                    reportDate: reportDate,
                    commission: apiReport.totalCommission,
                    clicks: apiReport.clickCount,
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
                    clickCount: apiReport.clickCount,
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
                    status: stored.status,
                    errorMessage: stored.errorMessage
                )
            }

            return AccountCommissionDetail(
                accountId: account.id,
                accountName: account.name,
                reportDate: reportDate,
                totalCommission: 0,
                currencySymbol: account.region.currencySymbol,
                reconciledPayment: 0,
                clickCount: 0,
                orderCount: 0,
                videoCount: resolvedVideoCount,
                status: "Die Cookie"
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
                status: stored.status,
                errorMessage: stored.errorMessage
            )
        }

        return AccountCommissionDetail(
            accountId: account.id,
            accountName: account.name,
            reportDate: reportDate,
            totalCommission: 0,
            currencySymbol: account.region.currencySymbol,
            reconciledPayment: 0,
            clickCount: 0,
            orderCount: 0,
            videoCount: account.videoCount,
            status: "Chưa dán Cookie"
        )
    }
}
