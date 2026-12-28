package co.fallsoft.vipi.chat

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Semantic mapping for Vipi's 11 bespoke GPU-animated vector reaction glyphs + Unicode fallback.
 */
internal enum class ReactionGlyphKind(val durationMs: Int) {
    HEART(640),
    THUMBS_UP(560),
    LAUGH(620),
    WOW(580),
    SAD(660),
    PRAY(640),
    FIRE(600),
    HEART_EYES(620),
    CLAP(560),
    SPARKLES(640),
    HUNDRED(540),
    GENERIC(520),
}

private const val VARIATION_SELECTOR_EMOJI = '\uFE0F'
private const val VARIATION_SELECTOR_TEXT = '\uFE0E'

/**
 * Strips emoji/text variation selectors (`FE0F`/`FE0E`) and surrounding whitespace so `"❤️"` and
 * `"❤"` canonicalize identically across quick bars, badges, and deduplication.
 */
internal fun normalizeReactionEmoji(raw: String): String =
    raw.trim().filter { it != VARIATION_SELECTOR_EMOJI && it != VARIATION_SELECTOR_TEXT }

/**
 * Maps a raw emoji string to its bespoke animated glyph kind, preserving skin-tone variants as
 * [ReactionGlyphKind.GENERIC] so the user's selected skin tone renders faithfully.
 */
internal fun resolveReactionGlyphKind(rawEmoji: String): ReactionGlyphKind =
    when (normalizeReactionEmoji(rawEmoji)) {
        "\u2764" -> ReactionGlyphKind.HEART
        "👍" -> ReactionGlyphKind.THUMBS_UP
        "😂" -> ReactionGlyphKind.LAUGH
        "😮" -> ReactionGlyphKind.WOW
        "😢" -> ReactionGlyphKind.SAD
        "🙏" -> ReactionGlyphKind.PRAY
        "🔥" -> ReactionGlyphKind.FIRE
        "😍" -> ReactionGlyphKind.HEART_EYES
        "👏" -> ReactionGlyphKind.CLAP
        "✨" -> ReactionGlyphKind.SPARKLES
        "💯" -> ReactionGlyphKind.HUNDRED
        else -> ReactionGlyphKind.GENERIC
    }

/** Maps each canonical [ReactionGlyphKind] to its localized accessibility label resource. */
@StringRes
internal fun reactionGlyphLabelRes(kind: ReactionGlyphKind): Int? =
    when (kind) {
        ReactionGlyphKind.HEART -> R.string.reaction_label_heart
        ReactionGlyphKind.THUMBS_UP -> R.string.reaction_label_thumbs_up
        ReactionGlyphKind.LAUGH -> R.string.reaction_label_laugh
        ReactionGlyphKind.WOW -> R.string.reaction_label_wow
        ReactionGlyphKind.SAD -> R.string.reaction_label_sad
        ReactionGlyphKind.PRAY -> R.string.reaction_label_pray
        ReactionGlyphKind.FIRE -> R.string.reaction_label_fire
        ReactionGlyphKind.HEART_EYES -> R.string.reaction_label_heart_eyes
        ReactionGlyphKind.CLAP -> R.string.reaction_label_clap
        ReactionGlyphKind.SPARKLES -> R.string.reaction_label_sparkles
        ReactionGlyphKind.HUNDRED -> R.string.reaction_label_hundred
        ReactionGlyphKind.GENERIC -> null
    }

/** Resolves a TalkBack label for a reaction emoji, falling back to the raw emoji for generics. */
internal fun reactionAccessibilityLabel(rawEmoji: String, resolveString: (Int) -> String): String =
    reactionGlyphLabelRes(resolveReactionGlyphKind(rawEmoji))?.let(resolveString) ?: rawEmoji

@Composable
internal fun rememberReactionAccessibilityLabel(rawEmoji: String): String {
    val context = LocalContext.current
    return remember(context, rawEmoji) {
        reactionAccessibilityLabel(rawEmoji) { context.getString(it) }
    }
}

internal const val LAUGH_MOUTH_TOP_OFFSET_RATIO: Float = -0.22f
internal const val LAUGH_MOUTH_HEIGHT_RATIO: Float = 0.72f
internal const val LAUGH_TEETH_TOP_OFFSET_RATIO: Float = 0.14f

