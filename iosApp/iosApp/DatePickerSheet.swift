import SwiftUI

struct DatePickerSheet: View {
    let currentDate: String
    let onDismiss: () -> Void
    let onDateSelected: (String) -> Void

    @State private var displayedMonth: Int
    @State private var displayedYear: Int
    @State private var selectedDay: Int
    @State private var selectedMonth: Int
    @State private var selectedYear: Int
    @State private var manualInput: String

    private let daysOfWeek = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"]
    private let gridColumns = Array(repeating: GridItem(.flexible(), spacing: 4), count: 7)

    private struct QuickMonthOption: Identifiable {
        let id: Int
        let label: String
        let rangeStr: String
    }

    private var quickMonthOptions: [QuickMonthOption] {
        let cal = AppFormatters.vnCalendar
        let now = Date()
        let nowComps = cal.dateComponents([.year, .month, .day], from: now)
        let curYear = nowComps.year ?? 2026
        let curMonth = nowComps.month ?? 1
        let curDay = nowComps.day ?? 1

        var options: [QuickMonthOption] = []

        // 0: Tháng Này (01 -> hôm nay)
        let curRange = String(format: "01-%02d-%04d ~ %02d-%02d-%04d", curMonth, curYear, curDay, curMonth, curYear)
        options.append(QuickMonthOption(id: 0, label: "Tháng Này", rangeStr: curRange))

        // 1 & 2: 2 tháng trước đó (trọn tháng 01 -> cuối tháng)
        for offset in 1...2 {
            var firstOfCur = DateComponents()
            firstOfCur.year = curYear
            firstOfCur.month = curMonth
            firstOfCur.day = 1
            let baseDate = cal.date(from: firstOfCur) ?? now
            let targetDate = cal.date(byAdding: .month, value: -offset, to: baseDate) ?? baseDate
            let comps = cal.dateComponents([.year, .month], from: targetDate)
            let y = comps.year ?? curYear
            let m = comps.month ?? curMonth
            let lastDay = cal.range(of: .day, in: .month, for: targetDate)?.count ?? 28
            let label = String(format: "Tháng %02d/%04d", m, y)
            let rangeStr = String(format: "01-%02d-%04d ~ %02d-%02d-%04d", m, y, lastDay, m, y)
            options.append(QuickMonthOption(id: offset, label: label, rangeStr: rangeStr))
        }

        return options
    }

    private var highlightedMonthIndex: Int {
        let trimmed = currentDate.trimmingCharacters(in: .whitespacesAndNewlines)
        if let matched = quickMonthOptions.first(where: { $0.rangeStr == trimmed }) {
            return matched.id
        }
        return 0
    }

