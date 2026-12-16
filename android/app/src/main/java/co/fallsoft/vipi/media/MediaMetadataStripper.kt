package co.fallsoft.vipi.media

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

internal data class StrippedPhotoResult(
    val width: Int,
    val height: Int,
    val contentType: String,
    val thumbnail: Bitmap,
)

/**
 * Strips EXIF/GPS/XMP/IPTC metadata from photos (baking EXIF orientation into upright pixels) and
 * remuxes MP4/QuickTime videos & voice recordings via [MediaMuxer] without `udta`/`meta`/location
 * atoms before [MediaCryptography.seal].
 */
internal object MediaMetadataStripper {
    private const val MAX_PHOTO_DIMENSION = 4096
    private const val PHOTO_JPEG_QUALITY = 88
    private const val THUMBNAIL_MAX_DIMENSION = 256
    private const val INITIAL_MUX_BUFFER_BYTES = 512 * 1024
    private const val MAX_MUX_BUFFER_BYTES = 4 * 1024 * 1024

    fun sanitizedFilename(kind: AttachmentKind): String =
        when (kind) {
            AttachmentKind.PHOTO -> "photo.jpg"
            AttachmentKind.VIDEO -> "video.mp4"
            AttachmentKind.VOICE -> "voice.m4a"
            AttachmentKind.FILE -> "attachment.bin"
        }

    fun copyBoundedToTempFile(
        input: InputStream,
        output: File,
        maxBytes: Long = MediaCryptography.MAX_BYTES,
        checkCancelled: () -> Unit = {},
    ): Long {
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        FileOutputStream(output).use { out ->
            while (true) {
                checkCancelled()
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                require(total <= maxBytes) { "Attachment exceeds maximum allowed size" }
                out.write(buffer, 0, read)
            }
            out.fd.sync()
        }
        require(total > 0L) { "Empty attachment" }
        return total
    }

