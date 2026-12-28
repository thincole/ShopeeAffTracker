import Foundation
import SwiftUI

private struct BackupFinancePayload: Codable, Sendable {
    var sharePercent: Double?
    var phRateVnd: Double?
    var idRateVnd: Double?
    var myRateVnd: Double?
    var thRateVnd: Double?
}

private struct BackupPhoneSignPayload: Codable, Sendable {
    var enabled: Bool?
    var baseUrl: String?
    var apiKey: String?
}

private struct BackupSheetPayload: Codable, Sendable {
    var sheetUrl: String?
    var defaultPassword: String?
    var onlyExisting: Bool?
    var codeCol: String?
    var vnCol: String?
    var phCol: String?
    var idCol: String?
    var myCol: String?
    var thCol: String?
}

private struct BackupAccountPayload: Codable, Sendable {
    var name: String?
    var cookieOrToken: String?
    var region: String?
    var groupName: String?
    var loginUsername: String?
    var loginPassword: String?
    var status: String?
    var videoCount: Int?
}

private struct BackupReportPayload: Codable, Sendable {
    var accountName: String?
    var region: String?
    var groupName: String?
    var reportDate: String?
    var totalCommission: Int64?
    var clickCount: Int?
    var orderCount: Int?
    var itemsSold: Int?
}

private struct FullBackupPayload: Codable, Sendable {
    var version: Int?
    var exportedAt: String?
    var savedGroups: [String]?
    var financeSettings: BackupFinancePayload?
    var phoneSignConfig: BackupPhoneSignPayload?
    var sheetConfigs: [String: BackupSheetPayload]?
    var accounts: [BackupAccountPayload]?
    var dailyReports: [BackupReportPayload]?
}

@MainActor
final class MainViewModel: ObservableObject {
    @Published var isAppActivated: Bool
    @Published var isAmountVisible: Bool = true
    @Published var selectedReportDate: String = AppFormatters.yesterdayDateString()
    @Published var reportMode: ReportMode = .CONVERSION
    @Published var selectedMarketFilter: ShopeeRegion = .vn
    @Published var selectedGroupFilter: String = AccountGroups.allFilter
    @Published var availableGroups: [String] = GroupPrefs.load()
    @Published var onlyDeadFilter: Bool = false
    @Published var searchQuery: String = ""
    @Published var sortOrder: AccountSortOrder = .default
    @Published var isSelectionMode: Bool = false
    @Published var selectedAccountIds: Set<Int64> = []
    @Published var summaryReport: SummaryCommissionReport? = nil
    @Published var accounts: [ShopeeAccount] = []
    @Published var filteredAccounts: [ShopeeAccount] = []
    @Published var isLoading: Bool = false
    @Published var isFetchingVideoClicks: Bool = false
    @Published var isBatchRefreshingDeadCookies: Bool = false
    @Published var batchSilentProgressText: String = ""
    @Published var batchCookieQueue: [ShopeeAccount] = []
    @Published var batchCookieIndex: Int = 0
    @Published var batchCookieSuccessCount: Int = 0
    @Published var batchCookieSkippedCount: Int = 0
    @Published var batchCookieNotice: String? = nil
    @Published var busyAccountId: Int64? = nil
    @Published var statusBanner: String? = nil

    @Published var phoneSignConfig: PhoneSignConfig = PhoneSignPrefs.load()
    @Published var phoneSignTestStatus: String = ""
    @Published var financeSettings: FinanceSettingsConfig = FinanceSettingsPrefs.load()
    @Published var isFetchingRates: Bool = false
    @Published var rateFetchStatus: String = ""
    @Published var googleSheetConfig: GoogleSheetSyncConfig = GoogleSheetPrefs.load()
    @Published var isSyncingSheet: Bool = false
    @Published var sheetSyncStatus: String = ""

    @Published var showAddAccountSheet: Bool = false
    @Published var showImportTxtSheet: Bool = false
    @Published var showShopeeLoginSheet: Bool = false
    @Published var loginRegion: ShopeeRegion = .vn
    @Published var loginTargetAccount: ShopeeAccount? = nil
    @Published var editingAccount: ShopeeAccount? = nil
    @Published var showDatePickerSheet: Bool = false

    @Published var selectedAccountForHistory: ShopeeAccount? = nil
    @Published var selectedHistoryMonthIndex: Int = 0
    @Published var historyMonthLabels: [String] = []
    @Published var historyStats: AccountMonthlyStats? = nil
    @Published var isHistoryLoading: Bool = false

    @Published var pendingImportRegion: ShopeeRegion = .vn
    @Published var pendingImportGroup: String = AccountGroups.defaultGroup
    @Published var isShowingFileImporter: Bool = false
    @Published var isShowingFileExporter: Bool = false
    @Published var exportDocument: ShopeeAccountsTextDocument = ShopeeAccountsTextDocument()
    @Published var isShowingBackupImporter: Bool = false
    @Published var isShowingBackupExporter: Bool = false
    @Published var backupDocument: ShopeeBackupJsonDocument = ShopeeBackupJsonDocument()
    @Published var isBackupBusy: Bool = false
    @Published var backupStatusMessage: String = ""

    @Published var toastMessage: String? = nil

    private let repository: ShopeeRepository
    private let apiService: ShopeeApiService
    private var toastTask: Task<Void, Never>? = nil
    private var refreshTask: Task<Void, Never>? = nil
    private var batchCookieTask: Task<Void, Never>? = nil
    private var batchDeadSnapshot: [ShopeeAccount] = []
    private var batchSilentRevivedIds: Set<Int64> = []
    private var syncedScopesInSession: Set<String> = []
    private var sessionDetailsCache: [String: AccountCommissionDetail] = [:]
    private var sessionUpdatedTimeByScope: [String: String] = [:]

    private func scopeSessionKey(date: String, market: ShopeeRegion, group: String) -> String {
        return "\(date)|\(market.code)|\(group)"
    }

    private func isScopeSyncedInSession(date: String, market: ShopeeRegion, group: String) -> Bool {
        return syncedScopesInSession.contains(scopeSessionKey(date: date, market: market, group: AccountGroups.allFilter))
            || syncedScopesInSession.contains(scopeSessionKey(date: date, market: market, group: group))
    }

    private func buildSessionSummary(
        cached: SummaryCommissionReport,
        accountsInScope: [ShopeeAccount],
        date: String,
        market: ShopeeRegion,
        group: String
    ) -> SummaryCommissionReport {
        var cachedById: [Int64: AccountCommissionDetail] = [:]
        cachedById.reserveCapacity(cached.accountDetails.count)
        for d in cached.accountDetails { cachedById[d.accountId] = d }

        var details: [AccountCommissionDetail] = []
        details.reserveCapacity(accountsInScope.count)
        for acc in accountsInScope {
            if let mem = sessionDetailsCache["\(date)|\(acc.id)"] {
                details.append(AccountCommissionDetail(
                    accountId: mem.accountId,
                    accountName: acc.name,
                    reportDate: mem.reportDate,
                    totalCommission: mem.totalCommission,
                    currencySymbol: acc.region.currencySymbol,
                    reconciledPayment: mem.reconciledPayment,
                    clickCount: mem.clickCount,
                    orderCount: mem.orderCount,
                    itemsSoldCount: mem.itemsSoldCount,
                    videoCount: acc.videoCount ?? mem.videoCount,
                    status: mem.status,
                    errorMessage: mem.errorMessage
                ))
            } else if let c = cachedById[acc.id] {
                details.append(c)
            } else {
                let hasCookie = !acc.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                details.append(AccountCommissionDetail(
                    accountId: acc.id,
                    accountName: acc.name,
                    reportDate: date,
                    totalCommission: 0,
                    currencySymbol: acc.region.currencySymbol,
                    videoCount: acc.videoCount,
                    status: hasCookie ? acc.status : "Chưa dán Cookie"
                ))
            }
        }

        let scopeKey = scopeSessionKey(date: date, market: market, group: group)
        let allKey = scopeSessionKey(date: date, market: market, group: AccountGroups.allFilter)
        let lastTime = sessionUpdatedTimeByScope[scopeKey]
            ?? sessionUpdatedTimeByScope[allKey]
            ?? cached.lastUpdatedTime
        let totalCommission = details.reduce(Int64(0)) { $0 + $1.totalCommission }

        return SummaryCommissionReport(
            reportDate: date,
            totalCommission: totalCommission,
            reconciledPayment: 0,
            receivedPayment: 0,
            totalAccounts: accountsInScope.count,
            lastUpdatedTime: lastTime,
            isPaymentLoading: false,
            accountDetails: details
        )
    }