internal fun sadTearSlideFraction(t: Float): Float {
    val p = t.coerceIn(0f, 1f)
    val inv = 1f - p
    val easeOutCubic = 1f - inv * inv * inv
    return 0.58f * easeOutCubic + 0.28f * pulseEnvelope(p, 0.2f, 0.95f)
}

private val HEART_SPARK_ANGLES = floatArrayOf(-2.45f, -0.68f, 0.52f, 2.62f)
private val THUMBS_UP_RAY_ANGLES = floatArrayOf(-2.25f, -1.65f, -1.05f)
private val CLAP_SPARK_ANGLES = floatArrayOf(-2.0f, -1.57f, -1.14f)

private object ReactionPalette {
    val heartDeep = Color(0xFFC93D38)
    val heartTop = Color(0xFFE75C4A)
    val heartHighlight = Color(0xFFFFB29E)
    val gold = Color(0xFFF3BA49)
    val goldSoft = Color(0xFFFFDF8A)
    val sparkleMain = Color(0xFFD98A16)
    val sparkleHighlight = Color(0xFFF5C451)
    val sparkleOutline = Color(0xFF9C5E08)
    val sparkleAccent = Color(0xFFC24E2E)
    val ochre = Color(0xFFE3933A)
    val faceBase = Color(0xFFF6C85A)
    val faceShade = Color(0xFFE2A634)
    val faceInk = Color(0xFF4A2E1A)
    val tearSky = Color(0xFF56B7F0)
    val tearGlow = Color(0xFFA8E2FF)
    val flameOuter = Color(0xFFD84C2F)
    val flameMid = Color(0xFFF28B30)
    val flameCore = Color(0xFFFFE28A)
    val handWarm = Color(0xFFE7A96D)
    val handShade = Color(0xFFC77F47)
    val sleeve = Color(0xFF5C6B7A)
    val hundredCrimson = Color(0xFFD8433A)
}

private class ReactionGlyphPaths {
    val primary = Path()
    val secondary = Path()
}

private fun easeOutBack(t: Float, overshoot: Float = 1.7f): Float {
    val p = t.coerceIn(0f, 1f) - 1f
    return 1f + (overshoot + 1f) * p * p * p + overshoot * p * p
}

private fun pulseEnvelope(t: Float, start: Float, end: Float): Float {
    if (t <= start || t >= end) return 0f
    return sin(((t - start) / (end - start)).coerceIn(0f, 1f) * PI.toFloat())
}

private fun genericPopScale(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return when {
        t < 0.42f -> 0.72f + (1.16f - 0.72f) * (1f - (1f - t / 0.42f).pow(3))
        else -> {
            val u = (t - 0.42f) / 0.58f
            1.16f + (1.0f - 1.16f) * (1f - (1f - u).pow(3))
        }
    }
}

/**
 * High-performance, zero-idle-CPU animated reaction glyph.
 *
 * Strictly executes a **one-shot** `Animatable(0f -> 1f)` burst (`520–660ms`) whenever
 * [animateTrigger] changes (or on first mount when [animateOnMount] is `true`). Never uses
 * `rememberInfiniteTransition`, never allocates `Bitmap`s per frame, and snaps immediately to the
 * crisp resting illustrated state when reduced motion is active.
 */
