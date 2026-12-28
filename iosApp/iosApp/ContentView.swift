import SwiftUI
import UIKit
import UniformTypeIdentifiers

private enum ActiveHomeSheet: Identifiable {
    case addAccount
    case editAccount(ShopeeAccount)
    case datePicker
    case importTxt
    case accountHistory(ShopeeAccount)
    case phoneSignSettings
    case manageGroups
    case bulkMoveGroup

    var id: String {
        switch self {
        case .addAccount: return "addAccount"
        case .editAccount(let acc): return "edit_\(acc.id)"
        case .datePicker: return "datePicker"
        case .importTxt: return "importTxt"
        case .accountHistory(let acc): return "history_\(acc.id)"
        case .phoneSignSettings: return "phoneSignSettings"
        case .manageGroups: return "manageGroups"
        case .bulkMoveGroup: return "bulkMoveGroup"
        }
    }
}

struct ContentView: View {
    @StateObject private var viewModel = MainViewModel()
    @State private var selectedTab: Int = 0
    @State private var activeSheet: ActiveHomeSheet? = nil
    @State private var pendingAfterSheetDismiss: (() -> Void)? = nil
    @State private var accountPendingDelete: ShopeeAccount? = nil
    @State private var showBulkDeleteConfirm: Bool = false
    @State private var showSearchBar: Bool = false

    var body: some View {
        Group {
            if !viewModel.isAppActivated {
                ActivationView(onActivationSuccess: {
                    viewModel.onActivationCompleted()
                })
            } else {
                TabView(selection: $selectedTab) {
                    mainHomeBody
                        .tabItem {
                            Image(systemName: "house.fill")
                            Text("Trang chủ")
                        }
                        .tag(0)

                    SettingsTabView(
                        appVersion: appVersion,
                        totalAccounts: viewModel.accounts.count,
                        totalGroups: viewModel.availableGroups.count,
                        financeSettings: viewModel.financeSettings,
                        isFetchingRates: viewModel.isFetchingRates,
                        rateFetchStatus: viewModel.rateFetchStatus,
                        phoneSignConfig: viewModel.phoneSignConfig,
                        phoneSignTestStatus: viewModel.phoneSignTestStatus,
                        isBackupBusy: viewModel.isBackupBusy,
                        backupStatusMessage: viewModel.backupStatusMessage,
                        isShowingBackupExporter: $viewModel.isShowingBackupExporter,
                        isShowingBackupImporter: $viewModel.isShowingBackupImporter,
                        backupDocument: viewModel.backupDocument,
                        onSaveFinance: { cfg in viewModel.saveFinanceSettings(cfg) },
                        onFetchLiveRates: { viewModel.fetchLiveExchangeRates() },
                        onSavePhoneSign: { cfg in viewModel.savePhoneSignConfig(cfg) },
                        onTestPhoneSign: { cfg in viewModel.testPhoneSignConnection(cfg) },
                        onExportFullBackup: { viewModel.prepareFullBackupJson() },
                        onImportFullBackup: { viewModel.isShowingBackupImporter = true },
                        onBackupExportResult: { res in viewModel.handleBackupExportResult(res) },
                        onBackupImportResult: { res in viewModel.handleBackupImportResult(res) }
                    )
                    .tabItem {
                        Image(systemName: "gearshape.fill")
                        Text("Cài đặt")
                    }
                    .tag(1)
                }
                .accentColor(AppTheme.shopeeOrange)
            }
        }
        .overlay(toastOverlay, alignment: .bottom)
    }

