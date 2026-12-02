package co.fallsoft.vipi

import java.util.Base64
import org.signal.libsignal.metadata.certificate.CertificateValidator
import org.signal.libsignal.protocol.ecc.ECPublicKey

internal object VipiTrustRoot {
    const val PRODUCTION_PUBLIC_KEY_BASE64 = "BT2UGs9mNAgJidHFqXjfnb1RBBumyZPC8mzDUGCVRdI3"
    @Volatile internal var testExtraPublicKeyBase64: String? = null

    val productionPublicKey: ECPublicKey by lazy {
        ECPublicKey(Base64.getDecoder().decode(PRODUCTION_PUBLIC_KEY_BASE64))
    }

    fun defaultTrustRoots(): List<ECPublicKey> {
        if (BuildConfig.DEBUG) {
            val extra = testExtraPublicKeyBase64 ?: System.getenv("VIPI_TEST_TRUST_ROOT_PUBLIC_KEY")
            if (!extra.isNullOrBlank()) {
                return listOf(productionPublicKey, ECPublicKey(Base64.getDecoder().decode(extra)))
            }
        }
        return listOf(productionPublicKey)
    }

    fun validator(roots: List<ECPublicKey> = defaultTrustRoots()): CertificateValidator =
        CertificateValidator(roots)
}
