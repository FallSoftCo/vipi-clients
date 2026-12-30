package co.fallsoft.vipi.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the bespoke, static illustrated wallpaper pattern for any [ConversationWallpaper].
 *
 * All non-[ConversationWallpaper.MAMBO] wallpapers contain ZERO swimming fish.
 * [ConversationWallpaper.MAMBO] full-screen conversations render [ConversationWaterScene]; the
 * picker preview tile uses [drawMamboMiniPreview] so tiles stay static and crisp.
 */
internal fun DrawScope.drawIllustratedWallpaper(
    wallpaper: ConversationWallpaper,
    palette: VipiPalette,
    dark: Boolean,
    listSurface: Boolean = false,
    calmWatermark: Boolean = false,
    miniPreview: Boolean = false,
) {
    val alphaScale =
        when {
            calmWatermark -> 0.55f
            listSurface -> 0.65f
            else -> 1f
        }
    when (wallpaper) {
        ConversationWallpaper.PLAIN -> drawRect(palette.canvas)
        ConversationWallpaper.MAMBO -> drawMamboMiniPreview(palette, dark)
        ConversationWallpaper.STUDIO_LINEN ->
            drawStudioLinenWallpaper(palette, dark, alphaScale, miniPreview)
        ConversationWallpaper.TERRACOTTA ->
            drawTerracottaWallpaper(palette, dark, alphaScale, miniPreview)
        ConversationWallpaper.BOTANICAL_MATCHA ->
            drawBotanicalMatchaWallpaper(palette, dark, alphaScale, miniPreview)
        ConversationWallpaper.STARLIGHT ->
            drawStarlightWallpaper(palette, dark, alphaScale, miniPreview)
        ConversationWallpaper.COASTAL ->
            drawCoastalWallpaper(palette, dark, alphaScale, miniPreview)
    }
}

/** Static thumbnail preview for the Mambo fish theme tile (zero animation loop). */
private fun DrawScope.drawMamboMiniPreview(palette: VipiPalette, dark: Boolean) {
    val waterStops =
        if (dark) listOf(Color(0xFF221B22), Color(0xFF292934), Color(0xFF243A44))
        else listOf(Color(0xFFFFF8EF), Color(0xFFF2EAE0), Color(0xFFD2DEDB))
    drawRect(Brush.verticalGradient(waterStops))
    // Sunlit diagonal rays
    val rayColor = Color.White.copy(alpha = if (dark) 0.045f else 0.22f)
    val ray =
        Path().apply {
            moveTo(size.width * 0.14f, 0f)
            lineTo(size.width * 0.38f, 0f)
            lineTo(size.width * 0.78f, size.height)
            lineTo(size.width * 0.48f, size.height)
            close()
        }
    drawPath(ray, rayColor)
    // Gentle ripple contour
    val rippleColor =
        if (dark) Color(0xFF9AC0C8).copy(alpha = 0.24f) else Color(0xFF6B8A90).copy(alpha = 0.20f)
    val ripple =
        Path().apply {
            moveTo(0f, size.height * 0.68f)
            cubicTo(
                size.width * 0.32f,
                size.height * 0.61f,
                size.width * 0.68f,
                size.height * 0.75f,
                size.width,
                size.height * 0.67f,
            )
        }
    drawPath(ripple, rippleColor, style = Stroke(1.dp.toPx()))
    // Subtle minimalist swimming mackerel silhouette (exclusive to Mambo!)
    val fishAlpha = if (dark) 0.34f else 0.28f
    val fishTint = if (dark) Color(0xFFBFD4D8) else Color(0xFF526D77)
    val cx = size.width * 0.56f
    val cy = size.height * 0.62f
    val fw = size.width * 0.58f
    val fh = fw * 0.22f
    val fishBody =
        Path().apply {
            moveTo(cx - fw * 0.38f, cy)
            cubicTo(
                cx - fw * 0.18f,
                cy - fh * 0.65f,
                cx + fw * 0.22f,
                cy - fh * 0.55f,
                cx + fw * 0.48f,
                cy,
            )
            cubicTo(
                cx + fw * 0.22f,
                cy + fh * 0.55f,
                cx - fw * 0.18f,
                cy + fh * 0.65f,
                cx - fw * 0.38f,
                cy,
            )
            close()
            // Forked tail
            moveTo(cx - fw * 0.34f, cy)
            lineTo(cx - fw * 0.54f, cy - fh * 0.62f)
            lineTo(cx - fw * 0.46f, cy)
            lineTo(cx - fw * 0.54f, cy + fh * 0.62f)
            close()
        }
    drawPath(fishBody, fishTint.copy(alpha = fishAlpha))
    drawCircle(
        palette.canvas.copy(alpha = fishAlpha * 1.4f),
        fh * 0.08f,
        Offset(cx + fw * 0.32f, cy - fh * 0.1f),
    )
}

