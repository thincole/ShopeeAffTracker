import SwiftUI

struct AccountHistorySheet: View {
    let account: ShopeeAccount
    let selectedMonthIndex: Int
    let monthLabels: [String]
    let stats: AccountMonthlyStats?
    let isLoading: Bool
    let onDismiss: () -> Void
    let onSelectMonth: (Int) -> Void
    let onEditAccount: () -> Void

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 18) {
                    // Month Tabs
                    HStack(spacing: 4) {
                        ForEach(Array(monthLabels.enumerated()), id: \.offset) { index, label in
                            let isSelected = selectedMonthIndex == index
                            Button(action: { onSelectMonth(index) }) {
                                Text(label)
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(isSelected ? .white : AppTheme.textSecondaryGray)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 36)
                                    .background(isSelected ? AppTheme.shopeeOrange : Color.clear)
                                    .cornerRadius(18)
                            }
                        }
                    }
                    .padding(4)
                    .background(AppTheme.pillUnselected)
                    .cornerRadius(22)

                    if isLoading {
                        VStack(spacing: 12) {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: AppTheme.shopeeOrange))
                                .scaleEffect(1.2)
                            Text("Đang tải doanh thu \(selectedMonthIndex < monthLabels.count ? monthLabels[selectedMonthIndex] : "tháng")...")
                                .font(.system(size: 13))
                                .foregroundColor(AppTheme.textSecondaryGray)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 190)
                        .background(Color.white)
                        .cornerRadius(18)
                    } else if let stats = stats {
                        VStack(alignment: .leading, spacing: 12) {
                            VStack(alignment: .leading, spacing: 3) {
                                Text("DOANH THU HOA HỒNG (\(stats.monthLabel))")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(AppTheme.shopeeOrange)

                                Text("Kỳ: \(stats.dateRangeStr)")
                                    .font(.system(size: 12))
                                    .foregroundColor(AppTheme.textSecondaryGray)
                            }

                            Text("💰 \(AppFormatters.formatDots(stats.totalCommission)) \(stats.currencySymbol)")
                                .font(.system(size: 26, weight: .heavy))
                                .foregroundColor(AppTheme.textPrimaryDark)

                            Divider()
                                .background(AppTheme.shopeeOrange.opacity(0.25))

                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text("Lượt click")
                                        .font(.system(size: 12))
                                        .foregroundColor(AppTheme.textSecondaryGray)
                                    Text(AppFormatters.formatCommas(stats.totalClicks))
                                        .font(.system(size: 15, weight: .bold))
                                        .foregroundColor(AppTheme.textPrimaryDark)
                                }

                                Spacer()

                                VStack(alignment: .leading, spacing: 3) {
                                    Text("Đơn chuyển đổi")
                                        .font(.system(size: 12))
                                        .foregroundColor(AppTheme.textSecondaryGray)
                                    Text("\(AppFormatters.formatCommas(stats.totalOrders)) đơn")
                                        .font(.system(size: 15, weight: .bold))
                                        .foregroundColor(AppTheme.textPrimaryDark)
                                }

                                Spacer()

                                VStack(alignment: .leading, spacing: 3) {
                                    Text("Tỷ lệ CR")
                                        .font(.system(size: 12))
                                        .foregroundColor(AppTheme.textSecondaryGray)
                                    Text(formattedCR(orders: stats.totalOrders, clicks: stats.totalClicks))
                                        .font(.system(size: 15, weight: .bold))
                                        .foregroundColor(AppTheme.shopeeOrange)
                                }
                            }
                        }
                        .padding(18)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(AppTheme.historyCardBackground)
                        .cornerRadius(18)
                    }

                    HStack(spacing: 10) {
                        Button(action: onEditAccount) {
                            HStack(spacing: 6) {
                                Image(systemName: "pencil")
                                    .font(.system(size: 14, weight: .bold))
                                Text("Sửa Cookie")
                                    .font(.system(size: 13, weight: .bold))
                            }
                            .foregroundColor(AppTheme.shopeeOrange)
                            .frame(maxWidth: .infinity)
                            .frame(height: 46)
                            .background(Color.white)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke(AppTheme.shopeeOrange, lineWidth: 1)
                            )
                        }

                        Button(action: onDismiss) {
                            Text("Đóng")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(AppTheme.textSecondaryGray)
                                .frame(maxWidth: .infinity)
                                .frame(height: 46)
                                .background(Color.white)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 14)
                                        .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                                )
                        }
                    }
                }
                .padding(18)
            }
            .background(AppTheme.screenBackground.ignoresSafeArea())
            .navigationTitle("\(account.name) \(account.region.flagEmoji)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(action: onDismiss) {
                        Image(systemName: "xmark")
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func formattedCR(orders: Int, clicks: Int) -> String {
        guard clicks > 0 else { return "0.00%" }
        let pct = (Double(orders) / Double(clicks)) * 100.0
        return String(format: "%.2f%%", pct)
    }
}
