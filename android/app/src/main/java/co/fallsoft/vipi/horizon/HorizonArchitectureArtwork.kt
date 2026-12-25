package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Grouped immutable drawing spec for all 10 hand-illustrated storybook VipiTown vignettes. */
private data class StructureDrawSpec(
    val cx: Float,
    val baseY: Float,
    val w: Float,
    val h: Float,
    val wall: Color,
    val roof: Color,
    val ink: Color,
    val glow: Color,
    val recipe: HorizonStructureRecipe,
    val op: Float,
    val stroke: Stroke,
    val ripplePhase: Float,
    val reduceMotion: Boolean,
) {
    val smokeDrift: Float
        get() = if (reduceMotion) 0f else sin(ripplePhase * 2f * PI.toFloat()) * w * 0.04f
}

/**
 * Renders one of the 10 hand-illustrated storybook watercolor VipiTown vignettes seated flush on
 * the low sight-line ground promenade with contact shadow, amber glow, and light spill.
 */
fun DrawScope.drawIllustratedStructure(
    structure: HorizonStructureLayout,
    wash: HorizonSkyWash,
    ripplePhase: Float,
    reduceMotion: Boolean,
) {
    val recipe = HorizonArchitectureCatalog.recipeFor(structure.structureId)
    val cx = structure.centerXPt.dp.toPx()
    val baseY = structure.baselineYPt.dp.toPx()
    val w = structure.widthPt.dp.toPx()
    val h = structure.heightPt.dp.toPx()
    val op = structure.opacity.coerceIn(0f, 1f)
    val mix = if (wash.isSanctuaryDesaturated) 0.55f else 0.16f
    val roofMix = if (wash.isSanctuaryDesaturated) 0.50f else 0.10f
    val strokeW = (w * 0.013f).coerceIn(0.85f, 1.55f).dp.toPx()
    val spec =
        StructureDrawSpec(
            cx = cx,
            baseY = baseY,
            w = w,
            h = h,
            wall =
                Color(
                        HorizonSceneGeometry.lerpArgb(
                            recipe.wallTintArgb,
                            wash.structureFillArgb,
                            mix,
                        )
                    )
                    .copy(alpha = op),
            roof =
                Color(
                        HorizonSceneGeometry.lerpArgb(
                            recipe.roofTintArgb,
                            wash.distantHillArgb,
                            roofMix,
                        )
                    )
                    .copy(alpha = op),
            ink = Color(wash.structureInkArgb).copy(alpha = 0.66f * op),
            glow =
                Color(wash.windowWarmGlowArgb)
                    .copy(
                        alpha = HorizonArchitectureCatalog.resolvedWindowGlowAlpha(op, recipe, wash)
                    ),
            recipe = recipe,
            op = op,
            stroke = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
            ripplePhase = ripplePhase,
            reduceMotion = reduceMotion,
        )
    if (recipe.hasGroundContactShadow) {
        drawOval(
            Color(wash.structureInkArgb).copy(alpha = 0.18f * op),
            Offset(cx - w * 0.48f, baseY - h * 0.045f),
            Size(w * 0.96f, h * 0.11f),
        )
    }
    when (structure.structureId.archetype) {
        HorizonSilhouetteArchetype.CAFE_AWNING -> drawIllustratedCafe(spec)
        HorizonSilhouetteArchetype.PARK_CANOPY -> drawIllustratedPark(spec)
        HorizonSilhouetteArchetype.GABLE_HOME -> drawIllustratedHome(spec)
        HorizonSilhouetteArchetype.QUIET_COTTAGE -> drawIllustratedSleepingCottage(spec)
        HorizonSilhouetteArchetype.ARCHED_LIBRARY -> drawIllustratedLibrary(spec)
        HorizonSilhouetteArchetype.STUDIO_OFFICE -> drawIllustratedStudio(spec)
        HorizonSilhouetteArchetype.TRANSIT_STATION -> drawIllustratedStation(spec)
        HorizonSilhouetteArchetype.MARKET_STALLS -> drawIllustratedMarket(spec)
        HorizonSilhouetteArchetype.PAVILION_GYM -> drawIllustratedGymPavilion(spec)
        HorizonSilhouetteArchetype.TRAVEL_TOWER -> drawIllustratedAirportTower(spec)
    }
}

