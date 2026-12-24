package co.fallsoft.vipi.immersion

import java.io.ByteArrayOutputStream
import kotlin.math.pow

internal data class OggOpusHeader(
    val version: Int,
    val channelCount: Int,
    val preSkip: Int,
    val inputSampleRate: Long,
    val outputGainQ8: Short,
    val channelMappingFamily: Int,
) {
    val outputGainLinear: Double
        get() =
            if (outputGainQ8 == 0.toShort()) {
                1.0
            } else {
                10.0.pow(outputGainQ8.toDouble() / (20.0 * 256.0))
            }
}

internal data class OggOpusPacketStream(
    val header: OggOpusHeader,
    val packets: List<ByteArray>,
    val packetSamples48k: IntArray,
    val finalGranulePosition: Long?,
)

/**
 * Pure-Kotlin RFC 3533 / RFC 7845 bounds-checked Ogg Opus container demuxer. Mirrors iOS
 * `OggOpusPacketReader` so Android decodes raw Opus packets directly through a warm `MediaCodec`
 * with zero `MediaExtractor` Binder IPC or `/dev/ashmem` allocation per clip.
 */
internal object OggOpusPacketReader {
    const val MAX_PACKET_BYTES = 65_536
    const val MAX_AUDIO_PACKETS = 1_000
    const val MAX_PAGE_COUNT = 512

    private const val OGG_HEADER_BYTES = 27
    private const val FLAG_CONTINUATION = 0x01
    private const val FLAG_END_OF_STREAM = 0x04

    private val OGGS_MAGIC = byteArrayOf(0x4F, 0x67, 0x67, 0x53) // "OggS"
    private val OPUS_HEAD_MAGIC =
        byteArrayOf(0x4F, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64) // "OpusHead"
    private val OPUS_TAGS_MAGIC =
        byteArrayOf(0x4F, 0x70, 0x75, 0x73, 0x54, 0x61, 0x67, 0x73) // "OpusTags"

    private class ParseState {
        var expectedSerial: Int? = null
        val currentPacket = ByteArrayOutputStream(256)
        var opusHeader: OggOpusHeader? = null
        var sawOpusTags = false
        val audioPackets = ArrayList<ByteArray>(32)
        var finalGranulePosition: Long? = null
    }

    private data class PageCursor(val nextOffset: Int, val isEos: Boolean)

    fun parse(bytes: ByteArray, offset: Int, length: Int): OggOpusPacketStream {
        OggOpusDecoder.validateCompressedInput(bytes, offset, length)
        val end = offset + length
        var cursor = offset
        var pageCount = 0
        val state = ParseState()

        while (cursor < end) {
            pageCount++
            if (pageCount > MAX_PAGE_COUNT) {
                throw OggOpusDecodeException("Ogg Opus container exceeds $MAX_PAGE_COUNT pages")
            }
            val next = parsePage(bytes, cursor, end, state)
            cursor = next.nextOffset
            if (next.isEos) break
        }

        val header = state.opusHeader ?: throw OggOpusDecodeException("Missing OpusHead packet")
        if (!state.sawOpusTags) throw OggOpusDecodeException("Missing OpusTags packet")
        if (state.audioPackets.isEmpty()) {
            throw OggOpusDecodeException("Ogg Opus container contains zero audio packets")
        }

        val packetSamples = computeAndValidatePacketSamples(state.audioPackets, header.preSkip)
        return OggOpusPacketStream(
            header = header,
            packets = state.audioPackets,
            packetSamples48k = packetSamples,
            finalGranulePosition = state.finalGranulePosition,
        )
    }

