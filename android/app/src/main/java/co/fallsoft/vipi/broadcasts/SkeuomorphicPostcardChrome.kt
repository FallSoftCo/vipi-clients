package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** Parsed circular postmark metadata stamped across the edge of a postcard postage stamp. */
internal data class PostcardPostmark(
    val city: String,
    val localTime: String,
    val stampTintArgb: Long,
) {
    val stampDisplayLine: String
        get() = if (localTime.isBlank()) city else "$city · $localTime"
}

/** Typography layout fitting arbitrary-length city names cleanly inside the circular postmark. */
internal data class PostmarkCityLayout(
    val lines: List<String>,
    val fontSizeSp: Float,
    val letterSpacingSp: Float,
)

/**
 * Viewer-local private 1-to-1 reaction state for postcards.
 *
 * Strictly forbids public aggregate reaction counts (`publicCountsVisible == false`).
 */
internal data class PostcardPrivateReactionState(val selectedGlyph: String? = null) {
    val publicCountsVisible: Boolean = false
    val availableGlyphs: List<String> = listOf("♥", "☕", "🏮")

    fun toggle(glyph: String): PostcardPrivateReactionState {
        if (glyph !in availableGlyphs) return this
        return copy(selectedGlyph = if (selectedGlyph == glyph) null else glyph)
    }
}

/** Theme-aware warm cotton cardstock palette respecting both Light and Dark Mode cleanly. */
internal data class PostcardStationeryPalette(
    val isDark: Boolean,
    val paperTop: Color,
    val paperBottom: Color,
    val borderOuter: Color,
    val borderInner: Color,
    val fiberWarm: Color,
    val fiberHighlight: Color,
    val ink: Color,
    val secondaryInk: Color,
    val ruleLine: Color,
    val postmarkInk: Color,
    val stampPaper: Color,
    val accent: Color,
    val onAccent: Color,
    val airmailCrimson: Color,
    val airmailIndigo: Color,
    val paperBevelHighlight: Color,
    val paperThicknessEdge: Color,
    val stampHaloFill: Color,
    val replyFieldBg: Color,
    val reactionIdleBg: Color,
    val reactionSelectedBg: Color,
    val shadowAmbient: Color,
)

/**
 * Pure skeuomorphic vintage airmail postcard geometry & metadata model: sharp `2.dp` cardstock
 * corners, subtle physical tilt, airmail stripe cadence, cotton fiber seeding, perforated stamp
 * notch positions, wavy cancellation ink paths, and postmark city/clock formatting.
 */
internal object SkeuomorphicPostcardGeometry {
    const val CARD_CORNER_RADIUS_DP = 2f
    const val AIRMAIL_STRIPE_BAND_DP = 4.5f
    const val AIRMAIL_STRIPE_WIDTH_DP = 7.5f
    const val AIRMAIL_STRIPE_GAP_DP = 6.5f
    const val MAX_ORGANIC_TILT_DEGREES = 0.65f

    private val STAMP_TINTS: List<Long> =
        listOf(
            0xFFC4553FL, // Guava terracotta
            0xFF5D7A5EL, // Botanical sage
            0xFF7B4A5EL, // Plum berry
            0xFF516F89L, // Slate cerulean
            0xFFB87F3DL, // Marigold ochre
        )

    private val ORGANIC_TILTS: List<Float> = listOf(-0.6f, 0.48f, -0.42f, 0.56f, -0.52f, 0.38f)

    /** Returns a subtle deterministic resting tilt angle (`~±0.5°`) for a physical postcard. */
    fun resolveOrganicTiltDegrees(seedKey: String): Float {
        val hash = seedKey.fold(23) { acc, ch -> acc * 31 + ch.code }
        return ORGANIC_TILTS[Math.floorMod(hash, ORGANIC_TILTS.size)]
    }

    /** Returns alternating crimson/indigo stripe count spanning a diagonal bounding box. */
    fun computeAirmailStripeCount(
        widthPx: Float,
        heightPx: Float,
        pitchPx: Float,
    ): Int {
        if (!widthPx.isFinite() || !heightPx.isFinite() || !pitchPx.isFinite() || pitchPx <= 1f) {
            return 0
        }
        return (((widthPx + heightPx) / pitchPx).toInt() + 2).coerceIn(2, 240)
    }

