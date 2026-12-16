package co.fallsoft.vipi.immersion

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import co.fallsoft.vipi.BuildConfig
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

internal sealed interface BrowserBridgeInbound {
    data class Ready(
        val mode: BrowserLiveDomMode,
        val discoveredNodes: Int,
        val cspStyleBlocked: Boolean,
        val styleInjectionMethod: String,
    ) : BrowserBridgeInbound

    data class TranslateBatch(
        val batchId: String,
        val mode: BrowserLiveDomMode,
        val sourceLanguage: String,
        val targetLanguage: String,
        val segments: List<BrowserSegment>,
    ) : BrowserBridgeInbound

    data class SpeechText(
        val requestId: String,
        val text: String,
        val segmentCount: Int,
    ) : BrowserBridgeInbound

    data class ReaderArticleResult(
        val requestId: String,
        val article: ReaderArticle,
    ) : BrowserBridgeInbound

    data class RevealChanged(val revealed: Boolean, val source: String) : BrowserBridgeInbound
}

/**
 * Coordinates the Android [WebView] <-> DOM immersion script lifecycle using a per-navigation
 * capability token and native [WebMessagePort] channel (minSdk >= 29). Live DOM configuration is
 * strictly constrained to [BrowserLiveDomMode] (`off` or `shallow`).
 */