@Composable
internal fun AnimatedReactionGlyph(
    emoji: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    animateTrigger: Any? = emoji,
    animateOnMount: Boolean = true,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    val kind = remember(emoji) { resolveReactionGlyphKind(emoji) }
    val progress = remember(emoji) { Animatable(if (motionEnabled && animateOnMount) 0f else 1f) }
    var lastTrigger by remember(emoji) { mutableStateOf(animateTrigger) }
    var hasMounted by remember(emoji) { mutableStateOf(false) }
    val paths = remember { ReactionGlyphPaths() }
    LaunchedEffect(animateTrigger, emoji, motionEnabled) {
        if (!motionEnabled) {
            lastTrigger = animateTrigger
            hasMounted = true
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val shouldPlay =
            if (!hasMounted) {
                hasMounted = true
                lastTrigger = animateTrigger
                animateOnMount
            } else if (animateTrigger != lastTrigger) {
                lastTrigger = animateTrigger
                true
            } else {
                false
            }
        if (!shouldPlay) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = kind.durationMs, easing = LinearEasing),
        )
    }
    val tag = "reaction-glyph-${kind.name.lowercase()}"
    Box(
        modifier = modifier.size(size).clearAndSetSemantics {}.testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        if (kind == ReactionGlyphKind.GENERIC) {
            val pop = if (motionEnabled) genericPopScale(progress.value) else 1f
            Text(
                text = emoji,
                fontSize = (size.value * 0.80f).sp,
                modifier =
                    Modifier.graphicsLayer {
                        scaleX = pop
                        scaleY = pop
                    },
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawReactionGlyph(kind, progress.value, paths)
            }
        }
    }
}

private fun DrawScope.drawReactionGlyph(
    kind: ReactionGlyphKind,
    rawProgress: Float,
    paths: ReactionGlyphPaths,
) {
    val t = rawProgress.coerceIn(0f, 1f)
    when (kind) {
        ReactionGlyphKind.HEART -> drawHeartGlyph(t, paths)
        ReactionGlyphKind.THUMBS_UP -> drawThumbsUpGlyph(t, paths)
        ReactionGlyphKind.LAUGH -> drawLaughGlyph(t, paths)
        ReactionGlyphKind.WOW -> drawWowGlyph(t)
        ReactionGlyphKind.SAD -> drawSadGlyph(t, paths)
        ReactionGlyphKind.PRAY -> drawPrayGlyph(t, paths)
        ReactionGlyphKind.FIRE -> drawFireGlyph(t, paths)
        ReactionGlyphKind.HEART_EYES -> drawHeartEyesGlyph(t, paths)
        ReactionGlyphKind.CLAP -> drawClapGlyph(t)
        ReactionGlyphKind.SPARKLES -> drawSparklesGlyph(t, paths)
        ReactionGlyphKind.HUNDRED -> drawHundredGlyph(t)
        ReactionGlyphKind.GENERIC -> Unit
    }
}

private fun DrawScope.drawHeartShape(path: Path, cx: Float, cy: Float, r: Float, color: Color) {
    path.reset()
    path.moveTo(cx, cy + r * 0.82f)
    path.cubicTo(cx - r * 1.15f, cy + r * 0.14f, cx - r * 1.05f, cy - r * 0.82f, cx, cy - r * 0.24f)
    path.cubicTo(cx + r * 1.05f, cy - r * 0.82f, cx + r * 1.15f, cy + r * 0.14f, cx, cy + r * 0.82f)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawHeartGlyph(t: Float, paths: ReactionGlyphPaths) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.53f
    val r = size.minDimension * 0.36f
    val beat1 = pulseEnvelope(t, 0.0f, 0.34f)
    val beat2 = pulseEnvelope(t, 0.30f, 0.66f) * 0.65f
    val heartScale = 1f + 0.19f * beat1 + 0.14f * beat2
    val sparkAlpha = pulseEnvelope(t, 0.10f, 0.88f)
    if (sparkAlpha > 0.02f) {
        val travel = r * (0.85f + 0.65f * t)
        for (angle in HEART_SPARK_ANGLES) {
            val sx = cx + cos(angle) * travel
            val sy = cy + sin(angle) * travel
            drawCircle(
                color = ReactionPalette.gold.copy(alpha = sparkAlpha),
                radius = r * (0.14f - 0.05f * t).coerceAtLeast(0.05f),
                center = Offset(sx, sy),
            )
        }
    }
    scale(heartScale, pivot = Offset(cx, cy)) {
        drawHeartShape(paths.primary, cx, cy + r * 0.06f, r * 1.02f, ReactionPalette.heartDeep)
        drawHeartShape(paths.primary, cx, cy - r * 0.02f, r * 0.90f, ReactionPalette.heartTop)
        drawCircle(
            color = ReactionPalette.heartHighlight.copy(alpha = 0.7f),
            radius = r * 0.16f,
            center = Offset(cx - r * 0.34f, cy - r * 0.28f),
        )
    }
}