    fun parsePostmark(placeClockSubtitle: String, fallbackClock: String = ""): PostcardPostmark {
        val parts = placeClockSubtitle.split('·', ',').map { it.trim() }.filter { it.isNotEmpty() }
        val rawCity =
            parts
                .firstOrNull { !it.matches(Regex("""^\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?$""")) }
                .orEmpty()
                .ifBlank { "HOME" }
        val cleanCity = Floor1ChromePolicy.stripEmbeddedClock(rawCity).uppercase(Locale.US)
        val rawClock = parts.drop(1).firstOrNull { it.contains(':') } ?: fallbackClock.trim()
        val hash = cleanCity.fold(17) { acc, ch -> acc * 31 + ch.code }
        val tint = STAMP_TINTS[Math.floorMod(hash, STAMP_TINTS.size)]
        return PostcardPostmark(
            city = cleanCity,
            localTime = rawClock.take(8),
            stampTintArgb = tint,
        )
    }

    /**
     * Fits short, multi-word, and long city names (e.g. `LAUTERBRUNNEN`, `SAN FRANCISCO`) cleanly
     * inside the postmark ring without mid-word clipping.
     */
    fun layoutPostmarkCity(city: String): PostmarkCityLayout {
        val normalized = city.trim().uppercase(Locale.US).replace(Regex("""\s+"""), " ")
        if (normalized.isEmpty()) return PostmarkCityLayout(listOf("HOME"), 6.4f, 0f)
        val words = normalized.split(' ')
        val lines =
            if (words.size >= 2 && normalized.length > 9) {
                val mid = (normalized.length + 1) / 2
                var bestSplit = 1
                var bestDiff = Int.MAX_VALUE
                for (i in 1 until words.size) {
                    val leftLen = words.subList(0, i).joinToString(" ").length
                    val diff = kotlin.math.abs(leftLen - mid)
                    if (diff < bestDiff) {
                        bestDiff = diff
                        bestSplit = i
                    }
                }
                listOf(
                    words.subList(0, bestSplit).joinToString(" "),
                    words.subList(bestSplit, words.size).joinToString(" "),
                )
            } else {
                listOf(normalized)
            }
        val longest = lines.maxOf { it.length }.coerceAtLeast(1)
        val (fontSizeSp, trackingSp) =
            when {
                longest <= 7 -> 6.4f to 0f
                longest <= 10 -> 5.5f to -0.1f
                else -> (44f / (longest * 0.62f)).coerceIn(4.4f, 5.2f) to -0.18f
            }
        return PostmarkCityLayout(
            lines = lines,
            fontSizeSp = fontSizeSp,
            letterSpacingSp = trackingSp,
        )
    }

    /** Computes deterministic perforated notch centers along all 4 sides of a rectangular stamp. */
    fun computeStampNotchCenters(
        width: Float,
        height: Float,
        pitch: Float = 9f,
    ): List<Pair<Float, Float>> {
        if (!width.isFinite() || !height.isFinite() || !pitch.isFinite() || pitch <= 1f) {
            return emptyList()
        }
        val out = ArrayList<Pair<Float, Float>>()
        val cols = (width / pitch).toInt().coerceAtLeast(2)
        val rows = (height / pitch).toInt().coerceAtLeast(2)
        val stepX = width / cols.toFloat()
        val stepY = height / rows.toFloat()
        for (i in 0..cols) {
            val x = i * stepX
            out.add(x to 0f)
            out.add(x to height)
        }
        for (j in 1 until rows) {
            val y = j * stepY
            out.add(0f to y)
            out.add(width to y)
        }
        return out
    }