internal class ImmersionBrowserBridge(
    private val domScriptSource: String,
    private val onInbound: (BrowserBridgeInbound) -> Unit,
) {
    private var nativePort: WebMessagePort? = null
    private var pendingJsPort: WebMessagePort? = null
    private var activeOrigin: String? = null
    private var sessionToken: String = ""

    fun attachToPage(
        webView: WebView,
        pageUrl: String,
        liveDomMode: BrowserLiveDomMode,
        sourceLanguage: String,
        targetLanguage: String,
        palette: BrowserPaletteColors,
        debugLoopbackPort: Int? = null,
    ) {
        check(debugLoopbackPort == null || BuildConfig.DEBUG)
        detach()
        val origin = allowedOriginFor(pageUrl, debugLoopbackPort) ?: return
        val token = "vipi-port-" + UUID.randomUUID().toString()
        sessionToken = token
        activeOrigin = origin

        val channel = webView.createWebMessageChannel()
        val hostPort = channel[0]
        val jsPort = channel[1]
        nativePort = hostPort
        pendingJsPort = jsPort

        hostPort.setWebMessageCallback(
            object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) {
                    val raw = message.data ?: return
                    parseInbound(raw)?.let(onInbound)
                }
            },
            Handler(Looper.getMainLooper()),
        )

        val configJson =
            ImmersionBrowserJson.buildConfigObject(
                mode = liveDomMode,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                palette = palette,
            )
        val bootstrap = buildString {
            append(domScriptSource)
            append("\n;window.__vipiImmersion && window.__vipiImmersion.bindAndroidPortHandshake(")
            append(ImmersionBrowserJson.escapeString(token))
            append(',')
            append(configJson)
            append(");")
        }

        webView.evaluateJavascript(bootstrap) {
            if (nativePort === hostPort && activeOrigin == origin) {
                pendingJsPort = null
                webView.postWebMessage(WebMessage(token, arrayOf(jsPort)), Uri.parse(origin))
            } else {
                runCatching { jsPort.close() }
                if (pendingJsPort === jsPort) pendingJsPort = null
            }
        }
    }

    fun sendJson(json: String) {
        runCatching { nativePort?.postMessage(WebMessage(json)) }
    }

    fun detach() {
        runCatching {
            nativePort?.postMessage(WebMessage(ImmersionBrowserJson.buildDestroyMessage()))
        }
        runCatching { nativePort?.close() }
        runCatching { pendingJsPort?.close() }
        nativePort = null
        pendingJsPort = null
        activeOrigin = null
        sessionToken = ""
    }

    companion object {
        private const val MAX_READER_PARAGRAPHS = 150
        internal const val MAX_TRANSLATE_BATCH_SEGMENTS = 32
        internal const val MAX_TRANSLATE_BATCH_CHARS = 4_096

        fun loadDomScript(context: Context): String =
            context.assets.open("browser/vipi-immersion-dom.js").bufferedReader().use {
                it.readText()
            }

        fun parseInbound(rawJson: String): BrowserBridgeInbound? {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            return when (root.optString("type")) {
                "ready" ->
                    BrowserBridgeInbound.Ready(
                        mode = BrowserLiveDomMode.fromWire(root.optString("mode")),
                        discoveredNodes = root.optInt("discoveredNodes", 0),
                        cspStyleBlocked = root.optBoolean("cspStyleBlocked", false),
                        styleInjectionMethod = root.optString("styleInjectionMethod", "none"),
                    )
                "translateBatch" -> {
                    val batchId =
                        root.optString("batchId").takeIf { it.isNotBlank() } ?: return null
                    val arr = root.optJSONArray("segments") ?: return null
                    val segments =
                        ArrayList<BrowserSegment>(minOf(arr.length(), MAX_TRANSLATE_BATCH_SEGMENTS))
                    var totalChars = 0
                    for (idx in 0 until arr.length()) {
                        if (segments.size >= MAX_TRANSLATE_BATCH_SEGMENTS) break
                        val item = arr.optJSONObject(idx) ?: continue
                        val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                        val rawText = item.optString("text")
                        if (rawText.isBlank()) continue
                        val remaining = MAX_TRANSLATE_BATCH_CHARS - totalChars
                        if (remaining <= 0) break
                        val boundedText =
                            if (rawText.length <= remaining) rawText
                            else if (segments.isEmpty()) rawText.take(remaining) else break
                        if (boundedText.isBlank()) break
                        totalChars += boundedText.length
                        segments.add(
                            BrowserSegment(id, boundedText, item.optString("kind", "textNode"))
                        )
                    }
                    if (segments.isEmpty()) return null
                    BrowserBridgeInbound.TranslateBatch(
                        batchId = batchId,
                        mode = BrowserLiveDomMode.fromWire(root.optString("mode")),
                        sourceLanguage = root.optString("sourceLanguage"),
                        targetLanguage = root.optString("targetLanguage"),
                        segments = segments,
                    )
                }
                "speechText" ->
                    BrowserBridgeInbound.SpeechText(
                        requestId = root.optString("requestId"),
                        text = root.optString("text"),
                        segmentCount = root.optInt("segmentCount", 0),
                    )
                "readerArticle" -> {
                    val requestId = root.optString("requestId")
                    val arr = root.optJSONArray("paragraphs")
                    val count = minOf(arr?.length() ?: 0, MAX_READER_PARAGRAPHS)
                    val paragraphs =
                        (0 until count).mapNotNull { idx ->
                            val item = arr?.optJSONObject(idx) ?: return@mapNotNull null
                            val text = item.optString("text").trim()
                            if (text.isBlank()) return@mapNotNull null
                            val id =
                                item.optString("id").takeIf { it.isNotBlank() } ?: "r_${idx + 1}"
                            ReaderParagraph(
                                id = id,
                                kind = ReaderParagraphKind.fromWire(item.optString("kind")),
                                text = text,
                            )
                        }
                    BrowserBridgeInbound.ReaderArticleResult(
                        requestId = requestId,
                        article =
                            ReaderArticle(
                                title = root.optString("title").trim(),
                                byline = root.optString("byline").trim(),
                                siteName = root.optString("siteName").trim(),
                                url = root.optString("url").trim(),
                                isReaderable = root.optBoolean("isReaderable", false),
                                paragraphs = paragraphs,
                            ),
                    )
                }
                "revealChanged" ->
                    BrowserBridgeInbound.RevealChanged(
                        revealed = root.optBoolean("revealed", false),
                        source = root.optString("source", "api"),
                    )
                else -> null
            }
        }
    }
}

internal interface ImmersionWebViewCallbacks {
    fun onProgress(value: Int)

    fun onTitle(title: String)

    fun onNavigateHttps(url: String)

    fun onOpenExternalHttp(url: String)

    fun onOpenSchemeUri(url: String)

    fun onPageFinishedHttps(webView: WebView, url: String)

    fun onLoadFailed()
}

