package com.example.shopeeafftracker.ui.screens

import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.data.remote.ShopeeApiService
import com.example.shopeeafftracker.ui.theme.ShopeeOrange
import com.google.gson.Gson

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopeeLoginDialog(
    region: ShopeeRegion = ShopeeRegion.VN,
    targetAccount: ShopeeAccount? = null,
    batchIndex: Int = 0,
    batchTotal: Int = 0,
    batchSuccessCount: Int = 0,
    batchSkippedCount: Int = 0,
    batchNotice: String? = null,
    onSkipBatchAccount: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onLoginSuccess: (String) -> Unit
) {
    val isBatchMode = batchTotal > 0
    val sessionKey = "${targetAccount?.id ?: 0L}_$batchIndex"

    var isLoading by remember(sessionKey) { mutableStateOf(true) }
    var hasCapturedCookies by remember(sessionKey) { mutableStateOf(false) }
    var autoFilledOnce by remember(sessionKey) { mutableStateOf(false) }
    var statusHint by remember(sessionKey) { mutableStateOf<String?>(null) }
    var webViewRef by remember(sessionKey) { mutableStateOf<WebView?>(null) }

    val loginUser = targetAccount?.loginUsername?.trim() ?: ""
    val loginPass = targetAccount?.loginPassword ?: ""
    val hasSavedCreds = loginUser.isNotEmpty() || loginPass.isNotEmpty()

    fun injectAutoFill(view: WebView?, autoSubmit: Boolean = true) {
        if (view == null || !hasSavedCreds) return
        val gson = Gson()
        val uJs = gson.toJson(loginUser)
        val pJs = gson.toJson(loginPass)
        val submitFlag = if (autoSubmit && loginUser.isNotEmpty() && loginPass.isNotEmpty()) "true" else "false"
        val js = """
            (function() {
              var u = $uJs;
              var p = $pJs;
              var shouldSubmit = $submitFlag;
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
                  var txt = (b.innerText || b.textContent || '').replace(/\s+/g, ' ').trim().toUpperCase();
                  if (allowed.indexOf(txt) !== -1) return b;
                }
                for (var j = 0; j < buttons.length; j++) {
                  var b2 = buttons[j];
                  var txt2 = (b2.innerText || b2.textContent || '').replace(/\s+/g, ' ').trim().toUpperCase();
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
        """.trimIndent()
        view.evaluateJavascript(js, null)
    }

    fun captureFullCookie(manual: Boolean, currentUrl: String? = null) {
        if (hasCapturedCookies) return
        val cm = CookieManager.getInstance()
        val mainRaw = cm.getCookie("https://${region.mainDomain}") ?: ""
        val affRaw = cm.getCookie("https://${region.affiliateDomain}") ?: ""

        val merged = LinkedHashMap<String, String>()
        merged.putAll(ShopeeApiService.parseCookieMap(mainRaw))
        merged.putAll(ShopeeApiService.parseCookieMap(affRaw))

        val hasSt = !merged["SPC_ST"].isNullOrBlank() && merged["SPC_ST"] != "-"
        val hasEc = !merged["SPC_EC"].isNullOrBlank() && merged["SPC_EC"] != "-"
        val hasU = !merged["SPC_U"].isNullOrBlank() && merged["SPC_U"] != "-" && merged["SPC_U"] != "0"

        val onAffOrMain = currentUrl != null &&
            (currentUrl.contains(region.affiliateDomain) ||
                (currentUrl.contains(region.mainDomain) && !currentUrl.contains("/buyer/login")))

        if (hasU && (hasSt || hasEc) && (onAffOrMain || manual)) {
            val fullStr = ShopeeApiService.serializeCookieMap(merged)
            hasCapturedCookies = true
            onLoginSuccess(fullStr)
        } else if (manual) {
            statusHint = "Chưa thấy phiên đăng nhập (SPC_U / SPC_ST). Hoàn tất đăng nhập trước rồi bấm lại."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when {
                                isBatchMode && targetAccount != null ->
                                    "${batchIndex + 1}/$batchTotal • ${targetAccount.name} ${region.flagEmoji}"
                                targetAccount != null ->
                                    "Get Cookie: ${targetAccount.name} ${region.flagEmoji}"
                                else ->
                                    "Đăng Nhập Shopee ${region.displayName}"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Đóng",
                                tint = Color.White
                            )
                        }
                    },
                    actions = {
                        if (hasSavedCreds) {
                            TextButton(onClick = { injectAutoFill(webViewRef) }) {
                                Text("Điền UP", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                        if (isBatchMode && onSkipBatchAccount != null) {
                            TextButton(onClick = onSkipBatchAccount) {
                                Text("Bỏ qua", color = Color(0xFFFFF3CD), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                        TextButton(onClick = { captureFullCookie(manual = true) }) {
                            Text("Lấy Cookie", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ShopeeOrange
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (hasSavedCreds || isBatchMode) {
                    val infoLine = buildString {
                        if (hasSavedCreds) append("User: $loginUser") else append("Chưa lưu UP")
                        if (isBatchMode) {
                            append(" • Xong: $batchSuccessCount • Bỏ qua: $batchSkippedCount")
                        } else {
                            append(" • Tự điền khi mở form (bấm \"Điền UP\" nếu tải chậm)")
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFFFF4E5))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = infoLine,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF9A3412),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!batchNotice.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFDCFCE7))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = batchNotice,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF166534),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    key(sessionKey) {
                        DisposableEffect(sessionKey) {
                            onDispose {
                                webViewRef?.stopLoading()
                                webViewRef?.destroy()
                                webViewRef = null
                            }
                        }

                        AndroidView(
                            factory = { context ->
                                WebView(context).apply {
                                    webViewRef = this
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        databaseEnabled = true
                                        allowFileAccess = true
                                        allowContentAccess = true
                                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                        userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
                                    }

                                    val cm = CookieManager.getInstance()
                                    cm.setAcceptCookie(true)
                                    cm.setAcceptThirdPartyCookies(this, true)

                                    // Clear old cookies from other accounts, then restore ONLY this account's SPC_F / SC_DFP anchors
                                    val anchors = ShopeeApiService.extractAnchorCookies(targetAccount?.cookieOrToken ?: "")
                                    val targetUrl = "https://${region.mainDomain}/buyer/login?next=https%3A%2F%2F${region.affiliateDomain}%2F"

                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            super.onPageStarted(view, url, favicon)
                                            isLoading = true
                                            captureFullCookie(manual = false, currentUrl = url)
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            isLoading = false
                                            if (url != null && url.contains("/login", ignoreCase = true) && hasSavedCreds && !autoFilledOnce) {
                                                autoFilledOnce = true
                                                view?.postDelayed({ injectAutoFill(view) }, 500L)
                                            }
                                            captureFullCookie(manual = false, currentUrl = url)
                                        }

                                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                            val u = request?.url?.toString() ?: return false
                                            if (!u.startsWith("http://") && !u.startsWith("https://")) {
                                                return true
                                            }
                                            captureFullCookie(manual = false, currentUrl = u)
                                            return false
                                        }
                                    }

                                    cm.removeAllCookies {
                                        for ((k, v) in anchors) {
                                            val rawCookie = "$k=$v; Domain=.${region.mainDomain}; Path=/; Secure"
                                            cm.setCookie("https://${region.mainDomain}", rawCookie)
                                            cm.setCookie("https://${region.affiliateDomain}", rawCookie)
                                        }
                                        cm.flush()
                                        post { loadUrl(targetUrl) }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = ShopeeOrange
                        )
                    }

                    if (statusHint != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(16.dp)
                                .background(Color.Black.copy(alpha = 0.8f))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(statusHint!!, color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