    private var mainHomeBody: some View {
        ZStack {
            AppTheme.screenBackground.ignoresSafeArea()

            ScrollView {
                VStack(spacing: 8) {
                    headerSection
                    VStack(spacing: 6) {
                        marketFilterBar
                        groupFilterBar
                    }
                    dateSelectorCard
                    totalCommissionCard
                    actionButtonsRow
                    syncControlRow
                    if let banner = viewModel.statusBanner, !banner.isEmpty {
                        statusBannerView(banner)
                    }
                    accountsListHeader
                    if !viewModel.deadAccountsInScope.isEmpty || viewModel.isBatchRefreshingDeadCookies {
                        batchDeadCookieBar
                    }
                    if viewModel.sortOrder != .default && !showSearchBar && viewModel.searchQuery.isEmpty {
                        HStack {
                            Button(action: { viewModel.sortOrder = .default }) {
                                Text("Xếp: \(viewModel.sortOrder.label) ✕")
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundColor(AppTheme.shopeeOrange)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(AppTheme.shopeeOrangeLight)
                                    .cornerRadius(8)
                            }
                            Spacer()
                        }
                    }
                    if showSearchBar || !viewModel.searchQuery.isEmpty {
                        expandableSearchBar
                    }
                    if viewModel.isSelectionMode {
                        bulkActionBar
                    }
                    accountsListSection
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .padding(.bottom, 20)
            }
            .refreshable {
                await viewModel.refreshDataAsync()
            }
        }
        .sheet(item: $activeSheet, onDismiss: {
            viewModel.dismissAccountHistory()
            if let nextAction = pendingAfterSheetDismiss {
                pendingAfterSheetDismiss = nil
                DispatchQueue.main.async {
                    nextAction()
                }
            }
        }) { sheet in
            switch sheet {
            case .addAccount:
                AddAccountSheet(
                    existingAccount: nil,
                    currentReportDate: viewModel.selectedReportDate,
                    existingDetail: nil,
                    defaultRegion: viewModel.selectedMarketFilter,
                    availableGroups: viewModel.availableGroups,
                    defaultGroup: viewModel.activeGroupForNewAccount,
                    onDismiss: { activeSheet = nil },
                    onOpenShopeeLogin: { region in
                        pendingAfterSheetDismiss = {
                            viewModel.openShopeeLogin(region: region)
                        }
                        activeSheet = nil
                    },
                    onImportTxtFile: {
                        pendingAfterSheetDismiss = {
                            viewModel.sheetSyncStatus = ""
                            activeSheet = .importTxt
                        }
                        activeSheet = nil
                    },
                    onSaveAccount: { account, comm, clicks, orders in
                        activeSheet = nil
                        viewModel.saveAccount(account, commission: comm, clicks: clicks, orders: orders)
                    }
                )

            case .editAccount(let account):
                let currentDetail = viewModel.detailForAccount(account.id)
                AddAccountSheet(
                    existingAccount: account,
                    currentReportDate: viewModel.selectedReportDate,
                    existingDetail: currentDetail,
                    defaultRegion: account.region,
                    availableGroups: viewModel.availableGroups,
                    defaultGroup: account.groupName,
                    onDismiss: { activeSheet = nil },
                    onOpenShopeeLogin: { region in
                        pendingAfterSheetDismiss = {
                            viewModel.openShopeeLogin(region: region, targetAccount: account)
                        }
                        activeSheet = nil
                    },
                    onImportTxtFile: {
                        pendingAfterSheetDismiss = {
                            viewModel.sheetSyncStatus = ""
                            activeSheet = .importTxt
                        }
                        activeSheet = nil
                    },
                    onSaveAccount: { updatedAccount, comm, clicks, orders in
                        activeSheet = nil
                        viewModel.saveAccount(updatedAccount, commission: comm, clicks: clicks, orders: orders)
                    }
                )

            case .datePicker:
                DatePickerSheet(
                    currentDate: viewModel.selectedReportDate,
                    onDismiss: { activeSheet = nil },
                    onDateSelected: { newDate in
                        activeSheet = nil
                        viewModel.setSelectedDate(newDate)
                    }
                )

            case .importTxt:
                ImportTxtSheet(
                    initialRegion: viewModel.selectedMarketFilter,
                    availableGroups: viewModel.availableGroups,
                    initialGroupFilter: viewModel.selectedGroupFilter,
                    initialSheetConfig: viewModel.googleSheetConfig,
                    loadSheetConfigForGroup: { grp in viewModel.loadSheetConfigForGroup(grp) },
                    isSyncingSheet: viewModel.isSyncingSheet,
                    sheetSyncStatus: viewModel.sheetSyncStatus,
                    onDismiss: { activeSheet = nil },
                    onConfirmSelectFile: { region, group in
                        pendingAfterSheetDismiss = {
                            viewModel.pendingImportRegion = region
                            viewModel.pendingImportGroup = group
                            viewModel.isShowingFileImporter = true
                        }
                        activeSheet = nil
                    },
                    onSyncGoogleSheet: { cfg, region, groupFilter in
                        viewModel.syncCredentialsFromGoogleSheet(
                            config: cfg,
                            targetRegionForNew: region,
                            targetGroupFilter: groupFilter
                        ) { ok, _ in
                            if ok {
                                activeSheet = nil
                            }
                        }
                    }
                )

            case .accountHistory(let account):
                AccountHistorySheet(
                    account: account,
                    selectedMonthIndex: viewModel.selectedHistoryMonthIndex,
                    monthLabels: viewModel.historyMonthLabels,
                    stats: viewModel.historyStats,
                    isLoading: viewModel.isHistoryLoading,
                    onDismiss: { activeSheet = nil },
                    onSelectMonth: { idx in
                        viewModel.setHistoryMonthIndex(idx)
                    },
                    onEditAccount: {
                        pendingAfterSheetDismiss = {
                            activeSheet = .editAccount(account)
                        }
                        activeSheet = nil
                    }
                )

            case .phoneSignSettings:
                PhoneSignSettingsSheet(
                    config: viewModel.phoneSignConfig,
                    testStatus: viewModel.phoneSignTestStatus,
                    onTest: { cfg in viewModel.testPhoneSignConnection(cfg) },
                    onSave: { cfg in
                        viewModel.savePhoneSignConfig(cfg)
                        activeSheet = nil
                    },
                    onDismiss: { activeSheet = nil }
                )

            case .manageGroups:
                ManageGroupsSheet(
                    groups: viewModel.availableGroups,
                    countForGroup: { grp in viewModel.marketAccountCount(forGroup: grp) },
                    onCreateGroup: { name in viewModel.createGroup(name) },
                    onRenameGroup: { oldName, newName in viewModel.renameGroup(oldName: oldName, to: newName) },
                    onDeleteGroup: { name in viewModel.deleteGroup(name) },
                    onDismiss: { activeSheet = nil }
                )

            case .bulkMoveGroup:
                BulkMoveGroupSheet(
                    selectedCount: viewModel.selectedAccountIds.count,
                    groups: viewModel.availableGroups,
                    onMoveToGroup: { targetGrp in
                        activeSheet = nil
                        viewModel.moveSelectedAccountsToGroup(targetGrp)
                    },
                    onDismiss: { activeSheet = nil }
                )
            }
        }
        .fullScreenCover(isPresented: $viewModel.showShopeeLoginSheet) {
            ShopeeLoginSheet(
                region: viewModel.loginRegion,
                targetAccount: viewModel.loginTargetAccount,
                batchIndex: viewModel.batchCookieIndex,
                batchTotal: viewModel.batchCookieQueue.count,
                batchSuccessCount: viewModel.batchCookieSuccessCount,
                batchSkippedCount: viewModel.batchCookieSkippedCount,
                batchNotice: viewModel.batchCookieNotice,
                onSkipBatchAccount: viewModel.batchCookieQueue.isEmpty ? nil : {
                    viewModel.skipCurrentBatchCookieAccount()
                },
                onDismiss: {
                    viewModel.dismissShopeeLoginSheet()
                },
                onLoginSuccess: { cookieStr in
                    viewModel.onShopeeLoginSuccess(cookieStr: cookieStr, region: viewModel.loginRegion)
                }
            )
        }
        .background(
            Color.clear
                .fileImporter(
                    isPresented: $viewModel.isShowingFileImporter,
                    allowedContentTypes: [.plainText],
                    allowsMultipleSelection: false
                ) { result in
                    viewModel.handleImportResult(result)
                }
        )
        .background(
            Color.clear
                .fileExporter(
                    isPresented: $viewModel.isShowingFileExporter,
                    document: viewModel.exportDocument,
                    contentType: .plainText,
                    defaultFilename: "ShopeeAccounts_Backup.txt"
                ) { result in
                    viewModel.handleExportResult(result)
                }
        )
        .alert("Xóa tài khoản?", isPresented: Binding(
            get: { accountPendingDelete != nil },
            set: { if !$0 { accountPendingDelete = nil } }
        )) {
            Button("Xóa", role: .destructive) {
                if let acc = accountPendingDelete {
                    viewModel.deleteAccount(acc.id)
                }
                accountPendingDelete = nil
            }
            Button("Hủy", role: .cancel) {
                accountPendingDelete = nil
            }
        } message: {
            Text("Xóa tài khoản '\(accountPendingDelete?.name ?? "")' và toàn bộ lịch sử báo cáo của tài khoản này?")
        }
        .alert("Xóa \(viewModel.selectedAccountIds.count) tài khoản?", isPresented: $showBulkDeleteConfirm) {
            Button("Xóa", role: .destructive) {
                viewModel.deleteSelectedAccounts()
            }
            Button("Hủy", role: .cancel) {}
        } message: {
            Text("Xóa toàn bộ các tài khoản đã chọn cùng lịch sử báo cáo của chúng?")
        }
    }

    // MARK: - Sections

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.12"
    }

    private var headerSection: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Shopee Chuyển Đổi")
                    .font(.system(size: 25, weight: .bold))
                    .foregroundColor(AppTheme.textPrimaryDark)

