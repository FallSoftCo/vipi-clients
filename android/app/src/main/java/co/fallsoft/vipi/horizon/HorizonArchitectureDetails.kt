package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * v3.1 lineless tactile secondary VipiTown structure renderers (aged red brick Sawtooth Loft,
 * honey-sandstone Clocktower Station with 12-tick clock dial, charred-cedar Market & Noren Lane
 * with sculpted ribbed chochin lanterns, hinoki Timber Bathhouse, cool mist-concrete Gull-Wing
 * Terminal) + sculpted brass lighting fixtures.
 */
internal fun DrawScope.drawBrassSconceV3(spec: StructureDrawSpec, x: Float, y: Float, s: Float) {
    drawPath(
        Path().apply {
            moveTo(x - s * 0.45f, y + s * 0.25f)
            lineTo(x + s * 0.45f, y + s * 0.25f)
            lineTo(x + s * 1.9f, y + s * 4.0f)
            lineTo(x - s * 1.9f, y + s * 4.0f)
            close()
        },
        Brush.verticalGradient(
            listOf(
                spec.glow.copy(alpha = (if (spec.isNight) 0.50f else 0.22f) * spec.op),
                Color.Transparent,
            ),
            y,
            y + s * 4.0f,
        ),
    )
    drawRoundRect(
        Color(0xFF8C663BL).copy(alpha = spec.op),
        Offset(x - s * 0.22f, y - s * 0.65f),
        Size(s * 0.44f, s * 0.90f),
        CornerRadius(1.5f),
    )
    drawPath(
        Path().apply {
            moveTo(x - s * 0.26f, y - s * 0.22f)
            lineTo(x + s * 0.26f, y - s * 0.22f)
            lineTo(x + s * 0.72f, y + s * 0.30f)
            lineTo(x - s * 0.72f, y + s * 0.30f)
            close()
        },
        Color(0xFFD2A45EL).copy(alpha = spec.op),
    )
    drawOval(
        Color(0xFFFFEEB0L).copy(alpha = spec.op),
        Offset(x - s * 0.24f, y + s * 0.22f),
        Size(s * 0.48f, s * 0.36f),
    )
}

internal fun DrawScope.drawHangingLanternV3(
    spec: StructureDrawSpec,
    cx: Float,
    topY: Float,
    s: Float,
) {
    val cy = topY + s
    val hr = s * 4.2f
    drawCircle(
        Brush.radialGradient(
            listOf(
                spec.glow.copy(alpha = (if (spec.isNight) 0.85f else 0.46f) * spec.op),
                Color.Transparent,
            ),
            Offset(cx, cy),
            hr,
        ),
        hr,
        Offset(cx, cy),
    )
    drawPath(
        Path().apply {
            moveTo(cx, topY)
            lineTo(cx + s * 0.95f, topY + s * 0.45f)
            lineTo(cx - s * 0.95f, topY + s * 0.45f)
            close()
        },
        Color(0xFF56423BL).copy(alpha = spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(cx - s * 0.62f, topY + s * 0.45f)
            lineTo(cx + s * 0.62f, topY + s * 0.45f)
            lineTo(cx + s * 0.42f, topY + s * 1.38f)
            lineTo(cx - s * 0.42f, topY + s * 1.38f)
            close()
        },
        Color(0xFFFFEBA8L).copy(alpha = spec.op),
    )
    drawRect(
        Color(0xFF56423BL).copy(alpha = spec.op),
        Offset(cx - s * 0.50f, topY + s * 1.36f),
        Size(s, (s * 0.20f).coerceAtLeast(1.8f)),
    )
}