/** Studio / Linen: warm editorial stationery paper with woven grain & botanical line sketches. */
private fun DrawScope.drawStudioLinenWallpaper(
    palette: VipiPalette,
    dark: Boolean,
    alphaScale: Float,
    miniPreview: Boolean,
) {
    val washBottom = if (dark) Color(0xFF282621) else Color(0xFFF0E8DA)
    drawRect(Brush.verticalGradient(listOf(palette.canvas, washBottom)))

    val weaveTint =
        (if (dark) Color(0xFFD6CEC0) else Color(0xFF8C7E6A)).copy(
            alpha = (if (dark) 0.06f else 0.075f) * alphaScale
        )
    val weaveStep = if (miniPreview) 9.dp.toPx() else 22.dp.toPx()
    val strokeThin = if (miniPreview) 0.45.dp.toPx() else 0.6.dp.toPx()
    var y = weaveStep * 0.5f
    while (y < size.height) {
        drawLine(weaveTint, Offset(0f, y), Offset(size.width, y), strokeWidth = strokeThin)
        y += weaveStep
    }
    var x = weaveStep * 0.5f
    while (x < size.width) {
        drawLine(
            weaveTint.copy(alpha = weaveTint.alpha * 0.65f),
            Offset(x, 0f),
            Offset(x, size.height),
            strokeWidth = strokeThin,
        )
        x += weaveStep
    }

    // Subtle editorial margin rule
    if (!miniPreview) {
        val marginX = size.width * 0.09f
        drawLine(
            palette.action.copy(alpha = 0.07f * alphaScale),
            Offset(marginX, 0f),
            Offset(marginX, size.height),
            strokeWidth = 0.9.dp.toPx(),
        )
    }

    // Delicate fine-line botanical sprig sketches
    val ink =
        (if (dark) Color(0xFFC5CEB9) else Color(0xFF5A6652)).copy(
            alpha = (if (dark) 0.22f else 0.20f) * alphaScale
        )
    val sprigStroke = if (miniPreview) 0.9.dp.toPx() else 1.25.dp.toPx()
    drawBotanicalSprig(
        origin = Offset(size.width * 0.86f, size.height * 0.96f),
        length = size.height * (if (miniPreview) 0.46f else 0.34f),
        angleDeg = -26f,
        color = ink,
        strokeWidth = sprigStroke,
    )
    drawBotanicalSprig(
        origin = Offset(size.width * 0.14f, size.height * 0.04f),
        length = size.height * (if (miniPreview) 0.38f else 0.28f),
        angleDeg = 152f,
        color = ink.copy(alpha = ink.alpha * 0.82f),
        strokeWidth = sprigStroke,
    )
    if (!miniPreview) {
        drawBotanicalSprig(
            origin = Offset(size.width * 0.04f, size.height * 0.62f),
            length = size.height * 0.22f,
            angleDeg = 32f,
            color = ink.copy(alpha = ink.alpha * 0.68f),
            strokeWidth = sprigStroke,
        )
        drawBotanicalSprig(
            origin = Offset(size.width * 0.94f, size.height * 0.36f),
            length = size.height * 0.20f,
            angleDeg = -148f,
            color = ink.copy(alpha = ink.alpha * 0.62f),
            strokeWidth = sprigStroke,
        )
    }
}

