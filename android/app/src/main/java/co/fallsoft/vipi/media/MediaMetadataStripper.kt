package co.fallsoft.vipi.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Locale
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
    internal const val MAX_PHOTO_DIMENSION = 2560
    internal const val MAX_PNG_DIMENSION = 2048
    private const val PHOTO_JPEG_QUALITY = 88
    private const val THUMBNAIL_MAX_DIMENSION = 256
    private const val INITIAL_MUX_BUFFER_BYTES = 512 * 1024
    private const val MAX_MUX_BUFFER_BYTES = 16 * 1024 * 1024

    internal fun targetDecodedDimensions(
        width: Int,
        height: Int,
        mimeType: String,
    ): Pair<Int, Int> {
        val cap =
            if (mimeType.equals("image/png", ignoreCase = true)) MAX_PNG_DIMENSION
            else MAX_PHOTO_DIMENSION
        val maxSide = maxOf(width, height)
        if (maxSide <= cap) return width to height
        val scale = cap.toDouble() / maxSide.toDouble()
        return maxOf(1, (width * scale).roundToInt()) to maxOf(1, (height * scale).roundToInt())
    }

    private val MP4_COMPATIBLE_VIDEO_MIMES =
        setOf(
            MediaFormat.MIMETYPE_VIDEO_AVC,
            MediaFormat.MIMETYPE_VIDEO_HEVC,
            MediaFormat.MIMETYPE_VIDEO_MPEG4,
            MediaFormat.MIMETYPE_VIDEO_H263,
        )

    private val MP4_COMPATIBLE_AUDIO_MIMES =
        setOf(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            MediaFormat.MIMETYPE_AUDIO_AMR_NB,
            MediaFormat.MIMETYPE_AUDIO_AMR_WB,
            MediaFormat.MIMETYPE_AUDIO_MPEG,
        )

    internal fun isMp4CompatibleVideoMime(mime: String?): Boolean =
        mime?.lowercase(Locale.ROOT) in MP4_COMPATIBLE_VIDEO_MIMES

    internal fun isMp4CompatibleAudioMime(mime: String?): Boolean =
        mime?.lowercase(Locale.ROOT) in MP4_COMPATIBLE_AUDIO_MIMES

    internal fun displayDimensions(
        encodedWidth: Int,
        encodedHeight: Int,
        rotationDegrees: Int,
    ): Pair<Int, Int> {
        val norm = normalizeRotation(rotationDegrees)
        return if (norm == 90 || norm == 270) {
            encodedHeight to encodedWidth
        } else {
            encodedWidth to encodedHeight
        }
    }

    internal fun flattenAlphaOntoWhiteIfNeeded(source: Bitmap): Bitmap {
        if (!source.hasAlpha()) return source
        val opaque = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(opaque).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, 0f, 0f, null)
        }
        return opaque
    }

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
        require(maxBytes > 0L) { "Maximum allowed size must be positive" }
        var total = 0L
        var zeroReadStreak = 0
        val buffer = ByteArray(64 * 1024)
        var succeeded = false
        try {
            FileOutputStream(output).use { out ->
                while (true) {
                    checkCancelled()
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) {
                        zeroReadStreak++
                        require(zeroReadStreak <= MAX_ZERO_READ_STREAK) {
                            "Attachment stream stalled"
                        }
                        continue
                    }
                    zeroReadStreak = 0
                    require(read.toLong() <= maxBytes - total) {
                        "Attachment exceeds maximum allowed size"
                    }
                    total += read
                    out.write(buffer, 0, read)
                }
                out.fd.sync()
            }
            require(total > 0L) { "Empty attachment" }
            succeeded = true
            return total
        } finally {
            if (!succeeded) {
                output.delete()
            }
        }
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
        MediaContainerBounds.validateImageContainerBounds(
            file = sourceFile,
            maxBytes = AttachmentRepository.RAW_STAGING_MAX_BYTES,
            checkCancelled = checkCancelled,
        )
        val uprightBitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(sourceFile)) { decoder, info, _ ->
                require(info.mimeType.startsWith("image/")) { "Choose a supported photo" }
                checkPhotoDimensions(info.size.width, info.size.height)
                val (targetW, targetH) =
                    targetDecodedDimensions(info.size.width, info.size.height, info.mimeType)
                if (targetW != info.size.width || targetH != info.size.height) {
                    decoder.setTargetSize(targetW, targetH)
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        var flattenedBitmap: Bitmap? = null
        try {
            checkCancelled()
            val width = uprightBitmap.width
            val height = uprightBitmap.height
            checkPhotoDimensions(width, height)
            // Composite transparent PNGs onto opaque white before JPEG encoding so alpha pixels
            // never turn solid black, and recycle the source immediately to avoid dual 4K spikes.
            val jpegSource =
                flattenAlphaOntoWhiteIfNeeded(uprightBitmap).also { flattened ->
                    if (flattened !== uprightBitmap) {
                        flattenedBitmap = flattened
                        uprightBitmap.recycle()
                    }
                }
            FileOutputStream(outputFile).use { out ->
                require(jpegSource.compress(Bitmap.CompressFormat.JPEG, PHOTO_JPEG_QUALITY, out)) {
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
                    jpegSource.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    Bitmap.createScaledBitmap(jpegSource, thumbW, thumbH, true)
                }
            return StrippedPhotoResult(
                width = width,
                height = height,
                contentType = "image/jpeg",
                thumbnail = thumbnail,
            )
        } finally {
            if (flattenedBitmap != null && flattenedBitmap !== uprightBitmap) {
                if (!flattenedBitmap.isRecycled) flattenedBitmap.recycle()
            }
            if (!uprightBitmap.isRecycled) uprightBitmap.recycle()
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

    private data class SelectedMuxTracks(
        val trackMap: Map<Int, Int>,
        val maxBufferSize: Int,
    )

    private const val MAX_ZERO_READ_STREAK = 64

    private fun selectMuxTracks(
        extractor: MediaExtractor,
        mux: MediaMuxer,
        allowVideo: Boolean,
        allowAudio: Boolean,
    ): SelectedMuxTracks {
        val trackCount = extractor.trackCount
        require(trackCount in 0..MediaContainerBounds.MAX_TRACK_COUNT) {
            "Media container has too many tracks"
        }
        val trackMap = LinkedHashMap<Int, Int>()
        var hasVideoTrack = false
        var hasAudioTrack = false
        var maxBufferSize = INITIAL_MUX_BUFFER_BYTES
        for (i in 0 until trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            val isVideo = allowVideo && !hasVideoTrack && isMp4CompatibleVideoMime(mime)
            val isAudio = allowAudio && !hasAudioTrack && isMp4CompatibleAudioMime(mime)
            if (!isVideo && !isAudio) continue
            val dstTrack = runCatching { mux.addTrack(format) }.getOrNull() ?: continue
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
        require(
            trackMap.isNotEmpty() && (!allowVideo || hasVideoTrack) && (allowVideo || hasAudioTrack)
        ) {
            if (allowVideo) "Choose a supported MP4 video" else "Choose a supported voice recording"
        }
        return SelectedMuxTracks(trackMap = trackMap, maxBufferSize = maxBufferSize)
    }

    private fun readSampleWithResizableBuffer(
        extractor: MediaExtractor,
        initialBuffer: ByteBuffer,
    ): Pair<Int, ByteBuffer> {
        var buffer = initialBuffer
        val expectedSize = extractor.sampleSize
        if (expectedSize > MAX_MUX_BUFFER_BYTES.toLong()) {
            throw IllegalArgumentException("Media frame exceeds maximum allowed size")
        }
        if (expectedSize > buffer.capacity().toLong()) {
            buffer = ByteBuffer.allocate(expectedSize.toInt())
        }
        while (true) {
            try {
                return extractor.readSampleData(buffer, 0) to buffer
            } catch (tooSmall: IllegalArgumentException) {
                // Some extractors report sampleSize == -1 and throw IllegalArgumentException
                // when the current buffer is smaller than the keyframe; grow up to cap.
                val currentCap = buffer.capacity()
                if (currentCap >= MAX_MUX_BUFFER_BYTES) throw tooSmall
                buffer = ByteBuffer.allocate(minOf(MAX_MUX_BUFFER_BYTES, currentCap * 2))
            }
        }
    }

    internal data class CopySamplesResult(
        val sampleCount: Int,
        val totalSampleBytes: Long,
        val iterations: Int,
    )

    internal fun copySamplesBounded(
        maxSamples: Int = MediaContainerBounds.MAX_REMUX_SAMPLES,
        maxBytes: Long = MediaCryptography.MAX_BYTES,
        maxIterations: Int = MediaContainerBounds.MAX_REMUX_ITERATIONS,
        maxSingleSampleBytes: Int = MAX_MUX_BUFFER_BYTES,
        checkCancelled: () -> Unit = {},
        currentTrack: () -> Int,
        isSelectedTrack: (Int) -> Boolean,
        sampleSize: () -> Int,
        writeSample: (Int, Int) -> Unit,
        advance: () -> Unit,
    ): CopySamplesResult {
        var sampleCount = 0
        var totalSampleBytes = 0L
        var iterations = 0
        while (true) {
            checkCancelled()
            val srcTrack = currentTrack()
            if (srcTrack < 0) break
            iterations++
            require(iterations <= maxIterations) {
                "Sanitized media exceeds maximum allowed frame iterations"
            }
            if (!isSelectedTrack(srcTrack)) {
                advance()
                continue
            }
            val size = sampleSize()
            if (size < 0) break
            require(size <= maxSingleSampleBytes) { "Media frame exceeds maximum allowed size" }
            sampleCount++
            require(sampleCount <= maxSamples) {
                "Sanitized media exceeds maximum allowed sample count"
            }
            require(size.toLong() <= maxBytes - totalSampleBytes) {
                "Sanitized media exceeds maximum allowed size"
            }
            totalSampleBytes += size.toLong()
            writeSample(srcTrack, size)
            advance()
        }
        return CopySamplesResult(
            sampleCount = sampleCount,
            totalSampleBytes = totalSampleBytes,
            iterations = iterations,
        )
    }

    private fun remuxMediaTracks(
        sourceFile: File,
        outputFile: File,
        allowVideo: Boolean,
        allowAudio: Boolean,
        rotationDegrees: Int,
        checkCancelled: () -> Unit,
    ) {
        MediaContainerBounds.validateIsoBmffBounds(
            file = sourceFile,
            maxBytes = AttachmentRepository.RAW_STAGING_MAX_BYTES,
            checkCancelled = checkCancelled,
        )
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            extractor.setDataSource(sourceFile.path)
            val mux = MediaMuxer(outputFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            if (allowVideo && rotationDegrees != 0) {
                mux.setOrientationHint(rotationDegrees)
            }
            val selected = selectMuxTracks(extractor, mux, allowVideo, allowAudio)
            mux.start()
            muxerStarted = true
            var buffer = ByteBuffer.allocate(selected.maxBufferSize)
            val info = MediaCodec.BufferInfo()
            var pendingSize = -1
            copySamplesBounded(
                checkCancelled = checkCancelled,
                currentTrack = { extractor.sampleTrackIndex },
                isSelectedTrack = { it in selected.trackMap },
                sampleSize = {
                    val (readSize, nextBuffer) = readSampleWithResizableBuffer(extractor, buffer)
                    buffer = nextBuffer
                    pendingSize = readSize
                    readSize
                },
                writeSample = { srcTrack, size ->
                    val dstTrack = checkNotNull(selected.trackMap[srcTrack])
                    check(size == pendingSize)
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                    info.flags = mapExtractorFlagsToCodecFlags(extractor.sampleFlags)
                    mux.writeSampleData(dstTrack, buffer, info)
                },
                advance = { extractor.advance() },
            )
            mux.stop()
            muxerStarted = false
            require(outputFile.length() in 1..MediaCryptography.MAX_BYTES) {
                "Sanitized media exceeds maximum allowed size"
            }
        } catch (error: Throwable) {
            runCatching { outputFile.delete() }
            throw error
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
