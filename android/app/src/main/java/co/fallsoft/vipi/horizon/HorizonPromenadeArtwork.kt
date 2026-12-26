package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAppearance
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorPolicy
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.mirror.MirrorViewAngle
import co.fallsoft.vipi.mirror.drawMirrorLayer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Plane 3/4 renderer for Vipi's v3 Living Horizon: low-alpha continuous street infill,
 * foreshortened cobblestone promenade with warm amber spill reflections, curving stepping-stone
 * garden path, scattered night fireflies, vintage gooseneck lamps, swooping festoon string lights,
 * and stylized strolling animal friends with scarves & activity props.
 */
fun DrawScope.drawMidgroundStreetInfillAndHedge(
    layout: HorizonSceneLayout,
    density: HorizonStreetscapeDensity = HorizonStreetscapeDensity.SUBURBAN,
) {
    if (layout.isCalmEmptyDaySky) return
    val wash = layout.skyWash
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val groundY = metrics.groundYPt.dp.toPx()
    val sc = (size.width / 560.dp.toPx()).coerceAtLeast(0.45f)
    val isNight = isNightWash(wash)
    if (density == HorizonStreetscapeDensity.RURAL) {
        drawRuralFenceAndMeadowRidge(groundY, sc, isNight, layout.expandFraction)
        return
    }
    val wallCol = Color(wash.structureFillArgb).copy(alpha = if (isNight) 0.72f else 0.56f)
    val roofCol = Color(wash.distantHillArgb).copy(alpha = if (isNight) 0.80f else 0.68f)
    val winCol =
        if (isNight) Color(wash.windowWarmGlowArgb).copy(alpha = 0.54f)
        else Color(wash.structureInkArgb).copy(alpha = 0.16f)

    val slots =
        if (density == HorizonStreetscapeDensity.URBAN) {
            listOf(
                0.04f to 76f,
                0.15f to 88f,
                0.27f to 72f,
                0.40f to 96f,
                0.54f to 80f,
                0.67f to 92f,
                0.80f to 78f,
                0.93f to 86f,
            )
        } else {
            listOf(
                0.05f to 58f,
                0.26f to 50f,
                0.46f to 54f,
                0.66f to 56f,
                0.84f to 52f,
                0.96f to 60f,
            )
        }
    slots.forEachIndexed { idx, (fx, baseH) ->
        val bw =
            (if (density == HorizonStreetscapeDensity.URBAN) 58f else 52f + (idx % 2) * 12f)
                .dp
                .toPx() * sc
        val bh = (baseH * (0.68f + 0.34f * layout.expandFraction)).dp.toPx() * sc
        val bx = size.width * fx - bw * 0.5f
        val by = groundY - bh
        drawRect(wallCol, Offset(bx, by), Size(bw, bh))
        val roof =
            Path().apply {
                if (density == HorizonStreetscapeDensity.URBAN) {
                    moveTo(bx - 1f * sc, by)
                    lineTo(bx + bw + 1f * sc, by)
                    lineTo(bx + bw + 1f * sc, by - 5f * sc)
                    lineTo(bx - 1f * sc, by - 5f * sc)
                } else if (idx % 2 == 0) {
                    moveTo(bx - 3f * sc, by + 2f)
                    lineTo(bx + bw * 0.5f, by - bh * 0.28f)
                    lineTo(bx + bw + 3f * sc, by + 2f)
                } else {
                    moveTo(bx - 2f * sc, by + 2f)
                    lineTo(bx + bw * 0.14f, by - bh * 0.22f)
                    lineTo(bx + bw * 0.86f, by - bh * 0.22f)
                    lineTo(bx + bw + 2f * sc, by + 2f)
                }
                close()
            }
        drawPath(roof, roofCol)
        val wRows = if (density == HorizonStreetscapeDensity.URBAN) 2 else 1
        for (c in 0..1) {
            for (r in 0..wRows) {
                drawRoundRect(
                    winCol,
                    Offset(bx + bw * (0.24f + c * 0.34f), by + bh * (0.18f + r * 0.24f)),
                    Size(bw * 0.18f, bh * 0.14f),
                    CornerRadius(1.5f),
                )
            }
        }
    }
    if (density == HorizonStreetscapeDensity.SUBURBAN) {
        val hedgeR = (10f + 12f * layout.expandFraction).dp.toPx() * sc
        val deepHedge = if (isNight) Color(0xFF20302EL) else Color(0xFF607B56L)
        val litHedge = if (isNight) Color(0xFF334942L) else Color(0xFF8AA670L)
        var hx = -hedgeR
        var idx = 0
        while (hx < size.width + hedgeR) {
            val r = hedgeR * (0.85f + (idx % 3) * 0.14f)
            drawOval(
                deepHedge.copy(alpha = 0.88f),
                Offset(hx - r * 0.6f, groundY - r * 1.1f),
                Size(r * 1.4f, r * 1.2f),
            )
            drawOval(
                litHedge.copy(alpha = 0.68f),
                Offset(hx - r * 0.42f, groundY - r * 1.18f),
                Size(r * 0.95f, r * 0.74f),
            )
            hx += 20.dp.toPx() * sc
            idx++
        }
    }
}