private fun DrawScope.drawWindowLightSpill(
    spec: StructureDrawSpec,
    centerOffset: Float,
    halfWFrac: Float,
) {
    val cx = spec.cx + spec.w * centerOffset
    val hw = spec.w * halfWFrac
    val spill =
        Path().apply {
            moveTo(cx - hw * 0.65f, spec.baseY - spec.h * 0.04f)
            lineTo(cx + hw * 0.65f, spec.baseY - spec.h * 0.04f)
            lineTo(cx + hw * 1.15f, spec.baseY + spec.h * 0.14f)
            lineTo(cx - hw * 1.15f, spec.baseY + spec.h * 0.14f)
            close()
        }
    val brush =
        Brush.verticalGradient(
            listOf(spec.glow.copy(alpha = spec.glow.alpha * 0.36f), Color.Transparent),
            spec.baseY - spec.h * 0.04f,
            spec.baseY + spec.h * 0.15f,
        )
    drawPath(spill, brush)
}

private fun DrawScope.drawFoliageBush(spec: StructureDrawSpec, bx: Float, by: Float, s: Float) {
    drawCircle(
        Color(spec.recipe.foliageDeepArgb).copy(alpha = spec.op),
        s * 0.72f,
        Offset(bx - s * 0.36f, by - s * 0.56f),
    )
    drawCircle(
        Color(spec.recipe.foliageMidArgb).copy(alpha = spec.op),
        s * 0.68f,
        Offset(bx + s * 0.30f, by - s * 0.52f),
    )
    drawCircle(
        Color(spec.recipe.foliageLightArgb).copy(alpha = 0.92f * spec.op),
        s * 0.56f,
        Offset(bx, by - s * 0.90f),
    )
}

