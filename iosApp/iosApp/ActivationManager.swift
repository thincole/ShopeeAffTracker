import Foundation

enum ActivationError: LocalizedError {
    case invalidPhone
    case networkFailure

    var errorDescription: String? {
        switch self {
        case .invalidPhone:
            return "Số điện thoại không hợp lệ"
        case .networkFailure:
            return "Không thể kết nối đến máy chủ xác thực"
        }
    }
}

enum ActivationManager {
    private static let keyIsActivated = "shopee_is_activated"
    private static let keyActivatedPhone = "shopee_activated_phone"
    static let adminZalo = "0983881034"

    private static let googleSheetCsvUrl =
        "https://docs.google.com/spreadsheets/d/1PKdy04bRc-eNp6MwXkD73xGlUW43UVLkIqK2sEaNhPQ/export?format=csv&gid=0"

    static func isAppActivated() -> Bool {
        return UserDefaults.standard.bool(forKey: keyIsActivated)
    }

    static func getActivatedPhone() -> String {
        return UserDefaults.standard.string(forKey: keyActivatedPhone) ?? ""
    }

    static func saveActivationSuccess(phone: String) {
        UserDefaults.standard.set(true, forKey: keyIsActivated)
        UserDefaults.standard.set(phone, forKey: keyActivatedPhone)
    }

    static func verifyPhoneNumberInSheet(rawPhone: String) async throws -> Bool {
        let normalizedInput = normalizePhone(rawPhone)
        guard normalizedInput.count >= 9 else {
            throw ActivationError.invalidPhone
        }

        guard let url = URL(string: googleSheetCsvUrl) else {
            throw ActivationError.networkFailure
        }

        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 15
        let session = URLSession(configuration: config)
        defer { session.finishTasksAndInvalidate() }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue("Mozilla/5.0", forHTTPHeaderField: "User-Agent")

        let (data, response) = try await session.data(for: request)
        guard let httpResponse = response as? HTTPURLResponse,
              (200...299).contains(httpResponse.statusCode),
              let csvText = String(data: data, encoding: .utf8),
              !csvText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw ActivationError.networkFailure
        }

        let lines = csvText.components(separatedBy: .newlines)
        for line in lines {
            let columns = line.split(separator: ",", omittingEmptySubsequences: false)
            if columns.count > 2 {
                let rawCellPhone = String(columns[2])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .trimmingCharacters(in: CharacterSet(charactersIn: "\""))

                if !rawCellPhone.isEmpty && rawCellPhone.lowercased() != "sdt" {
                    let normalizedCell = normalizePhone(rawCellPhone)
                    if normalizedCell == normalizedInput {
                        return true
                    }
                }
            }
        }

        return false
    }

    private static func normalizePhone(_ phone: String) -> String {
        var clean = String(phone.filter { ($0 >= "0" && $0 <= "9") || $0 == "+" })
        if clean.hasPrefix("+84") {
            clean = "0" + String(clean.dropFirst(3))
        } else if clean.hasPrefix("84") && clean.count > 9 {
            clean = "0" + String(clean.dropFirst(2))
        }
        return clean
    }
}