private fun DrawScope.drawBotanicalSprig(
    origin: Offset,
    length: Float,
    angleDeg: Float,
    color: Color,
    strokeWidth: Float,
) {
    withTransform({
        translate(origin.x, origin.y)
        rotate(angleDeg, Offset.Zero)
    }) {
        val stem =
            Path().apply {
                moveTo(0f, 0f)
                cubicTo(
                    -length * 0.08f,
                    -length * 0.34f,
                    length * 0.10f,
                    -length * 0.68f,
                    -length * 0.02f,
                    -length,
                )
            }
        drawPath(stem, color, style = Stroke(strokeWidth, cap = StrokeCap.Round))
        val leafStops = listOf(0.24f, 0.44f, 0.64f, 0.82f)
        leafStops.forEachIndexed { idx, t ->
            val side = if (idx % 2 == 0) 1f else -1f
            val leafLen = length * (0.20f - idx * 0.02f)
            val baseX = sin(t * 3.1f) * length * 0.03f
            val baseY = -length * t
            val leaf =
                Path().apply {
                    moveTo(baseX, baseY)
                    quadraticTo(
                        baseX + side * leafLen * 0.55f,
                        baseY - leafLen * 0.12f,
                        baseX + side * leafLen,
                        baseY - leafLen * 0.52f,
                    )
                    quadraticTo(
                        baseX + side * leafLen * 0.42f,
                        baseY - leafLen * 0.68f,
                        baseX,
                        baseY,
                    )
                    close()
                }
            drawPath(leaf, color.copy(alpha = color.alpha * 0.28f))
            drawPath(leaf, color, style = Stroke(strokeWidth * 0.8f, cap = StrokeCap.Round))
        }
    }
}

/** Terracotta / Sunset: warm desert clay arches & soft sunset horizon glow. */
private fun DrawScope.drawTerracottaWallpaper(
    palette: VipiPalette,
    dark: Boolean,
    alphaScale: Float,
    miniPreview: Boolean,
) {
    val skyTop = if (dark) Color(0xFF281B18) else Color(0xFFFDEEE1)
    val skyMid = if (dark) Color(0xFF3A241E) else Color(0xFFF7DBC7)
    val clayFloor = if (dark) Color(0xFF1F1512) else Color(0xFFF2DFD1)
    drawRect(Brush.verticalGradient(listOf(skyTop, skyMid, clayFloor)))

    // Soft sunset horizon glow orb
    val sunCenter = Offset(size.width * 0.72f, size.height * 0.26f)
    val sunRadius = size.width * (if (miniPreview) 0.56f else 0.44f)
    val sunGlowColor =
        (if (dark) Color(0xFFE88A65) else Color(0xFFF49D72)).copy(
            alpha = (if (dark) 0.26f else 0.34f) * alphaScale
        )
    drawCircle(
        Brush.radialGradient(listOf(sunGlowColor, Color.Transparent), sunCenter, sunRadius),
        sunRadius,
        sunCenter,
    )
    drawCircle(
        color =
            (if (dark) Color(0xFFF2AD88) else Color(0xFFEF9364)).copy(
                alpha = (if (dark) 0.22f else 0.26f) * alphaScale
            ),
        radius = size.width * (if (miniPreview) 0.14f else 0.09f),
        center = sunCenter,
    )

    // Layered desert clay arches anchored cleanly along bottom horizon
    val archBack =
        (if (dark) Color(0xFF6B3C2D) else Color(0xFFE4AE92)).copy(
            alpha = (if (dark) 0.28f else 0.30f) * alphaScale
        )
    val archMid =
        (if (dark) Color(0xFF8C4E38) else Color(0xFFD68D6D)).copy(
            alpha = (if (dark) 0.22f else 0.24f) * alphaScale
        )
    val archFront =
        (if (dark) Color(0xFF4F2B20) else Color(0xFFCC7C5A)).copy(
            alpha = (if (dark) 0.28f else 0.18f) * alphaScale
        )

    drawClayArch(
        Offset(size.width * 0.28f, size.height),
        size.width * 0.54f,
        size.height * 0.42f,
        archBack,
    )
    drawClayArch(
        Offset(size.width * 0.76f, size.height),
        size.width * 0.62f,
        size.height * 0.52f,
        archMid,
    )
    drawClayArch(
        Offset(size.width * 0.52f, size.height),
        size.width * 0.42f,
        size.height * 0.28f,
        archFront,
    )

    // Subtle arched dune line accents
    val lineTint = palette.action.copy(alpha = (if (dark) 0.16f else 0.12f) * alphaScale)
    val dune =
        Path().apply {
            moveTo(0f, size.height * 0.78f)
            cubicTo(
                size.width * 0.30f,
                size.height * 0.70f,
                size.width * 0.68f,
                size.height * 0.84f,
                size.width,
                size.height * 0.75f,
            )
        }
    drawPath(dune, lineTint, style = Stroke(if (miniPreview) 0.9.dp.toPx() else 1.3.dp.toPx()))
}

