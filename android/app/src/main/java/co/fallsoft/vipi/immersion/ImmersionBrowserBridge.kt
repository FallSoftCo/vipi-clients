package co.fallsoft.vipi.immersion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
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
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import co.fallsoft.vipi.BuildConfig
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.WeakHashMap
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
 * Coordinates the Android [WebView] <-> DOM immersion script lifecycle.
 *
 * Security hardening (C-P0-2):
 * - Prefers Chromium `WebViewCompat.addWebMessageListener` + `addDocumentStartJavaScript` so the
 *   bridge binds BEFORE untrusted page scripts run, deletes the private bridge handle from
 *   `globalThis` immediately, never exposes mutable `window.__vipiImmersion`, and verifies
 *   `isMainFrame` + exact `sourceOrigin`.
 * - Enforces strict raw JSON byte cap (`256 KiB`), per-paragraph (`4 KiB`) and aggregate (`64 KiB`)
 *   caps, sliding-window rate limiting, and strict `requestId` matching for speech/reader
 *   responses.
 */
internal class ImmersionBrowserBridge(
    private val domScriptSource: String,
    private val monoClockMs: () -> Long = SystemClock::elapsedRealtime,
    private val onInbound: (BrowserBridgeInbound) -> Unit,
) {
    private var nativePort: WebMessagePort? = null
    private var pendingJsPort: WebMessagePort? = null
    private var installedWebView: WebView? = null
    private var installedBridgeName: String? = null
    private var installedScriptHandler: ScriptHandler? = null
    internal val isDocumentStartInstalled: Boolean
        get() = installedScriptHandler != null

    private var installedHandshakeNonce: String = ""
    private var navigationEpoch: Long = 0L
    private var activeReplyToken: Any? = null
    private var activeReplySender: ((String) -> Unit)? = null
    private var activeReplyOrigin: String? = null
    private var activeReplyEpoch: Long = -1L
    private val retiredReplyTokens: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())
    private var pendingInitConfigJson: String? = null
    private var lastInitConfigJson: String? = null
    private var lastInitConfigOrigin: String? = null
    private var activeOrigin: String? = null
    private var sessionToken: String = ""
    private var expectedSpeechRequestId: String? = null
    private var expectedReaderRequestId: String? = null
    private val inboundTimestampsMs = ArrayDeque<Long>()

    /**
     * Marks the start of a main-frame navigation, retiring any previously observed reply proxy and
     * advancing the monotonic navigation epoch so late `bridgeHello` messages from that proxy
     * cannot steal `init`.
     */
    internal fun onNavigationStarted(): Long {
        detachPageChannelOnly(clearReplyProxy = true)
        navigationEpoch += 1L
        return navigationEpoch
    }

    /**
     * Installs document-start `WebViewCompat` listener & isolated bootstrap script before the first
     * `loadUrl()` when supported by the installed WebView implementation.
     */
    fun installOnWebView(webView: WebView, debugLoopbackPort: Int? = null): Boolean {
        check(debugLoopbackPort == null || BuildConfig.DEBUG)
        val listenerSupported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        }
            .getOrDefault(false)
        val docStartSupported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        }
            .getOrDefault(false)
        if (!listenerSupported || !docStartSupported) return false

        detachPageChannelOnly(clearReplyProxy = true)
        uninstallDocumentStartBridge()
        val bridgeName = "__vipiBridge_" + UUID.randomUUID().toString().replace("-", "")
        val nonce = "vipi-hello-" + UUID.randomUUID().toString()
        val allowedRules = buildAllowedOriginRules()
        val docStartJs = buildDocumentStartBootstrap(bridgeName, nonce, domScriptSource)

        return runCatching {
            WebViewCompat.addWebMessageListener(webView, bridgeName, allowedRules) {
                _,
                message,
                sourceOrigin,
                isMainFrame,
                replyProxy ->
                if (!isMainFrame) return@addWebMessageListener
                val originStr =
                    allowedOriginFor(sourceOrigin.toString(), debugLoopbackPort)
                        ?: return@addWebMessageListener
                val raw = message.data ?: return@addWebMessageListener
                if (
                    tryHandleBridgeHello(
                        raw = raw,
                        originStr = originStr,
                        expectedNonce = nonce,
                        replyToken = replyProxy,
                        postMessage = { payload -> replyProxy.postMessage(payload) },
                    )
                ) {
                    return@addWebMessageListener
                }
                if (
                    activeReplyToken !== replyProxy ||
                        activeOrigin != originStr ||
                        activeReplyEpoch != navigationEpoch
                ) {
                    return@addWebMessageListener
                }
                handleRawInboundMessage(raw)
            }
            val handler =
                WebViewCompat.addDocumentStartJavaScript(webView, docStartJs, allowedRules)
            installedWebView = webView
            installedBridgeName = bridgeName
            installedScriptHandler = handler
            installedHandshakeNonce = nonce
            true
        }
            .getOrElse {
                uninstallDocumentStartBridge()
                false
            }
    }

    /**
     * Handles a document-start `bridgeHello` handshake.
     *
     * Note on `WebViewCompat.addWebMessageListener`: Chromium delivers `JavaScriptReplyProxy`
     * without a native navigation epoch, so production cannot distinguish a delayed *first-ever*
     * hello sent by an earlier document whose proxy object was never previously observed. For all
     * previously observed proxies, `onNavigationStarted()` records the proxy identity in
     * [retiredReplyTokens] so late forward hellos are genuinely rejected in production. BFCache
     * resumes (`resumed = true`) never consume a forward navigation's `pendingInitConfigJson` and
     * only restore `lastInitConfigJson` when `lastInitConfigOrigin == originStr`. Explicit
     * [replyEpoch] mismatch rejects both forward and BFCache hellos in deterministic tests.
     */
    internal fun tryHandleBridgeHello(
        raw: String,
        originStr: String,
        expectedNonce: String,
        replyToken: Any,
        postMessage: (String) -> Unit,
        replyEpoch: Long = navigationEpoch,
    ): Boolean {
        if (raw.length > 512) return false
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        if (obj.optString("type") != "bridgeHello") return false
        if (obj.optString("nonce") != expectedNonce) return true
        val resumedFromBfCache = obj.optBoolean("resumed", false)
        if (replyEpoch != navigationEpoch) return true
        if (!resumedFromBfCache) {
            if (replyToken in retiredReplyTokens) return true
            activeReplyToken = replyToken
            activeReplySender = postMessage
            activeReplyOrigin = originStr
            activeReplyEpoch = navigationEpoch
            val pendingConfig = pendingInitConfigJson
            if (pendingConfig != null && activeOrigin == originStr) {
                pendingInitConfigJson = null
                runCatching { postMessage(buildInitEnvelope(pendingConfig)) }
            }
            return true
        }
        // BFCache resume must never steal a forward navigation's queued pending config or leak
        // another origin's lastInitConfigJson across A -> B -> goBack(A).
        if (pendingInitConfigJson != null) return true
        val savedConfig = lastInitConfigJson
        if (savedConfig != null && lastInitConfigOrigin == originStr) {
            activeReplyToken = replyToken
            activeReplySender = postMessage
            activeReplyOrigin = originStr
            activeReplyEpoch = navigationEpoch
            activeOrigin = originStr
            expectedSpeechRequestId = null
            expectedReaderRequestId = null
            inboundTimestampsMs.clear()
            runCatching { postMessage(buildInitEnvelope(savedConfig)) }
        }
        return true
    }

    internal fun attachDocumentStartConfig(origin: String, configJson: String) {
        val keepReplyProxy =
            activeReplySender != null &&
                activeReplyOrigin == origin &&
                activeReplyEpoch == navigationEpoch
        detachPageChannelOnly(clearReplyProxy = !keepReplyProxy)
        activeOrigin = origin
        lastInitConfigJson = configJson
        lastInitConfigOrigin = origin
        if (keepReplyProxy) {
            val sender = activeReplySender
            pendingInitConfigJson = null
            runCatching { sender?.invoke(buildInitEnvelope(configJson)) }
        } else {
            pendingInitConfigJson = configJson
        }
    }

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
        val origin =
            allowedOriginFor(pageUrl, debugLoopbackPort)
                ?: run {
                    detachPageChannelOnly(clearReplyProxy = true)
                    return
                }
        val configJson =
            ImmersionBrowserJson.buildConfigObject(
                mode = liveDomMode,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                palette = palette,
            )

        // Primary hardened path: reuse the document-start WebMessageListener channel only if a
        // reply proxy arrived in the current navigation epoch for this exact origin.
        if (installedWebView === webView && installedBridgeName != null) {
            attachDocumentStartConfig(origin, configJson)
            return
        }

        detachPageChannelOnly(clearReplyProxy = true)
        activeOrigin = origin

        // Fallback path (legacy WebView or test harnesses that attach post-load): still isolates
        // the DOM engine off mutable window.__vipiImmersion so page scripts cannot pre-define it.
        val token = "vipi-port-" + UUID.randomUUID().toString()
        sessionToken = token
        val channel = webView.createWebMessageChannel()
        val hostPort = channel[0]
        val jsPort = channel[1]
        nativePort = hostPort
        pendingJsPort = jsPort

        hostPort.setWebMessageCallback(
            object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) {
                    if (nativePort !== port) return
                    val raw = message.data ?: return
                    handleRawInboundMessage(raw)
                }
            },
            Handler(Looper.getMainLooper()),
        )

        val bootstrap = buildIsolatedFallbackBootstrap(domScriptSource, token, configJson)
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
        val sender = activeReplySender
        if (sender != null) {
            val origin = activeOrigin
            if (
                origin == null || activeReplyOrigin != origin || activeReplyEpoch != navigationEpoch
            ) {
                return
            }
            recordExpectedRequestIdFromOutbound(json)
            runCatching { sender(json) }
            return
        }
        val port = nativePort ?: return
        recordExpectedRequestIdFromOutbound(json)
        runCatching { port.postMessage(WebMessage(json)) }
    }

    private fun recordExpectedRequestIdFromOutbound(json: String) {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
        val reqId = obj.optString("requestId").takeIf { it.isNotBlank() } ?: return
        when (obj.optString("type")) {
            "requestSpeechText" -> expectedSpeechRequestId = reqId
            "extractReader" -> expectedReaderRequestId = reqId
        }
    }

    internal fun handleRawInboundMessage(raw: String): Boolean {
        if (!allowInboundRateWindow(monoClockMs())) return false
        val parsed = parseInbound(raw) ?: return false
        when (parsed) {
            is BrowserBridgeInbound.SpeechText -> {
                val expected = expectedSpeechRequestId
                if (expected == null || parsed.requestId != expected) return false
                expectedSpeechRequestId = null
            }
            is BrowserBridgeInbound.ReaderArticleResult -> {
                val expected = expectedReaderRequestId
                if (expected == null || parsed.requestId != expected) return false
                expectedReaderRequestId = null
            }
            else -> Unit
        }
        onInbound(parsed)
        return true
    }

    private fun allowInboundRateWindow(nowMs: Long): Boolean {
        while (
            inboundTimestampsMs.isNotEmpty() &&
                nowMs - inboundTimestampsMs.first() > RATE_LIMIT_WINDOW_MS
        ) {
            inboundTimestampsMs.removeFirst()
        }
        if (inboundTimestampsMs.size >= MAX_INBOUND_PER_WINDOW) return false
        inboundTimestampsMs.addLast(nowMs)
        return true
    }

    private fun detachPageChannelOnly(clearReplyProxy: Boolean = true) {
        if (clearReplyProxy) {
            activeReplyToken?.let(retiredReplyTokens::add)
            runCatching {
                activeReplySender?.invoke(ImmersionBrowserJson.buildDestroyMessage())
            }
            activeReplyToken = null
            activeReplySender = null
            activeReplyOrigin = null
            activeReplyEpoch = -1L
        }
        runCatching {
            nativePort?.postMessage(WebMessage(ImmersionBrowserJson.buildDestroyMessage()))
        }
        runCatching { nativePort?.close() }
        runCatching { pendingJsPort?.close() }
        nativePort = null
        pendingJsPort = null
        pendingInitConfigJson = null
        activeOrigin = null
        sessionToken = ""
        expectedSpeechRequestId = null
        expectedReaderRequestId = null
        inboundTimestampsMs.clear()
    }

    private fun uninstallDocumentStartBridge() {
        runCatching { installedScriptHandler?.remove() }
        installedScriptHandler = null
        val wv = installedWebView
        val name = installedBridgeName
        if (wv != null && name != null) {
            runCatching { WebViewCompat.removeWebMessageListener(wv, name) }
        }
        installedWebView = null
        installedBridgeName = null
        installedHandshakeNonce = ""
        navigationEpoch += 1L
        activeReplyToken = null
        activeReplySender = null
        activeReplyOrigin = null
        activeReplyEpoch = -1L
        retiredReplyTokens.clear()
        lastInitConfigJson = null
        lastInitConfigOrigin = null
    }

    fun detach() {
        detachPageChannelOnly(clearReplyProxy = true)
        uninstallDocumentStartBridge()
    }

    companion object {
        internal const val MAX_INBOUND_JSON_BYTES = 256 * 1024
        internal const val MAX_READER_PARAGRAPHS = 150
        internal const val MAX_READER_PARAGRAPH_BYTES = 4 * 1024
        internal const val MAX_READER_TOTAL_BYTES = 64 * 1024
        internal const val MAX_SPEECH_TEXT_BYTES = 16 * 1024
        internal const val MAX_TRANSLATE_BATCH_SEGMENTS = 32
        internal const val MAX_TRANSLATE_BATCH_CHARS = 4_096
        internal const val MAX_REQUEST_ID_LENGTH = 128
        internal const val RATE_LIMIT_WINDOW_MS = 1_000L
        internal const val MAX_INBOUND_PER_WINDOW = 60

        fun loadDomScript(context: Context): String =
            context.assets.open("browser/vipi-immersion-dom.js").bufferedReader().use {
                it.readText()
            }

        private fun buildAllowedOriginRules(): Set<String> =
            // Chromium OriginMatcher rejects scheme-only wildcards like "https://*"; use "*"
            // and enforce strict isMainFrame + allowedOriginFor(sourceOrigin, debugLoopbackPort)
            // validation inside the WebMessageListener callback.
            setOf("*")

        private fun buildInitEnvelope(configJson: String): String =
            """{"type":"init","config":$configJson}"""

        internal fun buildDocumentStartBootstrap(
            bridgeName: String,
            nonce: String,
            domScriptSource: String,
        ): String {
            val escapedName = ImmersionBrowserJson.escapeString(bridgeName)
            val escapedNonce = ImmersionBrowserJson.escapeString(nonce)
            val scriptExpr = domScriptSource.trim().trimEnd(';')
            return buildString {
                append("(function(){'use strict';")
                append("const host=globalThis[").append(escapedName).append("];")
                append("if(!host||typeof host.postMessage!=='function')return;")
                append("try{delete globalThis[").append(escapedName).append("];}catch(_){}")
                append("const origPost=host.postMessage.bind(host);")
                append("const origStringify=JSON.stringify;")
                append("const origParse=JSON.parse;")
                append("const origAssign=Object.assign;")
                append("let engine=null;")
                append("function loadEngine(){if(engine)return engine;")
                if (scriptExpr.isNotEmpty()) {
                    append("try{delete window.__vipiImmersion;}catch(_){}")
                    append("const res=(").append(scriptExpr).append(");")
                    append("engine=res||window.__vipiImmersion||null;")
                    append("try{delete window.__vipiImmersion;}catch(_){}")
                }
                append("return engine;}")
                if (scriptExpr.isNotEmpty()) {
                    append("try{loadEngine();}catch(_){}")
                }
                append("host.onmessage=function(ev){try{")
                append("const msg=typeof ev.data==='string'?origParse(ev.data):ev.data;")
                append("if(!msg||typeof msg!=='object')return;")
                append("if(msg.type==='init'){")
                append("const api=loadEngine();")
                append("if(!api||typeof api.start!=='function')return;")
                append(
                    "const cfg=origAssign({},msg.config||{},{onMessage:function(p){origPost(origStringify(p));}});"
                )
                append("api.start(cfg);")
                append("}else if(engine&&typeof engine.receive==='function'){engine.receive(msg);}")
                append("}catch(_){}};")
                append(
                    "function sendHello(resumed){try{origPost(origStringify({type:'bridgeHello',nonce:"
                )
                append(escapedNonce)
                append(",resumed:!!resumed}));}catch(_){}}")
                append(
                    "window.addEventListener('pageshow',function(ev){if(ev&&ev.persisted){sendHello(true);}});"
                )
                append("sendHello(false);})();")
            }
        }

        private fun buildIsolatedFallbackBootstrap(
            domScriptSource: String,
            token: String,
            configJson: String,
        ): String {
            val scriptExpr = domScriptSource.trim().trimEnd(';')
            return buildString {
                append("(function(){'use strict';")
                if (scriptExpr.isNotEmpty()) {
                    append("try{delete window.__vipiImmersion;}catch(_){}")
                    append("const res=(").append(scriptExpr).append(");")
                    append("const api=res||window.__vipiImmersion||null;")
                    append("try{delete window.__vipiImmersion;}catch(_){}")
                    append("if(api&&typeof api.bindAndroidPortHandshake==='function'){")
                    append("api.bindAndroidPortHandshake(")
                    append(ImmersionBrowserJson.escapeString(token))
                    append(',')
                    append(configJson)
                    append(");}")
                }
                append("})();")
            }
        }

        private fun truncateUtf8Bytes(text: String, maxBytes: Int): String {
            if (maxBytes <= 0 || text.isEmpty()) return ""
            if (text.length * 3 <= maxBytes) return text
            val bytes = text.toByteArray(Charsets.UTF_8)
            if (bytes.size <= maxBytes) return text
            var end = maxBytes
            while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) {
                end--
            }
            return String(bytes, 0, end, Charsets.UTF_8)
        }

        fun parseInbound(rawJson: String): BrowserBridgeInbound? {
            if (rawJson.length > MAX_INBOUND_JSON_BYTES) return null
            if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_INBOUND_JSON_BYTES) return null
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            return when (root.optString("type")) {
                "ready" ->
                    BrowserBridgeInbound.Ready(
                        mode = BrowserLiveDomMode.fromWire(root.optString("mode")),
                        discoveredNodes = root.optInt("discoveredNodes", 0).coerceAtLeast(0),
                        cspStyleBlocked = root.optBoolean("cspStyleBlocked", false),
                        styleInjectionMethod =
                            root.optString("styleInjectionMethod", "none").take(32),
                    )
                "translateBatch" -> {
                    val batchId =
                        root.optString("batchId").takeIf {
                            it.isNotBlank() && it.length <= MAX_REQUEST_ID_LENGTH
                        } ?: return null
                    val arr = root.optJSONArray("segments") ?: return null
                    val segments =
                        ArrayList<BrowserSegment>(minOf(arr.length(), MAX_TRANSLATE_BATCH_SEGMENTS))
                    var totalChars = 0
                    for (idx in 0 until arr.length()) {
                        if (segments.size >= MAX_TRANSLATE_BATCH_SEGMENTS) break
                        val item = arr.optJSONObject(idx) ?: continue
                        val id =
                            item.optString("id").takeIf { it.isNotBlank() && it.length <= 64 }
                                ?: continue
                        // Never accept block-slot innerHTML segments over the live WebView bridge.
                        val kind = item.optString("kind", "textNode")
                        if (id.startsWith("b") || kind == "block") continue
                        val rawText = item.optString("text")
                        if (rawText.isBlank()) continue
                        val remaining = MAX_TRANSLATE_BATCH_CHARS - totalChars
                        if (remaining <= 0) break
                        val boundedText =
                            if (rawText.length <= remaining) rawText
                            else if (segments.isEmpty()) rawText.take(remaining) else break
                        if (boundedText.isBlank()) break
                        totalChars += boundedText.length
                        segments.add(BrowserSegment(id, boundedText, kind))
                    }
                    if (segments.isEmpty()) return null
                    BrowserBridgeInbound.TranslateBatch(
                        batchId = batchId,
                        mode = BrowserLiveDomMode.fromWire(root.optString("mode")),
                        sourceLanguage = root.optString("sourceLanguage").take(16),
                        targetLanguage = root.optString("targetLanguage").take(16),
                        segments = segments,
                    )
                }
                "speechText" -> {
                    val requestId =
                        root.optString("requestId").takeIf {
                            it.isNotBlank() && it.length <= MAX_REQUEST_ID_LENGTH
                        } ?: return null
                    val boundedText =
                        truncateUtf8Bytes(root.optString("text"), MAX_SPEECH_TEXT_BYTES)
                    BrowserBridgeInbound.SpeechText(
                        requestId = requestId,
                        text = boundedText,
                        segmentCount = root.optInt("segmentCount", 0).coerceIn(0, 1_000),
                    )
                }
                "readerArticle" -> {
                    val requestId =
                        root.optString("requestId").takeIf {
                            it.isNotBlank() && it.length <= MAX_REQUEST_ID_LENGTH
                        } ?: return null
                    val arr = root.optJSONArray("paragraphs")
                    val count = minOf(arr?.length() ?: 0, MAX_READER_PARAGRAPHS)
                    val title = truncateUtf8Bytes(root.optString("title").trim(), 512)
                    val byline = truncateUtf8Bytes(root.optString("byline").trim(), 256)
                    val siteName = truncateUtf8Bytes(root.optString("siteName").trim(), 256)
                    val url = truncateUtf8Bytes(root.optString("url").trim(), 2_048)
                    var remainingTotalBytes =
                        (MAX_READER_TOTAL_BYTES -
                                title.toByteArray(Charsets.UTF_8).size -
                                byline.toByteArray(Charsets.UTF_8).size -
                                siteName.toByteArray(Charsets.UTF_8).size)
                            .coerceAtLeast(0)
                    val paragraphs = ArrayList<ReaderParagraph>(count)
                    for (idx in 0 until count) {
                        if (remainingTotalBytes <= 0) break
                        val item = arr?.optJSONObject(idx) ?: continue
                        val rawParagraph = item.optString("text").trim()
                        if (rawParagraph.isBlank()) continue
                        val cap = minOf(MAX_READER_PARAGRAPH_BYTES, remainingTotalBytes)
                        val text = truncateUtf8Bytes(rawParagraph, cap).trim()
                        if (text.isBlank()) continue
                        val usedBytes = text.toByteArray(Charsets.UTF_8).size
                        remainingTotalBytes = (remainingTotalBytes - usedBytes).coerceAtLeast(0)
                        val id =
                            item.optString("id").takeIf { it.isNotBlank() && it.length <= 64 }
                                ?: "r_${idx + 1}"
                        paragraphs +=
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
                                title = title,
                                byline = byline,
                                siteName = siteName,
                                url = url,
                                isReaderable = root.optBoolean("isReaderable", false),
                                paragraphs = paragraphs,
                            ),
                    )
                }
                "revealChanged" ->
                    BrowserBridgeInbound.RevealChanged(
                        revealed = root.optBoolean("revealed", false),
                        source = root.optString("source", "api").take(32),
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

internal fun installImmersionServiceWorkerGuard(
    debugLoopbackPort: Int? = null,
    onBlockedSubresource: ((String) -> Unit)? = null,
) {
    runCatching {
        ServiceWorkerController.getInstance()
            .setServiceWorkerClient(
                object : ServiceWorkerClient() {
                    override fun shouldInterceptRequest(
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val target = request?.url?.toString() ?: return blockedSubresourceResponse()
                        if (isAllowedImmersionSubresourceUrl(target, debugLoopbackPort)) {
                            return null
                        }
                        onBlockedSubresource?.invoke(target)
                        return blockedSubresourceResponse()
                    }
                }
            )
    }
}

@SuppressLint("SetJavaScriptEnabled")
internal fun createImmersionWebView(
    context: Context,
    initialUrl: String,
    callbacks: ImmersionWebViewCallbacks,
    debugLoopbackPort: Int? = null,
    onBlockedSubresource: ((String) -> Unit)? = null,
    bridge: ImmersionBrowserBridge? = null,
): WebView {
    check(debugLoopbackPort == null || BuildConfig.DEBUG)
    CookieManager.getInstance().apply {
        setAcceptCookie(false)
        removeAllCookies(null)
    }
    WebStorage.getInstance().deleteAllData()
    installImmersionServiceWorkerGuard(debugLoopbackPort, onBlockedSubresource)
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
        bridge?.installOnWebView(this, debugLoopbackPort)
        webChromeClient =
            object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    callbacks.onProgress(newProgress)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    callbacks.onTitle(title.orEmpty().trim())
                }

                override fun onJsAlert(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?,
                ): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsConfirm(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?,
                ): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?,
                ): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsBeforeUnload(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?,
                ): Boolean {
                    result?.confirm()
                    return true
                }
            }
        webViewClient =
            buildImmersionWebViewClient(
                callbacks = callbacks,
                debugLoopbackPort = debugLoopbackPort,
                onBlockedSubresource = onBlockedSubresource,
                bridge = bridge,
            )
        if (isAllowedImmersionPageUrl(initialUrl, debugLoopbackPort)) {
            loadUrl(initialUrl)
        } else {
            callbacks.onLoadFailed()
        }
    }
}

private fun buildImmersionWebViewClient(
    callbacks: ImmersionWebViewCallbacks,
    debugLoopbackPort: Int?,
    onBlockedSubresource: ((String) -> Unit)?,
    bridge: ImmersionBrowserBridge?,
): WebViewClient =
    object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean {
            val req = request ?: return true
            val next = req.url?.toString() ?: return true
            // C-P1-2: Subframe navigations NEVER update the main address bar or open
            // external schemes; allow only policy-compliant HTTPS subframes.
            if (!req.isForMainFrame) {
                val allowed = isAllowedImmersionPageUrl(next, debugLoopbackPort)
                if (!allowed) onBlockedSubresource?.invoke(next)
                return !allowed
            }
            if (isAllowedImmersionPageUrl(next, debugLoopbackPort)) {
                callbacks.onNavigateHttps(next)
                return false
            }
            if (req.hasGesture()) {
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

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            bridge?.onNavigationStarted()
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