    init() {
        self.apiService = ShopeeApiService()
        self.repository = ShopeeRepository(storage: LocalStorage(), apiService: self.apiService)
        self.isAppActivated = ActivationManager.isAppActivated()

        Task {
            await loadAccounts()
            if isAppActivated {
                await refreshDataAsync()
            }
        }
    }

    func onActivationCompleted() {
        isAppActivated = true
        showToast("Kích hoạt bản quyền thành công!")
        refreshData()
    }

    func toggleAmountVisibility() {
        isAmountVisible.toggle()
    }

    func toggleOnlyDeadFilter() {
        onlyDeadFilter.toggle()
    }

    func dismissStatusBanner() {
        statusBanner = nil
    }

    func setMarketFilter(_ region: ShopeeRegion) {
        selectedMarketFilter = region
        onlyDeadFilter = false
        selectedAccountIds = []
        recomputeFilteredAccounts()
        refreshData(force: false)
    }

    func setGroupFilter(_ group: String) {
        selectedGroupFilter = group
        onlyDeadFilter = false
        selectedAccountIds = []
        googleSheetConfig = GoogleSheetPrefs.load(groupKey: group)
        recomputeFilteredAccounts()
        refreshData(force: false)
    }

    func toggleSelectionMode() {
        isSelectionMode.toggle()
        selectedAccountIds = []
    }

    func toggleSelectAccount(_ accountId: Int64) {
        if selectedAccountIds.contains(accountId) {
            selectedAccountIds.remove(accountId)
        } else {
            selectedAccountIds.insert(accountId)
        }
    }

    func selectAllDisplayed() {
        selectedAccountIds = Set(displayedAccounts.map { $0.id })
    }

    func clearSelection() {
        selectedAccountIds = []
    }

    func moveSelectedAccountsToGroup(_ targetGroup: String) {
        let ids = selectedAccountIds
        let cleanGrp = targetGroup.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? AccountGroups.defaultGroup
            : targetGroup.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !ids.isEmpty else { return }

        var saved = GroupPrefs.load()
        if !saved.contains(cleanGrp) {
            saved.append(cleanGrp)
            GroupPrefs.save(saved)
        }

        Task {
            let moved = await repository.moveAccountsToGroup(ids, targetGroup: cleanGrp)
            isSelectionMode = false
            selectedAccountIds = []
            await loadAccounts()
            statusBanner = "Đã chuyển \(moved) TK sang nhóm \"\(cleanGrp)\""
            showToast("Đã chuyển \(moved) TK sang nhóm \"\(cleanGrp)\"")
            await refreshDataAsync(force: false)
        }
    }

    func deleteSelectedAccounts() {
        let ids = selectedAccountIds
        guard !ids.isEmpty else { return }
        Task {
            let deleted = await repository.deleteAccountsBatch(ids)
            isSelectionMode = false
            selectedAccountIds = []
            await loadAccounts()
            statusBanner = "Đã xóa \(deleted) tài khoản"
            showToast("Đã xóa \(deleted) tài khoản")
            await refreshDataAsync(force: false)
        }
    }

    var activeGroupForNewAccount: String {
        selectedGroupFilter == AccountGroups.allFilter
            ? (availableGroups.first ?? AccountGroups.defaultGroup)
            : selectedGroupFilter
    }

    var marketAccountsCount: Int {
        accounts.filter { $0.region == selectedMarketFilter }.count
    }

    func marketAccountCount(forGroup group: String) -> Int {
        accounts.filter { $0.region == selectedMarketFilter && $0.groupName == group }.count
    }

    func loadSheetConfigForGroup(_ groupKey: String) -> GoogleSheetSyncConfig {
        return GoogleSheetPrefs.load(groupKey: groupKey)
    }

    @discardableResult
    func createGroup(_ rawName: String) -> Bool {
        let trimmed = rawName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
              trimmed != AccountGroups.allFilter,
              trimmed.lowercased() != "tất cả" else {
            return false
        }
        if let existing = availableGroups.first(where: { $0.lowercased() == trimmed.lowercased() }) {
            setGroupFilter(existing)
            return true
        }
        var updated = availableGroups
        updated.append(trimmed)
        GroupPrefs.save(updated)
        availableGroups = updated
        selectedGroupFilter = trimmed
        onlyDeadFilter = false
        googleSheetConfig = GoogleSheetPrefs.load(groupKey: trimmed)
        recomputeFilteredAccounts()
        statusBanner = "Đã tạo nhóm \"\(trimmed)\""
        refreshData()
        return true
    }

    @discardableResult
    func renameGroup(oldName: String, to rawNewName: String) -> Bool {
        let oldTrim = oldName.trimmingCharacters(in: .whitespacesAndNewlines)
        let newTrim = rawNewName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !oldTrim.isEmpty, !newTrim.isEmpty, oldTrim != newTrim,
              newTrim != AccountGroups.allFilter, newTrim.lowercased() != "tất cả" else {
            return false
        }
        let oldSheetCfg = GoogleSheetPrefs.load(groupKey: oldTrim)
        GoogleSheetPrefs.save(oldSheetCfg, groupKey: newTrim)
        let mapped = availableGroups.map { $0 == oldTrim ? newTrim : $0 }
        GroupPrefs.save(mapped)
        let wasSelected = (selectedGroupFilter == oldTrim)
        if wasSelected { selectedGroupFilter = newTrim }
        Task {
            await repository.renameGroup(oldName: oldTrim, newName: newTrim)
            await loadAccounts()
            statusBanner = "Đã đổi tên nhóm \"\(oldTrim)\" → \"\(newTrim)\""
            if wasSelected { await refreshDataAsync() }
        }
        return true
    }

    func deleteGroup(_ groupName: String) {
        let trimmed = groupName.trimmingCharacters(in: .whitespacesAndNewlines)
        let remaining = availableGroups.filter { $0 != trimmed }
        guard !trimmed.isEmpty, let fallback = remaining.first else { return }
        GroupPrefs.save(remaining)
        let wasSelected = (selectedGroupFilter == trimmed)
        if wasSelected { selectedGroupFilter = AccountGroups.allFilter }
        Task {
            await repository.deleteGroupMoveToTarget(trimmed, fallbackGroup: fallback)
            await loadAccounts()
            statusBanner = "Đã xóa nhóm \"\(trimmed)\" (chuyển TK về \"\(fallback)\")"
            if wasSelected { await refreshDataAsync() }
        }
    }

    private func recomputeFilteredAccounts() {
        filteredAccounts = accounts.filter { acc in
            acc.region == selectedMarketFilter &&
            (selectedGroupFilter == AccountGroups.allFilter || acc.groupName == selectedGroupFilter)
        }
    }

    func setSelectedDate(_ date: String) {
        selectedReportDate = date
        showDatePickerSheet = false
        refreshData(force: false)
    }

    var canShiftDateForward: Bool {
        let cal = AppFormatters.vnCalendar
        let anchor = parsedAnchorDate(from: selectedReportDate)
        let anchorStart = cal.startOfDay(for: anchor)
        let todayStart = cal.startOfDay(for: Date())
        return anchorStart < todayStart
    }

    func shiftSelectedDate(byDays delta: Int) {
        let cal = AppFormatters.vnCalendar
        let anchor = parsedAnchorDate(from: selectedReportDate)
        guard let target = cal.date(byAdding: .day, value: delta, to: anchor) else { return }

        let targetStart = cal.startOfDay(for: target)
        let todayStart = cal.startOfDay(for: Date())
        if delta > 0 && targetStart > todayStart {
            return
        }

        let formatted = AppFormatters.makeDateFormatter("dd-MM-yyyy").string(from: targetStart)
        selectedReportDate = formatted
        refreshData(force: false)
    }

