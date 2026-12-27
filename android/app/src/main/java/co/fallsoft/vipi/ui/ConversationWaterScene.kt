package co.fallsoft.vipi.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive

/**
 * Pure animation cadence policy matching [co.fallsoft.vipi.horizon.LivingHorizonAnimationPolicy].
 * List surfaces (Floor `0` inbox) and calm watermarks (onboarding) pause at a serene cached static
 * layer (`0 FPS`, `~0%` idle CPU) rather than spinning an unbounded 60/90 Hz `withFrameNanos`
 * vector rasterization loop behind the screen. Resting 1:1/group chats also pause unless explicitly
 * opted into [animateMotion].
 */
internal object ConversationWaterAnimationPolicy {
    fun shouldAnimate(
        foreground: Boolean,
        motionEnabled: Boolean,
        systemMotionAllowed: Boolean,
        plainBackground: Boolean,
        listSurface: Boolean,
        calmWatermark: Boolean = false,
        animateMotion: Boolean = false,
    ): Boolean {
        if (!foreground || !motionEnabled || !systemMotionAllowed || plainBackground) return false
        if (listSurface || calmWatermark) return false
        return animateMotion
    }
}

internal data class StaticWaterLayerInput(
    val widthPx: Float,
    val heightPx: Float,
    val density: Float,
    val canvasArgb: Int,
    val inkArgb: Int,
    val dark: Boolean,
    val listSurface: Boolean,
    val calmWatermark: Boolean,
    val plainBackground: Boolean,
    val depth: Float,
    val seed: Int,
    val seconds: Float,
)

internal data class StaticWaterLayerKey(
    val widthPx: Int,
    val heightPx: Int,
    val densityMilli: Int,
    val canvasArgb: Int,
    val inkArgb: Int,
    val dark: Boolean,
    val listSurface: Boolean,
    val calmWatermark: Boolean,
    val plainBackground: Boolean,
    val depthMilli: Int,
    val seed: Int,
    val cycle: Int,
    val secondsDeci: Int,
) {
    companion object {
        const val MAX_STATIC_LAYER_PX = 4096
        private const val CYCLE_LENGTH_SECONDS = 92f

        fun sanitizeSeconds(raw: Float, fallback: Float = 7f): Float =
            if (raw.isFinite() && raw >= 0f && raw <= 1_000_000_000f) raw else fallback

        fun from(input: StaticWaterLayerInput): StaticWaterLayerKey? {
            if (
                !input.widthPx.isFinite() ||
                    !input.heightPx.isFinite() ||
                    input.widthPx <= 1f ||
                    input.heightPx <= 1f
            ) {
                return null
            }
            val safeW = input.widthPx.roundToInt().coerceIn(1, MAX_STATIC_LAYER_PX)
            val safeH = input.heightPx.roundToInt().coerceIn(1, MAX_STATIC_LAYER_PX)
            val safeDensity =
                if (input.density.isFinite() && input.density > 0f) input.density else 1f
            val safeDepth = if (input.depth.isFinite()) input.depth.coerceIn(0f, 1f) else 0f
            val safeSeconds = sanitizeSeconds(input.seconds)
            val cycle = (safeSeconds / CYCLE_LENGTH_SECONDS).toInt()
            return StaticWaterLayerKey(
                widthPx = safeW,
                heightPx = safeH,
                densityMilli = (safeDensity * 1000f).roundToInt(),
                canvasArgb = input.canvasArgb,
                inkArgb = input.inkArgb,
                dark = input.dark,
                listSurface = input.listSurface,
                calmWatermark = input.calmWatermark,
                plainBackground = input.plainBackground,
                depthMilli = (safeDepth * 1000f).roundToInt(),
                seed = input.seed,
                cycle = cycle,
                secondsDeci = (safeSeconds * 10f).roundToInt(),
            )
        }
    }
}

/**
 * Original King mackerel geometry shared with the CSS study. Decoration only: no pointer handler or
 * semantics node, and no work while the app is backgrounded or resting on list/static surfaces.
 * [motionEnabled] is a persisted Appearance preference, independent of immersion.
 */
