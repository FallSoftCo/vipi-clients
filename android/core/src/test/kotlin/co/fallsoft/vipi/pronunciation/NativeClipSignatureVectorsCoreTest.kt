package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NativeClipSignatureVectorsCoreTest {
    private fun loadRoot(): Map<String, CollabJsonValue> {
        val candidates =
            listOf(
                File("../../qa/protocol/native-clip-signature-v1.json"),
                File("../qa/protocol/native-clip-signature-v1.json"),
                File("qa/protocol/native-clip-signature-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/native-clip-signature-v1.json")
        return (CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as CollabJsonValue.Obj).entries
    }

    private fun CollabJsonValue.asObj(): Map<String, CollabJsonValue> =
        (this as CollabJsonValue.Obj).entries

    private fun CollabJsonValue.asArr(): List<CollabJsonValue> = (this as CollabJsonValue.Arr).items

    private fun CollabJsonValue.asStr(): String = (this as CollabJsonValue.Str).value

    private fun CollabJsonValue.asLong(): Long = requireNotNull(asLongOrNull())

    private fun CollabJsonValue.asInt(): Int = asLong().toInt()

    private fun CollabJsonValue.asDouble(): Double =
        when (this) {
            is CollabJsonValue.DoubleNum -> value
            is CollabJsonValue.IntNum -> value.toDouble()
            else -> error("Expected numeric JSON value")
        }

    private fun CollabJsonValue.asBool(): Boolean = (this as CollabJsonValue.Bool).value

    @Test
    fun validAndInvalidSignatureVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        val valid = root.getValue("valid_signatures").asArr()
        assertEquals(3, valid.size)
        for (raw in valid) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val sig = NativeClipSignatureCore.decodeValidated(v.getValue("wire_json").asStr())
            assertNotNull(name, sig)
            sig!!
            assertEquals(name, v.getValue("expected_language").asStr(), sig.language)
            assertEquals(name, v.getValue("expected_dialect").asStr(), sig.dialect)
            assertEquals(name, v.getValue("expected_phone_count").asInt(), sig.ipaTokens.size)
            assertEquals(name, v.getValue("expected_has_creaky").asBool(), sig.hasCreakyPhonation)
            assertEquals(name, v.getValue("expected_has_breathy").asBool(), sig.hasBreathyPhonation)
        }

        val invalid = root.getValue("invalid_signatures").asArr()
        assertEquals(5, invalid.size)
        for (raw in invalid) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            assertNull(
                name,
                NativeClipSignatureCore.decodeValidated(v.getValue("wire_json").asStr()),
            )
        }
    }

    @Test
    fun calibrationLifecycleAndEvictionVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        assertFalse(NativeClipSignatureCore.CONSUMES_IMMERSION_QUOTA)

        for (raw in root.getValue("calibration_vectors").asArr()) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val learner = v.getValue("learner_lp").asDouble()
            val native = v.getValue("native_lp").asDouble()
            val tol = v.getValue("tolerance").asDouble()
            assertEquals(
                name,
                v.getValue("expected_margin").asDouble(),
                NativeClipSignatureCore.calibratedMargin(learner, native, tol),
                1e-6,
            )
            assertEquals(
                name,
                v.getValue("expected_passes").asBool(),
                NativeClipSignatureCore.passesCalibratedPhone(learner, native, tol),
            )
        }

        for (raw in root.getValue("lifecycle_vectors").asArr()) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            assertEquals(
                name,
                v.getValue("expected_allow").asBool(),
                NativeClipSignatureCore.shouldAllowModelLoad(
                    isNotificationServiceExtension = v.getValue("is_nse").asBool(),
                    packInstalled = v.getValue("installed").asBool(),
                    sha256Verified = v.getValue("sha_verified").asBool(),
                ),
            )
        }

        for (raw in root.getValue("eviction_vectors").asArr()) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            assertEquals(
                name,
                v.getValue("expected_evict").asBool(),
                NativeClipSignatureCore.shouldEvictIdleSession(
                    lastUsedAtMs = v.getValue("last_used_ms").asLong(),
                    nowMs = v.getValue("now_ms").asLong(),
                    idleTimeoutMs = v.getValue("timeout_ms").asLong(),
                ),
            )
        }
    }
}