    private func parsedAnchorDate(from dateStr: String) -> Date {
        let formatter = AppFormatters.makeDateFormatter("dd-MM-yyyy")
        if dateStr.contains("~") {
            let parts = dateStr.components(separatedBy: "~")
            let tail = parts.count >= 2 ? parts[1].trimmingCharacters(in: .whitespacesAndNewlines) : dateStr
            if let d = formatter.date(from: tail) { return d }
        }
        if let d = formatter.date(from: dateStr.trimmingCharacters(in: .whitespacesAndNewlines)) {
            return d
        }
        return Date()
    }

    // MARK: - PhoneSign Config

    func savePhoneSignConfig(_ config: PhoneSignConfig) {
        PhoneSignPrefs.save(config)
        phoneSignConfig = config
        phoneSignTestStatus = ""
        showToast(config.enabled ? "Đã bật PhoneSign" : "Đã tắt PhoneSign")
    }

    func testPhoneSignConnection(_ config: PhoneSignConfig) {
        Task {
            phoneSignTestStatus = "Đang kiểm tra kết nối..."
            let (_, msg) = await apiService.testPhoneSign(config: config)
            phoneSignTestStatus = msg
        }
    }

    func saveFinanceSettings(_ config: FinanceSettingsConfig) {
        FinanceSettingsPrefs.save(config)
        financeSettings = config
        showToast("Đã lưu cài đặt: Thực nhận \(config.formattedSharePercent) • 1₱=\(config.formattedRate(.ph))đ")
    }

    func fetchLiveExchangeRates() {
        guard !isFetchingRates else { return }
        isFetchingRates = true
        rateFetchStatus = "Đang lấy tỷ giá hôm nay..."
        Task {
            let res = await repository.fetchLiveExchangeRates()
            if res.success {
                let updated = FinanceSettingsConfig(
                    sharePercent: financeSettings.sharePercent,
                    phRateVnd: res.phRateVnd,
                    idRateVnd: res.idRateVnd,
                    myRateVnd: res.myRateVnd,
                    thRateVnd: res.thRateVnd
                )
                FinanceSettingsPrefs.save(updated)
                financeSettings = updated
                rateFetchStatus = res.message
                showToast(res.message)
            } else {
                rateFetchStatus = res.message
                showToast(res.message)
            }
            isFetchingRates = false
        }
    }

    // MARK: - Google Sheet User/Pass Sync

    func syncCredentialsFromGoogleSheet(
        config: GoogleSheetSyncConfig,
        targetRegionForNew: ShopeeRegion,
        targetGroupFilter: String,
        onComplete: @escaping (Bool, String) -> Void
    ) {
        guard !isSyncingSheet else { return }
        GoogleSheetPrefs.save(config, groupKey: targetGroupFilter)
        googleSheetConfig = config
        isSyncingSheet = true
        sheetSyncStatus = "Đang tải Google Sheet..."

        Task {
            let result = await repository.syncCredentialsFromGoogleSheet(
                config: config,
                targetRegionForNew: targetRegionForNew,
                targetGroupFilter: targetGroupFilter
            )
            await loadAccounts()
            isSyncingSheet = false
            sheetSyncStatus = result.message
            if result.success {
                statusBanner = result.message
                showToast(result.message)
            }
            onComplete(result.success, result.message)
        }
    }

    // MARK: - Commission Sync (Default: COMMISSION ONLY)

    func refreshData(force: Bool = true) {
        refreshTask?.cancel()
        refreshTask = Task {
            await refreshDataAsync(force: force)
        }
    }

    private func loadAccounts() async {
        let all = await repository.getAllAccounts()
        accounts = all
        var merged = GroupPrefs.load()
        var seen = Set(merged)
        for acc in all {
            let g = acc.groupName.trimmingCharacters(in: .whitespacesAndNewlines)
            if !g.isEmpty && g != AccountGroups.allFilter && !seen.contains(g) {
                seen.insert(g)
                merged.append(g)
            }
        }
        availableGroups = merged
        if selectedGroupFilter != AccountGroups.allFilter && !seen.contains(selectedGroupFilter) {
            selectedGroupFilter = AccountGroups.allFilter
        }
        recomputeFilteredAccounts()
    }

    func refreshDataAsync(force: Bool = true) async {
        let targetDate = selectedReportDate
        let targetMode = reportMode
        let targetMarket = selectedMarketFilter
        let targetGroup = selectedGroupFilter
        let signCfg = phoneSignConfig
        let scopeLabel = targetGroup == AccountGroups.allFilter ? targetMarket.code : "\(targetMarket.code) • \(targetGroup)"

        // Skip network re-scan when switching markets/groups/dates already synced in this session
        if !force && isScopeSyncedInSession(date: targetDate, market: targetMarket, group: targetGroup) {
            await loadAccounts()
            let cached = await repository.getCachedSummaryReport(
                reportDate: targetDate,
                marketFilter: targetMarket,
                groupFilter: targetGroup
            )
            guard !Task.isCancelled,
                  selectedReportDate == targetDate,
                  selectedMarketFilter == targetMarket,
                  selectedGroupFilter == targetGroup else {
                return
            }
            summaryReport = buildSessionSummary(
                cached: cached,
                accountsInScope: filteredAccounts,
                date: targetDate,
                market: targetMarket,
                group: targetGroup
            )
            isLoading = false
            statusBanner = nil
            return
        }

        isLoading = true
        await loadAccounts()
        let cached = await repository.getCachedSummaryReport(
            reportDate: targetDate,
            marketFilter: targetMarket,
            groupFilter: targetGroup
        )
        guard !Task.isCancelled,
              selectedReportDate == targetDate,
              selectedMarketFilter == targetMarket,
              selectedGroupFilter == targetGroup else {
            return
        }
        summaryReport = buildSessionSummary(
            cached: cached,
            accountsInScope: filteredAccounts,
            date: targetDate,
            market: targetMarket,
            group: targetGroup
        )
        statusBanner = "Hoa hồng \(scopeLabel): 0/\(cached.totalAccounts)..."

        let report = await repository.getSummaryReport(
            reportDate: targetDate,
            mode: targetMode,
            marketFilter: targetMarket,
            groupFilter: targetGroup,
            phoneSignConfig: signCfg,
            includeVideoCount: false,
            onProgress: { [weak self] done, total, partial in
                guard let self = self,
                      self.selectedReportDate == targetDate,
                      self.selectedMarketFilter == targetMarket,
                      self.selectedGroupFilter == targetGroup else { return }
                self.summaryReport = partial
                self.statusBanner = "Hoa hồng \(scopeLabel): \(done)/\(total)..."
            }
        )
        guard !Task.isCancelled,
              selectedReportDate == targetDate,
              selectedMarketFilter == targetMarket,
              selectedGroupFilter == targetGroup else {
            return
        }
        for d in report.accountDetails {
            sessionDetailsCache["\(targetDate)|\(d.accountId)"] = d
        }
        let sKey = scopeSessionKey(date: targetDate, market: targetMarket, group: targetGroup)
        syncedScopesInSession.insert(sKey)
        if !report.lastUpdatedTime.isEmpty {
            sessionUpdatedTimeByScope[sKey] = report.lastUpdatedTime
        }

        await loadAccounts()
        summaryReport = report
        isLoading = false

        let okCnt = report.accountDetails.filter { $0.status == "Thành công" }.count
        let dieCnt = report.accountDetails.filter { $0.status == "Die Cookie" }.count
        let rateCnt = report.accountDetails.filter { $0.status.contains("418") }.count
        var parts = ["\(okCnt) OK"]
        if dieCnt > 0 { parts.append("\(dieCnt) Die Cookie") }
        if rateCnt > 0 { parts.append("\(rateCnt) dính 418") }
        statusBanner = "Hoa hồng \(scopeLabel): \(parts.joined(separator: " • "))"
    }

    // MARK: - ON-DEMAND ONLY: Video & Click

