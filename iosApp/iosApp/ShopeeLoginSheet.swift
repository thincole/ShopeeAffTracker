import SwiftUI
import WebKit

struct ShopeeLoginSheet: View {
    let region: ShopeeRegion
    let targetAccount: ShopeeAccount?
    let batchIndex: Int
    let batchTotal: Int
    let batchSuccessCount: Int
    let batchSkippedCount: Int
    let batchNotice: String?
    let onSkipBatchAccount: (() -> Void)?
    let onDismiss: () -> Void
    let onLoginSuccess: (String) -> Void

    @State private var isLoading: Bool = true
    @State private var manualCaptureTrigger: Int = 0
    @State private var manualFillTrigger: Int = 0
    @State private var statusHint: String? = nil

    private var isBatchMode: Bool { batchTotal > 0 }

    private var sessionKey: String {
        "\(targetAccount?.id ?? 0)_\(batchIndex)"
    }

    private var loginUser: String {
        targetAccount?.loginUsername.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    private var loginPass: String {
        targetAccount?.loginPassword ?? ""
    }

    private var hasSavedCreds: Bool {
        !loginUser.isEmpty || !loginPass.isEmpty
    }

    private var navTitleText: String {
        if isBatchMode, let acc = targetAccount {
            return "\(batchIndex + 1)/\(batchTotal) • \(acc.name)"
        }
        if let acc = targetAccount {
            return "Get Cookie: \(acc.name)"
        }
        return "Shopee \(region.displayName)"
    }

    private var infoBannerText: String {
        var text = hasSavedCreds ? "User: \(loginUser)" : "Chưa lưu UP"
        if isBatchMode {
            text += " • Xong: \(batchSuccessCount) • Bỏ qua: \(batchSkippedCount)"
        } else {
            text += " • Tự điền form (bấm \"Điền UP\" nếu tải chậm)"
        }
        return text
    }

    init(
        region: ShopeeRegion,
        targetAccount: ShopeeAccount? = nil,
        batchIndex: Int = 0,
        batchTotal: Int = 0,
        batchSuccessCount: Int = 0,
        batchSkippedCount: Int = 0,
        batchNotice: String? = nil,
        onSkipBatchAccount: (() -> Void)? = nil,
        onDismiss: @escaping () -> Void,
        onLoginSuccess: @escaping (String) -> Void
    ) {
        self.region = region
        self.targetAccount = targetAccount
        self.batchIndex = batchIndex
        self.batchTotal = batchTotal
        self.batchSuccessCount = batchSuccessCount
        self.batchSkippedCount = batchSkippedCount
        self.batchNotice = batchNotice
        self.onSkipBatchAccount = onSkipBatchAccount
        self.onDismiss = onDismiss
        self.onLoginSuccess = onLoginSuccess
    }

    var body: some View {
        NavigationView {
            VStack(spacing: 0) {
                if hasSavedCreds || isBatchMode {
                    Text(infoBannerText)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(Color(red: 0.60, green: 0.20, blue: 0.07))
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Color(red: 1.0, green: 0.96, blue: 0.90))
                }

                if let notice = batchNotice, !notice.isEmpty {
                    Text(notice)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(Color(red: 0.09, green: 0.40, blue: 0.20))
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 5)
                        .background(Color(red: 0.86, green: 0.99, blue: 0.91))
                }

                ZStack {
                    ShopeeWebView(
                        region: region,
                        targetAccount: targetAccount,
                        manualCaptureTrigger: manualCaptureTrigger,
                        manualFillTrigger: manualFillTrigger,
                        onLoadingChanged: { loading in
                            isLoading = loading
                        },
                        onStatusHint: { hint in
                            statusHint = hint
                        },
                        onLoginSuccess: { cookie in
                            isLoading = true
                            statusHint = nil
                            manualCaptureTrigger = 0
                            manualFillTrigger = 0
                            onLoginSuccess(cookie)
                        }
                    )
                    .id(sessionKey)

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
            }
            .navigationTitle(navTitleText)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(action: onDismiss) {
                        Image(systemName: "xmark")
                            .foregroundColor(AppTheme.shopeeOrange)
                    }
                }
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    if hasSavedCreds {
                        Button("Điền UP") {
                            manualFillTrigger += 1
                        }
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(.blue)
                    }
                    if isBatchMode, let skipAction = onSkipBatchAccount {
                        Button("Bỏ qua") {
                            isLoading = true
                            statusHint = nil
                            manualCaptureTrigger = 0
                            manualFillTrigger = 0
                            skipAction()
                        }
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(.gray)
                    }
                    Button(isBatchMode ? "Lấy" : "Lấy Cookie") {
                        statusHint = nil
                        manualCaptureTrigger += 1
                    }
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppTheme.shopeeOrange)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

private struct ShopeeWebView: UIViewRepresentable {
    let region: ShopeeRegion
    let targetAccount: ShopeeAccount?
    let manualCaptureTrigger: Int
    let manualFillTrigger: Int
    let onLoadingChanged: (Bool) -> Void
    let onStatusHint: (String?) -> Void
    let onLoginSuccess: (String) -> Void