    /** Computes wavy postal cancellation line polylines crossing the stamp edge. */
    fun computeCancellationWaves(
        startX: Float,
        startY: Float,
        width: Float,
        lineCount: Int = 4,
        lineSpacing: Float = 4.2f,
        amplitude: Float = 1.6f,
        segments: Int = 18,
    ): List<List<Pair<Float, Float>>> {
        if (!width.isFinite() || width <= 1f || lineCount <= 0 || segments <= 1) {
            return emptyList()
        }
        return (0 until lineCount).map { lineIdx ->
            val baseY = startY + lineIdx * lineSpacing
            (0..segments).map { seg ->
                val t = seg.toFloat() / segments.toFloat()
                val x = startX + t * width
                val y = baseY + sin(t * 4.0 * PI).toFloat() * amplitude
                x to y
            }
        }
    }

    /** Deterministic normalized fiber strokes so cotton stationery never flickers on recompose. */
    fun computeCottonFibers(
        seedKey: String,
        count: Int = 40,
    ): List<Pair<Pair<Float, Float>, Pair<Float, Float>>> {
        var state = seedKey.fold(1125899906842597L) { acc, c -> acc * 31L + c.code.toLong() }
        fun nextUnit(): Float {
            state = state * 6364136223846793005L + 1442695040888963407L
            val bits = ((state ushr 33) and 0xFFFFFFL).toFloat()
            return bits / 0x1000000L.toFloat()
        }
        return (0 until count.coerceIn(0, 80)).map {
            val x0 = nextUnit()
            val y0 = nextUnit()
            val dx = (nextUnit() - 0.5f) * 0.055f
            val dy = (nextUnit() - 0.5f) * 0.032f
            (x0 to y0) to ((x0 + dx).coerceIn(0f, 1f) to (y0 + dy).coerceIn(0f, 1f))
        }
    }

    fun paletteFor(isDark: Boolean): PostcardStationeryPalette =
        if (isDark) {
            PostcardStationeryPalette(
                isDark = true,
                paperTop = Color(0xFF31272BL),
                paperBottom = Color(0xFF251D21L),
                borderOuter = Color(0xFF8B6F60L).copy(alpha = 0.56f),
                borderInner = Color(0xFFD8BE9FL).copy(alpha = 0.18f),
                fiberWarm = Color(0xFFF0DEC8L).copy(alpha = 0.05f),
                fiberHighlight = Color(0xFF120C0FL).copy(alpha = 0.24f),
                ink = Color(0xFFF9EFE4L),
                secondaryInk = Color(0xFFCBB6A6L),
                ruleLine = Color(0xFFD5A284L).copy(alpha = 0.24f),
                postmarkInk = Color(0xFFE9B490L).copy(alpha = 0.74f),
                stampPaper = Color(0xFF3E3134L),
                accent = Color(0xFFE07A5FL),
                onAccent = Color(0xFF221614L),
                airmailCrimson = Color(0xFFC06154L).copy(alpha = 0.72f),
                airmailIndigo = Color(0xFF6B85A8L).copy(alpha = 0.68f),
                paperBevelHighlight = Color(0xFFFFECD8L).copy(alpha = 0.18f),
                paperThicknessEdge = Color(0xFF0E090BL).copy(alpha = 0.68f),
                stampHaloFill = Color(0xFFE07A5FL).copy(alpha = 0.18f),
                replyFieldBg = Color(0xFF3C3034L),
                reactionIdleBg = Color(0xFF3E3135L),
                reactionSelectedBg = Color(0xFF6B3C33L),
                shadowAmbient = Color.Black.copy(alpha = 0.52f),
            )
        } else {
            PostcardStationeryPalette(
                isDark = false,
                paperTop = Color(0xFFFCF6E8L),
                paperBottom = Color(0xFFF1E4CDL),
                borderOuter = Color(0xFFB59A7CL).copy(alpha = 0.85f),
                borderInner = Color(0xFF9E7E5CL).copy(alpha = 0.34f),
                fiberWarm = Color(0xFF8A6B4EL).copy(alpha = 0.065f),
                fiberHighlight = Color(0xFFFFFFFFL).copy(alpha = 0.42f),
                ink = Color(0xFF2C1E18L),
                secondaryInk = Color(0xFF6B5040L),
                ruleLine = Color(0xFF9E6B52L).copy(alpha = 0.25f),
                postmarkInk = Color(0xFF7B3E34L).copy(alpha = 0.78f),
                stampPaper = Color(0xFFFFFBF3L),
                accent = Color(0xFFB84C38L),
                onAccent = Color(0xFFFFFBF3L),
                airmailCrimson = Color(0xFFB24339L).copy(alpha = 0.78f),
                airmailIndigo = Color(0xFF354E6FL).copy(alpha = 0.74f),
                paperBevelHighlight = Color(0xFFFFFFFFL).copy(alpha = 0.72f),
                paperThicknessEdge = Color(0xFFAA8E6FL).copy(alpha = 0.75f),
                stampHaloFill = Color(0xFFB84C38L).copy(alpha = 0.14f),
                replyFieldBg = Color(0xFFEFE4D0L),
                reactionIdleBg = Color(0xFFEEE2CDL),
                reactionSelectedBg = Color(0xFFF4D3C3L),
                shadowAmbient = Color(0xFF2D1B10L).copy(alpha = 0.34f),
            )
        }
}

