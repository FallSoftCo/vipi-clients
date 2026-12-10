package co.fallsoft.vipi.immersion

import android.os.Process
import androidx.annotation.Keep

/*
 * BergamotNative — JNI bridge to Mozilla's vendored Bergamot C++ translation engine.
 *
 * Ownership: Lazily loads libvipi_bergamot.so on first native engine check/use (never eagerly on
 * the Main thread during class initialization) and exposes raw handle-based model lifecycle and
 * UTF-8 translation entrypoints for higher-level offline translation orchestration.
 * Threading/persistence: Handle registry and BlockingService synchronization are enforced in
 * bergamot_jni.cpp; UTF-8 ByteArrays avoid JNI Modified UTF-8 corruption of 4-byte code points.
 * Security/failure invariants: 100% offline in-process inference; 32-bit ABIs ship a stub where
 * nativeIsSupported() returns false so zero Play Store devices are dropped.
 */
@Keep
internal object BergamotNative {
    private val libraryLoaded: Boolean by lazy {
        try {
            System.loadLibrary("vipi_bergamot")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    /**
     * Zero-I/O 64-bit ABI capability check matching `bergamot.cmake` (`arm64-v8a` / `x86_64`),
     * avoiding `System.loadLibrary` during static initialization on the Main thread.
     */
    val isAbiSupported: Boolean
        get() = runCatching { Process.is64Bit() }.getOrDefault(false)

    val isAvailable: Boolean
        get() = libraryLoaded && runCatching { nativeIsSupported() }.getOrDefault(false)

    internal fun ensureLibraryLoaded(): Boolean = libraryLoaded

    @JvmStatic external fun nativeIsSupported(): Boolean

    @JvmStatic external fun nativeCreateModel(configYaml: String): Long

    @JvmStatic external fun nativeTranslate(handle: Long, text: ByteArray): ByteArray?

    @JvmStatic external fun nativeDestroyModel(handle: Long)
}