    func refreshMarketVideoAndClicks() {
        guard !isLoading && !isFetchingVideoClicks else { return }
        Task {
            let targetDate = selectedReportDate
            let targetMarket = selectedMarketFilter
            let targetGroup = selectedGroupFilter
            let signCfg = phoneSignConfig
            let scopeLabel = targetGroup == AccountGroups.allFilter ? targetMarket.code : "\(targetMarket.code) • \(targetGroup)"

            isFetchingVideoClicks = true
            statusBanner = "Đang lấy Video & Click (\(scopeLabel))..."

            let (ok, fail) = await repository.refreshMarketVideoAndClicks(
                reportDate: targetDate,
                marketFilter: targetMarket,
                groupFilter: targetGroup,
                phoneSignConfig: signCfg,
                onProgress: { [weak self] done, total in
                    self?.statusBanner = "Video & Click \(scopeLabel): \(done)/\(total)"
                }
            )
            await loadAccounts()
            if let current = summaryReport {
                let accMap = Dictionary(uniqueKeysWithValues: filteredAccounts.map { ($0.id, $0) })
                let updatedDetails = current.accountDetails.map { d in
                    AccountCommissionDetail(
                        accountId: d.accountId,
                        accountName: d.accountName,
                        reportDate: d.reportDate,
                        totalCommission: d.totalCommission,
                        currencySymbol: d.currencySymbol,
                        reconciledPayment: d.reconciledPayment,
                        clickCount: d.clickCount,
                        orderCount: d.orderCount,
                        itemsSoldCount: d.itemsSoldCount,
                        videoCount: accMap[d.accountId]?.videoCount ?? d.videoCount,
                        status: d.status,
                        errorMessage: d.errorMessage
                    )
                }
                summaryReport = SummaryCommissionReport(
                    reportDate: current.reportDate,
                    totalCommission: current.totalCommission,
                    reconciledPayment: current.reconciledPayment,
                    receivedPayment: current.receivedPayment,
                    totalAccounts: current.totalAccounts,
                    lastUpdatedTime: current.lastUpdatedTime,
                    isPaymentLoading: false,
                    accountDetails: updatedDetails
                )
            }
            isFetchingVideoClicks = false
            statusBanner = "Video & Click xong: \(ok) thành công, \(fail) bỏ qua/lỗi"
        }
    }

    func refreshSingleAccountVideoAndClicks(_ account: ShopeeAccount) {
        guard busyAccountId == nil else { return }
        Task {
            busyAccountId = account.id
            statusBanner = "Đang lấy Video & Click cho \(account.name)..."
            let (video, clicks) = await repository.fetchSingleAccountVideoAndClicks(
                account: account,
                reportDate: selectedReportDate,
                phoneSignConfig: phoneSignConfig
            )
            await loadAccounts()
            if let current = summaryReport {
                let updated = current.accountDetails.map { d -> AccountCommissionDetail in
                    guard d.accountId == account.id else { return d }
                    return AccountCommissionDetail(
                        accountId: d.accountId,
                        accountName: d.accountName,
                        reportDate: d.reportDate,
                        totalCommission: d.totalCommission,
                        currencySymbol: d.currencySymbol,
                        reconciledPayment: d.reconciledPayment,
                        clickCount: clicks ?? d.clickCount,
                        orderCount: d.orderCount,
                        itemsSoldCount: d.itemsSoldCount,
                        videoCount: video ?? d.videoCount,
                        status: d.status,
                        errorMessage: d.errorMessage
                    )
                }
                summaryReport = SummaryCommissionReport(
                    reportDate: current.reportDate,
                    totalCommission: current.totalCommission,
                    reconciledPayment: current.reconciledPayment,
                    receivedPayment: current.receivedPayment,
                    totalAccounts: current.totalAccounts,
                    lastUpdatedTime: current.lastUpdatedTime,
                    isPaymentLoading: false,
                    accountDetails: updated
                )
            }
            busyAccountId = nil
            if video != nil || clicks != nil {
                let vText = video != nil ? "\(video!)" : "--"
                let cText = clicks != nil ? " • \(clicks!) click" : ""
                statusBanner = "\(account.name): \(vText) video\(cText)"
            } else {
                statusBanner = "\(account.name): Không lấy được Video/Click"
            }
        }
    }

    // MARK: - Per-Account Get Cookie (Step 1 Silent Refresh -> Step 2 WebView auto-fill)

    func triggerGetCookie(for account: ShopeeAccount, forceWebView: Bool = false) {
        guard busyAccountId == nil else { return }
        Task {
            let signCfg = phoneSignConfig
            let hasCookie = !account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty

            if !forceWebView && hasCookie {
                busyAccountId = account.id
                statusBanner = "\(account.name): Đang thử tự hồi cookie ngầm..."
                let silent = await repository.silentRefreshAccountCookie(account: account, phoneSignConfig: signCfg)
                if silent.success {
                    await loadAccounts()
                    let freshAcc = await repository.getAccountById(account.id) ?? account
                    let detail = await repository.fetchSingleAccountReport(
                        account: freshAcc,
                        reportDate: selectedReportDate,
                        phoneSignConfig: signCfg,
                        includeVideoCount: false
                    )
                    replaceSingleAccountDetail(detail)
                    busyAccountId = nil
                    statusBanner = "\(account.name): \(silent.message) & đồng bộ xong!"
                    showToast("\(account.name): Đã hồi cookie ngầm!")
                    return
                }
            }

            busyAccountId = nil
            batchCookieQueue = []
            batchCookieIndex = 0
            batchCookieNotice = nil
            loginTargetAccount = account
            loginRegion = account.region
            showShopeeLoginSheet = true
        }
    }

    // MARK: - Batch Get All Dead Cookies (Phase 1: 6-worker Silent Refresh -> Phase 2: WebView Queue)

