package co.fallsoft.vipi.app

import android.os.StrictMode
import android.os.strictmode.Violation
import android.util.Log
import co.fallsoft.vipi.BuildConfig
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/**
 * Debug/test-only [StrictMode] thread guard using `penaltyListener` (never crashing release
 * builds). Records main-thread disk, network, and custom slow-call violations originating from app
 * frames while allowlisting known vendor/OS startup frames.
 */
internal object StrictModeGuard {
    private const val TAG = "VipiStrictMode"
    private const val MAX_RECORDED_VIOLATIONS = 64
    private const val APP_FRAME_PREFIX = "co.fallsoft.vipi."

    // Minimal documented allowlist for third-party / framework frames that perform unavoidable
    // one-time startup reads on Main without any app-code alternative.
    private val VENDOR_ALLOWLIST_PREFIXES =
        listOf(
            "com.google.firebase.",
            "com.google.android.gms.",
            "androidx.work.",
            "android.app.SharedPreferencesImpl",
            "android.content.res.AssetManager",
            "dalvik.system.DexFile",
            "android.graphics.Typeface",
            "android.webkit.",
            "org.chromium.",
        )

    private val listenerExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "vipi-strictmode").apply { isDaemon = true }
        }
    }

    private val recordedViolations = ConcurrentLinkedQueue<String>()

    @Volatile private var installed = false

    fun installIfDebug() {
        if (!BuildConfig.DEBUG || installed) return
        installed = true
        val policy =
            StrictMode.ThreadPolicy.Builder()
                .detectNetwork()
                .detectDiskReads()
                .detectDiskWrites()
                .detectCustomSlowCalls()
                .penaltyListener(listenerExecutor) { violation -> handleViolation(violation) }
                .build()
        StrictMode.setThreadPolicy(policy)
    }

    internal fun shouldRecord(frames: List<String>): Boolean {
        val hasAppFrame = frames.any { it.startsWith(APP_FRAME_PREFIX) }
        if (!hasAppFrame) return false
        val firstRelevant =
            frames.firstOrNull { frame ->
                frame.startsWith(APP_FRAME_PREFIX) ||
                    VENDOR_ALLOWLIST_PREFIXES.any { frame.startsWith(it) }
            } ?: return true
        return !VENDOR_ALLOWLIST_PREFIXES.any { firstRelevant.startsWith(it) }
    }

    private fun handleViolation(violation: Violation) {
        val frames = violation.stackTrace.map { "${it.className}.${it.methodName}" }
        if (!shouldRecord(frames)) return
        val topAppFrame = frames.firstOrNull { it.startsWith(APP_FRAME_PREFIX) } ?: "unknown"
        val entry =
            "${violation.javaClass.simpleName}: ${violation.message.orEmpty()} @ $topAppFrame"
        recordedViolations.add(entry)
        while (recordedViolations.size > MAX_RECORDED_VIOLATIONS) {
            recordedViolations.poll()
        }
        Log.w(TAG, entry)
    }

    fun recentViolations(): List<String> = recordedViolations.toList()

    fun clearForTests() {
        recordedViolations.clear()
    }
}