internal fun isAllowedImmersionPageUrl(rawUrl: String, debugLoopbackPort: Int? = null): Boolean {
    if (ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(rawUrl)) return true
    if (debugLoopbackPort == null || !BuildConfig.DEBUG) return false
    val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
    return uri.scheme?.lowercase(Locale.ROOT) == "http" &&
        uri.host == "127.0.0.1" &&
        uri.port == debugLoopbackPort &&
        uri.rawUserInfo.isNullOrEmpty()
}

internal fun isAllowedImmersionSubresourceUrl(
    rawUrl: String,
    debugLoopbackPort: Int? = null,
): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return false
    val scheme = trimmed.substringBefore(':').lowercase(Locale.ROOT)
    if (scheme == "data" || scheme == "blob") return true
    return isAllowedImmersionPageUrl(trimmed, debugLoopbackPort)
}

internal fun allowedOriginFor(rawUrl: String, debugLoopbackPort: Int? = null): String? {
    ImmersionBrowserUrlPolicy.originFor(rawUrl)?.let {
        return it
    }
    if (debugLoopbackPort == null || !BuildConfig.DEBUG) return null
    return if (isAllowedImmersionPageUrl(rawUrl, debugLoopbackPort))
        "http://127.0.0.1:$debugLoopbackPort"
    else null
}

private fun blockedSubresourceResponse(): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Forbidden",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
    )

@SuppressLint("SetJavaScriptEnabled")
internal fun createImmersionWebView(
    context: Context,
    initialUrl: String,
    callbacks: ImmersionWebViewCallbacks,
    debugLoopbackPort: Int? = null,
    onBlockedSubresource: ((String) -> Unit)? = null,
): WebView {
    check(debugLoopbackPort == null || BuildConfig.DEBUG)
    CookieManager.getInstance().apply {
        setAcceptCookie(false)
        removeAllCookies(null)
    }
    WebStorage.getInstance().deleteAllData()
    return WebView(context).apply {
        layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            setSupportMultipleWindows(false)
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        webChromeClient =
            object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    callbacks.onProgress(newProgress)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    callbacks.onTitle(title.orEmpty().trim())
                }
            }
        webViewClient =
            object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val next = request?.url?.toString() ?: return true
                    if (isAllowedImmersionPageUrl(next, debugLoopbackPort)) {
                        callbacks.onNavigateHttps(next)
                        return false
                    }
                    if (request.hasGesture()) {
                        if (ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(next)) {
                            callbacks.onOpenExternalHttp(next)
                        } else if (isAllowedExternalSchemeUri(next)) {
                            callbacks.onOpenSchemeUri(next)
                        }
                    }
                    return true
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val target = request?.url?.toString() ?: return blockedSubresourceResponse()
                    if (isAllowedImmersionSubresourceUrl(target, debugLoopbackPort)) return null
                    onBlockedSubresource?.invoke(target)
                    return blockedSubresourceResponse()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val wv = view ?: return
                    val loadedUrl = url ?: return
                    if (isAllowedImmersionPageUrl(loadedUrl, debugLoopbackPort)) {
                        callbacks.onPageFinishedHttps(wv, loadedUrl)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) callbacks.onLoadFailed()
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    view?.let { destroyImmersionWebView(it) }
                    callbacks.onLoadFailed()
                    return true
                }
            }
        if (isAllowedImmersionPageUrl(initialUrl, debugLoopbackPort)) {
            loadUrl(initialUrl)
        } else {
            callbacks.onLoadFailed()
        }
    }
}

internal fun isAllowedExternalSchemeUri(url: String): Boolean =
    url.startsWith("mailto:", ignoreCase = true) || url.startsWith("tel:", ignoreCase = true)

internal fun destroyImmersionWebView(webView: WebView) {
    (webView.parent as? ViewGroup)?.removeView(webView)
    runCatching { webView.stopLoading() }
    runCatching { webView.webChromeClient = null }
    runCatching { webView.webViewClient = WebViewClient() }
    runCatching { webView.loadUrl("about:blank") }
    runCatching { webView.clearHistory() }
    runCatching { webView.clearCache(true) }
    runCatching { webView.clearFormData() }
    runCatching { CookieManager.getInstance().removeAllCookies(null) }
    runCatching { WebStorage.getInstance().deleteAllData() }
    runCatching { webView.destroy() }
}
