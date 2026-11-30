import Foundation
import SwiftUI
import UniformTypeIdentifiers

enum ShopeeRegion: String, CaseIterable, Codable, Identifiable, Hashable {
    case VN
    case PH
    case ID
    case MY

    var id: String { rawValue }
    var code: String { rawValue }

    var displayName: String {
        switch self {
        case .VN: return "Việt Nam 🇻🇳"
        case .PH: return "Philippines 🇵🇭"
        case .ID: return "Indonesia 🇮🇩"
        case .MY: return "Malaysia 🇲🇾"
        }
    }

    var shortFilterLabel: String {
        switch self {
        case .VN: return "🇻🇳 VN"
        case .PH: return "🇵🇭 PH"
        case .ID: return "🇮🇩 ID"
        case .MY: return "🇲🇾 MY"
        }
    }

    var flagEmoji: String {
        switch self {
        case .VN: return "🇻🇳"
        case .PH: return "🇵🇭"
        case .ID: return "🇮🇩"
        case .MY: return "🇲🇾"
        }
    }

    var affiliateDomain: String {
        switch self {
        case .VN: return "affiliate.shopee.vn"
        case .PH: return "affiliate.shopee.ph"
        case .ID: return "affiliate.shopee.co.id"
        case .MY: return "affiliate.shopee.com.my"
        }
    }

    var mainDomain: String {
        switch self {
        case .VN: return "shopee.vn"
        case .PH: return "shopee.ph"
        case .ID: return "shopee.co.id"
        case .MY: return "shopee.com.my"
        }
    }

    var currencySymbol: String {
        switch self {
        case .VN: return "VNĐ"
        case .PH: return "₱"
        case .ID: return "Rp"
        case .MY: return "RM"
        }
    }

    var languageCode: String {
        switch self {
        case .VN: return "vi"
        case .PH: return "en"
        case .ID: return "id"
        case .MY: return "en"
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
    var region: ShopeeRegion = .VN
    var appId: String = ""
    var appSecret: String = ""
    var authType: AuthType = .COOKIE
    var status: String = "Hoạt động"
    var lastUpdated: String = ""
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