@Composable
internal fun rememberPostcardStationeryPalette(): PostcardStationeryPalette {
    val palette = vipiPalette()
    val isDark = palette.canvas.luminance() < 0.5f
    return remember(isDark) { SkeuomorphicPostcardGeometry.paletteFor(isDark) }
}

/**
 * Physical sharp-cornered (`2.dp`) vintage airmail cotton postcard surface with diagonal
 * terracotta-crimson & slate-indigo PAR AVION perimeter stripes, pressed cardstock bevel edges,
 * deterministic cotton fiber strokes, subtle resting tilt, and warm physical paper drop shadow.
 */
@Composable
internal fun SkeuomorphicPostcardSurface(
    seedKey: String,
    modifier: Modifier = Modifier,
    showCorrespondenceRules: Boolean = true,
    tiltDegrees: Float = SkeuomorphicPostcardGeometry.resolveOrganicTiltDegrees(seedKey),
    content: @Composable BoxScope.(PostcardStationeryPalette) -> Unit,
) {
    val sp = rememberPostcardStationeryPalette()
    val fibers = remember(seedKey) { SkeuomorphicPostcardGeometry.computeCottonFibers(seedKey) }
    val shape = RoundedCornerShape(SkeuomorphicPostcardGeometry.CARD_CORNER_RADIUS_DP.dp)

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer { rotationZ = tiltDegrees }
                .shadow(
                    elevation = 12.dp,
                    shape = shape,
                    ambientColor = sp.shadowAmbient,
                    spotColor = sp.shadowAmbient,
                )
                .testTag("skeuomorphic-postcard-surface"),
        shape = shape,
        color = sp.paperTop,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val band = SkeuomorphicPostcardGeometry.AIRMAIL_STRIPE_BAND_DP.dp.toPx()
                val stripeW = SkeuomorphicPostcardGeometry.AIRMAIL_STRIPE_WIDTH_DP.dp.toPx()
                val stripeGap = SkeuomorphicPostcardGeometry.AIRMAIL_STRIPE_GAP_DP.dp.toPx()
                val pitch = stripeW + stripeGap

                // Base paper wash filling the outer airmail margin
                drawRect(
                    brush = Brush.verticalGradient(listOf(sp.paperTop, sp.paperBottom)),
                    size = size,
                )

                // Alternating terracotta-crimson & slate-indigo PAR AVION diagonal perimeter
                // stripes
                clipRect(0f, 0f, size.width, size.height) {
                    val count =
                        SkeuomorphicPostcardGeometry.computeAirmailStripeCount(
                            size.width,
                            size.height,
                            pitch,
                        )
                    val slant = size.height
                    for (idx in -count..count) {
                        val x0 = idx * pitch
                        val p =
                            Path().apply {
                                moveTo(x0, 0f)
                                lineTo(x0 + stripeW, 0f)
                                lineTo(x0 + stripeW - slant * 0.85f, size.height)
                                lineTo(x0 - slant * 0.85f, size.height)
                                close()
                            }
                        val stripeColor =
                            if (Math.floorMod(idx, 2) == 0) sp.airmailCrimson else sp.airmailIndigo
                        drawPath(p, color = stripeColor)
                    }
                }

                // Interior cotton writing field cleanly masking stripes to the perimeter band
                val innerInset = band + 1.5.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(listOf(sp.paperTop, sp.paperBottom)),
                    topLeft = Offset(innerInset, innerInset),
                    size = Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
                )

                // Deterministic cotton fiber micro-strokes across the writing field
                fibers.forEachIndexed { idx, (start, end) ->
                    drawLine(
                        color = if (idx % 3 == 0) sp.fiberHighlight else sp.fiberWarm,
                        start = Offset(start.first * size.width, start.second * size.height),
                        end = Offset(end.first * size.width, end.second * size.height),
                        strokeWidth = if (idx % 4 == 0) 1.6f else 1.0f,
                        cap = StrokeCap.Round,
                    )
                }

                // Delicate vintage hairline inner frame inside airmail border
                val ruleInset = innerInset + 3.dp.toPx()
                drawRect(
                    color = sp.borderInner,
                    topLeft = Offset(ruleInset, ruleInset),
                    size = Size(size.width - ruleInset * 2f, size.height - ruleInset * 2f),
                    style = Stroke(width = 0.75.dp.toPx()),
                )

                // Faint sepia correspondence lines along lower stationery band
                if (showCorrespondenceRules && size.height > 130.dp.toPx()) {
                    val leftX = innerInset + 14.dp.toPx()
                    val rightX = size.width - innerInset - 14.dp.toPx()
                    for (lineIdx in 0..2) {
                        val ry = size.height - (74.dp.toPx() + lineIdx * 23.dp.toPx())
                        if (ry > size.height * 0.46f) {
                            drawLine(
                                color = sp.ruleLine,
                                start = Offset(leftX, ry),
                                end = Offset(rightX, ry),
                                strokeWidth = 0.75.dp.toPx(),
                            )
                        }
                    }
                }

                // Cardstock outer edge bevel: sunlit top/left highlight & pressed bottom/right rim
                val bevelW = 1.1.dp.toPx()
                val rimW = 1.6.dp.toPx()
                drawLine(
                    color = sp.paperBevelHighlight,
                    start = Offset(0f, bevelW * 0.5f),
                    end = Offset(size.width, bevelW * 0.5f),
                    strokeWidth = bevelW,
                )
                drawLine(
                    color = sp.paperBevelHighlight,
                    start = Offset(bevelW * 0.5f, 0f),
                    end = Offset(bevelW * 0.5f, size.height),
                    strokeWidth = bevelW,
                )
                drawLine(
                    color = sp.paperThicknessEdge,
                    start = Offset(0f, size.height - rimW * 0.5f),
                    end = Offset(size.width, size.height - rimW * 0.5f),
                    strokeWidth = rimW,
                )
                drawLine(
                    color = sp.paperThicknessEdge,
                    start = Offset(size.width - rimW * 0.5f, 0f),
                    end = Offset(size.width - rimW * 0.5f, size.height),
                    strokeWidth = rimW,
                )
            }
            content(sp)
        }
    }
}

