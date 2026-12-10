package co.fallsoft.vipi.immersion

import androidx.annotation.Keep

/*
 * BergamotNative — JNI bridge to Mozilla's vendored Bergamot C++ translation engine.
 *
 * Ownership: Loads libvipi_bergamot.so and exposes raw handle-based model lifecycle and UTF-8
 * translation entrypoints for higher-level offline translation orchestration.
 * Threading/persistence: Handle registry and BlockingService synchronization are enforced in
 * bergamot_jni.cpp; UTF-8 ByteArrays avoid JNI Modified UTF-8 corruption of 4-byte code points.
 * Security/failure invariants: 100% offline in-process inference; 32-bit ABIs ship a stub where
 * nativeIsSupported() returns false so zero Play Store devices are dropped.
 */
@Keep
internal object BergamotNative {
    init {
        System.loadLibrary("vipi_bergamot")
    }

    @JvmStatic external fun nativeIsSupported(): Boolean

    @JvmStatic external fun nativeCreateModel(configYaml: String): Long

    @JvmStatic external fun nativeTranslate(handle: Long, text: ByteArray): ByteArray?

    @JvmStatic external fun nativeDestroyModel(handle: Long)
}
