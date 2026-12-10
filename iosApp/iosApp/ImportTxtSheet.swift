import SwiftUI

struct ImportTxtSheet: View {
    let initialRegion: ShopeeRegion
    let onDismiss: () -> Void
    let onConfirmSelectFile: (ShopeeRegion) -> Void

    @State private var selectedRegion: ShopeeRegion

    init(
        initialRegion: ShopeeRegion,
        onDismiss: @escaping () -> Void,
        onConfirmSelectFile: @escaping (ShopeeRegion) -> Void
    ) {
        self.initialRegion = initialRegion
        self.onDismiss = onDismiss
        self.onConfirmSelectFile = onConfirmSelectFile
        _selectedRegion = State(initialValue: initialRegion)
    }

    var body: some View {
        NavigationView {
            VStack(alignment: .leading, spacing: 16) {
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

                Text("Định dạng mỗi dòng TXT:\n• name|cookie\n• name|cookie|PH\n• name|cookie|PH|user|pass\n• name||PH|user|pass (để Get Cookie)")
                    .font(.system(size: 12))
                    .foregroundColor(AppTheme.textSecondaryGray)

                Button(action: {
                    onConfirmSelectFile(selectedRegion)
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

                Spacer()
            }
            .padding(20)
            .background(AppTheme.screenBackground.ignoresSafeArea())
            .navigationTitle("📥 Nhập File .TXT")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Hủy", action: onDismiss)
                        .foregroundColor(AppTheme.textSecondaryGray)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}