    func makeCoordinator() -> Coordinator {
        let coord = Coordinator(
            region: region,
            targetAccount: targetAccount,
            onLoadingChanged: onLoadingChanged,
            onStatusHint: onStatusHint,
            onLoginSuccess: onLoginSuccess
        )
        coord.lastManualTrigger = manualCaptureTrigger
        coord.lastFillTrigger = manualFillTrigger
        return coord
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
        let anchors = ShopeeApiService.extractAnchorCookies(targetAccount?.cookieOrToken ?? "")

        if anchors.isEmpty {
            if let url = URL(string: urlStr) {
                webView.load(URLRequest(url: url))
            }
        } else {
            let group = DispatchGroup()
            for (k, v) in anchors {
                let props: [HTTPCookiePropertyKey: Any] = [
                    .name: k,
                    .value: v,
                    .domain: ".\(region.mainDomain)",
                    .path: "/",
                    .secure: "TRUE",
                    .expires: Date().addingTimeInterval(60 * 60 * 24 * 365)
                ]
                if let cookie = HTTPCookie(properties: props) {
                    group.enter()
                    config.websiteDataStore.httpCookieStore.setCookie(cookie) {
                        group.leave()
                    }
                }
            }
            group.notify(queue: .main) {
                if let url = URL(string: urlStr) {
                    webView.load(URLRequest(url: url))
                }
            }
        }
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        if context.coordinator.lastManualTrigger != manualCaptureTrigger {
            context.coordinator.lastManualTrigger = manualCaptureTrigger
            context.coordinator.checkCookies(manual: true)
        }
        if context.coordinator.lastFillTrigger != manualFillTrigger {
            context.coordinator.lastFillTrigger = manualFillTrigger
            context.coordinator.injectAutoFill()
        }
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        coordinator.stopPolling()
        uiView.navigationDelegate = nil
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        let region: ShopeeRegion
        let targetAccount: ShopeeAccount?
        let onLoadingChanged: (Bool) -> Void
        let onStatusHint: (String?) -> Void
        let onLoginSuccess: (String) -> Void

        weak var webView: WKWebView?
        var lastManualTrigger: Int = 0
        var lastFillTrigger: Int = 0
        private var hasCapturedCookies: Bool = false
        private var autoFilledOnce: Bool = false
        private var pollTimer: Timer?

        init(
            region: ShopeeRegion,
            targetAccount: ShopeeAccount?,
            onLoadingChanged: @escaping (Bool) -> Void,
            onStatusHint: @escaping (String?) -> Void,
            onLoginSuccess: @escaping (String) -> Void
        ) {
            self.region = region
            self.targetAccount = targetAccount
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

        private func jsEncodedString(_ raw: String) -> String {
            if let data = try? JSONSerialization.data(withJSONObject: [raw]),
               let arr = String(data: data, encoding: .utf8),
               arr.count >= 2 {
                return String(arr.dropFirst().dropLast())
            }
            return "\"\""
        }

        func injectAutoFill(autoSubmit: Bool = true) {
            guard let webView = webView, let acc = targetAccount else { return }
            let u = acc.loginUsername.trimmingCharacters(in: .whitespacesAndNewlines)
            let p = acc.loginPassword
            guard !u.isEmpty || !p.isEmpty else { return }

            let uJs = jsEncodedString(u)
            let pJs = jsEncodedString(p)
            let submitFlag = (autoSubmit && !u.isEmpty && !p.isEmpty) ? "true" : "false"
            let script = """
            (function() {
              var u = \(uJs);
              var p = \(pJs);
              var shouldSubmit = \(submitFlag);
              var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
              function fill(el, val) {
                if (!el || !val) return false;
                el.focus();
                setter.call(el, val);
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
                return true;
              }
              function findLoginButton(pEl) {
                var scope = (pEl && pEl.closest && pEl.closest('form')) || document;
                var buttons = Array.prototype.slice.call(scope.querySelectorAll('button'));
                if (buttons.length === 0 && scope !== document) {
                  buttons = Array.prototype.slice.call(document.querySelectorAll('button'));
                }
                var allowed = ['LOG IN', 'LOGIN', 'ĐĂNG NHẬP', 'DANG NHAP', 'MASUK', 'LOG MASUK', 'เข้าสู่ระบบ'];
                for (var i = 0; i < buttons.length; i++) {
                  var b = buttons[i];
                  var txt = (b.innerText || b.textContent || '').replace(/\\s+/g, ' ').trim().toUpperCase();
                  if (allowed.indexOf(txt) !== -1) return b;
                }
                for (var j = 0; j < buttons.length; j++) {
                  var b2 = buttons[j];
                  var txt2 = (b2.innerText || b2.textContent || '').replace(/\\s+/g, ' ').trim().toUpperCase();
                  if (b2.type === 'submit' && txt2.indexOf('QR') === -1 && txt2.indexOf('FORGOT') === -1) return b2;
                }
                return null;
              }
              function tryClickSubmit(pEl, attempt) {
                if (!shouldSubmit || window.__shopeeAutoSubmitted) return;
                var btn = findLoginButton(pEl);
                var isDisabled = !btn || btn.disabled || btn.getAttribute('aria-disabled') === 'true' ||
                  (btn.className && String(btn.className).toLowerCase().indexOf('disabled') !== -1);
                if (btn && !isDisabled) {
                  window.__shopeeAutoSubmitted = true;
                  btn.click();
                  return;
                }
                if (attempt < 8) {
                  setTimeout(function() { tryClickSubmit(pEl, attempt + 1); }, 250);
                }
              }
              function run() {
                var uEl = document.querySelector('input[name="loginKey"]') ||
                          document.querySelector('input[autocomplete="username"]') ||
                          document.querySelector('input[type="text"]');
                var pEl = document.querySelector('input[name="password"]') ||
                          document.querySelector('input[type="password"]');
                var ok1 = u ? fill(uEl, u) : true;
                var ok2 = p ? fill(pEl, p) : true;
                if (ok1 && ok2 && uEl && pEl) {
                  if (pEl.blur) pEl.blur();
                  if (shouldSubmit && !window.__shopeeAutoSubmitted) {
                    setTimeout(function() { tryClickSubmit(pEl, 0); }, 350);
                  }
                  return true;
                }
                return false;
              }
              if (!run()) {
                setTimeout(function() { if (!run()) { setTimeout(run, 1100); } }, 600);
              }
            })();
            """
            DispatchQueue.main.async {
                webView.evaluateJavaScript(script, completionHandler: nil)
            }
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
            let currentUrl = webView.url?.absoluteString.lowercased() ?? ""
            if currentUrl.contains("/login") && !autoFilledOnce {
                autoFilledOnce = true
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in
                    self?.injectAutoFill()
                }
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
            if let scheme = navigationAction.request.url?.scheme?.lowercased(),
               scheme != "http" && scheme != "https" {
                decisionHandler(.cancel)
                return
            }
            checkCookies(manual: false)
            decisionHandler(.allow)
        }

        func checkCookies(manual: Bool) {
            guard !hasCapturedCookies, let webView = webView else { return }
            let currentHost = webView.url?.host?.lowercased() ?? ""
            let currentPath = webView.url?.path.lowercased() ?? ""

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

                let spcU = valueByName["SPC_U"] ?? ""
                let spcSt = valueByName["SPC_ST"] ?? ""
                let spcEc = valueByName["SPC_EC"] ?? ""
                let hasSpcU = !spcU.isEmpty && spcU != "-" && spcU != "0"
                let hasAuth = (!spcSt.isEmpty && spcSt != "-") || (!spcEc.isEmpty && spcEc != "-")
                let onShopeeHost = currentHost.contains(affDomain) ||
                    (currentHost.contains(mainDomain) && !currentPath.contains("/login"))

                if hasSpcU && hasAuth && (onShopeeHost || manual) {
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
