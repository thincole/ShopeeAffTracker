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
    MY("MY", "Malaysia 🇲🇾", "🇲🇾", "affiliate.shopee.com.my", "shopee.com.my", "creator.shopee.com.my", "sv.shopee.com.my", "com.shopee.my", "com.my", "+0800", "RM", "en"),
    TH("TH", "Thái Lan 🇹🇭", "🇹🇭", "affiliate.shopee.co.th", "shopee.co.th", "creator.shopee.co.th", "sv.shopee.co.th", "com.shopee.th", "co.th", "+0700", "฿", "th")
}

object AccountGroups {
    const val ALL_FILTER = "__ALL__"
    const val DEFAULT_GROUP = "Mặc định"
}

enum class AccountSortOrder(val label: String) {
    DEFAULT("Mặc định"),
    COMMISSION_DESC("Hoa hồng ↓"),
    ORDERS_DESC("Đơn ↓"),
    DIE_FIRST("Die lên đầu"),
    NAME_ASC("Tên A→Z")
}

data class LiveExchangeRateResult(
    val success: Boolean,
    val phRateVnd: Double = 0.0,
    val idRateVnd: Double = 0.0,
    val myRateVnd: Double = 0.0,
    val thRateVnd: Double = 0.0,
    val message: String = ""
)

data class ShopeeAccount(
    val id: Long = 0,
    val name: String,
    val cookieOrToken: String,
    val region: ShopeeRegion = ShopeeRegion.VN,
    val groupName: String = AccountGroups.DEFAULT_GROUP,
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
    val onlyExisting: Boolean = true,
    val codeCol: String = "",
    val vnCol: String = "",
    val phCol: String = "",
    val idCol: String = "",
    val myCol: String = "",
    val thCol: String = ""
) {
    companion object {
        const val DEFAULT_GOOGLE_SHEET_URL =
            "https://docs.google.com/spreadsheets/d/1Pmw5BR0kKu0SQdhp7AOCt9dD8j6BgMUyzK-JFki4848/edit?gid=664034367#gid=664034367"

        fun normalizeColumnInput(raw: String): String {
            var s = raw.trim().uppercase(java.util.Locale.US)
            for (prefix in listOf("CỘT", "COT", "COL")) {
                if (s.startsWith(prefix) && s.length > prefix.length) {
                    val sep = s[prefix.length]
                    if (sep == ' ' || sep == ':' || sep == '.' || sep == '-' || sep == '_') {
                        s = s.substring(prefix.length).trimStart(' ', ':', '.', '-', '_')
                    }
                }
            }
            val cleaned = buildString {
                for (ch in s) {
                    if ((ch in 'A'..'Z') || (ch in '0'..'9')) append(ch)
                }
            }
            return cleaned.take(4)
        }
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

data class FinanceSettingsConfig(
    val sharePercent: Double = 63.0,
    val phRateVnd: Double = 446.0,
    val idRateVnd: Double = 1.56,
    val myRateVnd: Double = 6918.0,
    val thRateVnd: Double = 842.0
) {
    fun rateFor(region: ShopeeRegion): Double = when (region) {
        ShopeeRegion.VN -> 1.0
        ShopeeRegion.PH -> phRateVnd
        ShopeeRegion.ID -> idRateVnd
        ShopeeRegion.MY -> myRateVnd
        ShopeeRegion.TH -> thRateVnd
    }

    fun grossVnd(localAmount: Long, region: ShopeeRegion): Long {
        if (localAmount <= 0L) return 0L
        return kotlin.math.round(localAmount.toDouble() * rateFor(region)).toLong()
    }

    fun netVnd(localAmount: Long, region: ShopeeRegion): Long {
        if (localAmount <= 0L) return 0L
        return kotlin.math.round(localAmount.toDouble() * rateFor(region) * (sharePercent / 100.0)).toLong()
    }

    fun formattedSharePercent(): String {
        return if (sharePercent % 1.0 == 0.0) {
            "${sharePercent.toInt()}%"
        } else {
            String.format(java.util.Locale.US, "%.1f%%", sharePercent)
        }
    }

    fun formattedRate(region: ShopeeRegion): String {
        val r = rateFor(region)
        return if (r % 1.0 == 0.0) {
            java.text.DecimalFormat("#,###").format(r.toLong()).replace(',', '.')
        } else {
            String.format(java.util.Locale.US, "%.2f", r).trimEnd('0').trimEnd('.')
        }
    }
}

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
