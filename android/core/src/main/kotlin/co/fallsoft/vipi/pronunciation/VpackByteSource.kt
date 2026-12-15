package co.fallsoft.vipi.pronunciation

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Read-only random-access byte source backing [VpackReader] without copying the full pack onto the
 * JVM heap. Implementations must be safe for concurrent read-only access.
 */
interface VpackByteSource {
    val size: Int

    fun getByte(offset: Int): Byte

    fun readBytes(offset: Int, length: Int): ByteArray

    fun readLeU16(offset: Int): Int

    fun readLeI16(offset: Int): Int

    fun readLeU32(offset: Int): Long

    fun readLeU64(offset: Int): ULong

    fun updateCrc32c(crcInit: Int, offset: Int, length: Int): Int
}

/** Zero-copy [VpackByteSource] backed directly by a caller-owned [ByteArray]. */
class ByteArraySource(private val bytes: ByteArray) : VpackByteSource {
    override val size: Int
        get() = bytes.size

    override fun getByte(offset: Int): Byte = bytes[offset]

    override fun readBytes(offset: Int, length: Int): ByteArray {
        if (offset < 0 || length < 0 || offset.toLong() + length.toLong() > bytes.size.toLong()) {
            throw VpackParseException(
                VpackErrorCode.INVALID_CLIP_BOUNDS,
                "Read slice out of bounds: offset=$offset length=$length size=${bytes.size}",
            )
        }
        return if (length == 0) ByteArray(0) else bytes.copyOfRange(offset, offset + length)
    }

    override fun readLeU16(offset: Int): Int = readLeU16(bytes, offset)

    override fun readLeI16(offset: Int): Int = readLeI16(bytes, offset)

    override fun readLeU32(offset: Int): Long = readLeU32(bytes, offset)

    override fun readLeU64(offset: Int): ULong = readLeU64(bytes, offset)

    override fun updateCrc32c(crcInit: Int, offset: Int, length: Int): Int =
        VpackCrc32c.update(crcInit, bytes, offset, length)
}

/**
 * Zero-copy [VpackByteSource] backed by a read-only [ByteBuffer] (such as a `FileChannel.map`
 * `MappedByteBuffer`). Uses absolute-index reads so concurrent lookups never mutate position/limit.
 */
class ByteBufferSource(buffer: ByteBuffer) : VpackByteSource {
    private val view: ByteBuffer = buffer.slice().asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)

    override val size: Int = view.limit()

    override fun getByte(offset: Int): Byte = view.get(offset)

    override fun readBytes(offset: Int, length: Int): ByteArray {
        if (offset < 0 || length < 0 || offset.toLong() + length.toLong() > size.toLong()) {
            throw VpackParseException(
                VpackErrorCode.INVALID_CLIP_BOUNDS,
                "Read slice out of bounds: offset=$offset length=$length size=$size",
            )
        }
        if (length == 0) return ByteArray(0)
        val out = ByteArray(length)
        val dup = view.duplicate()
        dup.position(offset)
        dup.get(out, 0, length)
        return out
    }

    override fun readLeU16(offset: Int): Int = view.getShort(offset).toInt() and 0xFFFF

    override fun readLeI16(offset: Int): Int = view.getShort(offset).toInt()

    override fun readLeU32(offset: Int): Long = view.getInt(offset).toLong() and 0xFFFFFFFFL

    override fun readLeU64(offset: Int): ULong = view.getLong(offset).toULong()

    override fun updateCrc32c(crcInit: Int, offset: Int, length: Int): Int {
        if (length <= 0) return crcInit
        var crc = crcInit
        val dup = view.duplicate()
        dup.position(offset)
        val chunk = ByteArray(minOf(length, 16_384))
        var remaining = length
        while (remaining > 0) {
            val n = minOf(remaining, chunk.size)
            dup.get(chunk, 0, n)
            crc = VpackCrc32c.update(crc, chunk, 0, n)
            remaining -= n
        }
        return crc
    }
}
