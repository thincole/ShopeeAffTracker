import Foundation

private final class NoRedirectDelegate: NSObject, URLSessionTaskDelegate {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

final class ShopeeApiService: @unchecked Sendable {
    private static let mobileRnUserAgent =
        "Mozilla/5.0 (Linux; Android 13; TIGER 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.0.0 Mobile Safari/537.36 Shopee"
    private static let appNativeUserAgent =
        "Android app Shopee appver=36448 app_type=1"
    private static let desktopUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    private let session: URLSession
    private let signSession: URLSession
    private let noRedirectDelegate = NoRedirectDelegate()
    private let cacheLock = NSLock()
    private var closedMonthVideoCache: [String: Int] = [:]

    init() {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 14
        config.timeoutIntervalForResource = 40
        config.httpMaximumConnectionsPerHost = 6
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.httpCookieStorage = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.session = URLSession(configuration: config, delegate: noRedirectDelegate, delegateQueue: nil)

        let signCfg = URLSessionConfiguration.ephemeral
        signCfg.timeoutIntervalForRequest = 5
        signCfg.timeoutIntervalForResource = 8
        signCfg.httpShouldSetCookies = false
        signCfg.httpCookieAcceptPolicy = .never
        self.signSession = URLSession(configuration: signCfg)
    }

    // MARK: - Cookie Utilities

    static func parseCookieMap(_ raw: String) -> (order: [String], map: [String: String]) {
        var order: [String] = []
        var map: [String: String] = [:]
        for part in raw.split(separator: ";") {
            let trimmed = part.trimmingCharacters(in: .whitespacesAndNewlines)
            guard let eq = trimmed.firstIndex(of: "=") else { continue }
            let k = String(trimmed[..<eq]).trimmingCharacters(in: .whitespacesAndNewlines)
            let v = String(trimmed[trimmed.index(after: eq)...]).trimmingCharacters(in: .whitespacesAndNewlines)
            guard !k.isEmpty else { continue }
            if map[k] == nil { order.append(k) }
            map[k] = v
        }
        return (order, map)
    }

    static func serializeCookieMap(order: [String], map: [String: String]) -> String {
        return order.compactMap { k -> String? in
            guard let v = map[k], !v.isEmpty else { return nil }
            return "\(k)=\(v)"
        }.joined(separator: "; ")
    }

    static func mergeSetCookies(
        from httpResponse: HTTPURLResponse,
        url: URL,
        order: inout [String],
        map: inout [String: String]
    ) -> Bool {
        var stringHeaders: [String: String] = [:]
        for (k, v) in httpResponse.allHeaderFields {
            stringHeaders[String(describing: k)] = String(describing: v)
        }
        let parsed = HTTPCookie.cookies(withResponseHeaderFields: stringHeaders, for: url)
        let now = Date()
        var changed = false
        for c in parsed {
            let val = c.value.trimmingCharacters(in: .whitespacesAndNewlines)
            if c.name.isEmpty ||
                val.isEmpty ||
                val == "-" ||
                val == "\"\"" ||
                val == "''" ||
                val.lowercased() == "deleted" {
                continue
            }
            if let exp = c.expiresDate, exp <= now {
                continue
            }
            if map[c.name] != val {
                if map[c.name] == nil { order.append(c.name) }
                map[c.name] = val
                changed = true
            }
        }
        return changed
    }

    static func extractAnchorCookies(_ rawCookie: String) -> [String: String] {
        let (_, map) = parseCookieMap(rawCookie)
        var out: [String: String] = [:]
        for key in ["SPC_F", "SC_DFP", "SPC_CLIENTID"] {
            if let v = map[key], !v.isEmpty, v != "-" {
                out[key] = v
            }
        }
        return out
    }

    // MARK: - PhoneSign Gateway (https://sign.aptm.io.vn/api/sign)

