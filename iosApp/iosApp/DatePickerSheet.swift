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
                    Button(action: selectWholeCurrentMonth) {
                        Text("📅 Chọn Cả Tháng (Từ ngày 01 đến nay)")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(AppTheme.shopeeOrange)
                            .cornerRadius(12)
                    }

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

    private func selectWholeCurrentMonth() {
        let cal = AppFormatters.vnCalendar
        let comps = cal.dateComponents([.year, .month, .day], from: Date())
        let year = comps.year ?? 2026
        let month = comps.month ?? 1
        let day = comps.day ?? 1
        let rangeStr = String(format: "01-%02d-%04d ~ %02d-%02d-%04d", month, year, day, month, year)
        onDateSelected(rangeStr)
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
