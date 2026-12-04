import Foundation
import SwiftUI

@MainActor
final class MainViewModel: ObservableObject {
    @Published var isAppActivated: Bool
    @Published var isAmountVisible: Bool = true
    @Published var selectedReportDate: String = AppFormatters.yesterdayDateString()
    @Published var reportMode: ReportMode = .CONVERSION
    @Published var selectedMarketFilter: ShopeeRegion = .vn
    @Published var summaryReport: SummaryCommissionReport? = nil
    @Published var accounts: [ShopeeAccount] = []
    @Published var filteredAccounts: [ShopeeAccount] = []
    @Published var isLoading: Bool = false

    @Published var showAddAccountSheet: Bool = false
    @Published var showImportTxtSheet: Bool = false
    @Published var showShopeeLoginSheet: Bool = false
    @Published var loginRegion: ShopeeRegion = .vn
    @Published var editingAccount: ShopeeAccount? = nil
    @Published var showDatePickerSheet: Bool = false

    @Published var selectedAccountForHistory: ShopeeAccount? = nil
    @Published var selectedHistoryMonthIndex: Int = 0
    @Published var historyMonthLabels: [String] = []
    @Published var historyStats: AccountMonthlyStats? = nil
    @Published var isHistoryLoading: Bool = false

    @Published var pendingImportRegion: ShopeeRegion = .vn
    @Published var isShowingFileImporter: Bool = false
    @Published var isShowingFileExporter: Bool = false
    @Published var exportDocument: ShopeeAccountsTextDocument = ShopeeAccountsTextDocument()

    @Published var toastMessage: String? = nil

    private let repository: ShopeeRepository
    private let apiService: ShopeeApiService
    private var toastTask: Task<Void, Never>? = nil
    private var refreshTask: Task<Void, Never>? = nil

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

    func setMarketFilter(_ region: ShopeeRegion) {
        selectedMarketFilter = region
        filteredAccounts = accounts.filter { $0.region == region }
        refreshData()
    }

    func setSelectedDate(_ date: String) {
        selectedReportDate = date
        showDatePickerSheet = false
        refreshData()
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
        refreshData()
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

    func refreshData() {
        refreshTask?.cancel()
        refreshTask = Task {
            await refreshDataAsync()
        }
    }

    private func loadAccounts() async {
        let all = await repository.getAllAccounts()
        accounts = all
        filteredAccounts = all.filter { $0.region == selectedMarketFilter }
    }

    func refreshDataAsync() async {
        let targetDate = selectedReportDate
        let targetMode = reportMode
        let targetMarket = selectedMarketFilter

        isLoading = true
        await loadAccounts()
        let report = await repository.getSummaryReport(
            reportDate: targetDate,
            mode: targetMode,
            marketFilter: targetMarket
        )
        guard !Task.isCancelled,
              selectedReportDate == targetDate,
              selectedMarketFilter == targetMarket else {
            return
        }
        summaryReport = report
        isLoading = false
    }

    func detailForAccount(_ accountId: Int64) -> AccountCommissionDetail? {
        return summaryReport?.accountDetails.first(where: { $0.accountId == accountId })
    }

    var dieCount: Int {
        return filteredAccounts.filter { account in
            let detail = detailForAccount(account.id)
            let statusText = detail?.status ?? account.status
            return statusText.contains("Die")
                || statusText.contains("Lỗi")
                || account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }.count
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

    func openShopeeLogin(region: ShopeeRegion) {
        loginRegion = region
        showAddAccountSheet = false
        showShopeeLoginSheet = true
    }

    func onShopeeLoginSuccess(cookieStr: String, region: ShopeeRegion) {
        showShopeeLoginSheet = false
        Task {
            isLoading = true
            let username = await apiService.fetchUserProfile(cookieStr: cookieStr, region: region) ?? "Shopee Account"
            let newAccount = ShopeeAccount(
                name: username,
                cookieOrToken: cookieStr,
                region: region
            )
            await repository.addAccount(newAccount)
            showToast("Đã thêm tài khoản \(username) \(region.flagEmoji)")
            await refreshDataAsync()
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

            let detail = await repository.fetchSingleAccountReport(account: account, reportDate: rangeStr)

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
            importAccountsFromURL(url, targetRegion: pendingImportRegion)
        case .failure(let error):
            showToast("Lỗi đọc file: \(error.localizedDescription)")
        }
    }

    private func importAccountsFromURL(_ url: URL, targetRegion: ShopeeRegion) {
        Task {
            let accessGranted = url.startAccessingSecurityScopedResource()
            defer {
                if accessGranted {
                    url.stopAccessingSecurityScopedResource()
                }
            }

            do {
                let text = try String(contentsOf: url, encoding: .utf8)
                let parsedAccounts = parseAccountsText(text, defaultRegion: targetRegion)
                if parsedAccounts.isEmpty {
                    showToast("Không tìm thấy tài khoản hợp lệ trong file!")
                } else {
                    let count = await repository.addAccountsBatch(parsedAccounts)
                    showToast("Đã nhập thành công \(count) tài khoản \(targetRegion.flagEmoji) từ file TXT!")
                    await refreshDataAsync()
                }
            } catch {
                showToast("Lỗi đọc file: \(error.localizedDescription)")
            }
        }
    }

    private func parseAccountsText(_ content: String, defaultRegion: ShopeeRegion) -> [ShopeeAccount] {
        var result: [ShopeeAccount] = []
        let lines = content.components(separatedBy: .newlines)

        for line in lines {
            let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty, trimmed.contains("|") else { continue }
            let parts = trimmed.components(separatedBy: "|")
            guard parts.count >= 2 else { continue }

            let username = parts[0].trimmingCharacters(in: .whitespacesAndNewlines)
            let cookie = parts[1].trimmingCharacters(in: .whitespacesAndNewlines)
            var region = defaultRegion

            if parts.count >= 3 {
                let regCode = parts[2].trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                if let parsedRegion = ShopeeRegion(rawValue: regCode) {
                    region = parsedRegion
                }
            }

            if !username.isEmpty && !cookie.isEmpty {
                result.append(ShopeeAccount(name: username, cookieOrToken: cookie, region: region))
            }
        }
        return result
    }

    func prepareExportTxt() {
        Task {
            let allAccounts = await repository.getAllAccounts()
            let lines = allAccounts.compactMap { acc -> String? in
                let name = acc.name.trimmingCharacters(in: .whitespacesAndNewlines)
                let cookie = acc.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !name.isEmpty, !cookie.isEmpty else { return nil }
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