private fun DrawScope.drawRuralFenceAndMeadowRidge(
    groundY: Float,
    sc: Float,
    isNight: Boolean,
    expand: Float,
) {
    val wallLit = if (isNight) Color(0xFF4B4250L) else Color(0xFFCBBBA4L)
    val wallSh = if (isNight) Color(0xFF332C3CL) else Color(0xFF9F8F7BL)
    val rail = if (isNight) Color(0xFF3E3034L) else Color(0xFF8E6D4FL)
    val postH = (12f + 8f * expand).dp.toPx() * sc
    val segW = 28.dp.toPx() * sc
    var x = 0f
    var idx = 0
    while (x < size.width + segW) {
        val sw = (14f + (idx % 3) * 5f).dp.toPx() * sc
        val sh = (6f + (idx % 2) * 3f).dp.toPx() * sc
        drawRoundRect(
            if (idx % 2 == 0) wallLit else wallSh,
            Offset(x, groundY - sh),
            Size(sw, sh + 2f),
            CornerRadius(3.5f * sc),
        )
        if (idx % 3 == 0) {
            drawRect(rail, Offset(x + 2f, groundY - postH), Size(3.2f * sc, postH))
        }
        x += segW * 0.85f
        idx++
    }
    drawRect(
        rail.copy(alpha = 0.85f),
        Offset(0f, groundY - postH * 0.76f),
        Size(size.width, 2.4f * sc),
    )
    drawRect(
        rail.copy(alpha = 0.72f),
        Offset(0f, groundY - postH * 0.42f),
        Size(size.width, 2.2f * sc),
    )
}

