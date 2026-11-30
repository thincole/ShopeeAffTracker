import SwiftUI
import WebKit

struct ShopeeLoginSheet: View {
    let region: ShopeeRegion
    let onDismiss: () -> Void
    let onLoginSuccess: (String) -> Void

    @State private var isLoading: Bool = true
    @State private var manualCaptureTrigger: Int = 0
    @State private var statusHint: String? = nil

    var body: some View {
        NavigationView {
            ZStack {
                ShopeeWebView(
                    region: region,
                    manualCaptureTrigger: manualCaptureTrigger,
                    onLoadingChanged: { loading in
                        isLoading = loading
                    },
                    onStatusHint: { hint in
                        statusHint = hint
                    },
                    onLoginSuccess: onLoginSuccess
                )

                if isLoading {
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: AppTheme.shopeeOrange))
                        .scaleEffect(1.3)
                        .padding(16)
                        .background(Color.white.opacity(0.85))
                        .cornerRadius(12)
                }

                if let hint = statusHint {
                    VStack {
                        Spacer()
                        Text(hint)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundColor(.white)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 9)
                            .background(Color.black.opacity(0.78))
                            .cornerRadius(10)
                            .padding(.bottom, 20)
                    }
                }
            }
            .navigationTitle("Shopee \(region.displayName)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(action: onDismiss) {
                        Image(systemName: "xmark")
                            .foregroundColor(AppTheme.shopeeOrange)
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Lấy Cookie") {
                        statusHint = nil
                        manualCaptureTrigger += 1
                    }
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(AppTheme.shopeeOrange)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

private struct ShopeeWebView: UIViewRepresentable {
    let region: ShopeeRegion
    let manualCaptureTrigger: Int
    let onLoadingChanged: (Bool) -> Void
    let onStatusHint: (String?) -> Void
    let onLoginSuccess: (String) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(
            region: region,
            onLoadingChanged: onLoadingChanged,
            onStatusHint: onStatusHint,
            onLoginSuccess: onLoginSuccess
        )
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.defaultWebpagePreferences.allowsContentJavaScript = true

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.customUserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

        context.coordinator.attach(webView: webView)

        let urlStr = "https://\(region.mainDomain)/buyer/login?next=https%3A%2F%2F\(region.affiliateDomain)%2F"
        if let url = URL(string: urlStr) {
            webView.load(URLRequest(url: url))
        }
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        if context.coordinator.lastManualTrigger != manualCaptureTrigger {
            context.coordinator.lastManualTrigger = manualCaptureTrigger
            context.coordinator.checkCookies(manual: true)
        }
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        coordinator.stopPolling()
        uiView.navigationDelegate = nil
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        let region: ShopeeRegion
        let onLoadingChanged: (Bool) -> Void
        let onStatusHint: (String?) -> Void
        let onLoginSuccess: (String) -> Void

        weak var webView: WKWebView?
        var lastManualTrigger: Int = 0
        private var hasCapturedCookies: Bool = false
        private var pollTimer: Timer?

        init(
            region: ShopeeRegion,
            onLoadingChanged: @escaping (Bool) -> Void,
            onStatusHint: @escaping (String?) -> Void,
            onLoginSuccess: @escaping (String) -> Void
        ) {
            self.region = region
            self.onLoadingChanged = onLoadingChanged
            self.onStatusHint = onStatusHint
            self.onLoginSuccess = onLoginSuccess
        }

        deinit {
            stopPolling()
        }

        func attach(webView: WKWebView) {
            self.webView = webView
            stopPolling()
            pollTimer = Timer.scheduledTimer(withTimeInterval: 1.5, repeats: true) { [weak self] _ in
                self?.checkCookies(manual: false)
            }
        }

        func stopPolling() {
            pollTimer?.invalidate()
            pollTimer = nil
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            DispatchQueue.main.async {
                self.onLoadingChanged(true)
            }
            checkCookies(manual: false)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            DispatchQueue.main.async {
                self.onLoadingChanged(false)
            }
            checkCookies(manual: false)
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            DispatchQueue.main.async {
                self.onLoadingChanged(false)
            }
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            DispatchQueue.main.async {
                self.onLoadingChanged(false)
            }
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction,
            decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
        ) {
            checkCookies(manual: false)
            decisionHandler(.allow)
        }

        func checkCookies(manual: Bool) {
            guard !hasCapturedCookies, let webView = webView else { return }
            let currentHost = webView.url?.host?.lowercased() ?? ""

            webView.configuration.websiteDataStore.httpCookieStore.getAllCookies { [weak self] cookies in
                guard let self = self, !self.hasCapturedCookies else { return }

                let mainDomain = self.region.mainDomain.lowercased()
                let affDomain = self.region.affiliateDomain.lowercased()

                let relevantCookies = cookies.filter { cookie in
                    let domain = cookie.domain.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "."))
                    return domain == mainDomain || domain == affDomain || domain.hasSuffix(".\(mainDomain)")
                }

                var orderedNames: [String] = []
                var valueByName: [String: String] = [:]

                for cookie in relevantCookies {
                    let isAff = cookie.domain.lowercased().contains(affDomain)
                    if valueByName[cookie.name] == nil {
                        orderedNames.append(cookie.name)
                        valueByName[cookie.name] = cookie.value
                    } else if isAff {
                        valueByName[cookie.name] = cookie.value
                    }
                }

                let hasSpcU = !(valueByName["SPC_U"] ?? "").isEmpty
                let hasSpcSt = !(valueByName["SPC_ST"] ?? "").isEmpty
                let onShopeeHost = currentHost.contains(affDomain) || currentHost.contains(mainDomain)

                if hasSpcU && hasSpcSt && (onShopeeHost || manual) {
                    let cookieStr = orderedNames.compactMap { name -> String? in
                        guard let value = valueByName[name] else { return nil }
                        return "\(name)=\(value)"
                    }.joined(separator: "; ")

                    self.hasCapturedCookies = true
                    DispatchQueue.main.async {
                        self.stopPolling()
                        self.onLoginSuccess(cookieStr)
                    }
                } else if manual {
                    DispatchQueue.main.async {
                        self.onStatusHint("Chưa thấy phiên đăng nhập Shopee (SPC_U/SPC_ST). Hãy hoàn tất đăng nhập.")
                    }
                }
            }
        }
    }
}