    private fun parsePage(bytes: ByteArray, cursor: Int, end: Int, state: ParseState): PageCursor {
        if (cursor + OGG_HEADER_BYTES > end) {
            throw OggOpusDecodeException("Truncated Ogg page header")
        }
        for (i in 0 until 4) {
            if (bytes[cursor + i] != OGGS_MAGIC[i]) {
                throw OggOpusDecodeException("Invalid OggS page capture pattern")
            }
        }
        val streamVersion = bytes[cursor + 4].toInt() and 0xFF
        if (streamVersion != 0) {
            throw OggOpusDecodeException("Unsupported Ogg stream version $streamVersion")
        }
        val headerType = bytes[cursor + 5].toInt() and 0xFF
        val isContinuation = (headerType and FLAG_CONTINUATION) != 0
        val isEos = (headerType and FLAG_END_OF_STREAM) != 0
        val granule = readLeI64(bytes, cursor + 6)
        val serial = readLeI32(bytes, cursor + 14)
        val segmentCount = bytes[cursor + 26].toInt() and 0xFF

        validatePageSerialAndContinuation(serial, isContinuation, state)

        val segmentTableStart = cursor + OGG_HEADER_BYTES
        val payloadStart = segmentTableStart + segmentCount
        if (payloadStart > end) {
            throw OggOpusDecodeException("Truncated Ogg segment table")
        }

        var payloadBytes = 0
        for (s in 0 until segmentCount) {
            payloadBytes += bytes[segmentTableStart + s].toInt() and 0xFF
        }
        val pageEnd = payloadStart + payloadBytes
        if (pageEnd > end) {
            throw OggOpusDecodeException("Truncated Ogg page payload")
        }

        val emittedAudio =
            consumePageSegments(bytes, segmentTableStart, segmentCount, payloadStart, state)
        if (emittedAudio && granule > 0L) {
            state.finalGranulePosition = granule
        }
        return PageCursor(nextOffset = pageEnd, isEos = isEos)
    }

    private fun validatePageSerialAndContinuation(
        serial: Int,
        isContinuation: Boolean,
        state: ParseState,
    ) {
        val expected = state.expectedSerial
        if (expected != null) {
            if (serial != expected) {
                throw OggOpusDecodeException("Unexpected Ogg bitstream serial number")
            }
        } else {
            state.expectedSerial = serial
        }
        if (isContinuation == (state.currentPacket.size() == 0)) {
            throw OggOpusDecodeException("Invalid Ogg packet continuation flag")
        }
    }

    private fun consumePageSegments(
        bytes: ByteArray,
        segmentTableStart: Int,
        segmentCount: Int,
        payloadStart: Int,
        state: ParseState,
    ): Boolean {
        var bodyCursor = payloadStart
        var emittedAudio = false
        for (s in 0 until segmentCount) {
            val segLen = bytes[segmentTableStart + s].toInt() and 0xFF
            if (segLen > 0) {
                if (state.currentPacket.size() + segLen > MAX_PACKET_BYTES) {
                    throw OggOpusDecodeException("Ogg Opus packet exceeds $MAX_PACKET_BYTES bytes")
                }
                state.currentPacket.write(bytes, bodyCursor, segLen)
                bodyCursor += segLen
            }
            if (segLen < 255) {
                val completed = state.currentPacket.toByteArray()
                state.currentPacket.reset()
                if (recordCompletedPacket(completed, state)) {
                    emittedAudio = true
                }
            }
        }
        return emittedAudio
    }

    private fun recordCompletedPacket(completed: ByteArray, state: ParseState): Boolean {
        if (state.opusHeader == null) {
            state.opusHeader = parseOpusHead(completed)
            return false
        }
        if (!state.sawOpusTags) {
            validateOpusTags(completed)
            state.sawOpusTags = true
            return false
        }
        if (completed.isEmpty()) return false
        if (state.audioPackets.size >= MAX_AUDIO_PACKETS) {
            throw OggOpusDecodeException("Ogg Opus audio packet count exceeds $MAX_AUDIO_PACKETS")
        }
        state.audioPackets.add(completed)
        return true
    }

    private fun computeAndValidatePacketSamples(
        audioPackets: List<ByteArray>,
        preSkip: Int,
    ): IntArray {
        val packetSamples = IntArray(audioPackets.size)
        var totalFrames48k = 0L
        for (i in audioPackets.indices) {
            val count = packetSampleCount48k(audioPackets[i])
            packetSamples[i] = count
            totalFrames48k += count.toLong()
            val netFrames48k = (totalFrames48k - preSkip.toLong()).coerceAtLeast(0L)
            if (netFrames48k > OggOpusDecoder.MAX_DECODED_SAMPLES.toLong()) {
                throw OggOpusDecodeException(
                    "Opus packet stream exceeds ${OggOpusDecoder.MAX_DECODED_SAMPLES} 48 kHz frames"
                )
            }
        }
        return packetSamples
    }