fun DrawScope.drawCobblestoneAndGardenApron(
    layout: HorizonSceneLayout,
    metrics: PromenadeHorizonMetrics,
    atmo: HorizonAtmosphereSpec,
    ripplePhase: Float,
    density: HorizonStreetscapeDensity = HorizonStreetscapeDensity.SUBURBAN,
) {
    val wash = layout.skyWash
    val groundY = metrics.groundYPt.dp.toPx()
    val curbY = metrics.curbBottomYPt.dp.toPx().coerceAtMost(size.height)
    val isNight = isNightWash(wash)
    val sc = (size.width / 560.dp.toPx()).coerceAtLeast(0.45f)
    val sidewalkBase =
        Color(HorizonSceneGeometry.lerpArgb(wash.structureFillArgb, wash.distantHillArgb, 0.24f))
    val sidewalkShade =
        Color(HorizonSceneGeometry.lerpArgb(wash.structureFillArgb, wash.distantHillArgb, 0.56f))
    val curbHi = Color(wash.horizonGlowArgb)
    val ink = Color(wash.structureInkArgb)

    val endMeadow =
        Color(HorizonSceneGeometry.lerpArgb(wash.foregroundMeadowArgb, wash.distantHillArgb, 0.30f))
    drawRect(
        Brush.verticalGradient(
            listOf(Color(wash.foregroundMeadowArgb), endMeadow),
            curbY,
            size.height,
        ),
        Offset(0f, curbY),
        Size(size.width, (size.height - curbY).coerceAtLeast(1f)),
    )
    if (!layout.isCalmEmptyDaySky) {
        drawRect(
            Brush.verticalGradient(listOf(sidewalkBase, sidewalkShade), groundY, curbY),
            Offset(0f, groundY - 2f),
            Size(size.width, (curbY - groundY + 4f).coerceAtLeast(8f)),
        )
        drawPromenadeFlagstones(layout, wash, groundY, curbY, sidewalkShade, ink, sc)
        // Warm amber light-spill pools beneath occupied structures & lamp posts
        val glowCol = Color(wash.windowWarmGlowArgb)
        val spillA = if (isNight) 0.34f else 0.16f
        val glowXs =
            layout.structures.map { it.centerXPt.dp.toPx() } +
                metrics.streetLampFracs.map { size.width * it }
        for (gx in glowXs) {
            val gw = 46.dp.toPx() * sc
            drawOval(
                Brush.radialGradient(
                    listOf(glowCol.copy(alpha = spillA), Color.Transparent),
                    Offset(gx, groundY + (curbY - groundY) * 0.42f),
                    gw,
                ),
                Offset(gx - gw, groundY),
                Size(gw * 2f, (curbY - groundY).coerceAtLeast(10f)),
            )
        }
        drawPromenadeCurbAndRails(density, isNight, groundY, curbY, curbHi, ink)
    }
    if (layout.expandFraction > 0.20f) {
        drawGardenMeadowPathAndFireflies(
            layout,
            atmo,
            curbY,
            sidewalkBase,
            ink,
            isNight,
            ripplePhase,
        )
    }
}

private fun DrawScope.drawPromenadeFlagstones(
    layout: HorizonSceneLayout,
    wash: HorizonSkyWash,
    groundY: Float,
    curbY: Float,
    sidewalkShade: Color,
    ink: Color,
    sc: Float,
) {
    val rows = (3 + (layout.expandFraction * 2f).toInt()).coerceIn(3, 5)
    var curRowY = groundY + 1f
    val span = (curbY - groundY).coerceAtLeast(10f)
    for (row in 0 until rows) {
        val weight = (row + 1f) / rows.toFloat()
        val rowH = span * (0.14f + 0.14f * weight) / 0.72f
        val stoneW = (28f + row * 12f).dp.toPx() * sc
        val off = if (row % 2 == 0) 0f else stoneW * 0.48f
        var sx = -off
        var col = 0
        while (sx < size.width + stoneW && curRowY < curbY - 1f) {
            val dh = rowH.coerceAtMost(curbY - curRowY)
            val v = (Math.floorMod(row * 17 + col * 31, 5) - 2) * 0.05f
            val stCol =
                if (v >= 0f)
                    Color(
                        HorizonSceneGeometry.lerpArgb(
                            wash.structureFillArgb,
                            wash.horizonGlowArgb,
                            v * 2f,
                        )
                    )
                else sidewalkShade
            drawRoundRect(
                stCol.copy(alpha = 0.52f),
                Offset(sx + 1f, curRowY + 0.8f),
                Size((stoneW - 2f).coerceAtLeast(2f), (dh - 1.6f).coerceAtLeast(2f)),
                CornerRadius(2.5f),
            )
            drawRoundRect(
                ink.copy(alpha = 0.09f),
                Offset(sx + 1f, curRowY + 0.8f),
                Size((stoneW - 2f).coerceAtLeast(2f), (dh - 1.6f).coerceAtLeast(2f)),
                CornerRadius(2.5f),
                Stroke(0.6f),
            )
            sx += stoneW
            col++
        }
        curRowY += rowH
    }
}

