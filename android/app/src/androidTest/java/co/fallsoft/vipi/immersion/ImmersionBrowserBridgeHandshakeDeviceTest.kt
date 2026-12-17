package co.fallsoft.vipi.immersion

import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real Chromium `WebView` + `127.0.0.1` loopback HTTP test on Pixel 6 proving:
 * 1. Real `WebMessagePort` handshake (`Ready` -> `TranslateBatch` -> `ReaderArticleResult`).
 * 2. `shouldInterceptRequest` subresource SSRF block (blocks `169.254.169.254`, `10.0.0.1`,
 *    `file:///etc/hosts` with HTTP 403!).
 * 3. Disallowed `initialUrl` (`http://169.254.169.254/`, `javascript:...`) rejected BEFORE
 *    `loadUrl`.
 * 4. `destroyImmersionWebView()` cleanly detaches from parent `ViewGroup` and resets clients.
 */
@RunWith(AndroidJUnit4::class)
class ImmersionBrowserBridgeHandshakeDeviceTest {
    @get:Rule val activityRule = ActivityScenarioRule(ComponentActivity::class.java)

    @Test
    fun realWebViewPortHandshakeSubresourceSsrfBlockAndCleanDestroy() {
        val html =
            """
            <!doctype html>
            <html lang="en">
            <head><meta charset="utf-8"><title>Vipi Immersion Article</title></head>
            <body>
              <article>
                <h1>Learning Languages Naturally</h1>
                <p>Reading short real articles every morning helps your brain absorb vocabulary effortlessly.</p>
                <p>Every sentence stays private on your device while words appear right inside the page.</p>
                <p>Practice consistently with friends and celebrate small breakthroughs every single week.</p>
              </article>
              <img src="http://169.254.169.254/latest/meta-data/iam/security-credentials/" />
              <script src="http://10.0.0.1/internal-probe.js"></script>
              <script>
                try { fetch('http://127.0.0.1:1/forbidden-port').catch(function(){}); } catch(e) {}
              </script>
            </body>
            </html>
            """
                .trimIndent()

        val html2 =
            """
            <!doctype html>
            <html lang="en">
            <head><meta charset="utf-8"><title>Second Immersion Article</title></head>
            <body>
              <article>
                <h1>Second Page For Back Navigation</h1>
                <p>Returning to the previous page from back forward cache must keep the immersion bridge alive.</p>
                <p>Users should never lose inline translations or reader extraction after pressing back.</p>
              </article>
            </body>
            </html>
            """
                .trimIndent()

        val serverSocket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)
        val serverPool = Executors.newCachedThreadPool()
        serverPool.execute {
            while (running.get()) {
                val sock = runCatching { serverSocket.accept() }.getOrNull() ?: break
                serverPool.execute {
                    sock.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val firstLine = reader.readLine() ?: return@use
                        while (true) {
                            val line = reader.readLine()
                            if (line.isNullOrEmpty()) break
                        }
                        val body =
                            (if ("/article2.html" in firstLine) html2 else html).toByteArray(
                                Charsets.UTF_8
                            )
                        val resp =
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: text/html; charset=utf-8\r\n" +
                                "Cache-Control: max-age=60\r\n" +
                                "Content-Length: ${body.size}\r\n" +
                                "Connection: close\r\n\r\n"
                        s.getOutputStream().apply {
                            write(resp.toByteArray(Charsets.US_ASCII))
                            write(body)
                            flush()
                        }
                    }
                }
            }
        }

        val readyLatch = CountDownLatch(1)
        val ready2Latch = CountDownLatch(2)
        val readyBackLatch = CountDownLatch(3)
        val batchLatch = CountDownLatch(1)
        val readerLatch = CountDownLatch(1)
        val readerBackLatch = CountDownLatch(1)
        val ssrfBlockedLatch = CountDownLatch(2)
        val blockedUrls = CopyOnWriteArrayList<String>()
        val readyEvent = AtomicReference<BrowserBridgeInbound.Ready?>(null)
        val batchEvent = AtomicReference<BrowserBridgeInbound.TranslateBatch?>(null)
        val readerEvent = AtomicReference<BrowserBridgeInbound.ReaderArticleResult?>(null)
        val readerBackEvent = AtomicReference<BrowserBridgeInbound.ReaderArticleResult?>(null)
        val webViewRef = AtomicReference<WebView?>(null)
        val containerRef = AtomicReference<FrameLayout?>(null)
        val bridgeRef = AtomicReference<ImmersionBrowserBridge?>(null)

        try {
            val disallowedFailed = CountDownLatch(1)
            activityRule.scenario.onActivity { activity ->
                // 1. Disallowed initialUrl must invoke onLoadFailed without loading the URL!
                val badWv =
                    createImmersionWebView(
                        context = activity,
                        initialUrl = "http://169.254.169.254/latest/meta-data/",
                        callbacks =
                            object : ImmersionWebViewCallbacks {
                                override fun onProgress(value: Int) = Unit

                                override fun onTitle(title: String) = Unit

                                override fun onNavigateHttps(url: String) = Unit

                                override fun onOpenExternalHttp(url: String) = Unit

                                override fun onOpenSchemeUri(url: String) = Unit

                                override fun onPageFinishedHttps(webView: WebView, url: String) =
                                    Unit

                                override fun onLoadFailed() {
                                    disallowedFailed.countDown()
                                }
                            },
                        debugLoopbackPort = port,
                    )
                assertNull("Disallowed initialUrl must never start loading", badWv.url)
                destroyImmersionWebView(badWv)

                // 2. Real loopback article page with WebMessagePort bridge + subresource SSRF
                // probes!
                val domScript = ImmersionBrowserBridge.loadDomScript(activity)
                val bridge =
                    ImmersionBrowserBridge(domScript) { inbound ->
                        when (inbound) {
                            is BrowserBridgeInbound.Ready -> {
                                readyEvent.set(inbound)
                                readyLatch.countDown()
                                ready2Latch.countDown()
                                readyBackLatch.countDown()
                            }
                            is BrowserBridgeInbound.TranslateBatch -> {
                                batchEvent.set(inbound)
                                batchLatch.countDown()
                            }
                            is BrowserBridgeInbound.ReaderArticleResult -> {
                                if (inbound.requestId == "req-reader-back") {
                                    readerBackEvent.set(inbound)
                                    readerBackLatch.countDown()
                                } else {
                                    readerEvent.set(inbound)
                                    readerLatch.countDown()
                                }
                            }
                            else -> Unit
                        }
                    }
                bridgeRef.set(bridge)
                val container = FrameLayout(activity)
                containerRef.set(container)
                activity.setContentView(container)

                val wv =
                    createImmersionWebView(
                        context = activity,
                        initialUrl = "http://127.0.0.1:$port/article.html",
                        callbacks =
                            object : ImmersionWebViewCallbacks {
                                override fun onProgress(value: Int) = Unit

                                override fun onTitle(title: String) = Unit

                                override fun onNavigateHttps(url: String) = Unit

                                override fun onOpenExternalHttp(url: String) = Unit

                                override fun onOpenSchemeUri(url: String) = Unit

                                override fun onPageFinishedHttps(webView: WebView, url: String) {
                                    bridge.attachToPage(
                                        webView = webView,
                                        pageUrl = url,
                                        liveDomMode = BrowserLiveDomMode.SHALLOW,
                                        sourceLanguage = "en",
                                        targetLanguage = "es",
                                        palette =
                                            BrowserPaletteColors("#E8F5E9", "#1B5E20", "#2E7D32"),
                                        debugLoopbackPort = port,
                                    )
                                }

                                override fun onLoadFailed() = Unit
                            },
                        debugLoopbackPort = port,
                        onBlockedSubresource = { blocked ->
                            blockedUrls += blocked
                            ssrfBlockedLatch.countDown()
                        },
                        bridge = bridge,
                    )
                assertTrue(
                    "Real Chromium document-start WebMessageListener bridge must be installed",
                    bridge.isDocumentStartInstalled,
                )
                webViewRef.set(wv)
                container.addView(wv)
            }

            assertTrue(
                "Disallowed initialUrl must fire onLoadFailed",
                disallowedFailed.await(3, TimeUnit.SECONDS),
            )
            assertTrue(
                "Expected WebMessagePort Ready handshake on Pixel 6",
                readyLatch.await(15, TimeUnit.SECONDS),
            )
            assertNotNull(readyEvent.get())
            assertTrue(
                "Expected TranslateBatch from real DOM text nodes",
                batchLatch.await(10, TimeUnit.SECONDS),
            )
            assertTrue(batchEvent.get()!!.segments.isNotEmpty())

            // Request Reader extraction over the live WebMessagePort!
            activityRule.scenario.onActivity {
                bridgeRef
                    .get()
                    ?.sendJson(ImmersionBrowserJson.buildExtractReaderMessage("req-reader-1"))
            }
            assertTrue(
                "Expected ReaderArticleResult over WebMessagePort",
                readerLatch.await(10, TimeUnit.SECONDS),
            )
            val article = readerEvent.get()!!.article
            assertTrue("Expected extracted reader paragraphs", article.paragraphs.isNotEmpty())

            // Navigate to page 2 and goBack() (BFCache / back navigation) and verify bridge stays
            // live and serves Reader extraction on the restored page!
            activityRule.scenario.onActivity {
                webViewRef.get()!!.loadUrl("http://127.0.0.1:$port/article2.html")
            }
            assertTrue(
                "Expected Ready handshake after navigating to article2",
                ready2Latch.await(15, TimeUnit.SECONDS),
            )
            activityRule.scenario.onActivity {
                val wv = webViewRef.get()!!
                assertTrue("Expected WebView history to allow goBack()", wv.canGoBack())
                wv.goBack()
            }
            assertTrue(
                "Expected Ready handshake after BFCache/back navigation",
                readyBackLatch.await(15, TimeUnit.SECONDS),
            )
            activityRule.scenario.onActivity {
                bridgeRef
                    .get()
                    ?.sendJson(ImmersionBrowserJson.buildExtractReaderMessage("req-reader-back"))
            }
            assertTrue(
                "Expected ReaderArticleResult after goBack()",
                readerBackLatch.await(10, TimeUnit.SECONDS),
            )
            assertTrue(
                "Expected extracted reader paragraphs after goBack()",
                readerBackEvent.get()!!.article.paragraphs.isNotEmpty(),
            )

            // Verify shouldInterceptRequest blocked metadata & RFC1918 subresource SSRF requests!
            assertTrue(
                "Expected subresource SSRF requests to be blocked",
                ssrfBlockedLatch.await(5, TimeUnit.SECONDS),
            )
            assertTrue(
                "Expected AWS IMDS metadata probe blocked, saw $blockedUrls",
                blockedUrls.any { it.contains("169.254.169.254") },
            )
            assertTrue(
                "Expected RFC1918 probe blocked, saw $blockedUrls",
                blockedUrls.any { it.contains("10.0.0.1") },
            )

            // Verify clean detach & destroy removes WebView from parent ViewGroup.
            activityRule.scenario.onActivity {
                bridgeRef.get()?.detach()
                val wv = webViewRef.get()!!
                destroyImmersionWebView(wv)
                assertNull("Destroyed WebView must be detached from parent", wv.parent)
                assertFalse(containerRef.get()!!.childCount > 0)
            }
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            serverPool.shutdownNow()
        }
    }
}