private fun DrawScope.drawSteamCurl(spec: StructureDrawSpec, x: Float, topY: Float) {
    val d = spec.smokeDrift
    val curl =
        Path().apply {
            moveTo(x, topY)
            cubicTo(
                x - spec.w * 0.06f + d,
                topY - spec.h * 0.08f,
                x + spec.w * 0.07f - d,
                topY - spec.h * 0.16f,
                x + d * 0.6f,
                topY - spec.h * 0.25f,
            )
        }
    drawPath(
        curl,
        Color.White.copy(alpha = 0.44f * spec.op),
        style = Stroke((spec.w * 0.025f).coerceAtLeast(1.4f), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawScallopedAwning(
    spec: StructureDrawSpec,
    left: Float,
    right: Float,
    topY: Float,
    botY: Float,
    primary: Color,
) {
    val segs = HorizonArchitectureCatalog.awningScallopCenters(left, right)
    segs.forEachIndexed { idx, (sx0, sx1) ->
        val band =
            Path().apply {
                moveTo(sx0, topY)
                lineTo(sx1, topY)
                lineTo(sx1, botY)
                quadraticTo((sx0 + sx1) * 0.5f, botY + (botY - topY) * 0.42f, sx0, botY)
                close()
            }
        drawPath(band, if (idx % 2 == 0) primary else spec.wall)
        drawPath(band, spec.ink, style = spec.stroke)
    }
}

private fun DrawScope.drawIllustratedCafe(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.38f
    val bw = w * 0.76f
    val wallTop = baseY - h * 0.62f
    drawWindowLightSpill(spec, -0.08f, 0.28f)
    val chimX = cx + w * 0.19f
    drawRoundRect(
        spec.roof.copy(alpha = 0.92f * spec.op),
        Offset(chimX - w * 0.04f, baseY - h * 0.92f),
        Size(w * 0.08f, h * 0.20f),
        CornerRadius(2f),
    )
    drawSteamCurl(spec, chimX, baseY - h * 0.94f)
    drawRoundRect(spec.wall, Offset(left, wallTop), Size(bw, h * 0.62f), CornerRadius(3f))
    drawRoundRect(
        spec.ink,
        Offset(left, wallTop),
        Size(bw, h * 0.62f),
        CornerRadius(3f),
        spec.stroke,
    )
    val roofPath =
        Path().apply {
            moveTo(left - w * 0.07f, wallTop + h * 0.02f)
            lineTo(left + w * 0.04f, baseY - h * 0.81f)
            lineTo(left + bw - w * 0.04f, baseY - h * 0.81f)
            lineTo(left + bw + w * 0.07f, wallTop + h * 0.02f)
            close()
        }
    drawPath(roofPath, spec.roof)
    drawPath(roofPath, spec.ink, style = spec.stroke)
    drawRoundRect(
        spec.glow,
        Offset(left + w * 0.08f, baseY - h * 0.34f),
        Size(w * 0.35f, h * 0.24f),
        CornerRadius(w * 0.08f),
    )
    drawRoundRect(
        spec.ink,
        Offset(left + w * 0.08f, baseY - h * 0.34f),
        Size(w * 0.35f, h * 0.24f),
        CornerRadius(w * 0.08f),
        spec.stroke,
    )
    drawRoundRect(
        Color(spec.recipe.trimAccentArgb).copy(alpha = 0.85f * spec.op),
        Offset(left + w * 0.50f, baseY - h * 0.34f),
        Size(w * 0.17f, h * 0.34f),
        CornerRadius(w * 0.05f),
    )
    drawScallopedAwning(
        spec,
        left - w * 0.06f,
        left + bw + w * 0.06f,
        wallTop + h * 0.03f,
        wallTop + h * 0.22f,
        Color(spec.recipe.awningPrimaryArgb).copy(alpha = spec.op),
    )
    drawFoliageBush(spec, left - w * 0.08f, baseY - h * 0.09f, w * 0.085f)
}

private fun DrawScope.drawIllustratedPark(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val trunkCol = Color(spec.recipe.roofTintArgb).copy(alpha = spec.op)
    val trunks =
        Path().apply {
            moveTo(cx - w * 0.24f, baseY)
            quadraticTo(cx - w * 0.20f, baseY - h * 0.25f, cx - w * 0.19f, baseY - h * 0.52f)
            moveTo(cx + w * 0.22f, baseY)
            quadraticTo(cx + w * 0.20f, baseY - h * 0.22f, cx + w * 0.21f, baseY - h * 0.46f)
        }
    drawPath(
        trunks,
        trunkCol,
        style = Stroke((w * 0.044f).coerceAtLeast(2.2f), cap = StrokeCap.Round),
    )
    for (puff in HorizonArchitectureCatalog.parkCanopyPuffs()) {
        val c = Offset(cx + w * puff.dxFrac, baseY + h * puff.dyFrac)
        val col =
            when (puff.tier) {
                0 -> Color(spec.recipe.foliageDeepArgb)
                1 -> Color(spec.recipe.foliageMidArgb)
                else -> Color(spec.recipe.foliageLightArgb)
            }
        drawCircle(
            col.copy(alpha = (if (puff.tier == 2) 0.90f else 0.96f) * spec.op),
            h * puff.radiusFrac,
            c,
        )
    }
    val lx = cx + w * 0.01f
    val ly = baseY - h * 0.40f
    drawLine(spec.ink, Offset(lx, baseY), Offset(lx, ly), 1.5.dp.toPx(), StrokeCap.Round)
    drawCircle(spec.glow, (w * 0.032f).coerceAtLeast(2f), Offset(lx, ly))
    val drift = if (spec.reduceMotion) 0f else spec.ripplePhase * h * 0.16f
    drawCircle(
        Color(0xFFF6C6C1L).copy(alpha = 0.78f * spec.op),
        1.8.dp.toPx(),
        Offset(cx - w * 0.08f, baseY - h * 0.56f + drift),
    )
}

private fun DrawScope.drawIllustratedHome(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.32f
    val bw = w * 0.64f
    val wallTop = baseY - h * 0.50f
    drawWindowLightSpill(spec, -0.08f, 0.24f)
    drawRoundRect(
        spec.roof.copy(alpha = 0.90f * spec.op),
        Offset(cx + w * 0.125f, baseY - h * 0.88f),
        Size(w * 0.09f, h * 0.26f),
        CornerRadius(2f),
    )
    drawSteamCurl(spec, cx + w * 0.17f, baseY - h * 0.90f)
    val body =
        Path().apply {
            moveTo(left, baseY)
            lineTo(left, wallTop)
            lineTo(cx, baseY - h * 0.82f)
            lineTo(left + bw, wallTop)
            lineTo(left + bw, baseY)
            close()
        }
    drawPath(body, spec.wall)
    drawPath(body, spec.ink, style = spec.stroke)
    val rf =
        Path().apply {
            moveTo(left - w * 0.08f, wallTop + h * 0.05f)
            lineTo(cx, baseY - h * 0.87f)
            lineTo(left + bw + w * 0.08f, wallTop + h * 0.05f)
            lineTo(left + bw + w * 0.02f, wallTop + h * 0.09f)
            lineTo(cx, baseY - h * 0.77f)
            lineTo(left - w * 0.02f, wallTop + h * 0.09f)
            close()
        }
    drawPath(rf, spec.roof)
    drawPath(rf, spec.ink, style = spec.stroke)
    drawRoundRect(
        spec.glow,
        Offset(cx - w * 0.22f, baseY - h * 0.34f),
        Size(w * 0.20f, h * 0.19f),
        CornerRadius(3f),
    )
    drawRoundRect(
        spec.ink,
        Offset(cx - w * 0.22f, baseY - h * 0.34f),
        Size(w * 0.20f, h * 0.19f),
        CornerRadius(3f),
        spec.stroke,
    )
    drawRoundRect(
        Color(spec.recipe.trimAccentArgb).copy(alpha = 0.85f * spec.op),
        Offset(cx + w * 0.05f, baseY - h * 0.30f),
        Size(w * 0.16f, h * 0.30f),
        CornerRadius(w * 0.07f),
    )
    drawFoliageBush(spec, left - w * 0.04f, baseY, w * 0.09f)
    drawFoliageBush(spec, left + bw + w * 0.05f, baseY, w * 0.08f)
}

private fun DrawScope.drawIllustratedSleepingCottage(spec: StructureDrawSpec) {
    drawIllustratedHome(spec.copy(w = spec.w * 0.96f, h = spec.h * 0.94f, reduceMotion = true))
    val lift =
        if (spec.reduceMotion) 0f else sin(spec.ripplePhase * 2f * PI.toFloat()) * spec.h * 0.04f
    drawCircle(
        spec.glow.copy(alpha = 0.62f * spec.op),
        2.0.dp.toPx(),
        Offset(spec.cx + spec.w * 0.24f, spec.baseY - spec.h * 0.92f + lift),
    )
}

private fun DrawScope.drawIllustratedLibrary(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.38f
    val bw = w * 0.76f
    val wallTop = baseY - h * 0.56f
    drawArc(
        spec.roof,
        180f,
        180f,
        true,
        Offset(cx - w * 0.22f, baseY - h * 0.88f),
        Size(w * 0.44f, h * 0.64f),
    )
    drawRoundRect(spec.wall, Offset(left, wallTop), Size(bw, h * 0.56f), CornerRadius(3f))
    drawRoundRect(
        spec.ink,
        Offset(left, wallTop),
        Size(bw, h * 0.56f),
        CornerRadius(3f),
        spec.stroke,
    )
    for (i in -1..1) {
        val wx = cx + i * w * 0.21f - w * 0.065f
        drawRoundRect(
            spec.glow,
            Offset(wx, baseY - h * 0.40f),
            Size(w * 0.13f, h * 0.28f),
            CornerRadius(w * 0.065f),
        )
        drawRoundRect(
            spec.ink,
            Offset(wx, baseY - h * 0.40f),
            Size(w * 0.13f, h * 0.28f),
            CornerRadius(w * 0.065f),
            spec.stroke,
        )
    }
    drawFoliageBush(spec, left - w * 0.02f, baseY, w * 0.075f)
    drawFoliageBush(spec, left + bw + w * 0.02f, baseY, w * 0.075f)
}

private fun DrawScope.drawIllustratedStudio(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.36f
    val bw = w * 0.72f
    val body =
        Path().apply {
            moveTo(left, baseY)
            lineTo(left, baseY - h * 0.58f)
            lineTo(cx - w * 0.04f, baseY - h * 0.84f)
            lineTo(cx - w * 0.04f, baseY - h * 0.60f)
            lineTo(left + bw, baseY - h * 0.84f)
            lineTo(left + bw, baseY)
            close()
        }
    drawPath(body, spec.wall)
    drawPath(body, spec.ink, style = spec.stroke)
    for (row in 0..1) {
        for (col in 0..2) {
            val pos =
                Offset(left + w * 0.09f + col * w * 0.19f, baseY - h * 0.44f + row * h * 0.18f)
            drawRoundRect(spec.glow, pos, Size(w * 0.13f, h * 0.13f), CornerRadius(2f))
            drawRoundRect(spec.ink, pos, Size(w * 0.13f, h * 0.13f), CornerRadius(2f), spec.stroke)
        }
    }
}

private fun DrawScope.drawIllustratedStation(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    drawRoundRect(
        spec.wall,
        Offset(cx - w * 0.44f, baseY - h * 0.10f),
        Size(w * 0.88f, h * 0.10f),
        CornerRadius(3f),
    )
    val postCol = Color(spec.recipe.trimAccentArgb).copy(alpha = spec.op)
    drawLine(
        postCol,
        Offset(cx - w * 0.28f, baseY - h * 0.10f),
        Offset(cx - w * 0.28f, baseY - h * 0.60f),
        2.6.dp.toPx(),
    )
    drawLine(
        postCol,
        Offset(cx + w * 0.28f, baseY - h * 0.10f),
        Offset(cx + w * 0.28f, baseY - h * 0.60f),
        2.6.dp.toPx(),
    )
    val canopy =
        Path().apply {
            moveTo(cx - w * 0.42f, baseY - h * 0.56f)
            cubicTo(
                cx - w * 0.22f,
                baseY - h * 0.90f,
                cx + w * 0.22f,
                baseY - h * 0.90f,
                cx + w * 0.42f,
                baseY - h * 0.56f,
            )
            close()
        }
    drawPath(canopy, spec.roof)
    drawPath(canopy, spec.ink, style = spec.stroke)
    drawCircle(spec.glow, w * 0.032f, Offset(cx, baseY - h * 0.55f))
    drawLine(
        spec.ink.copy(alpha = 0.45f * spec.op),
        Offset(cx - w * 0.48f, baseY + h * 0.04f),
        Offset(cx + w * 0.48f, baseY + h * 0.04f),
        1.3.dp.toPx(),
    )
}

private fun DrawScope.drawIllustratedMarket(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val postCol = Color(spec.recipe.trimAccentArgb).copy(alpha = spec.op)
    for (p in listOf(-0.38f, -0.05f, 0.05f, 0.38f)) {
        drawLine(
            postCol,
            Offset(cx + w * p, baseY),
            Offset(cx + w * p, baseY - h * 0.56f),
            1.8.dp.toPx(),
        )
    }
    drawRoundRect(
        spec.wall,
        Offset(cx - w * 0.38f, baseY - h * 0.22f),
        Size(w * 0.32f, h * 0.22f),
        CornerRadius(3f),
    )
    drawRoundRect(
        spec.wall,
        Offset(cx + w * 0.06f, baseY - h * 0.22f),
        Size(w * 0.32f, h * 0.22f),
        CornerRadius(3f),
    )
    drawScallopedAwning(
        spec,
        cx - w * 0.44f,
        cx - w * 0.01f,
        baseY - h * 0.72f,
        baseY - h * 0.50f,
        spec.roof,
    )
    drawScallopedAwning(
        spec,
        cx + w * 0.01f,
        cx + w * 0.44f,
        baseY - h * 0.72f,
        baseY - h * 0.50f,
        Color(spec.recipe.awningPrimaryArgb).copy(alpha = spec.op),
    )
}

private fun DrawScope.drawIllustratedGymPavilion(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    drawOval(
        spec.roof.copy(alpha = 0.26f * spec.op),
        Offset(cx - w * 0.34f, baseY - h * 0.01f),
        Size(w * 0.68f, h * 0.10f),
    )
    val dome =
        Path().apply {
            moveTo(cx - w * 0.40f, baseY)
            lineTo(cx - w * 0.40f, baseY - h * 0.44f)
            cubicTo(
                cx - w * 0.20f,
                baseY - h * 0.88f,
                cx + w * 0.20f,
                baseY - h * 0.88f,
                cx + w * 0.40f,
                baseY - h * 0.44f,
            )
            lineTo(cx + w * 0.40f, baseY)
            close()
        }
    drawPath(dome, spec.wall)
    drawPath(dome, spec.ink, style = spec.stroke)
    drawRoundRect(
        spec.glow,
        Offset(cx - w * 0.14f, baseY - h * 0.34f),
        Size(w * 0.28f, h * 0.34f),
        CornerRadius(w * 0.14f),
    )
    drawRoundRect(
        spec.ink,
        Offset(cx - w * 0.14f, baseY - h * 0.34f),
        Size(w * 0.28f, h * 0.34f),
        CornerRadius(w * 0.14f),
        spec.stroke,
    )
}

private fun DrawScope.drawIllustratedAirportTower(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val wing =
        Path().apply {
            moveTo(cx - w * 0.42f, baseY)
            lineTo(cx - w * 0.42f, baseY - h * 0.28f)
            quadraticTo(cx - w * 0.12f, baseY - h * 0.46f, cx + w * 0.40f, baseY - h * 0.26f)
            lineTo(cx + w * 0.40f, baseY)
            close()
        }
    drawPath(wing, spec.wall)
    drawPath(wing, spec.ink, style = spec.stroke)
    val shaft =
        Path().apply {
            moveTo(cx - w * 0.09f, baseY - h * 0.26f)
            lineTo(cx - w * 0.06f, baseY - h * 0.72f)
            lineTo(cx + w * 0.06f, baseY - h * 0.72f)
            lineTo(cx + w * 0.09f, baseY - h * 0.26f)
            close()
        }
    drawPath(shaft, spec.wall)
    drawPath(shaft, spec.ink, style = spec.stroke)
    val cab =
        Path().apply {
            moveTo(cx - w * 0.11f, baseY - h * 0.72f)
            lineTo(cx - w * 0.16f, baseY - h * 0.86f)
            lineTo(cx + w * 0.16f, baseY - h * 0.86f)
            lineTo(cx + w * 0.11f, baseY - h * 0.72f)
            close()
        }
    drawPath(cab, spec.glow)
    drawPath(cab, spec.ink, style = spec.stroke)
    rotate(-14f, pivot = Offset(cx + w * 0.28f, baseY - h * 0.76f)) {
        drawOval(
            Color(spec.recipe.trimAccentArgb).copy(alpha = 0.55f * spec.op),
            Offset(cx + w * 0.22f, baseY - h * 0.78f),
            Size(w * 0.12f, h * 0.032f),
        )
    }
}