private fun DrawScope.drawPromenadeCurbAndRails(
    density: HorizonStreetscapeDensity,
    isNight: Boolean,
    groundY: Float,
    curbY: Float,
    curbHi: Color,
    ink: Color,
) {
    if (density == HorizonStreetscapeDensity.URBAN) {
        val railY = groundY + (curbY - groundY) * 0.64f
        val railCol =
            if (isNight) Color(0xFFAAB8C8L).copy(alpha = 0.40f)
            else Color(0xFF687480L).copy(alpha = 0.42f)
        drawRect(railCol, Offset(0f, railY), Size(size.width, 1.4.dp.toPx()))
        drawRect(
            railCol.copy(alpha = railCol.alpha * 0.75f),
            Offset(0f, railY + 5.dp.toPx()),
            Size(size.width, 1.2.dp.toPx()),
        )
    }
    drawLine(
        curbHi.copy(alpha = 0.60f),
        Offset(0f, groundY),
        Offset(size.width, groundY),
        1.4.dp.toPx(),
    )
    drawLine(ink.copy(alpha = 0.24f), Offset(0f, curbY), Offset(size.width, curbY), 1.2.dp.toPx())
}

private fun DrawScope.drawGardenMeadowPathAndFireflies(
    layout: HorizonSceneLayout,
    atmo: HorizonAtmosphereSpec,
    curbY: Float,
    sidewalkBase: Color,
    ink: Color,
    isNight: Boolean,
    ripplePhase: Float,
) {
    val a = ((layout.expandFraction - 0.20f) / 0.80f).coerceIn(0f, 1f)
    val remH = size.height - curbY
    if (remH > 28.dp.toPx()) {
        val path =
            Path().apply {
                moveTo(size.width * 0.42f, curbY)
                cubicTo(
                    size.width * 0.34f,
                    curbY + remH * 0.42f,
                    size.width * 0.60f,
                    curbY + remH * 0.68f,
                    size.width * 0.44f,
                    size.height,
                )
                lineTo(size.width * 0.70f, size.height)
                cubicTo(
                    size.width * 0.80f,
                    curbY + remH * 0.64f,
                    size.width * 0.56f,
                    curbY + remH * 0.38f,
                    size.width * 0.58f,
                    curbY,
                )
                close()
            }
        drawPath(path, sidewalkBase.copy(alpha = 0.68f * a))
    }
    val tuftInk = ink.copy(alpha = 0.24f * a)
    for (t in atmo.grassTufts) {
        val tx = size.width * t.xFrac
        val ty = (curbY + t.yOffsetFromRidgePt.dp.toPx()).coerceAtMost(size.height - 6.dp.toPx())
        val s = t.scale * 4.2.dp.toPx()
        drawLine(tuftInk, Offset(tx, ty), Offset(tx - s * 0.6f, ty - s), 0.9.dp.toPx())
        drawLine(tuftInk, Offset(tx, ty), Offset(tx + s * 0.7f, ty - s * 0.85f), 0.9.dp.toPx())
        if (t.hasBlossom) {
            drawCircle(
                Color(t.blossomArgb).copy(alpha = 0.80f * a),
                1.8.dp.toPx(),
                Offset(tx, ty - s * 1.1f),
            )
        }
    }
    if (isNight) {
        val fireflies =
            listOf(
                0.18f to 0.34f,
                0.31f to 0.66f,
                0.48f to 0.30f,
                0.64f to 0.58f,
                0.79f to 0.36f,
                0.88f to 0.68f,
            )
        fireflies.forEachIndexed { idx, (fx, fy) ->
            val pulse =
                if (layout.reduceMotion) 0.72f
                else 0.42f + 0.58f * abs(sin((ripplePhase + idx * 0.19f) * PI.toFloat()))
            val pt = Offset(size.width * fx, curbY + remH * fy)
            val r = 6.dp.toPx()
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFFFFEA9EL).copy(alpha = 0.72f * pulse * a), Color.Transparent),
                    pt,
                    r,
                ),
                r,
                pt,
            )
            drawCircle(Color(0xFFFFF8DCL).copy(alpha = 0.9f * a), 1.2.dp.toPx(), pt)
        }
    }
}

