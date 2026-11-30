import SwiftUI
import UIKit

struct ActivationView: View {
    let onActivationSuccess: () -> Void

    @State private var phoneInput: String = ""
    @State private var isLoading: Bool = false
    @State private var errorMessage: String? = nil
    @State private var showNotAuthorizedAlert: Bool = false
    @State private var copiedNotice: String? = nil

    var body: some View {
        ZStack {
            AppTheme.screenBackground.ignoresSafeArea()

            VStack(spacing: 16) {
                Text("🔐 Kích Hoạt Bản Quyền")
                    .font(.system(size: 21, weight: .bold))
                    .foregroundColor(AppTheme.shopeeOrange)
                    .multilineTextAlignment(.center)

                Text("Nhập Số Điện Thoại đã đăng ký để kích hoạt lần đầu (chỉ cần kích hoạt 1 lần duy nhất).")
                    .font(.system(size: 13))
                    .foregroundColor(AppTheme.textSecondaryGray)
                    .multilineTextAlignment(.center)

                TextField("Số điện thoại kích hoạt", text: $phoneInput)
                    .keyboardType(.phonePad)
                    .textContentType(.telephoneNumber)
                    .padding(14)
                    .background(Color.white)
                    .overlay(
                        RoundedRectangle(cornerRadius: 12)
                            .stroke(Color.gray.opacity(0.35), lineWidth: 1)
                    )
                    .onChange(of: phoneInput) { _ in
                        errorMessage = nil
                    }

                if let errorMessage = errorMessage {
                    Text(errorMessage)
                        .font(.system(size: 12))
                        .foregroundColor(AppTheme.shopeeRed)
                        .multilineTextAlignment(.center)
                }

                if let copiedNotice = copiedNotice {
                    Text(copiedNotice)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(AppTheme.successGreen)
                        .multilineTextAlignment(.center)
                }

                Button(action: submitActivation) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 12)
                            .fill(AppTheme.shopeeOrange)
                            .frame(height: 48)

                        if isLoading {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: .white))
                        } else {
                            Text("KÍCH HOẠT BẢN QUYỀN")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.white)
                        }
                    }
                }
                .disabled(isLoading)
                .padding(.top, 4)
            }
            .padding(22)
            .background(Color.white)
            .cornerRadius(20)
            .shadow(color: Color.black.opacity(0.08), radius: 12, x: 0, y: 4)
            .padding(.horizontal, 24)
        }
        .alert("⚠️ Chưa Được Cấp Quyền", isPresented: $showNotAuthorizedAlert) {
            Button("Sao Chép SĐT Zalo Admin") {
                UIPasteboard.general.string = ActivationManager.adminZalo
                copiedNotice = "Đã sao chép SĐT Admin: \(ActivationManager.adminZalo)"
            }
            Button("Đóng", role: .cancel) {}
        } message: {
            Text("Số điện thoại '\(phoneInput.trimmingCharacters(in: .whitespacesAndNewlines))' chưa được cấp quyền sử dụng phần mềm.\n\nVui lòng liên hệ Admin để kích hoạt:\nZalo: \(ActivationManager.adminZalo)")
        }
    }

    private func submitActivation() {
        let trimmed = phoneInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            errorMessage = "Vui lòng nhập số điện thoại"
            return
        }

        isLoading = true
        errorMessage = nil
        copiedNotice = nil

        Task {
            do {
                let authorized = try await ActivationManager.verifyPhoneNumberInSheet(rawPhone: trimmed)
                await MainActor.run {
                    isLoading = false
                    if authorized {
                        ActivationManager.saveActivationSuccess(phone: trimmed)
                        onActivationSuccess()
                    } else {
                        showNotAuthorizedAlert = true
                    }
                }
            } catch {
                await MainActor.run {
                    isLoading = false
                    errorMessage = "Lỗi kiểm tra: \(error.localizedDescription)"
                }
            }
        }
    }
}