    var deadAccountsInScope: [ShopeeAccount] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return filteredAccounts.filter { account in
            let statusText = detailForAccount(account.id)?.status ?? account.status
            let isDead = statusText.contains("Die")
                || account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            let passSearch = q.isEmpty
                || account.name.lowercased().contains(q)
                || account.loginUsername.lowercased().contains(q)
            return isDead && passSearch
        }
    }

    func startBatchGetDeadCookies() {
        guard !isLoading && !isFetchingVideoClicks && !isBatchRefreshingDeadCookies else { return }
        let candidates = deadAccountsInScope
        guard !candidates.isEmpty else {
            showToast("Không có tài khoản Die Cookie nào!")
            return
        }

        batchCookieTask?.cancel()
        batchDeadSnapshot = candidates
        batchSilentRevivedIds = []

        let withCookie = candidates.filter {
            !$0.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
        if withCookie.isEmpty {
            launchBatchWebViewPhase(remaining: candidates, silentRevivedCount: 0)
            return
        }

        let signCfg = phoneSignConfig
        let targetDate = selectedReportDate
        let repo = repository
        let totalSilent = withCookie.count
        let totalCandidates = candidates.count

        isBatchRefreshingDeadCookies = true
        batchSilentProgressText = "Hồi cookie ngầm 0/\(totalSilent) (sống: 0)..."
        statusBanner = "Đang thử hồi cookie ngầm cho \(totalSilent)/\(totalCandidates) TK Die..."

        batchCookieTask = Task { [weak self] in
            guard let self = self else { return }
            var completed = 0
            let maxWorkers = min(6, totalSilent)

            await withTaskGroup(of: (Int64, Bool, AccountCommissionDetail?).self) { group in
                var nextIdx = 0

                func enqueueNext() {
                    guard !Task.isCancelled, nextIdx < withCookie.count else { return }
                    let acc = withCookie[nextIdx]
                    nextIdx += 1
                    group.addTask {
                        let silent = await repo.silentRefreshAccountCookie(account: acc, phoneSignConfig: signCfg)
                        if silent.success {
                            let freshAcc = await repo.getAccountById(acc.id) ?? acc
                            let detail = await repo.fetchSingleAccountReport(
                                account: freshAcc,
                                reportDate: targetDate,
                                phoneSignConfig: signCfg,
                                includeVideoCount: false
                            )
                            return (acc.id, true, detail)
                        }
                        return (acc.id, false, nil)
                    }
                }

                for _ in 0..<maxWorkers {
                    enqueueNext()
                }

                while let (accId, ok, detail) = await group.next() {
                    if Task.isCancelled {
                        group.cancelAll()
                        return
                    }
                    completed += 1
                    if ok {
                        self.batchSilentRevivedIds.insert(accId)
                        if let detail = detail {
                            self.replaceSingleAccountDetail(detail)
                        }
                    }
                    let revived = self.batchSilentRevivedIds.count
                    self.batchSilentProgressText = "Hồi cookie ngầm \(completed)/\(totalSilent) (sống: \(revived))..."
                    enqueueNext()
                }
            }

            guard !Task.isCancelled else { return }
            await self.loadAccounts()
            let remaining = candidates.filter { !self.batchSilentRevivedIds.contains($0.id) }
            let totalRevived = self.batchSilentRevivedIds.count

            if remaining.isEmpty {
                self.isBatchRefreshingDeadCookies = false
                self.batchSilentProgressText = ""
                let msg = "Đã tự hồi sống lại toàn bộ \(totalRevived)/\(totalCandidates) Cookie Die!"
                self.statusBanner = msg
                self.showToast(msg)
            } else {
                self.launchBatchWebViewPhase(remaining: remaining, silentRevivedCount: totalRevived)
            }
        }
    }

    func openBatchWebViewNow() {
        guard isBatchRefreshingDeadCookies else { return }
        batchCookieTask?.cancel()
        batchCookieTask = nil
        let remaining = batchDeadSnapshot.filter { !batchSilentRevivedIds.contains($0.id) }
        let revived = batchSilentRevivedIds.count
        if remaining.isEmpty {
            isBatchRefreshingDeadCookies = false
            batchSilentProgressText = ""
            statusBanner = "Đã tự hồi sống lại \(revived) TK!"
        } else {
            launchBatchWebViewPhase(remaining: remaining, silentRevivedCount: revived)
        }
    }

    private func launchBatchWebViewPhase(remaining: [ShopeeAccount], silentRevivedCount: Int) {
        let withCreds = remaining.filter { $0.hasCredentials }
        let withoutCreds = remaining.filter { !$0.hasCredentials }
        let ordered = withCreds + withoutCreds
        guard let first = ordered.first else { return }

        let notice: String? = silentRevivedCount > 0
            ? "Đã tự hồi ngầm \(silentRevivedCount) TK • Còn \(ordered.count) TK cần đăng nhập"
            : nil

        isBatchRefreshingDeadCookies = false
        batchSilentProgressText = ""
        batchCookieQueue = ordered
        batchCookieIndex = 0
        batchCookieSuccessCount = silentRevivedCount
        batchCookieSkippedCount = 0
        batchCookieNotice = notice
        loginTargetAccount = first
        loginRegion = first.region
        showShopeeLoginSheet = true
        statusBanner = "Hàng đợi Get Cookie: 1/\(ordered.count) (\(first.name))"
    }

    func skipCurrentBatchCookieAccount() {
        guard !batchCookieQueue.isEmpty else { return }
        let skippedName = (batchCookieIndex < batchCookieQueue.count) ? batchCookieQueue[batchCookieIndex].name : ""
        let nextSkipped = batchCookieSkippedCount + 1
        let nextIdx = batchCookieIndex + 1

        if nextIdx < batchCookieQueue.count {
            let nextAcc = batchCookieQueue[nextIdx]
            batchCookieIndex = nextIdx
            batchCookieSkippedCount = nextSkipped
            batchCookieNotice = "Đã bỏ qua \(skippedName) → \(nextAcc.name) (\(nextIdx + 1)/\(batchCookieQueue.count))"
            loginTargetAccount = nextAcc
            loginRegion = nextAcc.region
        } else {
            let msg = "Hoàn tất lấy Cookie Die: sống lại \(batchCookieSuccessCount) TK, bỏ qua \(nextSkipped) TK"
            showShopeeLoginSheet = false
            loginTargetAccount = nil
            batchCookieQueue = []
            batchCookieIndex = 0
            batchCookieNotice = nil
            statusBanner = msg
            showToast(msg)
        }
    }

    func stopBatchGetDeadCookies() {
        let wasSilent = isBatchRefreshingDeadCookies
        let wasQueue = !batchCookieQueue.isEmpty
        batchCookieTask?.cancel()
        batchCookieTask = nil
        let revived = wasSilent ? batchSilentRevivedIds.count : batchCookieSuccessCount
        let skipped = batchCookieSkippedCount

        isBatchRefreshingDeadCookies = false
        batchSilentProgressText = ""
        showShopeeLoginSheet = false
        loginTargetAccount = nil
        batchCookieQueue = []
        batchCookieIndex = 0
        batchCookieNotice = nil

        if wasSilent {
            statusBanner = "Đã dừng hồi cookie ngầm (sống lại \(revived) TK)"
        } else if wasQueue {
            statusBanner = "Đã dừng hàng đợi Cookie Die (sống lại \(revived) TK, bỏ qua \(skipped) TK)"
        }
    }

    func dismissShopeeLoginSheet() {
        if !batchCookieQueue.isEmpty {
            stopBatchGetDeadCookies()
        } else {
            showShopeeLoginSheet = false
            loginTargetAccount = nil
        }
    }

    private func replaceSingleAccountDetail(_ newDetail: AccountCommissionDetail) {
        sessionDetailsCache["\(newDetail.reportDate)|\(newDetail.accountId)"] = newDetail
        guard let current = summaryReport else { return }
        var updated = current.accountDetails
        if let idx = updated.firstIndex(where: { $0.accountId == newDetail.accountId }) {
            updated[idx] = newDetail
        } else {
            updated.append(newDetail)
        }
        let newTotal = updated.reduce(Int64(0)) { $0 + $1.totalCommission }
        summaryReport = SummaryCommissionReport(
            reportDate: current.reportDate,
            totalCommission: newTotal,
            reconciledPayment: current.reconciledPayment,
            receivedPayment: current.receivedPayment,
            totalAccounts: current.totalAccounts,
            lastUpdatedTime: AppFormatters.currentTimestampString(),
            isPaymentLoading: false,
            accountDetails: updated
        )
    }

    func detailForAccount(_ accountId: Int64) -> AccountCommissionDetail? {
        return summaryReport?.accountDetails.first(where: { $0.accountId == accountId })
    }

    var dieCount: Int {
        return filteredAccounts.filter { account in
            let detail = detailForAccount(account.id)
            let statusText = detail?.status ?? account.status
            return statusText.contains("Die")
                || account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }.count
    }

    var displayedAccounts: [ShopeeAccount] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let filtered = filteredAccounts.filter { account in
            let statusText = detailForAccount(account.id)?.status ?? account.status
            let isDead = statusText.contains("Die")
                || account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            let passDead = !onlyDeadFilter || isDead
            let passSearch = q.isEmpty
                || account.name.lowercased().contains(q)
                || account.loginUsername.lowercased().contains(q)
            return passDead && passSearch
        }

        switch sortOrder {
        case .default:
            return filtered
        case .commissionDesc:
            return filtered.sorted {
                (detailForAccount($0.id)?.totalCommission ?? 0) > (detailForAccount($1.id)?.totalCommission ?? 0)
            }
        case .ordersDesc:
            return filtered.sorted {
                (detailForAccount($0.id)?.orderCount ?? 0) > (detailForAccount($1.id)?.orderCount ?? 0)
            }
        case .dieFirst:
            return filtered.sorted { a, b in
                let stA = detailForAccount(a.id)?.status ?? a.status
                let stB = detailForAccount(b.id)?.status ?? b.status
                let deadA = stA.contains("Die") || a.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                let deadB = stB.contains("Die") || b.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                if deadA != deadB { return deadA }
                return a.id < b.id
            }
        case .nameAsc:
            return filtered.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        }
    }

    // MARK: - Add / Edit / Delete

    func openAddAccount() {
        editingAccount = nil
        showAddAccountSheet = true
    }

    func openEditAccount(_ account: ShopeeAccount) {
        editingAccount = account
        showAddAccountSheet = true
    }

    func saveAccount(_ account: ShopeeAccount, commission: Int64?, clicks: Int?, orders: Int?) {
        Task {
            let accountId: Int64
            if account.id > 0 {
                await repository.updateAccount(account)
                accountId = account.id
            } else {
                accountId = await repository.addAccount(account)
            }

            if commission != nil || clicks != nil || orders != nil {
                await repository.saveDailyReport(
                    accountId: accountId,
                    reportDate: selectedReportDate,
                    commission: commission ?? 0,
                    clicks: clicks ?? 0,
                    orders: orders ?? 0
                )
            }

            showAddAccountSheet = false
            editingAccount = nil
            await refreshDataAsync()
        }
    }

    func deleteAccount(_ accountId: Int64) {
        Task {
            await repository.deleteAccount(accountId: accountId)
            await refreshDataAsync()
        }
    }

    // MARK: - Shopee WebView Login

    func openShopeeLogin(region: ShopeeRegion, targetAccount: ShopeeAccount? = nil) {
        batchCookieQueue = []
        batchCookieIndex = 0
        batchCookieNotice = nil
        loginRegion = region
        loginTargetAccount = targetAccount
        showAddAccountSheet = false
        showShopeeLoginSheet = true
    }

    func onShopeeLoginSuccess(cookieStr: String, region: ShopeeRegion) {
        let target = loginTargetAccount

        // Batch Queue Mode: save & sync current account in background, immediately advance to next dead account
        if !batchCookieQueue.isEmpty, let target = target, target.id > 0 {
            let nextSuccess = batchCookieSuccessCount + 1
            let nextIdx = batchCookieIndex + 1
            let reportDate = selectedReportDate
            let signCfg = phoneSignConfig
            let repo = repository

            Task { [weak self] in
                await repo.updateAccountCookie(accountId: target.id, newCookie: cookieStr)
                let updated = await repo.getAccountById(target.id) ?? target
                let detail = await repo.fetchSingleAccountReport(
                    account: updated,
                    reportDate: reportDate,
                    phoneSignConfig: signCfg,
                    includeVideoCount: false
                )
                guard let self = self else { return }
                await self.loadAccounts()
                self.replaceSingleAccountDetail(detail)
            }

            if nextIdx < batchCookieQueue.count {
                let nextAcc = batchCookieQueue[nextIdx]
                batchCookieIndex = nextIdx
                batchCookieSuccessCount = nextSuccess
                batchCookieNotice = "✓ Đã lưu \(target.name) • Chuyển sang \(nextAcc.name) (\(nextIdx + 1)/\(batchCookieQueue.count))"
                loginTargetAccount = nextAcc
                loginRegion = nextAcc.region
                statusBanner = "Cookie Die: đã lưu \(target.name) (\(nextSuccess) sống lại)"
            } else {
                let msg = "Hoàn tất lấy Cookie Die: sống lại \(nextSuccess) TK, bỏ qua \(batchCookieSkippedCount) TK!"
                showShopeeLoginSheet = false
                loginTargetAccount = nil
                batchCookieQueue = []
                batchCookieIndex = 0
                batchCookieSuccessCount = nextSuccess
                batchCookieNotice = nil
                statusBanner = msg
                showToast(msg)
            }
            return
        }

        showShopeeLoginSheet = false
        loginTargetAccount = nil

        Task {
            if let target = target, target.id > 0 {
                busyAccountId = target.id
                await repository.updateAccountCookie(accountId: target.id, newCookie: cookieStr)
                await loadAccounts()
                let updated = await repository.getAccountById(target.id) ?? target
                let detail = await repository.fetchSingleAccountReport(
                    account: updated,
                    reportDate: selectedReportDate,
                    phoneSignConfig: phoneSignConfig,
                    includeVideoCount: false
                )
                replaceSingleAccountDetail(detail)
                busyAccountId = nil
                statusBanner = "\(target.name): Đã Get Cookie mới (\(detail.status))"
                showToast("Đã Get Cookie cho \(target.name)!")
            } else {
                isLoading = true
                let username = await apiService.fetchUserProfile(cookieStr: cookieStr, region: region) ?? "Shopee Account"
                let newAccount = ShopeeAccount(
                    name: username,
                    cookieOrToken: cookieStr,
                    region: region,
                    groupName: activeGroupForNewAccount
                )
                await repository.addAccount(newAccount)
                showToast("Đã thêm tài khoản \(username) \(region.flagEmoji)")
                await refreshDataAsync()
            }
        }
    }

    // MARK: - Monthly Account History

    func openAccountHistory(_ account: ShopeeAccount) {
        let cal = AppFormatters.vnCalendar
        let monthFormatter = AppFormatters.makeDateFormatter("MM/yyyy")
        let now = Date()

        var labels = ["Tháng Này"]
        if let prev1 = cal.date(byAdding: .month, value: -1, to: now) {
            labels.append("Tháng \(monthFormatter.string(from: prev1))")
        }
        if let prev2 = cal.date(byAdding: .month, value: -2, to: now) {
            labels.append("Tháng \(monthFormatter.string(from: prev2))")
        }

        selectedAccountForHistory = account
        selectedHistoryMonthIndex = 0
        historyMonthLabels = labels
        historyStats = nil
        isHistoryLoading = true

        fetchHistory(for: account, monthIndex: 0)
    }

    func setHistoryMonthIndex(_ index: Int) {
        guard let account = selectedAccountForHistory else { return }
        selectedHistoryMonthIndex = index
        isHistoryLoading = true
        historyStats = nil
        fetchHistory(for: account, monthIndex: index)
    }

    func dismissAccountHistory() {
        selectedAccountForHistory = nil
        historyStats = nil
        isHistoryLoading = false
    }

    private func fetchHistory(for account: ShopeeAccount, monthIndex: Int) {
        Task {
            let cal = AppFormatters.vnCalendar
            let now = Date()
            guard let targetDate = cal.date(byAdding: .month, value: -monthIndex, to: now),
                  let range = cal.range(of: .day, in: .month, for: targetDate) else {
                isHistoryLoading = false
                return
            }

            let comps = cal.dateComponents([.year, .month], from: targetDate)
            let year = comps.year ?? 2026
            let month = comps.month ?? 1
            let maxDay = range.count

            let monthLabel = String(format: "%02d/%04d", month, year)
            let startDay = String(format: "01-%02d-%04d", month, year)
            let endDay = String(format: "%02d-%02d-%04d", maxDay, month, year)
            let rangeStr = "\(startDay) ~ \(endDay)"

            let detail = await repository.fetchSingleAccountReport(
                account: account,
                reportDate: rangeStr,
                phoneSignConfig: phoneSignConfig,
                includeVideoCount: false
            )

            guard selectedAccountForHistory?.id == account.id,
                  selectedHistoryMonthIndex == monthIndex else {
                return
            }

            historyStats = AccountMonthlyStats(
                monthLabel: monthLabel,
                dateRangeStr: rangeStr,
                totalCommission: detail.totalCommission,
                totalOrders: detail.orderCount,
                totalClicks: detail.clickCount,
                currencySymbol: account.region.currencySymbol
            )
            isHistoryLoading = false
        }
    }

    // MARK: - Import / Export TXT

    func startImportFilePicker(region: ShopeeRegion) {
        pendingImportRegion = region
        showImportTxtSheet = false
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in
            self?.isShowingFileImporter = true
        }
    }

    func handleImportResult(_ result: Result<[URL], Error>) {
        switch result {
        case .success(let urls):
            guard let url = urls.first else { return }
            importAccountsFromURL(url, targetRegion: pendingImportRegion, targetGroup: pendingImportGroup)
        case .failure(let error):
            showToast("Lỗi đọc file: \(error.localizedDescription)")
        }
    }

    private func importAccountsFromURL(_ url: URL, targetRegion: ShopeeRegion, targetGroup: String) {
        Task {
            let accessGranted = url.startAccessingSecurityScopedResource()
            defer {
                if accessGranted {
                    url.stopAccessingSecurityScopedResource()
                }
            }

            do {
                let text = try String(contentsOf: url, encoding: .utf8)
                let (parsedAccounts, discoveredGroups) = parseAccountsText(text, defaultRegion: targetRegion, defaultGroup: targetGroup)
                if parsedAccounts.isEmpty {
                    showToast("Không tìm thấy tài khoản hợp lệ trong file!")
                } else {
                    if !discoveredGroups.isEmpty {
                        GroupPrefs.save(GroupPrefs.load() + discoveredGroups)
                    }
                    let count = await repository.addAccountsBatch(parsedAccounts)
                    showToast("Đã nhập \(count) TK \(targetRegion.flagEmoji) vào nhóm \"\(targetGroup)\"!")
                    await refreshDataAsync()
                }
            } catch {
                showToast("Lỗi đọc file: \(error.localizedDescription)")
            }
        }
    }

    private func parseAccountsText(
        _ content: String,
        defaultRegion: ShopeeRegion,
        defaultGroup: String
    ) -> ([ShopeeAccount], [String]) {
        var result: [ShopeeAccount] = []
        let cleanDefaultGrp = defaultGroup.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? AccountGroups.defaultGroup
            : defaultGroup.trimmingCharacters(in: .whitespacesAndNewlines)
        var discoveredGroups: [String] = [cleanDefaultGrp]
        let lines = content.components(separatedBy: .newlines)

        for line in lines {
            let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty, !trimmed.hasPrefix("#"), trimmed.contains("|") else { continue }
            let parts = trimmed.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            guard parts.count >= 2 else { continue }

            let name = parts[0]
            let cookie = parts[1]
            var region = defaultRegion
            var loginUser = ""
            var loginPass = ""
            var grp = cleanDefaultGrp

            if parts.count >= 3 {
                let regCode = parts[2].uppercased()
                if let parsedRegion = ShopeeRegion(rawValue: regCode) {
                    region = parsedRegion
                    if parts.count >= 4 { loginUser = parts[3] }
                    if parts.count >= 5 { loginPass = parts[4] }
                    if parts.count >= 6 && !parts[5].isEmpty {
                        grp = parts[5]
                        discoveredGroups.append(grp)
                    }
                } else {
                    loginUser = parts[2]
                    if parts.count >= 4 { loginPass = parts[3] }
                }
            }

            if !name.isEmpty && (!cookie.isEmpty || !loginUser.isEmpty) {
                result.append(
                    ShopeeAccount(
                        name: name,
                        cookieOrToken: cookie,
                        region: region,
                        groupName: grp,
                        loginUsername: loginUser,
                        loginPassword: loginPass
                    )
                )
            }
        }
        return (result, discoveredGroups)
    }

    func prepareExportTxt() {
        Task {
            let allAccounts = await repository.getAllAccounts()
            let lines = allAccounts.compactMap { acc -> String? in
                let name = acc.name.trimmingCharacters(in: .whitespacesAndNewlines)
                let cookie = acc.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !name.isEmpty, (!cookie.isEmpty || !acc.loginUsername.isEmpty) else { return nil }
                let grp = acc.groupName.trimmingCharacters(in: .whitespacesAndNewlines)
                if !grp.isEmpty && grp != AccountGroups.defaultGroup {
                    return "\(name)|\(cookie)|\(acc.region.rawValue)|\(acc.loginUsername)|\(acc.loginPassword)|\(grp)"
                }
                if !acc.loginUsername.isEmpty || !acc.loginPassword.isEmpty {
                    return "\(name)|\(cookie)|\(acc.region.rawValue)|\(acc.loginUsername)|\(acc.loginPassword)"
                }
                return "\(name)|\(cookie)|\(acc.region.rawValue)"
            }

            if lines.isEmpty {
                showToast("Chưa có tài khoản nào để xuất!")
                return
            }

            exportDocument = ShopeeAccountsTextDocument(text: lines.joined(separator: "\n"))
            isShowingFileExporter = true
        }
    }

    func handleExportResult(_ result: Result<URL, Error>) {
        switch result {
        case .success:
            let count = exportDocument.text.components(separatedBy: .newlines).filter { !$0.isEmpty }.count
            showToast("Đã xuất thành công \(count) tài khoản ra file TXT!")
        case .failure(let error):
            showToast("Lỗi xuất file: \(error.localizedDescription)")
        }
    }

    // MARK: - Full JSON Backup & Restore (#1 — cross-compatible Android <-> iOS, off-MainActor streaming)

    func prepareFullBackupJson() {
        guard !isBackupBusy else { return }
        isBackupBusy = true
        backupStatusMessage = "Đang tạo file sao lưu JSON..."
        let repo = repository

        Task {
            let accountList = await repo.getAllAccounts()
            let reports = await repo.getAllDailyReports()
            let savedGroups = GroupPrefs.load()
            let fin = FinanceSettingsPrefs.load()
            let sign = PhoneSignPrefs.load()

            var sheetConfigsDict: [String: BackupSheetPayload] = [:]
            var allKeys = [AccountGroups.allFilter]
            for g in savedGroups where !allKeys.contains(g) { allKeys.append(g) }
            for k in allKeys {
                let cfg = GoogleSheetPrefs.load(groupKey: k)
                sheetConfigsDict[k] = BackupSheetPayload(
                    sheetUrl: cfg.sheetUrl,
                    defaultPassword: cfg.defaultPassword,
                    onlyExisting: cfg.onlyExisting,
                    codeCol: cfg.codeCol,
                    vnCol: cfg.vnCol,
                    phCol: cfg.phCol,
                    idCol: cfg.idCol,
                    myCol: cfg.myCol,
                    thCol: cfg.thCol
                )
            }

            let exportedAt = AppFormatters.makeDateFormatter("dd-MM-yyyy HH:mm").string(from: Date())

            let encodedResult: (String, Int)? = await Task.detached(priority: .userInitiated) {
                var accById: [Int64: ShopeeAccount] = [:]
                accById.reserveCapacity(accountList.count)
                for a in accountList { accById[a.id] = a }

                let accPayloads: [BackupAccountPayload] = accountList.map { acc in
                    BackupAccountPayload(
                        name: acc.name,
                        cookieOrToken: acc.cookieOrToken,
                        region: acc.region.rawValue,
                        groupName: acc.groupName.isEmpty ? AccountGroups.defaultGroup : acc.groupName,
                        loginUsername: acc.loginUsername,
                        loginPassword: acc.loginPassword,
                        status: acc.status,
                        videoCount: acc.videoCount
                    )
                }

                // Skip all-zero filler rows to keep backup compact (~3.5x smaller)
                var repPayloads: [BackupReportPayload] = []
                repPayloads.reserveCapacity(reports.count)
                for r in reports {
                    if r.totalCommission == 0 && r.clickCount == 0 && r.orderCount == 0 && r.itemsSold == 0 {
                        continue
                    }
                    guard let acc = accById[r.accountId] else { continue }
                    repPayloads.append(
                        BackupReportPayload(
                            accountName: acc.name,
                            region: acc.region.rawValue,
                            groupName: acc.groupName.isEmpty ? AccountGroups.defaultGroup : acc.groupName,
                            reportDate: r.reportDate,
                            totalCommission: r.totalCommission,
                            clickCount: r.clickCount,
                            orderCount: r.orderCount,
                            itemsSold: r.itemsSold
                        )
                    )
                }

                let payload = FullBackupPayload(
                    version: 1,
                    exportedAt: exportedAt,
                    savedGroups: savedGroups,
                    financeSettings: BackupFinancePayload(
                        sharePercent: fin.sharePercent,
                        phRateVnd: fin.phRateVnd,
                        idRateVnd: fin.idRateVnd,
                        myRateVnd: fin.myRateVnd,
                        thRateVnd: fin.thRateVnd
                    ),
                    phoneSignConfig: BackupPhoneSignPayload(
                        enabled: sign.enabled,
                        baseUrl: sign.baseUrl,
                        apiKey: sign.apiKey
                    ),
                    sheetConfigs: sheetConfigsDict,
                    accounts: accPayloads,
                    dailyReports: repPayloads
                )

                let encoder = JSONEncoder()
                guard let data = try? encoder.encode(payload),
                      let jsonStr = String(data: data, encoding: .utf8) else {
                    return nil
                }
                return (jsonStr, repPayloads.count)
            }.value

            isBackupBusy = false
            guard let (jsonStr, repCount) = encodedResult else {
                let err = "Lỗi tạo file sao lưu JSON!"
                backupStatusMessage = err
                showToast(err)
                return
            }

            backupStatusMessage = "Sẵn sàng lưu \(accountList.count) TK & \(repCount) báo cáo..."
            backupDocument = ShopeeBackupJsonDocument(text: jsonStr)
            isShowingBackupExporter = true
        }
    }

    func handleBackupExportResult(_ result: Result<URL, Error>) {
        switch result {
        case .success:
            let msg = "Đã sao lưu toàn bộ \(accounts.count) TK & cài đặt ra file JSON!"
            backupStatusMessage = msg
            statusBanner = msg
            showToast(msg)
        case .failure(let error):
            let msg = "Lỗi sao lưu JSON: \(error.localizedDescription)"
            backupStatusMessage = msg
            showToast(msg)
        }
    }

    func handleBackupImportResult(_ result: Result<[URL], Error>) {
        switch result {
        case .success(let urls):
            guard let url = urls.first else { return }
            importFullBackupFromURL(url)
        case .failure(let error):
            let msg = "Lỗi chọn file JSON: \(error.localizedDescription)"
            backupStatusMessage = msg
            showToast(msg)
        }
    }

    private func importFullBackupFromURL(_ url: URL) {
        guard !isBackupBusy else { return }
        isBackupBusy = true
        backupStatusMessage = "Đang đọc & khôi phục file JSON..."
        let repo = repository

        Task {
            do {
                // Read (with iCloud/Files coordination) & decode completely OFF MainActor so UI never freezes
                let decoded: FullBackupPayload = try await Task.detached(priority: .userInitiated) {
                    let granted = url.startAccessingSecurityScopedResource()
                    defer { if granted { url.stopAccessingSecurityScopedResource() } }

                    var coordError: NSError?
                    var readError: Error?
                    var fileData: Data?
                    let coordinator = NSFileCoordinator()
                    coordinator.coordinate(readingItemAt: url, options: [], error: &coordError) { readUrl in
                        do {
                            fileData = try Data(contentsOf: readUrl)
                        } catch {
                            readError = error
                        }
                    }

                    if let e = readError { throw e }
                    if let e = coordError { throw e }
                    guard let data = fileData, !data.isEmpty else {
                        throw NSError(domain: "ShopeeCD", code: 1, userInfo: [NSLocalizedDescriptionKey: "File JSON rỗng hoặc chưa tải xong từ iCloud"])
                    }
                    return try JSONDecoder().decode(FullBackupPayload.self, from: data)
                }.value

                var restoredGroups = GroupPrefs.load()
                if let gArr = decoded.savedGroups {
                    for g in gArr {
                        let t = g.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !t.isEmpty && t != AccountGroups.allFilter && !restoredGroups.contains(t) {
                            restoredGroups.append(t)
                        }
                    }
                }

                var parsedAccounts: [ShopeeAccount] = []
                if let aArr = decoded.accounts {
                    parsedAccounts.reserveCapacity(aArr.count)
                    for o in aArr {
                        let name = (o.name ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !name.isEmpty else { continue }
                        let regCode = (o.region ?? "VN").trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                        let region = ShopeeRegion(rawValue: regCode) ?? .vn
                        let rawGrp = (o.groupName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        let grp = rawGrp.isEmpty ? AccountGroups.defaultGroup : rawGrp
                        if !restoredGroups.contains(grp) { restoredGroups.append(grp) }
                        let rawStatus = (o.status ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        parsedAccounts.append(
                            ShopeeAccount(
                                name: name,
                                cookieOrToken: o.cookieOrToken ?? "",
                                region: region,
                                groupName: grp,
                                loginUsername: o.loginUsername ?? "",
                                loginPassword: o.loginPassword ?? "",
                                status: rawStatus.isEmpty ? "Hoạt động" : rawStatus,
                                videoCount: o.videoCount
                            )
                        )
                    }
                }

                // Filter out all-zero filler rows during restore so huge 5MB+ files restore in <0.3s
                var rawReports: [(accountKey: String, reportDate: String, commission: Int64, clicks: Int, orders: Int, itemsSold: Int)] = []
                if let rArr = decoded.dailyReports {
                    rawReports.reserveCapacity(rArr.count)
                    for o in rArr {
                        let comm = o.totalCommission ?? 0
                        let clicks = o.clickCount ?? 0
                        let orders = o.orderCount ?? 0
                        let items = o.itemsSold ?? 0
                        if comm == 0 && clicks == 0 && orders == 0 && items == 0 { continue }

                        let aName = (o.accountName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        let rDate = (o.reportDate ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !aName.isEmpty, !rDate.isEmpty else { continue }
                        let regCode = (o.region ?? "VN").trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                        let rawGrp = (o.groupName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        let grp = rawGrp.isEmpty ? AccountGroups.defaultGroup : rawGrp
                        rawReports.append((
                            accountKey: "\(aName)|\(regCode)|\(grp)",
                            reportDate: rDate,
                            commission: comm,
                            clicks: clicks,
                            orders: orders,
                            itemsSold: items
                        ))
                    }
                }

                GroupPrefs.save(restoredGroups)
                let (accCount, repCount) = await repo.restoreFullBackup(accounts: parsedAccounts, rawReports: rawReports)

                if let f = decoded.financeSettings {
                    let share = min(max((f.sharePercent ?? 0) > 0 ? f.sharePercent! : 63.0, 0.1), 100.0)
                    let phR = (f.phRateVnd ?? 0) > 0 ? f.phRateVnd! : 446.0
                    let idR = (f.idRateVnd ?? 0) > 0 ? f.idRateVnd! : 1.56
                    let myR = (f.myRateVnd ?? 0) > 0 ? f.myRateVnd! : 6918.0
                    let thR = (f.thRateVnd ?? 0) > 0 ? f.thRateVnd! : 842.0
                    let fin = FinanceSettingsConfig(
                        sharePercent: share,
                        phRateVnd: phR,
                        idRateVnd: idR,
                        myRateVnd: myR,
                        thRateVnd: thR
                    )
                    FinanceSettingsPrefs.save(fin)
                    financeSettings = fin
                }

                if let s = decoded.phoneSignConfig {
                    let base = (s.baseUrl ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    let sign = PhoneSignConfig(
                        enabled: s.enabled ?? true,
                        baseUrl: base.isEmpty ? "https://sign.aptm.io.vn" : base,
                        apiKey: (s.apiKey ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    )
                    PhoneSignPrefs.save(sign)
                    phoneSignConfig = sign
                }

                if let sheets = decoded.sheetConfigs {
                    for (k, so) in sheets {
                        let u = (so.sheetUrl ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                        let cfg = GoogleSheetSyncConfig(
                            sheetUrl: u.isEmpty ? GoogleSheetSyncConfig.defaultSheetUrl : u,
                            defaultPassword: (so.defaultPassword ?? "").trimmingCharacters(in: .whitespacesAndNewlines),
                            onlyExisting: so.onlyExisting ?? true,
                            codeCol: GoogleSheetSyncConfig.normalizeColumnInput(so.codeCol ?? ""),
                            vnCol: GoogleSheetSyncConfig.normalizeColumnInput(so.vnCol ?? ""),
                            phCol: GoogleSheetSyncConfig.normalizeColumnInput(so.phCol ?? ""),
                            idCol: GoogleSheetSyncConfig.normalizeColumnInput(so.idCol ?? ""),
                            myCol: GoogleSheetSyncConfig.normalizeColumnInput(so.myCol ?? ""),
                            thCol: GoogleSheetSyncConfig.normalizeColumnInput(so.thCol ?? "")
                        )
                        GoogleSheetPrefs.save(cfg, groupKey: k)
                    }
                    googleSheetConfig = GoogleSheetPrefs.load(groupKey: selectedGroupFilter)
                }

                await loadAccounts()
                syncedScopesInSession.removeAll()
                sessionDetailsCache.removeAll()
                sessionUpdatedTimeByScope.removeAll()
                let cached = await repo.getCachedSummaryReport(
                    reportDate: selectedReportDate,
                    marketFilter: selectedMarketFilter,
                    groupFilter: selectedGroupFilter
                )
                summaryReport = cached

                let msg = "Đã khôi phục \(accCount) TK, \(repCount) báo cáo có số liệu & toàn bộ cài đặt!"
                isBackupBusy = false
                backupStatusMessage = msg
                statusBanner = msg
                showToast(msg)
            } catch {
                let msg = "Lỗi khôi phục JSON: \(error.localizedDescription)"
                isBackupBusy = false
                backupStatusMessage = msg
                showToast(msg)
            }
        }
    }

    // MARK: - Toast

    func showToast(_ message: String) {
        toastTask?.cancel()
        toastMessage = message
        toastTask = Task {
            try? await Task.sleep(nanoseconds: 2_800_000_000)
            guard !Task.isCancelled else { return }
            toastMessage = nil
        }
    }
}
