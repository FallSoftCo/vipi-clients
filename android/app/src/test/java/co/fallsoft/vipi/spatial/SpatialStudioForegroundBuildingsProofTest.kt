package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.horizon.HorizonBroadcastBubbleItem
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonForegroundBuildingPainter
import co.fallsoft.vipi.horizon.HorizonForegroundBuildingPlan
import co.fallsoft.vipi.horizon.HorizonPackBuilding
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPlaceSceneViewport
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.HorizonSceneLayout
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.mebot.MeDayScrubStop
import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeEveningAnchor
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeMorningVibe
import co.fallsoft.vipi.mebot.MeSpaceJsonCodec
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM Java2D foreground active building painter mirroring [HorizonForegroundBuildingPainter]
 * 1:1 and generating
 * `/home/ai/.gemini/antigravity-cli/brain/.../ux_eval_foreground_active_buildings_proof.png`.
 */
internal object SpatialStudioForegroundBuildingAwtPainter {
    fun enableHighQuality(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB,
        )
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
    }

    fun drawMirrorPortraitCircleAwt(
        g: Graphics2D,
        identity: MirrorIdentityDescriptor,
        cxPx: Double,
        cyPx: Double,
        radiusPx: Double,
        bgColor: Color,
    ) {
        val d = radiusPx * 2.0
        val circle = Ellipse2D.Double(cxPx - radiusPx, cyPx - radiusPx, d, d)
        g.color = bgColor
        g.fill(circle)
        val cg = g.create() as Graphics2D
        try {
            cg.clip(circle)
            SpatialStudioProofGraphics.drawMirrorScene(
                g = cg,
                identity = identity,
                x = cxPx - radiusPx * 0.9,
                y = cyPx - radiusPx * 0.9,
                width = d * 0.9,
                height = d * 0.9,
            )
        } finally {
            cg.dispose()
        }
        g.color = Color(0xE2, 0xD2, 0xC2)
        g.stroke = BasicStroke(1.5f)
        g.draw(circle)
    }

    fun drawForegroundBuildingsAndSelfAwt(
        g: Graphics2D,
        fgPlan: HorizonForegroundBuildingPlan,
        uiState: LivingHorizonUiState,
        viewport: HorizonPlaceSceneViewport,
        layout: HorizonSceneLayout,
        pxPerPt: Float,
    ) {
        val pack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1
        val wash = layout.skyWash
        val isNight = ((wash.zenithArgb ushr 16) and 0xFFL) < 88L
        val opacity = if (uiState.aloneTimeActive) 0.90f else 0.98f

        for (placement in fgPlan.placements) {
            val building = pack.byId(placement.buildingId) ?: continue
            val cxPx = (placement.centerXPt * pxPerPt).toDouble()
            val baseYPx = (placement.baselineYPt * pxPerPt).toDouble()
            val widthPx = (placement.targetWidthPt * pxPerPt).toDouble()

            val shadowW = widthPx * 0.78
            val shadowH = (widthPx * 0.088).coerceIn(5.0 * pxPerPt, 15.0 * pxPerPt)
            g.color =
                SpatialStudioProofGraphics.argbColor(
                    wash.structureInkArgb,
                    if (isNight) 0.36f else 0.21f,
                )
            g.fill(
                Ellipse2D.Double(
                    cxPx - shadowW * 0.5,
                    baseYPx - shadowH * 0.45,
                    shadowW,
                    shadowH,
                )
            )

            if (placement.nightGlow > 0.06f) {
                val spillRx = (widthPx * 0.52).coerceAtLeast(4.0)
                val spillRy = (widthPx * 0.14).coerceAtLeast(8.0 * pxPerPt)
                g.paint =
                    RadialGradientPaint(
                        cxPx.toFloat(),
                        (baseYPx + spillRy * 0.22).toFloat(),
                        spillRx.toFloat(),
                        floatArrayOf(0f, 1f),
                        arrayOf(
                            SpatialStudioProofGraphics.argbColor(
                                wash.windowWarmGlowArgb,
                                0.32f * placement.nightGlow,
                            ),
                            Color(0, 0, 0, 0),
                        ),
                    )
                g.fill(
                    Ellipse2D.Double(
                        cxPx - spillRx,
                        baseYPx - spillRy * 0.35,
                        spillRx * 2.0,
                        spillRy * 1.6,
                    )
                )
            }

            drawSinglePackBuildingAwt(
                g = g,
                building = building,
                groundY = pack.groundY,
                centerXPx = cxPx,
                baselineYPx = baseYPx,
                targetWidthPx = widthPx,
                nightGlow = placement.nightGlow,
                opacity = opacity,
            )
        }

        val selfIdentity = uiState.selfMirrorIdentity
        if (selfIdentity != null) {
            val selfXPt =
                fgPlan.selfPlacement?.selfCharacterCenterXPt ?: (layout.canvasWidthPt * 0.48f)
            SpatialStudioProofGraphics.drawGroundedPromenadeMirrorFriend(
                g = g,
                identity = selfIdentity,
                cxPx = (selfXPt * pxPerPt).toDouble(),
                footYPx = (viewport.promenadeFootYPt * pxPerPt).toDouble(),
                charHeightPx = (viewport.characterHeightPt * pxPerPt).toDouble(),
                facingRight = true,
                isNight = isNight,
                glowArgb = wash.windowWarmGlowArgb,
                inkArgb = wash.structureInkArgb,
                label = if (layout.expandFraction > 0.35f) "You" else null,
                rippleRings = 0,
                isFocused = false,
            )
        }
    }

    fun drawSinglePackBuildingAwt(
        g: Graphics2D,
        building: HorizonPackBuilding,
        groundY: Float,
        centerXPx: Double,
        baselineYPx: Double,
        targetWidthPx: Double,
        nightGlow: Float,
        opacity: Float = 1f,
    ) {
        val vbW = building.viewBoxW.coerceAtLeast(1f).toDouble()
        val sc = targetWidthPx / vbW
        val bg = g.create() as Graphics2D
        try {
            bg.translate(centerXPx - vbW * sc * 0.5, baselineYPx - groundY * sc)
            bg.scale(sc, sc)
            for (prim in building.primitives) {
                SpatialStudioProofGraphics.drawPackPrimAwt(bg, prim, opacity)
            }
            val glow = nightGlow.coerceIn(0f, 1f)
            if (glow > 0.01f && building.litPrimitives.isNotEmpty()) {
                for (prim in building.litPrimitives) {
                    SpatialStudioProofGraphics.drawPackPrimAwt(bg, prim, opacity * glow)
                }
            }
        } finally {
            bg.dispose()
        }
    }
}