                Text("Thinaptm ▪ v\(appVersion) ▪ \(viewModel.phoneSignConfig.enabled ? "PhoneSign ON" : "PhoneSign OFF")")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(AppTheme.textSecondaryGray)
            }

            Spacer()

            HStack(spacing: 8) {
                Button(action: {
                    selectedTab = 1
                }) {
                    Image(systemName: "slider.horizontal.3")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(viewModel.phoneSignConfig.enabled ? AppTheme.shopeeOrange : AppTheme.textSecondaryGray)
                        .frame(width: 40, height: 40)
                        .background(Color.white)
                        .clipShape(Circle())
                        .shadow(color: Color.black.opacity(0.05), radius: 3, x: 0, y: 1)
                }

                Button(action: { viewModel.toggleAmountVisibility() }) {
                    Image(systemName: viewModel.isAmountVisible ? "eye" : "eye.slash")
                        .font(.system(size: 19, weight: .medium))
                        .foregroundColor(AppTheme.textPrimaryDark)
                        .frame(width: 40, height: 40)
                        .background(Color.white)
                        .clipShape(Circle())
                        .shadow(color: Color.black.opacity(0.05), radius: 3, x: 0, y: 1)
                }
            }
        }
    }

    private var marketFilterBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(ShopeeRegion.allCases) { region in
                    let isSelected = viewModel.selectedMarketFilter == region
                    Button(action: { viewModel.setMarketFilter(region) }) {
                        Text(region.shortFilterLabel)
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(isSelected ? .white : AppTheme.textPrimaryDark)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(isSelected ? AppTheme.shopeeOrange : AppTheme.pillUnselected)
                            .cornerRadius(16)
                    }
                }
            }
        }
    }

    private var groupFilterBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                let allSelected = viewModel.selectedGroupFilter == AccountGroups.allFilter
                Button(action: { viewModel.setGroupFilter(AccountGroups.allFilter) }) {
                    Text("Tất cả (\(viewModel.marketAccountsCount))")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(allSelected ? .white : AppTheme.textPrimaryDark)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(allSelected ? Color(red: 0.12, green: 0.16, blue: 0.22) : Color.white)
                        .cornerRadius(14)
                        .overlay(
                            RoundedRectangle(cornerRadius: 14)
                                .stroke(allSelected ? Color.clear : Color.gray.opacity(0.28), lineWidth: 1)
                        )
                }

                ForEach(viewModel.availableGroups, id: \.self) { grp in
                    let isSelected = viewModel.selectedGroupFilter == grp
                    let cnt = viewModel.marketAccountCount(forGroup: grp)
                    Button(action: { viewModel.setGroupFilter(grp) }) {
                        Text("\(grp) (\(cnt))")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(isSelected ? .white : AppTheme.textPrimaryDark)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 6)
                            .background(isSelected ? Color(red: 0.12, green: 0.16, blue: 0.22) : Color.white)
                            .cornerRadius(14)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke(isSelected ? Color.clear : Color.gray.opacity(0.28), lineWidth: 1)
                            )
                    }
                }

                Button(action: { activeSheet = .manageGroups }) {
                    Text("+ Nhóm")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(AppTheme.shopeeOrange)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(AppTheme.shopeeOrangeLight)
                        .cornerRadius(14)
                        .overlay(
                            RoundedRectangle(cornerRadius: 14)
                                .stroke(AppTheme.shopeeOrange.opacity(0.5), lineWidth: 1)
                        )
                }
            }
        }
    }

    private var dateSelectorCard: some View {
        let canGoNext = viewModel.canShiftDateForward

        return HStack(spacing: 8) {
            HStack(spacing: 4) {
                Text("Kỳ:")
                    .font(.system(size: 15, weight: .bold))
                    .foregroundColor(AppTheme.textPrimaryDark)

                Text(viewModel.selectedReportDate)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundColor(AppTheme.textPrimaryDark)
                    .lineLimit(1)
                    .minimumScaleFactor(0.65)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            HStack(spacing: 6) {
                Button(action: { viewModel.shiftSelectedDate(byDays: -1) }) {
                    Text("Trước")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(AppTheme.textPrimaryDark)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(Color.white)
                        .cornerRadius(10)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(AppTheme.cardBorderYellow, lineWidth: 1)
                        )
                }

                Button(action: { viewModel.shiftSelectedDate(byDays: 1) }) {
                    Text("Sau")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(canGoNext ? AppTheme.textPrimaryDark : AppTheme.textSecondaryGray.opacity(0.45))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(Color.white.opacity(canGoNext ? 1.0 : 0.6))
                        .cornerRadius(10)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(AppTheme.cardBorderYellow.opacity(canGoNext ? 1.0 : 0.5), lineWidth: 1)
                        )
                }
                .disabled(!canGoNext)

                Button("Đổi") {
                    activeSheet = .datePicker
                }
                .font(.system(size: 15, weight: .bold))
                .foregroundColor(AppTheme.shopeeRed)
                .padding(.leading, 4)
            }
            .fixedSize(horizontal: true, vertical: false)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(AppTheme.cardBackgroundLightYellow)
        .cornerRadius(14)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(AppTheme.cardBorderYellow, lineWidth: 1)
        )
    }

    private var totalCommissionCard: some View {
        let totalCommission = viewModel.summaryReport?.totalCommission ?? 0
        let totalAccounts = viewModel.summaryReport?.totalAccounts ?? viewModel.filteredAccounts.count
        let lastUpdated = viewModel.summaryReport?.lastUpdatedTime ?? ""
        let region = viewModel.selectedMarketFilter
        let currency = region.currencySymbol
        let fin = viewModel.financeSettings
        let netVnd = fin.netVnd(localAmount: totalCommission, region: region)
        let grossVnd = fin.grossVnd(localAmount: totalCommission, region: region)
        let formattedCommission = viewModel.isAmountVisible
            ? "\(AppFormatters.formatDots(totalCommission)) \(currency)"
            : "•••••••• \(currency)"
        let formattedNetVnd = viewModel.isAmountVisible
            ? "\(AppFormatters.formatDots(netVnd)) VNĐ"
            : "•••••••• VNĐ"
        let formattedGrossVnd = viewModel.isAmountVisible
            ? "\(AppFormatters.formatDots(grossVnd)) VNĐ"
            : "•••••••• VNĐ"
        let groupSuffix = viewModel.selectedGroupFilter == AccountGroups.allFilter ? "" : " • \(viewModel.selectedGroupFilter)"
        let footerText = "\(totalAccounts) tài khoản\(groupSuffix)" + (lastUpdated.isEmpty ? "" : " ▪ Cập nhật \(lastUpdated)")

        return VStack(alignment: .leading, spacing: 4) {
            Text("TỔNG HOA HỒNG CHUYỂN ĐỔI")
                .font(.system(size: 13, weight: .bold))
                .foregroundColor(Color.white.opacity(0.9))

            Text(viewModel.selectedReportDate)
                .font(.system(size: 12))
                .foregroundColor(Color.white.opacity(0.85))

            Text("💰 \(formattedCommission)")
                .font(.system(size: 26, weight: .heavy))
                .foregroundColor(.white)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .padding(.top, 2)

            if region != .vn {
                VStack(alignment: .leading, spacing: 2) {
                    HStack(alignment: .firstTextBaseline) {
                        Text("Thực nhận (\(fin.formattedSharePercent))")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(Color.white.opacity(0.92))
                        Spacer()
                        Text(formattedNetVnd)
                            .font(.system(size: 17, weight: .heavy))
                            .foregroundColor(.white)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                    }

                    Text("Quy đổi gốc: \(formattedGrossVnd) (1 \(currency) = \(fin.formattedRate(region)) đ)")
                        .font(.system(size: 11))
                        .foregroundColor(Color.white.opacity(0.82))
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)
                }
                .padding(.horizontal, 11)
                .padding(.vertical, 8)
                .background(Color.white.opacity(0.16))
                .cornerRadius(11)
                .padding(.top, 3)
            }

            Rectangle()
                .fill(Color.white.opacity(0.25))
                .frame(height: 1)
                .padding(.vertical, 5)

            Text(footerText)
                .font(.system(size: 12))
                .foregroundColor(Color.white.opacity(0.85))
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(AppTheme.shopeeOrange)
        .cornerRadius(20)
    }

    private var actionButtonsRow: some View {
        HStack(spacing: 6) {
            Button(action: { activeSheet = .addAccount }) {
                HStack(spacing: 4) {
                    Image(systemName: "plus")
                        .font(.system(size: 13, weight: .bold))
                    Text("Thêm TK")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundColor(.white)
                .frame(maxWidth: .infinity)
                .frame(height: 39)
                .background(AppTheme.shopeeOrange)
                .cornerRadius(12)
            }

            Button(action: {
                viewModel.sheetSyncStatus = ""
                activeSheet = .importTxt
            }) {
                HStack(spacing: 4) {
                    Image(systemName: "square.and.arrow.down")
                        .font(.system(size: 12, weight: .bold))
                    Text("Nhập/Sheet")
                        .font(.system(size: 12, weight: .bold))
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }
                .foregroundColor(AppTheme.shopeeOrange)
                .frame(maxWidth: .infinity)
                .frame(height: 39)
                .background(Color.white)
                .cornerRadius(12)
                .overlay(
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(AppTheme.shopeeOrange.opacity(0.7), lineWidth: 1)
                )
            }

            Button(action: { viewModel.prepareExportTxt() }) {
                HStack(spacing: 4) {
                    Image(systemName: "square.and.arrow.up")
                        .font(.system(size: 12, weight: .bold))
                    Text("Xuất TXT")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundColor(AppTheme.shopeeOrange)
                .frame(maxWidth: .infinity)
                .frame(height: 39)
                .background(Color.white)
                .cornerRadius(12)
                .overlay(
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(AppTheme.shopeeOrange.opacity(0.7), lineWidth: 1)
                )
            }
        }
    }

    private var syncControlRow: some View {
        HStack(spacing: 8) {
            Button(action: { viewModel.refreshData() }) {
                HStack(spacing: 5) {
                    if viewModel.isLoading {
                        ProgressView()
                            .progressViewStyle(CircularProgressViewStyle(tint: .white))
                            .scaleEffect(0.75)
                    } else {
                        Image(systemName: "arrow.clockwise")
                            .font(.system(size: 12, weight: .bold))
                    }
                    Text(viewModel.isLoading ? "Đang lấy..." : "Lấy Hoa Hồng")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundColor(.white)
                .frame(maxWidth: .infinity)
                .frame(height: 38)
                .background(Color(red: 0.12, green: 0.16, blue: 0.22))
                .cornerRadius(11)
            }
            .disabled(viewModel.isLoading || viewModel.isFetchingVideoClicks)

            Button(action: { viewModel.refreshMarketVideoAndClicks() }) {
                HStack(spacing: 4) {
                    if viewModel.isFetchingVideoClicks {
                        ProgressView()
                            .progressViewStyle(CircularProgressViewStyle(tint: AppTheme.shopeeOrange))
                            .scaleEffect(0.75)
                    } else {
                        Image(systemName: "play.rectangle.fill")
                            .font(.system(size: 12, weight: .bold))
                    }
                    Text(viewModel.isFetchingVideoClicks ? "Đang lấy..." : "Video & Click")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundColor(AppTheme.shopeeOrange)
                .frame(maxWidth: .infinity)
                .frame(height: 38)
                .background(Color.white)
                .cornerRadius(11)
                .overlay(
                    RoundedRectangle(cornerRadius: 11)
                        .stroke(AppTheme.shopeeOrange.opacity(0.65), lineWidth: 1)
                )
            }
            .disabled(viewModel.isLoading || viewModel.isFetchingVideoClicks)
        }
    }

    private func statusBannerView(_ text: String) -> some View {
        HStack {
            Text(text)
                .font(.system(size: 12))
                .foregroundColor(AppTheme.textPrimaryDark)
            Spacer()
            Button(action: { viewModel.dismissStatusBanner() }) {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(AppTheme.textSecondaryGray)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(Color.white)
        .cornerRadius(10)
        .overlay(
            RoundedRectangle(cornerRadius: 10)
                .stroke(Color.gray.opacity(0.22), lineWidth: 1)
        )
    }

    private var accountsListHeader: some View {
        HStack {
            HStack(spacing: 5) {
                Text("DANH SÁCH (\(viewModel.filteredAccounts.count))")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(AppTheme.textSecondaryGray)

                if viewModel.dieCount > 0 {
                    Button(action: { viewModel.toggleOnlyDeadFilter() }) {
                        Text("⚠ Die: \(viewModel.dieCount)\(viewModel.onlyDeadFilter ? " ✓" : "")")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(viewModel.onlyDeadFilter ? .white : AppTheme.shopeeRed)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(viewModel.onlyDeadFilter ? AppTheme.shopeeRed : Color(red: 1.0, green: 0.89, blue: 0.89))
                            .cornerRadius(9)
                    }
                }
            }

            Spacer()

            HStack(spacing: 8) {
                Button(action: {
                    if showSearchBar && !viewModel.searchQuery.isEmpty {
                        viewModel.searchQuery = ""
                    }
                    showSearchBar.toggle()
                }) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor((showSearchBar || !viewModel.searchQuery.isEmpty) ? AppTheme.shopeeOrange : AppTheme.textSecondaryGray)
                }

                Menu {
                    ForEach(AccountSortOrder.allCases) { order in
                        Button(action: { viewModel.sortOrder = order }) {
                            if viewModel.sortOrder == order {
                                Label(order.label, systemImage: "checkmark")
                            } else {
                                Text(order.label)
                            }
                        }
                    }
                } label: {
                    Image(systemName: "arrow.up.arrow.down")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(viewModel.sortOrder != .default ? AppTheme.shopeeOrange : AppTheme.textSecondaryGray)
                }

                Button(action: { viewModel.toggleSelectionMode() }) {
                    Text(viewModel.isSelectionMode ? "Xong" : "Chọn")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(viewModel.isSelectionMode ? .white : AppTheme.textPrimaryDark)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(viewModel.isSelectionMode ? Color(red: 0.12, green: 0.16, blue: 0.22) : Color.white)
                        .cornerRadius(9)
                        .overlay(
                            RoundedRectangle(cornerRadius: 9)
                                .stroke(viewModel.isSelectionMode ? Color.clear : Color.gray.opacity(0.32), lineWidth: 1)
                        )
                }
            }
        }
        .padding(.top, 2)
    }

    private var batchDeadCookieBar: some View {
        Group {
            if viewModel.isBatchRefreshingDeadCookies {
                HStack(spacing: 8) {
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: .white))
                        .scaleEffect(0.75)

                    Text(viewModel.batchSilentProgressText.isEmpty ? "Đang hồi cookie ngầm..." : viewModel.batchSilentProgressText)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)

                    Button(action: { viewModel.openBatchWebViewNow() }) {
                        Text("Mở Web")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(AppTheme.shopeeOrange)
                            .cornerRadius(8)
                    }

                    Button(action: { viewModel.stopBatchGetDeadCookies() }) {
                        Text("Dừng")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(AppTheme.shopeeRed)
                            .cornerRadius(8)
                    }
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
                .background(Color(red: 0.12, green: 0.16, blue: 0.22))
                .cornerRadius(11)
            } else {
                let deadTotal = viewModel.deadAccountsInScope.count
                Button(action: { viewModel.startBatchGetDeadCookies() }) {
                    HStack(spacing: 6) {
                        Image(systemName: "key.fill")
                            .font(.system(size: 12, weight: .bold))
                        Text("Lấy toàn bộ Cookie Die (\(deadTotal))")
                            .font(.system(size: 12, weight: .bold))
                    }
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 38)
                    .background(AppTheme.shopeeRed)
                    .cornerRadius(11)
                }
                .disabled(viewModel.isLoading || viewModel.isFetchingVideoClicks)
            }
        }
    }

    private var expandableSearchBar: some View {
        HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 13))
                .foregroundColor(AppTheme.textSecondaryGray)
            TextField("Tìm tên TK / user...", text: $viewModel.searchQuery)
                .font(.system(size: 13))
                .autocapitalization(.none)
                .disableAutocorrection(true)
            Button(action: {
                viewModel.searchQuery = ""
                showSearchBar = false
            }) {
                Image(systemName: "xmark.circle.fill")
                    .font(.system(size: 15))
                    .foregroundColor(AppTheme.textSecondaryGray)
            }
        }
        .padding(.horizontal, 10)
        .frame(height: 36)
        .background(Color.white)
        .cornerRadius(10)
        .overlay(
            RoundedRectangle(cornerRadius: 10)
                .stroke(Color.gray.opacity(0.28), lineWidth: 1)
        )
    }

    private var bulkActionBar: some View {
        let visibleIds = Set(viewModel.displayedAccounts.map { $0.id })
        let allSelected = !visibleIds.isEmpty && visibleIds.isSubset(of: viewModel.selectedAccountIds)
        return HStack(spacing: 6) {
            Text("Chọn: \(viewModel.selectedAccountIds.count)")
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.white)

            Spacer()

            Button(action: {
                if allSelected { viewModel.clearSelection() } else { viewModel.selectAllDisplayed() }
            }) {
                Text(allSelected ? "Bỏ chọn" : "Chọn hết")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(Color(red: 0.58, green: 0.77, blue: 0.99))
            }

            Button(action: { activeSheet = .bulkMoveGroup }) {
                Text("Chuyển nhóm")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(viewModel.selectedAccountIds.isEmpty ? AppTheme.shopeeOrange.opacity(0.45) : AppTheme.shopeeOrange)
                    .cornerRadius(8)
            }
            .disabled(viewModel.selectedAccountIds.isEmpty)

            Button(action: { showBulkDeleteConfirm = true }) {
                Text("Xóa")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 6)
                    .background(viewModel.selectedAccountIds.isEmpty ? AppTheme.shopeeRed.opacity(0.45) : AppTheme.shopeeRed)
                    .cornerRadius(8)
            }
            .disabled(viewModel.selectedAccountIds.isEmpty)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(Color(red: 0.12, green: 0.16, blue: 0.22))
        .cornerRadius(12)
    }

    private var accountsListSection: some View {
        LazyVStack(spacing: 12) {
            if viewModel.displayedAccounts.isEmpty {
                VStack(spacing: 8) {
                    Text(
                        viewModel.onlyDeadFilter
                            ? "Không có tài khoản nào Die Cookie!"
                            : "Chưa có tài khoản nào ở thị trường \(viewModel.selectedMarketFilter.displayName)"
                    )
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(AppTheme.textSecondaryGray)
                        .multilineTextAlignment(.center)
                    if !viewModel.onlyDeadFilter {
                        Text("Nhấn \"+ Thêm TK\" hoặc \"Nhập TXT\" để bắt đầu.")
                            .font(.system(size: 12))
                            .foregroundColor(AppTheme.textSecondaryGray.opacity(0.8))
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 28)
                .background(Color.white)
                .cornerRadius(16)
            } else {
                let showGroupBadge = viewModel.selectedGroupFilter == AccountGroups.allFilter && viewModel.availableGroups.count > 1
                ForEach(viewModel.displayedAccounts) { account in
                    AccountItemCardView(
                        account: account,
                        detail: viewModel.detailForAccount(account.id),
                        isAmountVisible: viewModel.isAmountVisible,
                        isBusy: viewModel.busyAccountId == account.id,
                        showGroupBadge: showGroupBadge,
                        isSelectionMode: viewModel.isSelectionMode,
                        isSelected: viewModel.selectedAccountIds.contains(account.id),
                        onTap: {
                            if viewModel.isSelectionMode {
                                viewModel.toggleSelectAccount(account.id)
                            } else {
                                viewModel.openAccountHistory(account)
                                activeSheet = .accountHistory(account)
                            }
                        },
                        onGetCookie: {
                            viewModel.triggerGetCookie(for: account)
                        },
                        onFetchVideoClick: {
                            viewModel.refreshSingleAccountVideoAndClicks(account)
                        },
                        onEdit: {
                            activeSheet = .editAccount(account)
                        },
                        onDelete: {
                            accountPendingDelete = account
                        }
                    )
                }
            }
        }
    }

    @ViewBuilder
    private var toastOverlay: some View {
        if let msg = viewModel.toastMessage {
            Text(msg)
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(.white)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(Color.black.opacity(0.82))
                .cornerRadius(12)
                .padding(.horizontal, 20)
                .padding(.bottom, 64)
                .transition(.opacity)
        }
    }
}

