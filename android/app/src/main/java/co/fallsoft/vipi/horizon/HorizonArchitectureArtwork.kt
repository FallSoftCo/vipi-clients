package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Grouped immutable drawing spec for all 10 lineless cut-paper VipiTown vignettes. */
internal data class StructureDrawSpec(
    val cx: Float,
    val baseY: Float,
    val w: Float,
    val h: Float,
    val wallLit: Color,
    val wallShade: Color,
    val roofLit: Color,
    val roofShade: Color,
    val shadow: Color,
    val glow: Color,
    val recipe: HorizonStructureRecipe,
    val op: Float,
    val ripplePhase: Float,
    val reduceMotion: Boolean,
    val isNight: Boolean,
) {
    val smokeDrift: Float
        get() = if (reduceMotion) 0f else sin(ripplePhase * 2f * PI.toFloat()) * w * 0.04f
}

/**
 * Renders one of the 10 lineless Monument Valley × Studio Ghibli cut-paper VipiTown vignettes:
 * two-plane 3/4 lighting (sunlit front + shaded return plane + cast eaves shadow), recessed cutout
 * glowing windows with thin filled mullions, and ZERO dark wireframe outlines.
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
    val isNight = isNightWash(wash)
    val mix = if (wash.isSanctuaryDesaturated) 0.55f else 0.16f
    val roofMix = if (wash.isSanctuaryDesaturated) 0.50f else 0.10f
    val wallBase = HorizonSceneGeometry.lerpArgb(recipe.wallTintArgb, wash.structureFillArgb, mix)
    val roofBase = HorizonSceneGeometry.lerpArgb(recipe.roofTintArgb, wash.distantHillArgb, roofMix)
    val shadeAnchor = if (isNight) 0xFF1F1930L else 0xFF6B5C6EL
    val shadowCol =
        Color(if (isNight) 0xFF0E0A1AL else 0xFF3E2C3EL)
            .copy(alpha = (if (isNight) 0.44f else 0.18f) * op)
    val spec =
        StructureDrawSpec(
            cx = cx,
            baseY = baseY,
            w = w,
            h = h,
            wallLit = Color(wallBase).copy(alpha = op),
            wallShade =
                Color(
                        HorizonSceneGeometry.lerpArgb(
                            wallBase,
                            shadeAnchor,
                            if (isNight) 0.46f else 0.24f,
                        )
                    )
                    .copy(alpha = op),
            roofLit = Color(roofBase).copy(alpha = op),
            roofShade =
                Color(
                        HorizonSceneGeometry.lerpArgb(
                            roofBase,
                            shadeAnchor,
                            if (isNight) 0.52f else 0.30f,
                        )
                    )
                    .copy(alpha = op),
            shadow = shadowCol,
            glow =
                Color(wash.windowWarmGlowArgb)
                    .copy(
                        alpha = HorizonArchitectureCatalog.resolvedWindowGlowAlpha(op, recipe, wash)
                    ),
            recipe = recipe,
            op = op,
            ripplePhase = ripplePhase,
            reduceMotion = reduceMotion,
            isNight = isNight,
        )
    if (recipe.hasGroundContactShadow) {
        drawOval(shadowCol, Offset(cx - w * 0.48f, baseY - h * 0.035f), Size(w * 0.96f, h * 0.095f))
    }
    when (structure.structureId.archetype) {
        HorizonSilhouetteArchetype.CAFE_AWNING -> drawIllustratedCafe(spec)
        HorizonSilhouetteArchetype.PARK_CANOPY -> drawIllustratedPark(spec)
        HorizonSilhouetteArchetype.GABLE_HOME -> drawIllustratedHome(spec)
        HorizonSilhouetteArchetype.QUIET_COTTAGE -> drawIllustratedSleepingCottage(spec)
        HorizonSilhouetteArchetype.ARCHED_LIBRARY -> drawIllustratedLibrary(spec)
        HorizonSilhouetteArchetype.STUDIO_OFFICE -> drawIllustratedStudioV3(spec)
        HorizonSilhouetteArchetype.TRANSIT_STATION -> drawIllustratedStationV3(spec)
        HorizonSilhouetteArchetype.MARKET_STALLS -> drawIllustratedMarketV3(spec)
        HorizonSilhouetteArchetype.PAVILION_GYM -> drawIllustratedGymPavilionV3(spec)
        HorizonSilhouetteArchetype.TRAVEL_TOWER -> drawIllustratedAirportTowerV3(spec)
    }
}

internal fun DrawScope.drawTwoPlaneWall(
    spec: StructureDrawSpec,
    x: Float,
    y: Float,
    frontW: Float,
    sideW: Float,
    h: Float,
) {
    drawRect(spec.wallLit, Offset(x, y), Size(frontW + 0.5f, h))
    if (sideW > 0.5f) drawRect(spec.wallShade, Offset(x + frontW, y), Size(sideW, h))
    val ph = (h * 0.09f).coerceAtLeast(2.5f)
    drawRect(spec.wallShade, Offset(x, y + h - ph), Size(frontW + sideW, ph))
}

internal fun DrawScope.drawCutoutWindowV3(
    spec: StructureDrawSpec,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    shutters: Color? = null,
    flowerbox: Boolean = false,
) {
    if (spec.isNight) {
        val gr = maxOf(w, h) * 1.25f
        val c = Offset(x + w * 0.5f, y + h * 0.5f)
        drawCircle(
            Brush.radialGradient(
                listOf(spec.glow.copy(alpha = 0.48f * spec.op), Color.Transparent),
                c,
                gr,
            ),
            gr,
            c,
        )
    }
    if (shutters != null) {
        val shW = w * 0.26f
        val sc = shutters.copy(alpha = spec.op)
        drawRoundRect(sc, Offset(x - shW - 1.5f, y), Size(shW, h), CornerRadius(2f))
        drawRoundRect(
            sc.copy(alpha = 0.78f * spec.op),
            Offset(x + w + 1.5f, y),
            Size(shW, h),
            CornerRadius(2f),
        )
    }
    // Recessed reveal plane + warm luminous glass + thin filled mullion strips (ZERO strokes!)
    drawRoundRect(
        spec.shadow.copy(alpha = 0.48f * spec.op),
        Offset(x - 1.5f, y - 1.5f),
        Size(w + 3f, h + 3f),
        CornerRadius(w * 0.16f),
    )
    drawRoundRect(spec.glow, Offset(x, y), Size(w, h), CornerRadius(w * 0.14f))
    val mCol =
        (if (spec.isNight) Color(0xFF281F34L) else Color(0xFFFFF8ECL)).copy(alpha = 0.85f * spec.op)
    val mw = (w * 0.06f).coerceIn(1f, 2.2f)
    drawRect(mCol, Offset(x + w * 0.5f - mw * 0.5f, y), Size(mw, h))
    drawRect(mCol, Offset(x, y + h * 0.54f - mw * 0.5f), Size(w, mw))
    if (flowerbox) {
        val bh = (h * 0.22f).coerceAtLeast(3.5f)
        drawRoundRect(
            Color(0xFF9F5B48L).copy(alpha = spec.op),
            Offset(x - 1f, y + h - 0.5f),
            Size(w + 2f, bh),
            CornerRadius(2f),
        )
        drawCircle(
            Color(0xFFCF5C58L).copy(alpha = spec.op),
            bh * 0.36f,
            Offset(x + w * 0.26f, y + h - bh * 0.2f),
        )
        drawCircle(
            Color(0xFFF29A8CL).copy(alpha = spec.op),
            bh * 0.36f,
            Offset(x + w * 0.68f, y + h - bh * 0.2f),
        )
    }
}

internal fun DrawScope.drawFoliageBush(spec: StructureDrawSpec, bx: Float, by: Float, s: Float) {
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

internal fun DrawScope.drawGouacheAwning(
    spec: StructureDrawSpec,
    left: Float,
    right: Float,
    topY: Float,
    botY: Float,
    primary: Color,
) {
    drawRect(
        spec.shadow,
        Offset(left + 2f, botY),
        Size((right - left - 4f).coerceAtLeast(1f), (botY - topY) * 0.52f),
    )
    val segs = HorizonArchitectureCatalog.awningScallopCenters(left, right)
    segs.forEachIndexed { idx, (sx0, sx1) ->
        val band =
            Path().apply {
                moveTo(sx0 + 1f, topY)
                lineTo(sx1 + 1f, topY)
                lineTo(sx1, botY)
                lineTo(sx0, botY)
                close()
            }
        drawPath(band, if (idx % 2 == 0) primary else spec.wallLit)
        val scallop =
            Path().apply {
                moveTo(sx0, botY)
                lineTo(sx1, botY)
                quadraticTo((sx0 + sx1) * 0.5f, botY + (botY - topY) * 0.52f, sx0, botY)
                close()
            }
        drawPath(scallop, if (idx % 2 == 0) spec.roofShade else spec.wallShade)
    }
}

private fun DrawScope.drawSoftSteam(spec: StructureDrawSpec, x: Float, topY: Float) {
    val d = spec.smokeDrift
    drawCircle(
        Color.White.copy(alpha = 0.42f * spec.op),
        (spec.w * 0.032f).coerceAtLeast(2f),
        Offset(x + d * 0.4f, topY - spec.h * 0.06f),
    )
    drawCircle(
        Color.White.copy(alpha = 0.30f * spec.op),
        (spec.w * 0.044f).coerceAtLeast(2.5f),
        Offset(x + d, topY - spec.h * 0.14f),
    )
}

private fun DrawScope.drawIllustratedCafe(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.39f
    val fW = w * 0.58f
    val sW = w * 0.18f
    val eavesY = baseY - h * 0.68f
    drawRect(
        spec.roofShade,
        Offset(left + fW + sW * 0.3f, baseY - h * 0.94f),
        Size(w * 0.07f, h * 0.24f),
    )
    drawSoftSteam(spec, left + fW + sW * 0.6f, baseY - h * 0.95f)
    val mansardLit =
        Path().apply {
            moveTo(left - w * 0.04f, eavesY)
            lineTo(left + w * 0.06f, baseY - h * 0.89f)
            lineTo(left + fW, baseY - h * 0.89f)
            lineTo(left + fW, eavesY)
            close()
        }
    val mansardSh =
        Path().apply {
            moveTo(left + fW, baseY - h * 0.89f)
            lineTo(left + fW + sW - w * 0.04f, baseY - h * 0.89f)
            lineTo(left + fW + sW + w * 0.04f, eavesY)
            lineTo(left + fW, eavesY)
            close()
        }
    drawPath(mansardLit, Color(0xFF5D6B7AL).copy(alpha = spec.op))
    drawPath(mansardSh, Color(0xFF424E5CL).copy(alpha = spec.op))
    drawRoundRect(
        spec.wallLit,
        Offset(left + fW * 0.34f, baseY - h * 0.92f),
        Size(w * 0.19f, h * 0.24f),
        CornerRadius(w * 0.09f),
    )
    drawCutoutWindowV3(spec, left + fW * 0.38f, baseY - h * 0.86f, w * 0.11f, h * 0.13f)
    drawTwoPlaneWall(spec, left, eavesY, fW, sW, h * 0.68f)
    drawRect(spec.shadow, Offset(left, eavesY), Size(fW + sW, h * 0.055f))
    drawRoundRect(
        Color(0xFF4C332DL).copy(alpha = spec.op),
        Offset(left + fW * 0.12f, baseY - h * 0.63f),
        Size(fW * 0.76f, h * 0.095f),
        CornerRadius(3f),
    )
    drawCutoutWindowV3(
        spec,
        left + fW * 0.10f,
        baseY - h * 0.31f,
        fW * 0.44f,
        h * 0.24f,
        flowerbox = true,
    )
    drawCutoutWindowV3(spec, left + fW * 0.62f, baseY - h * 0.31f, fW * 0.28f, h * 0.31f)
    drawGouacheAwning(
        spec,
        left - w * 0.04f,
        left + fW + w * 0.02f,
        baseY - h * 0.46f,
        baseY - h * 0.34f,
        Color(spec.recipe.awningPrimaryArgb).copy(alpha = spec.op),
    )
    drawFoliageBush(spec, left + fW + sW + w * 0.04f, baseY, w * 0.085f)
}

private fun DrawScope.drawIllustratedPark(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val trunk = Color(spec.recipe.roofTintArgb).copy(alpha = spec.op)
    drawPath(
        Path().apply {
            moveTo(cx - w * 0.34f, baseY)
            lineTo(cx - w * 0.28f, baseY)
            lineTo(cx - w * 0.23f, baseY - h * 0.54f)
            lineTo(cx - w * 0.28f, baseY - h * 0.54f)
            close()
        },
        trunk,
    )
    drawPath(
        Path().apply {
            moveTo(cx + w * 0.28f, baseY)
            lineTo(cx + w * 0.33f, baseY)
            lineTo(cx + w * 0.27f, baseY - h * 0.48f)
            lineTo(cx + w * 0.22f, baseY - h * 0.48f)
            close()
        },
        trunk,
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
    val gw = w * 0.40f
    val gl = cx - gw * 0.5f
    val roofY = baseY - h * 0.47f
    drawRect(spec.wallLit, Offset(gl, baseY - h * 0.07f), Size(gw * 0.65f, h * 0.07f))
    drawRect(
        spec.wallShade,
        Offset(gl + gw * 0.65f, baseY - h * 0.07f),
        Size(gw * 0.35f, h * 0.07f),
    )
    drawPath(
        Path().apply {
            moveTo(gl - w * 0.07f, roofY + h * 0.03f)
            lineTo(cx, roofY - h * 0.26f)
            lineTo(cx + gw * 0.06f, roofY + h * 0.03f)
            close()
        },
        Color(0xFF6B9888L).copy(alpha = spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(cx + gw * 0.06f, roofY + h * 0.03f)
            lineTo(cx, roofY - h * 0.26f)
            lineTo(gl + gw + w * 0.07f, roofY + h * 0.03f)
            close()
        },
        Color(0xFF476B5EL).copy(alpha = spec.op),
    )
    val ly = roofY + h * 0.13f
    drawCircle(
        Brush.radialGradient(
            listOf(spec.glow.copy(alpha = 0.72f), Color.Transparent),
            Offset(cx, ly),
            w * 0.14f,
        ),
        w * 0.14f,
        Offset(cx, ly),
    )
    drawCircle(spec.glow, (w * 0.028f).coerceAtLeast(2f), Offset(cx, ly))
}

private fun DrawScope.drawIllustratedHome(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.37f
    val fW = w * 0.48f
    val sW = w * 0.20f
    val wallTop = baseY - h * 0.50f
    val peakX = left + fW * 0.50f
    drawRect(
        spec.roofShade,
        Offset(left + fW * 0.18f, baseY - h * 0.92f),
        Size(w * 0.08f, h * 0.28f),
    )
    drawSoftSteam(spec, left + fW * 0.22f, baseY - h * 0.92f)
    drawTwoPlaneWall(spec, left, wallTop, fW, sW, h * 0.50f)
    drawPath(
        Path().apply {
            moveTo(left, wallTop)
            lineTo(peakX, baseY - h * 0.85f)
            lineTo(left + fW, wallTop)
            close()
        },
        spec.wallLit,
    )
    drawPath(
        Path().apply {
            moveTo(left - w * 0.07f, wallTop + h * 0.05f)
            lineTo(peakX, baseY - h * 0.89f)
            lineTo(peakX, baseY - h * 0.77f)
            lineTo(left - w * 0.02f, wallTop + h * 0.09f)
            close()
        },
        spec.roofLit,
    )
    drawPath(
        Path().apply {
            moveTo(peakX, baseY - h * 0.89f)
            lineTo(left + fW + sW + w * 0.07f, wallTop + h * 0.20f)
            lineTo(left + fW + sW + w * 0.02f, wallTop + h * 0.24f)
            lineTo(left + fW, wallTop + h * 0.07f)
            close()
        },
        spec.roofShade,
    )
    drawCutoutWindowV3(spec, peakX - w * 0.07f, baseY - h * 0.67f, w * 0.14f, w * 0.14f)
    drawCutoutWindowV3(
        spec,
        left + fW * 0.14f,
        baseY - h * 0.35f,
        fW * 0.38f,
        h * 0.21f,
        shutters = Color(0xFF5D7A68L),
        flowerbox = true,
    )
    drawRoundRect(
        Color(spec.recipe.trimAccentArgb).copy(alpha = spec.op),
        Offset(left + fW * 0.66f, baseY - h * 0.30f),
        Size(fW * 0.24f, h * 0.30f),
        CornerRadius(w * 0.06f),
    )
    drawFoliageBush(spec, left - w * 0.03f, baseY, w * 0.09f)
}

private fun DrawScope.drawIllustratedSleepingCottage(spec: StructureDrawSpec) {
    drawIllustratedHome(spec.copy(w = spec.w * 0.96f, h = spec.h * 0.94f, reduceMotion = true))
    val lift =
        if (spec.reduceMotion) 0f else sin(spec.ripplePhase * 2f * PI.toFloat()) * spec.h * 0.04f
    drawCircle(
        spec.glow.copy(alpha = 0.68f * spec.op),
        2.2.dp.toPx(),
        Offset(spec.cx + spec.w * 0.24f, spec.baseY - spec.h * 0.92f + lift),
    )
}

private fun DrawScope.drawIllustratedLibrary(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.41f
    val bw = w * 0.82f
    val wallTop = baseY - h * 0.50f
    drawRect(spec.wallLit, Offset(cx - w * 0.22f, baseY - h * 0.64f), Size(w * 0.26f, h * 0.16f))
    drawRect(spec.wallShade, Offset(cx + w * 0.04f, baseY - h * 0.64f), Size(w * 0.18f, h * 0.16f))
    drawArc(
        spec.roofLit,
        180f,
        180f,
        true,
        Offset(cx - w * 0.23f, baseY - h * 0.88f),
        Size(w * 0.46f, h * 0.56f),
    )
    drawArc(
        spec.roofShade,
        270f,
        90f,
        true,
        Offset(cx - w * 0.23f, baseY - h * 0.88f),
        Size(w * 0.46f, h * 0.56f),
    )
    drawCircle(
        Color(0xFFD9B266L).copy(alpha = spec.op),
        (w * 0.028f).coerceAtLeast(2f),
        Offset(cx, baseY - h * 0.94f),
    )
    drawTwoPlaneWall(spec, left, wallTop, bw * 0.78f, bw * 0.22f, h * 0.50f)
    drawPath(
        Path().apply {
            moveTo(cx - w * 0.18f, wallTop)
            lineTo(cx, wallTop - h * 0.12f)
            lineTo(cx + w * 0.18f, wallTop)
            close()
        },
        spec.wallLit,
    )
    for (i in -1..1) {
        drawCutoutWindowV3(
            spec,
            cx + i * w * 0.22f - w * 0.068f,
            baseY - h * 0.39f,
            w * 0.136f,
            h * 0.28f,
        )
    }
    for (tx in listOf(left - w * 0.03f, left + bw + w * 0.03f)) {
        drawOval(
            Color(0xFF456651L).copy(alpha = spec.op),
            Offset(tx - w * 0.04f, baseY - h * 0.44f),
            Size(w * 0.08f, h * 0.40f),
        )
    }
}