fun DrawScope.drawStreetLampsAndFestoonStrings(layout: HorizonSceneLayout) {
    if (layout.isCalmEmptyDaySky) return
    val wash = layout.skyWash
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val groundPx = metrics.groundYPt.dp.toPx()
    val isNight = isNightWash(wash)
    val lampH = HorizonSceneGeometry.lerpFloat(18f, 46f, layout.expandFraction).dp.toPx()
    val postCol = if (isNight) Color(0xFF171320L) else Color(0xFF423638L)
    val glowCol = Color(wash.windowWarmGlowArgb)
    val tops = ArrayList<Offset>(metrics.streetLampFracs.size)

    for (frac in metrics.streetLampFracs) {
        val lx = size.width * frac
        val ly = groundPx - lampH
        tops += Offset(lx, ly + 2.dp.toPx())
        drawLine(
            postCol.copy(alpha = 0.82f),
            Offset(lx, groundPx),
            Offset(lx, ly),
            1.6.dp.toPx(),
            StrokeCap.Round,
        )
        val hr = HorizonSceneGeometry.lerpFloat(10f, 26f, layout.expandFraction).dp.toPx()
        drawCircle(
            Brush.radialGradient(
                listOf(glowCol.copy(alpha = if (isNight) 0.74f else 0.44f), Color.Transparent),
                Offset(lx, ly),
                hr,
            ),
            hr,
            Offset(lx, ly),
        )
        drawCircle(glowCol, 2.8.dp.toPx(), Offset(lx, ly))
    }
    // Swooping festoon string lights connecting lamp posts
    for (i in 0 until tops.lastIndex) {
        val p0 = tops[i]
        val p1 = tops[i + 1]
        val sag = HorizonSceneGeometry.lerpFloat(8f, 18f, layout.expandFraction).dp.toPx()
        val mid = Offset((p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f + sag)
        val wire =
            Path().apply {
                moveTo(p0.x, p0.y)
                quadraticTo(mid.x, mid.y, p1.x, p1.y)
            }
        drawPath(wire, postCol.copy(alpha = 0.44f), style = Stroke(0.9.dp.toPx()))
        for (b in 1..6) {
            val t = b / 7f
            val inv = 1f - t
            val bx = inv * inv * p0.x + 2f * inv * t * mid.x + t * t * p1.x
            val by = inv * inv * p0.y + 2f * inv * t * mid.y + t * t * p1.y
            drawCircle(
                glowCol.copy(alpha = if (isNight) 0.48f else 0.24f),
                3.6.dp.toPx(),
                Offset(bx, by),
            )
            drawCircle(Color(0xFFFFF4D2L), 1.4.dp.toPx(), Offset(bx, by))
        }
    }
}

fun DrawScope.drawPromenadeFriendCharacter(
    orb: HorizonPeerOrbLayout,
    layout: HorizonSceneLayout,
    ripplePhase: Float,
    footYPtOverride: Float? = null,
    characterHeightPtOverride: Float? = null,
    isFocused: Boolean = false,
) {
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val pose =
        HorizonArchitectureCatalog.computeWalkPose(
            orb.peerId,
            layout.expandFraction,
            ripplePhase,
            layout.reduceMotion,
        )
    val wash = layout.skyWash
    val cx = (orb.centerXPt + pose.xOffsetPt).dp.toPx()
    val baseFootYPt = (footYPtOverride ?: metrics.groundYPt) + if (isFocused) 2.5f else 0f
    val footY = (baseFootYPt + pose.bobYPt).dp.toPx()
    val focusScale = if (isFocused) 1.15f else 1f
    val h = ((characterHeightPtOverride ?: metrics.characterHeightPt) * focusScale).dp.toPx()
    val w = h * 0.62f
    val ink = Color(wash.structureInkArgb).copy(alpha = 0.78f)
    val isNight = isNightWash(wash)

    drawPromenadeFriendRipples(orb, wash, cx, footY, w, ripplePhase, ink)
    // Warm amber rim-light halo harmonizing Mirror character into Dawn / Golden Hour / Night sky
    val rimR = h * (if (isFocused) 0.78f else 0.60f)
    val rimCy = footY - h * 0.48f
    drawCircle(
        Brush.radialGradient(
            listOf(
                Color(wash.windowWarmGlowArgb)
                    .copy(alpha = if (isFocused) 0.58f else if (isNight) 0.40f else 0.18f),
                Color.Transparent,
            ),
            Offset(cx, rimCy),
            rimR,
        ),
        rimR,
        Offset(cx, rimCy),
    )
    if (isFocused) {
        drawOval(
            Color(0xFFFFF8ECL).copy(alpha = if (isNight) 0.74f else 0.82f),
            Offset(cx - w * 0.58f, footY - h * 0.08f),
            Size(w * 1.16f, h * 0.17f),
            style = Stroke(1.6.dp.toPx()),
        )
    }
    drawOval(
        Color(wash.structureInkArgb).copy(alpha = if (isNight) 0.42f else 0.24f),
        Offset(cx - w * 0.48f, footY - h * 0.05f),
        Size(w * 0.96f, h * 0.12f),
    )

    val ensemble = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(orb.avatarSlot)
    val quantizedMs =
        if (layout.reduceMotion) 0L else (((ripplePhase * 1100f).toLong() / 30L) * 30L)
    val viewAngle =
        if (pose.facingRight) MirrorViewAngle.THREE_QUARTER_RIGHT
        else MirrorViewAngle.THREE_QUARTER_LEFT
    val scene =
        MirrorLayerGraph.compileScene(
            identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = ensemble.speciesId,
                    parts = ensemble.parts,
                ),
            catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
            appearance = if (isNight) MirrorAppearance.DARK else MirrorAppearance.LIGHT,
            activeClips =
                listOf(
                    MirrorActiveClipInstance(clipId = "idle_alive"),
                    MirrorActiveClipInstance(clipId = "walking_stroll"),
                ),
            timeMs = quantizedMs,
            reduceMotion = layout.reduceMotion,
            framing = MirrorFraming.FULL_BODY,
            viewAngle = viewAngle,
        )
    if (scene.valid) {
        val vbW = scene.viewBoxWidth.toFloat().coerceAtLeast(1f)
        val vbH = scene.viewBoxHeight.toFloat().coerceAtLeast(1f)
        val visFrac = ((MirrorPolicy.FULL_BODY_GROUND_Y - 18.0) / vbH).toFloat()
        val sc = (h / visFrac) / vbH
        val groundOff = (MirrorPolicy.FULL_BODY_GROUND_Y * sc).toFloat()
        val flipH = scene.mirrorHorizontal
        withTransform({
            translate(left = cx - vbW * sc * 0.5f, top = footY - groundOff)
            scale(scaleX = sc, scaleY = sc, pivot = Offset.Zero)
            if (flipH) scale(scaleX = -1f, scaleY = 1f, pivot = Offset(vbW * 0.5f, vbH * 0.5f))
        }) {
            for (layer in scene.layers) {
                if (layer.slot == "bg_shape" || layer.slot == "shadow_ground") continue
                drawMirrorLayer(layer)
            }
        }
    } else {
        val arch = PromenadeFriendArchetype.fromSlot(orb.avatarSlot)
        scale(if (pose.facingRight) 1f else -1f, 1f, Offset(cx, footY)) {
            drawFriendBodyAndHead(arch, cx, footY, w, h, pose.stridePhase, ink, isNight)
        }
    }
    if (orb.showsChatterBubble) {
        val bc = Offset(cx + w * 0.44f, footY - h * 0.98f)
        val br = (h * 0.10f).coerceIn(3.5f, 7f)
        drawCircle(Color(0xFFFFFCF6L).copy(alpha = 0.95f), br, bc)
        drawCircle(ink.copy(alpha = 0.42f), br, bc, style = Stroke(0.9.dp.toPx()))
    }
}

