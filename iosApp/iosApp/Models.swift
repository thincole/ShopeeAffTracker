import Foundation
import SwiftUI
import UniformTypeIdentifiers

enum ShopeeRegion: String, CaseIterable, Codable, Identifiable, Hashable {
    case vn = "VN"
    case ph = "PH"
    case indonesia = "ID"
    case my = "MY"
    case th = "TH"

    var id: String { rawValue }
    var code: String { rawValue }

    var displayName: String {
        switch self {
        case .vn: return "Việt Nam 🇻🇳"
        case .ph: return "Philippines 🇵🇭"
        case .indonesia: return "Indonesia 🇮🇩"
        case .my: return "Malaysia 🇲🇾"
        case .th: return "Thái Lan 🇹🇭"
        }
    }

    var shortFilterLabel: String {
        switch self {
        case .vn: return "🇻🇳 VN"
        case .ph: return "🇵🇭 PH"
        case .indonesia: return "🇮🇩 ID"
        case .my: return "🇲🇾 MY"
        case .th: return "🇹🇭 TH"
        }
    }

    var flagEmoji: String {
        switch self {
        case .vn: return "🇻🇳"
        case .ph: return "🇵🇭"
        case .indonesia: return "🇮🇩"
        case .my: return "🇲🇾"
        case .th: return "🇹🇭"
        }
    }

    var affiliateDomain: String {
        switch self {
        case .vn: return "affiliate.shopee.vn"
        case .ph: return "affiliate.shopee.ph"
        case .indonesia: return "affiliate.shopee.co.id"
        case .my: return "affiliate.shopee.com.my"
        case .th: return "affiliate.shopee.co.th"
        }
    }

    var mainDomain: String {
        switch self {
        case .vn: return "shopee.vn"
        case .ph: return "shopee.ph"
        case .indonesia: return "shopee.co.id"
        case .my: return "shopee.com.my"
        case .th: return "shopee.co.th"
        }
    }

    var creatorDomain: String {
        switch self {
        case .vn: return "creator.shopee.vn"
        case .ph: return "creator.shopee.ph"
        case .indonesia: return "creator.shopee.co.id"
        case .my: return "creator.shopee.com.my"
        case .th: return "creator.shopee.co.th"
        }
    }

    var svDomain: String {
        switch self {
        case .vn: return "sv.shopee.vn"
        case .ph: return "sv.shopee.ph"
        case .indonesia: return "sv.shopee.co.id"
        case .my: return "sv.shopee.com.my"
        case .th: return "sv.shopee.co.th"
        }
    }

    var appId: String {
        switch self {
        case .vn: return "com.shopee.vn"
        case .ph: return "com.shopee.ph"
        case .indonesia: return "com.shopee.id"
        case .my: return "com.shopee.my"
        case .th: return "com.shopee.th"
        }
    }

    var domainSuffix: String {
        switch self {
        case .vn: return "vn"
        case .ph: return "ph"
        case .indonesia: return "co.id"
        case .my: return "com.my"
        case .th: return "co.th"
        }
    }

    var timezoneOffset: String {
        switch self {
        case .vn, .indonesia, .th: return "+0700"
        case .ph, .my: return "+0800"
        }
    }

    var timezoneSeconds: Int {
        switch self {
        case .vn, .indonesia, .th: return 7 * 3600
        case .ph, .my: return 8 * 3600
        }
    }

    var currencySymbol: String {
        switch self {
        case .vn: return "VNĐ"
        case .ph: return "₱"
        case .indonesia: return "Rp"
        case .my: return "RM"
        case .th: return "฿"
        }
    }

    var languageCode: String {
        switch self {
        case .vn: return "vi"
        case .ph: return "en"
        case .indonesia: return "id"
        case .my: return "en"
        case .th: return "th"
        }
    }
}

enum AuthType: String, Codable, Hashable {
    case COOKIE
    case OPEN_API
    case MANUAL
}

enum ReportMode: String, Codable, Hashable {
    case HOA_HONG
    case CONVERSION
}

struct PhoneSignConfig: Equatable {
    var enabled: Bool = true
    var baseUrl: String = "https://sign.aptm.io.vn"
    var apiKey: String = "ThinAPTM"
}

enum PhoneSignPrefs {
    private static let keyEnabled = "phonesign_enabled"
    private static let keyUrl = "phonesign_url"
    private static let keyApiKey = "phonesign_api_key"