private fun DrawScope.drawClayArch(
    bottomCenter: Offset,
    width: Float,
    height: Float,
    color: Color,
) {
    val halfW = width * 0.5f
    val archRadius = halfW
    val topY = (bottomCenter.y - height).coerceAtLeast(0f)
    val springY = (topY + archRadius).coerceAtMost(bottomCenter.y)
    val path =
        Path().apply {
            moveTo(bottomCenter.x - halfW, bottomCenter.y)
            lineTo(bottomCenter.x - halfW, springY)
            cubicTo(
                bottomCenter.x - halfW,
                topY + archRadius * 0.44f,
                bottomCenter.x - halfW * 0.56f,
                topY,
                bottomCenter.x,
                topY,
            )
            cubicTo(
                bottomCenter.x + halfW * 0.56f,
                topY,
                bottomCenter.x + halfW,
                topY + archRadius * 0.44f,
                bottomCenter.x + halfW,
                springY,
            )
            lineTo(bottomCenter.x + halfW, bottomCenter.y)
            close()
        }
    drawPath(path, color)
}

/** Botanical / Matcha: calm sage & jade botanical leaf silhouettes with soft watercolor pools. */
private fun DrawScope.drawBotanicalMatchaWallpaper(
    palette: VipiPalette,
    dark: Boolean,
    alphaScale: Float,
    miniPreview: Boolean,
) {
    val bottomWash = if (dark) Color(0xFF1A281A) else Color(0xFFE6EEDC)
    drawRect(Brush.verticalGradient(listOf(palette.canvas, bottomWash)))

    // Soft jade watercolor orbs
    val poolA =
        (if (dark) Color(0xFF476A45) else Color(0xFFBBD4AE)).copy(
            alpha = (if (dark) 0.24f else 0.26f) * alphaScale
        )
    val poolB =
        (if (dark) Color(0xFF2D5444) else Color(0xFFC2DBC9)).copy(
            alpha = (if (dark) 0.22f else 0.24f) * alphaScale
        )
    drawCircle(
        Brush.radialGradient(
            listOf(poolA, Color.Transparent),
            Offset(size.width * 0.18f, size.height * 0.22f),
            size.width * 0.56f,
        ),
        size.width * 0.56f,
        Offset(size.width * 0.18f, size.height * 0.22f),
    )
    drawCircle(
        Brush.radialGradient(
            listOf(poolB, Color.Transparent),
            Offset(size.width * 0.85f, size.height * 0.72f),
            size.width * 0.62f,
        ),
        size.width * 0.62f,
        Offset(size.width * 0.85f, size.height * 0.72f),
    )

    val deepLeaf =
        (if (dark) Color(0xFF7FA979) else Color(0xFF567F52)).copy(
            alpha = (if (dark) 0.22f else 0.18f) * alphaScale
        )
    val softLeaf =
        (if (dark) Color(0xFF567D54) else Color(0xFF83A87A)).copy(
            alpha = (if (dark) 0.22f else 0.16f) * alphaScale
        )

    // Sweeping botanical stems & rounded leaf silhouettes
    drawBotanicalBranch(
        base = Offset(size.width * 0.08f, size.height * 1.02f),
        tip = Offset(size.width * 0.54f, size.height * 0.56f),
        color = deepLeaf,
        leafScale = if (miniPreview) 1.05f else 0.92f,
    )
    drawBotanicalBranch(
        base = Offset(size.width * 0.96f, size.height * 0.04f),
        tip = Offset(size.width * 0.52f, size.height * 0.36f),
        color = softLeaf,
        leafScale = if (miniPreview) 0.95f else 0.82f,
    )
    if (!miniPreview) {
        drawBotanicalBranch(
            base = Offset(size.width * 0.94f, size.height * 0.94f),
            tip = Offset(size.width * 0.66f, size.height * 0.66f),
            color = softLeaf.copy(alpha = softLeaf.alpha * 0.85f),
            leafScale = 0.75f,
        )
    }
}