    func testPhoneSign(config: PhoneSignConfig) async -> (Bool, String) {
        let base = config.baseUrl.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard !base.isEmpty, let url = URL(string: "\(base)/api/debug_info") else {
            return (false, "Chưa nhập URL PhoneSign")
        }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.setValue("close", forHTTPHeaderField: "Connection")
        let key = config.apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if !key.isEmpty { req.setValue(key, forHTTPHeaderField: "X-API-Key") }

        do {
            let (data, resp) = try await signSession.data(for: req)
            guard let http = resp as? HTTPURLResponse else {
                return (false, "Không nhận được phản hồi")
            }
            if !(200...299).contains(http.statusCode) {
                return (false, "HTTP \(http.statusCode)")
            }
            if let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
                let model = parseString(root["model"]) ?? "PhoneSign"
                let sdkLoaded = (root["sdk_loaded"] as? Bool) ?? true
                return sdkLoaded
                    ? (true, "Kết nối OK (\(model) • SDK sẵn sàng)")
                    : (false, "Đã kết nối nhưng SDK chưa nạp (\(model))")
            }
            return (true, "Kết nối OK")
        } catch {
            return (false, "Lỗi kết nối: \(error.localizedDescription)")
        }
    }

    private func signViaPhoneSign(
        targetUrl: String,
        body: String = "",
        config: PhoneSignConfig
    ) async -> [String: String] {
        guard config.enabled else { return [:] }
        let base = config.baseUrl.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard !base.isEmpty, let url = URL(string: "\(base)/api/sign") else { return [:] }

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.setValue("close", forHTTPHeaderField: "Connection")
        let key = config.apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if !key.isEmpty { req.setValue(key, forHTTPHeaderField: "X-API-Key") }

        let payload: [String: Any] = ["url": targetUrl, "body": body]
        req.httpBody = try? JSONSerialization.data(withJSONObject: payload)

        do {
            let (data, resp) = try await signSession.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  let root = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                return [:]
            }
            let source = (root["data"] as? [String: Any])
                ?? (root["headers"] as? [String: Any])
                ?? root

            var signed: [String: String] = [:]
            for (k, v) in source {
                if let s = parseString(v)?.trimmingCharacters(in: .whitespacesAndNewlines),
                   !k.isEmpty, !s.isEmpty {
                    signed[k] = s
                }
            }
            if signed["af-ac-enc-sz-token"] == nil {
                if let tokenPair = signed.first(where: { $0.key.lowercased() != "x-sap-ri" && $0.value.count > 100 }) {
                    signed["af-ac-enc-sz-token"] = tokenPair.value
                }
            }
            return signed
        } catch {
            return [:]
        }
    }

    private func makeAffiliateRequest(
        url: URL,
        region: ShopeeRegion,
        cookieStr: String,
        csrfToken: String = "",
        signedHeaders: [String: String] = [:],
        refererPath: String = "/report/conversion_report"
    ) -> URLRequest {
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.httpShouldHandleCookies = false
        request.setValue(cookieStr, forHTTPHeaderField: "Cookie")
        request.setValue(Self.mobileRnUserAgent, forHTTPHeaderField: "User-Agent")
        request.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
        request.setValue(region.languageCode, forHTTPHeaderField: "X-Shopee-Language")
        request.setValue("1", forHTTPHeaderField: "Affiliate-Program-Type")
        request.setValue("rn", forHTTPHeaderField: "x-api-source")
        request.setValue(region.appId, forHTTPHeaderField: "x-requested-with")
        request.setValue("https://\(region.affiliateDomain)\(refererPath)", forHTTPHeaderField: "Referer")
        if !csrfToken.isEmpty {
            request.setValue(csrfToken, forHTTPHeaderField: "X-CSRFToken")
            request.setValue(csrfToken, forHTTPHeaderField: "CSRF-token")
        }
        for (k, v) in signedHeaders where !k.isEmpty && !v.isEmpty {
            request.setValue(v, forHTTPHeaderField: k)
        }
        return request
    }

    private func isRateLimited(httpStatus: Int, root: [String: Any]?) -> Bool {
        if httpStatus == 418 || httpStatus == 429 { return true }
        if let root = root {
            if parseInt(root["error"]) == 90309999 || parseInt(root["code"]) == 90309999 {
                return true
            }
        }
        return false
    }

    private func isDeadSession(httpStatus: Int, root: [String: Any]?) -> Bool {
        if httpStatus == 401 || httpStatus == 403 { return true }
        if let root = root {
            if let isLogin = root["is_login"] as? Bool, !isLogin { return true }
            let code = parseInt(root["code"])
            let err = parseInt(root["error"])
            if code == 30001 || code == 30002 || code == 100000 || err == 19 {
                return true
            }
        }
        return false
    }

    // MARK: - Layer 1 Silent Cookie Auto-Refresh

    func silentRefreshCookie(
        account: ShopeeAccount,
        phoneSignConfig: PhoneSignConfig
    ) async -> SilentRefreshResult {
        let raw = account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !raw.isEmpty else {
            return SilentRefreshResult(success: false, updatedCookie: nil, message: "Chưa có cookie")
        }

        let region = account.region
        var (order, map) = Self.parseCookieMap(raw)
        var changed = false

        do {
            // 1. Trigger Shopee session refresh bridge
            if let bridgeUrl = URL(string: "https://\(region.mainDomain)/?is_from_login=true") {
                var bridgeReq = URLRequest(url: bridgeUrl)
                bridgeReq.httpMethod = "GET"
                bridgeReq.httpShouldHandleCookies = false
                bridgeReq.setValue(Self.serializeCookieMap(order: order, map: map), forHTTPHeaderField: "Cookie")
                bridgeReq.setValue(Self.mobileRnUserAgent, forHTTPHeaderField: "User-Agent")
                bridgeReq.setValue("https://\(region.mainDomain)/", forHTTPHeaderField: "Referer")
                let (_, resp) = try await session.data(for: bridgeReq)
                if let http = resp as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: http, url: bridgeUrl, order: &order, map: &map) {
                        changed = true
                    }
                }
            }

            // 2. Verify via affiliate /api/v3/user/profile
            if let profUrl = URL(string: "https://\(region.affiliateDomain)/api/v3/user/profile") {
                let signed = await signViaPhoneSign(targetUrl: profUrl.absoluteString, config: phoneSignConfig)
                let req = makeAffiliateRequest(
                    url: profUrl,
                    region: region,
                    cookieStr: Self.serializeCookieMap(order: order, map: map),
                    csrfToken: map["csrftoken"] ?? "",
                    signedHeaders: signed,
                    refererPath: "/dashboard/performance"
                )
                let (data, resp) = try await session.data(for: req)
                if let http = resp as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: http, url: profUrl, order: &order, map: &map) {
                        changed = true
                    }
                    if (200...299).contains(http.statusCode),
                       let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                       parseInt(root["code"]) == 0,
                       root["data"] is [String: Any] {
                        return SilentRefreshResult(
                            success: true,
                            updatedCookie: Self.serializeCookieMap(order: order, map: map),
                            message: changed ? "Đã tự hồi cookie ngầm" : "Cookie vẫn còn sống"
                        )
                    }
                }
            }

            // 3. Fallback verify via sv.shopee.{tld}/api/v2/user/detail
            if let svUrl = URL(string: "https://\(region.svDomain)/api/v2/user/detail") {
                var svReq = URLRequest(url: svUrl)
                svReq.httpMethod = "GET"
                svReq.httpShouldHandleCookies = false
                svReq.setValue(Self.serializeCookieMap(order: order, map: map), forHTTPHeaderField: "Cookie")
                svReq.setValue(Self.appNativeUserAgent, forHTTPHeaderField: "User-Agent")
                svReq.setValue("application/json", forHTTPHeaderField: "Accept")
                let (data, resp) = try await session.data(for: svReq)
                if let http = resp as? HTTPURLResponse {
                    _ = Self.mergeSetCookies(from: http, url: svUrl, order: &order, map: &map)
                    if (200...299).contains(http.statusCode),
                       let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                       parseInt(root["code"]) == 0,
                       let d = root["data"] as? [String: Any] {
                        let uid = parseString(d["shopee_user_id"]) ?? parseString(d["user_id"]) ?? ""
                        if !uid.isEmpty && uid != "0" {
                            if map["SPC_U"] == nil { order.append("SPC_U") }
                            map["SPC_U"] = uid
                            return SilentRefreshResult(
                                success: true,
                                updatedCookie: Self.serializeCookieMap(order: order, map: map),
                                message: "Đã hồi phiên qua Shopee Video API"
                            )
                        }
                    }
                }
            }

            return SilentRefreshResult(
                success: false,
                updatedCookie: nil,
                message: "Cookie hết hạn — mở đăng nhập để lấy mới"
            )
        } catch {
            return SilentRefreshResult(
                success: false,
                updatedCookie: nil,
                message: "Lỗi mạng: \(error.localizedDescription)"
            )
        }
    }

    func fetchUserProfile(cookieStr: String, region: ShopeeRegion = .vn) async -> String? {
        guard let url = URL(string: "https://\(region.affiliateDomain)/api/v3/user/profile") else {
            return nil
        }

        let request = makeAffiliateRequest(
            url: url,
            region: region,
            cookieStr: cookieStr,
            refererPath: "/dashboard/performance"
        )

        do {
            let (data, response) = try await session.data(for: request)
            guard let httpResponse = response as? HTTPURLResponse,
                  (200...299).contains(httpResponse.statusCode),
                  !data.isEmpty,
                  let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  parseInt(root["code"]) == 0,
                  let dataObj = root["data"] as? [String: Any] else {
                return nil
            }

            if let nickName = parseString(dataObj["nick_name"]),
               !nickName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return nickName
            }
            if let shopeeUser = parseString(dataObj["shopee_user_name"]),
               !shopeeUser.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return shopeeUser
            }
            return "Shopee Account"
        } catch {
            return nil
        }
    }

    // MARK: - ON-DEMAND ONLY: Video Count & Dashboard Clicks

    func fetchPostedVideoCount(
        account: ShopeeAccount,
        onCookieUpdated: (@Sendable (String) async -> Void)? = nil
    ) async -> Int? {
        let cookie = account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cookie.isEmpty else { return nil }

        let region = account.region
        let identity = extractCookieIdentity(cookie)
        let (currentDay, monthEnds) = recentMonthEndDates(for: region, count: 24)

        var total = 0
        var zeroStreak = 0
        let batchSize = 3
        var idx = 0

        while idx < monthEnds.count {
            let batchEnd = min(idx + batchSize, monthEnds.count)
            let batchOffsets = Array(idx..<batchEnd)

            let batchResults = await withTaskGroup(of: (Int, Int?).self) { group -> [(Int, Int?)] in
                for monthOffset in batchOffsets {
                    let endDate = monthEnds[monthOffset]
                    let canCache = (monthOffset >= 2) || (monthOffset == 1 && currentDay >= 3)
                    let cacheKey = "\(region.code)|\(identity)|\(endDate)"

                    group.addTask {
                        if canCache, let cached = self.cachedMonthCount(for: cacheKey) {
                            return (monthOffset, cached)
                        }
                        let fetched = await self.fetchMonthlyVideoCountWithRetry(
                            endDate: endDate,
                            cookie: cookie,
                            region: region
                        )
                        if let val = fetched, canCache {
                            self.storeCachedMonthCount(val, for: cacheKey)
                        }
                        return (monthOffset, fetched)
                    }
                }

                var collected: [(Int, Int?)] = []
                for await pair in group {
                    collected.append(pair)
                }
                return collected.sorted { $0.0 < $1.0 }
            }

            for (_, maybeCount) in batchResults {
                guard let count = maybeCount else {
                    return nil
                }
                total += count
                if count == 0 {
                    zeroStreak += 1
                    let stopThreshold = total > 0 ? 3 : 6
                    if zeroStreak >= stopThreshold {
                        return total
                    }
                } else {
                    zeroStreak = 0
                }
            }

            idx = batchEnd
            if idx < monthEnds.count {
                try? await Task.sleep(nanoseconds: 150_000_000)
            }
        }

        _ = onCookieUpdated
        return total
    }

    func fetchDashboardClicks(
        account: ShopeeAccount,
        reportDateStr: String,
        phoneSignConfig: PhoneSignConfig,
        onCookieUpdated: (@Sendable (String) async -> Void)? = nil
    ) async -> Int? {
        let raw = account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !raw.isEmpty else { return nil }
        var (order, map) = Self.parseCookieMap(raw)
        var dirty = false
        let (startSec, endSec) = convertToUnixTimestamps(dateRangeStr: reportDateStr, region: account.region)

        for path in ["/api/v3/dashboard/detail", "/api/v1/dashboard/detail"] {
            let urlStr = "https://\(account.region.affiliateDomain)\(path)?start_time=\(startSec)&end_time=\(endSec)"
            guard let url = URL(string: urlStr) else { continue }
            let signed = await signViaPhoneSign(targetUrl: urlStr, config: phoneSignConfig)
            let req = makeAffiliateRequest(
                url: url,
                region: account.region,
                cookieStr: Self.serializeCookieMap(order: order, map: map),
                csrfToken: map["csrftoken"] ?? "",
                signedHeaders: signed,
                refererPath: "/dashboard/performance"
            )
            do {
                let (data, resp) = try await session.data(for: req)
                if let http = resp as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: http, url: url, order: &order, map: &map) {
                        dirty = true
                    }
                    if (200...299).contains(http.statusCode),
                       let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                       parseInt(root["code"]) == 0,
                       let d = root["data"] as? [String: Any] {
                        for k in ["clicks", "click_count", "total_clicks", "click_sum", "clicks_sum", "item_click_count"] {
                            if let v = parseInt(d[k]) {
                                if dirty { await onCookieUpdated?(Self.serializeCookieMap(order: order, map: map)) }
                                return v
                            }
                        }
                    }
                }
            } catch {}
        }
        if dirty { await onCookieUpdated?(Self.serializeCookieMap(order: order, map: map)) }
        return nil
    }

    private func cachedMonthCount(for key: String) -> Int? {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        return closedMonthVideoCache[key]
    }

    private func storeCachedMonthCount(_ value: Int, for key: String) {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        closedMonthVideoCache[key] = value
    }

    private func extractCookieIdentity(_ cookie: String) -> String {
        for part in cookie.split(separator: ";") {
            let trimmed = part.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.hasPrefix("SPC_U=") {
                let uid = String(trimmed.dropFirst("SPC_U=".count)).trimmingCharacters(in: .whitespacesAndNewlines)
                if !uid.isEmpty { return "u_\(uid)" }
            }
        }
        return "h_\(cookie.count)_\(cookie.prefix(24))_\(cookie.suffix(24))"
    }

    private func recentMonthEndDates(for region: ShopeeRegion, count: Int) -> (Int, [String]) {
        let tz = TimeZone(secondsFromGMT: region.timezoneSeconds) ?? AppFormatters.vnTimeZone
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz

        let comps = cal.dateComponents([.year, .month, .day], from: Date())
        var year = comps.year ?? 2026
        var month = comps.month ?? 1
        let day = comps.day ?? 1

        var dates: [String] = []
        dates.reserveCapacity(count)

        for _ in 0..<count {
            var firstComps = DateComponents()
            firstComps.year = year
            firstComps.month = month
            firstComps.day = 1
            let lastDay: Int
            if let firstDate = cal.date(from: firstComps),
               let range = cal.range(of: .day, in: .month, for: firstDate) {
                lastDay = range.count
            } else {
                lastDay = 28
            }
            dates.append(String(format: "%04d-%02d-%02d", year, month, lastDay))

            month -= 1
            if month == 0 {
                month = 12
                year -= 1
            }
        }
        return (day, dates)
    }

    private func fetchMonthlyVideoCountWithRetry(
        endDate: String,
        cookie: String,
        region: ShopeeRegion
    ) async -> Int? {
        if let first = await fetchCreatorMonthlyVideoTotal(endDate: endDate, cookie: cookie, region: region) {
            return first
        }
        try? await Task.sleep(nanoseconds: 250_000_000)
        return await fetchCreatorMonthlyVideoTotal(endDate: endDate, cookie: cookie, region: region)
    }

    private func fetchCreatorMonthlyVideoTotal(
        endDate: String,
        cookie: String,
        region: ShopeeRegion
    ) async -> Int? {
        let creatorBase = "https://\(region.creatorDomain)"
        let urlStr = "\(creatorBase)/supply/api/sellercenter/video/v2/videolist?page=1&pageSize=1&name=&orderBy=&sort=&timeDim=1m&endDate=\(endDate)"
        guard let url = URL(string: urlStr) else { return nil }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.httpShouldHandleCookies = false
        request.setValue(cookie, forHTTPHeaderField: "Cookie")
        request.setValue(Self.desktopUserAgent, forHTTPHeaderField: "User-Agent")
        request.setValue("\(creatorBase)/insight/video/list", forHTTPHeaderField: "Referer")
        request.setValue(creatorBase, forHTTPHeaderField: "Origin")
        request.setValue(region.languageCode, forHTTPHeaderField: "language")
        request.setValue(region.code.lowercased(), forHTTPHeaderField: "x-region")
        request.setValue(region.domainSuffix, forHTTPHeaderField: "x-region-domain")
        request.setValue(region.timezoneOffset, forHTTPHeaderField: "x-region-timezone")
        request.setValue("live", forHTTPHeaderField: "x-env")

        do {
            let (data, response) = try await session.data(for: request)
            guard let httpResponse = response as? HTTPURLResponse,
                  (200...299).contains(httpResponse.statusCode),
                  !data.isEmpty,
                  let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let code = parseInt(root["code"]),
                  code == 0,
                  let dataObj = root["data"] as? [String: Any],
                  let total = parseInt(dataObj["total"]),
                  total >= 0 else {
                return nil
            }
            return total
        } catch {
            return nil
        }
    }

    // MARK: - Commission Sync (Default: Commission ONLY + PhoneSign + Set-Cookie write-back + Silent Refresh)

    func fetchAccountCommission(
        account: ShopeeAccount,
        reportDate: String,
        mode: ReportMode,
        phoneSignConfig: PhoneSignConfig = PhoneSignConfig(),
        onCookieUpdated: (@Sendable (String) async -> Void)? = nil
    ) async -> AccountCommissionDetail {
        let trimmedCookie = account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedCookie.isEmpty else {
            return AccountCommissionDetail(
                accountId: account.id,
                accountName: account.name,
                reportDate: reportDate,
                totalCommission: 0,
                currencySymbol: account.region.currencySymbol,
                status: "Chưa dán Cookie Shopee"
            )
        }

        let first = await fetchViaConversionReport(
            account: account,
            reportDateStr: reportDate,
            phoneSignConfig: phoneSignConfig,
            onCookieUpdated: onCookieUpdated
        )

        if first.status == "Die Cookie" {
            let refreshed = await silentRefreshCookie(account: account, phoneSignConfig: phoneSignConfig)
            if refreshed.success, let newCookie = refreshed.updatedCookie, !newCookie.isEmpty {
                await onCookieUpdated?(newCookie)
                var updatedAcc = account
                updatedAcc.cookieOrToken = newCookie
                return await fetchViaConversionReport(
                    account: updatedAcc,
                    reportDateStr: reportDate,
                    phoneSignConfig: phoneSignConfig,
                    onCookieUpdated: onCookieUpdated
                )
            }
        }
        return first
    }

    private func fetchViaConversionReport(
        account: ShopeeAccount,
        reportDateStr: String,
        phoneSignConfig: PhoneSignConfig,
        onCookieUpdated: (@Sendable (String) async -> Void)?
    ) async -> AccountCommissionDetail {
        var (cookieOrder, cookieMap) = Self.parseCookieMap(account.cookieOrToken)
        var cookieDirty = false

        let (startSec, endSec) = convertToUnixTimestamps(dateRangeStr: reportDateStr, region: account.region)

        var pageNum = 1
        let pageSize = 100
        var totalCount = 0
        var filteredNetCommRaw: Int64 = 0
        var filteredOrders = 0

        do {
            repeat {
                let urlStr = "https://\(account.region.affiliateDomain)/api/v3/report/list?start_time=\(startSec)&end_time=\(endSec)&page_num=\(pageNum)&page_size=\(pageSize)"
                guard let url = URL(string: urlStr) else { break }

                let signed = await signViaPhoneSign(targetUrl: urlStr, config: phoneSignConfig)
                var request = makeAffiliateRequest(
                    url: url,
                    region: account.region,
                    cookieStr: Self.serializeCookieMap(order: cookieOrder, map: cookieMap),
                    csrfToken: cookieMap["csrftoken"] ?? "",
                    signedHeaders: signed
                )

                var (data, response) = try await session.data(for: request)
                var httpStatus = (response as? HTTPURLResponse)?.statusCode ?? 0
                if let httpResp = response as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: httpResp, url: url, order: &cookieOrder, map: &cookieMap) {
                        cookieDirty = true
                    }
                }
                var root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]

                // Retry once with fresh PhoneSign SAP headers on 418 / 90309999
                if isRateLimited(httpStatus: httpStatus, root: root) && phoneSignConfig.enabled {
                    let retrySigned = await signViaPhoneSign(targetUrl: urlStr, config: phoneSignConfig)
                    if !retrySigned.isEmpty {
                        request = makeAffiliateRequest(
                            url: url,
                            region: account.region,
                            cookieStr: Self.serializeCookieMap(order: cookieOrder, map: cookieMap),
                            csrfToken: cookieMap["csrftoken"] ?? "",
                            signedHeaders: retrySigned
                        )
                        (data, response) = try await session.data(for: request)
                        httpStatus = (response as? HTTPURLResponse)?.statusCode ?? 0
                        if let httpResp = response as? HTTPURLResponse {
                            if Self.mergeSetCookies(from: httpResp, url: url, order: &cookieOrder, map: &cookieMap) {
                                cookieDirty = true
                            }
                        }
                        root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
                    }
                }

                if isRateLimited(httpStatus: httpStatus, root: root) {
                    if cookieDirty { await onCookieUpdated?(Self.serializeCookieMap(order: cookieOrder, map: cookieMap)) }
                    return AccountCommissionDetail(
                        accountId: account.id,
                        accountName: account.name,
                        reportDate: reportDateStr,
                        totalCommission: 0,
                        currencySymbol: account.region.currencySymbol,
                        status: "418 - Chờ",
                        errorMessage: "Shopee giới hạn tần suất"
                    )
                }

                if isDeadSession(httpStatus: httpStatus, root: root) {
                    if cookieDirty { await onCookieUpdated?(Self.serializeCookieMap(order: cookieOrder, map: cookieMap)) }
                    return AccountCommissionDetail(
                        accountId: account.id,
                        accountName: account.name,
                        reportDate: reportDateStr,
                        totalCommission: 0,
                        currencySymbol: account.region.currencySymbol,
                        status: "Die Cookie"
                    )
                }

                guard (200...299).contains(httpStatus), let rootObj = root else {
                    if cookieDirty { await onCookieUpdated?(Self.serializeCookieMap(order: cookieOrder, map: cookieMap)) }
                    return AccountCommissionDetail(
                        accountId: account.id,
                        accountName: account.name,
                        reportDate: reportDateStr,
                        totalCommission: 0,
                        currencySymbol: account.region.currencySymbol,
                        status: "Lỗi mạng",
                        errorMessage: "HTTP \(httpStatus)"
                    )
                }

                guard let code = parseInt(rootObj["code"]),
                      code == 0,
                      let dataObj = rootObj["data"] as? [String: Any] else {
                    if cookieDirty { await onCookieUpdated?(Self.serializeCookieMap(order: cookieOrder, map: cookieMap)) }
                    return AccountCommissionDetail(
                        accountId: account.id,
                        accountName: account.name,
                        reportDate: reportDateStr,
                        totalCommission: 0,
                        currencySymbol: account.region.currencySymbol,
                        status: "Die Cookie"
                    )
                }

                if pageNum == 1, let count = parseInt(dataObj["total_count"]) {
                    totalCount = count
                }

                guard let list = dataObj["list"] as? [[String: Any]], !list.isEmpty else {
                    break
                }

                for item in list {
                    let purchaseTime = parseInt64(item["purchase_time"])
                    let checkoutStatus = parseString(item["checkout_status"]) ?? ""

                    if purchaseTime >= startSec && purchaseTime <= endSec && checkoutStatus != "Invalid" {
                        filteredOrders += 1

                        let mcnComm = parseInt64(item["estimated_total_commission_with_mcn"])
                        let brandComm = parseInt64(item["total_brand_commission"])
                        let netComm = parseInt64(item["affiliate_net_commission"])
                        let estComm = parseInt64(item["estimated_total_commission"])

                        let itemComm = max(max(mcnComm, brandComm), max(netComm, estComm))
                        filteredNetCommRaw += itemComm
                    }
                }

                pageNum += 1
            } while ((pageNum - 1) * pageSize < totalCount && pageNum <= 15)

            if cookieDirty {
                await onCookieUpdated?(Self.serializeCookieMap(order: cookieOrder, map: cookieMap))
            }

            let finalAmount: Int64 = filteredNetCommRaw > 0 ? filteredNetCommRaw / 100_000 : 0

            return AccountCommissionDetail(
                accountId: account.id,
                accountName: account.name,
                reportDate: reportDateStr,
                totalCommission: finalAmount,
                currencySymbol: account.region.currencySymbol,
                reconciledPayment: 0,
                clickCount: totalCount > 0 ? totalCount : filteredOrders,
                orderCount: filteredOrders,
                status: "Thành công"
            )
        } catch {
            if cookieDirty {
                await onCookieUpdated?(Self.serializeCookieMap(order: cookieOrder, map: cookieMap))
            }
            return AccountCommissionDetail(
                accountId: account.id,
                accountName: account.name,
                reportDate: reportDateStr,
                totalCommission: 0,
                currencySymbol: account.region.currencySymbol,
                status: "Lỗi mạng",
                errorMessage: error.localizedDescription
            )
        }
    }

    private func convertToUnixTimestamps(dateRangeStr: String, region: ShopeeRegion) -> (Int64, Int64) {
        let formatter = DateFormatter()
        formatter.dateFormat = "dd-MM-yyyy HH:mm:ss"
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: region.timezoneSeconds) ?? AppFormatters.vnTimeZone

        if dateRangeStr.contains("~") {
            let parts = dateRangeStr.components(separatedBy: "~")
            if parts.count >= 2 {
                let startPart = parts[0].trimmingCharacters(in: .whitespacesAndNewlines)
                let endPart = parts[1].trimmingCharacters(in: .whitespacesAndNewlines)
                if let startDate = formatter.date(from: "\(startPart) 00:00:00"),
                   let endDate = formatter.date(from: "\(endPart) 23:59:59") {
                    return (Int64(startDate.timeIntervalSince1970), Int64(endDate.timeIntervalSince1970))
                }
            }
        } else {
            let trimmed = dateRangeStr.trimmingCharacters(in: .whitespacesAndNewlines)
            if let startDate = formatter.date(from: "\(trimmed) 00:00:00"),
               let endDate = formatter.date(from: "\(trimmed) 23:59:59") {
                return (Int64(startDate.timeIntervalSince1970), Int64(endDate.timeIntervalSince1970))
            }
        }

        let now = Int64(Date().timeIntervalSince1970)
        return (now - 86_400, now)
    }

    private func parseInt64(_ value: Any?) -> Int64 {
        if let n = value as? Int64 { return n }
        if let n = value as? Int { return Int64(n) }
        if let n = value as? Double { return Int64(n) }
        if let n = value as? NSNumber { return n.int64Value }
        if let s = value as? String {
            let trimmed = s.trimmingCharacters(in: .whitespacesAndNewlines)
            if let v = Int64(trimmed) { return v }
            if let d = Double(trimmed) { return Int64(d) }
        }
        return 0
    }

    private func parseInt(_ value: Any?) -> Int? {
        if let n = value as? Int { return n }
        if let n = value as? Int64 { return Int(n) }
        if let n = value as? Double { return Int(n) }
        if let n = value as? NSNumber { return n.intValue }
        if let s = value as? String {
            return Int(s.trimmingCharacters(in: .whitespacesAndNewlines))
        }
        return nil
    }

    private func parseString(_ value: Any?) -> String? {
        if let s = value as? String { return s }
        if let n = value as? NSNumber { return n.stringValue }
        return nil
    }
}
