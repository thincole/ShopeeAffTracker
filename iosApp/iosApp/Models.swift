import Foundation
import SwiftUI
import UniformTypeIdentifiers

enum ShopeeRegion: String, CaseIterable, Codable, Identifiable, Hashable {
    case vn = "VN"
    case ph = "PH"
    case indonesia = "ID"
    case my = "MY"

    var id: String { rawValue }
    var code: String { rawValue }

    var displayName: String {
        switch self {
        case .vn: return "Việt Nam 🇻🇳"
        case .ph: return "Philippines 🇵🇭"
        case .indonesia: return "Indonesia 🇮🇩"
        case .my: return "Malaysia 🇲🇾"
        }
    }

    var shortFilterLabel: String {
        switch self {
        case .vn: return "🇻🇳 VN"
        case .ph: return "🇵🇭 PH"
        case .indonesia: return "🇮🇩 ID"
        case .my: return "🇲🇾 MY"
        }
    }

    var flagEmoji: String {
        switch self {
        case .vn: return "🇻🇳"
        case .ph: return "🇵🇭"
        case .indonesia: return "🇮🇩"
        case .my: return "🇲🇾"
        }
    }

    var affiliateDomain: String {
        switch self {
        case .vn: return "affiliate.shopee.vn"
        case .ph: return "affiliate.shopee.ph"
        case .indonesia: return "affiliate.shopee.co.id"
        case .my: return "affiliate.shopee.com.my"
        }
    }

    var mainDomain: String {
        switch self {
        case .vn: return "shopee.vn"
        case .ph: return "shopee.ph"
        case .indonesia: return "shopee.co.id"
        case .my: return "shopee.com.my"
        }
    }

    var creatorDomain: String {
        switch self {
        case .vn: return "creator.shopee.vn"
        case .ph: return "creator.shopee.ph"
        case .indonesia: return "creator.shopee.co.id"
        case .my: return "creator.shopee.com.my"
        }
    }

    var svDomain: String {
        switch self {
        case .vn: return "sv.shopee.vn"
        case .ph: return "sv.shopee.ph"
        case .indonesia: return "sv.shopee.co.id"
        case .my: return "sv.shopee.com.my"
        }
    }

    var appId: String {
        switch self {
        case .vn: return "com.shopee.vn"
        case .ph: return "com.shopee.ph"
        case .indonesia: return "com.shopee.id"
        case .my: return "com.shopee.my"
        }
    }

    var domainSuffix: String {
        switch self {
        case .vn: return "vn"
        case .ph: return "ph"
        case .indonesia: return "co.id"
        case .my: return "com.my"
        }
    }

    var timezoneOffset: String {
        switch self {
        case .vn, .indonesia: return "+0700"
        case .ph, .my: return "+0800"
        }
    }

    var timezoneSeconds: Int {
        switch self {
        case .vn, .indonesia: return 7 * 3600
        case .ph, .my: return 8 * 3600
        }
    }

    var currencySymbol: String {
        switch self {
        case .vn: return "VNĐ"
        case .ph: return "₱"
        case .indonesia: return "Rp"
        case .my: return "RM"
        }
    }

    var languageCode: String {
        switch self {
        case .vn: return "vi"
        case .ph: return "en"
        case .indonesia: return "id"
        case .my: return "en"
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

struct GoogleSheetSyncConfig: Equatable {
    static let defaultSheetUrl =
        "https://docs.google.com/spreadsheets/d/1Pmw5BR0kKu0SQdhp7AOCt9dD8j6BgMUyzK-JFki4848/edit?gid=664034367#gid=664034367"

    var sheetUrl: String = GoogleSheetSyncConfig.defaultSheetUrl
    var defaultPassword: String = ""
    var onlyExisting: Bool = true
}

enum GoogleSheetPrefs {
    private static let keyUrl = "gsheet_url"
    private static let keyPass = "gsheet_default_pass"
    private static let keyOnlyExisting = "gsheet_only_existing"

    static func load() -> GoogleSheetSyncConfig {
        let ud = UserDefaults.standard
        let savedUrl = (ud.string(forKey: keyUrl) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let savedPass = (ud.string(forKey: keyPass) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let onlyExisting = ud.object(forKey: keyOnlyExisting) == nil ? true : ud.bool(forKey: keyOnlyExisting)
        return GoogleSheetSyncConfig(
            sheetUrl: savedUrl.isEmpty ? GoogleSheetSyncConfig.defaultSheetUrl : savedUrl,
            defaultPassword: savedPass,
            onlyExisting: onlyExisting
        )
    }

    static func save(_ config: GoogleSheetSyncConfig) {
        let ud = UserDefaults.standard
        ud.set(config.sheetUrl.trimmingCharacters(in: .whitespacesAndNewlines), forKey: keyUrl)
        ud.set(config.defaultPassword.trimmingCharacters(in: .whitespacesAndNewlines), forKey: keyPass)
        ud.set(config.onlyExisting, forKey: keyOnlyExisting)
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
}

struct SheetCredentialParseResult {
    let success: Bool
    let rows: [SheetCredentialRow]
    let defaultPassword: String
    let errorMessage: String
}

struct ShopeeAccount: Identifiable, Codable, Equatable, Hashable {
    var id: Int64 = 0
    var name: String
    var cookieOrToken: String
    var region: ShopeeRegion = .vn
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
        case id, name, cookieOrToken, region, loginUsername, loginPassword
        case appId, appSecret, authType, status, lastUpdated, videoCount
    }

    init(
        id: Int64 = 0,
        name: String,
        cookieOrToken: String,
        region: ShopeeRegion = .vn,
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