private fun DrawScope.drawFriendBodyAndHead(
    arch: PromenadeFriendArchetype,
    cx: Float,
    footY: Float,
    w: Float,
    h: Float,
    stride: Float,
    ink: Color,
    isNight: Boolean,
) {
    val (fur, sweater, scarf) =
        when (arch) {
            PromenadeFriendArchetype.FOX ->
                Triple(Color(0xFFD9804DL), Color(0xFFF0DFC6L), Color(0xFFBC5A52L))
            PromenadeFriendArchetype.BEAR ->
                Triple(Color(0xFF9C7258L), Color(0xFFD98A7CL), Color(0xFF5D7A68L))
            PromenadeFriendArchetype.CAT ->
                Triple(Color(0xFFEAE2DCL), Color(0xFFE4C573L), Color(0xFF6B8494L))
            PromenadeFriendArchetype.OWL ->
                Triple(Color(0xFFAC8F7AL), Color(0xFF7E987FL), Color(0xFFE0B462L))
        }
    if (arch == PromenadeFriendArchetype.FOX || arch == PromenadeFriendArchetype.CAT) {
        val tail =
            Path().apply {
                moveTo(cx - w * 0.20f, footY - h * 0.28f)
                cubicTo(
                    cx - w * 0.62f,
                    footY - h * 0.24f,
                    cx - w * 0.68f,
                    footY - h * 0.52f,
                    cx - w * 0.44f,
                    footY - h * 0.56f,
                )
                cubicTo(
                    cx - w * 0.36f,
                    footY - h * 0.44f,
                    cx - w * 0.26f,
                    footY - h * 0.36f,
                    cx - w * 0.16f,
                    footY - h * 0.34f,
                )
                close()
            }
        drawPath(tail, fur)
    }
    // Pre-baked 4-phase perspective-reconciled low-sight-line stride frames (canonical
    // right-facing).
    val (backDx, backLift, frontDx, frontLift) =
        when {
            stride > 0.35f -> listOf(-0.19f, 0.015f, 0.21f, 0.0f)
            stride < -0.35f -> listOf(0.20f, 0.0f, -0.18f, 0.015f)
            stride >= 0f -> listOf(-0.07f, 0.03f, 0.05f, 0.0f)
            else -> listOf(0.06f, 0.0f, -0.06f, 0.03f)
        }
    val shoeW = (w * 0.20f).coerceAtLeast(3.2f)
    val shoeH = (h * 0.075f).coerceAtLeast(1.8f)
    val legStroke = (w * 0.13f).coerceAtLeast(1.8f)
    val backFx = cx + w * backDx
    val backFy = footY - h * backLift
    drawLine(
        ink.copy(alpha = 0.62f),
        Offset(cx - w * 0.06f, footY - h * 0.22f),
        Offset(backFx, backFy - shoeH * 0.4f),
        legStroke,
        StrokeCap.Round,
    )
    drawOval(
        ink.copy(alpha = 0.62f),
        Offset(backFx - shoeW * 0.28f, backFy - shoeH),
        Size(shoeW, shoeH),
    )
    val frontFx = cx + w * frontDx
    val frontFy = footY - h * frontLift
    drawLine(
        ink,
        Offset(cx + w * 0.06f, footY - h * 0.22f),
        Offset(frontFx, frontFy - shoeH * 0.4f),
        legStroke,
        StrokeCap.Round,
    )
    drawOval(ink, Offset(frontFx - shoeW * 0.28f, frontFy - shoeH), Size(shoeW, shoeH))
    drawRoundRect(
        sweater,
        Offset(cx - w * 0.29f, footY - h * 0.56f),
        Size(w * 0.58f, h * 0.38f),
        CornerRadius(w * 0.26f),
    )
    drawRoundRect(
        scarf,
        Offset(cx - w * 0.31f, footY - h * 0.58f),
        Size(w * 0.62f, h * 0.095f),
        CornerRadius(w * 0.10f),
    )
    drawFriendHeadAndLantern(arch, cx, footY, w, h, fur, ink, isNight)
}

