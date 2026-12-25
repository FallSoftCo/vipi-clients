package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Grouped immutable drawing spec for all 10 lineless tactile VipiTown vignettes. */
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
 * Renders one of the 10 v3.1 lineless Monument Valley × Studio Ghibli tactile cut-paper VipiTown
 * vignettes: distinct material palettes per building, mottled plaster / masonry clusters / timber
 * planks without dark wireframe outlines, and sculpted lighting props (chochin lanterns, brass
 * sconces, hexagonal gazebo lantern, clock dial ticks & hands).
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
    val (wallArgb, roofArgb) = distinctMaterialPalette(structure.structureId.archetype)
    val mix = if (wash.isSanctuaryDesaturated) 0.50f else 0.10f
    val roofMix = if (wash.isSanctuaryDesaturated) 0.46f else 0.08f
    val wallBase = HorizonSceneGeometry.lerpArgb(wallArgb, wash.structureFillArgb, mix)
    val roofBase = HorizonSceneGeometry.lerpArgb(roofArgb, wash.distantHillArgb, roofMix)
    val shadeAnchor = if (isNight) 0xFF181328L else 0xFF4F4358L
    val shadowCol =
        Color(if (isNight) 0xFF0E0A1AL else 0xFF362436L)
            .copy(alpha = (if (isNight) 0.48f else 0.22f) * op)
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
                            if (isNight) 0.52f else 0.26f,
                        )
                    )
                    .copy(alpha = op),
            roofLit = Color(roofBase).copy(alpha = op),
            roofShade =
                Color(
                        HorizonSceneGeometry.lerpArgb(
                            roofBase,
                            shadeAnchor,
                            if (isNight) 0.56f else 0.32f,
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

private fun distinctMaterialPalette(arch: HorizonSilhouetteArchetype): Pair<Long, Long> =
    when (arch) {
        HorizonSilhouetteArchetype.CAFE_AWNING -> 0xFFEFE4D2L to 0xFF4B5B72L
        HorizonSilhouetteArchetype.PARK_CANOPY -> 0xFFCBBBA4L to 0xFF5D9688L
        HorizonSilhouetteArchetype.GABLE_HOME -> 0xFFEEDBA8L to 0xFFAE563FL
        HorizonSilhouetteArchetype.QUIET_COTTAGE -> 0xFFE6C4B6L to 0xFFC4985AL
        HorizonSilhouetteArchetype.ARCHED_LIBRARY -> 0xFFE6E2D8L to 0xFF4F8C84L
        HorizonSilhouetteArchetype.STUDIO_OFFICE -> 0xFFC6725BL to 0xFF4D515EL
        HorizonSilhouetteArchetype.TRANSIT_STATION -> 0xFFDFC498L to 0xFF3F6B66L
        HorizonSilhouetteArchetype.MARKET_STALLS -> 0xFF58433AL to 0xFF424B5AL
        HorizonSilhouetteArchetype.PAVILION_GYM -> 0xFFD6A878L to 0xFF8EC2C8L
        HorizonSilhouetteArchetype.TRAVEL_TOWER -> 0xFFD3DADFL to 0xFFC67460L
    }

internal fun DrawScope.drawTwoPlaneWall(
    spec: StructureDrawSpec,
    x: Float,
    y: Float,
    frontW: Float,
    sideW: Float,
    h: Float,
    texture: String = "plaster",
) {
    drawRect(
        Brush.verticalGradient(
            listOf(spec.wallLit, spec.wallShade.copy(alpha = spec.op * 0.96f)),
            y,
            y + h,
        ),
        Offset(x, y),
        Size(frontW + 0.5f, h),
    )
    when (texture) {
        "brick" -> drawMasonryTexture(spec, x, y, frontW, h, 0.14f, 0.09f)
        "stone" -> drawMasonryTexture(spec, x, y, frontW, h, 0.22f, 0.13f)
        "wood" -> drawWoodPlanksTexture(spec, x, y, frontW, h, 7)
        else -> drawPlasterMottleTexture(spec, x, y, frontW, h)
    }
    if (sideW > 0.5f) {
        drawRect(spec.wallShade, Offset(x + frontW, y), Size(sideW, h))
        if (texture == "wood") drawWoodPlanksTexture(spec, x + frontW, y, sideW, h, 3)
    }
    val ph = (h * 0.10f).coerceAtLeast(2.5f)
    drawRect(spec.wallShade, Offset(x, y + h - ph), Size(frontW + sideW, ph))
}

internal fun DrawScope.drawPlasterMottleTexture(
    spec: StructureDrawSpec,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
) {
    val hi = Color(0xFFFFFBF2L).copy(alpha = (if (spec.isNight) 0.06f else 0.16f) * spec.op)
    val lo = spec.shadow.copy(alpha = (if (spec.isNight) 0.10f else 0.08f) * spec.op)
    drawOval(hi, Offset(x + w * 0.08f, y + h * 0.14f), Size(w * 0.38f, h * 0.24f))
    drawOval(lo, Offset(x + w * 0.46f, y + h * 0.42f), Size(w * 0.42f, h * 0.26f))
    drawOval(hi, Offset(x + w * 0.18f, y + h * 0.68f), Size(w * 0.32f, h * 0.20f))
}

internal fun DrawScope.drawMasonryTexture(
    spec: StructureDrawSpec,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    bwFrac: Float,
    bhFrac: Float,
) {
    val bw = (w * bwFrac).coerceAtLeast(4f)
    val bh = (h * bhFrac).coerceAtLeast(2.5f)
    val hi = Color(0xFFFFF0D8L).copy(alpha = (if (spec.isNight) 0.14f else 0.26f) * spec.op)
    val lo = Color(0xFF422826L).copy(alpha = (if (spec.isNight) 0.18f else 0.24f) * spec.op)
    val coords =
        listOf(
            0.10f to 0.14f,
            0.56f to 0.18f,
            0.24f to 0.38f,
            0.68f to 0.46f,
            0.12f to 0.64f,
            0.46f to 0.72f,
        )
    coords.forEachIndexed { idx, (fx, fy) ->
        drawRoundRect(
            if (idx % 2 == 0) lo else hi,
            Offset(x + w * fx, y + h * fy),
            Size(bw, bh),
            CornerRadius(1.2f),
        )
    }
}

internal fun DrawScope.drawWoodPlanksTexture(
    spec: StructureDrawSpec,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    count: Int,
) {
    val pw = w / count
    val hi = Color(0xFFFFF2DCL).copy(alpha = (if (spec.isNight) 0.08f else 0.16f) * spec.op)
    val lo = Color(0xFF3E291FL).copy(alpha = (if (spec.isNight) 0.10f else 0.18f) * spec.op)
    for (i in 0 until count) {
        drawRect(
            if (i % 2 == 0) hi else lo,
            Offset(x + i * pw, y),
            Size((pw - 0.8f).coerceAtLeast(1f), h),
        )
    }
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
                listOf(spec.glow.copy(alpha = 0.50f * spec.op), Color.Transparent),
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
    drawRoundRect(
        spec.shadow.copy(alpha = 0.50f * spec.op),
        Offset(x - 1.5f, y - 1.5f),
        Size(w + 3f, h + 3f),
        CornerRadius(w * 0.16f),
    )
    drawRoundRect(spec.glow, Offset(x, y), Size(w, h), CornerRadius(w * 0.14f))
    val mCol =
        (if (spec.isNight) Color(0xFF281F34L) else Color(0xFFFFF8ECL)).copy(alpha = 0.88f * spec.op)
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
    drawPath(mansardLit, spec.roofLit)
    drawPath(mansardSh, spec.roofShade)
    drawRoundRect(
        spec.wallLit,
        Offset(left + fW * 0.34f, baseY - h * 0.92f),
        Size(w * 0.19f, h * 0.24f),
        CornerRadius(w * 0.09f),
    )
    drawCutoutWindowV3(spec, left + fW * 0.38f, baseY - h * 0.86f, w * 0.11f, h * 0.13f)
    // Wrought-iron balcony railing & flowerbox on arched dormer
    drawRect(
        Color(0xFF3A353EL).copy(alpha = spec.op),
        Offset(left + fW * 0.30f, baseY - h * 0.72f),
        Size(w * 0.26f, 2f),
    )
    drawCircle(
        Color(0xFFD65E58L).copy(alpha = spec.op),
        2.5f,
        Offset(left + fW * 0.38f, baseY - h * 0.73f),
    )
    drawCircle(
        Color(0xFF56844EL).copy(alpha = spec.op),
        2.5f,
        Offset(left + fW * 0.45f, baseY - h * 0.735f),
    )
    drawTwoPlaneWall(spec, left, eavesY, fW, sW, h * 0.68f, texture = "stone")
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
    drawBrassSconceV3(spec, left + fW * 0.575f, baseY - h * 0.27f, w * 0.024f)
    drawGouacheAwning(
        spec,
        left - w * 0.04f,
        left + fW + w * 0.02f,
        baseY - h * 0.46f,
        baseY - h * 0.34f,
        Color(0xFFBC4E4BL).copy(alpha = spec.op),
    )
    drawFoliageBush(spec, left + fW + sW + w * 0.04f, baseY, w * 0.085f)
}

private fun DrawScope.drawIllustratedPark(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val trunk = Color(0xFF6A4834L).copy(alpha = spec.op)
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
    // Warm flagstone pool & carved cedar knee-braces
    drawOval(
        (if (spec.isNight) spec.glow else Color(0xFFFFF0C4L)).copy(
            alpha = (if (spec.isNight) 0.26f else 0.32f) * spec.op
        ),
        Offset(cx - gw * 0.46f, baseY - h * 0.04f),
        Size(gw * 0.92f, h * 0.09f),
    )
    drawPath(
        Path().apply {
            moveTo(gl + gw * 0.06f, roofY + 2f)
            lineTo(gl + gw * 0.06f, roofY + h * 0.11f)
            lineTo(gl + gw * 0.22f, roofY + 2f)
            close()
        },
        Color(0xFF8C5A38L).copy(alpha = spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(gl + gw * 0.94f, roofY + 2f)
            lineTo(gl + gw * 0.94f, roofY + h * 0.11f)
            lineTo(gl + gw * 0.78f, roofY + 2f)
            close()
        },
        Color(0xFF7D4E30L).copy(alpha = spec.op),
    )
    drawPath(
        Path().apply {
            moveTo(gl - w * 0.07f, roofY + h * 0.03f)
            lineTo(cx, roofY - h * 0.26f)
            lineTo(cx + gw * 0.06f, roofY + h * 0.03f)
            close()
        },
        spec.roofLit,
    )
    drawPath(
        Path().apply {
            moveTo(cx + gw * 0.06f, roofY + h * 0.03f)
            lineTo(cx, roofY - h * 0.26f)
            lineTo(gl + gw + w * 0.07f, roofY + h * 0.03f)
            close()
        },
        spec.roofShade,
    )
    drawHangingLanternV3(spec, cx, roofY + h * 0.04f, w * 0.035f)
}

private fun DrawScope.drawIllustratedHome(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.37f
    val fW = w * 0.48f
    val sW = w * 0.20f
    val wallTop = baseY - h * 0.50f
    val peakX = left + fW * 0.50f
    drawRect(
        Color(0xFF9C8D7EL).copy(alpha = spec.op),
        Offset(left + fW * 0.18f, baseY - h * 0.92f),
        Size(w * 0.08f, h * 0.28f),
    )
    drawSoftSteam(spec, left + fW * 0.22f, baseY - h * 0.92f)
    drawTwoPlaneWall(spec, left, wallTop, fW, sW, h * 0.50f, texture = "plaster")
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
        shutters = Color(0xFF47634CL),
        flowerbox = true,
    )
    drawRoundRect(
        Color(0xFF8F523EL).copy(alpha = spec.op),
        Offset(left + fW * 0.66f, baseY - h * 0.30f),
        Size(fW * 0.24f, h * 0.30f),
        CornerRadius(w * 0.06f),
    )
    drawBrassSconceV3(spec, left + fW * 0.94f, baseY - h * 0.32f, w * 0.021f)
    drawFoliageBush(spec, left - w * 0.03f, baseY, w * 0.09f)
}

private fun DrawScope.drawIllustratedSleepingCottage(spec: StructureDrawSpec) {
    val (cx, baseY, w, h) = listOf(spec.cx, spec.baseY, spec.w, spec.h)
    val left = cx - w * 0.36f
    val fW = w * 0.52f
    val sW = w * 0.18f
    val wallTop = baseY - h * 0.44f
    drawRect(
        Color(0xFF7D6B68L).copy(alpha = spec.op),
        Offset(cx - w * 0.26f, baseY - h * 0.88f),
        Size(w * 0.075f, h * 0.24f),
    )
    drawTwoPlaneWall(spec, left, wallTop, fW, sW, h * 0.44f, texture = "plaster")
    val thBase =
        Path().apply {
            moveTo(left - w * 0.09f, wallTop + h * 0.06f)
            cubicTo(
                left - w * 0.03f,
                baseY - h * 0.72f,
                cx - w * 0.12f,
                baseY - h * 0.90f,
                cx,
                baseY - h * 0.90f,
            )
            cubicTo(
                cx + w * 0.12f,
                baseY - h * 0.90f,
                left + fW + sW + w * 0.03f,
                baseY - h * 0.72f,
                left + fW + sW + w * 0.09f,
                wallTop + h * 0.06f,
            )
            quadraticTo(cx, wallTop - h * 0.04f, left - w * 0.09f, wallTop + h * 0.06f)
            close()
        }
    drawPath(thBase, spec.roofLit)
    clipPath(thBase) {
        val shCres =
            Path().apply {
                moveTo(cx - w * 0.04f, baseY - h * 0.92f)
                cubicTo(
                    cx + w * 0.16f,
                    baseY - h * 0.76f,
                    cx + w * 0.14f,
                    baseY - h * 0.54f,
                    cx + w * 0.08f,
                    wallTop + h * 0.10f,
                )
                lineTo(cx + w * 0.6f, wallTop + h * 0.10f)
                lineTo(cx + w * 0.6f, baseY - h * 0.92f)
                close()
            }
        drawPath(shCres, spec.roofShade.copy(alpha = 0.78f * spec.op))
    }
    drawCutoutWindowV3(spec, cx - w * 0.09f, baseY - h * 0.68f, w * 0.17f, h * 0.16f)
    drawCutoutWindowV3(
        spec,
        left + fW * 0.14f,
        baseY - h * 0.30f,
        fW * 0.34f,
        h * 0.19f,
        shutters = Color(0xFF564258L),
    )
    drawRoundRect(
        Color(0xFF563E52L).copy(alpha = spec.op),
        Offset(left + fW * 0.64f, baseY - h * 0.30f),
        Size(fW * 0.28f, h * 0.30f),
        CornerRadius(w * 0.06f),
    )
    // Dutch half-door warm crack-of-light glow & brass latch
    drawRect(
        spec.glow.copy(alpha = (if (spec.isNight) 0.76f else 0.40f) * spec.op),
        Offset(left + fW * 0.66f, baseY - h * 0.155f),
        Size(fW * 0.24f, 1.8f),
    )
    drawCircle(
        Color(0xFFD9B266L).copy(alpha = spec.op),
        2f,
        Offset(left + fW * 0.83f, baseY - h * 0.18f),
    )
    drawFoliageBush(spec, left - w * 0.03f, baseY, w * 0.085f)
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
    // Weathered verdigris patina band across dome
    drawOval(
        Color(0xFF9AD4C8L).copy(alpha = (if (spec.isNight) 0.16f else 0.30f) * spec.op),
        Offset(cx - w * 0.20f, baseY - h * 0.72f),
        Size(w * 0.40f, h * 0.055f),
    )
    drawRect(spec.wallLit, Offset(cx - w * 0.04f, baseY - h * 0.94f), Size(w * 0.08f, h * 0.06f))
    drawCircle(
        Color(0xFFD9B266L).copy(alpha = spec.op),
        (w * 0.025f).coerceAtLeast(2f),
        Offset(cx, baseY - h * 0.98f),
    )
    drawTwoPlaneWall(spec, left, wallTop, bw * 0.78f, bw * 0.22f, h * 0.50f, texture = "stone")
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
