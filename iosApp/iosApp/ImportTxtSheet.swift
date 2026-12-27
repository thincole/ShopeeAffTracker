import SwiftUI

struct ImportTxtSheet: View {
    let initialRegion: ShopeeRegion
    let availableGroups: [String]
    let initialGroupFilter: String
    let initialSheetConfig: GoogleSheetSyncConfig
    let loadSheetConfigForGroup: (String) -> GoogleSheetSyncConfig
    let isSyncingSheet: Bool
    let sheetSyncStatus: String
    let onDismiss: () -> Void
    let onConfirmSelectFile: (ShopeeRegion, String) -> Void
    let onSyncGoogleSheet: (GoogleSheetSyncConfig, ShopeeRegion, String) -> Void

    @State private var activeTab: Int = 0 // 0 = Google Sheet, 1 = File .TXT
    @State private var selectedRegion: ShopeeRegion
    @State private var selectedTxtGroup: String
    @State private var selectedSheetGroup: String
    @State private var sheetUrl: String
    @State private var defaultPass: String
    @State private var onlyExisting: Bool
    @State private var codeCol: String
    @State private var vnCol: String
    @State private var phCol: String
    @State private var idCol: String
    @State private var myCol: String
    @State private var thCol: String

    private var concreteGroups: [String] {
        var list: [String] = []
        for g in availableGroups {
            let trimmed = g.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && trimmed != AccountGroups.allFilter && !list.contains(trimmed) {
                list.append(trimmed)
            }
        }
        return list.isEmpty ? [AccountGroups.defaultGroup] : list
    }