private struct SettingsTabView: View {
    let appVersion: String
    let totalAccounts: Int
    let totalGroups: Int
    let financeSettings: FinanceSettingsConfig
    let isFetchingRates: Bool
    let rateFetchStatus: String
    let phoneSignConfig: PhoneSignConfig
    let phoneSignTestStatus: String
    let isBackupBusy: Bool
    let backupStatusMessage: String
    @Binding var isShowingBackupExporter: Bool
    @Binding var isShowingBackupImporter: Bool
    let backupDocument: ShopeeBackupJsonDocument
    let onSaveFinance: (FinanceSettingsConfig) -> Void
    let onFetchLiveRates: () -> Void
    let onSavePhoneSign: (PhoneSignConfig) -> Void
    let onTestPhoneSign: (PhoneSignConfig) -> Void
    let onExportFullBackup: () -> Void
    let onImportFullBackup: () -> Void
    let onBackupExportResult: (Result<URL, Error>) -> Void
    let onBackupImportResult: (Result<[URL], Error>) -> Void

    @State private var shareStr: String
    @State private var phRateStr: String
    @State private var idRateStr: String
    @State private var myRateStr: String
    @State private var thRateStr: String

    @State private var signEnabled: Bool
    @State private var signUrl: String
    @State private var signApiKey: String