@Composable
internal fun ConversationWaterScene(
    deep: Boolean,
    motionEnabled: Boolean,
    modifier: Modifier,
    clock: WaterClock,
    plainBackground: Boolean = false,
    listSurface: Boolean = false,
    calmWatermark: Boolean = false,
    animateMotion: Boolean = false,
) {
    val palette = vipiPalette()
    val dark = palette.canvas.luminance() < .5f
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by
        remember(lifecycle) {
            mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val systemMotionAllowed = rememberVipiMotionEnabled()
    val running =
        ConversationWaterAnimationPolicy.shouldAnimate(
            foreground = foreground,
            motionEnabled = motionEnabled,
            systemMotionAllowed = systemMotionAllowed,
            plainBackground = plainBackground,
            listSurface = listSurface,
            calmWatermark = calmWatermark,
            animateMotion = animateMotion,
        )
    // Snapshot once when paused so static frames never subscribe to mutable clock reads.
    val frozenSeconds =
        remember(running, clock.seed) {
            if (running) 0f else StaticWaterLayerKey.sanitizeSeconds(clock.seconds)
        }
    val activeCycle by
        remember(clock, running) {
            derivedStateOf {
                val secs =
                    StaticWaterLayerKey.sanitizeSeconds(
                        if (running) clock.seconds else frozenSeconds
                    )
                (secs / 92f).toInt()
            }
        }
    val passes = remember(clock.seed, activeCycle) { mackerelSchool(clock.seed, activeCycle) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var prior = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (prior != 0L) clock.seconds += (now - prior).coerceAtLeast(0L) / 1_000_000_000f
                prior = now
            }
        }
    }
    val depth by
        animateFloatAsState(
            if (deep) 1f else 0f,
            animationSpec = if (running) tween(320) else snap(),
            label = "Water depth",
        )
    val (shallowWater, deepWater) =
        remember(listSurface, dark) {
            when {
                listSurface && dark ->
                    listOf(Color(0xFF221B22), Color(0xFF27212A), Color(0xFF292530)) to
                        listOf(Color(0xFF221B22), Color(0xFF25212A), Color(0xFF24232D))
                listSurface ->
                    listOf(Color(0xFFFFF8EF), Color(0xFFF7EFE6), Color(0xFFF0E5DA)) to
                        listOf(Color(0xFFFFF8EF), Color(0xFFF4EEE6), Color(0xFFEDE8E0))
                dark ->
                    listOf(Color(0xFF221B22), Color(0xFF292934), Color(0xFF273C45)) to
                        listOf(Color(0xFF24202C), Color(0xFF243542), Color(0xFF142C3A))
                else ->
                    listOf(Color(0xFFFFF8EF), Color(0xFFF3E9DF), Color(0xFFD5DEDB)) to
                        listOf(Color(0xFFF4F0E7), Color(0xFFDBE2DF), Color(0xFFC1D1D1))
            }
        }
    // The grain repeats every 13 cells. Rasterize one transparent tile when density
    // or colors change, instead of sending thousands of circles to the GPU per scene.
    val density = LocalDensity.current
    val grain =
        remember(density.density, palette.ink, listSurface) {
            val stepPx = with(density) { (if (listSurface) 7 else 12).dp.toPx() }
            val side = kotlin.math.ceil(13 * stepPx).toInt().coerceAtLeast(1)
            val cell = side / 13f
            val image = ImageBitmap(side, side)
            val tile = androidx.compose.ui.graphics.Canvas(image)
            val paint =
                Paint().apply {
                    color = palette.ink.copy(alpha = if (listSurface) .055f else .025f)
                }
            val radius = with(density) { (if (listSurface) .32f else .22f).dp.toPx() }
            // Adjacent cells can straddle either edge. Include their wrapped ink on the tile.
            for (row in -1..13) for (column in -1..13) {
                val jitter = Math.floorMod(row * 31 + column * 17, 13) / 13f
                tile.drawCircle(
                    Offset((column + jitter) * cell, (row + 1f - jitter) * cell),
                    radius,
                    paint,
                )
            }
            ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
        }
    if (!running) {
        val staticLayer = rememberGraphicsLayer()
        val cachedKey = remember { arrayOfNulls<StaticWaterLayerKey>(1) }
        val renderSeconds = frozenSeconds
        val waterColors =
            remember(shallowWater, deepWater, depth) {
                shallowWater.indices.map { lerp(shallowWater[it], deepWater[it], depth) }
            }
        val mackerelAlpha =
            androidx.compose.ui.util.lerp(
                mackerelOpacity(listSurface, calmWatermark, deep = false, dark = dark),
                mackerelOpacity(listSurface, calmWatermark, deep = true, dark = dark),
                depth,
            )
        Box(
            modifier.clipToBounds().drawWithCache {
                val key =
                    StaticWaterLayerKey.from(
                        StaticWaterLayerInput(
                            widthPx = size.width,
                            heightPx = size.height,
                            density = density.density,
                            canvasArgb = palette.canvas.toArgb(),
                            inkArgb = palette.ink.toArgb(),
                            dark = dark,
                            listSurface = listSurface,
                            calmWatermark = calmWatermark,
                            plainBackground = plainBackground,
                            depth = depth,
                            seed = clock.seed,
                            seconds = renderSeconds,
                        )
                    ) ?: return@drawWithCache onDrawBehind {}
                if (cachedKey[0] != key) {
                    staticLayer.record(size = IntSize(key.widthPx, key.heightPx)) {
                        drawWaterBaseLayer(
                            canvasColor = palette.canvas,
                            plainBackground = plainBackground,
                            waterColors = waterColors,
                            listSurface = listSurface,
                            dark = dark,
                        )
                        if (!plainBackground) {
                            drawWaterAnimatedLayer(
                                seconds = renderSeconds,
                                passes = passes,
                                opacity = mackerelAlpha,
                                calmWatermark = calmWatermark,
                                listSurface = listSurface,
                                dark = dark,
                            )
                            drawRect(grain)
                        }
                    }
                    cachedKey[0] = key
                }
                onDrawBehind { drawLayer(staticLayer) }
            }
        )
        return
    }
    // Each layer has its own display list. Only the middle layer reads the clock.
    Box(modifier.clipToBounds()) {
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            drawWaterBaseLayer(
                canvasColor = palette.canvas,
                plainBackground = plainBackground,
                waterColors =
                    shallowWater.indices.map { lerp(shallowWater[it], deepWater[it], depth) },
                listSurface = listSurface,
                dark = dark,
            )
        }
        if (!plainBackground) {
            Canvas(Modifier.matchParentSize().graphicsLayer()) {
                val opacity =
                    androidx.compose.ui.util.lerp(
                        mackerelOpacity(listSurface, calmWatermark, deep = false, dark = dark),
                        mackerelOpacity(listSurface, calmWatermark, deep = true, dark = dark),
                        depth,
                    )
                drawWaterAnimatedLayer(
                    seconds = clock.seconds,
                    passes = passes,
                    opacity = opacity,
                    calmWatermark = calmWatermark,
                    listSurface = listSurface,
                    dark = dark,
                )
            }
            Canvas(Modifier.matchParentSize().graphicsLayer()) { drawRect(grain) }
        }
    }
}

