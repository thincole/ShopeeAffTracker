package com.example.shopeeafftracker.data.remote

import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.ReportMode
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class ShopeeApiService {

    private val client = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12
        })
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val closedMonthVideoCache = ConcurrentHashMap<String, Int>()

    suspend fun fetchUserProfile(cookieStr: String, region: ShopeeRegion = ShopeeRegion.VN): String? = withContext(Dispatchers.IO) {
        try {
            val url = "https://${region.affiliateDomain}/api/v3/user/profile"
            val request = Request.Builder()
                .url(url)
                .addHeader("Cookie", cookieStr)
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
                .addHeader("X-Shopee-Language", region.languageCode)
                .addHeader("Referer", "https://${region.affiliateDomain}/dashboard/performance")
                .get()
                .build()

            val response = client.newCall(request).execute()
            val jsonStr = response.body?.string() ?: ""

            if (response.isSuccessful && jsonStr.isNotBlank()) {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                if (root.has("code") && root.get("code").asInt == 0 && root.has("data")) {
                    val data = root.getAsJsonObject("data")
                    val nickName = if (data.has("nick_name") && !data.get("nick_name").asString.isNullOrBlank()) {
                        data.get("nick_name").asString
                    } else if (data.has("shopee_user_name")) {
                        data.get("shopee_user_name").asString
                    } else {
                        "Shopee Account"
                    }
                    return@withContext nickName
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    suspend fun fetchPostedVideoCount(account: ShopeeAccount): Int? = withContext(Dispatchers.IO) {
        val cookie = account.cookieOrToken.trim()
        if (cookie.isBlank()) return@withContext null

        val region = account.region
        val identity = extractCookieIdentity(cookie)
        val (currentDay, monthEnds) = recentMonthEndDates(region, 24)

        var total = 0
        var zeroStreak = 0
        val batchSize = 4
        var idx = 0

        while (idx < monthEnds.size) {
            val batchEnd = minOf(idx + batchSize, monthEnds.size)
            val batchOffsets = (idx until batchEnd).toList()

            val batchResults = coroutineScope {
                batchOffsets.map { monthOffset ->
                    val endDate = monthEnds[monthOffset]
                    val canCache = (monthOffset >= 2) || (monthOffset == 1 && currentDay >= 3)
                    val cacheKey = "${region.code}|$identity|$endDate"

                    async {
                        if (canCache) {
                            val cached = closedMonthVideoCache[cacheKey]
                            if (cached != null) return@async monthOffset to cached
                        }
                        val fetched = fetchMonthlyVideoCountWithRetry(endDate, cookie, region)
                        if (fetched != null && canCache) {
                            closedMonthVideoCache[cacheKey] = fetched
                        }
                        monthOffset to fetched
                    }
                }.awaitAll().sortedBy { it.first }
            }

            for ((_, count) in batchResults) {
                if (count == null) {
                    // Abort on error so cached count is never overwritten with a partial sum
                    return@withContext null
                }
                total += count
                if (count == 0) {
                    zeroStreak += 1
                    val stopThreshold = if (total > 0) 3 else 6
                    if (zeroStreak >= stopThreshold) {
                        return@withContext total
                    }
                } else {
                    zeroStreak = 0
                }
            }

            idx = batchEnd
        }

        total
    }

    private fun extractCookieIdentity(cookie: String): String {
        for (part in cookie.split(';')) {
            val trimmed = part.trim()
            if (trimmed.startsWith("SPC_U=")) {
                val uid = trimmed.substringAfter("SPC_U=").trim()
                if (uid.isNotEmpty()) return "u_$uid"
            }
        }
        return "h_${cookie.length}_${cookie.take(24)}_${cookie.takeLast(24)}"
    }

    private fun recentMonthEndDates(region: ShopeeRegion, count: Int): Pair<Int, List<String>> {
        val tz = TimeZone.getTimeZone("GMT${region.timezoneOffset}")
        val cal = Calendar.getInstance(tz)
        val currentDay = cal.get(Calendar.DAY_OF_MONTH)
        var year = cal.get(Calendar.YEAR)
        var month = cal.get(Calendar.MONTH) // 0-based

        val dates = ArrayList<String>(count)
        for (i in 0 until count) {
            val monthCal = Calendar.getInstance(tz).apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val lastDay = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
            dates.add(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, lastDay))

            month -= 1
            if (month < 0) {
                month = 11
                year -= 1
            }
        }

        return currentDay to dates
    }

    private suspend fun fetchMonthlyVideoCountWithRetry(
        endDate: String,
        cookie: String,
        region: ShopeeRegion
    ): Int? {
        val first = fetchCreatorMonthlyVideoTotal(endDate, cookie, region)
        if (first != null) return first
        delay(250L)
        return fetchCreatorMonthlyVideoTotal(endDate, cookie, region)
    }

    private fun fetchCreatorMonthlyVideoTotal(
        endDate: String,
        cookie: String,
        region: ShopeeRegion
    ): Int? {
        return try {
            val creatorBase = "https://${region.creatorDomain}"
            val url = "$creatorBase/supply/api/sellercenter/video/v2/videolist?page=1&pageSize=1&name=&orderBy=&sort=&timeDim=1m&endDate=$endDate"
            val request = Request.Builder()
                .url(url)
                .addHeader("Cookie", cookie)
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
                .addHeader("Referer", "$creatorBase/insight/video/list")
                .addHeader("Origin", creatorBase)
                .addHeader("language", region.languageCode)
                .addHeader("x-region", region.code.lowercase(Locale.US))
                .addHeader("x-region-domain", region.domainSuffix)
                .addHeader("x-region-timezone", region.timezoneOffset)
                .addHeader("x-env", "live")
                .get()
                .build()

            val response = client.newCall(request).execute()
            val jsonStr = response.body?.string() ?: ""
            if (!response.isSuccessful || jsonStr.isBlank()) return null

            val root = JsonParser.parseString(jsonStr).asJsonObject
            if (!root.has("code") || root.get("code").asInt != 0 || !root.has("data") || !root.get("data").isJsonObject) {
                return null
            }

            val data = root.getAsJsonObject("data")
            if (!data.has("total") || data.get("total").isJsonNull) return null
            val total = data.get("total").asString.toIntOrNull()
            if (total != null && total >= 0) total else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchAccountCommission(
        account: ShopeeAccount,
        reportDate: String,
        mode: ReportMode
    ): AccountCommissionDetail = withContext(Dispatchers.IO) {
        if (account.cookieOrToken.isNotBlank()) {
            val realResult = fetchViaConversionReport(account, reportDate, mode)
            if (realResult != null) {
                return@withContext realResult
            }
        }

        AccountCommissionDetail(
            accountId = account.id,
            accountName = account.name,
            reportDate = reportDate,
            totalCommission = 0L,
            currencySymbol = account.region.currencySymbol,
            reconciledPayment = 0L,
            clickCount = 0,
            orderCount = 0,
            status = if (account.cookieOrToken.isBlank()) "Chưa dán Cookie Shopee" else "Die Cookie"
        )
    }

    private fun fetchViaConversionReport(
        account: ShopeeAccount,
        reportDateStr: String,
        mode: ReportMode
    ): AccountCommissionDetail? {
        return try {
            val timestamps = convertToUnixTimestamps(reportDateStr)
            val startSec = timestamps.first
            val endSec = timestamps.second

            var pageNum = 1
            val pageSize = 100
            var totalCount = 0

            var filteredNetCommRaw = 0L
            var filteredOrders = 0

            do {
                val url = "https://${account.region.affiliateDomain}/api/v3/report/list?start_time=$startSec&end_time=$endSec&page_num=$pageNum&page_size=$pageSize"

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Cookie", account.cookieOrToken)
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
                    .addHeader("X-Shopee-Language", account.region.languageCode)
                    .addHeader("Referer", "https://${account.region.affiliateDomain}/report/conversion_report")
                    .get()
                    .build()

                val response = client.newCall(request).execute()
                val jsonStr = response.body?.string() ?: ""

                if (!response.isSuccessful || jsonStr.isBlank()) break

                val root = JsonParser.parseString(jsonStr).asJsonObject
                if (!root.has("code") || root.get("code").asInt != 0 || !root.has("data")) {
                    // Code != 0 (e.g. Code 30002 "cookie incorrect") -> Genuine Die Cookie!
                    return AccountCommissionDetail(
                        accountId = account.id,
                        accountName = account.name,
                        reportDate = reportDateStr,
                        totalCommission = 0L,
                        currencySymbol = account.region.currencySymbol,
                        reconciledPayment = 0L,
                        clickCount = 0,
                        orderCount = 0,
                        status = "Die Cookie"
                    )
                }

                val data = root.getAsJsonObject("data")
                if (pageNum == 1 && data.has("total_count")) {
                    totalCount = data.get("total_count").asInt
                }

                val list = if (data.has("list") && data.get("list").isJsonArray) data.getAsJsonArray("list") else null
                if (list == null || list.size() == 0) break

                for (elem in list) {
                    val item = elem.asJsonObject
                    val purchaseTime = item.get("purchase_time")?.asLong ?: 0L
                    val checkoutStatus = item.get("checkout_status")?.asString ?: ""

                    // Filter conversion items by purchase_time within selected date range [startSec..endSec]
                    if (purchaseTime in startSec..endSec && checkoutStatus != "Invalid") {
                        filteredOrders++

                        // Extract Affiliate Net Commission (Normal Accounts & MCN Accounts)
                        val mcnComm = item.get("estimated_total_commission_with_mcn")?.asLong ?: 0L
                        val brandComm = item.get("total_brand_commission")?.asLong ?: 0L
                        val netComm = item.get("affiliate_net_commission")?.asString?.toLongOrNull() ?: 0L
                        val estComm = item.get("estimated_total_commission")?.asLong ?: 0L

                        val itemComm = maxOf(mcnComm, brandComm, netComm, estComm)
                        filteredNetCommRaw += itemComm
                    }
                }

                pageNum++
            } while ((pageNum - 1) * pageSize < totalCount && pageNum <= 15)

            // Shopee currency unit scaling: raw units / 100000 = currency units
            val finalAmountVnd = if (filteredNetCommRaw > 0) filteredNetCommRaw / 100000L else 0L

            AccountCommissionDetail(
                accountId = account.id,
                accountName = account.name,
                reportDate = reportDateStr,
                totalCommission = finalAmountVnd,
                currencySymbol = account.region.currencySymbol,
                reconciledPayment = 0L,
                clickCount = if (totalCount > 0) totalCount else filteredOrders,
                orderCount = filteredOrders,
                status = "Thành công"
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun convertToUnixTimestamps(dateRangeStr: String): Pair<Long, Long> {
        return try {
            val format = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault())
            format.timeZone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

            if (dateRangeStr.contains("~")) {
                val parts = dateRangeStr.split("~")
                val startPart = parts[0].trim()
                val endPart = parts[1].trim()

                val startDate = format.parse("$startPart 00:00:00")
                val endDate = format.parse("$endPart 23:59:59")
                val startSec = (startDate?.time ?: 0L) / 1000L
                val endSec = (endDate?.time ?: 0L) / 1000L
                Pair(startSec, endSec)
            } else {
                val startDate = format.parse("$dateRangeStr 00:00:00")
                val endDate = format.parse("$dateRangeStr 23:59:59")
                val startSec = (startDate?.time ?: 0L) / 1000L
                val endSec = (endDate?.time ?: 0L) / 1000L
                Pair(startSec, endSec)
            }
        } catch (e: Exception) {
            val now = System.currentTimeMillis() / 1000L
            Pair(now - 86400, now)
        }
    }
}
