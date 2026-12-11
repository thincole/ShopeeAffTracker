import SwiftUI

struct AddAccountSheet: View {
    let existingAccount: ShopeeAccount?
    let currentReportDate: String
    let existingDetail: AccountCommissionDetail?
    let defaultRegion: ShopeeRegion
    let availableGroups: [String]
    let defaultGroup: String
    let onDismiss: () -> Void
    let onOpenShopeeLogin: (ShopeeRegion) -> Void
    let onImportTxtFile: () -> Void
    let onSaveAccount: (ShopeeAccount, Int64?, Int?, Int?) -> Void

    @State private var accountName: String
    @State private var cookieOrToken: String
    @State private var loginUsername: String
    @State private var loginPassword: String
    @State private var showPassword: Bool = false
    @State private var selectedRegion: ShopeeRegion
    @State private var selectedGroup: String
    @State private var manualCommissionStr: String
    @State private var manualClicksStr: String
    @State private var manualOrdersStr: String

    init(
        existingAccount: ShopeeAccount?,
        currentReportDate: String,
        existingDetail: AccountCommissionDetail?,
        defaultRegion: ShopeeRegion,
        availableGroups: [String] = [AccountGroups.defaultGroup],
        defaultGroup: String = AccountGroups.defaultGroup,
        onDismiss: @escaping () -> Void,
        onOpenShopeeLogin: @escaping (ShopeeRegion) -> Void,
        onImportTxtFile: @escaping () -> Void,
        onSaveAccount: @escaping (ShopeeAccount, Int64?, Int?, Int?) -> Void
    ) {
        self.existingAccount = existingAccount
        self.currentReportDate = currentReportDate
        self.existingDetail = existingDetail
        self.defaultRegion = defaultRegion
        var mergedGroups: [String] = []
        for g in availableGroups + [existingAccount?.groupName ?? "", defaultGroup] {
            let trimmed = g.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && trimmed != AccountGroups.allFilter && !mergedGroups.contains(trimmed) {
                mergedGroups.append(trimmed)
            }
        }
        if mergedGroups.isEmpty { mergedGroups = [AccountGroups.defaultGroup] }
        self.availableGroups = mergedGroups
        self.defaultGroup = defaultGroup
        self.onDismiss = onDismiss
        self.onOpenShopeeLogin = onOpenShopeeLogin
        self.onImportTxtFile = onImportTxtFile
        self.onSaveAccount = onSaveAccount

        _accountName = State(initialValue: existingAccount?.name ?? "")
        _cookieOrToken = State(initialValue: existingAccount?.cookieOrToken ?? "")
        _loginUsername = State(initialValue: existingAccount?.loginUsername ?? "")
        _loginPassword = State(initialValue: existingAccount?.loginPassword ?? "")
        _selectedRegion = State(initialValue: existingAccount?.region ?? defaultRegion)
        let initGrp = (existingAccount?.groupName ?? defaultGroup).trimmingCharacters(in: .whitespacesAndNewlines)
        _selectedGroup = State(initialValue: initGrp.isEmpty ? AccountGroups.defaultGroup : initGrp)
        _manualCommissionStr = State(initialValue: existingDetail != nil ? "\(existingDetail!.totalCommission)" : "")
        _manualClicksStr = State(initialValue: existingDetail != nil ? "\(existingDetail!.clickCount)" : "")
        _manualOrdersStr = State(initialValue: existingDetail != nil ? "\(existingDetail!.orderCount)" : "")
    }

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Thị trường / Quốc gia:")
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
                            ForEach(availableGroups, id: \.self) { grp in
                                Button(grp) {
                                    selectedGroup = grp
                                }
                            }
                        } label: {
                            HStack {
                                Text(selectedGroup)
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

                    if existingAccount == nil {
                        Button(action: {
                            onOpenShopeeLogin(selectedRegion)
                        }) {
                            Text("🔑 Đăng Nhập Shopee \(selectedRegion.flagEmoji) (WebView)")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 44)
                                .background(AppTheme.shopeeOrange)
                                .cornerRadius(12)
                        }

                        Button(action: onImportTxtFile) {
                            Text("📄 Nhập File .TXT (name|cookie|PH|user|pass)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(AppTheme.shopeeOrange)
                                .frame(maxWidth: .infinity)
                                .frame(height: 44)
                                .background(Color.white)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12)
                                        .stroke(AppTheme.shopeeOrange, lineWidth: 1)
                                )
                        }

                        Divider()
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Tên tài khoản (VD: PH3001)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(AppTheme.textSecondaryGray)

                        TextField("Nhập tên tài khoản", text: $accountName)
                            .autocapitalization(.none)
                            .disableAutocorrection(true)
                            .padding(12)
                            .background(Color.white)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                            )
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Cookie Shopee (SPC_EC=...)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(AppTheme.textSecondaryGray)

                        ZStack(alignment: .topLeading) {
                            TextEditor(text: $cookieOrToken)
                                .autocapitalization(.none)
                                .disableAutocorrection(true)
                                .font(.system(size: 13))
                                .frame(height: 86)
                                .padding(6)
                                .background(Color.white)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10)
                                        .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                                )

                            if cookieOrToken.isEmpty {
                                Text("Dán Cookie hoặc để trống rồi bấm Get Cookie...")
                                    .font(.system(size: 13))
                                    .foregroundColor(Color.gray.opacity(0.6))
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 14)
                                    .allowsHitTesting(false)
                            }
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("User đăng nhập (dự phòng khi Die Cookie)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(AppTheme.textSecondaryGray)

                        TextField("SĐT / Email / Username", text: $loginUsername)
                            .autocapitalization(.none)
                            .disableAutocorrection(true)
                            .padding(12)
                            .background(Color.white)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                            )
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Mật khẩu (dự phòng khi Die Cookie)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(AppTheme.textSecondaryGray)

                        HStack {
                            if showPassword {
                                TextField("Mật khẩu Shopee", text: $loginPassword)
                                    .autocapitalization(.none)
                                    .disableAutocorrection(true)
                            } else {
                                SecureField("Mật khẩu Shopee", text: $loginPassword)
                                    .autocapitalization(.none)
                                    .disableAutocorrection(true)
                            }
                            Button(action: { showPassword.toggle() }) {
                                Image(systemName: showPassword ? "eye" : "eye.slash")
                                    .foregroundColor(AppTheme.textSecondaryGray)
                            }
                        }
                        .padding(12)
                        .background(Color.white)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                        )
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        Text("Chỉ Số Nhập Thủ Công Kỳ \(currentReportDate):")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(AppTheme.textPrimaryDark)

                        HStack(spacing: 8) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("Hoa hồng")
                                    .font(.system(size: 11))
                                    .foregroundColor(AppTheme.textSecondaryGray)
                                TextField("0", text: $manualCommissionStr)
                                    .keyboardType(.numberPad)
                                    .padding(10)
                                    .background(Color.white)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 8)
                                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                                    )
                            }

                            VStack(alignment: .leading, spacing: 4) {
                                Text("Clicks")
                                    .font(.system(size: 11))
                                    .foregroundColor(AppTheme.textSecondaryGray)
                                TextField("0", text: $manualClicksStr)
                                    .keyboardType(.numberPad)
                                    .padding(10)
                                    .background(Color.white)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 8)
                                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                                    )
                            }
                            .frame(width: 82)

                            VStack(alignment: .leading, spacing: 4) {
                                Text("Đơn")
                                    .font(.system(size: 11))
                                    .foregroundColor(AppTheme.textSecondaryGray)
                                TextField("0", text: $manualOrdersStr)
                                    .keyboardType(.numberPad)
                                    .padding(10)
                                    .background(Color.white)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 8)
                                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                                    )
                            }
                            .frame(width: 82)
                        }
                    }
                }
                .padding(18)
            }
            .background(AppTheme.screenBackground.ignoresSafeArea())
            .navigationTitle(existingAccount == nil ? "Thêm Tài Khoản Shopee" : "Cập Nhật Tài Khoản")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Hủy", action: onDismiss)
                        .foregroundColor(AppTheme.textSecondaryGray)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Lưu", action: handleSave)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(AppTheme.shopeeOrange)
                        .disabled(accountName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func handleSave() {
        let trimmedName = accountName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty else { return }

        let commVal = Int64(manualCommissionStr.trimmingCharacters(in: .whitespacesAndNewlines))
        let clicksVal = Int(manualClicksStr.trimmingCharacters(in: .whitespacesAndNewlines))
        let ordersVal = Int(manualOrdersStr.trimmingCharacters(in: .whitespacesAndNewlines))

        var accountToSave = existingAccount ?? ShopeeAccount(name: trimmedName, cookieOrToken: cookieOrToken)
        accountToSave.name = trimmedName
        accountToSave.cookieOrToken = cookieOrToken.trimmingCharacters(in: .whitespacesAndNewlines)
        accountToSave.region = selectedRegion
        let trimmedGrp = selectedGroup.trimmingCharacters(in: .whitespacesAndNewlines)
        accountToSave.groupName = trimmedGrp.isEmpty ? AccountGroups.defaultGroup : trimmedGrp
        accountToSave.loginUsername = loginUsername.trimmingCharacters(in: .whitespacesAndNewlines)
        accountToSave.loginPassword = loginPassword

        onSaveAccount(accountToSave, commVal, clicksVal, ordersVal)
    }
}