    init(
        appVersion: String,
        totalAccounts: Int,
        totalGroups: Int,
        financeSettings: FinanceSettingsConfig,
        isFetchingRates: Bool,
        rateFetchStatus: String,
        phoneSignConfig: PhoneSignConfig,
        phoneSignTestStatus: String,
        isBackupBusy: Bool,
        backupStatusMessage: String,
        isShowingBackupExporter: Binding<Bool>,
        isShowingBackupImporter: Binding<Bool>,
        backupDocument: ShopeeBackupJsonDocument,
        onSaveFinance: @escaping (FinanceSettingsConfig) -> Void,
        onFetchLiveRates: @escaping () -> Void,
        onSavePhoneSign: @escaping (PhoneSignConfig) -> Void,
        onTestPhoneSign: @escaping (PhoneSignConfig) -> Void,
        onExportFullBackup: @escaping () -> Void,
        onImportFullBackup: @escaping () -> Void,
        onBackupExportResult: @escaping (Result<URL, Error>) -> Void,
        onBackupImportResult: @escaping (Result<[URL], Error>) -> Void
    ) {
        self.appVersion = appVersion
        self.totalAccounts = totalAccounts
        self.totalGroups = totalGroups
        self.financeSettings = financeSettings
        self.isFetchingRates = isFetchingRates
        self.rateFetchStatus = rateFetchStatus
        self.phoneSignConfig = phoneSignConfig
        self.phoneSignTestStatus = phoneSignTestStatus
        self.isBackupBusy = isBackupBusy
        self.backupStatusMessage = backupStatusMessage
        self._isShowingBackupExporter = isShowingBackupExporter
        self._isShowingBackupImporter = isShowingBackupImporter
        self.backupDocument = backupDocument
        self.onSaveFinance = onSaveFinance
        self.onFetchLiveRates = onFetchLiveRates
        self.onSavePhoneSign = onSavePhoneSign
        self.onTestPhoneSign = onTestPhoneSign
        self.onExportFullBackup = onExportFullBackup
        self.onImportFullBackup = onImportFullBackup
        self.onBackupExportResult = onBackupExportResult
        self.onBackupImportResult = onBackupImportResult

        _shareStr = State(initialValue: Self.cleanNumber(financeSettings.sharePercent))
        _phRateStr = State(initialValue: Self.cleanNumber(financeSettings.phRateVnd))
        _idRateStr = State(initialValue: Self.cleanNumber(financeSettings.idRateVnd))
        _myRateStr = State(initialValue: Self.cleanNumber(financeSettings.myRateVnd))
        _thRateStr = State(initialValue: Self.cleanNumber(financeSettings.thRateVnd))
        _signEnabled = State(initialValue: phoneSignConfig.enabled)
        _signUrl = State(initialValue: phoneSignConfig.baseUrl)
        _signApiKey = State(initialValue: phoneSignConfig.apiKey)
    }

