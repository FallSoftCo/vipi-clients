package co.fallsoft.vipi.speech

import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** UTF-16 character range and PCM frame offset emitted by a speech synthesizer. */
data class SpeechMark(
    val start: Int,
    val end: Int,
    val frame: Int,
    val synthetic: Boolean = false,
)

/**
 * Uncompressed PCM16 audio container with optional private `vwr1` word-timing RIFF chunk. Bounded
 * to 32 MiB and 8–96 kHz mono/stereo so malformed caches fail closed before allocation.
 */
data class PcmWave(
    val sampleRate: Int,
    val channels: Int,
    val samples: ByteArray,
    val marks: List<SpeechMark> = emptyList(),
) {
    val durationMs
        get() = samples.size * 1000.0 / (sampleRate * channels * 2)

    fun write(file: File) {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        // An optional private RIFF chunk stores offsets only, atomically with its PCM.
        val cues =
            ByteBuffer.allocate(if (marks.isEmpty()) 0 else 8 + marks.size * 12)
                .order(ByteOrder.LITTLE_ENDIAN)
        if (marks.isNotEmpty()) {
            cues.put("vwr1".toByteArray()).putInt(marks.size * 12)
            marks.forEach { cues.putInt(it.start).putInt(it.end).putInt(it.frame) }
        }
        header
            .put("RIFF".toByteArray())
            .putInt(36 + samples.size + cues.capacity())
            .put("WAVEfmt ".toByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(channels.toShort())
            .putInt(sampleRate)
            .putInt(sampleRate * channels * 2)
            .putShort((channels * 2).toShort())
            .putShort(16)
            .put("data".toByteArray())
            .putInt(samples.size)
        val parent = file.absoluteFile.parentFile ?: File(".")
        if (!parent.isDirectory) {
            check(parent.mkdirs() || parent.isDirectory) { "PCM cache directory unavailable" }
        }
        val temp = File.createTempFile("pcm-", ".tmp", parent)
        var moved = false
        try {
            FileOutputStream(temp).use { out ->
                out.write(header.array())
                out.write(samples)
                out.write(cues.array())
                out.flush()
                out.fd.sync()
            }
            replaceAtomically(temp, file)
            moved = true
        } finally {
            if (!moved) temp.delete()
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PcmWave) return false
        return sampleRate == other.sampleRate &&
            channels == other.channels &&
            samples.contentEquals(other.samples) &&
            marks == other.marks
    }

    override fun hashCode(): Int {
        var result = sampleRate
        result = 31 * result + channels
        result = 31 * result + samples.contentHashCode()
        result = 31 * result + marks.hashCode()
        return result
    }

    companion object {
        fun replaceAtomically(source: File, target: File) {
            try {
                Files.move(
                    source.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    source.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        }

        fun read(file: File): PcmWave {
            val fileSize =
                try {
                    Files.size(file.toPath())
                } catch (_: java.nio.file.NoSuchFileException) {
                    throw FileNotFoundException(file.path)
                }
            require(fileSize in 44..33_554_432)
            val bytes = file.readBytes()
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE")
            val marks = mutableListOf<SpeechMark>()
            var offset = 12
            var rate = 0
            var channels = 0
            var data: ByteArray? = null
            while (offset + 8 <= bytes.size) {
                val kind = String(bytes, offset, 4)
                val size = b.getInt(offset + 4)
                require(size >= 0 && size <= bytes.size - offset - 8)
                if (kind == "fmt ") {
                    require(
                        size >= 16 &&
                            b.getShort(offset + 8).toInt() == 1 &&
                            b.getShort(offset + 22).toInt() == 16
                    )
                    channels = b.getShort(offset + 10).toInt()
                    rate = b.getInt(offset + 12)
                    require(channels in 1..2 && rate in 8_000..96_000)
                } else if (kind == "data") data = bytes.copyOfRange(offset + 8, offset + 8 + size)
                else if (kind == "vwr1" && size % 12 == 0 && size <= 12 * 65_536) {
                    for (at in offset + 8 until offset + 8 + size step 12) marks +=
                        SpeechMark(b.getInt(at), b.getInt(at + 4), b.getInt(at + 8))
                }
                offset += 8 + size + size % 2
            }
            require(
                rate > 0 &&
                    channels > 0 &&
                    data != null &&
                    data.isNotEmpty() &&
                    data.size % (channels * 2) == 0
            )
            return PcmWave(rate, channels, data, marks)
        }
    }
}
