import Foundation

final class ShopeeApiService: @unchecked Sendable {
    private static let desktopUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    private let session: URLSession
    private let cacheLock = NSLock()
    private var closedMonthVideoCache: [String: Int] = [:]

    init() {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 12
        config.timeoutIntervalForResource = 40
        config.httpMaximumConnectionsPerHost = 8
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.httpCookieStorage = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.session = URLSession(configuration: config)
    }

    func fetchUserProfile(cookieStr: String, region: ShopeeRegion = .vn) async -> String? {
        guard let url = URL(string: "https://\(region.affiliateDomain)/api/v3/user/profile") else {
            return nil
        }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.httpShouldHandleCookies = false
        request.setValue(cookieStr, forHTTPHeaderField: "Cookie")
        request.setValue(Self.desktopUserAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(region.languageCode, forHTTPHeaderField: "X-Shopee-Language")
        request.setValue("https://\(region.affiliateDomain)/dashboard/performance", forHTTPHeaderField: "Referer")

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

    func fetchPostedVideoCount(account: ShopeeAccount) async -> Int? {
        let cookie = account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cookie.isEmpty else { return nil }

        let region = account.region
        let identity = extractCookieIdentity(cookie)
        let (currentDay, monthEnds) = recentMonthEndDates(for: region, count: 24)

        var total = 0
        var zeroStreak = 0
        let batchSize = 4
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
                    // Abort on error so we never overwrite cached count with a partial sum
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
        }

        return total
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
                if !uid.isEmpty {
                    return "u_\(uid)"
                }
            }
        }
        return "h_\(cookie.count)_\(cookie.prefix(24))_\(cookie.suffix(24))"
    }

    private func recentMonthEndDates(for region: ShopeeRegion, count: Int) -> (Int, [String]) {
        let tzSeconds = (region == .ph || region == .my) ? 8 * 3600 : 7 * 3600
        let tz = TimeZone(secondsFromGMT: tzSeconds) ?? AppFormatters.vnTimeZone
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

    func fetchAccountCommission(
        account: ShopeeAccount,
        reportDate: String,
        mode: ReportMode
    ) async -> AccountCommissionDetail {
        let trimmedCookie = account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmedCookie.isEmpty {
            if let realResult = await fetchViaConversionReport(account: account, reportDateStr: reportDate, mode: mode) {
                return realResult
            }
        }

        return AccountCommissionDetail(
            accountId: account.id,
            accountName: account.name,
            reportDate: reportDate,
            totalCommission: 0,
            currencySymbol: account.region.currencySymbol,
            reconciledPayment: 0,
            clickCount: 0,
            orderCount: 0,
            status: trimmedCookie.isEmpty ? "Chưa dán Cookie Shopee" : "Die Cookie"
        )
    }

    private func fetchViaConversionReport(
        account: ShopeeAccount,
        reportDateStr: String,
        mode: ReportMode
    ) async -> AccountCommissionDetail? {
        let (startSec, endSec) = convertToUnixTimestamps(dateRangeStr: reportDateStr)

        var pageNum = 1
        let pageSize = 100
        var totalCount = 0

        var filteredNetCommRaw: Int64 = 0
        var filteredOrders = 0

        do {
            repeat {
                let urlStr = "https://\(account.region.affiliateDomain)/api/v3/report/list?start_time=\(startSec)&end_time=\(endSec)&page_num=\(pageNum)&page_size=\(pageSize)"
                guard let url = URL(string: urlStr) else { break }

                var request = URLRequest(url: url)
                request.httpMethod = "GET"
                request.httpShouldHandleCookies = false
                request.setValue(account.cookieOrToken, forHTTPHeaderField: "Cookie")
                request.setValue(Self.desktopUserAgent, forHTTPHeaderField: "User-Agent")
                request.setValue(account.region.languageCode, forHTTPHeaderField: "X-Shopee-Language")
                request.setValue("https://\(account.region.affiliateDomain)/report/conversion_report", forHTTPHeaderField: "Referer")

                let (data, response) = try await session.data(for: request)
                guard let httpResponse = response as? HTTPURLResponse,
                      (200...299).contains(httpResponse.statusCode),
                      !data.isEmpty else {
                    break
                }

                guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let code = parseInt(root["code"]),
                      code == 0,
                      let dataObj = root["data"] as? [String: Any] else {
                    return AccountCommissionDetail(
                        accountId: account.id,
                        accountName: account.name,
                        reportDate: reportDateStr,
                        totalCommission: 0,
                        currencySymbol: account.region.currencySymbol,
                        reconciledPayment: 0,
                        clickCount: 0,
                        orderCount: 0,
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
            return nil
        }
    }

    private func convertToUnixTimestamps(dateRangeStr: String) -> (Int64, Int64) {
        let formatter = AppFormatters.makeDateFormatter("dd-MM-yyyy HH:mm:ss")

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
