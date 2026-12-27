package com.example.shopeeafftracker.data.remote

import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.GoogleSheetSyncConfig
import com.example.shopeeafftracker.data.model.LiveExchangeRateResult
import com.example.shopeeafftracker.data.model.PhoneSignConfig
import com.example.shopeeafftracker.data.model.ReportMode
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.data.model.SilentRefreshResult
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class ShopeeApiService {

    companion object {
        private const val MOBILE_RN_UA =
            "Mozilla/5.0 (Linux; Android 13; TIGER 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.0.0 Mobile Safari/537.36 Shopee"
        private const val APP_NATIVE_UA =
            "Android app Shopee appver=36448 app_type=1"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun parseCookieMap(raw: String): LinkedHashMap<String, String> {
            val map = LinkedHashMap<String, String>()
            if (raw.isBlank()) return map
            for (part in raw.split(';')) {
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val k = trimmed.substring(0, eq).trim()
                    val v = trimmed.substring(eq + 1).trim()
                    if (k.isNotEmpty()) map[k] = v
                }
            }
            return map
        }

        fun serializeCookieMap(map: Map<String, String>): String {
            return map.entries
                .filter { it.key.isNotEmpty() && it.value.isNotEmpty() }
                .joinToString("; ") { "${it.key}=${it.value}" }
        }

        fun mergeSetCookieHeaders(
            cookieMap: LinkedHashMap<String, String>,
            setCookies: List<String>
        ): Boolean {
            var changed = false
            for (raw in setCookies) {
                val first = raw.substringBefore(';').trim()
                val eq = first.indexOf('=')
                if (eq <= 0) continue
                val key = first.substring(0, eq).trim()
                val value = first.substring(eq + 1).trim()
                val lowerRaw = raw.lowercase(Locale.US)
                if (key.isEmpty() ||
                    value.isEmpty() ||
                    value == "-" ||
                    value == "\"\"" ||
                    value == "''" ||
                    value.equals("deleted", ignoreCase = true) ||
                    lowerRaw.contains("max-age=0") ||
                    lowerRaw.contains("expires=thu, 01 jan 1970")
                ) {
                    continue
                }
                if (cookieMap[key] != value) {
                    cookieMap[key] = value
                    changed = true
                }
            }
            return changed
        }

        fun extractAnchorCookies(rawCookie: String): Map<String, String> {
            val map = parseCookieMap(rawCookie)
            val anchors = LinkedHashMap<String, String>()
            for (k in listOf("SPC_F", "SC_DFP", "SPC_CLIENTID")) {
                val v = map[k]
                if (!v.isNullOrBlank() && v != "-") {
                    anchors[k] = v
                }
            }
            return anchors
        }

        fun hasRefreshTokens(map: Map<String, String>): Boolean {
            fun valid(k: String): Boolean {
                val v = map[k]
                return !v.isNullOrBlank() && v != "-"
            }
            return valid("SPC_EC") || valid("SPC_R_T_ID") || valid("SPC_T_ID")
        }

        fun extractCsrfToken(map: Map<String, String>): String = map["csrftoken"] ?: ""
    }

    private val client = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12
        })
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private val fastRefreshClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private val phoneSignClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    // Dedicated client for Google Sheet CSV export (must follow 307 redirect to googleusercontent.com)
    private val sheetClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    // Circuit-breaker: if PhoneSign fails, pause hitting it for 45s so bulk sync never stalls
    private val phoneSignPauseUntilMs = AtomicLong(0L)
    private val closedMonthVideoCache = ConcurrentHashMap<String, Int>()

    // --- PhoneSign Gateway (on-demand fallback when Shopee returns 418 / 90309999) ---

    suspend fun testPhoneSign(config: PhoneSignConfig): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val base = config.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return@withContext false to "Chưa nhập URL PhoneSign"
        try {
            val req = Request.Builder()
                .url("$base/api/debug_info")
                .addHeader("Connection", "close")
                .apply {
                    if (config.apiKey.isNotBlank()) addHeader("X-API-Key", config.apiKey.trim())
                }
                .get()
                .build()
            phoneSignClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    return@withContext false to "HTTP ${resp.code}: ${body.take(80)}"
                }
                phoneSignPauseUntilMs.set(0L)
                val root = try { JsonParser.parseString(body).asJsonObject } catch (_: Exception) { null }
                val model = root?.get("model")?.asString ?: "PhoneSign"
                val sdkLoaded = root?.get("sdk_loaded")?.asBoolean ?: true
                if (sdkLoaded) {
                    true to "Kết nối OK ($model • SDK sẵn sàng)"
                } else {
                    false to "Đã kết nối nhưng SDK chưa nạp ($model)"
                }
            }
        } catch (e: Exception) {
            false to "Lỗi kết nối: ${e.localizedMessage ?: e.javaClass.simpleName}"
        }
    }

    private fun signViaPhoneSign(
        targetUrl: String,
        bodyStr: String,
        config: PhoneSignConfig
    ): Map<String, String> {
        if (!config.enabled) return emptyMap()
        if (System.currentTimeMillis() < phoneSignPauseUntilMs.get()) return emptyMap()
        val base = config.baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return emptyMap()
        return try {
            val payload = JsonObject().apply {
                addProperty("url", targetUrl)
                addProperty("body", bodyStr)
            }.toString()

            val req = Request.Builder()
                .url("$base/api/sign")
                .addHeader("Connection", "close")
                .apply {
                    if (config.apiKey.isNotBlank()) addHeader("X-API-Key", config.apiKey.trim())
                }
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            phoneSignClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    phoneSignPauseUntilMs.set(System.currentTimeMillis() + 45_000L)
                    return emptyMap()
                }
                val text = resp.body?.string() ?: return emptyMap()
                val root = JsonParser.parseString(text).asJsonObject
                val source = when {
                    root.has("data") && root.get("data").isJsonObject -> root.getAsJsonObject("data")
                    root.has("headers") && root.get("headers").isJsonObject -> root.getAsJsonObject("headers")
                    else -> root
                }
                val out = LinkedHashMap<String, String>()
                for ((k, v) in source.entrySet()) {
                    if (!v.isJsonNull && v.isJsonPrimitive) {
                        val s = v.asString.trim()
                        if (k.isNotEmpty() && s.isNotEmpty()) out[k] = s
                    }
                }
                if (!out.containsKey("af-ac-enc-sz-token")) {
                    out.entries.firstOrNull { !it.key.equals("x-sap-ri", true) && it.value.length > 100 }
                        ?.let { out["af-ac-enc-sz-token"] = it.value }
                }
                out
            }
        } catch (_: Exception) {
            phoneSignPauseUntilMs.set(System.currentTimeMillis() + 45_000L)
            emptyMap()
        }
    }

    private fun buildAffiliateRequest(
        url: String,
        region: ShopeeRegion,
        cookieStr: String,
        csrfToken: String = "",
        signedHeaders: Map<String, String> = emptyMap(),
        refererPath: String = "/report/conversion_report"
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .addHeader("Cookie", cookieStr)
            .addHeader("User-Agent", MOBILE_RN_UA)
            .addHeader("Accept", "application/json, text/plain, */*")
            .addHeader("X-Shopee-Language", region.languageCode)
            .addHeader("Affiliate-Program-Type", "1")
            .addHeader("x-api-source", "rn")
            .addHeader("x-requested-with", region.appId)
            .addHeader("Referer", "https://${region.affiliateDomain}$refererPath")

        if (csrfToken.isNotBlank()) {
            builder.addHeader("X-CSRFToken", csrfToken)
            builder.addHeader("CSRF-token", csrfToken)
        }
        for ((k, v) in signedHeaders) {
            if (k.isNotBlank() && v.isNotBlank()) {
                builder.header(k, v)
            }
        }
        return builder.get().build()
    }

    private fun isRateLimited(httpCode: Int, root: JsonObject?): Boolean {
        if (httpCode == 418 || httpCode == 429) return true
        val err = root?.get("error")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
        val code = root?.get("code")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
        return err == 90309999 || code == 90309999
    }

    private fun isDeadSession(httpCode: Int, root: JsonObject?): Boolean {
        if (httpCode == 401 || httpCode == 403) return true
        if (root != null) {
            val isLogin = root.get("is_login")?.takeIf { it.isJsonPrimitive }
            if (isLogin != null && !isLogin.asBoolean) return true
            val code = root.get("code")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
            val err = root.get("error")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
            if (code == 30001 || code == 30002 || code == 100000 || err == 19) return true
        }
        return false
    }

    /**
     * Ultra-fast bulk refresh: single 5s GET to `shopee.{tld}/?is_from_login=true`
     * ONLY if refresh tokens exist. Returns updated cookie ONLY when Shopee actually
     * rotated SPC_ST / SPC_SI / SPC_EC — otherwise aborts immediately (<400ms).
     */
    private fun quickTryRotateCookie(account: ShopeeAccount): String? {
        val cookieMap = parseCookieMap(account.cookieOrToken)
        if (!hasRefreshTokens(cookieMap)) return null
        val oldSt = cookieMap["SPC_ST"] ?: ""
        val oldSi = cookieMap["SPC_SI"] ?: ""
        val oldEc = cookieMap["SPC_EC"] ?: ""
        return try {
            val req = Request.Builder()
                .url("https://${account.region.mainDomain}/?is_from_login=true")
                .addHeader("Cookie", serializeCookieMap(cookieMap))
                .addHeader("User-Agent", MOBILE_RN_UA)
                .addHeader("Referer", "https://${account.region.mainDomain}/")
                .get()
                .build()
            fastRefreshClient.newCall(req).execute().use { resp ->
                val changed = mergeSetCookieHeaders(cookieMap, resp.headers("Set-Cookie"))
                val rotatedAuth = changed && (
                    (cookieMap["SPC_ST"] ?: "") != oldSt ||
                    (cookieMap["SPC_SI"] ?: "") != oldSi ||
                    (cookieMap["SPC_EC"] ?: "") != oldEc
                )
                if (rotatedAuth) serializeCookieMap(cookieMap) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    // --- Full Layer 1 Silent Refresh (used by per-account Get Cookie button) ---

    suspend fun silentRefreshCookie(
        account: ShopeeAccount,
        phoneSignConfig: PhoneSignConfig
    ): SilentRefreshResult = withContext(Dispatchers.IO) {
        val raw = account.cookieOrToken.trim()
        if (raw.isEmpty()) {
            return@withContext SilentRefreshResult(false, message = "Chưa có cookie")
        }

        val region = account.region
        val cookieMap = parseCookieMap(raw)
        var changed = false

        try {
            val bridgeReq = Request.Builder()
                .url("https://${region.mainDomain}/?is_from_login=true")
                .addHeader("Cookie", serializeCookieMap(cookieMap))
                .addHeader("User-Agent", MOBILE_RN_UA)
                .addHeader("Referer", "https://${region.mainDomain}/")
                .get()
                .build()
            fastRefreshClient.newCall(bridgeReq).execute().use { resp ->
                if (mergeSetCookieHeaders(cookieMap, resp.headers("Set-Cookie"))) {
                    changed = true
                }
            }

            val profUrl = "https://${region.affiliateDomain}/api/v3/user/profile"
            var profReq = buildAffiliateRequest(
                url = profUrl,
                region = region,
                cookieStr = serializeCookieMap(cookieMap),
                csrfToken = extractCsrfToken(cookieMap),
                refererPath = "/dashboard/performance"
            )
            var profCode = 0
            var profBody = ""
            fastRefreshClient.newCall(profReq).execute().use { resp ->
                profCode = resp.code
                if (mergeSetCookieHeaders(cookieMap, resp.headers("Set-Cookie"))) changed = true
                profBody = resp.body?.string() ?: ""
            }
            var root = try { if (profBody.isNotBlank()) JsonParser.parseString(profBody).asJsonObject else null } catch (_: Exception) { null }

            if (isRateLimited(profCode, root) && phoneSignConfig.enabled) {
                val signed = signViaPhoneSign(profUrl, "", phoneSignConfig)
                if (signed.isNotEmpty()) {
                    profReq = buildAffiliateRequest(
                        url = profUrl,
                        region = region,
                        cookieStr = serializeCookieMap(cookieMap),
                        csrfToken = extractCsrfToken(cookieMap),
                        signedHeaders = signed,
                        refererPath = "/dashboard/performance"
                    )
                    fastRefreshClient.newCall(profReq).execute().use { resp ->
                        profCode = resp.code
                        if (mergeSetCookieHeaders(cookieMap, resp.headers("Set-Cookie"))) changed = true
                        profBody = resp.body?.string() ?: ""
                    }
                    root = try { if (profBody.isNotBlank()) JsonParser.parseString(profBody).asJsonObject else null } catch (_: Exception) { null }
                }
            }

            val code = root?.get("code")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
            if (profCode in 200..299 && code == 0 && root != null && root.has("data") && root.get("data").isJsonObject) {
                return@withContext SilentRefreshResult(
                    success = true,
                    updatedCookie = serializeCookieMap(cookieMap),
                    message = if (changed) "Đã tự hồi cookie ngầm" else "Cookie vẫn còn sống"
                )
            }

            SilentRefreshResult(false, message = "Cookie hết hạn — mở đăng nhập để lấy mới")
        } catch (e: Exception) {
            SilentRefreshResult(false, message = "Lỗi mạng: ${e.localizedMessage ?: "Timeout"}")
        }
    }

    suspend fun fetchUserProfile(cookieStr: String, region: ShopeeRegion = ShopeeRegion.VN): String? = withContext(Dispatchers.IO) {
        try {
            val url = "https://${region.affiliateDomain}/api/v3/user/profile"
            val request = buildAffiliateRequest(
                url = url,
                region = region,
                cookieStr = cookieStr,
                refererPath = "/dashboard/performance"
            )
            client.newCall(request).execute().use { response ->
                val jsonStr = response.body?.string() ?: ""
                if (response.isSuccessful && jsonStr.isNotBlank()) {
                    val root = JsonParser.parseString(jsonStr).asJsonObject
                    if (root.has("code") && root.get("code").asInt == 0 && root.has("data")) {
                        val data = root.getAsJsonObject("data")
                        val nickName = if (data.has("nick_name") && !data.get("nick_name").isJsonNull && data.get("nick_name").asString.isNotBlank()) {
                            data.get("nick_name").asString
                        } else if (data.has("shopee_user_name") && !data.get("shopee_user_name").isJsonNull) {
                            data.get("shopee_user_name").asString
                        } else {
                            "Shopee Account"
                        }
                        return@withContext nickName
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    // --- ON-DEMAND ONLY: Posted Video Count & Dashboard Clicks ---

    suspend fun fetchPostedVideoCount(
        account: ShopeeAccount,
        onCookieUpdated: ((String) -> Unit)? = null
    ): Int? = withContext(Dispatchers.IO) {
        val cookie = account.cookieOrToken.trim()
        if (cookie.isBlank()) return@withContext null

        val region = account.region
        val cookieMap = parseCookieMap(cookie)
        var cookieDirty = false
        val identity = extractCookieIdentity(cookie)
        val (currentDay, monthEnds) = recentMonthEndDates(region, 24)

        var total = 0
        var zeroStreak = 0
        val batchSize = 4
        var idx = 0

        while (idx < monthEnds.size) {
            val batchEnd = minOf(idx + batchSize, monthEnds.size)
            val batchOffsets = (idx until batchEnd).toList()
            val currentCookieStr = serializeCookieMap(cookieMap)

            val batchResults = coroutineScope {
                batchOffsets.map { monthOffset ->
                    val endDate = monthEnds[monthOffset]
                    val canCache = (monthOffset >= 2) || (monthOffset == 1 && currentDay >= 3)
                    val cacheKey = "${region.code}|$identity|$endDate"

                    async {
                        if (canCache) {
                            val cached = closedMonthVideoCache[cacheKey]
                            if (cached != null) return@async Triple(monthOffset, cached, emptyList<String>())
                        }
                        val (fetched, setCookies) = fetchMonthlyVideoCountWithRetry(endDate, currentCookieStr, region)
                        if (fetched != null && canCache) {
                            closedMonthVideoCache[cacheKey] = fetched
                        }
                        Triple(monthOffset, fetched, setCookies)
                    }
                }.awaitAll().sortedBy { it.first }
            }

            for ((_, count, setCookies) in batchResults) {
                if (setCookies.isNotEmpty() && mergeSetCookieHeaders(cookieMap, setCookies)) {
                    cookieDirty = true
                }
                if (count == null) {
                    if (cookieDirty) onCookieUpdated?.invoke(serializeCookieMap(cookieMap))
                    return@withContext null
                }
                total += count
                if (count == 0) {
                    zeroStreak += 1
                    val stopThreshold = if (total > 0) 3 else 6
                    if (zeroStreak >= stopThreshold) {
                        if (cookieDirty) onCookieUpdated?.invoke(serializeCookieMap(cookieMap))
                        return@withContext total
                    }
                } else {
                    zeroStreak = 0
                }
            }

            idx = batchEnd
        }

        if (cookieDirty) onCookieUpdated?.invoke(serializeCookieMap(cookieMap))
        total
    }

    suspend fun fetchDashboardClicks(
        account: ShopeeAccount,
        reportDateStr: String,
        phoneSignConfig: PhoneSignConfig,
        onCookieUpdated: ((String) -> Unit)? = null
    ): Int? = withContext(Dispatchers.IO) {
        val raw = account.cookieOrToken.trim()
        if (raw.isEmpty()) return@withContext null
        val cookieMap = parseCookieMap(raw)
        var dirty = false
        val (startSec, endSec) = convertToUnixTimestamps(reportDateStr, account.region)

        for (path in listOf("/api/v3/dashboard/detail", "/api/v1/dashboard/detail")) {
            val url = "https://${account.region.affiliateDomain}$path?start_time=$startSec&end_time=$endSec"
            var req = buildAffiliateRequest(
                url = url,
                region = account.region,
                cookieStr = serializeCookieMap(cookieMap),
                csrfToken = extractCsrfToken(cookieMap),
                refererPath = "/dashboard/performance"
            )
            try {
                var code = 0
                var body = ""
                client.newCall(req).execute().use { resp ->
                    code = resp.code
                    if (mergeSetCookieHeaders(cookieMap, resp.headers("Set-Cookie"))) dirty = true
                    body = resp.body?.string() ?: ""
                }
                var root = try { if (body.isNotBlank()) JsonParser.parseString(body).asJsonObject else null } catch (_: Exception) { null }
                if (isRateLimited(code, root) && phoneSignConfig.enabled) {
                    val signed = signViaPhoneSign(url, "", phoneSignConfig)
                    if (signed.isNotEmpty()) {
                        req = buildAffiliateRequest(
                            url = url,
                            region = account.region,
                            cookieStr = serializeCookieMap(cookieMap),
                            csrfToken = extractCsrfToken(cookieMap),
                            signedHeaders = signed,
                            refererPath = "/dashboard/performance"
                        )
                        client.newCall(req).execute().use { resp ->
                            code = resp.code
                            if (mergeSetCookieHeaders(cookieMap, resp.headers("Set-Cookie"))) dirty = true
                            body = resp.body?.string() ?: ""
                        }
                        root = try { if (body.isNotBlank()) JsonParser.parseString(body).asJsonObject else null } catch (_: Exception) { null }
                    }
                }
                if (code in 200..299 && root != null && root.get("code")?.asInt == 0 && root.has("data") && root.get("data").isJsonObject) {
                    val d = root.getAsJsonObject("data")
                    val keys = listOf("clicks", "click_count", "total_clicks", "click_sum", "clicks_sum", "item_click_count")
                    for (k in keys) {
                        val v = d.get(k)?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
                        if (v != null) {
                            if (dirty) onCookieUpdated?.invoke(serializeCookieMap(cookieMap))
                            return@withContext v
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        if (dirty) onCookieUpdated?.invoke(serializeCookieMap(cookieMap))
        null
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
        var month = cal.get(Calendar.MONTH)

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
    ): Pair<Int?, List<String>> {
        val first = fetchCreatorMonthlyVideoTotal(endDate, cookie, region)
        if (first.first != null) return first
        delay(200L)
        return fetchCreatorMonthlyVideoTotal(endDate, cookie, region)
    }

    private fun fetchCreatorMonthlyVideoTotal(
        endDate: String,
        cookie: String,
        region: ShopeeRegion
    ): Pair<Int?, List<String>> {
        return try {
            val creatorBase = "https://${region.creatorDomain}"
            val url = "$creatorBase/supply/api/sellercenter/video/v2/videolist?page=1&pageSize=1&name=&orderBy=&sort=&timeDim=1m&endDate=$endDate"
            val request = Request.Builder()
                .url(url)
                .addHeader("Cookie", cookie)
                .addHeader("User-Agent", DESKTOP_UA)
                .addHeader("Referer", "$creatorBase/insight/video/list")
                .addHeader("Origin", creatorBase)
                .addHeader("language", region.languageCode)
                .addHeader("x-region", region.code.lowercase(Locale.US))
                .addHeader("x-region-domain", region.domainSuffix)
                .addHeader("x-region-timezone", region.timezoneOffset)
                .addHeader("x-env", "live")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val setCookies = response.headers("Set-Cookie")
                val jsonStr = response.body?.string() ?: ""
                if (!response.isSuccessful || jsonStr.isBlank()) return null to setCookies

                val root = JsonParser.parseString(jsonStr).asJsonObject
                if (!root.has("code") || root.get("code").asInt != 0 || !root.has("data") || !root.get("data").isJsonObject) {
                    return null to setCookies
                }

                val data = root.getAsJsonObject("data")
                if (!data.has("total") || data.get("total").isJsonNull) return null to setCookies
                val total = data.get("total").asString.toIntOrNull()
                if (total != null && total >= 0) total to setCookies else null to setCookies
            }
        } catch (_: Exception) {
            null to emptyList()
        }
    }

    // --- Fast Commission Sync: Direct FIRST, PhoneSign ONLY on 418 fallback + Early Page Exit ---

    suspend fun fetchAccountCommission(
        account: ShopeeAccount,
        reportDate: String,
        mode: ReportMode,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        onCookieUpdated: ((String) -> Unit)? = null
    ): AccountCommissionDetail = withContext(Dispatchers.IO) {
        if (account.cookieOrToken.isBlank()) {
            return@withContext AccountCommissionDetail(
                accountId = account.id,
                accountName = account.name,
                reportDate = reportDate,
                totalCommission = 0L,
                currencySymbol = account.region.currencySymbol,
                status = "Chưa dán Cookie Shopee"
            )
        }

        val first = fetchViaConversionReport(account, reportDate, phoneSignConfig, onCookieUpdated)

        // Fast silent rotate ONLY if cookie died AND actually contains refresh tokens
        if (first.status == "Die Cookie") {
            val rotated = quickTryRotateCookie(account)
            if (!rotated.isNullOrBlank()) {
                onCookieUpdated?.invoke(rotated)
                val updatedAcc = account.copy(cookieOrToken = rotated)
                return@withContext fetchViaConversionReport(updatedAcc, reportDate, phoneSignConfig, onCookieUpdated)
            }
        }
        first
    }

    private fun fetchViaConversionReport(
        account: ShopeeAccount,
        reportDateStr: String,
        phoneSignConfig: PhoneSignConfig,
        onCookieUpdated: ((String) -> Unit)?
    ): AccountCommissionDetail {
        val cookieMap = parseCookieMap(account.cookieOrToken)
        var cookieDirty = false

        fun flushCookieIfDirty() {
            if (cookieDirty) {
                onCookieUpdated?.invoke(serializeCookieMap(cookieMap))
                cookieDirty = false
            }
        }

        return try {
            val (startSec, endSec) = convertToUnixTimestamps(reportDateStr, account.region)

            var pageNum = 1
            val pageSize = 100
            var totalCount = 0
            var filteredNetCommRaw = 0L
            var filteredOrders = 0

            do {
                // Include both start_time/end_time and purchase_time_s/purchase_time_e
                val url = "https://${account.region.affiliateDomain}/api/v3/report/list" +
                    "?start_time=$startSec&end_time=$endSec" +
                    "&purchase_time_s=$startSec&purchase_time_e=$endSec" +
                    "&page_num=$pageNum&page_size=$pageSize"

                // DIRECT FIRST (0ms PhoneSign overhead on normal requests)
                var httpCode = 0
                var jsonStr = ""
                var request = buildAffiliateRequest(
                    url = url,
                    region = account.region,
                    cookieStr = serializeCookieMap(cookieMap),
                    csrfToken = extractCsrfToken(cookieMap)
                )

                client.newCall(request).execute().use { response ->
                    httpCode = response.code
                    if (mergeSetCookieHeaders(cookieMap, response.headers("Set-Cookie"))) {
                        cookieDirty = true
                    }
                    jsonStr = response.body?.string() ?: ""
                }

                var root = try {
                    if (jsonStr.isNotBlank()) JsonParser.parseString(jsonStr).asJsonObject else null
                } catch (_: Exception) {
                    null
                }

                // Fallback to PhoneSign /api/sign ONLY if Shopee actually returned 418 / 90309999
                if (isRateLimited(httpCode, root) && phoneSignConfig.enabled) {
                    val signed = signViaPhoneSign(url, "", phoneSignConfig)
                    if (signed.isNotEmpty()) {
                        request = buildAffiliateRequest(
                            url = url,
                            region = account.region,
                            cookieStr = serializeCookieMap(cookieMap),
                            csrfToken = extractCsrfToken(cookieMap),
                            signedHeaders = signed
                        )
                        client.newCall(request).execute().use { response ->
                            httpCode = response.code
                            if (mergeSetCookieHeaders(cookieMap, response.headers("Set-Cookie"))) {
                                cookieDirty = true
                            }
                            jsonStr = response.body?.string() ?: ""
                        }
                        root = try {
                            if (jsonStr.isNotBlank()) JsonParser.parseString(jsonStr).asJsonObject else null
                        } catch (_: Exception) {
                            null
                        }
                    }
                }

                if (isRateLimited(httpCode, root)) {
                    flushCookieIfDirty()
                    return AccountCommissionDetail(
                        accountId = account.id,
                        accountName = account.name,
                        reportDate = reportDateStr,
                        totalCommission = 0L,
                        currencySymbol = account.region.currencySymbol,
                        status = "418 - Chờ",
                        errorMessage = "Shopee giới hạn tần suất"
                    )
                }

                if (isDeadSession(httpCode, root)) {
                    flushCookieIfDirty()
                    return AccountCommissionDetail(
                        accountId = account.id,
                        accountName = account.name,
                        reportDate = reportDateStr,
                        totalCommission = 0L,
                        currencySymbol = account.region.currencySymbol,
                        status = "Die Cookie"
                    )
                }

                if (httpCode !in 200..299 || root == null) {
                    flushCookieIfDirty()
                    return AccountCommissionDetail(
                        accountId = account.id,
                        accountName = account.name,
                        reportDate = reportDateStr,
                        totalCommission = 0L,
                        currencySymbol = account.region.currencySymbol,
                        status = "Lỗi mạng",
                        errorMessage = "HTTP $httpCode"
                    )
                }

                if (!root.has("code") || root.get("code").asInt != 0 || !root.has("data") || !root.get("data").isJsonObject) {
                    flushCookieIfDirty()
                    return AccountCommissionDetail(
                        accountId = account.id,
                        accountName = account.name,
                        reportDate = reportDateStr,
                        totalCommission = 0L,
                        currencySymbol = account.region.currencySymbol,
                        status = "Die Cookie"
                    )
                }

                val data = root.getAsJsonObject("data")
                if (pageNum == 1 && data.has("total_count") && !data.get("total_count").isJsonNull) {
                    totalCount = data.get("total_count").asInt
                }

                val list = if (data.has("list") && data.get("list").isJsonArray) data.getAsJsonArray("list") else null
                if (list == null || list.size() == 0) break

                var maxPurchaseTimeInPage = 0L
                for (elem in list) {
                    val item = elem.asJsonObject
                    val purchaseTime = item.get("purchase_time")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L
                    if (purchaseTime > maxPurchaseTimeInPage) maxPurchaseTimeInPage = purchaseTime
                    val checkoutStatus = item.get("checkout_status")?.takeIf { it.isJsonPrimitive }?.asString ?: ""

                    if (purchaseTime in startSec..endSec && checkoutStatus != "Invalid") {
                        filteredOrders++

                        val mcnComm = item.get("estimated_total_commission_with_mcn")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L
                        val brandComm = item.get("total_brand_commission")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L
                        val netComm = item.get("affiliate_net_commission")?.takeIf { it.isJsonPrimitive }?.asString?.toLongOrNull() ?: 0L
                        val estComm = item.get("estimated_total_commission")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L

                        val itemComm = maxOf(mcnComm, brandComm, netComm, estComm)
                        filteredNetCommRaw += itemComm
                    }
                }

                // Early exit: if every item on this page is strictly older than startSec, stop paginating
                if (maxPurchaseTimeInPage in 1 until startSec) break

                pageNum++
            } while ((pageNum - 1) * pageSize < totalCount && pageNum <= 15)

            flushCookieIfDirty()

            val finalAmount = if (filteredNetCommRaw > 0) filteredNetCommRaw / 100000L else 0L

            AccountCommissionDetail(
                accountId = account.id,
                accountName = account.name,
                reportDate = reportDateStr,
                totalCommission = finalAmount,
                currencySymbol = account.region.currencySymbol,
                reconciledPayment = 0L,
                clickCount = if (totalCount > 0) totalCount else filteredOrders,
                orderCount = filteredOrders,
                status = "Thành công"
            )
        } catch (e: IOException) {
            flushCookieIfDirty()
            AccountCommissionDetail(
                accountId = account.id,
                accountName = account.name,
                reportDate = reportDateStr,
                totalCommission = 0L,
                currencySymbol = account.region.currencySymbol,
                status = "Lỗi mạng",
                errorMessage = e.localizedMessage ?: "Timeout"
            )
        } catch (e: Exception) {
            flushCookieIfDirty()
            AccountCommissionDetail(
                accountId = account.id,
                accountName = account.name,
                reportDate = reportDateStr,
                totalCommission = 0L,
                currencySymbol = account.region.currencySymbol,
                status = "Lỗi mạng",
                errorMessage = e.localizedMessage ?: "Lỗi"
            )
        }
    }

    // --- Live Exchange Rate Fetch (PHP / IDR / MYR -> VND) ---

    suspend fun fetchLiveExchangeRates(): LiveExchangeRateResult = withContext(Dispatchers.IO) {
        val urls = listOf(
            "https://open.er-api.com/v6/latest/VND",
            "https://api.exchangerate-api.com/v4/latest/VND"
        )
        for (url in urls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", DESKTOP_UA)
                    .addHeader("Accept", "application/json")
                    .get()
                    .build()
                sheetClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val text = resp.body?.string().orEmpty()
                    if (text.isBlank()) return@use
                    val root = JsonParser.parseString(text).asJsonObject
                    val rates = root.getAsJsonObject("rates") ?: return@use
                    val phpPerVnd = rates.get("PHP")?.asDouble ?: 0.0
                    val idrPerVnd = rates.get("IDR")?.asDouble ?: 0.0
                    val myrPerVnd = rates.get("MYR")?.asDouble ?: 0.0
                    val thbPerVnd = rates.get("THB")?.asDouble ?: 0.0
                    if (phpPerVnd > 0.0 && idrPerVnd > 0.0 && myrPerVnd > 0.0) {
                        // Apply +10% street/real-world markup over published interbank FX rate
                        val markup = 1.10
                        val phVnd = kotlin.math.round((1.0 / phpPerVnd) * markup)
                        val idVnd = kotlin.math.round(((1.0 / idrPerVnd) * markup) * 100.0) / 100.0
                        val myVnd = kotlin.math.round((1.0 / myrPerVnd) * markup)
                        val thVnd = if (thbPerVnd > 0.0) kotlin.math.round((1.0 / thbPerVnd) * markup) else 842.0
                        return@withContext LiveExchangeRateResult(
                            success = true,
                            phRateVnd = phVnd,
                            idRateVnd = idVnd,
                            myRateVnd = myVnd,
                            thRateVnd = thVnd,
                            message = "Tỷ giá hôm nay (+10%): 1₱=${phVnd.toLong()}đ • 1Rp=${idVnd}đ • 1RM=${myVnd.toLong()}đ • 1฿=${thVnd.toLong()}đ"
                        )
                    }
                }
            } catch (_: Exception) {}
        }
        LiveExchangeRateResult(
            success = false,
            message = "Không lấy được tỷ giá online — kiểm tra mạng rồi thử lại"
        )
    }

    // --- Google Sheet CSV Credential Fetch & Parser ---

    data class SheetCredentialRow(
        val code: String,
        val usersByRegion: Map<ShopeeRegion, String>,
        val affIdsByRegion: Map<ShopeeRegion, String> = emptyMap()
    )

    data class SheetCredentialParseResult(
        val success: Boolean,
        val rows: List<SheetCredentialRow> = emptyList(),
        val defaultPassword: String = "Khoa01@c",
        val resolvedColumnsSummary: String = "",
        val errorMessage: String = ""
    )

    suspend fun fetchGoogleSheetCredentials(
        rawSheetUrl: String,
        passwordOverride: String = "",
        columnConfig: GoogleSheetSyncConfig = GoogleSheetSyncConfig()
    ): SheetCredentialParseResult = withContext(Dispatchers.IO) {
        val csvUrl = buildGoogleSheetCsvUrl(rawSheetUrl)
            ?: return@withContext SheetCredentialParseResult(
                success = false,
                errorMessage = "Link Google Sheet không hợp lệ"
            )
        try {
            val req = Request.Builder()
                .url(csvUrl)
                .addHeader("User-Agent", DESKTOP_UA)
                .addHeader("Accept", "text/csv,text/plain,*/*")
                .get()
                .build()

            sheetClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SheetCredentialParseResult(
                        success = false,
                        errorMessage = "Không tải được Sheet (HTTP ${resp.code})"
                    )
                }
                val body = resp.body?.string().orEmpty()
                val trimmedHead = body.trimStart().take(64).lowercase(Locale.US)
                if (body.isBlank() || trimmedHead.startsWith("<!doctype") || trimmedHead.startsWith("<html")) {
                    return@withContext SheetCredentialParseResult(
                        success = false,
                        errorMessage = "Sheet chưa mở quyền xem công khai (Anyone with the link)"
                    )
                }

                val rows = parseCsvRows(body)
                if (rows.size < 2) {
                    return@withContext SheetCredentialParseResult(
                        success = false,
                        errorMessage = "Sheet không có đủ dòng dữ liệu (${rows.size} dòng)"
                    )
                }

                val header = rows[0].map { it.trim().uppercase(Locale.US) }

                val phOverride = parseSheetColumnIndex(columnConfig.phCol)
                val myOverride = parseSheetColumnIndex(columnConfig.myCol)
                val idOverride = parseSheetColumnIndex(columnConfig.idCol)
                val vnOverride = parseSheetColumnIndex(columnConfig.vnCol)
                val thOverride = parseSheetColumnIndex(columnConfig.thCol)
                val codeOverride = parseSheetColumnIndex(columnConfig.codeCol)

                val phCol = phOverride
                    ?: header.indexOfFirst {
                        it == "PH" || it == "USER PH" || it == "USERNAME PH" || it == "SHOPEE PH" || it == "TK PH"
                    }.takeIf { it >= 0 }
                    ?: 5
                val myCol = myOverride
                    ?: header.indexOfFirst {
                        it == "MY" || it == "USER MY" || it == "USERNAME MY" || it == "SHOPEE MY" || it == "TK MY"
                    }.takeIf { it >= 0 }
                    ?: 8
                val idCol = idOverride
                    ?: header.indexOfFirst {
                        it == "ID" || it == "USER ID" || it == "USERNAME ID" || it == "SHOPEE ID" || it == "TK ID"
                    }.takeIf { it >= 0 }
                    ?: 11
                val vnCol = vnOverride
                    ?: header.indexOfFirst {
                        it == "VN" || it == "USER VN" || it == "USERNAME VN" || it == "SHOPEE VN" || it == "TK VN"
                    }.takeIf { it >= 0 }
                    ?: 15
                val thCol = thOverride
                    ?: header.indexOfFirst {
                        it == "TH" || it == "USER TH" || it == "USERNAME TH" || it == "SHOPEE TH" || it == "TK TH"
                    }.takeIf { it >= 0 }
                    ?: -1
                val codeCol = codeOverride
                    ?: header.indexOfFirst {
                        it == "CODE" || it == "ACCOUNT" || it == "NAME" || it == "TÊN TK" || it == "TEN TK" ||
                            it == "MÃ TK" || it == "MA TK" || it == "ID TK" || it == "PROFILE"
                    }.takeIf { it >= 0 }
                    ?: if (phCol > 0) phCol - 1 else 4

                val reservedCols = setOf(phCol, myCol, idCol, vnCol, thCol, codeCol).filter { it >= 0 }.toSet()
                fun resolveAffCol(headerIdx: Int, userCol: Int): Int {
                    if (headerIdx >= 0) return headerIdx
                    if (userCol < 0) return -1
                    val next = userCol + 1
                    return if (next !in reservedCols) next else -1
                }

                val phAffCol = resolveAffCol(header.indexOfFirst { it == "ID AFFILIATE" || it == "ID AFF PH" }, phCol)
                val myAffCol = resolveAffCol(header.indexOfFirst { it == "ID AFF MY" }, myCol)
                val idAffCol = resolveAffCol(header.indexOfFirst { it == "ID AFF ID" }, idCol)
                val vnAffCol = resolveAffCol(header.indexOfFirst { it == "ID AFF VN" }, vnCol)
                val thAffCol = resolveAffCol(header.indexOfFirst { it == "ID AFF TH" }, thCol)

                val detectedPassCol = header.indexOfFirst {
                    it.contains("TK SHOPEE") || it == "PASS" || it == "PASSWORD" || it == "MẬT KHẨU"
                }
                val passCol = when {
                    detectedPassCol >= 0 -> detectedPassCol
                    3 !in reservedCols -> 3
                    else -> -1
                }

                val sheetPass = if (passCol >= 0) {
                    rows.getOrNull(1)?.getOrNull(passCol)?.trim().orEmpty()
                } else {
                    ""
                }
                val resolvedPassword = passwordOverride.trim()
                    .ifEmpty { sheetPass }
                    .ifEmpty { "Khoa01@c" }

                val headerKeywords = setOf(
                    "PH", "MY", "ID", "VN", "TH", "USER", "USERNAME", "ACCOUNT",
                    "PASS", "PASSWORD", "CODE", "NAME", "SHOPEE", "TK", "PROFILE"
                )

                val parsedRows = ArrayList<SheetCredentialRow>()
                for (rIdx in 1 until rows.size) {
                    val row = rows[rIdx]
                    val rawCode = row.getOrNull(codeCol)?.trim().orEmpty()
                    val code = if (rIdx == 1 && rawCode.uppercase(Locale.US) in headerKeywords) "" else rawCode
                    val regionMap = LinkedHashMap<ShopeeRegion, String>()
                    val affIdMap = LinkedHashMap<ShopeeRegion, String>()

                    fun putIfValid(region: ShopeeRegion, colIdx: Int, affColIdx: Int) {
                        if (colIdx >= 0) {
                            val v = row.getOrNull(colIdx)?.trim().orEmpty()
                            val skipSubHeader = (rIdx == 1 && v.uppercase(Locale.US) in headerKeywords)
                            if (!skipSubHeader && isValidShopeeUsername(v)) {
                                regionMap[region] = v
                            }
                        }
                        if (affColIdx >= 0) {
                            val aff = row.getOrNull(affColIdx)?.trim().orEmpty()
                            if (aff.length >= 6 && aff.all { it.isDigit() }) {
                                affIdMap[region] = aff
                            }
                        }
                    }

                    putIfValid(ShopeeRegion.PH, phCol, phAffCol)
                    putIfValid(ShopeeRegion.MY, myCol, myAffCol)
                    putIfValid(ShopeeRegion.ID, idCol, idAffCol)
                    putIfValid(ShopeeRegion.VN, vnCol, vnAffCol)
                    putIfValid(ShopeeRegion.TH, thCol, thAffCol)

                    if (code.isNotEmpty() || regionMap.isNotEmpty()) {
                        parsedRows.add(SheetCredentialRow(code = code, usersByRegion = regionMap, affIdsByRegion = affIdMap))
                    }
                }

                val thSummary = if (thCol >= 0) " • TH:${columnIndexToLetter(thCol)}" else ""
                val colsSummary = "Mã:${columnIndexToLetter(codeCol)} • VN:${columnIndexToLetter(vnCol)} • PH:${columnIndexToLetter(phCol)} • ID:${columnIndexToLetter(idCol)} • MY:${columnIndexToLetter(myCol)}$thSummary"

                SheetCredentialParseResult(
                    success = true,
                    rows = parsedRows,
                    defaultPassword = resolvedPassword,
                    resolvedColumnsSummary = colsSummary
                )
            }
        } catch (e: Exception) {
            SheetCredentialParseResult(
                success = false,
                errorMessage = "Lỗi tải Sheet: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun parseSheetColumnIndex(raw: String): Int? {
        val cleaned = GoogleSheetSyncConfig.normalizeColumnInput(raw)
        if (cleaned.isEmpty()) return null
        if (cleaned.all { it in 'A'..'Z' } && cleaned.length <= 3) {
            var acc = 0
            for (ch in cleaned) {
                acc = acc * 26 + (ch - 'A' + 1)
            }
            val zeroBased = acc - 1
            return if (zeroBased in 0..701) zeroBased else null
        }
        if (cleaned.all { it in '0'..'9' } && cleaned.length <= 3) {
            val oneBased = cleaned.toIntOrNull() ?: return null
            return if (oneBased in 1..702) oneBased - 1 else null
        }
        return null
    }

    private fun columnIndexToLetter(index: Int): String {
        if (index < 0) return "-"
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun buildGoogleSheetCsvUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.contains("export?format=csv", ignoreCase = true) ||
            trimmed.contains("output=csv", ignoreCase = true)
        ) {
            return trimmed
        }
        val idMatch = Regex("/d/([a-zA-Z0-9_-]+)").find(trimmed) ?: return null
        val sheetId = idMatch.groupValues[1]
        val gidMatch = Regex("[?#&]gid=(\\d+)").find(trimmed)
        val gid = gidMatch?.groupValues?.getOrNull(1) ?: "0"
        return "https://docs.google.com/spreadsheets/d/$sheetId/export?format=csv&gid=$gid"
    }

    private fun isValidShopeeUsername(raw: String): Boolean {
        if (raw.length !in 2..64) return false
        if (raw.startsWith("http", ignoreCase = true)) return false
        for (ch in raw) {
            val ok = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') ||
                ch == '.' || ch == '_' || ch == '-' || ch == '@' || ch == '+'
            if (!ok) return false
        }
        return true
    }

    private fun parseCsvRows(content: String): List<List<String>> {
        val clean = if (content.startsWith("\uFEFF")) content.substring(1) else content
        val rows = ArrayList<List<String>>()
        var currentRow = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = clean.length
        while (i < len) {
            val c = clean[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && clean[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < len && clean[i + 1] == '\n') i++
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = ArrayList()
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = ArrayList()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }

    private fun convertToUnixTimestamps(dateRangeStr: String, region: ShopeeRegion): Pair<Long, Long> {
        return try {
            val format = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US)
            format.timeZone = TimeZone.getTimeZone("GMT${region.timezoneOffset}")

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
                val startDate = format.parse("${dateRangeStr.trim()} 00:00:00")
                val endDate = format.parse("${dateRangeStr.trim()} 23:59:59")
                val startSec = (startDate?.time ?: 0L) / 1000L
                val endSec = (endDate?.time ?: 0L) / 1000L
                Pair(startSec, endSec)
            }
        } catch (_: Exception) {
            val now = System.currentTimeMillis() / 1000L
            Pair(now - 86400, now)
        }
    }
}
