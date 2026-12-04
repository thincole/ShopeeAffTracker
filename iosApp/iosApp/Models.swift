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

struct ShopeeAccount: Identifiable, Codable, Equatable, Hashable {
    var id: Int64 = 0
    var name: String
    var cookieOrToken: String
    var region: ShopeeRegion = .vn
    var appId: String = ""
    var appSecret: String = ""
    var authType: AuthType = .COOKIE
    var status: String = "Hoạt động"
    var lastUpdated: String = ""
    var videoCount: Int? = nil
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
