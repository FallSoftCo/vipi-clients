package co.fallsoft.vipi

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.immersion.ImmersionWebViewCallbacks
import co.fallsoft.vipi.immersion.createImmersionWebView
import co.fallsoft.vipi.immersion.destroyImmersionWebView
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real Android Chromium `WebView` SSRF & ephemeral-cookie/storage erasure verification on Pixel 6.
 */
class ImmersionBrowserWebViewDeviceTest {
    private fun fakeRequest(
        url: String,
        hasGesture: Boolean = false,
        isRedirect: Boolean = false,
    ): WebResourceRequest =
        object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(url)

            override fun isForMainFrame(): Boolean = true

            override fun isRedirect(): Boolean = isRedirect

            override fun hasGesture(): Boolean = hasGesture

            override fun getMethod(): String = "GET"

            override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
        }

    @Test
    fun realWebViewBlocksAllDangerousAndSsrfUrlsAndWipesCookiesOnDestroy() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val navigatedHttps = CopyOnWriteArrayList<String>()
        val openedExternalHttp = CopyOnWriteArrayList<String>()
        val openedSchemes = CopyOnWriteArrayList<String>()
        val webViewRef = AtomicReference<WebView>()
        val blockedResults = mutableMapOf<String, Boolean>()
        val allowedPublicResult = AtomicReference<Boolean>()
        val settingsChecked = AtomicReference<Boolean>(false)

        val dangerousUrls =
            listOf(
                "http://example.com",
                "file:///etc/hosts",
                "javascript:alert(1)",
                "https://127.0.0.1/",
                "https://0177.0.0.1/",
                "https://0x7f000001/",
                "https://[::1]/",
            )

        instrumentation.runOnMainSync {
            val callbacks =
                object : ImmersionWebViewCallbacks {
                    override fun onProgress(value: Int) = Unit

                    override fun onTitle(title: String) = Unit

                    override fun onNavigateHttps(url: String) {
                        navigatedHttps += url
                    }

                    override fun onOpenExternalHttp(url: String) {
                        openedExternalHttp += url
                    }

                    override fun onOpenSchemeUri(url: String) {
                        openedSchemes += url
                    }

                    override fun onPageFinishedHttps(webView: WebView, url: String) = Unit

                    override fun onLoadFailed() = Unit
                }

            val webView = createImmersionWebView(context, "about:blank", callbacks)
            webViewRef.set(webView)

            // Verify hardened WebSettings applied on the real WebView.
            assertFalse(webView.settings.allowFileAccess)
            assertFalse(webView.settings.allowContentAccess)
            assertFalse(webView.settings.supportMultipleWindows())
            settingsChecked.set(true)

            val client = webView.webViewClient
            for (url in dangerousUrls) {
                // Verify both non-gesture redirect AND gesture-initiated navigation stay blocked
                // from loading inside WebView!
                val blockedRedirect =
                    client.shouldOverrideUrlLoading(
                        webView,
                        fakeRequest(url, hasGesture = false, isRedirect = true),
                    )
                val blockedGesture =
                    client.shouldOverrideUrlLoading(
                        webView,
                        fakeRequest(url, hasGesture = true, isRedirect = false),
                    )
                blockedResults["$url#redirect"] = blockedRedirect
                blockedResults["$url#gesture"] = blockedGesture
            }

            // Sanity control: public HTTPS article URL IS permitted (returns false -> WebView
            // loads it) and reports onNavigateHttps.
            allowedPublicResult.set(
                client.shouldOverrideUrlLoading(
                    webView,
                    fakeRequest("https://example.com/article", hasGesture = true),
                )
            )
        }

        assertTrue(settingsChecked.get())
        for (url in dangerousUrls) {
            assertTrue("Expected redirect block for $url", blockedResults["$url#redirect"] == true)
            assertTrue("Expected gesture block for $url", blockedResults["$url#gesture"] == true)
            assertFalse(
                "Dangerous URL must never reach onNavigateHttps: $url",
                url in navigatedHttps,
            )
        }
        assertEquals(listOf("https://example.com/article"), navigatedHttps)
        assertEquals(false, allowedPublicResult.get())
        // Only public HTTP (http://example.com) with explicit user gesture triggers external
        // handoff; loopback/file/javascript never trigger external handoff!
        assertEquals(listOf("http://example.com"), openedExternalHttp)
        assertTrue(openedSchemes.isEmpty())

        // Seed a cookie in CookieManager and verify destroyImmersionWebView wipes it cleanly!
        val cookieManager = CookieManager.getInstance()
        val seededLatch = CountDownLatch(1)
        instrumentation.runOnMainSync {
            cookieManager.setAcceptCookie(true)
            cookieManager.setCookie("https://example.com", "vipi_ephemeral=secret123; Path=/") {
                cookieManager.flush()
                seededLatch.countDown()
            }
        }
        assertTrue(seededLatch.await(5, TimeUnit.SECONDS))
        assertTrue(
            "Seeded cookie must exist before destroyImmersionWebView",
            cookieManager.getCookie("https://example.com")?.contains("vipi_ephemeral=secret123") ==
                true,
        )

        instrumentation.runOnMainSync {
            val wv = requireNotNull(webViewRef.get())
            destroyImmersionWebView(wv)
        }
        // Poll without invoking removeAllCookies ourselves so we genuinely prove
        // destroyImmersionWebView() wiped the seeded cookie.
        val deadline = System.currentTimeMillis() + 5_000L
        var remaining: String? = cookieManager.getCookie("https://example.com")
        while (remaining != null && System.currentTimeMillis() < deadline) {
            Thread.sleep(50L)
            remaining = cookieManager.getCookie("https://example.com")
        }
        assertNull("Cookies must be wiped by destroyImmersionWebView", remaining)
    }
}