private fun DrawScope.drawThumbsUpGlyph(t: Float, paths: ReactionGlyphPaths) {
    val s = size.minDimension
    val cx = s * 0.5f
    val cy = s * 0.55f
    val tilt = -20f * pulseEnvelope(t, 0.0f, 0.55f) + 6f * pulseEnvelope(t, 0.55f, 0.92f)
    val pop =
        0.88f + 0.22f * pulseEnvelope(t, 0.0f, 0.45f) + 0.12f * easeOutBack(t.coerceAtMost(1f))
    val burst = pulseEnvelope(t, 0.12f, 0.82f)
    if (burst > 0.02f) {
        val rayStart = s * 0.30f
        val rayEnd = s * (0.40f + 0.08f * t)
        for (ang in THUMBS_UP_RAY_ANGLES) {
            drawLine(
                color = ReactionPalette.gold.copy(alpha = burst),
                start = Offset(cx + cos(ang) * rayStart, s * 0.34f + sin(ang) * rayStart),
                end = Offset(cx + cos(ang) * rayEnd, s * 0.34f + sin(ang) * rayEnd),
                strokeWidth = s * 0.065f,
                cap = StrokeCap.Round,
            )
        }
    }
    rotate(tilt, pivot = Offset(s * 0.32f, s * 0.72f)) {
        scale(pop.coerceAtMost(1.16f), pivot = Offset(cx, cy)) {
            paths.primary.reset()
            paths.primary.moveTo(s * 0.35f, s * 0.48f)
            paths.primary.lineTo(s * 0.48f, s * 0.20f)
            paths.primary.cubicTo(
                s * 0.54f,
                s * 0.10f,
                s * 0.64f,
                s * 0.16f,
                s * 0.61f,
                s * 0.32f,
            )
            paths.primary.lineTo(s * 0.59f, s * 0.44f)
            paths.primary.lineTo(s * 0.77f, s * 0.44f)
            paths.primary.cubicTo(
                s * 0.87f,
                s * 0.44f,
                s * 0.87f,
                s * 0.79f,
                s * 0.74f,
                s * 0.82f,
            )
            paths.primary.lineTo(s * 0.35f, s * 0.82f)
            paths.primary.close()
            drawPath(paths.primary, ReactionPalette.ochre)
            drawRoundRect(
                color = ReactionPalette.sleeve,
                topLeft = Offset(s * 0.14f, s * 0.46f),
                size = Size(s * 0.20f, s * 0.37f),
                cornerRadius = CornerRadius(s * 0.05f, s * 0.05f),
            )
            drawLine(
                color = ReactionPalette.goldSoft.copy(alpha = 0.65f),
                start = Offset(s * 0.51f, s * 0.27f),
                end = Offset(s * 0.50f, s * 0.40f),
                strokeWidth = s * 0.05f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawFaceBase(cx: Float, cy: Float, r: Float) {
    drawCircle(color = ReactionPalette.faceShade, radius = r, center = Offset(cx, cy + r * 0.05f))
    drawCircle(color = ReactionPalette.faceBase, radius = r * 0.96f, center = Offset(cx, cy))
}

private fun DrawScope.drawLaughGlyph(t: Float, paths: ReactionGlyphPaths) {
    val s = size.minDimension
    val cx = s * 0.5f
    val cy = s * 0.52f
    val r = s * 0.39f
    val rock = sin(t * PI.toFloat() * 3f) * (1f - t) * 14f
    rotate(rock, pivot = Offset(cx, cy)) {
        drawFaceBase(cx, cy, r)
        val stroke = s * 0.06f
        // Squinting joyful eyes
        paths.primary.reset()
        paths.primary.moveTo(cx - r * 0.52f, cy - r * 0.20f)
        paths.primary.lineTo(cx - r * 0.22f, cy - r * 0.08f)
        paths.primary.lineTo(cx - r * 0.52f, cy + r * 0.03f)
        paths.primary.moveTo(cx + r * 0.52f, cy - r * 0.20f)
        paths.primary.lineTo(cx + r * 0.22f, cy - r * 0.08f)
        paths.primary.lineTo(cx + r * 0.52f, cy + r * 0.03f)
        drawPath(
            paths.primary,
            ReactionPalette.faceInk,
            style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Open laughing mouth — flat top chord aligns flush with teeth bar at cy + 0.14r.
        drawArc(
            color = ReactionPalette.faceInk,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(cx - r * 0.52f, cy + r * LAUGH_MOUTH_TOP_OFFSET_RATIO),
            size = Size(r * 1.04f, r * LAUGH_MOUTH_HEIGHT_RATIO),
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(cx - r * 0.42f, cy + r * LAUGH_TEETH_TOP_OFFSET_RATIO),
            size = Size(r * 0.84f, r * 0.14f),
            cornerRadius = CornerRadius(r * 0.07f, r * 0.07f),
        )
        // Arcing sky-blue tears
        val tearTravel = pulseEnvelope(t, 0.0f, 0.95f) * r * 0.34f
        val tearAlpha = 0.78f + 0.22f * pulseEnvelope(t, 0.0f, 0.9f)
        val tearR = r * 0.19f
        drawCircle(
            ReactionPalette.tearSky.copy(alpha = tearAlpha),
            tearR,
            Offset(cx - r * 0.76f - tearTravel * 0.45f, cy - r * 0.02f + tearTravel),
        )
        drawCircle(
            ReactionPalette.tearSky.copy(alpha = tearAlpha),
            tearR,
            Offset(cx + r * 0.76f + tearTravel * 0.45f, cy - r * 0.02f + tearTravel),
        )
    }
}

private fun DrawScope.drawWowGlyph(t: Float) {
    val s = size.minDimension
    val cx = s * 0.5f
    val cy = s * 0.52f
    val r = s * 0.38f
    val ripple = pulseEnvelope(t, 0.08f, 0.95f)
    if (ripple > 0.02f) {
        drawCircle(
            color = ReactionPalette.gold.copy(alpha = ripple * 0.75f),
            radius = r * (0.98f + 0.34f * t),
            center = Offset(cx, cy),
            style = Stroke(width = s * 0.055f),
        )
    }
    val bounce = 1f + 0.12f * pulseEnvelope(t, 0.0f, 0.52f)
    scale(bounce, pivot = Offset(cx, cy)) {
        drawFaceBase(cx, cy, r)
        val lift = r * 0.08f * pulseEnvelope(t, 0.0f, 0.65f)
        drawCircle(
            ReactionPalette.faceInk,
            r * 0.14f,
            Offset(cx - r * 0.32f, cy - r * 0.18f - lift),
        )
        drawCircle(
            ReactionPalette.faceInk,
            r * 0.14f,
            Offset(cx + r * 0.32f, cy - r * 0.18f - lift),
        )
        val mouthScale = 1f + 0.25f * pulseEnvelope(t, 0.0f, 0.60f)
        drawOval(
            color = ReactionPalette.faceInk,
            topLeft = Offset(cx - r * 0.22f * mouthScale, cy + r * 0.14f),
            size = Size(r * 0.44f * mouthScale, r * 0.52f * mouthScale),
        )
    }
}

private fun DrawScope.drawSadGlyph(t: Float, paths: ReactionGlyphPaths) {
    val s = size.minDimension
    val cx = s * 0.5f
    val cy = s * 0.52f
    val r = s * 0.39f
    drawFaceBase(cx, cy, r)
    // Gentle empathetic eyes + subtle brows
    drawCircle(ReactionPalette.faceInk, r * 0.115f, Offset(cx - r * 0.32f, cy - r * 0.10f))
    drawCircle(ReactionPalette.faceInk, r * 0.115f, Offset(cx + r * 0.32f, cy - r * 0.10f))
    drawLine(
        ReactionPalette.faceInk,
        Offset(cx - r * 0.48f, cy - r * 0.28f),
        Offset(cx - r * 0.18f, cy - r * 0.40f),
        strokeWidth = s * 0.05f,
        cap = StrokeCap.Round,
    )
    drawLine(
        ReactionPalette.faceInk,
        Offset(cx + r * 0.48f, cy - r * 0.28f),
        Offset(cx + r * 0.18f, cy - r * 0.40f),
        strokeWidth = s * 0.05f,
        cap = StrokeCap.Round,
    )
    // Soft frown arc
    drawArc(
        color = ReactionPalette.faceInk,
        startAngle = 210f,
        sweepAngle = 120f,
        useCenter = false,
        topLeft = Offset(cx - r * 0.38f, cy + r * 0.28f),
        size = Size(r * 0.76f, r * 0.48f),
        style = Stroke(s * 0.058f, cap = StrokeCap.Round),
    )
    // Luminous sliding teardrop settling smoothly to 0.58f without final-frame jump.
    val slide = r * 0.55f * sadTearSlideFraction(t)
    val tx = cx + r * 0.34f
    val ty = cy + r * 0.06f + slide * 0.72f
    paths.secondary.reset()
    paths.secondary.moveTo(tx, ty - r * 0.20f)
    paths.secondary.cubicTo(
        tx + r * 0.19f,
        ty + r * 0.04f,
        tx + r * 0.16f,
        ty + r * 0.22f,
        tx,
        ty + r * 0.22f,
    )
    paths.secondary.cubicTo(
        tx - r * 0.16f,
        ty + r * 0.22f,
        tx - r * 0.19f,
        ty + r * 0.04f,
        tx,
        ty - r * 0.20f,
    )
    paths.secondary.close()
    drawPath(paths.secondary, ReactionPalette.tearSky)
    drawCircle(ReactionPalette.tearGlow, r * 0.05f, Offset(tx - r * 0.04f, ty + r * 0.05f))
}

private fun DrawScope.drawPrayGlyph(t: Float, paths: ReactionGlyphPaths) {
    val s = size.minDimension
    val cx = s * 0.5f
    val cy = s * 0.52f
    val halo = 0.26f + 0.56f * pulseEnvelope(t, 0.0f, 0.92f)
    drawCircle(
        color = ReactionPalette.goldSoft.copy(alpha = halo * 0.58f),
        radius = s * (0.36f + 0.12f * pulseEnvelope(t, 0.0f, 0.85f)),
        center = Offset(cx, cy * 0.92f),
    )
    val press = 1f - 0.06f * pulseEnvelope(t, 0.0f, 0.5f)
    scale(press, pivot = Offset(cx, s * 0.78f)) {
        // Left & right clasped palms
        paths.primary.reset()
        paths.primary.moveTo(cx - s * 0.02f, s * 0.16f)
        paths.primary.lineTo(cx - s * 0.28f, s * 0.62f)
        paths.primary.lineTo(cx - s * 0.16f, s * 0.84f)
        paths.primary.lineTo(cx - s * 0.02f, s * 0.76f)
        paths.primary.close()
        drawPath(paths.primary, ReactionPalette.handWarm)

        paths.secondary.reset()
        paths.secondary.moveTo(cx + s * 0.02f, s * 0.16f)
        paths.secondary.lineTo(cx + s * 0.28f, s * 0.62f)
        paths.secondary.lineTo(cx + s * 0.16f, s * 0.84f)
        paths.secondary.lineTo(cx + s * 0.02f, s * 0.76f)
        paths.secondary.close()
        drawPath(paths.secondary, ReactionPalette.handShade)

        // Crisp center crease & cuffs
        drawLine(
            ReactionPalette.faceInk.copy(alpha = 0.35f),
            Offset(cx, s * 0.18f),
            Offset(cx, s * 0.76f),
            strokeWidth = s * 0.035f,
            cap = StrokeCap.Round,
        )
        drawRoundRect(
            ReactionPalette.sleeve,
            Offset(cx - s * 0.32f, s * 0.68f),
            Size(s * 0.20f, s * 0.18f),
            CornerRadius(s * 0.04f, s * 0.04f),
        )
        drawRoundRect(
            ReactionPalette.sleeve,
            Offset(cx + s * 0.12f, s * 0.68f),
            Size(s * 0.20f, s * 0.18f),
            CornerRadius(s * 0.04f, s * 0.04f),
        )
    }
}

private fun DrawScope.drawFireGlyph(t: Float, paths: ReactionGlyphPaths) {
    val s = size.minDimension
    val cx = s * 0.5f
    val sway = sin(t * PI.toFloat() * 4f) * (1f - t) * s * 0.05f
    val stretch = 1f + 0.16f * pulseEnvelope(t, 0.0f, 0.78f)
    scale(1f, stretch, pivot = Offset(cx, s * 0.88f)) {
        paths.primary.reset()
        paths.primary.moveTo(cx, s * 0.88f)
        paths.primary.cubicTo(
            s * 0.12f,
            s * 0.84f,
            s * 0.14f,
            s * 0.42f,
            cx + sway,
            s * 0.10f,
        )
        paths.primary.cubicTo(s * 0.86f, s * 0.42f, s * 0.88f, s * 0.84f, cx, s * 0.88f)
        paths.primary.close()
        drawPath(paths.primary, ReactionPalette.flameOuter)

        paths.secondary.reset()
        paths.secondary.moveTo(cx, s * 0.84f)
        paths.secondary.cubicTo(
            s * 0.26f,
            s * 0.80f,
            s * 0.28f,
            s * 0.52f,
            cx - sway * 0.6f,
            s * 0.30f,
        )
        paths.secondary.cubicTo(s * 0.72f, s * 0.52f, s * 0.74f, s * 0.80f, cx, s * 0.84f)
        paths.secondary.close()
        drawPath(paths.secondary, ReactionPalette.flameMid)

        drawOval(
            ReactionPalette.flameCore,
            Offset(cx - s * 0.11f, s * 0.58f),
            Size(s * 0.22f, s * 0.24f),
        )
    }
}

private fun DrawScope.drawHeartEyesGlyph(t: Float, paths: ReactionGlyphPaths) {
    val s = size.minDimension
    val cx = s * 0.5f
    val cy = s * 0.52f
    val r = s * 0.39f
    drawFaceBase(cx, cy, r)
    val eyePulse =
        1f + 0.24f * pulseEnvelope(t, 0.0f, 0.48f) + 0.14f * pulseEnvelope(t, 0.42f, 0.85f)
    scale(eyePulse, pivot = Offset(cx - r * 0.36f, cy - r * 0.14f)) {
        drawHeartShape(
            paths.primary,
            cx - r * 0.36f,
            cy - r * 0.14f,
            r * 0.28f,
            ReactionPalette.heartTop,
        )
    }
    scale(eyePulse, pivot = Offset(cx + r * 0.36f, cy - r * 0.14f)) {
        drawHeartShape(
            paths.primary,
            cx + r * 0.36f,
            cy - r * 0.14f,
            r * 0.28f,
            ReactionPalette.heartTop,
        )
    }
    drawArc(
        color = ReactionPalette.faceInk,
        startAngle = 15f,
        sweepAngle = 150f,
        useCenter = false,
        topLeft = Offset(cx - r * 0.42f, cy + r * 0.08f),
        size = Size(r * 0.84f, r * 0.52f),
        style = Stroke(s * 0.058f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawClapGlyph(t: Float) {
    val s = size.minDimension
    val cx = s * 0.5f
    val cy = s * 0.56f
    val spread = abs(sin(t * PI.toFloat() * 2f)) * (1f - t * 0.65f) * 14f
    val spark = pulseEnvelope(t, 0.18f, 0.88f)
    if (spark > 0.02f) {
        for (ang in CLAP_SPARK_ANGLES) {
            drawLine(
                ReactionPalette.gold.copy(alpha = spark),
                Offset(cx + cos(ang) * s * 0.28f, s * 0.28f + sin(ang) * s * 0.20f),
                Offset(cx + cos(ang) * s * 0.41f, s * 0.24f + sin(ang) * s * 0.28f),
                strokeWidth = s * 0.055f,
                cap = StrokeCap.Round,
            )
        }
    }
    rotate(-spread - 8f, pivot = Offset(cx, s * 0.86f)) {
        drawRoundRect(
            ReactionPalette.handShade,
            Offset(cx - s * 0.24f, s * 0.30f),
            Size(s * 0.26f, s * 0.50f),
            CornerRadius(s * 0.10f, s * 0.10f),
        )
    }
    rotate(spread + 8f, pivot = Offset(cx, s * 0.86f)) {
        drawRoundRect(
            ReactionPalette.handWarm,
            Offset(cx - s * 0.04f, s * 0.26f),
            Size(s * 0.28f, s * 0.56f),
            CornerRadius(s * 0.10f, s * 0.10f),
        )
    }
    drawCircle(
        ReactionPalette.goldSoft.copy(alpha = spark * 0.7f),
        s * 0.055f,
        Offset(cx, cy - s * 0.36f),
    )
}

private fun DrawScope.drawStar4(
    path: Path,
    cx: Float,
    cy: Float,
    r: Float,
    fill: Color,
    outline: Color,
    outlineWidth: Float,
) {
    val inner = r * 0.30f
    path.reset()
    path.moveTo(cx, cy - r)
    path.quadraticTo(cx + inner, cy - inner, cx + r, cy)
    path.quadraticTo(cx + inner, cy + inner, cx, cy + r)
    path.quadraticTo(cx - inner, cy + inner, cx - r, cy)
    path.quadraticTo(cx - inner, cy - inner, cx, cy - r)
    path.close()
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(width = outlineWidth, join = StrokeJoin.Round))
}

private fun DrawScope.drawSparklesGlyph(t: Float, paths: ReactionGlyphPaths) {
    val s = size.minDimension
    val bigScale = 0.86f + 0.28f * pulseEnvelope(t, 0.0f, 0.55f) + 0.14f * easeOutBack(t)
    val miniScale = 0.7f + 0.45f * pulseEnvelope(t, 0.25f, 0.88f)
    val outlineW = (s * 0.04f).coerceAtLeast(1f)
    rotate(22f * (1f - t), pivot = Offset(s * 0.44f, s * 0.52f)) {
        drawStar4(
            paths.primary,
            s * 0.44f,
            s * 0.52f,
            s * 0.32f * bigScale.coerceAtMost(1.16f),
            ReactionPalette.sparkleMain,
            ReactionPalette.sparkleOutline,
            outlineW,
        )
        drawCircle(
            ReactionPalette.sparkleHighlight.copy(alpha = 0.9f),
            radius = s * 0.065f * bigScale.coerceAtMost(1.1f),
            center = Offset(s * 0.44f, s * 0.52f),
        )
    }
    drawStar4(
        paths.secondary,
        s * 0.78f,
        s * 0.26f,
        s * 0.15f * miniScale,
        ReactionPalette.sparkleHighlight,
        ReactionPalette.sparkleOutline,
        outlineW * 0.85f,
    )
    drawStar4(
        paths.secondary,
        s * 0.76f,
        s * 0.76f,
        s * 0.12f * miniScale,
        ReactionPalette.sparkleAccent,
        ReactionPalette.sparkleOutline,
        outlineW * 0.75f,
    )
}

private fun DrawScope.drawHundredGlyph(t: Float) {
    val s = size.minDimension
    val pop =
        0.76f + 0.38f * pulseEnvelope(t, 0.0f, 0.44f) + 0.24f * easeOutBack(t.coerceAtMost(1f))
    val stroke = s * 0.105f
    val c = ReactionPalette.hundredCrimson
    scale(pop.coerceAtMost(1.14f), pivot = Offset(s * 0.5f, s * 0.5f)) {
        // "1"
        drawLine(
            c,
            Offset(s * 0.18f, s * 0.26f),
            Offset(s * 0.18f, s * 0.64f),
            stroke,
            StrokeCap.Round,
        )
        // "0" (left)
        drawOval(
            c,
            Offset(s * 0.30f, s * 0.26f),
            Size(s * 0.22f, s * 0.38f),
            style = Stroke(stroke * 0.9f),
        )
        // "0" (right)
        drawOval(
            c,
            Offset(s * 0.60f, s * 0.26f),
            Size(s * 0.22f, s * 0.38f),
            style = Stroke(stroke * 0.9f),
        )
        // Crisp double underline stamp
        drawLine(
            c,
            Offset(s * 0.14f, s * 0.76f),
            Offset(s * 0.86f, s * 0.72f),
            stroke * 0.72f,
            StrokeCap.Round,
        )
        drawLine(
            c,
            Offset(s * 0.20f, s * 0.86f),
            Offset(s * 0.80f, s * 0.83f),
            stroke * 0.56f,
            StrokeCap.Round,
        )
    }
}