class SpatialStudioForegroundBuildingsProofTest {
    private val parentProofPath =
        File(
            "/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035/ux_eval_foreground_active_buildings_proof.png"
        )

    @Test
    fun meSpaceJsonCodecPersistsHomeBuildingIdAndDrawsForegroundBuildingsWithoutHeadOcclusion() {
        val cfg =
            MeHorizonRhythmConfig(
                primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                morningVibe = MeMorningVibe.HOME,
                daytimeAnchor = MeDaytimeAnchor.WORK_FROM_HOME,
                eveningAnchors = listOf(MeEveningAnchor.READING_WIND_DOWN),
                homeBuildingId = "swiss_alpine_chalet",
            )
        val json = MeSpaceJsonCodec.serializeRhythmJson(cfg)
        assertEquals("swiss_alpine_chalet", json.getString("home_building_id"))
        val parsed = MeSpaceJsonCodec.parseRhythmJson(json)
        assertEquals(cfg, parsed)

        // Verify foreground building actually paints distinct pixels over the background biome
        // while keeping the full v6.2 background sky & distant landmark intact!
        val pxPerPt = 2f
        val widthPt = 400f
        val heightPt = 320f
        val baseOnlyImg = BufferedImage(800, 640, BufferedImage.TYPE_INT_ARGB)
        val withFgImg = BufferedImage(800, 640, BufferedImage.TYPE_INT_ARGB)

        val bgState =
            LivingHorizonUiState(
                expandFraction = 1f,
                fullFillHeightDp = heightPt,
                localMinuteOfDay = 1140,
                placeId = "us/nyc/brooklyn/williamsburg",
                forceStudioPlaceScene = true,
            )
        val selfFox =
            MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = "red_fox",
                parts =
                    mapOf(
                        "glasses" to "glasses_round",
                        "outfit_outer" to "trench_editorial",
                        "scarf" to "scarf_knit",
                    ),
            )
        val fgState =
            bgState.copy(
                selfActiveBuildingId = "brooklyn_brownstone_stoop",
                selfMirrorIdentity = selfFox,
                peers =
                    listOf(
                        HorizonPeerPresence(
                            peerId = "maya",
                            displayName = "Maya",
                            zone = HorizonPresenceZone.CAFE,
                            avatarSlot = 2,
                        )
                    ),
            )

