package co.fallsoft.vipi.immersion

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Normalized `0..1000` 2D point in top-left image coordinates. */
data class NormPoint(val x: Float, val y: Float)

/**
 * Oriented quadrilateral bounding a recognized OCR text line in `0..1000` top-left image
 * coordinates. Preserves perspective tilt on angled street signs where axis-aligned boxes inflate
 * and overlap adjacent lines.
 */
data class OcrQuad(
    val topLeft: NormPoint,
    val topRight: NormPoint,
    val bottomRight: NormPoint,
    val bottomLeft: NormPoint,
) {
    val lineWidth: Float
        get() = hypot(topRight.x - topLeft.x, topRight.y - topLeft.y)

    val lineHeight: Float
        get() = hypot(bottomLeft.x - topLeft.x, bottomLeft.y - topLeft.y).coerceAtLeast(1f)

    val center: NormPoint
        get() =
            NormPoint(
                x = (topLeft.x + topRight.x + bottomRight.x + bottomLeft.x) * 0.25f,
                y = (topLeft.y + topRight.y + bottomRight.y + bottomLeft.y) * 0.25f,
            )

    /** Baseline tilt angle in degrees (`0` = horizontal, negative = tilted upward-right). */
    val tiltAngleDegrees: Float
        get() =
            Math.toDegrees(
                    atan2((topRight.y - topLeft.y).toDouble(), (topRight.x - topLeft.x).toDouble())
                )
                .toFloat()

    val axisAlignedBounds: PhotoVisionBox
        get() {
            val minX = minOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
            val maxX = maxOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
            val minY = minOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
            val maxY = maxOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
            val ix1 = minX.roundToInt().coerceIn(0, 999)
            val iy1 = minY.roundToInt().coerceIn(0, 999)
            val ix2 = maxX.roundToInt().coerceIn(ix1 + 1, 1000)
            val iy2 = maxY.roundToInt().coerceIn(iy1 + 1, 1000)
            return PhotoVisionBox(x1 = ix1, y1 = iy1, x2 = ix2, y2 = iy2)
        }

    /**
     * Computes signed vertical gap along this line's normal vector (`> 0` means separated below, `<
     * 0` means true vertical overlap). Eliminates false overlaps on tilted signs.
     */
    fun perpendicularGapTo(other: OcrQuad): Float {
        val len = lineWidth.coerceAtLeast(1e-3f)
        val ux = (topRight.x - topLeft.x) / len
        val uy = (topRight.y - topLeft.y) / len
        val nx = -uy
        val ny = ux
        val selfProj =
            listOf(topLeft, topRight, bottomRight, bottomLeft).map { it.x * nx + it.y * ny }
        val otherProj =
            listOf(other.topLeft, other.topRight, other.bottomRight, other.bottomLeft).map {
                it.x * nx + it.y * ny
            }
        val selfMax = selfProj.maxOrNull() ?: 0f
        val otherMin = otherProj.minOrNull() ?: 0f
        return otherMin - selfMax
    }

    companion object {
        fun fromAxisAligned(x1: Float, y1: Float, x2: Float, y2: Float): OcrQuad {
            val left = x1.coerceIn(0f, 999f)
            val top = y1.coerceIn(0f, 999f)
            val right = max(left + 1f, x2.coerceIn(1f, 1000f))
            val bottom = max(top + 1f, y2.coerceIn(1f, 1000f))
            return OcrQuad(
                topLeft = NormPoint(left, top),
                topRight = NormPoint(right, top),
                bottomRight = NormPoint(right, bottom),
                bottomLeft = NormPoint(left, bottom),
            )
        }

        /**
         * Builds a normalized `0..1000` [OcrQuad] from 4 clockwise pixel corners (`[TL, TR, BR,
         * BL]`) emitted by ML Kit `Text.Line.cornerPoints`, falling back to axis-aligned pixel
         * bounding-box edges when corner points are missing or malformed.
         */
        fun fromPixelGeometry(
            cornerPoints: List<Pair<Float, Float>>?,
            fallbackBounds: FloatArray?,
            imageWidth: Int,
            imageHeight: Int,
        ): OcrQuad? {
            if (imageWidth <= 0 || imageHeight <= 0) return null
            val scaleX = 1000f / imageWidth.toFloat()
            val scaleY = 1000f / imageHeight.toFloat()
            if (cornerPoints != null && cornerPoints.size == 4) {
                val pts = cornerPoints.map { (px, py) ->
                    NormPoint(
                        x = (px * scaleX).coerceIn(0f, 1000f),
                        y = (py * scaleY).coerceIn(0f, 1000f),
                    )
                }
                val quad = OcrQuad(pts[0], pts[1], pts[2], pts[3])
                if (quad.lineWidth >= 1f && quad.lineHeight >= 1f) {
                    return quad
                }
            }
            if (fallbackBounds != null && fallbackBounds.size == 4) {
                val x1 = (fallbackBounds[0] * scaleX).coerceIn(0f, 999f)
                val y1 = (fallbackBounds[1] * scaleY).coerceIn(0f, 999f)
                val x2 = (fallbackBounds[2] * scaleX).coerceIn(0f, 1000f)
                val y2 = (fallbackBounds[3] * scaleY).coerceIn(0f, 1000f)
                if (x2 > x1 && y2 > y1) {
                    return fromAxisAligned(x1, y1, x2, y2)
                }
            }
            return null
        }
    }
}