internal fun DrawScope.drawChochinLanternV3(
    spec: StructureDrawSpec,
    cx: Float,
    cy: Float,
    lw: Float,
    lh: Float,
) {
    val hr = maxOf(lw, lh) * 2.1f
    drawCircle(
        Brush.radialGradient(
            listOf(
                Color(0xFFFFD484L).copy(alpha = (if (spec.isNight) 0.72f else 0.36f) * spec.op),
                Color.Transparent,
            ),
            Offset(cx, cy),
            hr,
        ),
        hr,
        Offset(cx, cy),
    )
    drawOval(
        Brush.radialGradient(
            listOf(
                Color(0xFFFFECAAL).copy(alpha = spec.op),
                Color(0xFFF07B4EL).copy(alpha = spec.op),
                Color(0xFFC04236L).copy(alpha = spec.op),
            ),
            Offset(cx - lw * 0.06f, cy - lh * 0.08f),
            lh * 0.65f,
        ),
        Offset(cx - lw * 0.5f, cy - lh * 0.5f),
        Size(lw, lh),
    )
    val ribCol = Color(0xFF5A221CL).copy(alpha = 0.30f * spec.op)
    for (rf in listOf(-0.24f, 0f, 0.24f)) {
        drawOval(ribCol, Offset(cx - lw * 0.48f, cy + lh * rf - 0.8f), Size(lw * 0.96f, 1.6f))
    }
    val capW = lw * 0.58f
    val capH = (lh * 0.14f).coerceAtLeast(1.8f)
    drawRoundRect(
        Color(0xFF281D1EL).copy(alpha = spec.op),
        Offset(cx - capW * 0.5f, cy - lh * 0.5f - capH * 0.25f),
        Size(capW, capH),
        CornerRadius(1.2f),
    )
    drawRoundRect(
        Color(0xFF281D1EL).copy(alpha = spec.op),
        Offset(cx - capW * 0.5f, cy + lh * 0.5f - capH * 0.75f),
        Size(capW, capH),
        CornerRadius(1.2f),
    )
    val ty = cy + lh * 0.5f + capH * 0.2f
    drawPath(
        Path().apply {
            moveTo(cx - 1f, ty)
            lineTo(cx + 1f, ty)
            lineTo(cx + 2.4f, ty + lh * 0.26f)
            lineTo(cx - 2.4f, ty + lh * 0.26f)
            close()
        },
        Color(0xFFA83430L).copy(alpha = spec.op),
    )
}

internal fun DrawScope.drawIllustratedStudioV3(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.39f
    val fW = w * 0.56f
    val sW = w * 0.16f
    val skyTint =
        (if (spec.isNight) Color(0xFFFFDE8AL) else Color(0xFF91B8C8L)).copy(alpha = 0.88f * spec.op)
    for (i in 0..2) {
        val bx = left + fW * (i / 3f)
        val bayW = fW / 3f
        drawPath(
            Path().apply {
                moveTo(bx, baseY - h * 0.64f)
                lineTo(bx + bayW, baseY - h * 0.88f)
                lineTo(bx + bayW, baseY - h * 0.64f)
                close()
            },
            spec.roofLit,
        )
        drawPath(
            Path().apply {
                moveTo(bx + 3f, baseY - h * 0.64f)
                lineTo(bx + bayW - 2f, baseY - h * 0.83f)
                lineTo(bx + bayW - 2f, baseY - h * 0.64f)
                close()
            },
            skyTint,
        )
    }
    drawTwoPlaneWall(spec, left, baseY - h * 0.64f, fW, sW, h * 0.64f, texture = "brick")
    // Climbing ivy cluster framing brick quoin corner
    for (i in 0..4) {
        drawCircle(
            Color(if (i % 2 == 0) 0xFF476B4CL else 0xFF77A168L).copy(alpha = spec.op),
            (w * 0.022f).coerceAtLeast(1.8f),
            Offset(left + 2f + (if (i % 2 == 0) 1.5f else -1.5f), baseY - h * (0.52f - i * 0.10f)),
        )
    }
    drawRect(
        Color(0xFFD8D0C6L).copy(alpha = spec.op),
        Offset(left - 1f, baseY - h * 0.64f),
        Size(fW + sW + 2f, h * 0.048f),
    )
    for (row in 0..1) {
        for (col in 0..2) {
            drawCutoutWindowV3(
                spec,
                left + fW * (0.07f + col * 0.30f),
                baseY - h * (0.52f - row * 0.24f),
                fW * 0.22f,
                h * 0.18f,
            )
        }
    }
    drawFoliageBush(spec, left + fW + sW + w * 0.06f, baseY, w * 0.08f)
}