/**
 * Perforated scalloped postage stamp containing the sender's illustrated Mirror portrait alongside
 * a circular ink postmark and wavy cancellation lines stamped across the left edge (`CITY ·
 * HH:MM`).
 */
@Composable
internal fun PostcardStampAndPostmark(
    avatarSlot: Int,
    placeClockSubtitle: String,
    stationery: PostcardStationeryPalette,
    modifier: Modifier = Modifier,
) {
    val postmark =
        remember(placeClockSubtitle) {
            SkeuomorphicPostcardGeometry.parsePostmark(placeClockSubtitle)
        }
    val cityLayout =
        remember(postmark.city) { SkeuomorphicPostcardGeometry.layoutPostmarkCity(postmark.city) }
    val ensemble = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(avatarSlot)
    val identity =
        remember(ensemble) {
            MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = ensemble.speciesId,
                parts = ensemble.parts,
            )
        }
    val stampTint = Color(postmark.stampTintArgb)

    Box(modifier = modifier.width(134.dp).height(66.dp).testTag("postcard-stamp-and-postmark")) {
        // Perforated postage stamp anchored top-right
        Box(
            modifier =
                Modifier.align(Alignment.CenterEnd)
                    .size(width = 50.dp, height = 60.dp)
                    .rotate(2.2f)
                    .testTag("postcard-perforated-stamp")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val base = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
                val notches =
                    SkeuomorphicPostcardGeometry.computeStampNotchCenters(
                        width = size.width,
                        height = size.height,
                        pitch = 7.dp.toPx(),
                    )
                val punch = Path()
                val nr = 2.0.dp.toPx()
                for ((nx, ny) in notches) {
                    punch.addOval(Rect(nx - nr, ny - nr, nx + nr, ny + nr))
                }
                val scalloped = Path.combine(PathOperation.Difference, base, punch)
                drawPath(scalloped, color = stationery.stampPaper)
                drawPath(
                    scalloped,
                    color = stationery.borderOuter,
                    style = Stroke(width = 0.75.dp.toPx()),
                )
                val pad = 4.5.dp.toPx()
                drawRect(
                    color = stampTint.copy(alpha = 0.16f),
                    topLeft = Offset(pad, pad),
                    size = Size(size.width - pad * 2f, size.height - pad * 2f),
                )
                drawRect(
                    color = stampTint.copy(alpha = 0.72f),
                    topLeft = Offset(pad, pad),
                    size = Size(size.width - pad * 2f, size.height - pad * 2f),
                    style = Stroke(width = 1.0.dp.toPx()),
                )
            }
            Box(
                modifier =
                    Modifier.align(Alignment.Center).size(35.dp).clip(RoundedCornerShape(1.dp))
            ) {
                MirrorAvatarCanvas(
                    identity = identity,
                    catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
                    surface = MirrorRenderSurface.MIRROR_STUDIO,
                    activeClips = emptyList(),
                    reduceMotion = true,
                    showHybridCornerBadge = false,
                    stageOptions =
                        MirrorAvatarStageOptions(
                            borderless = true,
                            framing = MirrorFraming.PORTRAIT,
                        ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Circular ink postmark & wavy cancellation lines crossing stamp's left edge
        Box(
            modifier =
                Modifier.align(Alignment.CenterStart)
                    .padding(top = 2.dp)
                    .size(width = 98.dp, height = 56.dp)
                    .rotate(-8f)
                    .testTag("postcard-circular-postmark")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = 24.dp.toPx()
                val center = Offset(radius + 2.dp.toPx(), size.height * 0.5f)
                drawCircle(
                    color = stationery.postmarkInk,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.15.dp.toPx()),
                )
                drawCircle(
                    color = stationery.postmarkInk.copy(alpha = 0.62f),
                    radius = radius - 3.dp.toPx(),
                    center = center,
                    style = Stroke(width = 0.7.dp.toPx()),
                )
                val waves =
                    SkeuomorphicPostcardGeometry.computeCancellationWaves(
                        startX = center.x + radius - 2.dp.toPx(),
                        startY = center.y - 6.dp.toPx(),
                        width = size.width - (center.x + radius) + 2.dp.toPx(),
                        lineCount = 4,
                        lineSpacing = 4.dp.toPx(),
                        amplitude = 1.5.dp.toPx(),
                    )
                for (wave in waves) {
                    val p = Path()
                    wave.forEachIndexed { idx, (wx, wy) ->
                        if (idx == 0) p.moveTo(wx, wy) else p.lineTo(wx, wy)
                    }
                    drawPath(
                        p,
                        color = stationery.postmarkInk.copy(alpha = 0.72f),
                        style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier.align(Alignment.CenterStart).width(52.dp).padding(horizontal = 2.dp),
            ) {
                for (line in cityLayout.lines) {
                    Text(
                        text = line,
                        color = stationery.postmarkInk,
                        fontFamily = FontFamily.Monospace,
                        fontSize = cityLayout.fontSizeSp.sp,
                        letterSpacing = cityLayout.letterSpacingSp.sp,
                        lineHeight = (cityLayout.fontSizeSp + 1.2f).sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                if (postmark.localTime.isNotBlank()) {
                    Text(
                        text = postmark.localTime,
                        color = stationery.postmarkInk,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 6.6.sp,
                        lineHeight = 8.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
