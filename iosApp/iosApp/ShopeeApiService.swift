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
    private let fastRefreshSession: URLSession
    private let signSession: URLSession
    private let sheetSession: URLSession
    private let noRedirectDelegate = NoRedirectDelegate()
    private let cacheLock = NSLock()
    private var closedMonthVideoCache: [String: Int] = [:]
    // Circuit-breaker: if PhoneSign fails, pause hitting it for 45s so bulk sync never stalls
    private var phoneSignPauseUntil: Date = .distantPast

    init() {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 8
        config.timeoutIntervalForResource = 25
        config.httpMaximumConnectionsPerHost = 12
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.httpCookieStorage = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.session = URLSession(configuration: config, delegate: noRedirectDelegate, delegateQueue: nil)

        let fastCfg = URLSessionConfiguration.ephemeral
        fastCfg.timeoutIntervalForRequest = 4
        fastCfg.timeoutIntervalForResource = 5
        fastCfg.httpMaximumConnectionsPerHost = 10
        fastCfg.httpShouldSetCookies = false
        fastCfg.httpCookieAcceptPolicy = .never
        fastCfg.httpCookieStorage = nil
        fastCfg.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.fastRefreshSession = URLSession(configuration: fastCfg, delegate: noRedirectDelegate, delegateQueue: nil)

        let signCfg = URLSessionConfiguration.ephemeral
        signCfg.timeoutIntervalForRequest = 4
        signCfg.timeoutIntervalForResource = 6
        signCfg.httpShouldSetCookies = false
        signCfg.httpCookieAcceptPolicy = .never
        self.signSession = URLSession(configuration: signCfg)

        // Google Sheet CSV export needs default redirect following (307 -> googleusercontent.com)
        let sheetCfg = URLSessionConfiguration.ephemeral
        sheetCfg.timeoutIntervalForRequest = 15
        sheetCfg.timeoutIntervalForResource = 30
        sheetCfg.httpShouldSetCookies = false
        sheetCfg.httpCookieAcceptPolicy = .never
        sheetCfg.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.sheetSession = URLSession(configuration: sheetCfg)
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

    static func hasRefreshTokens(_ map: [String: String]) -> Bool {
        func valid(_ key: String) -> Bool {
            guard let v = map[key] else { return false }
            let trimmed = v.trimmingCharacters(in: .whitespacesAndNewlines)
            return !trimmed.isEmpty && trimmed != "-"
        }
        return valid("SPC_EC") || valid("SPC_R_T_ID") || valid("SPC_T_ID")
    }

    private func isPhoneSignPaused() -> Bool {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        return Date() < phoneSignPauseUntil
    }

    private func pausePhoneSign(seconds: TimeInterval = 45) {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        phoneSignPauseUntil = Date().addingTimeInterval(seconds)
    }

    private func resetPhoneSignPause() {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        phoneSignPauseUntil = .distantPast
    }

    // MARK: - PhoneSign Gateway (on-demand fallback when Shopee returns 418 / 90309999)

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
            resetPhoneSignPause()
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
        guard config.enabled, !isPhoneSignPaused() else { return [:] }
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
                pausePhoneSign()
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
            pausePhoneSign()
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

    /// Ultra-fast bulk refresh: single 5s GET to `shopee.{tld}/?is_from_login=true`
    /// ONLY if refresh tokens exist. Returns updated cookie ONLY when Shopee actually
    /// rotated SPC_ST / SPC_SI / SPC_EC — otherwise aborts immediately.
    private func quickTryRotateCookie(account: ShopeeAccount) async -> String? {
        var (order, map) = Self.parseCookieMap(account.cookieOrToken)
        guard Self.hasRefreshTokens(map) else { return nil }
        let oldSt = map["SPC_ST"] ?? ""
        let oldSi = map["SPC_SI"] ?? ""
        let oldEc = map["SPC_EC"] ?? ""

        guard let bridgeUrl = URL(string: "https://\(account.region.mainDomain)/?is_from_login=true") else {
            return nil
        }
        var req = URLRequest(url: bridgeUrl)
        req.httpMethod = "GET"
        req.httpShouldHandleCookies = false
        req.setValue(Self.serializeCookieMap(order: order, map: map), forHTTPHeaderField: "Cookie")
        req.setValue(Self.mobileRnUserAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("https://\(account.region.mainDomain)/", forHTTPHeaderField: "Referer")

        do {
            let (_, resp) = try await fastRefreshSession.data(for: req)
            guard let http = resp as? HTTPURLResponse else { return nil }
            let changed = Self.mergeSetCookies(from: http, url: bridgeUrl, order: &order, map: &map)
            let rotatedAuth = changed && (
                (map["SPC_ST"] ?? "") != oldSt ||
                (map["SPC_SI"] ?? "") != oldSi ||
                (map["SPC_EC"] ?? "") != oldEc
            )
            return rotatedAuth ? Self.serializeCookieMap(order: order, map: map) : nil
        } catch {
            return nil
        }
    }

    // MARK: - Full Layer 1 Silent Cookie Refresh (used by per-account Get Cookie button)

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
                let (_, resp) = try await fastRefreshSession.data(for: bridgeReq)
                if let http = resp as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: http, url: bridgeUrl, order: &order, map: &map) {
                        changed = true
                    }
                }
            }

            // 2. Verify via affiliate /api/v3/user/profile (DIRECT FIRST, PhoneSign only on 418)
            if let profUrl = URL(string: "https://\(region.affiliateDomain)/api/v3/user/profile") {
                var req = makeAffiliateRequest(
                    url: profUrl,
                    region: region,
                    cookieStr: Self.serializeCookieMap(order: order, map: map),
                    csrfToken: map["csrftoken"] ?? "",
                    refererPath: "/dashboard/performance"
                )
                var (data, resp) = try await fastRefreshSession.data(for: req)
                var statusCode = (resp as? HTTPURLResponse)?.statusCode ?? 0
                if let http = resp as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: http, url: profUrl, order: &order, map: &map) {
                        changed = true
                    }
                }
                var root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]

                if isRateLimited(httpStatus: statusCode, root: root) && phoneSignConfig.enabled {
                    let signed = await signViaPhoneSign(targetUrl: profUrl.absoluteString, config: phoneSignConfig)
                    if !signed.isEmpty {
                        req = makeAffiliateRequest(
                            url: profUrl,
                            region: region,
                            cookieStr: Self.serializeCookieMap(order: order, map: map),
                            csrfToken: map["csrftoken"] ?? "",
                            signedHeaders: signed,
                            refererPath: "/dashboard/performance"
                        )
                        (data, resp) = try await fastRefreshSession.data(for: req)
                        statusCode = (resp as? HTTPURLResponse)?.statusCode ?? 0
                        if let http = resp as? HTTPURLResponse {
                            if Self.mergeSetCookies(from: http, url: profUrl, order: &order, map: &map) {
                                changed = true
                            }
                        }
                        root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
                    }
                }

                if (200...299).contains(statusCode),
                   let rootObj = root,
                   parseInt(rootObj["code"]) == 0,
                   rootObj["data"] is [String: Any] {
                    return SilentRefreshResult(
                        success: true,
                        updatedCookie: Self.serializeCookieMap(order: order, map: map),
                        message: changed ? "Đã tự hồi cookie ngầm" : "Cookie vẫn còn sống"
                    )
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
            var req = makeAffiliateRequest(
                url: url,
                region: account.region,
                cookieStr: Self.serializeCookieMap(order: order, map: map),
                csrfToken: map["csrftoken"] ?? "",
                refererPath: "/dashboard/performance"
            )
            do {
                var (data, resp) = try await session.data(for: req)
                var httpStatus = (resp as? HTTPURLResponse)?.statusCode ?? 0
                if let http = resp as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: http, url: url, order: &order, map: &map) {
                        dirty = true
                    }
                }
                var root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]

                if isRateLimited(httpStatus: httpStatus, root: root) && phoneSignConfig.enabled {
                    let signed = await signViaPhoneSign(targetUrl: urlStr, config: phoneSignConfig)
                    if !signed.isEmpty {
                        req = makeAffiliateRequest(
                            url: url,
                            region: account.region,
                            cookieStr: Self.serializeCookieMap(order: order, map: map),
                            csrfToken: map["csrftoken"] ?? "",
                            signedHeaders: signed,
                            refererPath: "/dashboard/performance"
                        )
                        (data, resp) = try await session.data(for: req)
                        httpStatus = (resp as? HTTPURLResponse)?.statusCode ?? 0
                        if let http = resp as? HTTPURLResponse {
                            if Self.mergeSetCookies(from: http, url: url, order: &order, map: &map) {
                                dirty = true
                            }
                        }
                        root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
                    }
                }

                if (200...299).contains(httpStatus),
                   let rootObj = root,
                   parseInt(rootObj["code"]) == 0,
                   let d = rootObj["data"] as? [String: Any] {
                    for k in ["clicks", "click_count", "total_clicks", "click_sum", "clicks_sum", "item_click_count"] {
                        if let v = parseInt(d[k]) {
                            if dirty { await onCookieUpdated?(Self.serializeCookieMap(order: order, map: map)) }
                            return v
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

    // MARK: - Fast Commission Sync (Direct FIRST, PhoneSign ONLY on 418 fallback + Early Page Exit)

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

        // Fast silent rotate ONLY if cookie died AND actually contains refresh tokens
        if first.status == "Die Cookie" {
            if let rotated = await quickTryRotateCookie(account: account), !rotated.isEmpty {
                await onCookieUpdated?(rotated)
                var updatedAcc = account
                updatedAcc.cookieOrToken = rotated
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
                let urlStr = "https://\(account.region.affiliateDomain)/api/v3/report/list?start_time=\(startSec)&end_time=\(endSec)&purchase_time_s=\(startSec)&purchase_time_e=\(endSec)&page_num=\(pageNum)&page_size=\(pageSize)"
                guard let url = URL(string: urlStr) else { break }

                // DIRECT FIRST (0ms PhoneSign overhead on normal requests)
                var request = makeAffiliateRequest(
                    url: url,
                    region: account.region,
                    cookieStr: Self.serializeCookieMap(order: cookieOrder, map: cookieMap),
                    csrfToken: cookieMap["csrftoken"] ?? ""
                )

                var (data, response) = try await session.data(for: request)
                var httpStatus = (response as? HTTPURLResponse)?.statusCode ?? 0
                if let httpResp = response as? HTTPURLResponse {
                    if Self.mergeSetCookies(from: httpResp, url: url, order: &cookieOrder, map: &cookieMap) {
                        cookieDirty = true
                    }
                }
                var root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]

                // Fallback to PhoneSign /api/sign ONLY if Shopee actually returned 418 / 90309999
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

                var maxPurchaseTimeInPage: Int64 = 0
                for item in list {
                    let purchaseTime = parseInt64(item["purchase_time"])
                    if purchaseTime > maxPurchaseTimeInPage {
                        maxPurchaseTimeInPage = purchaseTime
                    }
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

                // Early exit: if every item on this page is strictly older than startSec, stop paginating
                if maxPurchaseTimeInPage > 0 && maxPurchaseTimeInPage < startSec {
                    break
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

    // MARK: - Live Exchange Rate Fetch (PHP / IDR / MYR -> VND)

    func fetchLiveExchangeRates() async -> LiveExchangeRateResult {
        let urls = [
            "https://open.er-api.com/v6/latest/VND",
            "https://api.exchangerate-api.com/v4/latest/VND"
        ]
        for urlStr in urls {
            guard let url = URL(string: urlStr) else { continue }
            var req = URLRequest(url: url)
            req.httpMethod = "GET"
            req.setValue(Self.desktopUserAgent, forHTTPHeaderField: "User-Agent")
            req.setValue("application/json", forHTTPHeaderField: "Accept")

            do {
                let (data, resp) = try await sheetSession.data(for: req)
                guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
                      let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let rates = root["rates"] as? [String: Any] else {
                    continue
                }
                let phpPerVnd = (rates["PHP"] as? Double) ?? (rates["PHP"] as? NSNumber)?.doubleValue ?? 0
                let idrPerVnd = (rates["IDR"] as? Double) ?? (rates["IDR"] as? NSNumber)?.doubleValue ?? 0
                let myrPerVnd = (rates["MYR"] as? Double) ?? (rates["MYR"] as? NSNumber)?.doubleValue ?? 0
                let thbPerVnd = (rates["THB"] as? Double) ?? (rates["THB"] as? NSNumber)?.doubleValue ?? 0
                if phpPerVnd > 0 && idrPerVnd > 0 && myrPerVnd > 0 {
                    // Apply +10% street/real-world markup over published interbank FX rate
                    let markup = 1.10
                    let phVnd = ((1.0 / phpPerVnd) * markup).rounded()
                    let idVnd = (((1.0 / idrPerVnd) * markup) * 100.0).rounded() / 100.0
                    let myVnd = ((1.0 / myrPerVnd) * markup).rounded()
                    let thVnd = thbPerVnd > 0 ? ((1.0 / thbPerVnd) * markup).rounded() : 842.0
                    return LiveExchangeRateResult(
                        success: true,
                        phRateVnd: phVnd,
                        idRateVnd: idVnd,
                        myRateVnd: myVnd,
                        thRateVnd: thVnd,
                        message: "Tỷ giá hôm nay (+10%): 1₱=\(Int(phVnd))đ • 1Rp=\(idVnd)đ • 1RM=\(Int(myVnd))đ • 1฿=\(Int(thVnd))đ"
                    )
                }
            } catch {}
        }
        return LiveExchangeRateResult(
            success: false,
            phRateVnd: 0,
            idRateVnd: 0,
            myRateVnd: 0,
            thRateVnd: 0,
            message: "Không lấy được tỷ giá online — kiểm tra mạng rồi thử lại"
        )
    }

    // MARK: - Google Sheet CSV Credential Fetch & Parser

    func fetchGoogleSheetCredentials(
        rawSheetUrl: String,
        passwordOverride: String = "",
        columnConfig: GoogleSheetSyncConfig = GoogleSheetSyncConfig()
    ) async -> SheetCredentialParseResult {
        guard let csvUrlStr = buildGoogleSheetCsvUrl(rawSheetUrl),
              let url = URL(string: csvUrlStr) else {
            return SheetCredentialParseResult(
                success: false,
                rows: [],
                defaultPassword: "Khoa01@c",
                errorMessage: "Link Google Sheet không hợp lệ"
            )
        }

        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.setValue(Self.desktopUserAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("text/csv,text/plain,*/*", forHTTPHeaderField: "Accept")

        do {
            let (data, resp) = try await sheetSession.data(for: req)
            guard let http = resp as? HTTPURLResponse else {
                return SheetCredentialParseResult(
                    success: false,
                    rows: [],
                    defaultPassword: "Khoa01@c",
                    errorMessage: "Không nhận được phản hồi từ Google Sheet"
                )
            }
            guard (200...299).contains(http.statusCode) else {
                return SheetCredentialParseResult(
                    success: false,
                    rows: [],
                    defaultPassword: "Khoa01@c",
                    errorMessage: "Không tải được Sheet (HTTP \(http.statusCode))"
                )
            }
            let body = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
            let head = body.trimmingCharacters(in: .whitespacesAndNewlines).prefix(64).lowercased()
            if body.isEmpty || head.hasPrefix("<!doctype") || head.hasPrefix("<html") {
                return SheetCredentialParseResult(
                    success: false,
                    rows: [],
                    defaultPassword: "Khoa01@c",
                    errorMessage: "Sheet chưa mở quyền xem công khai (Anyone with the link)"
                )
            }

            let rows = parseCsvRows(body)
            guard rows.count >= 2 else {
                return SheetCredentialParseResult(
                    success: false,
                    rows: [],
                    defaultPassword: "Khoa01@c",
                    errorMessage: "Sheet không có đủ dòng dữ liệu (\(rows.count) dòng, \(data.count) bytes)"
                )
            }

            let header = rows[0].map { $0.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() }

            let phCol: Int
            if let ov = parseSheetColumnIndex(columnConfig.phCol) {
                phCol = ov
            } else if let idx = header.firstIndex(where: { $0 == "PH" || $0 == "USER PH" || $0 == "USERNAME PH" || $0 == "SHOPEE PH" || $0 == "TK PH" }) {
                phCol = idx
            } else {
                phCol = 5
            }

            let myCol: Int
            if let ov = parseSheetColumnIndex(columnConfig.myCol) {
                myCol = ov
            } else if let idx = header.firstIndex(where: { $0 == "MY" || $0 == "USER MY" || $0 == "USERNAME MY" || $0 == "SHOPEE MY" || $0 == "TK MY" }) {
                myCol = idx
            } else {
                myCol = 8
            }

            let idCol: Int
            if let ov = parseSheetColumnIndex(columnConfig.idCol) {
                idCol = ov
            } else if let idx = header.firstIndex(where: { $0 == "ID" || $0 == "USER ID" || $0 == "USERNAME ID" || $0 == "SHOPEE ID" || $0 == "TK ID" }) {
                idCol = idx
            } else {
                idCol = 11
            }

            let vnCol: Int
            if let ov = parseSheetColumnIndex(columnConfig.vnCol) {
                vnCol = ov
            } else if let idx = header.firstIndex(where: { $0 == "VN" || $0 == "USER VN" || $0 == "USERNAME VN" || $0 == "SHOPEE VN" || $0 == "TK VN" }) {
                vnCol = idx
            } else {
                vnCol = 15
            }

            let thCol: Int
            if let ov = parseSheetColumnIndex(columnConfig.thCol) {
                thCol = ov
            } else if let idx = header.firstIndex(where: { $0 == "TH" || $0 == "USER TH" || $0 == "USERNAME TH" || $0 == "SHOPEE TH" || $0 == "TK TH" }) {
                thCol = idx
            } else {
                thCol = -1
            }

            let codeCol: Int
            if let ov = parseSheetColumnIndex(columnConfig.codeCol) {
                codeCol = ov
            } else if let idx = header.firstIndex(where: { $0 == "CODE" || $0 == "ACCOUNT" || $0 == "NAME" || $0 == "TÊN TK" || $0 == "TEN TK" || $0 == "MÃ TK" || $0 == "MA TK" || $0 == "ID TK" || $0 == "PROFILE" }) {
                codeCol = idx
            } else {
                codeCol = phCol > 0 ? phCol - 1 : 4
            }

            var reservedCols: Set<Int> = [phCol, myCol, idCol, vnCol, codeCol]
            if thCol >= 0 { reservedCols.insert(thCol) }
            func resolveAffCol(_ headerIdx: Int?, _ userCol: Int) -> Int {
                if let h = headerIdx { return h }
                if userCol < 0 { return -1 }
                let next = userCol + 1
                return reservedCols.contains(next) ? -1 : next
            }

            let phAffCol = resolveAffCol(header.firstIndex(where: { $0 == "ID AFFILIATE" || $0 == "ID AFF PH" }), phCol)
            let myAffCol = resolveAffCol(header.firstIndex(of: "ID AFF MY"), myCol)
            let idAffCol = resolveAffCol(header.firstIndex(of: "ID AFF ID"), idCol)
            let vnAffCol = resolveAffCol(header.firstIndex(of: "ID AFF VN"), vnCol)
            let thAffCol = resolveAffCol(header.firstIndex(of: "ID AFF TH"), thCol)

            let passCol: Int
            if let detectedPass = header.firstIndex(where: { $0.contains("TK SHOPEE") || $0 == "PASS" || $0 == "PASSWORD" || $0 == "MẬT KHẨU" }) {
                passCol = detectedPass
            } else if !reservedCols.contains(3) {
                passCol = 3
            } else {
                passCol = -1
            }

            let sheetPass: String
            if passCol >= 0 && rows[1].count > passCol {
                sheetPass = rows[1][passCol].trimmingCharacters(in: .whitespacesAndNewlines)
            } else {
                sheetPass = ""
            }
            let trimmedOverride = passwordOverride.trimmingCharacters(in: .whitespacesAndNewlines)
            let resolvedPass = !trimmedOverride.isEmpty
                ? trimmedOverride
                : (!sheetPass.isEmpty ? sheetPass : "Khoa01@c")

            let headerKeywords: Set<String> = [
                "PH", "MY", "ID", "VN", "TH", "USER", "USERNAME", "ACCOUNT",
                "PASS", "PASSWORD", "CODE", "NAME", "SHOPEE", "TK", "PROFILE"
            ]

            var parsedRows: [SheetCredentialRow] = []
            parsedRows.reserveCapacity(rows.count)

            for rIdx in 1..<rows.count {
                let row = rows[rIdx]
                let rawCode = (codeCol >= 0 && row.count > codeCol)
                    ? row[codeCol].trimmingCharacters(in: .whitespacesAndNewlines)
                    : ""
                let code = (rIdx == 1 && headerKeywords.contains(rawCode.uppercased())) ? "" : rawCode
                var regionMap: [ShopeeRegion: String] = [:]
                var affIdMap: [ShopeeRegion: String] = [:]

                func putIfValid(_ region: ShopeeRegion, _ colIdx: Int, _ affColIdx: Int) {
                    if colIdx >= 0 && row.count > colIdx {
                        let v = row[colIdx].trimmingCharacters(in: .whitespacesAndNewlines)
                        let skipSubHeader = (rIdx == 1 && headerKeywords.contains(v.uppercased()))
                        if !skipSubHeader && isValidShopeeUsername(v) {
                            regionMap[region] = v
                        }
                    }
                    if affColIdx >= 0 && row.count > affColIdx {
                        let aff = row[affColIdx].trimmingCharacters(in: .whitespacesAndNewlines)
                        if aff.count >= 6 && aff.allSatisfy({ $0.isNumber }) {
                            affIdMap[region] = aff
                        }
                    }
                }

                putIfValid(.ph, phCol, phAffCol)
                putIfValid(.my, myCol, myAffCol)
                putIfValid(.indonesia, idCol, idAffCol)
                putIfValid(.vn, vnCol, vnAffCol)
                putIfValid(.th, thCol, thAffCol)

                if !code.isEmpty || !regionMap.isEmpty {
                    parsedRows.append(SheetCredentialRow(code: code, usersByRegion: regionMap, affIdsByRegion: affIdMap))
                }
            }

            let thSummary = thCol >= 0 ? " • TH:\(columnIndexToLetter(thCol))" : ""
            let colsSummary = "Mã:\(columnIndexToLetter(codeCol)) • VN:\(columnIndexToLetter(vnCol)) • PH:\(columnIndexToLetter(phCol)) • ID:\(columnIndexToLetter(idCol)) • MY:\(columnIndexToLetter(myCol))\(thSummary)"

            return SheetCredentialParseResult(
                success: true,
                rows: parsedRows,
                defaultPassword: resolvedPass,
                resolvedColumnsSummary: colsSummary,
                errorMessage: ""
            )
        } catch {
            return SheetCredentialParseResult(
                success: false,
                rows: [],
                defaultPassword: "Khoa01@c",
                errorMessage: "Lỗi tải Sheet: \(error.localizedDescription)"
            )
        }
    }

    private func parseSheetColumnIndex(_ raw: String) -> Int? {
        let cleaned = GoogleSheetSyncConfig.normalizeColumnInput(raw)
        guard !cleaned.isEmpty, cleaned.count <= 3 else { return nil }
        let scalars = Array(cleaned.unicodeScalars)
        let allLetters = scalars.allSatisfy { $0.value >= 65 && $0.value <= 90 }
        if allLetters {
            var acc = 0
            for s in scalars {
                acc = acc * 26 + Int(s.value - 65 + 1)
            }
            let zeroBased = acc - 1
            return (0...701).contains(zeroBased) ? zeroBased : nil
        }
        let allDigits = scalars.allSatisfy { $0.value >= 48 && $0.value <= 57 }
        if allDigits, let oneBased = Int(cleaned), (1...702).contains(oneBased) {
            return oneBased - 1
        }
        return nil
    }

    private func columnIndexToLetter(_ index: Int) -> String {
        guard index >= 0 else { return "-" }
        var n = index + 1
        var chars: [Character] = []
        while n > 0 {
            let rem = (n - 1) % 26
            if let scalar = UnicodeScalar(65 + rem) {
                chars.append(Character(scalar))
            }
            n = (n - 1) / 26
        }
        return String(chars.reversed())
    }

    private func buildGoogleSheetCsvUrl(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let lower = trimmed.lowercased()
        if lower.contains("export?format=csv") || lower.contains("output=csv") {
            return trimmed
        }

        let ns = trimmed as NSString
        guard let idRegex = try? NSRegularExpression(pattern: "/d/([a-zA-Z0-9_-]+)"),
              let idMatch = idRegex.firstMatch(in: trimmed, range: NSRange(location: 0, length: ns.length)),
              idMatch.numberOfRanges >= 2 else {
            return nil
        }
        let sheetId = ns.substring(with: idMatch.range(at: 1))

        var gid = "0"
        if let gidRegex = try? NSRegularExpression(pattern: "[?#&]gid=(\\d+)"),
           let gidMatch = gidRegex.firstMatch(in: trimmed, range: NSRange(location: 0, length: ns.length)),
           gidMatch.numberOfRanges >= 2 {
            gid = ns.substring(with: gidMatch.range(at: 1))
        }
        return "https://docs.google.com/spreadsheets/d/\(sheetId)/export?format=csv&gid=\(gid)"
    }

    private func isValidShopeeUsername(_ raw: String) -> Bool {
        let count = raw.count
        guard count >= 2 && count <= 64 else { return false }
        if raw.lowercased().hasPrefix("http") { return false }
        for scalar in raw.unicodeScalars {
            let v = scalar.value
            let isLower = (v >= 97 && v <= 122)
            let isUpper = (v >= 65 && v <= 90)
            let isDigit = (v >= 48 && v <= 57)
            let isAllowedPunct = (v == 46 || v == 95 || v == 45 || v == 64 || v == 43) // . _ - @ +
            if !(isLower || isUpper || isDigit || isAllowedPunct) {
                return false
            }
        }
        return true
    }

    private func parseCsvRows(_ content: String) -> [[String]] {
        // Iterate UnicodeScalars (NOT Character!) because Swift treats "\r\n" as a single grapheme Character.
        let cleaned = content.hasPrefix("\u{FEFF}") ? String(content.dropFirst()) : content
        let scalars = Array(cleaned.unicodeScalars)
        let len = scalars.count
        var rows: [[String]] = []
        var currentRow: [String] = []
        var fieldScalars = String.UnicodeScalarView()
        var inQuotes = false
        var i = 0

        let quote: UnicodeScalar = "\""
        let comma: UnicodeScalar = ","
        let cr: UnicodeScalar = "\r"
        let lf: UnicodeScalar = "\n"

        while i < len {
            let s = scalars[i]
            if inQuotes {
                if s == quote {
                    if i + 1 < len && scalars[i + 1] == quote {
                        fieldScalars.append(quote)
                        i += 1
                    } else {
                        inQuotes = false
                    }
                } else {
                    fieldScalars.append(s)
                }
            } else {
                if s == quote {
                    inQuotes = true
                } else if s == comma {
                    currentRow.append(String(fieldScalars))
                    fieldScalars.removeAll(keepingCapacity: true)
                } else if s == cr {
                    if i + 1 < len && scalars[i + 1] == lf { i += 1 }
                    currentRow.append(String(fieldScalars))
                    fieldScalars.removeAll(keepingCapacity: true)
                    rows.append(currentRow)
                    currentRow = []
                } else if s == lf {
                    currentRow.append(String(fieldScalars))
                    fieldScalars.removeAll(keepingCapacity: true)
                    rows.append(currentRow)
                    currentRow = []
                } else {
                    fieldScalars.append(s)
                }
            }
            i += 1
        }
        if !fieldScalars.isEmpty || !currentRow.isEmpty {
            currentRow.append(String(fieldScalars))
            rows.append(currentRow)
        }
        return rows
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