private fun DrawScope.drawBotanicalBranch(
    base: Offset,
    tip: Offset,
    color: Color,
    leafScale: Float,
) {
    val mid = Offset((base.x + tip.x) * 0.5f - (tip.y - base.y) * 0.08f, (base.y + tip.y) * 0.5f)
    val stem =
        Path().apply {
            moveTo(base.x, base.y)
            quadraticTo(mid.x, mid.y, tip.x, tip.y)
        }
    drawPath(
        stem,
        color.copy(alpha = color.alpha * 0.9f),
        style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round),
    )
    val dx = tip.x - base.x
    val dy = tip.y - base.y
    val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    val baseAngle = kotlin.math.atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI
    val leafPositions = listOf(0.26f, 0.48f, 0.70f, 0.90f)
    leafPositions.forEachIndexed { idx, t ->
        val px = (1 - t) * (1 - t) * base.x + 2 * (1 - t) * t * mid.x + t * t * tip.x
        val py = (1 - t) * (1 - t) * base.y + 2 * (1 - t) * t * mid.y + t * t * tip.y
        val side = if (idx % 2 == 0) 1f else -1f
        val leafLen = dist * 0.22f * leafScale * (1f - idx * 0.08f)
        val leafWid = leafLen * 0.46f
        withTransform({
            translate(px, py)
            rotate((baseAngle + side * 42f).toFloat(), Offset.Zero)
        }) {
            val blade =
                Path().apply {
                    moveTo(0f, 0f)
                    cubicTo(
                        leafLen * 0.28f,
                        -leafWid,
                        leafLen * 0.78f,
                        -leafWid * 0.72f,
                        leafLen,
                        0f,
                    )
                    cubicTo(leafLen * 0.78f, leafWid * 0.72f, leafLen * 0.28f, leafWid, 0f, 0f)
                    close()
                }
            drawPath(blade, color)
        }
    }
}

/**
 * Starlight / Indigo: peaceful night sky with delicate starlight, constellations & crescent moon.
 */