enum class OcrTextRole {
    CONTENT,
    PRICE_OR_NUMBER,
    CHROME_METADATA,
}

data class OcrLineInput(
    val id: String,
    val text: String,
    val confidence: Float,
    val quad: OcrQuad,
    val script: String? = null,
) {
    val box: PhotoVisionBox
        get() = quad.axisAlignedBounds
}

data class MergedOcrBlock(
    val id: String,
    val text: String,
    val role: OcrTextRole,
    val lineCount: Int,
    val confidence: Float,
    val quad: OcrQuad,
    val bounds: PhotoVisionBox,
    val averageLineHeightNorm: Float,
    val script: String? = null,
)

data class BackgroundSampleStats(
    val medianRgb: Int,
    val medianLuminance: Float,
    val luminanceStdDev: Float,
    val luminanceIqr: Float,
    val luminanceRange: Float,
) {
    val isHeterogeneous: Boolean
        get() = luminanceStdDev > 0.12f || (luminanceIqr > 0.14f && luminanceRange > 0.40f)
}

enum class OverlayRenderStyle {
    IN_PLACE_MATCHED_CARD,
    FROSTED_TRANSLUCENT_PILL,
    MINIMAL_OUTLINE_OR_PEEK,
}

data class OverlayAppearance(
    val style: OverlayRenderStyle,
    val backdropArgb: Int,
    val inkArgb: Int,
    val contrastRatio: Float,
)

enum class ExpansionFitStatus {
    FITS_INLINE,
    SHRUNK_TO_FIT,
    WRAPPED_IN_SLACK,
    OVERFLOW_COLLISION,
}

data class ExpansionFitResult(
    val blockId: String,
    val status: ExpansionFitStatus,
    val fontScale: Float,
    val renderedLines: Int,
    val availableWidthNorm: Float,
    val availableHeightNorm: Float,
    val requiredWidthAtUnity: Float,
    val readableOnScreen: Boolean,
)

enum class PhotoSceneMode {
    TEXT_DOCUMENT_OR_SCREENSHOT,
    MEME_OR_CAPTIONED_PHOTO,
    MIXED_PHOTO,
    OBJECT_ONLY,
}

/**
 * Scene-routed presentation strategy for on-demand photo text immersion:
 * - [INLINE_OVERLAY]: Clean screenshots, simple signs, and readable mixed-photo labels rendered as
 *   oriented `OcrQuad` matched-backdrop cards.
 * - [SHEET]: Dense menus or overflowing documents rendered with subtle photo outlines + a calm
 *   reading-order "Translated text" modal sheet (zero overlapping text).
 * - [PEEK_CAPTION]: Busy memes / heterogeneous photos rendered as a translucent bottom caption /
 *   tap-to-peek card without painting opaque patches over the image.
 */
enum class PhotoTextPresentationMode {
    INLINE_OVERLAY,
    SHEET,
    PEEK_CAPTION,
}

/** Play Services ML Kit Text Recognition v2 script modules supported on Android. */
enum class MlKitOcrScript(val code: String, val manifestModule: String) {
    LATIN("Latn", "ocr"),
    CHINESE("Hans", "ocr_chinese"),
    JAPANESE("Jpan", "ocr_japanese"),
    KOREAN("Kore", "ocr_korean"),
    DEVANAGARI("Deva", "ocr_devanagari"),
}

enum class OcrScriptSupportLevel {
    FULL,
    PARTIAL,
    UNSUPPORTED,
}

data class OcrLanguagePairSupport(
    val level: OcrScriptSupportLevel,
    val scriptsToTry: List<MlKitOcrScript>,
    val unsupportedLanguages: List<String>,
)

data class PhotoTextScenePlan(
    val sceneMode: PhotoSceneMode,
    val presentationMode: PhotoTextPresentationMode,
    val contentBlocks: List<MergedOcrBlock>,
    val fitsByBlockId: Map<String, ExpansionFitResult>,
    val appearancesByBlockId: Map<String, OverlayAppearance>,
    val overflowCount: Int,
    val unreadableCount: Int,
)

data class CoexistencePlan(
    val sceneMode: PhotoSceneMode,
    val keptObjects: List<PhotoVisionTag>,
    val suppressedObjectIds: Set<String>,
    val resolvedPins: List<ResolvedPinLayout>,
    val activeTextBlocks: List<MergedOcrBlock>,
)