internal fun DrawScope.drawIllustratedStationV3(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val twX = cx - w * 0.37f
    val twF = w * 0.15f
    val twS = w * 0.08f
    drawTwoPlaneWall(spec, twX, baseY - h * 0.88f, twF, twS, h * 0.78f, texture = "stone")
    drawPath(
        Path().apply {
            moveTo(twX - 2f, baseY - h * 0.88f)
            lineTo(twX + twF * 0.75f, baseY - h)
            lineTo(twX + twF, baseY - h * 0.88f)
            close()
        },
        spec.roofLit,
    )
    drawPath(
        Path().apply {
            moveTo(twX + twF * 0.75f, baseY - h)
            lineTo(twX + twF + twS + 2f, baseY - h * 0.88f)
            lineTo(twX + twF, baseY - h * 0.88f)
            close()
        },
        spec.roofShade,
    )
    val clR = twF * 0.44f
    val clC = Offset(twX + twF * 0.5f, baseY - h * 0.74f)
    drawCircle(Color(0xFFC59B50L).copy(alpha = spec.op), clR * 1.14f, clC)
    drawCircle(Color(0xFFFFF8E8L).copy(alpha = spec.op), clR, clC)
    for (t in 0 until 12) {
        val ang = t * (PI.toFloat() / 6f)
        val tr = if (t % 3 == 0) 1.3f else 0.7f
        drawCircle(
            Color(0xFF42322EL).copy(alpha = spec.op),
            tr,
            Offset(clC.x + cos(ang) * clR * 0.78f, clC.y + sin(ang) * clR * 0.78f),
        )
    }
    drawRect(
        Color(0xFF42322EL).copy(alpha = spec.op),
        Offset(clC.x - 1f, clC.y - clR * 0.58f),
        Size(2f, clR * 0.58f),
    )
    drawCutoutWindowV3(spec, clC.x - twF * 0.24f, baseY - h * 0.54f, twF * 0.48f, h * 0.22f)
    drawRect(
        Color(0xFFCBBBA0L).copy(alpha = spec.op),
        Offset(cx - w * 0.46f, baseY - h * 0.10f),
        Size(w * 0.92f, h * 0.10f),
    )
    drawRect(
        Color(0xFFE2B84EL).copy(alpha = spec.op),
        Offset(cx - w * 0.45f, baseY - h * 0.04f),
        Size(w * 0.90f, h * 0.022f),
    )
    val left = cx - w * 0.14f
    val cw = w * 0.60f
    drawCutoutWindowV3(spec, left + cw * 0.24f, baseY - h * 0.46f, cw * 0.52f, h * 0.36f)
    val vault =
        Path().apply {
            moveTo(left - w * 0.03f, baseY - h * 0.50f)
            cubicTo(
                left + cw * 0.22f,
                baseY - h * 0.86f,
                left + cw * 0.78f,
                baseY - h * 0.86f,
                left + cw + w * 0.03f,
                baseY - h * 0.50f,
            )
            close()
        }
    drawPath(vault, spec.roofLit)
}