private fun DrawScope.drawStarlightWallpaper(
    palette: VipiPalette,
    dark: Boolean,
    alphaScale: Float,
    miniPreview: Boolean,
) {
    val skyTop = if (dark) Color(0xFF0E1122) else Color(0xFFE3E6F6)
    val skyMid = if (dark) Color(0xFF181D36) else Color(0xFFECEEF9)
    val skyHorizon = if (dark) Color(0xFF23294B) else Color(0xFFF3F3FA)
    drawRect(Brush.verticalGradient(listOf(skyTop, skyMid, skyHorizon)))

    // Soft indigo horizon shimmer
    val shimmer =
        (if (dark) Color(0xFF7D8BE0) else Color(0xFF8C96D6)).copy(
            alpha = (if (dark) 0.16f else 0.18f) * alphaScale
        )
    drawCircle(
        Brush.radialGradient(
            listOf(shimmer, Color.Transparent),
            Offset(size.width * 0.78f, size.height * 0.20f),
            size.width * 0.56f,
        ),
        size.width * 0.56f,
        Offset(size.width * 0.78f, size.height * 0.20f),
    )

    // Delicate crescent moon shimmer
    val moonCenter = Offset(size.width * 0.78f, size.height * 0.19f)
    val moonRadius = size.width * (if (miniPreview) 0.13f else 0.068f)
    val moonColor =
        (if (dark) Color(0xFFF3EBC8) else Color(0xFF4A5394)).copy(
            alpha = (if (dark) 0.78f else 0.34f) * alphaScale
        )
    drawCircle(moonColor, moonRadius, moonCenter)
    drawCircle(
        color = skyTop,
        radius = moonRadius * 0.84f,
        center = Offset(moonCenter.x + moonRadius * 0.38f, moonCenter.y - moonRadius * 0.18f),
    )

    // Scattered stars + four-point sparkle accents
    val starColor =
        (if (dark) Color(0xFFE7EBFF) else Color(0xFF424B8C)).copy(
            alpha = (if (dark) 0.65f else 0.30f) * alphaScale
        )
    val starCoords =
        listOf(
            Triple(0.16f, 0.14f, 1.0f),
            Triple(0.32f, 0.24f, 0.65f),
            Triple(0.24f, 0.42f, 0.85f),
            Triple(0.56f, 0.12f, 0.6f),
            Triple(0.48f, 0.34f, 0.9f),
            Triple(0.84f, 0.44f, 0.75f),
            Triple(0.68f, 0.62f, 0.95f),
            Triple(0.20f, 0.72f, 0.7f),
            Triple(0.42f, 0.82f, 0.8f),
            Triple(0.88f, 0.80f, 0.65f),
            Triple(0.12f, 0.54f, 0.5f),
            Triple(0.60f, 0.88f, 0.6f),
        )
    // Subtle constellation hairlines
    val lineTint = starColor.copy(alpha = starColor.alpha * 0.28f)
    val linkIndices = listOf(0 to 1, 1 to 4, 4 to 3, 2 to 7, 6 to 8)
    for ((a, b) in linkIndices) {
        drawLine(
            lineTint,
            Offset(size.width * starCoords[a].first, size.height * starCoords[a].second),
            Offset(size.width * starCoords[b].first, size.height * starCoords[b].second),
            strokeWidth = if (miniPreview) 0.45.dp.toPx() else 0.7.dp.toPx(),
        )
    }
    starCoords.forEachIndexed { idx, (fx, fy, weight) ->
        val center = Offset(size.width * fx, size.height * fy)
        val dotR = (if (miniPreview) 1.3f else 1.8f).dp.toPx() * weight
        if (idx % 3 == 0) {
            drawFourPointStar(center, dotR * 2.8f, starColor.copy(alpha = starColor.alpha * weight))
        } else {
            drawCircle(starColor.copy(alpha = starColor.alpha * weight), dotR, center)
        }
    }
}