    static func load() -> PhoneSignConfig {
        let ud = UserDefaults.standard
        let enabled = ud.object(forKey: keyEnabled) == nil ? true : ud.bool(forKey: keyEnabled)
        let url = (ud.string(forKey: keyUrl) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let apiKey = (ud.string(forKey: keyApiKey) ?? "ThinAPTM").trimmingCharacters(in: .whitespacesAndNewlines)
        return PhoneSignConfig(
            enabled: enabled,
            baseUrl: url.isEmpty ? "https://sign.aptm.io.vn" : url,
            apiKey: apiKey
        )
    }

    static func save(_ config: PhoneSignConfig) {
        let ud = UserDefaults.standard
        ud.set(config.enabled, forKey: keyEnabled)
        ud.set(config.baseUrl.trimmingCharacters(in: .whitespacesAndNewlines), forKey: keyUrl)
        ud.set(config.apiKey.trimmingCharacters(in: .whitespacesAndNewlines), forKey: keyApiKey)
    }
}

struct SilentRefreshResult {
    let success: Bool
    let updatedCookie: String?
    let message: String
}

enum AccountGroups {
    static let allFilter = "__ALL__"
    static let defaultGroup = "Mặc định"
}

enum AccountSortOrder: String, CaseIterable, Identifiable {
    case `default` = "Mặc định"
    case commissionDesc = "Hoa hồng ↓"
    case ordersDesc = "Đơn ↓"
    case dieFirst = "Die lên đầu"
    case nameAsc = "Tên A→Z"

    var id: String { rawValue }
    var label: String { rawValue }
}

struct LiveExchangeRateResult {
    let success: Bool
    let phRateVnd: Double
    let idRateVnd: Double
    let myRateVnd: Double
    let thRateVnd: Double
    let message: String
}

enum GroupPrefs {
    private static let keySavedGroups = "saved_account_groups_v1"

    static func load() -> [String] {
        let raw = UserDefaults.standard.string(forKey: keySavedGroups) ?? ""
        var list: [String] = []
        var seen: Set<String> = []
        for part in raw.components(separatedBy: "\n") {
            let trimmed = part.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && trimmed != AccountGroups.allFilter && !seen.contains(trimmed) {
                seen.insert(trimmed)
                list.append(trimmed)
            }
        }
        return list.isEmpty ? [AccountGroups.defaultGroup] : list
    }

    static func save(_ groups: [String]) {
        var cleaned: [String] = []
        var seen: Set<String> = []
        for raw in groups {
            let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && trimmed != AccountGroups.allFilter && !seen.contains(trimmed) {
                seen.insert(trimmed)
                cleaned.append(trimmed)
            }
        }
        if cleaned.isEmpty { cleaned = [AccountGroups.defaultGroup] }
        UserDefaults.standard.set(cleaned.joined(separator: "\n"), forKey: keySavedGroups)
    }
}

struct GoogleSheetSyncConfig: Equatable {
    static let defaultSheetUrl =
        "https://docs.google.com/spreadsheets/d/1Pmw5BR0kKu0SQdhp7AOCt9dD8j6BgMUyzK-JFki4848/edit?gid=664034367#gid=664034367"

    var sheetUrl: String = GoogleSheetSyncConfig.defaultSheetUrl
    var defaultPassword: String = ""
    var onlyExisting: Bool = true
    var codeCol: String = ""
    var vnCol: String = ""
    var phCol: String = ""
    var idCol: String = ""
    var myCol: String = ""
    var thCol: String = ""

    static func normalizeColumnInput(_ raw: String) -> String {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        let prefixes = ["CỘT", "COT", "COL"]
        let seps: Set<Character> = [" ", ":", ".", "-", "_"]
        let trimSet = CharacterSet(charactersIn: " :.-_")
        for prefix in prefixes {
            if s.hasPrefix(prefix), s.count > prefix.count {
                let nextIdx = s.index(s.startIndex, offsetBy: prefix.count)
                if seps.contains(s[nextIdx]) {
                    s = String(s.dropFirst(prefix.count)).trimmingCharacters(in: trimSet)
                }
            }
        }
        var out = ""
        for scalar in s.unicodeScalars {
            let v = scalar.value
            let isUpper = (v >= 65 && v <= 90)
            let isDigit = (v >= 48 && v <= 57)
            if isUpper || isDigit {
                out.unicodeScalars.append(scalar)
                if out.count >= 4 { break }
            }
        }
        return out
    }
}

enum GoogleSheetPrefs {
    private static let keyUrl = "gsheet_url"
    private static let keyPass = "gsheet_default_pass"
    private static let keyOnlyExisting = "gsheet_only_existing"
    private static let keyColCode = "gsheet_col_code"
    private static let keyColVn = "gsheet_col_vn"
    private static let keyColPh = "gsheet_col_ph"
    private static let keyColId = "gsheet_col_id"
    private static let keyColMy = "gsheet_col_my"
    private static let keyColTh = "gsheet_col_th"