private fun DrawScope.drawWaterBaseLayer(
    canvasColor: Color,
    plainBackground: Boolean,
    waterColors: List<Color>,
    listSurface: Boolean,
    dark: Boolean,
) {
    drawRect(canvasColor)
    if (plainBackground) return
    drawRect(Brush.verticalGradient(waterColors))
    if (listSurface) {
        // A single continuous print/water texture, including the first rows.
        // Fixed geometry keeps the texture tactile even with motion paused.
        val pigment = if (dark) Color(0xFFC294A4) else Color(0xFF9A6370)
        repeat(17) { i ->
            val center =
                Offset(
                    size.width * (((i * 37 + 13) % 101) / 100f),
                    size.height * (((i * 29 + 7) % 103) / 102f),
                )
            val radius = (70 + (i * 17 % 60)).dp.toPx()
            drawCircle(
                Brush.radialGradient(
                    listOf(pigment.copy(alpha = .055f), Color.Transparent),
                    center,
                    radius,
                ),
                radius,
                center,
            )
        }
        repeat(9) { i ->
            val y = size.height * (i + .35f) / 9f
            val ripple =
                Path().apply {
                    moveTo(-size.width * .1f, y)
                    cubicTo(
                        size.width * .24f,
                        y - 18.dp.toPx(),
                        size.width * .62f,
                        y + 20.dp.toPx(),
                        size.width * 1.1f,
                        y - 5.dp.toPx(),
                    )
                }
            drawPath(ripple, pigment.copy(alpha = .10f), style = Stroke(.7.dp.toPx()))
        }
    }
}