private fun DrawScope.drawFourPointStar(center: Offset, radius: Float, color: Color) {
    val inner = radius * 0.24f
    val path =
        Path().apply {
            for (i in 0 until 8) {
                val r = if (i % 2 == 0) radius else inner
                val angle = i * PI / 4.0 - PI / 2.0
                val px = center.x + (cos(angle) * r).toFloat()
                val py = center.y + (sin(angle) * r).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
    drawPath(path, color)
}

/** Coastal / Tide: soft sea-glass waves & gentle tide contour lines (zero fish!). */
private fun DrawScope.drawCoastalWallpaper(
    palette: VipiPalette,
    dark: Boolean,
    alphaScale: Float,
    miniPreview: Boolean,
) {
    val top = if (dark) Color(0xFF142225) else Color(0xFFECF6F6)
    val bottom = if (dark) Color(0xFF1D393E) else Color(0xFFCDE5E6)
    drawRect(Brush.verticalGradient(listOf(top, palette.canvas, bottom)))

    val bands = listOf(0.54f, 0.68f, 0.80f, 0.90f)
    val bandColors =
        if (dark) {
            listOf(Color(0xFF284F55), Color(0xFF21464C), Color(0xFF2E5E66), Color(0xFF1A3A40))
        } else {
            listOf(Color(0xFFD2EAEA), Color(0xFFBAE0E1), Color(0xFFA2D2D5), Color(0xFFC5E3E4))
        }
    val contourStroke =
        (if (dark) Color(0xFF9AD9DF) else Color(0xFF3E7880)).copy(
            alpha = (if (dark) 0.20f else 0.16f) * alphaScale
        )
    bands.forEachIndexed { idx, fracY ->
        val y0 = size.height * fracY
        val amp = size.height * (0.025f + (idx % 2) * 0.012f)
        val phaseShift = idx * 0.18f
        val waveFill =
            Path().apply {
                moveTo(0f, y0)
                cubicTo(
                    size.width * (0.28f + phaseShift * 0.2f),
                    y0 - amp,
                    size.width * (0.68f - phaseShift * 0.2f),
                    y0 + amp,
                    size.width,
                    y0 - amp * 0.25f,
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
        drawPath(waveFill, bandColors[idx].copy(alpha = (if (dark) 0.34f else 0.36f) * alphaScale))
        val crest =
            Path().apply {
                moveTo(0f, y0)
                cubicTo(
                    size.width * (0.28f + phaseShift * 0.2f),
                    y0 - amp,
                    size.width * (0.68f - phaseShift * 0.2f),
                    y0 + amp,
                    size.width,
                    y0 - amp * 0.25f,
                )
            }
        drawPath(
            crest,
            contourStroke,
            style = Stroke(if (miniPreview) 0.7.dp.toPx() else 1.05.dp.toPx()),
        )
    }

    // Gentle tide contour arcs higher up
    val upperContourCount = if (miniPreview) 2 else 4
    repeat(upperContourCount) { idx ->
        val y = size.height * (0.14f + idx * 0.10f)
        val line =
            Path().apply {
                moveTo(-size.width * 0.05f, y)
                cubicTo(
                    size.width * 0.32f,
                    y + size.height * 0.024f,
                    size.width * 0.70f,
                    y - size.height * 0.024f,
                    size.width * 1.05f,
                    y + size.height * 0.008f,
                )
            }
        drawPath(
            line,
            contourStroke.copy(alpha = contourStroke.alpha * 0.55f),
            style = Stroke(if (miniPreview) 0.55.dp.toPx() else 0.8.dp.toPx()),
        )
    }

    // Minimalist smooth sea-glass pebble dot highlights
    val foam =
        (if (dark) Color(0xFFB5E6EA) else Color(0xFFFFFFFF)).copy(
            alpha = (if (dark) 0.18f else 0.45f) * alphaScale
        )
    val pebbleSpecs =
        listOf(Triple(0.18f, 0.73f, 2.5f), Triple(0.76f, 0.62f, 3.2f), Triple(0.46f, 0.86f, 2.2f))
    for ((px, py, rDp) in pebbleSpecs) {
        drawOval(
            foam,
            topLeft = Offset(size.width * px, size.height * py),
            size =
                Size(
                    (if (miniPreview) rDp * 1.6f else rDp * 2.4f).dp.toPx(),
                    (if (miniPreview) rDp * 1.0f else rDp * 1.4f).dp.toPx(),
                ),
        )
    }
}