private fun DrawScope.drawFriendHeadAndLantern(
    arch: PromenadeFriendArchetype,
    cx: Float,
    footY: Float,
    w: Float,
    h: Float,
    fur: Color,
    ink: Color,
    isNight: Boolean,
) {
    val hy = footY - h * 0.73f
    val hr = w * 0.36f
    if (arch == PromenadeFriendArchetype.BEAR) {
        drawCircle(fur, hr * 0.38f, Offset(cx - hr * 0.68f, hy - hr * 0.72f))
        drawCircle(fur, hr * 0.38f, Offset(cx + hr * 0.68f, hy - hr * 0.72f))
    } else {
        val ears =
            Path().apply {
                moveTo(cx - hr * 0.78f, hy - hr * 0.28f)
                lineTo(cx - hr * 0.62f, hy - hr * 1.26f)
                lineTo(cx - hr * 0.12f, hy - hr * 0.72f)
                close()
                moveTo(cx + hr * 0.12f, hy - hr * 0.72f)
                lineTo(cx + hr * 0.62f, hy - hr * 1.26f)
                lineTo(cx + hr * 0.78f, hy - hr * 0.28f)
                close()
            }
        drawPath(ears, fur)
    }
    drawOval(fur, Offset(cx - hr, hy - hr * 0.88f), Size(hr * 2f, hr * 1.76f))
    drawOval(
        Color(0xFFFFF6EBL),
        Offset(cx - hr * 0.38f, hy - hr * 0.04f),
        Size(hr * 1.02f, hr * 0.65f),
    )
    drawCircle(ink, (h * 0.025f).coerceAtLeast(1.1f), Offset(cx + hr * 0.30f, hy - hr * 0.12f))
    drawCircle(ink, (h * 0.025f).coerceAtLeast(1.1f), Offset(cx - hr * 0.08f, hy - hr * 0.12f))
    if (isNight) {
        val lx = cx + w * 0.38f
        val ly = footY - h * 0.36f
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFFFE59EL).copy(alpha = 0.72f), Color.Transparent),
                Offset(lx, ly),
                h * 0.20f,
            ),
            h * 0.20f,
            Offset(lx, ly),
        )
        drawCircle(Color(0xFFFFF2C8L), (w * 0.09f).coerceAtLeast(2f), Offset(lx, ly))
    }
}

private fun DrawScope.drawPromenadeFriendRipples(
    orb: HorizonPeerOrbLayout,
    wash: HorizonSkyWash,
    cx: Float,
    footY: Float,
    w: Float,
    phase: Float,
    ink: Color,
) {
    for (ring in 0 until orb.audioRippleRings) {
        val lp = (phase + ring * 0.45f) % 1f
        val rx = w * (0.65f + 0.90f * lp)
        val ry = rx * 0.30f
        val a = (1f - lp) * (if (wash.isSanctuaryDesaturated) 0.20f else 0.42f)
        drawOval(
            Color(wash.lampHaloArgb).copy(alpha = a * 0.4f),
            Offset(cx - rx, footY - ry),
            Size(rx * 2f, ry * 2f),
        )
        drawOval(
            ink.copy(alpha = a * 0.55f),
            Offset(cx - rx, footY - ry),
            Size(rx * 2f, ry * 2f),
            style = Stroke(1.1.dp.toPx()),
        )
    }
}

internal fun isNightWash(wash: HorizonSkyWash): Boolean =
    Color(wash.zenithArgb).let { 0.299f * it.red + 0.587f * it.green + 0.114f * it.blue < 0.35f }