private fun DrawScope.drawWaterAnimatedLayer(
    seconds: Float,
    passes: List<MackerelPass>,
    opacity: Float,
    calmWatermark: Boolean,
    listSurface: Boolean,
    dark: Boolean,
) {
    val ray = (sin(seconds / 20f) * size.width * .05f)
    repeat(3) { i ->
        val x = size.width * (i * .43f - .3f) + ray
        val p =
            Path().apply {
                moveTo(x, 0f)
                lineTo(x + size.width * .22f, 0f)
                lineTo(x + size.width * .7f, size.height)
                lineTo(x + size.width * .38f, size.height)
                close()
            }
        drawPath(p, Color.White.copy(alpha = waterSceneRayOpacity(calmWatermark, dark)))
    }
    val time = seconds % 92f
    for (pass in passes) {
        val progress = (time - pass.start) / pass.duration
        if (progress !in 0f..1f) continue
        val width = (size.width * pass.width).coerceAtMost(360.dp.toPx())
        val scale = width / 640f
        val glide = progress + .018f * sin(progress * 6.283185f)
        val distance = glide * (size.width + width)
        val x = if (pass.right) distance - width else size.width + width - distance
        val phase = progress * 6.28f + pass.lane * 7f
        val y = size.height * (pass.lane + pass.sway * sin(phase)) - 84f * scale
        withTransform({
            translate(x, y)
            scale(if (pass.right) scale else -scale, scale, Offset.Zero)
            rotate(1.8f * sin(phase + .8f), Offset(320f, 84f))
        }) {
            drawKingMackerel(
                opacity * pass.opacity,
                (time - pass.start) * pass.tailRate + pass.tailPhase,
            )
        }
    }
    val bubbleColor = if (dark) Color(0xFFBBD0D2) else Color(0xFF8B8A8C)
    listOf(.13f, .86f, .72f, .41f).forEachIndexed { i, x ->
        val duration = listOf(17f, 23f, 27f, 29f)[i]
        val fraction = ((seconds + i * 7) % duration) / duration
        val radius = listOf(3.5f, 2.5f, 4.5f, 2f)[i].dp.toPx()
        val center =
            Offset(
                size.width * x + sin(fraction * 3f) * 9.dp.toPx(),
                size.height * (1f - fraction),
            )
        val bubbleScale = waterSceneBubbleScale(calmWatermark, listSurface)
        val alpha = (sin(fraction * Math.PI).toFloat() * bubbleScale).coerceIn(0f, bubbleScale)
        drawCircle(
            bubbleColor.copy(alpha = alpha),
            radius,
            center,
            style = Stroke(.65.dp.toPx()),
        )
    }
}

private data class FishPart(
    val path: Path,
    val color: Color = Color.Unspecified,
    val brush: Brush? = null,
    val stroke: Float = 0f,
    val alpha: Float = 1f,
    val tail: Boolean = false,
)

private fun path(value: String): Path = PathParser().parsePathString(value).toPath()