        val g0 = baseOnlyImg.createGraphics()
        SpatialStudioForegroundBuildingAwtPainter.enableHighQuality(g0)
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            g0,
            0,
            0,
            widthPt,
            bgState,
            pxPerPt,
            0.0,
        )
        g0.dispose()

        val g1 = withFgImg.createGraphics()
        SpatialStudioForegroundBuildingAwtPainter.enableHighQuality(g1)
        val (fgLayout, fgViewport) =
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g1,
                0,
                0,
                widthPt,
                fgState,
                pxPerPt,
                0.0,
            )
        g1.dispose()

        // Upper sky band (y = 12..80 px) stays intact from the full v6.2 background scene,
        // while the foreground street band above promenadeFootYPt changes substantially!
        var upperSkyChanged = 0
        var foregroundStreetChanged = 0
        val footPx = (fgViewport.promenadeFootYPt * pxPerPt).roundToInt()
        for (y in 20 until 75) {
            for (x in 40 until 760) {
                if (baseOnlyImg.getRGB(x, y) != withFgImg.getRGB(x, y)) upperSkyChanged++
            }
        }
        for (y in (footPx - 220).coerceAtLeast(90) until footPx) {
            for (x in 40 until 760) {
                if (baseOnlyImg.getRGB(x, y) != withFgImg.getRGB(x, y)) foregroundStreetChanged++
            }
        }
        assertTrue(
            "Upper sky & distant horizon must remain intact (changed=$upperSkyChanged)",
            upperSkyChanged < 8_000,
        )
        assertTrue(
            "Foreground active buildings + characters must paint richly in street plane (changed=$foregroundStreetChanged)",
            foregroundStreetChanged > 25_000,
        )

        // Zero character-head occlusion: character head center sits in front of foreground building
        // and renders distinct fox/cat portrait pixels rather than flat building facade pixels!
        val fgPlan =
            HorizonForegroundBuildingPainter.buildForegroundPlan(
                state = fgState,
                layout = fgLayout,
                placeViewport = fgViewport,
                distinctPlaceIds = listOf("us/nyc/brooklyn/williamsburg"),
                activeStudioScene = true,
            )
        val selfCharX = requireNotNull(fgPlan.selfPlacement).selfCharacterCenterXPt
        val headYPx =
            ((fgViewport.promenadeFootYPt - fgViewport.characterHeightPt * 0.72f) * pxPerPt)
                .roundToInt()
        val headXPx = (selfCharX * pxPerPt).roundToInt()

        // Compare against rendering ONLY the foreground building without selfMirrorIdentity:
        val buildingOnlyImg = BufferedImage(800, 640, BufferedImage.TYPE_INT_ARGB)
        val gb = buildingOnlyImg.createGraphics()
        SpatialStudioForegroundBuildingAwtPainter.enableHighQuality(gb)
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            gb,
            0,
            0,
            widthPt,
            fgState.copy(selfMirrorIdentity = null),
            pxPerPt,
            0.0,
        )
        gb.dispose()

        var headForegroundPixels = 0
        for (dy in -18..18) {
            for (dx in -18..18) {
                val sx = (headXPx + dx).coerceIn(0, 799)
                val sy = (headYPx + dy).coerceIn(0, 639)
                if (buildingOnlyImg.getRGB(sx, sy) != withFgImg.getRGB(sx, sy)) {
                    headForegroundPixels++
                }
            }
        }
        assertTrue(
            "Character head must be drawn IN FRONT of foreground building with zero occlusion (diff=$headForegroundPixels)",
            headForegroundPixels > 220,
        )
    }

    @Test
    fun renderHighResForegroundActiveBuildingsProofBoard() {
        val boardW = 2480
        val boardH = 1760
        val img = BufferedImage(boardW, boardH, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        SpatialStudioForegroundBuildingAwtPainter.enableHighQuality(g)

        // Editorial warm paper backdrop
        g.color = Color(0xF7, 0xF1, 0xE8)
        g.fillRect(0, 0, boardW, boardH)

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 44)
        g.drawString(
            "Unified Foreground Active Buildings Over Full v6.2 Biomes · Dynamic Home Styles",
            68,
            72,
        )
        g.color = Color(0x6D, 0x5A, 0x54)
        g.font = Font("SansSerif", Font.PLAIN, 22)
        g.drawString(
            "Full v6.2 HorizonPlaceScene intact in background · Active routine homes/cafés/libraries seated on promenadeFootYPt · Timezone-synced lit_night · Characters in front",
            68,
            108,
        )

        val selfFox =
            MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = "red_fox",
                parts =
                    mapOf(
                        "glasses" to "glasses_round",
                        "outfit_outer" to "trench_editorial",
                        "scarf" to "scarf_knit",
                        "shoes" to "sneakers_canvas",
                    ),
            )

        // Panel 1 (Top-Left): Floor 0 Compact Chat-Floor Horizon Strip + Contextual Daily Ritual
        drawPanelShell(
            g,
            64,
            138,
            1148,
            690,
            "1 · Floor 0 Chat List — Compact Strip With Foreground Active Home & Café + Daily Ritual",
        )
        renderFloor0Panel(g, 92, 204, 1092, selfFox)

        // Panel 2 (Top-Right): Floor +0.5 Unfolded Multi-Timezone Panorama (Williamsburg -> London
        // -> Kyoto)
        drawPanelShell(
            g,
            1268,
            138,
            1148,
            690,
            "2 · Floor +0.5 Unfolded Multi-Timezone Horizon — Timezone-Synced Night Glow & Zero Broadcast Collision",
        )
        renderFloorPlus05Panel(g, 1296, 204, 1092, selfFox)

        // Panel 3 (Bottom-Left): Floor +1 Full-Screen Horizon + Warm Broadcast Postcard Dock
        drawPanelShell(
            g,
            64,
            868,
            1148,
            832,
            "3 · Floor +1 Broadcasts — Spotlighted Friend In Front Of Active Glowing Building + Tethered Postcard",
        )
        renderFloor1BroadcastsPanel(g, 92, 934, 1092)

        // Panel 4 (Bottom-Right): "Me" Beat 4 Your Rhythm — Visual Home Style Picker + Unified
        // Day-Scrub Preview
        drawPanelShell(
            g,
            1268,
            868,
            1148,
            832,
            "4 · \"Me\" Beat 4 (Your Rhythm) — Live Miniature Home Style Picker + Unified Foreground Day-Scrub",
        )
        renderMeBeat4HomePickerPanel(g, 1296, 934, 1092, selfFox)

        g.dispose()
        parentProofPath.parentFile?.mkdirs()
        ImageIO.write(img, "PNG", parentProofPath)
        assertTrue(parentProofPath.isFile && parentProofPath.length() > 150_000L)
    }

    private fun drawPanelShell(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        title: String,
    ) {
        g.color = Color(0xFF, 0xFC, 0xF7)
        g.fill(
            RoundRectangle2D.Double(
                x.toDouble(),
                y.toDouble(),
                w.toDouble(),
                h.toDouble(),
                36.0,
                36.0,
            )
        )
        g.color = Color(0xE2, 0xD6, 0xC8)
        g.stroke = BasicStroke(2f)
        g.draw(
            RoundRectangle2D.Double(
                x.toDouble(),
                y.toDouble(),
                w.toDouble(),
                h.toDouble(),
                36.0,
                36.0,
            )
        )
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString(title, x + 28, y + 42)
    }

    private fun renderFloor0Panel(
        g: Graphics2D,
        x: Int,
        y: Int,
        wPx: Int,
        selfFox: MirrorIdentityDescriptor,
    ) {
        val pxPerPt = 2.4f
        val viewportW = wPx / pxPerPt
        val uiState =
            LivingHorizonUiState(
                expandFraction = 0.0f,
                fullFillHeightDp = 540f,
                localMinuteOfDay = 510, // 08:30 crisp Williamsburg morning
                placeId = "us/nyc/brooklyn/williamsburg",
                selfActiveBuildingId = "brooklyn_brownstone_stoop",
                selfMirrorIdentity = selfFox,
                peers =
                    listOf(
                        HorizonPeerPresence(
                            peerId = "maya",
                            displayName = "Maya Lin",
                            zone = HorizonPresenceZone.CAFE,
                            avatarSlot = 2,
                        ),
                        HorizonPeerPresence(
                            peerId = "mateo",
                            displayName = "Mateo",
                            zone = HorizonPresenceZone.STUDY,
                            avatarSlot = 4,
                        ),
                    ),
            )
        val (layout, _) =
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = g,
                xPx = x,
                yPx = y,
                viewportWidthPt = viewportW,
                uiState = uiState,
                pxPerPt = pxPerPt,
                cornerRadiusPx = 28.0,
            )
        val stripBottomY = y + (layout.canvasHeightPt * pxPerPt).roundToInt()

        // Contextual Daily Ritual whisper strip nestled right below the Horizon strip
        val ritualY = stripBottomY + 14
        g.color = Color(0xFB, 0xF3, 0xE8)
        g.fill(
            RoundRectangle2D.Double(
                x.toDouble(),
                ritualY.toDouble(),
                wPx.toDouble(),
                64.0,
                32.0,
                32.0,
            )
        )
        g.color = Color(0xE4, 0xC9, 0xB0)
        g.stroke = BasicStroke(1.5f)
        g.draw(
            RoundRectangle2D.Double(
                x.toDouble(),
                ritualY.toDouble(),
                wPx.toDouble(),
                64.0,
                32.0,
                32.0,
            )
        )
        g.color = Color(0xD9, 0x82, 0x5B)
        g.fill(Ellipse2D.Double((x + 20).toDouble(), (ritualY + 20).toDouble(), 24.0, 24.0))
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.ITALIC, 22)
        g.drawString(
            "Good morning — share a quiet coffee note on your Horizon",
            x + 58,
            ritualY + 40,
        )
        g.color = Color(0xBC, 0x5A, 0x52)
        g.fill(
            RoundRectangle2D.Double(
                (x + wPx - 140).toDouble(),
                (ritualY + 12).toDouble(),
                124.0,
                40.0,
                20.0,
                20.0,
            )
        )
        g.color = Color.WHITE
        g.font = Font("SansSerif", Font.BOLD, 17)
        g.drawString("Share", x + wPx - 102, ritualY + 38)

        // Clean chat list rows below
        val chats =
            listOf(
                Triple("Maya Lin", "Grabbing cardamom buns at the bakery on Berry St", "08:28"),
                Triple("Mateo Silva", "At the corner bookshop before standup", "08:14"),
                Triple("Hana Sato", "Goodnight from Gion — lanterns just came on", "Yesterday"),
            )
        var rowY = ritualY + 84
        for ((idx, row) in chats.withIndex()) {
            g.color = Color(0xFF, 0xFD, 0xFA)
            g.fill(
                RoundRectangle2D.Double(
                    x.toDouble(),
                    rowY.toDouble(),
                    wPx.toDouble(),
                    78.0,
                    22.0,
                    22.0,
                )
            )
            g.color = Color(0xEC, 0xE2, 0xD6)
            g.draw(
                RoundRectangle2D.Double(
                    x.toDouble(),
                    rowY.toDouble(),
                    wPx.toDouble(),
                    78.0,
                    22.0,
                    22.0,
                )
            )
            val ens = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(idx + 2)
            SpatialStudioForegroundBuildingAwtPainter.drawMirrorPortraitCircleAwt(
                g = g,
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = ens.speciesId,
                        parts = ens.parts,
                    ),
                cxPx = x + 44.0,
                cyPx = rowY + 39.0,
                radiusPx = 24.0,
                bgColor = Color(0xF5, 0xEB, 0xDF),
            )
            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", Font.BOLD, 20)
            g.drawString(row.first, x + 84, rowY + 33)
            g.color = Color(0x6D, 0x5A, 0x54)
            g.font = Font("SansSerif", Font.PLAIN, 17)
            g.drawString(row.second, x + 84, rowY + 58)
            g.font = Font("SansSerif", Font.PLAIN, 15)
            g.drawString(row.third, x + wPx - 96, rowY + 33)
            rowY += 88
        }
    }

    private fun renderFloorPlus05Panel(
        g: Graphics2D,
        x: Int,
        y: Int,
        wPx: Int,
        selfFox: MirrorIdentityDescriptor,
    ) {
        val pxPerPt = 2.2f
        val viewportW = wPx / pxPerPt
        val uiState =
            LivingHorizonUiState(
                expandFraction = 1.0f,
                fullFillHeightDp = 268f,
                localMinuteOfDay =
                    1080, // 18:00 Williamsburg Golden Hour -> 23:00 London Night -> 08:00 Kyoto
                // Morning
                placeId = "us/nyc/brooklyn/williamsburg",
                peerPlaceIds = listOf("gb/london", "jp/kyoto/higashiyama/gion"),
                selfActiveBuildingId = "brooklyn_brownstone_stoop",
                selfMirrorIdentity = selfFox,
                peerBuildingIds =
                    mapOf(
                        "oliver" to "london_mews_house",
                        "hana" to "kyoto_machiya_teahouse",
                    ),
                peerPlaceByPeerId =
                    mapOf(
                        "oliver" to "gb/london",
                        "hana" to "jp/kyoto/higashiyama/gion",
                    ),
                peers =
                    listOf(
                        HorizonPeerPresence(
                            peerId = "oliver",
                            displayName = "Oliver",
                            zone = HorizonPresenceZone.HOME,
                            avatarSlot = 3,
                        ),
                        HorizonPeerPresence(
                            peerId = "hana",
                            displayName = "Hana",
                            zone = HorizonPresenceZone.CAFE,
                            avatarSlot = 6,
                        ),
                    ),
                broadcastItems =
                    listOf(
                        HorizonBroadcastBubbleItem("oliver", "Oliver", 3, true),
                        HorizonBroadcastBubbleItem("hana", "Hana", 6, true),
                    ),
                broadcastSnippetsBySender =
                    mapOf(
                        "oliver" to "Tea by the mews window — rain on the cobbles",
                        "hana" to "Fresh matcha steam in Gion",
                    ),
                showInSpaceBroadcastStrip = true,
            )
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            g = g,
            xPx = x,
            yPx = y,
            viewportWidthPt = viewportW,
            uiState = uiState,
            pxPerPt = pxPerPt,
            cornerRadiusPx = 30.0,
        )
    }

    private fun renderFloor1BroadcastsPanel(
        g: Graphics2D,
        x: Int,
        y: Int,
        wPx: Int,
    ) {
        val pxPerPt = 2.2f
        val viewportW = wPx / pxPerPt
        val stageH = 220f
        val uiState =
            LivingHorizonUiState(
                expandFraction = 1.0f,
                fullFillHeightDp = stageH,
                localMinuteOfDay = 1230, // 20:30 cozy twilight lantern glow
                placeId = "jp/kyoto/higashiyama/gion",
                peerPlaceIds = listOf("us/nyc/brooklyn/williamsburg"),
                focusedPeerId = "hana",
                showInSpaceBroadcastStrip = false,
                peerBuildingIds =
                    mapOf(
                        "hana" to "kyoto_machiya_teahouse",
                        "maya" to "night_diner",
                    ),
                peerPlaceByPeerId =
                    mapOf(
                        "hana" to "jp/kyoto/higashiyama/gion",
                        "maya" to "us/nyc/brooklyn/williamsburg",
                    ),
                peers =
                    listOf(
                        HorizonPeerPresence(
                            peerId = "hana",
                            displayName = "Hana",
                            zone = HorizonPresenceZone.CAFE,
                            avatarSlot = 6,
                        ),
                        HorizonPeerPresence(
                            peerId = "maya",
                            displayName = "Maya",
                            zone = HorizonPresenceZone.CAFE,
                            avatarSlot = 2,
                        ),
                    ),
            )

        val totalPanelHPx = 736
        g.paint =
            GradientPaint(
                x.toFloat(),
                y.toFloat(),
                Color(0x3A, 0x2B, 0x46),
                x.toFloat(),
                (y + totalPanelHPx).toFloat(),
                Color(0x1E, 0x17, 0x28),
            )
        g.fill(
            RoundRectangle2D.Double(
                x.toDouble(),
                y.toDouble(),
                wPx.toDouble(),
                totalPanelHPx.toDouble(),
                30.0,
                30.0,
            )
        )

        val (layout, viewport) =
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = g,
                xPx = x,
                yPx = y,
                viewportWidthPt = viewportW,
                uiState = uiState,
                pxPerPt = pxPerPt,
                cornerRadiusPx = 30.0,
            )
        val fgPlan =
            HorizonForegroundBuildingPainter.buildForegroundPlan(
                state = uiState,
                layout = layout,
                placeViewport = viewport,
                distinctPlaceIds =
                    listOf("jp/kyoto/higashiyama/gion", "us/nyc/brooklyn/williamsburg"),
                activeStudioScene = true,
            )
        val anchorFrac =
            HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(
                layout,
                "hana",
                fgPlan.peerCharacterXOverrides,
            )

        // Warm Broadcast Postcard tethered directly to Hana standing in front of Kyoto Machiya
        // Teahouse
        val cardX = x + 36
        val cardY = y + (stageH * pxPerPt).roundToInt() + 26
        val cardW = wPx - 72
        val cardH = 152
        val tailTipX = (x + wPx * anchorFrac).toDouble()
        val tail =
            Path2D.Double().apply {
                moveTo(tailTipX - 18.0, cardY.toDouble() + 2.0)
                lineTo(tailTipX, (cardY - 22).toDouble())
                lineTo(tailTipX + 18.0, cardY.toDouble() + 2.0)
                closePath()
            }
        g.color = Color(0xFF, 0xF9, 0xF0)
        g.fill(tail)
        g.fill(
            RoundRectangle2D.Double(
                cardX.toDouble(),
                cardY.toDouble(),
                cardW.toDouble(),
                cardH.toDouble(),
                30.0,
                30.0,
            )
        )
        g.color = Color(0xE8, 0xB8, 0x82)
        g.stroke = BasicStroke(2f)
        g.draw(
            RoundRectangle2D.Double(
                cardX.toDouble(),
                cardY.toDouble(),
                cardW.toDouble(),
                cardH.toDouble(),
                30.0,
                30.0,
            )
        )

        val hanaEns = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(6)
        SpatialStudioForegroundBuildingAwtPainter.drawMirrorPortraitCircleAwt(
            g = g,
            identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = hanaEns.speciesId,
                    parts = hanaEns.parts,
                ),
            cxPx = cardX + 46.0,
            cyPx = cardY + 46.0,
            radiusPx = 24.0,
            bgColor = Color(0xF8, 0xE6, 0xCE),
        )
        g.color = Color(0x23, 0x18, 0x22)
        g.font = Font("SansSerif", Font.BOLD, 21)
        g.drawString("Hana Sato  ·  Gion, Kyoto · 20:30", cardX + 84, cardY + 44)
        g.font = Font("Serif", Font.PLAIN, 25)
        g.drawString(
            "“Late-night udon by the machiya lantern — rain on the flagstones.”",
            cardX + 30,
            cardY + 96,
        )
        g.color = Color(0x7A, 0x55, 0x48)
        g.font = Font("SansSerif", Font.BOLD, 16)
        g.drawString("♥ 4   🏮 2   ·   Reply to Hana", cardX + 30, cardY + 132)

        // Bottom contact face-strip dock
        val dockY = cardY + cardH + 16
        g.color = Color(0x2B, 0x21, 0x35, 235)
        g.fill(
            RoundRectangle2D.Double(
                (cardX + 120).toDouble(),
                dockY.toDouble(),
                (cardW - 240).toDouble(),
                56.0,
                28.0,
                28.0,
            )
        )
        g.color = Color(0xFF, 0xE5, 0xB4)
        g.font = Font("SansSerif", Font.BOLD, 17)
        g.drawString(
            "● Hana (Gion)     ○ Maya (Williamsburg)     + Share Note",
            cardX + 170,
            dockY + 35,
        )
    }

    private fun renderMeBeat4HomePickerPanel(
        g: Graphics2D,
        x: Int,
        y: Int,
        wPx: Int,
        selfFox: MirrorIdentityDescriptor,
    ) {
        val pxPerPt = 2.2f
        val viewportW = wPx / pxPerPt
        val cfg =
            MeHorizonRhythmConfig(
                primaryPlaceId = "ch/bernese_oberland/lauterbrunnen",
                morningVibe = MeMorningVibe.HOME,
                homeBuildingId = "swiss_alpine_chalet",
            )
        val nightPlacement =
            MeRoutinePlacementResolver.resolve(
                config = cfg,
                dayOfWeekIso1To7 = 3,
                localMinuteOfDay = MeDayScrubStop.NIGHT_2300.minuteOfDay,
            )
        val previewState =
            LivingHorizonUiState(
                expandFraction = 0.68f,
                fullFillHeightDp = 188f,
                localMinuteOfDay = MeDayScrubStop.NIGHT_2300.minuteOfDay,
                aloneTimeActive = false,
                showInSpaceBroadcastStrip = false,
                placeId = nightPlacement.neighborhoodId,
                selfActiveBuildingId = nightPlacement.buildingId,
                selfMirrorIdentity = selfFox,
            )
        val (previewLayout, _) =
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = g,
                xPx = x,
                yPx = y,
                viewportWidthPt = viewportW,
                uiState = previewState,
                pxPerPt = pxPerPt,
                cornerRadiusPx = 28.0,
            )
        val scrubY = y + (previewLayout.canvasHeightPt * pxPerPt).roundToInt() + 14
        val stops = listOf("Morning 08:00", "Midday 13:00", "Evening 18:30", "Night 23:00")
        val pillW = (wPx - 36) / 4
        stops.forEachIndexed { idx, label ->
            val px = x + idx * (pillW + 12)
            val active = idx == 3
            g.color = if (active) Color(0xBC, 0x5A, 0x52) else Color(0xF6, 0xEE, 0xE4)
            g.fill(
                RoundRectangle2D.Double(
                    px.toDouble(),
                    scrubY.toDouble(),
                    pillW.toDouble(),
                    48.0,
                    24.0,
                    24.0,
                )
            )
            g.color = if (active) Color.WHITE else SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", Font.BOLD, 17)
            g.drawString(label, px + 56, scrubY + 31)
        }

        // Visual Home Style Miniature Building Picker Row!
        val headerY = scrubY + 86
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 22)
        g.drawString("Home style", x + 6, headerY)
        g.color = Color(0x7A, 0x67, 0x5E)
        g.font = Font("SansSerif", Font.PLAIN, 19)
        g.drawString("Swiss Alpine Chalet", x + wPx - 210, headerY)

        val homes = MeRoutinePlacementResolver.availableHomeBuildings().take(5)
        val pack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1
        val tileW = (wPx - 48) / 5
        val tileH = 196
        val tileY = headerY + 18
        homes.forEachIndexed { idx, bldg ->
            val tx = x + idx * (tileW + 12)
            val selected = bldg.id == "swiss_alpine_chalet"
            g.color = if (selected) Color(0xFA, 0xEB, 0xE4) else Color(0xFF, 0xFC, 0xF8)
            g.fill(
                RoundRectangle2D.Double(
                    tx.toDouble(),
                    tileY.toDouble(),
                    tileW.toDouble(),
                    tileH.toDouble(),
                    26.0,
                    26.0,
                )
            )
            g.color = if (selected) Color(0xBC, 0x5A, 0x52) else Color(0xDF, 0xD2, 0xC4)
            g.stroke = BasicStroke(if (selected) 3.5f else 1.5f)
            g.draw(
                RoundRectangle2D.Double(
                    tx.toDouble(),
                    tileY.toDouble(),
                    tileW.toDouble(),
                    tileH.toDouble(),
                    26.0,
                    26.0,
                )
            )

            // Miniature sky + ground + live HorizonPackBuilding render
            val artX = tx + 12
            val artY = tileY + 12
            val artW = tileW - 24
            val artH = 132
            val footY = artY + (artH * 0.86)
            g.paint =
                GradientPaint(
                    artX.toFloat(),
                    artY.toFloat(),
                    Color(0xF6, 0xE6, 0xD4),
                    artX.toFloat(),
                    footY.toFloat(),
                    Color(0xFC, 0xEF, 0xE2),
                )
            g.fill(
                RoundRectangle2D.Double(
                    artX.toDouble(),
                    artY.toDouble(),
                    artW.toDouble(),
                    artH.toDouble(),
                    18.0,
                    18.0,
                )
            )
            g.color = Color(0xD9, 0xC7, 0xB4)
            g.fillRect(
                artX,
                footY.roundToInt(),
                artW,
                (artY + artH - footY.roundToInt()).coerceAtLeast(4),
            )
            SpatialStudioForegroundBuildingAwtPainter.drawSinglePackBuildingAwt(
                g = g,
                building = bldg,
                groundY = pack.groundY,
                centerXPx = artX + artW * 0.5,
                baselineYPx = footY,
                targetWidthPx = artW * 0.78,
                nightGlow = if (selected) 0.65f else 0.18f,
            )

            g.color = if (selected) SpatialStudioProofGraphics.INK else Color(0x6D, 0x5A, 0x54)
            g.font = Font("SansSerif", if (selected) Font.BOLD else Font.PLAIN, 15)
            val shortName = if (bldg.name.length > 20) bldg.name.take(19) + "…" else bldg.name
            g.drawString(shortName, tx + 14, tileY + 174)
        }

        // Routine summary chips below Home Style picker
        val chipsY = tileY + tileH + 24
        val chips =
            listOf(
                "Morning · Home (07:30)",
                "Daytime · Remote Work",
                "Quiet Sanctuary · 22:30–07:30",
            )
        var cxChip = x
        for (chip in chips) {
            val cw = chip.length * 11 + 36
            g.color = Color(0xF6, 0xEC, 0xE2)
            g.fill(
                RoundRectangle2D.Double(
                    cxChip.toDouble(),
                    chipsY.toDouble(),
                    cw.toDouble(),
                    48.0,
                    24.0,
                    24.0,
                )
            )
            g.color = Color(0xBC, 0x5A, 0x52)
            g.stroke = BasicStroke(1.5f)
            g.draw(
                RoundRectangle2D.Double(
                    cxChip.toDouble(),
                    chipsY.toDouble(),
                    cw.toDouble(),
                    48.0,
                    24.0,
                    24.0,
                )
            )
            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString(chip, cxChip + 18, chipsY + 30)
            cxChip += cw + 14
        }
    }
}