    private static func cleanNumber(_ val: Double) -> String {
        if val.truncatingRemainder(dividingBy: 1.0) == 0 {
            return "\(Int(val))"
        }
        var s = String(format: "%.2f", val)
        while s.hasSuffix("0") { s.removeLast() }
        if s.hasSuffix(".") { s.removeLast() }
        return s
    }

    private func dismissKeyboard() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    private func parsePositive(_ raw: String, fallback: Double) -> Double {
        let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: ",", with: ".")
        if let v = Double(normalized), v > 0 { return v }
        return fallback
    }

    private var previewLine: String {
        let share = min(max(parsePositive(shareStr, fallback: financeSettings.sharePercent), 0.1), 100.0)
        let phRate = parsePositive(phRateStr, fallback: financeSettings.phRateVnd)
        let sampleNet = Int64((1000.0 * phRate * (share / 100.0)).rounded())
        let shareTxt = Self.cleanNumber(share)
        return "🇻🇳 Việt Nam giữ nguyên hoa hồng gốc (không quy đổi) • VD: 1.000 ₱ × \(Self.cleanNumber(phRate)) × \(shareTxt)% = \(AppFormatters.formatDots(sampleNet)) VNĐ"
    }

    var body: some View {
        NavigationView {
            Form {
                Section(
                    header: Text("Tỷ lệ hoa hồng tôi nhận được"),
                    footer: Text(previewLine)
                ) {
                    HStack {
                        Text("Tỷ lệ thực nhận (%)")
                            .font(.system(size: 14))
                        Spacer()
                        TextField("63", text: $shareStr)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 90)
                        Text("%")
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                }

                Section(header: Text("Tỷ giá quy đổi sang VNĐ")) {
                    HStack {
                        Text("🇵🇭 Philippines (1 ₱)")
                            .font(.system(size: 14))
                        Spacer()
                        TextField("446", text: $phRateStr)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 100)
                        Text("VNĐ")
                            .font(.system(size: 12))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }

                    HStack {
                        Text("🇮🇩 Indonesia (1 Rp)")
                            .font(.system(size: 14))
                        Spacer()
                        TextField("1.56", text: $idRateStr)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 100)
                        Text("VNĐ")
                            .font(.system(size: 12))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }

                    HStack {
                        Text("🇲🇾 Malaysia (1 RM)")
                            .font(.system(size: 14))
                        Spacer()
                        TextField("6918", text: $myRateStr)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 100)
                        Text("VNĐ")
                            .font(.system(size: 12))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }

                    HStack {
                        Text("🇹🇭 Thái Lan (1 ฿)")
                            .font(.system(size: 14))
                        Spacer()
                        TextField("842", text: $thRateStr)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 100)
                        Text("VNĐ")
                            .font(.system(size: 12))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }

                    Button(action: {
                        dismissKeyboard()
                        onFetchLiveRates()
                    }) {
                        HStack(spacing: 6) {
                            if isFetchingRates {
                                ProgressView()
                                    .progressViewStyle(CircularProgressViewStyle(tint: AppTheme.shopeeOrange))
                                    .scaleEffect(0.8)
                            } else {
                                Image(systemName: "arrow.triangle.2.circlepath")
                                    .font(.system(size: 13, weight: .bold))
                            }
                            Text(isFetchingRates ? "Đang lấy tỷ giá hôm nay..." : "Lấy tỷ giá hôm nay (+10% thực tế)")
                                .font(.system(size: 13, weight: .bold))
                        }
                        .foregroundColor(AppTheme.shopeeOrange)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                    }
                    .buttonStyle(.borderless)
                    .disabled(isFetchingRates)

                    if !rateFetchStatus.isEmpty {
                        Text(rateFetchStatus)
                            .font(.system(size: 12))
                            .foregroundColor(rateFetchStatus.hasPrefix("Tỷ giá") ? .green : AppTheme.shopeeRed)
                    }

                    HStack(spacing: 10) {
                        Button(action: {
                            dismissKeyboard()
                            let cfg = FinanceSettingsConfig(
                                sharePercent: min(max(parsePositive(shareStr, fallback: 63.0), 0.1), 100.0),
                                phRateVnd: parsePositive(phRateStr, fallback: 446.0),
                                idRateVnd: parsePositive(idRateStr, fallback: 1.56),
                                myRateVnd: parsePositive(myRateStr, fallback: 6918.0),
                                thRateVnd: parsePositive(thRateStr, fallback: 842.0)
                            )
                            onSaveFinance(cfg)
                        }) {
                            Text("Lưu tỷ giá & %")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(AppTheme.shopeeOrange)
                                .cornerRadius(10)
                        }
                        .buttonStyle(.borderless)

                        Button(action: {
                            dismissKeyboard()
                            let def = FinanceSettingsConfig()
                            shareStr = "63"
                            phRateStr = "446"
                            idRateStr = "1.56"
                            myRateStr = "6918"
                            thRateStr = "842"
                            onSaveFinance(def)
                        }) {
                            Text("Mặc định")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(AppTheme.textPrimaryDark)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 10)
                                .background(Color.gray.opacity(0.14))
                                .cornerRadius(10)
                        }
                        .buttonStyle(.borderless)
                    }
                    .padding(.vertical, 4)
                }

                Section(
                    header: Text("Ký số anti-bot (PhoneSign)"),
                    footer: Text("Gọi trực tiếp Shopee trước (~200ms). Chỉ gọi PhoneSign dự phòng khi dính 418 để không làm chậm đồng bộ.")
                ) {
                    Toggle("Bật dự phòng PhoneSign (chống 418)", isOn: $signEnabled)
                        .tint(AppTheme.shopeeOrange)

                    TextField("URL Gateway", text: $signUrl)
                        .autocapitalization(.none)
                        .disableAutocorrection(true)

                    TextField("X-API-Key", text: $signApiKey)
                        .autocapitalization(.none)
                        .disableAutocorrection(true)

                    HStack(spacing: 10) {
                        Button("Test kết nối") {
                            onTestPhoneSign(PhoneSignConfig(enabled: signEnabled, baseUrl: signUrl, apiKey: signApiKey))
                        }
                        .buttonStyle(.borderless)
                        .foregroundColor(AppTheme.shopeeOrange)

                        Spacer()

                        Button("Lưu PhoneSign") {
                            dismissKeyboard()
                            onSavePhoneSign(PhoneSignConfig(enabled: signEnabled, baseUrl: signUrl, apiKey: signApiKey))
                        }
                        .buttonStyle(.borderless)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(AppTheme.shopeeOrange)
                    }

                    if !phoneSignTestStatus.isEmpty {
                        Text(phoneSignTestStatus)
                            .font(.system(size: 12))
                            .foregroundColor(phoneSignTestStatus.contains("OK") ? .green : AppTheme.shopeeRed)
                    }
                }

                Section(
                    header: Text("Sao lưu & Khôi phục toàn bộ (.JSON)"),
                    footer: Text("Gom đủ tài khoản, cookie, nhóm, lịch sử doanh thu, số video, tỷ giá & link Google Sheet (dùng chung Android ↔ iPhone — rất tiện khi cài lại Sideloadly).")
                ) {
                    HStack(spacing: 10) {
                        Button(action: {
                            dismissKeyboard()
                            onExportFullBackup()
                        }) {
                            Text("Sao lưu .JSON")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(isBackupBusy ? AppTheme.shopeeOrange.opacity(0.5) : AppTheme.shopeeOrange)
                                .cornerRadius(10)
                        }
                        .buttonStyle(.borderless)
                        .disabled(isBackupBusy)
                        .fileExporter(
                            isPresented: $isShowingBackupExporter,
                            document: backupDocument,
                            contentType: .json,
                            defaultFilename: "ShopeeCD_FullBackup.json",
                            onCompletion: onBackupExportResult
                        )

                        Button(action: {
                            dismissKeyboard()
                            onImportFullBackup()
                        }) {
                            HStack(spacing: 5) {
                                if isBackupBusy {
                                    ProgressView()
                                        .progressViewStyle(CircularProgressViewStyle(tint: AppTheme.shopeeOrange))
                                        .scaleEffect(0.75)
                                }
                                Text(isBackupBusy ? "Đang xử lý..." : "Khôi phục .JSON")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(AppTheme.shopeeOrange)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(AppTheme.shopeeOrangeLight)
                            .cornerRadius(10)
                        }
                        .buttonStyle(.borderless)
                        .disabled(isBackupBusy)
                        .fileImporter(
                            isPresented: $isShowingBackupImporter,
                            allowedContentTypes: [.json, .plainText, .data, .item],
                            allowsMultipleSelection: false,
                            onCompletion: onBackupImportResult
                        )
                    }
                    .padding(.vertical, 4)

                    if !backupStatusMessage.isEmpty {
                        Text(backupStatusMessage)
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(
                                backupStatusMessage.hasPrefix("Đã ") ? .green :
                                (backupStatusMessage.hasPrefix("Đang ") || backupStatusMessage.hasPrefix("Sẵn sàng") ? AppTheme.textSecondaryGray : AppTheme.shopeeRed)
                            )
                    }
                }

                Section(header: Text("Thông tin")) {
                    HStack {
                        Text("Phiên bản")
                        Spacer()
                        Text("v\(appVersion)")
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                    HStack {
                        Text("Tổng tài khoản / nhóm")
                        Spacer()
                        Text("\(totalAccounts) TK • \(totalGroups) nhóm")
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                }
            }
            .navigationTitle("Cài Đặt")
            .navigationBarTitleDisplayMode(.inline)
            .onChange(of: financeSettings) { newCfg in
                shareStr = Self.cleanNumber(newCfg.sharePercent)
                phRateStr = Self.cleanNumber(newCfg.phRateVnd)
                idRateStr = Self.cleanNumber(newCfg.idRateVnd)
                myRateStr = Self.cleanNumber(newCfg.myRateVnd)
                thRateStr = Self.cleanNumber(newCfg.thRateVnd)
            }
        }
        .navigationViewStyle(.stack)
    }
}