    init(
        currentDate: String,
        onDismiss: @escaping () -> Void,
        onDateSelected: @escaping (String) -> Void
    ) {
        self.currentDate = currentDate
        self.onDismiss = onDismiss
        self.onDateSelected = onDateSelected

        let cal = AppFormatters.vnCalendar
        let formatter = AppFormatters.makeDateFormatter("dd-MM-yyyy")

        let parsedDate: Date
        if currentDate.contains("~") {
            let parts = currentDate.components(separatedBy: "~")
            let target = parts.count >= 2 ? parts[1].trimmingCharacters(in: .whitespacesAndNewlines) : currentDate
            parsedDate = formatter.date(from: target) ?? Date()
        } else {
            parsedDate = formatter.date(from: currentDate.trimmingCharacters(in: .whitespacesAndNewlines)) ?? Date()
        }

        let comps = cal.dateComponents([.year, .month, .day], from: parsedDate)
        let year = comps.year ?? 2026
        let month = comps.month ?? 1
        let day = comps.day ?? 1

        _displayedMonth = State(initialValue: month)
        _displayedYear = State(initialValue: year)
        _selectedDay = State(initialValue: day)
        _selectedMonth = State(initialValue: month)
        _selectedYear = State(initialValue: year)
        _manualInput = State(initialValue: currentDate)
    }

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 16) {
                    // Quick Month Tabs: Tháng Này | Tháng trước | 2 tháng trước
                    HStack(spacing: 4) {
                        ForEach(quickMonthOptions) { option in
                            let isHighlighted = highlightedMonthIndex == option.id
                            Button(action: { onDateSelected(option.rangeStr) }) {
                                Text(option.label)
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(isHighlighted ? .white : AppTheme.textSecondaryGray)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.8)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 36)
                                    .background(isHighlighted ? AppTheme.shopeeOrange : Color.clear)
                                    .cornerRadius(18)
                            }
                        }
                    }
                    .padding(4)
                    .background(AppTheme.pillUnselected)
                    .cornerRadius(22)

                    Divider()

                    HStack {
                        Button(action: previousMonth) {
                            Image(systemName: "chevron.left")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundColor(AppTheme.textPrimaryDark)
                                .frame(width: 40, height: 40)
                        }

                        Spacer()

                        Text(String(format: "Thg %02d %04d", displayedMonth, displayedYear))
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(AppTheme.textPrimaryDark)

                        Spacer()

                        Button(action: nextMonth) {
                            Image(systemName: "chevron.right")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundColor(AppTheme.textPrimaryDark)
                                .frame(width: 40, height: 40)
                        }
                    }

                    LazyVGrid(columns: gridColumns, spacing: 6) {
                        ForEach(daysOfWeek, id: \.self) { label in
                            Text(label)
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(AppTheme.textSecondaryGray)
                                .frame(maxWidth: .infinity)
                        }

                        ForEach(Array(calendarCells().enumerated()), id: \.offset) { _, dayValue in
                            if let dayNum = dayValue {
                                let isSelected = (dayNum == selectedDay && displayedMonth == selectedMonth && displayedYear == selectedYear)
                                Button(action: {
                                    selectedDay = dayNum
                                    selectedMonth = displayedMonth
                                    selectedYear = displayedYear
                                    manualInput = String(format: "%02d-%02d-%04d", dayNum, displayedMonth, displayedYear)
                                }) {
                                    Text("\(dayNum)")
                                        .font(.system(size: 14, weight: isSelected ? .bold : .regular))
                                        .foregroundColor(isSelected ? .white : AppTheme.textPrimaryDark)
                                        .frame(width: 38, height: 38)
                                        .background(isSelected ? AppTheme.shopeeOrange : Color.clear)
                                        .clipShape(Circle())
                                }
                            } else {
                                Color.clear.frame(height: 38)
                            }
                        }
                    }
                    .padding(12)
                    .background(Color.white)
                    .cornerRadius(16)

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Ngày chọn (DD-MM-YYYY hoặc DD-MM-YYYY ~ DD-MM-YYYY)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(AppTheme.textSecondaryGray)

                        TextField("DD-MM-YYYY", text: $manualInput)
                            .autocapitalization(.none)
                            .disableAutocorrection(true)
                            .padding(12)
                            .background(Color.white)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                            )
                    }
                }
                .padding(18)
            }
            .background(AppTheme.screenBackground.ignoresSafeArea())
            .navigationTitle("Chọn Ngày Báo Cáo")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Hủy", action: onDismiss)
                        .foregroundColor(AppTheme.textSecondaryGray)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Đồng ý") {
                        let trimmed = manualInput.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !trimmed.isEmpty {
                            onDateSelected(trimmed)
                        }
                    }
                    .font(.system(size: 15, weight: .bold))
                    .foregroundColor(AppTheme.shopeeOrange)
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func previousMonth() {
        if displayedMonth == 1 {
            displayedMonth = 12
            displayedYear -= 1
        } else {
            displayedMonth -= 1
        }
    }

    private func nextMonth() {
        if displayedMonth == 12 {
            displayedMonth = 1
            displayedYear += 1
        } else {
            displayedMonth += 1
        }
    }

    private func calendarCells() -> [Int?] {
        let cal = AppFormatters.vnCalendar
        var comps = DateComponents()
        comps.year = displayedYear
        comps.month = displayedMonth
        comps.day = 1

        guard let firstDayDate = cal.date(from: comps),
              let daysRange = cal.range(of: .day, in: .month, for: firstDayDate) else {
            return []
        }

        // Apple weekday: Sunday = 1, Monday = 2, ..., Saturday = 7
        let weekday = cal.component(.weekday, from: firstDayDate)
        let offset = (weekday == 1) ? 6 : (weekday - 2)

        var cells: [Int?] = Array(repeating: nil, count: offset)
        for day in 1...daysRange.count {
            cells.append(day)
        }
        return cells
    }
}