internal fun DrawScope.drawIllustratedMarketV3(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val sx = cx - w * 0.46f
    val sw = w * 0.40f
    drawRect(
        Color(0xFFBA885EL).copy(alpha = spec.op),
        Offset(sx, baseY - h * 0.25f),
        Size(sw, h * 0.25f),
    )
    listOf(Color(0xFFE57449L), Color(0xFFF2B63DL), Color(0xFF6B9C52L)).forEachIndexed { idx, col ->
        val bx = sx + sw * (0.06f + idx * 0.30f)
        drawRoundRect(
            Color(0xFF7D5236L).copy(alpha = spec.op),
            Offset(bx, baseY - h * 0.29f),
            Size(sw * 0.25f, h * 0.07f),
            CornerRadius(1.5f),
        )
        drawCircle(
            col.copy(alpha = spec.op),
            sw * 0.06f,
            Offset(bx + sw * 0.12f, baseY - h * 0.31f),
        )
    }
    drawGouacheAwning(
        spec,
        sx - w * 0.02f,
        sx + sw + w * 0.02f,
        baseY - h * 0.68f,
        baseY - h * 0.50f,
        Color(0xFFC85D4AL).copy(alpha = spec.op),
    )
    val rx = cx + w * 0.02f
    val rw = w * 0.44f
    drawTwoPlaneWall(
        spec,
        rx,
        baseY - h * 0.58f,
        rw * 0.78f,
        rw * 0.22f,
        h * 0.58f,
        texture = "wood",
    )
    drawRect(
        Color(0xFFBA885EL).copy(alpha = spec.op),
        Offset(rx - 1f, baseY - h * 0.54f),
        Size(rw + 2f, h * 0.042f),
    )
    drawCutoutWindowV3(spec, rx + rw * 0.10f, baseY - h * 0.36f, rw * 0.62f, h * 0.28f)
    for (i in 0..2) {
        val nx = rx + rw * (0.06f + i * 0.24f)
        drawRoundRect(
            Color(if (i % 2 == 0) 0xFF314462L else 0xFF283650L).copy(alpha = spec.op),
            Offset(nx, baseY - h * 0.50f),
            Size(rw * 0.20f, h * 0.18f),
            CornerRadius(2f),
        )
    }
    drawPath(
        Path().apply {
            moveTo(rx - w * 0.04f, baseY - h * 0.54f)
            lineTo(rx + rw * 0.40f, baseY - h * 0.72f)
            lineTo(rx + rw * 0.78f, baseY - h * 0.54f)
            close()
        },
        spec.roofLit,
    )
    drawPath(
        Path().apply {
            moveTo(rx + rw * 0.40f, baseY - h * 0.72f)
            lineTo(rx + rw + w * 0.06f, baseY - h * 0.54f)
            lineTo(rx + rw * 0.78f, baseY - h * 0.54f)
            close()
        },
        spec.roofShade,
    )
    drawChochinLanternV3(spec, rx + rw * 0.07f, baseY - h * 0.40f, w * 0.058f, h * 0.11f)
    drawChochinLanternV3(spec, rx + rw * 0.89f, baseY - h * 0.40f, w * 0.058f, h * 0.11f)
}

internal fun DrawScope.drawIllustratedGymPavilionV3(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    drawOval(
        (if (spec.isNight) Color(0xFF2A6876L) else Color(0xFF56B0B8L)).copy(
            alpha = 0.92f * spec.op
        ),
        Offset(cx - w * 0.46f, baseY - h * 0.02f),
        Size(w * 0.92f, h * 0.12f),
    )
    drawRoundRect(
        Color(0xFFDFF8FAL).copy(alpha = 0.55f * spec.op),
        Offset(cx - w * 0.28f, baseY + h * 0.015f),
        Size(w * 0.28f, 2.5f),
        CornerRadius(1.2f),
    )
    // Translucent steam wisps drifting from lap pool
    drawCircle(
        Color.White.copy(alpha = 0.34f * spec.op),
        (w * 0.032f).coerceAtLeast(2f),
        Offset(cx - w * 0.26f, baseY - h * 0.05f),
    )
    drawCircle(
        Color.White.copy(alpha = 0.26f * spec.op),
        (w * 0.038f).coerceAtLeast(2.2f),
        Offset(cx + w * 0.20f, baseY - h * 0.07f),
    )
    val vault =
        Path().apply {
            moveTo(cx - w * 0.40f, baseY)
            lineTo(cx - w * 0.40f, baseY - h * 0.42f)
            cubicTo(
                cx - w * 0.22f,
                baseY - h * 0.92f,
                cx + w * 0.22f,
                baseY - h * 0.92f,
                cx + w * 0.40f,
                baseY - h * 0.42f,
            )
            lineTo(cx + w * 0.40f, baseY)
            close()
        }
    drawPath(vault, spec.wallLit)
    clipPath(vault) {
        drawWoodPlanksTexture(spec, cx - w * 0.40f, baseY - h * 0.92f, w * 0.80f, h * 0.92f, 12)
        drawRect(
            Brush.horizontalGradient(
                listOf(Color.Transparent, spec.wallShade.copy(alpha = 0.55f * spec.op)),
                cx - w * 0.08f,
                cx + w * 0.40f,
            ),
            Offset(cx - w * 0.40f, baseY - h * 0.92f),
            Size(w * 0.80f, h * 0.92f),
        )
    }
    val glass =
        Path().apply {
            moveTo(cx - w * 0.28f, baseY - h * 0.48f)
            cubicTo(
                cx - w * 0.14f,
                baseY - h * 0.80f,
                cx + w * 0.14f,
                baseY - h * 0.80f,
                cx + w * 0.28f,
                baseY - h * 0.48f,
            )
            close()
        }
    drawPath(glass, (if (spec.isNight) spec.glow else spec.roofLit).copy(alpha = 0.90f * spec.op))
    // Shoji-grid horizontal lattice across arched skylight
    drawRect(
        Color(0xFF6B4E3CL).copy(alpha = spec.op),
        Offset(cx - w * 0.24f, baseY - h * 0.62f),
        Size(w * 0.48f, 1.8f),
    )
    drawCutoutWindowV3(spec, cx - w * 0.13f, baseY - h * 0.34f, w * 0.26f, h * 0.34f)
    drawArc(
        Color(0xFFD96E56L).copy(alpha = spec.op),
        180f,
        180f,
        true,
        Offset(cx + w * 0.26f, baseY - h * 0.22f),
        Size(w * 0.18f, h * 0.10f),
    )
    drawFoliageBush(spec, cx - w * 0.42f, baseY, w * 0.075f)
}