    /**
     * Decodes [sourceFile] with [ImageDecoder] (automatically applying EXIF orientation into
     * upright pixels), re-encodes to clean EXIF-free JPEG into [outputFile], and creates a 256px
     * upright thumbnail bitmap.
     */
    fun stripPhotoToCleanJpeg(
        sourceFile: File,
        outputFile: File,
        checkCancelled: () -> Unit = {},
    ): StrippedPhotoResult {
        checkCancelled()
        val uprightBitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(sourceFile)) { decoder, info, _ ->
                require(info.mimeType.startsWith("image/")) { "Choose a supported photo" }
                checkPhotoDimensions(info.size.width, info.size.height)
                val maxSide = maxOf(info.size.width, info.size.height)
                if (maxSide > MAX_PHOTO_DIMENSION) {
                    val scale = MAX_PHOTO_DIMENSION.toDouble() / maxSide.toDouble()
                    decoder.setTargetSize(
                        maxOf(1, (info.size.width * scale).roundToInt()),
                        maxOf(1, (info.size.height * scale).roundToInt()),
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        try {
            checkCancelled()
            val width = uprightBitmap.width
            val height = uprightBitmap.height
            checkPhotoDimensions(width, height)
            FileOutputStream(outputFile).use { out ->
                require(
                    uprightBitmap.compress(Bitmap.CompressFormat.JPEG, PHOTO_JPEG_QUALITY, out)
                ) {
                    "Failed to encode sanitized photo"
                }
                out.fd.sync()
            }
            require(outputFile.length() in 1..MediaCryptography.MAX_BYTES) {
                "Sanitized photo exceeds maximum allowed size"
            }
            val thumbRatio =
                minOf(
                    1.0,
                    THUMBNAIL_MAX_DIMENSION.toDouble() / width.toDouble(),
                    THUMBNAIL_MAX_DIMENSION.toDouble() / height.toDouble(),
                )
            val thumbW = maxOf(1, (width * thumbRatio).roundToInt())
            val thumbH = maxOf(1, (height * thumbRatio).roundToInt())
            val thumbnail =
                if (thumbW == width && thumbH == height) {
                    uprightBitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    Bitmap.createScaledBitmap(uprightBitmap, thumbW, thumbH, true)
                }
            return StrippedPhotoResult(
                width = width,
                height = height,
                contentType = "image/jpeg",
                thumbnail = thumbnail,
            )
        } finally {
            uprightBitmap.recycle()
        }
    }

    /**
     * Remuxes only video and audio tracks from [sourceFile] into a fresh MPEG-4 container at
     * [outputFile] via [MediaMuxer], stripping location, `udta`, `meta`, and any non-media metadata
     * tracks while preserving upright display rotation.
     */
    fun remuxVideoStripMetadata(
        sourceFile: File,
        outputFile: File,
        rotationDegrees: Int,
        checkCancelled: () -> Unit = {},
    ) {
        remuxMediaTracks(
            sourceFile = sourceFile,
            outputFile = outputFile,
            allowVideo = true,
            allowAudio = true,
            rotationDegrees = normalizeRotation(rotationDegrees),
            checkCancelled = checkCancelled,
        )
    }

    /**
     * Remuxes only audio tracks from an MP4/M4A voice recording into [outputFile], stripping
     * container metadata/location atoms.
     */
    fun remuxAudioStripMetadata(
        sourceFile: File,
        outputFile: File,
        checkCancelled: () -> Unit = {},
    ) {
        remuxMediaTracks(
            sourceFile = sourceFile,
            outputFile = outputFile,
            allowVideo = false,
            allowAudio = true,
            rotationDegrees = 0,
            checkCancelled = checkCancelled,
        )
    }

    private fun normalizeRotation(degrees: Int): Int =
        when (((degrees % 360) + 360) % 360) {
            90 -> 90
            180 -> 180
            270 -> 270
            else -> 0
        }

    private fun remuxMediaTracks(
        sourceFile: File,
        outputFile: File,
        allowVideo: Boolean,
        allowAudio: Boolean,
        rotationDegrees: Int,
        checkCancelled: () -> Unit,
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            extractor.setDataSource(sourceFile.path)
            val trackMap = LinkedHashMap<Int, Int>()
            var hasVideoTrack = false
            var hasAudioTrack = false
            var maxBufferSize = INITIAL_MUX_BUFFER_BYTES
            val mux = MediaMuxer(outputFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            if (allowVideo && rotationDegrees != 0) {
                mux.setOrientationHint(rotationDegrees)
            }
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                val isVideo = mime.startsWith("video/")
                val isAudio = mime.startsWith("audio/")
                if ((isVideo && allowVideo) || (isAudio && allowAudio)) {
                    val dstTrack = mux.addTrack(format)
                    trackMap[i] = dstTrack
                    extractor.selectTrack(i)
                    if (isVideo) hasVideoTrack = true
                    if (isAudio) hasAudioTrack = true
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        val trackMax = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                        if (trackMax in (maxBufferSize + 1)..MAX_MUX_BUFFER_BYTES) {
                            maxBufferSize = trackMax
                        }
                    }
                }
            }
            require(
                trackMap.isNotEmpty() &&
                    (!allowVideo || hasVideoTrack) &&
                    (allowVideo || hasAudioTrack)
            ) {
                if (allowVideo) "Choose a supported video" else "Choose a supported voice recording"
            }
            mux.start()
            muxerStarted = true
            var buffer = ByteBuffer.allocate(maxBufferSize)
            val info = MediaCodec.BufferInfo()
            while (true) {
                checkCancelled()
                val srcTrack = extractor.sampleTrackIndex
                if (srcTrack < 0) break
                val dstTrack = trackMap[srcTrack]
                if (dstTrack == null) {
                    extractor.advance()
                    continue
                }
                val expectedSize = extractor.sampleSize
                if (expectedSize > buffer.capacity() && expectedSize <= MAX_MUX_BUFFER_BYTES) {
                    buffer = ByteBuffer.allocate(expectedSize.toInt())
                }
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                info.flags = mapExtractorFlagsToCodecFlags(extractor.sampleFlags)
                mux.writeSampleData(dstTrack, buffer, info)
                extractor.advance()
            }
            mux.stop()
            muxerStarted = false
            require(outputFile.length() in 1..MediaCryptography.MAX_BYTES) {
                "Sanitized media exceeds maximum allowed size"
            }
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun mapExtractorFlagsToCodecFlags(sampleFlags: Int): Int {
        var codecFlags = 0
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }
}