    /** Exact 48 kHz PCM frame count encoded in one raw Opus packet (RFC 6716 §3.1-3.2). */
    fun packetSampleCount48k(packet: ByteArray): Int {
        if (packet.isEmpty()) throw OggOpusDecodeException("Empty Opus packet")
        val toc = packet[0].toInt() and 0xFF
        val config = toc ushr 3
        val samplesPerFrame =
            when (config) {
                0,
                4,
                8,
                12,
                14,
                18,
                22,
                26,
                30 -> 480 // 10 ms
                1,
                5,
                9,
                13,
                15,
                19,
                23,
                27,
                31 -> 960 // 20 ms
                2,
                6,
                10 -> 1_920 // 40 ms
                3,
                7,
                11 -> 2_880 // 60 ms
                16,
                20,
                24,
                28 -> 120 // 2.5 ms
                17,
                21,
                25,
                29 -> 240 // 5 ms
                else -> throw OggOpusDecodeException("Invalid Opus TOC config $config")
            }

        val frameCount =
            when (toc and 0x03) {
                0 -> 1
                1,
                2 -> 2
                3 -> {
                    if (packet.size < 2) {
                        throw OggOpusDecodeException("Truncated Opus code-3 packet")
                    }
                    val m = packet[1].toInt() and 0x3F
                    if (m !in 1..48) {
                        throw OggOpusDecodeException("Invalid Opus frame count $m")
                    }
                    m
                }
                else -> throw OggOpusDecodeException("Invalid Opus TOC frame code")
            }

        val total = samplesPerFrame * frameCount
        if (total !in 1..5_760) {
            throw OggOpusDecodeException("Opus packet duration exceeds RFC 6716 120 ms limit")
        }
        return total
    }

    private fun parseOpusHead(packet: ByteArray): OggOpusHeader {
        if (packet.size < 19) throw OggOpusDecodeException("Truncated OpusHead packet")
        for (i in 0 until 8) {
            if (packet[i] != OPUS_HEAD_MAGIC[i]) {
                throw OggOpusDecodeException("Invalid OpusHead magic")
            }
        }
        val version = packet[8].toInt() and 0xFF
        if (version !in 1..15) {
            throw OggOpusDecodeException("Unsupported OpusHead version $version")
        }
        val channelCount = packet[9].toInt() and 0xFF
        if (channelCount !in 1..2) {
            throw OggOpusDecodeException("Unsupported Opus channel count $channelCount")
        }
        val preSkip = readLeU16(packet, 10)
        val inputSampleRate = readLeU32(packet, 12)
        val outputGainQ8 = readLeU16(packet, 16).toShort()
        val mappingFamily = packet[18].toInt() and 0xFF
        if (mappingFamily != 0) {
            throw OggOpusDecodeException("Unsupported Opus channel mapping family $mappingFamily")
        }
        return OggOpusHeader(
            version = version,
            channelCount = channelCount,
            preSkip = preSkip,
            inputSampleRate = inputSampleRate,
            outputGainQ8 = outputGainQ8,
            channelMappingFamily = mappingFamily,
        )
    }

    private fun validateOpusTags(packet: ByteArray) {
        if (packet.size < 8) throw OggOpusDecodeException("Truncated OpusTags packet")
        for (i in 0 until 8) {
            if (packet[i] != OPUS_TAGS_MAGIC[i]) {
                throw OggOpusDecodeException("Invalid OpusTags magic")
            }
        }
    }

    private fun readLeU16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readLeI32(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun readLeU32(bytes: ByteArray, offset: Int): Long =
        readLeI32(bytes, offset).toLong() and 0xFFFF_FFFFL

    private fun readLeI64(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 4].toLong() and 0xFFL) shl 32) or
            ((bytes[offset + 5].toLong() and 0xFFL) shl 40) or
            ((bytes[offset + 6].toLong() and 0xFFL) shl 48) or
            ((bytes[offset + 7].toLong() and 0xFFL) shl 56)
}