    private static func groupSuffix(_ groupKey: String?) -> String {
        let trimmed = (groupKey ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed == AccountGroups.allFilter || trimmed == AccountGroups.defaultGroup {
            return ""
        }
        return "_g_\(trimmed)"
    }

    static func load(groupKey: String? = nil) -> GoogleSheetSyncConfig {
        let ud = UserDefaults.standard
        let suffix = groupSuffix(groupKey)
        let fallbackUrlRaw = (ud.string(forKey: keyUrl) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let fallbackUrl = fallbackUrlRaw.isEmpty ? GoogleSheetSyncConfig.defaultSheetUrl : fallbackUrlRaw
        let fallbackPass = (ud.string(forKey: keyPass) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)

        let savedUrl: String
        if !suffix.isEmpty, let specific = ud.string(forKey: "\(keyUrl)\(suffix)")?.trimmingCharacters(in: .whitespacesAndNewlines), !specific.isEmpty {
            savedUrl = specific
        } else {
            savedUrl = fallbackUrl
        }

        let savedPass: String
        if !suffix.isEmpty, ud.object(forKey: "\(keyPass)\(suffix)") != nil {
            savedPass = (ud.string(forKey: "\(keyPass)\(suffix)") ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        } else {
            savedPass = fallbackPass
        }

        let onlyExisting: Bool
        if !suffix.isEmpty, ud.object(forKey: "\(keyOnlyExisting)\(suffix)") != nil {
            onlyExisting = ud.bool(forKey: "\(keyOnlyExisting)\(suffix)")
        } else {
            onlyExisting = ud.object(forKey: keyOnlyExisting) == nil ? true : ud.bool(forKey: keyOnlyExisting)
        }

        func readCol(_ baseKey: String) -> String {
            let fallbackVal = ud.string(forKey: baseKey) ?? ""
            let raw: String
            if !suffix.isEmpty, ud.object(forKey: "\(baseKey)\(suffix)") != nil {
                raw = ud.string(forKey: "\(baseKey)\(suffix)") ?? fallbackVal
            } else {
                raw = fallbackVal
            }
            return GoogleSheetSyncConfig.normalizeColumnInput(raw)
        }

        return GoogleSheetSyncConfig(
            sheetUrl: savedUrl,
            defaultPassword: savedPass,
            onlyExisting: onlyExisting,
            codeCol: readCol(keyColCode),
            vnCol: readCol(keyColVn),
            phCol: readCol(keyColPh),
            idCol: readCol(keyColId),
            myCol: readCol(keyColMy),
            thCol: readCol(keyColTh)
        )
    }

    static func save(_ config: GoogleSheetSyncConfig, groupKey: String? = nil) {
        let ud = UserDefaults.standard
        let suffix = groupSuffix(groupKey)
        ud.set(config.sheetUrl.trimmingCharacters(in: .whitespacesAndNewlines), forKey: "\(keyUrl)\(suffix)")
        ud.set(config.defaultPassword.trimmingCharacters(in: .whitespacesAndNewlines), forKey: "\(keyPass)\(suffix)")
        ud.set(config.onlyExisting, forKey: "\(keyOnlyExisting)\(suffix)")
        ud.set(GoogleSheetSyncConfig.normalizeColumnInput(config.codeCol), forKey: "\(keyColCode)\(suffix)")
        ud.set(GoogleSheetSyncConfig.normalizeColumnInput(config.vnCol), forKey: "\(keyColVn)\(suffix)")
        ud.set(GoogleSheetSyncConfig.normalizeColumnInput(config.phCol), forKey: "\(keyColPh)\(suffix)")
        ud.set(GoogleSheetSyncConfig.normalizeColumnInput(config.idCol), forKey: "\(keyColId)\(suffix)")
        ud.set(GoogleSheetSyncConfig.normalizeColumnInput(config.myCol), forKey: "\(keyColMy)\(suffix)")
        ud.set(GoogleSheetSyncConfig.normalizeColumnInput(config.thCol), forKey: "\(keyColTh)\(suffix)")
    }
}

struct GoogleSheetSyncResult {
    let success: Bool
    let matchedCount: Int
    let insertedCount: Int
    let skippedCount: Int
    let detectedPassword: String
    let message: String
}

struct SheetCredentialRow {
    let code: String
    let usersByRegion: [ShopeeRegion: String]
    let affIdsByRegion: [ShopeeRegion: String]
}

struct SheetCredentialParseResult {
    let success: Bool
    let rows: [SheetCredentialRow]
    let defaultPassword: String
    var resolvedColumnsSummary: String = ""
    let errorMessage: String
}

struct FinanceSettingsConfig: Equatable {
    var sharePercent: Double = 63.0
    var phRateVnd: Double = 446.0
    var idRateVnd: Double = 1.56
    var myRateVnd: Double = 6918.0
    var thRateVnd: Double = 842.0

    func rateFor(_ region: ShopeeRegion) -> Double {
        switch region {
        case .vn: return 1.0
        case .ph: return phRateVnd
        case .indonesia: return idRateVnd
        case .my: return myRateVnd
        case .th: return thRateVnd
        }
    }

    func grossVnd(localAmount: Int64, region: ShopeeRegion) -> Int64 {
        guard localAmount > 0 else { return 0 }
        return Int64((Double(localAmount) * rateFor(region)).rounded())
    }

    func netVnd(localAmount: Int64, region: ShopeeRegion) -> Int64 {
        guard localAmount > 0 else { return 0 }
        return Int64((Double(localAmount) * rateFor(region) * (sharePercent / 100.0)).rounded())
    }

    var formattedSharePercent: String {
        if sharePercent.truncatingRemainder(dividingBy: 1.0) == 0 {
            return "\(Int(sharePercent))%"
        }
        return String(format: "%.1f%%", sharePercent)
    }

    func formattedRate(_ region: ShopeeRegion) -> String {
        let r = rateFor(region)
        if r.truncatingRemainder(dividingBy: 1.0) == 0 {
            return AppFormatters.formatDots(Int64(r))
        }
        var s = String(format: "%.2f", r)
        while s.hasSuffix("0") { s.removeLast() }
        if s.hasSuffix(".") { s.removeLast() }
        return s
    }
}

enum FinanceSettingsPrefs {
    private static let keyShare = "fin_share_percent"
    private static let keyPh = "fin_rate_ph"
    private static let keyId = "fin_rate_id"
    private static let keyMy = "fin_rate_my"
    private static let keyTh = "fin_rate_th"

    static func load() -> FinanceSettingsConfig {
        let ud = UserDefaults.standard
        func readDouble(_ key: String, default defVal: Double) -> Double {
            if let s = ud.string(forKey: key)?.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: ",", with: "."),
               let v = Double(s), v > 0 {
                return v
            }
            return defVal
        }
        let share = min(max(readDouble(keyShare, default: 63.0), 0.1), 100.0)
        return FinanceSettingsConfig(
            sharePercent: share,
            phRateVnd: readDouble(keyPh, default: 446.0),
            idRateVnd: readDouble(keyId, default: 1.56),
            myRateVnd: readDouble(keyMy, default: 6918.0),
            thRateVnd: readDouble(keyTh, default: 842.0)
        )
    }

    static func save(_ config: FinanceSettingsConfig) {
        let ud = UserDefaults.standard
        ud.set(String(config.sharePercent), forKey: keyShare)
        ud.set(String(config.phRateVnd), forKey: keyPh)
        ud.set(String(config.idRateVnd), forKey: keyId)
        ud.set(String(config.myRateVnd), forKey: keyMy)
        ud.set(String(config.thRateVnd), forKey: keyTh)
    }
}

struct ShopeeAccount: Identifiable, Codable, Equatable, Hashable {
    var id: Int64 = 0
    var name: String
    var cookieOrToken: String
    var region: ShopeeRegion = .vn
    var groupName: String = AccountGroups.defaultGroup
    var loginUsername: String = ""
    var loginPassword: String = ""
    var appId: String = ""
    var appSecret: String = ""
    var authType: AuthType = .COOKIE
    var status: String = "Hoạt động"
    var lastUpdated: String = ""
    var videoCount: Int? = nil

    var hasCredentials: Bool {
        !loginUsername.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        !loginPassword.isEmpty
    }

    enum CodingKeys: String, CodingKey {
        case id, name, cookieOrToken, region, groupName, loginUsername, loginPassword
        case appId, appSecret, authType, status, lastUpdated, videoCount
    }

    init(
        id: Int64 = 0,
        name: String,
        cookieOrToken: String,
        region: ShopeeRegion = .vn,
        groupName: String = AccountGroups.defaultGroup,
        loginUsername: String = "",
        loginPassword: String = "",
        appId: String = "",
        appSecret: String = "",
        authType: AuthType = .COOKIE,
        status: String = "Hoạt động",
        lastUpdated: String = "",
        videoCount: Int? = nil
    ) {
        self.id = id
        self.name = name
        self.cookieOrToken = cookieOrToken
        self.region = region
        let trimmedGrp = groupName.trimmingCharacters(in: .whitespacesAndNewlines)
        self.groupName = trimmedGrp.isEmpty ? AccountGroups.defaultGroup : trimmedGrp
        self.loginUsername = loginUsername
        self.loginPassword = loginPassword
        self.appId = appId
        self.appSecret = appSecret
        self.authType = authType
        self.status = status
        self.lastUpdated = lastUpdated
        self.videoCount = videoCount
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decodeIfPresent(Int64.self, forKey: .id) ?? 0
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        cookieOrToken = try c.decodeIfPresent(String.self, forKey: .cookieOrToken) ?? ""
        region = try c.decodeIfPresent(ShopeeRegion.self, forKey: .region) ?? .vn
        let rawGroup = (try c.decodeIfPresent(String.self, forKey: .groupName) ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        groupName = rawGroup.isEmpty ? AccountGroups.defaultGroup : rawGroup
        loginUsername = try c.decodeIfPresent(String.self, forKey: .loginUsername) ?? ""
        loginPassword = try c.decodeIfPresent(String.self, forKey: .loginPassword) ?? ""
        appId = try c.decodeIfPresent(String.self, forKey: .appId) ?? ""
        appSecret = try c.decodeIfPresent(String.self, forKey: .appSecret) ?? ""
        authType = try c.decodeIfPresent(AuthType.self, forKey: .authType) ?? .COOKIE
        status = try c.decodeIfPresent(String.self, forKey: .status) ?? "Hoạt động"
        lastUpdated = try c.decodeIfPresent(String.self, forKey: .lastUpdated) ?? ""
        videoCount = try c.decodeIfPresent(Int.self, forKey: .videoCount)
    }
}

struct AccountCommissionDetail: Identifiable, Equatable {
    var id: Int64 { accountId }
    let accountId: Int64
    let accountName: String
    let reportDate: String
    let totalCommission: Int64
    let currencySymbol: String
    let reconciledPayment: Int64
    let clickCount: Int
    let orderCount: Int
    let itemsSoldCount: Int
    let videoCount: Int?
    let status: String
    let errorMessage: String

    init(
        accountId: Int64,
        accountName: String,
        reportDate: String,
        totalCommission: Int64,
        currencySymbol: String = "VNĐ",
        reconciledPayment: Int64 = 0,
        clickCount: Int = 0,
        orderCount: Int = 0,
        itemsSoldCount: Int = 0,
        videoCount: Int? = nil,
        status: String = "Thành công",
        errorMessage: String = ""
    ) {
        self.accountId = accountId
        self.accountName = accountName
        self.reportDate = reportDate
        self.totalCommission = totalCommission
        self.currencySymbol = currencySymbol
        self.reconciledPayment = reconciledPayment
        self.clickCount = clickCount
        self.orderCount = orderCount
        self.itemsSoldCount = itemsSoldCount
        self.videoCount = videoCount
        self.status = status
        self.errorMessage = errorMessage
    }
}

struct SummaryCommissionReport: Equatable {
    let reportDate: String
    let totalCommission: Int64
    let reconciledPayment: Int64
    let receivedPayment: Int64
    let totalAccounts: Int
    let lastUpdatedTime: String
    let isPaymentLoading: Bool
    let accountDetails: [AccountCommissionDetail]
}

struct AccountMonthlyStats: Equatable {
    let monthLabel: String
    let dateRangeStr: String
    let totalCommission: Int64
    let totalOrders: Int
    let totalClicks: Int
    let currencySymbol: String
}

struct DailyReportRecord: Codable, Equatable {
    let accountId: Int64
    let reportDate: String
    let totalCommission: Int64
    let clickCount: Int
    let orderCount: Int
    let itemsSold: Int
}

struct ShopeeAccountsTextDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.plainText] }

    var text: String

    init(text: String = "") {
        self.text = text
    }

    init(configuration: ReadConfiguration) throws {
        if let data = configuration.file.regularFileContents,
           let content = String(data: data, encoding: .utf8) {
            text = content
        } else {
            text = ""
        }
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        let data = Data(text.utf8)
        return FileWrapper(regularFileWithContents: data)
    }
}

struct ShopeeBackupJsonDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.json, .plainText] }

    var text: String

    init(text: String = "{}") {
        self.text = text
    }

    init(configuration: ReadConfiguration) throws {
        if let data = configuration.file.regularFileContents,
           let content = String(data: data, encoding: .utf8) {
            text = content
        } else {
            text = "{}"
        }
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        let data = Data(text.utf8)
        return FileWrapper(regularFileWithContents: data)
    }
}