private struct PhoneSignSettingsSheet: View {
    @State private var enabled: Bool
    @State private var baseUrl: String
    @State private var apiKey: String
    let testStatus: String
    let onTest: (PhoneSignConfig) -> Void
    let onSave: (PhoneSignConfig) -> Void
    let onDismiss: () -> Void

    init(
        config: PhoneSignConfig,
        testStatus: String,
        onTest: @escaping (PhoneSignConfig) -> Void,
        onSave: @escaping (PhoneSignConfig) -> Void,
        onDismiss: @escaping () -> Void
    ) {
        _enabled = State(initialValue: config.enabled)
        _baseUrl = State(initialValue: config.baseUrl)
        _apiKey = State(initialValue: config.apiKey)
        self.testStatus = testStatus
        self.onTest = onTest
        self.onSave = onSave
        self.onDismiss = onDismiss
    }

    var body: some View {
        NavigationView {
            Form {
                Section(
                    header: Text("Ký số anti-bot (PhoneSign)"),
                    footer: Text("Gọi trực tiếp Shopee trước (~200ms). Chỉ gọi PhoneSign dự phòng khi dính 418 để không làm chậm đồng bộ.")
                ) {
                    Toggle("Bật dự phòng PhoneSign (chống 418)", isOn: $enabled)
                        .tint(AppTheme.shopeeOrange)

                    TextField("URL Gateway", text: $baseUrl)
                        .autocapitalization(.none)
                        .disableAutocorrection(true)

                    TextField("X-API-Key", text: $apiKey)
                        .autocapitalization(.none)
                        .disableAutocorrection(true)
                }

                Section {
                    Button("Test kết nối sign.aptm.io.vn") {
                        onTest(PhoneSignConfig(enabled: enabled, baseUrl: baseUrl, apiKey: apiKey))
                    }
                    .foregroundColor(AppTheme.shopeeOrange)

                    if !testStatus.isEmpty {
                        Text(testStatus)
                            .font(.system(size: 13))
                            .foregroundColor(testStatus.contains("OK") ? .green : AppTheme.shopeeRed)
                    }
                }
            }
            .navigationTitle("Cấu hình PhoneSign")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Hủy", action: onDismiss)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Lưu") {
                        onSave(PhoneSignConfig(enabled: enabled, baseUrl: baseUrl, apiKey: apiKey))
                    }
                    .font(.system(size: 15, weight: .bold))
                    .foregroundColor(AppTheme.shopeeOrange)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

private struct ManageGroupsSheet: View {
    let groups: [String]
    let countForGroup: (String) -> Int
    let onCreateGroup: (String) -> Bool
    let onRenameGroup: (String, String) -> Bool
    let onDeleteGroup: (String) -> Void
    let onDismiss: () -> Void

    @State private var newGroupName: String = ""
    @State private var renamingGroup: String? = nil
    @State private var renameText: String = ""

    var body: some View {
        NavigationView {
            Form {
                Section(header: Text("Tạo nhóm mới")) {
                    HStack(spacing: 8) {
                        TextField("VD: Nhóm 2, Team B...", text: $newGroupName)
                            .autocapitalization(.words)
                        Button("Thêm") {
                            if onCreateGroup(newGroupName) {
                                newGroupName = ""
                            }
                        }
                        .buttonStyle(.borderless)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(
                            newGroupName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                                ? AppTheme.shopeeOrange.opacity(0.45)
                                : AppTheme.shopeeOrange
                        )
                        .cornerRadius(8)
                        .disabled(newGroupName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }

                Section(
                    header: Text("Danh sách nhóm"),
                    footer: Text("Bấm bút chì để đổi tên bất kỳ nhóm nào. Xóa nhóm chỉ chuyển TK sang nhóm đầu tiên, không mất TK.")
                ) {
                    ForEach(groups, id: \.self) { grp in
                        if renamingGroup == grp {
                            HStack(spacing: 8) {
                                TextField("Tên nhóm", text: $renameText)
                                Button("Lưu") {
                                    if onRenameGroup(grp, renameText) {
                                        renamingGroup = nil
                                    }
                                }
                                .buttonStyle(.borderless)
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(AppTheme.shopeeOrange)
                            }
                        } else {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(grp)
                                        .font(.system(size: 15, weight: .semibold))
                                        .foregroundColor(AppTheme.textPrimaryDark)
                                    Text("\(countForGroup(grp)) TK ở thị trường hiện tại")
                                        .font(.system(size: 12))
                                        .foregroundColor(AppTheme.textSecondaryGray)
                                }
                                Spacer()
                                Button(action: {
                                    renamingGroup = grp
                                    renameText = grp
                                }) {
                                    Image(systemName: "pencil")
                                        .foregroundColor(AppTheme.textSecondaryGray)
                                }
                                .buttonStyle(.borderless)
                                .padding(.trailing, groups.count > 1 ? 8 : 0)

                                if groups.count > 1 {
                                    Button(action: { onDeleteGroup(grp) }) {
                                        Image(systemName: "trash")
                                            .foregroundColor(AppTheme.shopeeRed)
                                    }
                                    .buttonStyle(.borderless)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Quản lý Nhóm")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Xong", action: onDismiss)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(AppTheme.shopeeOrange)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

private struct BulkMoveGroupSheet: View {
    let selectedCount: Int
    let groups: [String]
    let onMoveToGroup: (String) -> Void
    let onDismiss: () -> Void

    @State private var newGroupName: String = ""

    var body: some View {
        NavigationView {
            Form {
                Section(header: Text("Chọn nhóm đích (\(selectedCount) TK)")) {
                    ForEach(groups, id: \.self) { grp in
                        Button(action: { onMoveToGroup(grp) }) {
                            HStack {
                                Text(grp)
                                    .foregroundColor(AppTheme.textPrimaryDark)
                                    .font(.system(size: 15, weight: .semibold))
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 12))
                                    .foregroundColor(AppTheme.textSecondaryGray)
                            }
                        }
                    }
                }

                Section(header: Text("Hoặc tạo nhóm mới & chuyển luôn")) {
                    HStack(spacing: 8) {
                        TextField("VD: Nhóm 2, Team B...", text: $newGroupName)
                        Button("Chuyển") {
                            let trimmed = newGroupName.trimmingCharacters(in: .whitespacesAndNewlines)
                            if !trimmed.isEmpty { onMoveToGroup(trimmed) }
                        }
                        .buttonStyle(.borderless)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(
                            newGroupName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                                ? AppTheme.shopeeOrange.opacity(0.45)
                                : AppTheme.shopeeOrange
                        )
                        .cornerRadius(8)
                        .disabled(newGroupName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
            .navigationTitle("Chuyển nhóm hàng loạt")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Hủy", action: onDismiss)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

private struct AccountItemCardView: View {
    let account: ShopeeAccount
    let detail: AccountCommissionDetail?
    let isAmountVisible: Bool
    let isBusy: Bool
    let showGroupBadge: Bool
    let isSelectionMode: Bool
    let isSelected: Bool
    let onTap: () -> Void
    let onGetCookie: () -> Void
    let onFetchVideoClick: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void

    private var currency: String { detail?.currencySymbol ?? account.region.currencySymbol }
    private var statusText: String { detail?.status ?? account.status }
    private var isDie: Bool {
        statusText.contains("Die") || account.cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
    private var isWarn: Bool { statusText.contains("418") || statusText.contains("Lỗi") }
    private var commissionAmount: Int64 { detail?.totalCommission ?? 0 }
    private var displayAmount: String {
        isAmountVisible
            ? "\(AppFormatters.formatDots(commissionAmount)) \(currency)"
            : "•••••••• \(currency)"
    }
    private var clicks: Int { detail?.clickCount ?? 0 }
    private var orders: Int { detail?.orderCount ?? 0 }
    private var postedVideos: Int? { detail?.videoCount ?? account.videoCount }
    private var videoCountText: String {
        if let v = postedVideos {
            return AppFormatters.formatCommas(v)
        }
        return "--"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            HStack(alignment: .center, spacing: 8) {
                if isSelectionMode {
                    Button(action: onTap) {
                        Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: 22))
                            .foregroundColor(isSelected ? AppTheme.shopeeOrange : AppTheme.textSecondaryGray)
                    }
                    .buttonStyle(.borderless)
                }

                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text("\(account.name) \(account.region.flagEmoji)")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(AppTheme.textPrimaryDark)
                            .lineLimit(1)

                        Text("(\(statusText))")
                            .font(.system(size: 12, weight: (isDie || isWarn) ? .bold : .regular))
                            .foregroundColor(
                                isDie ? AppTheme.shopeeRed
                                    : (isWarn ? Color.orange : AppTheme.textSecondaryGray)
                            )
                            .lineLimit(1)
                    }

                    Text("Hoa hồng chuyển đổi: \(displayAmount)")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(AppTheme.shopeeOrange)

                    Text("Lượt click: \(clicks) | Đơn chuyển đổi: \(orders)")
                        .font(.system(size: 12))
                        .foregroundColor(AppTheme.textSecondaryGray)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
                .onTapGesture(perform: onTap)

                // Video badge — tap to fetch Video & Click for this account on demand
                Button(action: onFetchVideoClick) {
                    VStack(spacing: 2) {
                        HStack(spacing: 3) {
                            Image(systemName: "play.rectangle.fill")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundColor(AppTheme.shopeeOrange)
                            Text(videoCountText)
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(AppTheme.textPrimaryDark)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                        }
                        Text("video")
                            .font(.system(size: 10, weight: .medium))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 6)
                    .frame(minWidth: 56)
                    .background(AppTheme.shopeeOrangeLight)
                    .cornerRadius(10)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(AppTheme.shopeeOrange.opacity(0.22), lineWidth: 1)
                    )
                }
                .disabled(isBusy)
            }

            // Bottom action row: per-account Get Cookie + UP indicator + edit/delete
            HStack(spacing: 6) {
                Button(action: onGetCookie) {
                    HStack(spacing: 4) {
                        if isBusy {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: isDie ? .white : AppTheme.shopeeOrange))
                                .scaleEffect(0.7)
                        } else {
                            Image(systemName: "key.fill")
                                .font(.system(size: 11, weight: .bold))
                        }
                        Text("Get Cookie")
                            .font(.system(size: 12, weight: .bold))
                    }
                    .foregroundColor(isDie ? .white : AppTheme.textPrimaryDark)
                    .padding(.horizontal, 10)
                    .frame(height: 30)
                    .background(isDie ? AppTheme.shopeeOrange : Color.white)
                    .cornerRadius(8)
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .stroke(isDie ? Color.clear : Color.gray.opacity(0.35), lineWidth: 1)
                    )
                }
                .disabled(isBusy)

                if account.hasCredentials {
                    Text("UP")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(Color(red: 0.11, green: 0.31, blue: 0.85))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(Color(red: 0.86, green: 0.92, blue: 1.0))
                        .cornerRadius(5)
                }

                if showGroupBadge {
                    Text(account.groupName)
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundColor(Color(red: 0.22, green: 0.25, blue: 0.32))
                        .lineLimit(1)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(Color(red: 0.95, green: 0.96, blue: 0.97))
                        .cornerRadius(5)
                }

                Spacer()

                Button(action: onEdit) {
                    Image(systemName: "pencil")
                        .font(.system(size: 16))
                        .foregroundColor(AppTheme.textSecondaryGray)
                        .frame(width: 32, height: 32)
                }

                Button(action: onDelete) {
                    Image(systemName: "trash")
                        .font(.system(size: 16))
                        .foregroundColor(AppTheme.textSecondaryGray)
                        .frame(width: 32, height: 32)
                }
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(Color.white)
        .cornerRadius(16)
        .shadow(color: Color.black.opacity(0.05), radius: 4, x: 0, y: 2)
    }
}
