import Foundation

private struct PersistedStore: Codable {
    var nextAccountId: Int64 = 1
    var accounts: [ShopeeAccount] = []
    var dailyReports: [String: DailyReportRecord] = [:]
}

actor LocalStorage {
    private let fileURL: URL
    private var store: PersistedStore

    init() {
        let docsDir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        self.fileURL = docsDir.appendingPathComponent("shopee_aff_store.json")
        self.store = LocalStorage.loadFromDisk(url: fileURL)
    }

    private static func loadFromDisk(url: URL) -> PersistedStore {
        guard let data = try? Data(contentsOf: url),
              let decoded = try? JSONDecoder().decode(PersistedStore.self, from: data) else {
            return PersistedStore()
        }
        return decoded
    }

    private func persist() {
        let encoder = JSONEncoder()
        guard let data = try? encoder.encode(store) else { return }
        try? data.write(to: fileURL, options: [.atomic])
    }

    private func reportKey(accountId: Int64, reportDate: String) -> String {
        return "\(accountId)_\(reportDate)"
    }

    func getAllAccounts() -> [ShopeeAccount] {
        return store.accounts.sorted { $0.id < $1.id }
    }

    func getAccountById(_ accountId: Int64) -> ShopeeAccount? {
        return store.accounts.first { $0.id == accountId }
    }

    private func normalizedGroup(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? AccountGroups.defaultGroup : trimmed
    }

    @discardableResult
    func insertAccount(_ account: ShopeeAccount) -> Int64 {
        let targetGroup = normalizedGroup(account.groupName)
        if let existingIndex = store.accounts.firstIndex(where: {
            $0.name == account.name && $0.region == account.region && normalizedGroup($0.groupName) == targetGroup
        }) {
            let existing = store.accounts[existingIndex]
            var updated = account
            updated.id = existing.id
            updated.groupName = targetGroup
            if updated.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                updated.cookieOrToken = existing.cookieOrToken
            }
            if updated.loginUsername.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                updated.loginUsername = existing.loginUsername
            }
            if updated.loginPassword.isEmpty {
                updated.loginPassword = existing.loginPassword
            }
            if updated.videoCount == nil {
                updated.videoCount = existing.videoCount
            }
            store.accounts[existingIndex] = updated
            persist()
            return existing.id
        } else {
            let newId = store.nextAccountId
            store.nextAccountId += 1
            var inserted = account
            inserted.id = newId
            inserted.groupName = targetGroup
            store.accounts.append(inserted)
            persist()
            return newId
        }
    }

    func insertAccountsBatch(_ accounts: [ShopeeAccount]) -> Int {
        guard !accounts.isEmpty else { return 0 }
        var keyToIndex: [String: Int] = [:]
        keyToIndex.reserveCapacity(store.accounts.count + accounts.count)
        for (idx, acc) in store.accounts.enumerated() {
            let k = "\(acc.name)|\(acc.region.rawValue)|\(normalizedGroup(acc.groupName))"
            keyToIndex[k] = idx
        }

        var processed = 0
        for account in accounts {
            let targetGroup = normalizedGroup(account.groupName)
            let k = "\(account.name)|\(account.region.rawValue)|\(targetGroup)"
            if let existingIndex = keyToIndex[k] {
                let existing = store.accounts[existingIndex]
                var updated = account
                updated.id = existing.id
                updated.groupName = targetGroup
                if updated.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    updated.cookieOrToken = existing.cookieOrToken
                }
                if updated.loginUsername.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    updated.loginUsername = existing.loginUsername
                }
                if updated.loginPassword.isEmpty {
                    updated.loginPassword = existing.loginPassword
                }
                if updated.videoCount == nil {
                    updated.videoCount = existing.videoCount
                }
                store.accounts[existingIndex] = updated
            } else {
                let newId = store.nextAccountId
                store.nextAccountId += 1
                var inserted = account
                inserted.id = newId
                inserted.groupName = targetGroup
                keyToIndex[k] = store.accounts.count
                store.accounts.append(inserted)
            }
            processed += 1
        }
        persist()
        return processed
    }

    /// Single-pass atomic backup restore: merges accounts + non-zero reports and persists ONCE.
    func restoreFullBackup(
        accounts: [ShopeeAccount],
        rawReports: [(accountKey: String, reportDate: String, commission: Int64, clicks: Int, orders: Int, itemsSold: Int)]
    ) -> (accountsCount: Int, reportsCount: Int) {
        var keyToIndex: [String: Int] = [:]
        keyToIndex.reserveCapacity(store.accounts.count + accounts.count)
        for (idx, acc) in store.accounts.enumerated() {
            let k = "\(acc.name)|\(acc.region.rawValue)|\(normalizedGroup(acc.groupName))"
            keyToIndex[k] = idx
        }

        var accProcessed = 0
        for account in accounts {
            let targetGroup = normalizedGroup(account.groupName)
            let k = "\(account.name)|\(account.region.rawValue)|\(targetGroup)"
            if let existingIndex = keyToIndex[k] {
                let existing = store.accounts[existingIndex]
                var updated = account
                updated.id = existing.id
                updated.groupName = targetGroup
                if updated.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    updated.cookieOrToken = existing.cookieOrToken
                }
                if updated.loginUsername.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    updated.loginUsername = existing.loginUsername
                }
                if updated.loginPassword.isEmpty {
                    updated.loginPassword = existing.loginPassword
                }
                if updated.videoCount == nil {
                    updated.videoCount = existing.videoCount
                }
                store.accounts[existingIndex] = updated
            } else {
                let newId = store.nextAccountId
                store.nextAccountId += 1
                var inserted = account
                inserted.id = newId
                inserted.groupName = targetGroup
                keyToIndex[k] = store.accounts.count
                store.accounts.append(inserted)
            }
            accProcessed += 1
        }

        var repSaved = 0
        for r in rawReports {
            guard !r.reportDate.isEmpty, let idx = keyToIndex[r.accountKey] else { continue }
            let accId = store.accounts[idx].id
            let key = reportKey(accountId: accId, reportDate: r.reportDate)
            store.dailyReports[key] = DailyReportRecord(
                accountId: accId,
                reportDate: r.reportDate,
                totalCommission: r.commission,
                clickCount: r.clicks,
                orderCount: r.orders,
                itemsSold: r.itemsSold
            )
            repSaved += 1
        }

        persist()
        return (accProcessed, repSaved)
    }

    func updateAccount(_ account: ShopeeAccount) {
        if let index = store.accounts.firstIndex(where: { $0.id == account.id }) {
            var updated = account
            updated.groupName = normalizedGroup(account.groupName)
            if updated.videoCount == nil {
                updated.videoCount = store.accounts[index].videoCount
            }
            store.accounts[index] = updated
            persist()
        }
    }

    func renameGroup(oldName: String, newName: String) -> Int {
        let oldTrim = oldName.trimmingCharacters(in: .whitespacesAndNewlines)
        let newTrim = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !oldTrim.isEmpty, !newTrim.isEmpty, oldTrim != newTrim else { return 0 }
        var changed = 0
        for idx in store.accounts.indices {
            if normalizedGroup(store.accounts[idx].groupName) == oldTrim {
                store.accounts[idx].groupName = newTrim
                changed += 1
            }
        }
        if changed > 0 { persist() }
        return changed
    }

    func deleteGroupMoveToTarget(_ groupName: String, fallbackGroup: String) -> Int {
        let trimmed = groupName.trimmingCharacters(in: .whitespacesAndNewlines)
        let target = normalizedGroup(fallbackGroup)
        guard !trimmed.isEmpty, trimmed != target else { return 0 }
        return renameGroup(oldName: trimmed, newName: target)
    }

    func moveAccountsToGroup(_ accountIds: Set<Int64>, targetGroup: String) -> Int {
        guard !accountIds.isEmpty else { return 0 }
        let cleanGroup = normalizedGroup(targetGroup)
        var moved = 0
        for idx in store.accounts.indices {
            if accountIds.contains(store.accounts[idx].id) {
                store.accounts[idx].groupName = cleanGroup
                moved += 1
            }
        }
        if moved > 0 { persist() }
        return moved
    }

    func deleteAccountsBatch(_ accountIds: Set<Int64>) -> Int {
        guard !accountIds.isEmpty else { return 0 }
        let before = store.accounts.count
        store.accounts.removeAll { accountIds.contains($0.id) }
        let deleted = before - store.accounts.count
        store.dailyReports = store.dailyReports.filter { !accountIds.contains($0.value.accountId) }
        if deleted > 0 { persist() }
        return deleted
    }

    func updateAccountCookie(accountId: Int64, newCookie: String) {
        if let index = store.accounts.firstIndex(where: { $0.id == accountId }) {
            store.accounts[index].cookieOrToken = newCookie
            store.accounts[index].status = "Hoạt động"
            persist()
        }
    }

    /// Batch-update ONLY loginUsername & loginPassword by account ID.
    /// Never alters existing cookies, region, videoCount, or daily reports.
    func updateAccountCredentialsBatch(_ updates: [(accountId: Int64, username: String, password: String)]) -> Int {
        guard !updates.isEmpty else { return 0 }
        var indexById: [Int64: Int] = [:]
        indexById.reserveCapacity(store.accounts.count)
        for (idx, acc) in store.accounts.enumerated() {
            indexById[acc.id] = idx
        }
        var updated = 0
        for item in updates {
            if let idx = indexById[item.accountId] {
                store.accounts[idx].loginUsername = item.username
                store.accounts[idx].loginPassword = item.password
                updated += 1
            }
        }
        if updated > 0 {
            persist()
        }
        return updated
    }

    func updateAccountVideoCount(accountId: Int64, videoCount: Int) {
        if let index = store.accounts.firstIndex(where: { $0.id == accountId }) {
            if store.accounts[index].videoCount != videoCount {
                store.accounts[index].videoCount = videoCount
                persist()
            }
        }
    }

    func deleteAccount(accountId: Int64) {
        store.accounts.removeAll { $0.id == accountId }
        store.dailyReports = store.dailyReports.filter { $0.value.accountId != accountId }
        persist()
    }

    func getDailyReport(
        accountId: Int64,
        accountName: String,
        currencySymbol: String,
        reportDate: String
    ) -> AccountCommissionDetail? {
        let key = reportKey(accountId: accountId, reportDate: reportDate)
        guard let record = store.dailyReports[key] else { return nil }
        return AccountCommissionDetail(
            accountId: accountId,
            accountName: accountName,
            reportDate: reportDate,
            totalCommission: record.totalCommission,
            currencySymbol: currencySymbol,
            reconciledPayment: 0,
            clickCount: record.clickCount,
            orderCount: record.orderCount,
            itemsSoldCount: record.itemsSold,
            status: "Thành công"
        )
    }

    func saveDailyReport(
        accountId: Int64,
        reportDate: String,
        commission: Int64,
        clicks: Int,
        orders: Int,
        itemsSold: Int = 0
    ) {
        let key = reportKey(accountId: accountId, reportDate: reportDate)
        store.dailyReports[key] = DailyReportRecord(
            accountId: accountId,
            reportDate: reportDate,
            totalCommission: commission,
            clickCount: clicks,
            orderCount: orders,
            itemsSold: itemsSold
        )
        persist()
    }

    func getAllDailyReports() -> [DailyReportRecord] {
        return Array(store.dailyReports.values)
    }

    func saveDailyReportsBatch(_ records: [DailyReportRecord]) -> Int {
        guard !records.isEmpty else { return 0 }
        var saved = 0
        for rec in records {
            guard !rec.reportDate.isEmpty else { continue }
            let key = reportKey(accountId: rec.accountId, reportDate: rec.reportDate)
            store.dailyReports[key] = rec
            saved += 1
        }
        if saved > 0 { persist() }
        return saved
    }

    func updateDailyReportClicks(accountId: Int64, reportDate: String, clicks: Int) {
        let key = reportKey(accountId: accountId, reportDate: reportDate)
        if let prev = store.dailyReports[key] {
            store.dailyReports[key] = DailyReportRecord(
                accountId: prev.accountId,
                reportDate: prev.reportDate,
                totalCommission: prev.totalCommission,
                clickCount: clicks,
                orderCount: prev.orderCount,
                itemsSold: prev.itemsSold
            )
            persist()
        } else if clicks > 0 {
            saveDailyReport(accountId: accountId, reportDate: reportDate, commission: 0, clicks: clicks, orders: 0)
        }
    }
}