    init(
        initialRegion: ShopeeRegion,
        availableGroups: [String] = [AccountGroups.defaultGroup],
        initialGroupFilter: String = AccountGroups.allFilter,
        initialSheetConfig: GoogleSheetSyncConfig = GoogleSheetSyncConfig(),
        loadSheetConfigForGroup: @escaping (String) -> GoogleSheetSyncConfig = { _ in GoogleSheetSyncConfig() },
        isSyncingSheet: Bool = false,
        sheetSyncStatus: String = "",
        onDismiss: @escaping () -> Void,
        onConfirmSelectFile: @escaping (ShopeeRegion, String) -> Void,
        onSyncGoogleSheet: @escaping (GoogleSheetSyncConfig, ShopeeRegion, String) -> Void
    ) {
        self.initialRegion = initialRegion
        self.availableGroups = availableGroups
        self.initialGroupFilter = initialGroupFilter
        self.initialSheetConfig = initialSheetConfig
        self.loadSheetConfigForGroup = loadSheetConfigForGroup
        self.isSyncingSheet = isSyncingSheet
        self.sheetSyncStatus = sheetSyncStatus
        self.onDismiss = onDismiss
        self.onConfirmSelectFile = onConfirmSelectFile
        self.onSyncGoogleSheet = onSyncGoogleSheet
        _selectedRegion = State(initialValue: initialRegion)
        let firstGrp = availableGroups.first(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && $0 != AccountGroups.allFilter }) ?? AccountGroups.defaultGroup
        let defaultTxtGrp = (initialGroupFilter == AccountGroups.allFilter) ? firstGrp : initialGroupFilter
        _selectedTxtGroup = State(initialValue: defaultTxtGrp)
        _selectedSheetGroup = State(initialValue: initialGroupFilter)
        _sheetUrl = State(initialValue: initialSheetConfig.sheetUrl)
        _defaultPass = State(initialValue: initialSheetConfig.defaultPassword)
        _onlyExisting = State(initialValue: initialSheetConfig.onlyExisting)
        _codeCol = State(initialValue: initialSheetConfig.codeCol)
        _vnCol = State(initialValue: initialSheetConfig.vnCol)
        _phCol = State(initialValue: initialSheetConfig.phCol)
        _idCol = State(initialValue: initialSheetConfig.idCol)
        _myCol = State(initialValue: initialSheetConfig.myCol)
        _thCol = State(initialValue: initialSheetConfig.thCol)
    }

    private func applyLoadedConfig(_ cfg: GoogleSheetSyncConfig) {
        sheetUrl = cfg.sheetUrl
        defaultPass = cfg.defaultPassword
        onlyExisting = cfg.onlyExisting
        codeCol = cfg.codeCol
        vnCol = cfg.vnCol
        phCol = cfg.phCol
        idCol = cfg.idCol
        myCol = cfg.myCol
        thCol = cfg.thCol
    }

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Picker("Chế độ nhập", selection: $activeTab) {
                        Text("Google Sheet (U/P)").tag(0)
                        Text("File .TXT").tag(1)
                    }
                    .pickerStyle(.segmented)
                    .disabled(isSyncingSheet)

                    if activeTab == 0 {
                        googleSheetSection
                    } else {
                        txtFileSection
                    }

                    Spacer(minLength: 20)
                }
                .padding(20)
            }
            .background(AppTheme.screenBackground.ignoresSafeArea())
            .navigationTitle("📥 Nhập TK / Sheet")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Hủy", action: onDismiss)
                        .foregroundColor(AppTheme.textSecondaryGray)
                        .disabled(isSyncingSheet)
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private var googleSheetSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                Text("Nhóm áp dụng:")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppTheme.textPrimaryDark)

                Menu {
                    Button("Tất cả các nhóm") {
                        selectedSheetGroup = AccountGroups.allFilter
                        applyLoadedConfig(loadSheetConfigForGroup(AccountGroups.allFilter))
                    }
                    ForEach(concreteGroups, id: \.self) { grp in
                        Button(grp) {
                            selectedSheetGroup = grp
                            applyLoadedConfig(loadSheetConfigForGroup(grp))
                        }
                    }
                } label: {
                    HStack {
                        Text(selectedSheetGroup == AccountGroups.allFilter ? "Tất cả các nhóm" : selectedSheetGroup)
                            .foregroundColor(AppTheme.textPrimaryDark)
                        Spacer()
                        Image(systemName: "chevron.down")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                    .padding(12)
                    .background(Color.white)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                    )
                }
                .disabled(isSyncingSheet)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Link Google Sheet (mở quyền xem công khai):")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppTheme.textPrimaryDark)

                TextField("https://docs.google.com/spreadsheets/d/...", text: $sheetUrl)
                    .font(.system(size: 13))
                    .autocapitalization(.none)
                    .disableAutocorrection(true)
                    .padding(12)
                    .background(Color.white)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                    )
                    .disabled(isSyncingSheet)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Pass mặc định (để trống = tự đọc ô D2):")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppTheme.textPrimaryDark)

                TextField("Khoa01@c", text: $defaultPass)
                    .font(.system(size: 14))
                    .autocapitalization(.none)
                    .disableAutocorrection(true)
                    .padding(12)
                    .background(Color.white)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                    )
                    .disabled(isSyncingSheet)
            }

            marketColumnsCard

            VStack(alignment: .leading, spacing: 4) {
                Toggle("Chỉ cập nhật TK đang có trong app", isOn: $onlyExisting)
                    .font(.system(size: 13, weight: .semibold))
                    .tint(AppTheme.shopeeOrange)
                    .disabled(isSyncingSheet)

                Text("Giữ nguyên 100% cookie & doanh thu, tự khớp VN/PH/ID/MY/TH theo mã TK (PH3001, MY3001, TH3001...) hoặc username.")
                    .font(.system(size: 11))
                    .foregroundColor(AppTheme.textSecondaryGray)
            }
            .padding(12)
            .background(Color.white)
            .cornerRadius(10)
            .overlay(
                RoundedRectangle(cornerRadius: 10)
                    .stroke(Color.gray.opacity(0.22), lineWidth: 1)
            )

            if !onlyExisting {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Thị trường thêm mới từ Sheet:")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(AppTheme.textPrimaryDark)

                    Menu {
                        ForEach(ShopeeRegion.allCases) { regionOption in
                            Button(regionOption.displayName) {
                                selectedRegion = regionOption
                            }
                        }
                    } label: {
                        HStack {
                            Text(selectedRegion.displayName)
                                .foregroundColor(AppTheme.textPrimaryDark)
                            Spacer()
                            Image(systemName: "chevron.down")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(AppTheme.textSecondaryGray)
                        }
                        .padding(12)
                        .background(Color.white)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                        )
                    }
                    .disabled(isSyncingSheet)
                }
            }

            if !sheetSyncStatus.isEmpty {
                Text(sheetSyncStatus)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(sheetSyncStatus.hasPrefix("Đã nạp") ? .green : AppTheme.shopeeRed)
            }

            Button(action: {
                let cfg = GoogleSheetSyncConfig(
                    sheetUrl: sheetUrl.trimmingCharacters(in: .whitespacesAndNewlines),
                    defaultPassword: defaultPass.trimmingCharacters(in: .whitespacesAndNewlines),
                    onlyExisting: onlyExisting,
                    codeCol: GoogleSheetSyncConfig.normalizeColumnInput(codeCol),
                    vnCol: GoogleSheetSyncConfig.normalizeColumnInput(vnCol),
                    phCol: GoogleSheetSyncConfig.normalizeColumnInput(phCol),
                    idCol: GoogleSheetSyncConfig.normalizeColumnInput(idCol),
                    myCol: GoogleSheetSyncConfig.normalizeColumnInput(myCol),
                    thCol: GoogleSheetSyncConfig.normalizeColumnInput(thCol)
                )
                onSyncGoogleSheet(cfg, selectedRegion, selectedSheetGroup)
            }) {
                HStack(spacing: 8) {
                    if isSyncingSheet {
                        ProgressView()
                            .progressViewStyle(CircularProgressViewStyle(tint: .white))
                            .scaleEffect(0.85)
                    }
                    Text(isSyncingSheet ? "Đang tải Google Sheet..." : "📊 Nạp User/Pass từ Sheet")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(.white)
                }
                .frame(maxWidth: .infinity)
                .frame(height: 48)
                .background(
                    sheetUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isSyncingSheet
                        ? AppTheme.shopeeOrange.opacity(0.55)
                        : AppTheme.shopeeOrange
                )
                .cornerRadius(12)
            }
            .disabled(sheetUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isSyncingSheet)
            .padding(.top, 4)
        }
    }

    private var marketColumnsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Cột User theo thị trường (trống = tự nhận):")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppTheme.textPrimaryDark)
                Text("Nhập chữ cái cột trên Sheet (VD: F, I, L, P)")
                    .font(.system(size: 11))
                    .foregroundColor(AppTheme.textSecondaryGray)
            }

            HStack(spacing: 8) {
                sheetColumnField(label: "🇻🇳 VN", placeholder: "P", text: $vnCol)
                sheetColumnField(label: "🇵🇭 PH", placeholder: "F", text: $phCol)
                sheetColumnField(label: "🇮🇩 ID", placeholder: "L", text: $idCol)
            }

            HStack(spacing: 8) {
                sheetColumnField(label: "🇲🇾 MY", placeholder: "I", text: $myCol)
                sheetColumnField(label: "🇹🇭 TH", placeholder: "TH", text: $thCol)
                sheetColumnField(label: "🏷 Mã TK", placeholder: "E", text: $codeCol)
            }
        }
        .padding(12)
        .background(Color.white)
        .cornerRadius(10)
        .overlay(
            RoundedRectangle(cornerRadius: 10)
                .stroke(Color.gray.opacity(0.22), lineWidth: 1)
        )
    }

    private func sheetColumnField(label: String, placeholder: String, text: Binding<String>) -> some View {
        VStack(spacing: 4) {
            Text(label)
                .font(.system(size: 11, weight: .semibold))
                .foregroundColor(AppTheme.textPrimaryDark)
                .lineLimit(1)
            sheetColumnInput(placeholder: placeholder, text: text)
        }
        .frame(maxWidth: .infinity)
    }

    private func sheetColumnInput(placeholder: String, text: Binding<String>) -> some View {
        let normalized = Binding<String>(
            get: { text.wrappedValue },
            set: { text.wrappedValue = GoogleSheetSyncConfig.normalizeColumnInput($0) }
        )
        return TextField(placeholder, text: normalized)
            .font(.system(size: 14, weight: .bold))
            .multilineTextAlignment(.center)
            .autocapitalization(.allCharacters)
            .disableAutocorrection(true)
            .padding(.vertical, 8)
            .padding(.horizontal, 6)
            .background(isSyncingSheet ? Color.gray.opacity(0.1) : AppTheme.screenBackground)
            .cornerRadius(8)
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(
                        text.wrappedValue.isEmpty ? Color.gray.opacity(0.32) : AppTheme.shopeeOrange,
                        lineWidth: 1
                    )
            )
            .disabled(isSyncingSheet)
    }

    private var txtFileSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                Text("Thị trường cho danh sách tài khoản trong file:")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppTheme.textPrimaryDark)

                Menu {
                    ForEach(ShopeeRegion.allCases) { regionOption in
                        Button(regionOption.displayName) {
                            selectedRegion = regionOption
                        }
                    }
                } label: {
                    HStack {
                        Text(selectedRegion.displayName)
                            .foregroundColor(AppTheme.textPrimaryDark)
                        Spacer()
                        Image(systemName: "chevron.down")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                    .padding(12)
                    .background(Color.white)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                    )
                }
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Nhóm tài khoản:")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppTheme.textPrimaryDark)

                Menu {
                    ForEach(concreteGroups, id: \.self) { grp in
                        Button(grp) {
                            selectedTxtGroup = grp
                        }
                    }
                } label: {
                    HStack {
                        Text(selectedTxtGroup)
                            .foregroundColor(AppTheme.textPrimaryDark)
                        Spacer()
                        Image(systemName: "chevron.down")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(AppTheme.textSecondaryGray)
                    }
                    .padding(12)
                    .background(Color.white)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                    )
                }
            }

            Text("Định dạng mỗi dòng TXT:\n• name|cookie\n• name|cookie|PH\n• name|cookie|PH|user|pass\n• name|cookie|PH|user|pass|Nhóm")
                .font(.system(size: 12))
                .foregroundColor(AppTheme.textSecondaryGray)

            Button(action: {
                onConfirmSelectFile(selectedRegion, selectedTxtGroup)
            }) {
                Text("📁 Chọn File .TXT")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .background(AppTheme.shopeeOrange)
                    .cornerRadius(12)
            }
            .padding(.top, 6)
        }
    }
}
