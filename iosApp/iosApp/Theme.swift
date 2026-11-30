import SwiftUI

extension Color {
    init(hex: UInt, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

enum AppTheme {
    static let shopeeOrange = Color(hex: 0xEE4D2D)
    static let shopeeOrangeDark = Color(hex: 0xD03E1F)
    static let shopeeOrangeLight = Color(hex: 0xFFF0ED)
    static let shopeeRed = Color(hex: 0xF53D2D)

    static let cardBorderYellow = Color(hex: 0xFFD59E)
    static let cardBackgroundLightYellow = Color(hex: 0xFFFBEA)
    static let screenBackground = Color(hex: 0xF5F5F7)

    static let textPrimaryDark = Color(hex: 0x1E1E24)
    static let textSecondaryGray = Color(hex: 0x6E6E73)
    static let pillUnselected = Color(hex: 0xE8E8EC)
    static let historyCardBackground = Color(hex: 0xFFF6EE)

    static let successGreen = Color(hex: 0x2E7D32)
    static let errorRed = Color(hex: 0xD32F2F)
}

enum AppFormatters {
    static let vnTimeZone: TimeZone = TimeZone(identifier: "Asia/Ho_Chi_Minh") ?? TimeZone(secondsFromGMT: 7 * 3600)!

    static var vnCalendar: Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = vnTimeZone
        cal.firstWeekday = 2 // Monday
        return cal
    }

    static func makeDateFormatter(_ format: String) -> DateFormatter {
        let formatter = DateFormatter()
        formatter.calendar = vnCalendar
        formatter.timeZone = vnTimeZone
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = format
        return formatter
    }

    static func yesterdayDateString() -> String {
        let cal = vnCalendar
        let yesterday = cal.date(byAdding: .day, value: -1, to: Date()) ?? Date()
        return makeDateFormatter("dd-MM-yyyy").string(from: yesterday)
    }

    static func currentTimestampString() -> String {
        return makeDateFormatter("HH:mm dd-MM").string(from: Date())
    }

    static func formatDots(_ value: Int64) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.groupingSeparator = "."
        formatter.usesGroupingSeparator = true
        return formatter.string(from: NSNumber(value: value)) ?? "\(value)"
    }

    static func formatCommas(_ value: Int) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.groupingSeparator = ","
        formatter.usesGroupingSeparator = true
        return formatter.string(from: NSNumber(value: value)) ?? "\(value)"
    }
}
