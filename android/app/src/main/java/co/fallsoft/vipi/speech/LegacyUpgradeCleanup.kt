package co.fallsoft.vipi.speech

import android.content.Context
import java.io.File
import java.nio.file.Files

/**
 * Removes permanently orphaned on-disk directories left behind by removed pre-v1.1.1 dependencies
 * when upgrading in place from Android 1.1.0 (versionCode 53) or earlier.
 *
 * Specifically deletes `noBackupFilesDir/speech/espeak-ng-*` (~17.6 MB of dead GPLv3 eSpeak NG
 * extracted voice assets that Android never auto-purges) while strictly preserving active Piper
 * neural voice directories (`noBackupFilesDir/speech/neural/`).
 */
internal object LegacyUpgradeCleanup {
    private const val SPEECH_DIR = "speech"
    private const val LEGACY_ESPEAK_PREFIX = "espeak-ng-"

    fun sweepOrphanedEspeakData(context: Context): Int {
        val dir =
            runCatching { context.applicationContext.noBackupFilesDir }.getOrNull() ?: return 0
        return runCatching { sweepOrphanedEspeakData(dir) }.getOrDefault(0)
    }

    internal fun sweepOrphanedEspeakData(noBackupFilesDir: File): Int {
        if (!noBackupFilesDir.exists() || Files.isSymbolicLink(noBackupFilesDir.toPath())) {
            return 0
        }
        val speechRoot = File(noBackupFilesDir, SPEECH_DIR)
        if (!speechRoot.isDirectory || Files.isSymbolicLink(speechRoot.toPath())) {
            return 0
        }
        val children = speechRoot.listFiles() ?: return 0
        var removed = 0
        for (child in children) {
            if (!child.name.startsWith(LEGACY_ESPEAK_PREFIX)) continue
            if (Files.isSymbolicLink(child.toPath())) continue
            if (child.deleteRecursively()) {
                removed++
            }
        }
        return removed
    }
}
