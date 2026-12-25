package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Lineless cut-paper secondary VipiTown structure renderers (Sawtooth Loft, Clocktower Station,
 * Market & Noren Lane, Timber Bathhouse, Gull-Wing Terminal) — ZERO dark wireframe strokes!
 */
internal fun DrawScope.drawIllustratedStudioV3(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.39f
    val fW = w * 0.56f
    val sW = w * 0.16f
    val skyTint =
        (if (spec.isNight) Color(0xFFFFDE8AL) else Color(0xFFA0C3D0L)).copy(alpha = 0.88f * spec.op)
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
    drawTwoPlaneWall(spec, left, baseY - h * 0.64f, fW, sW, h * 0.64f)
    drawRect(spec.roofShade, Offset(left - 1f, baseY - h * 0.64f), Size(fW + sW + 2f, h * 0.048f))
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
    drawTwoPlaneWall(spec, twX, baseY - h * 0.88f, twF, twS, h * 0.78f)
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
    val clR = twF * 0.42f
    val clC = Offset(twX + twF * 0.5f, baseY - h * 0.74f)
    drawCircle(Color(0xFFFFF8E8L).copy(alpha = spec.op), clR, clC)
    drawRect(
        Color(0xFF42322EL).copy(alpha = spec.op),
        Offset(clC.x - 1f, clC.y - clR * 0.58f),
        Size(2f, clR * 0.58f),
    )
    drawCutoutWindowV3(spec, clC.x - twF * 0.24f, baseY - h * 0.54f, twF * 0.48f, h * 0.22f)
    drawRect(spec.wallLit, Offset(cx - w * 0.46f, baseY - h * 0.10f), Size(w * 0.92f, h * 0.10f))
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
    drawTwoPlaneWall(spec, sx, baseY - h * 0.25f, sw * 0.78f, sw * 0.22f, h * 0.25f)
    listOf(Color(0xFFE57449L), Color(0xFFF2B63DL), Color(0xFF7CA456L)).forEachIndexed { idx, col ->
        val bx = sx + sw * (0.06f + idx * 0.30f)
        drawCircle(
            col.copy(alpha = spec.op),
            sw * 0.06f,
            Offset(bx + sw * 0.12f, baseY - h * 0.29f),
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
    drawTwoPlaneWall(spec, rx, baseY - h * 0.58f, rw * 0.78f, rw * 0.22f, h * 0.58f)
    drawCutoutWindowV3(spec, rx + rw * 0.10f, baseY - h * 0.36f, rw * 0.62f, h * 0.28f)
    for (i in 0..2) {
        val nx = rx + rw * (0.06f + i * 0.24f)
        drawRoundRect(
            Color(if (i % 2 == 0) 0xFF3E4E68L else 0xFF2D394EL).copy(alpha = spec.op),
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
        Color(0xFF4A5362L).copy(alpha = spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(rx + rw * 0.40f, baseY - h * 0.72f)
            lineTo(rx + rw + w * 0.06f, baseY - h * 0.54f)
            lineTo(rx + rw * 0.78f, baseY - h * 0.54f)
            close()
        },
        Color(0xFF323944L).copy(alpha = spec.op),
    )
    drawCircle(
        Color(0xFFE0624CL).copy(alpha = spec.op),
        (w * 0.03f).coerceAtLeast(2f),
        Offset(rx + rw * 0.08f, baseY - h * 0.41f),
    )
}

internal fun DrawScope.drawIllustratedGymPavilionV3(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    drawOval(
        (if (spec.isNight) Color(0xFF2B6878L) else Color(0xFF5CB2BAL)).copy(
            alpha = 0.90f * spec.op
        ),
        Offset(cx - w * 0.46f, baseY - h * 0.02f),
        Size(w * 0.92f, h * 0.12f),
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
    drawRect(
        Color(0xFFB88B68L).copy(alpha = 0.92f * spec.op),
        Offset(cx - w * 0.40f, baseY - h * 0.26f),
        Size(w * 0.52f, h * 0.26f),
    )
    drawRect(
        Color(0xFF9C7050L).copy(alpha = 0.92f * spec.op),
        Offset(cx + w * 0.12f, baseY - h * 0.26f),
        Size(w * 0.28f, h * 0.26f),
    )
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
    drawPath(
        glass,
        (if (spec.isNight) spec.glow else Color(0xFF95C4CCL)).copy(alpha = 0.90f * spec.op),
    )
    drawCutoutWindowV3(spec, cx - w * 0.13f, baseY - h * 0.34f, w * 0.26f, h * 0.34f)
    drawArc(
        Color(0xFFD9725BL).copy(alpha = spec.op),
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
        (if (spec.isNight) spec.glow else Color(0xFFAAD2D6L)).copy(alpha = 0.94f * spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(cx + w * 0.02f, baseY - h * 0.72f)
            lineTo(cx + w * 0.02f, baseY - h * 0.87f)
            lineTo(cx + w * 0.18f, baseY - h * 0.87f)
            lineTo(cx + w * 0.11f, baseY - h * 0.72f)
            close()
        },
        (if (spec.isNight) Color(0xFFE6B650L) else Color(0xFF7CA7ACL)).copy(
            alpha = 0.94f * spec.op
        ),
    )
    drawRoundRect(
        spec.roofShade,
        Offset(cx - w * 0.20f, baseY - h * 0.91f),
        Size(w * 0.40f, h * 0.048f),
        CornerRadius(3f),
    )
    drawCircle(
        Color(0xFFE26658L).copy(alpha = spec.op),
        (w * 0.025f).coerceAtLeast(2f),
        Offset(cx, baseY - h * 0.99f),
    )
    drawTwoPlaneWall(spec, cx - w * 0.40f, baseY - h * 0.25f, w * 0.56f, w * 0.24f, h * 0.25f)
    drawPath(
        Path().apply {
            moveTo(cx - w * 0.46f, baseY - h * 0.30f)
            lineTo(cx, baseY - h * 0.44f)
            lineTo(cx, baseY - h * 0.34f)
            lineTo(cx - w * 0.44f, baseY - h * 0.24f)
            close()
        },
        Color(0xFFB88864L).copy(alpha = spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(cx, baseY - h * 0.44f)
            lineTo(cx + w * 0.46f, baseY - h * 0.30f)
            lineTo(cx + w * 0.44f, baseY - h * 0.24f)
            lineTo(cx, baseY - h * 0.34f)
            close()
        },
        Color(0xFF8C6244L).copy(alpha = spec.op),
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
