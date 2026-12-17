package co.fallsoft.vipi

import co.fallsoft.vipi.speech.LegacyUpgradeCleanup
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyUpgradeCleanupTest {
    @Test
    fun removesOrphanedEspeakDirectoryAndPreservesActiveNeuralVoices() {
        val root = Files.createTempDirectory("vipi-legacy-cleanup-test").toFile()
        try {
            val espeakDir =
                File(root, "speech/espeak-ng-699e7969-sw/espeak-ng-data").apply {
                    mkdirs()
                }
            File(espeakDir, "sw_dict").writeBytes(ByteArray(2048) { 0x2A })
            File(root, "speech/espeak-ng-699e7969-sw/manifest.json").writeText("{}")

            val neuralVoice = File(root, "speech/neural/es_ES-davefx-medium").apply { mkdirs() }
            val onnxModel =
                File(neuralVoice, "model.onnx").apply { writeBytes(ByteArray(128) { 7 }) }

            val firstRemoved = LegacyUpgradeCleanup.sweepOrphanedEspeakData(root)
            assertEquals(1, firstRemoved)
            assertFalse(File(root, "speech/espeak-ng-699e7969-sw").exists())
            assertTrue("Active neural voice must be preserved", onnxModel.isFile)
            assertEquals(128L, onnxModel.length())

            // Idempotent second run
            assertEquals(0, LegacyUpgradeCleanup.sweepOrphanedEspeakData(root))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun skipsSymlinksAndMissingSpeechDirectorySafely() {
        val root = Files.createTempDirectory("vipi-legacy-cleanup-symlink").toFile()
        val outside = Files.createTempDirectory("vipi-legacy-outside").toFile()
        try {
            assertEquals(0, LegacyUpgradeCleanup.sweepOrphanedEspeakData(root))

            val sentinel = File(outside, "keep.txt").apply { writeText("do-not-delete") }
            val speechDir = File(root, "speech").apply { mkdirs() }
            val link = File(speechDir, "espeak-ng-symlink")
            Files.createSymbolicLink(link.toPath(), outside.toPath())

            assertEquals(0, LegacyUpgradeCleanup.sweepOrphanedEspeakData(root))
            assertTrue("Target outside sandbox must never be deleted via symlink", sentinel.isFile)
        } finally {
            root.deleteRecursively()
            outside.deleteRecursively()
        }
    }
}
