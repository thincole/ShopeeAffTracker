package com.example.shopeeafftracker.data.model

enum class ShopeeRegion(
    val code: String,
    val displayName: String,
    val flagEmoji: String,
    val affiliateDomain: String,
    val mainDomain: String,
    val creatorDomain: String,
    val svDomain: String,
    val appId: String,
    val domainSuffix: String,
    val timezoneOffset: String,
    val currencySymbol: String,
    val languageCode: String
) {
    VN("VN", "Việt Nam 🇻🇳", "🇻🇳", "affiliate.shopee.vn", "shopee.vn", "creator.shopee.vn", "sv.shopee.vn", "com.shopee.vn", "vn", "+0700", "VNĐ", "vi"),
    PH("PH", "Philippines 🇵🇭", "🇵🇭", "affiliate.shopee.ph", "shopee.ph", "creator.shopee.ph", "sv.shopee.ph", "com.shopee.ph", "ph", "+0800", "₱", "en"),
    ID("ID", "Indonesia 🇮🇩", "🇮🇩", "affiliate.shopee.co.id", "shopee.co.id", "creator.shopee.co.id", "sv.shopee.co.id", "com.shopee.id", "co.id", "+0700", "Rp", "id"),
    MY("MY", "Malaysia 🇲🇾", "🇲🇾", "affiliate.shopee.com.my", "shopee.com.my", "creator.shopee.com.my", "sv.shopee.com.my", "com.shopee.my", "com.my", "+0800", "RM", "en")
}

data class ShopeeAccount(
    val id: Long = 0,
    val name: String,
    val cookieOrToken: String,
    val region: ShopeeRegion = ShopeeRegion.VN,
    val loginUsername: String = "",
    val loginPassword: String = "",
    val appId: String = "",
    val appSecret: String = "",
    val authType: AuthType = AuthType.COOKIE,
    val status: String = "Hoạt động",
    val lastUpdated: String = "",
    val manualCommission: Long? = null,
    val manualClicks: Int? = null,
    val manualOrders: Int? = null,
    val videoCount: Int? = null
) {
    val hasCredentials: Boolean
        get() = loginUsername.isNotBlank() && loginPassword.isNotBlank()
}

data class PhoneSignConfig(
    val enabled: Boolean = true,
    val baseUrl: String = "https://sign.aptm.io.vn",
    val apiKey: String = "ThinAPTM"
)

data class SilentRefreshResult(
    val success: Boolean,
    val updatedCookie: String? = null,
    val message: String = ""
)

data class GoogleSheetSyncConfig(
    val sheetUrl: String = DEFAULT_GOOGLE_SHEET_URL,
    val defaultPassword: String = "",
    val onlyExisting: Boolean = true
) {
    companion object {
        const val DEFAULT_GOOGLE_SHEET_URL =
            "https://docs.google.com/spreadsheets/d/1Pmw5BR0kKu0SQdhp7AOCt9dD8j6BgMUyzK-JFki4848/edit?gid=664034367#gid=664034367"
    }
}

data class GoogleSheetSyncResult(
    val success: Boolean,
    val matchedCount: Int = 0,
    val insertedCount: Int = 0,
    val skippedCount: Int = 0,
    val detectedPassword: String = "",
    val message: String = ""
)

enum class AuthType {
    COOKIE, OPEN_API, MANUAL
}

enum class ReportMode {
    HOA_HONG, CONVERSION
}

data class AccountCommissionDetail(
    val accountId: Long,
    val accountName: String,
    val reportDate: String,
    val totalCommission: Long,
    val currencySymbol: String = "VNĐ",
    val reconciledPayment: Long = 0,
    val clickCount: Int = 0,
    val orderCount: Int = 0,
    val itemsSoldCount: Int = 0,
    val videoCount: Int? = null,
    val status: String = "Thành công",
    val errorMessage: String = ""
)

data class SummaryCommissionReport(
    val reportDate: String,
    val totalCommission: Long,
    val reconciledPayment: Long,
    val receivedPayment: Long,
    val totalAccounts: Int,
    val lastUpdatedTime: String,
    val isPaymentLoading: Boolean = false,
    val accountDetails: List<AccountCommissionDetail> = emptyList()
)