internal fun DrawScope.drawIllustratedAirportTowerV3(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    drawPath(
        Path().apply {
            moveTo(cx - w * 0.11f, baseY - h * 0.26f)
            lineTo(cx - w * 0.06f, baseY - h * 0.72f)
            lineTo(cx + w * 0.01f, baseY - h * 0.72f)
            lineTo(cx + w * 0.01f, baseY - h * 0.26f)
            close()
        },
        spec.wallLit,
    )
    drawPath(
        Path().apply {
            moveTo(cx + w * 0.01f, baseY - h * 0.26f)
            lineTo(cx + w * 0.01f, baseY - h * 0.72f)
            lineTo(cx + w * 0.06f, baseY - h * 0.72f)
            lineTo(cx + w * 0.11f, baseY - h * 0.26f)
            close()
        },
        spec.wallShade,
    )
    drawPath(
        Path().apply {
            moveTo(cx - w * 0.11f, baseY - h * 0.72f)
            lineTo(cx - w * 0.18f, baseY - h * 0.87f)
            lineTo(cx + w * 0.02f, baseY - h * 0.87f)
            lineTo(cx + w * 0.02f, baseY - h * 0.72f)
            close()
        },
        (if (spec.isNight) spec.glow else Color(0xFF8ABCC4L)).copy(alpha = 0.94f * spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(cx + w * 0.02f, baseY - h * 0.72f)
            lineTo(cx + w * 0.02f, baseY - h * 0.87f)
            lineTo(cx + w * 0.18f, baseY - h * 0.87f)
            lineTo(cx + w * 0.11f, baseY - h * 0.72f)
            close()
        },
        (if (spec.isNight) Color(0xFFE6B650L) else Color(0xFF63949CL)).copy(
            alpha = 0.94f * spec.op
        ),
    )
    drawRoundRect(
        Color(0xFF4F5D6BL).copy(alpha = spec.op),
        Offset(cx - w * 0.20f, baseY - h * 0.91f),
        Size(w * 0.40f, h * 0.048f),
        CornerRadius(3f),
    )
    drawCircle(
        Color(0xFFE26658L).copy(alpha = spec.op),
        (w * 0.025f).coerceAtLeast(2f),
        Offset(cx, baseY - h * 0.99f),
    )
    drawTwoPlaneWall(
        spec,
        cx - w * 0.40f,
        baseY - h * 0.25f,
        w * 0.56f,
        w * 0.24f,
        h * 0.25f,
        texture = "plaster",
    )
    drawPath(
        Path().apply {
            moveTo(cx - w * 0.46f, baseY - h * 0.30f)
            lineTo(cx, baseY - h * 0.44f)
            lineTo(cx, baseY - h * 0.34f)
            lineTo(cx - w * 0.44f, baseY - h * 0.24f)
            close()
        },
        spec.roofLit,
    )
    drawPath(
        Path().apply {
            moveTo(cx, baseY - h * 0.44f)
            lineTo(cx + w * 0.46f, baseY - h * 0.30f)
            lineTo(cx + w * 0.44f, baseY - h * 0.24f)
            lineTo(cx, baseY - h * 0.34f)
            close()
        },
        spec.roofShade,
    )
    for (i in -1..1) {
        drawCutoutWindowV3(
            spec,
            cx + i * w * 0.24f - w * 0.08f,
            baseY - h * 0.21f,
            w * 0.16f,
            h * 0.15f,
        )
    }
}