private val silver =
    Brush.verticalGradient(
        listOf(
            Color(0xFF56656C),
            Color(0xFF91A6AB),
            Color(0xFFE4E9E4),
            Color(0xFFB5C7C7),
            Color(0xFF728F95),
        ),
        38f,
        128f,
    )
private val fin = Brush.verticalGradient(listOf(Color(0xFF526D77), Color(0xFFA5BABD)), 45f, 122f)
private val fishParts =
    listOf(
        FishPart(
            path("M137 81C103 65 81 37 49 20L76 78L43 148C84 126 110 104 138 97L161 89Z"),
            brush = fin,
            alpha = 1.0f,
            tail = true,
        ),
        FishPart(
            path("M55 28L91 84L49 142M91 84L139 89"),
            color = Color(0xFFD6E3DF),
            stroke = 2f,
            alpha = 0.45f,
            tail = true,
        ),
        FishPart(
            path("M238 48L276 11L298 49M346 48L377 31L390 53M340 119L368 144L380 116"),
            brush = fin,
            alpha = 1.0f,
            tail = false,
        ),
        FishPart(
            path(
                "M132 81C193 65 230 43 326 43C427 42 495 54 557 72L603 89L566 101C497 124 405 130 315 124C238 119 182 101 133 97L111 89Z"
            ),
            brush = silver,
            alpha = 1.0f,
            tail = false,
        ),
        FishPart(
            path(
                "M132 81C193 65 230 43 326 43C427 42 495 54 557 72L603 89L566 101C497 124 405 130 315 124C238 119 182 101 133 97L111 89Z"
            ),
            color = Color(0xFF5E7880),
            stroke = 1.5f,
            alpha = 1.0f,
            tail = false,
        ),
        FishPart(
            path("M159 81C229 67 277 52 335 53C427 51 500 62 555 77"),
            color = Color(0xFFD7E6E2),
            stroke = 2f,
            alpha = 0.5f,
            tail = false,
        ),
        FishPart(
            path("M544 70C529 77 526 98 538 108M550 76C542 85 541 95 548 102"),
            color = Color(0xFF5D7881),
            stroke = 2f,
            alpha = 1.0f,
            tail = false,
        ),
        FishPart(
            path("M533 93L465 105L496 82Z"),
            color = Color(0xFF5D7881),
            alpha = 0.8f,
            tail = false,
        ),
        FishPart(
            path(
                "M533 78C491 71 461 70 430 70C411 69 405 72 391 75C378 79 368 78 357 88C344 102 329 107 305 107C251 104 207 94 155 90"
            ),
            color = Color(0xFF405E6B),
            stroke = 2.5f,
            alpha = 1.0f,
            tail = false,
        ),
        FishPart(
            path(
                "M453 51L462 41L472 55M427 48L435 39L444 50M404 47L412 38L421 49M438 122L447 132L456 119M411 126L419 136L429 124M385 126L392 135L401 125"
            ),
            color = Color(0xFF647F89),
            alpha = 1.0f,
            tail = false,
        ),
        FishPart(
            path("M572 93L600 89"),
            color = Color(0xFF526D77),
            stroke = 2f,
            alpha = 1.0f,
            tail = false,
        ),
    )

private fun DrawScope.drawKingMackerel(alpha: Float, tailPhase: Float) {
    fishParts.forEach { part ->
        fun DrawScope.paint() {
            val style = if (part.stroke > 0) Stroke(part.stroke, cap = StrokeCap.Round) else Fill
            if (part.brush != null)
                drawPath(part.path, part.brush, alpha = alpha * part.alpha, style = style)
            else drawPath(part.path, part.color, alpha = alpha * part.alpha, style = style)
        }
        if (part.tail)
            withTransform({ scale(.91f + sin(tailPhase) * .09f, 1f, Offset(138f, 88f)) }) {
                paint()
            }
        else paint()
    }
    drawCircle(Color(0xFF243E4B), 5f, Offset(560f, 79f), alpha = alpha)
    drawCircle(Color(0xFFF6F5E9), 1.8f, Offset(561f, 78f), alpha = alpha)
}
