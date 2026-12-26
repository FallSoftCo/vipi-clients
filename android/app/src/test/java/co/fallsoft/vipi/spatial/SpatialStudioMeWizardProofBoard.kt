package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.horizon.HorizonGeoBiomeAtlas
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.mebot.MeCommuteMode
import co.fallsoft.vipi.mebot.MeDayScrubStop
import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeEveningAnchor
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeMorningVibe
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawCheckCircleGlyph
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawLockGlyph
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawSearchGlyph
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawSettledMeAfterWizardPhone
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawStep5YourFeelPhone
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawStudioBuildingOverlay
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawTactilePill
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawToggleSwitch
import co.fallsoft.vipi.spatial.SpatialStudioMeWizardProofPrimitives.drawWizardFrame
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.geom.Ellipse2D
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * High-resolution (`3060×2160`) UX evaluation proof board renderer for Floor `-1` `"Me"` 5-Beat
 * Interactive First-Run Setup Wizard (`Just yours` -> `Your look` -> `Place your Horizon` zero-GPS
 * visual picker -> `Your Rhythm` building-backed live day-scrub preview -> `Your Feel` -> settled
 * `Me` journal with subtle Horizon anchor chip & zero-LLM chat override receipt).
 */
internal object SpatialStudioMeWizardProofBoard {
    private val selfIdentity =
        MirrorIdentityDescriptor(
            revision = 1L,
            speciesId = "red_fox",
            parts =
                mapOf(
                    "outfit_outer" to "trench_editorial",
                    "glasses" to "glasses_round",
                    "scarf" to "scarf_knit",
                ),
        )

    fun renderMeWizardProof(outFile: File) {
        val boardW = 3060
        val boardH = 2160
        val (img, g) = SpatialStudioProofGraphics.newBoard(boardW, boardH)

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 38)
        g.drawString(
            "Floor -1 'Me' — 5-Beat Tactile Setup Wizard (Zero-GPS Visual Horizon Place & Building-Backed Rhythm)",
            72,
            64,
        )
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 19)
        g.drawString(
            "Strictly private offline clarity · Live v6.2 streetscape neighborhood picker (zero GPS required) · 08:00→23:00 day-scrub Horizon with 54+ studio buildings · Dissolves permanently into calm Me journal",
            72,
            98,
        )

        val phoneW = 916
        val phoneH = 924
        val colX = intArrayOf(72, 1072, 2072)
        val rowY = intArrayOf(138, 1148)

        drawStep1JustYoursPhone(g, colX[0], rowY[0], phoneW, phoneH)
        drawStep2YourLookPhone(g, colX[1], rowY[0], phoneW, phoneH)
        drawStep3PlaceHorizonPhone(g, colX[2], rowY[0], phoneW, phoneH)
        drawStep4YourRhythmPhone(g, colX[0], rowY[1], phoneW, phoneH)
        drawStep5YourFeelPhone(g, colX[1], rowY[1], phoneW, phoneH)
        drawSettledMeAfterWizardPhone(g, colX[2], rowY[1], phoneW, phoneH, selfIdentity)

        g.dispose()
        outFile.parentFile?.mkdirs()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawStep1JustYoursPhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawWizardFrame(g, x, y, w, h, "1 · Beat 1 — Just yours (Private Clarity)", 0, "Continue")

        g.color = Color(0xF9, 0xE2, 0xDC)
        g.fillOval(x + 36, y + 106, 86, 86)
        drawLockGlyph(g, x + 79, y + 149, Color(0xC2, 0x41, 0x41))

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 44)
        g.drawString("Just yours", x + 36, y + 254)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("Serif", Font.PLAIN, 23)
        val lines =
            listOf(
                "Me is your private offline notebook and quiet",
                "control room. Never a public profile, never",
                "a feed, never seen by anyone.",
            )
        lines.forEachIndexed { idx, line -> g.drawString(line, x + 36, y + 306 + idx * 34) }

        val pills =
            listOf(
                "Stays on this device",
                "Never a public profile",
                "No followers or feed",
            )
        var py = y + 438
        for (pill in pills) {
            g.color = SpatialStudioProofGraphics.SURFACE
            g.fillRoundRect(x + 36, py, w - 72, 62, 32, 32)
            g.color = SpatialStudioProofGraphics.SEPARATOR
            g.stroke = BasicStroke(1.4f)
            g.drawRoundRect(x + 36, py, w - 72, 62, 32, 32)
            drawCheckCircleGlyph(g, x + 70, py + 31, Color(0xC2, 0x41, 0x41))
            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", Font.BOLD, 19)
            g.drawString(pill, x + 100, py + 38)
            py += 76
        }

        g.color = Color(0xF3, 0xEC, 0xE2)
        g.fillRoundRect(x + 36, y + 686, w - 72, 126, 26, 26)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.BOLD, 13)
        g.drawString("DEC", x + 58, y + 726)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 24)
        g.drawString("26", x + 60, y + 754)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + 104, y + 708, 2, 82)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.ITALIC, 20)
        g.drawString("Quiet morning coffee before the train —", x + 124, y + 738)
        g.drawString("100% offline on this phone.", x + 124, y + 768)
    }

    private fun drawStep2YourLookPhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawWizardFrame(
            g,
            x,
            y,
            w,
            h,
            "2 · Beat 2 — Your look on friends’ Horizons",
            1,
            "Continue",
        )

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 36)
        g.drawString("Your look on friends’ Horizons", x + 36, y + 132)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 18)
        g.drawString(
            "Only close friends you accept see you strolling along the Horizon.",
            x + 36,
            168 + y,
        )

        val stageX = x + 36
        val stageY = y + 196
        val stageW = w - 72
        val stageH = 446
        g.paint =
            GradientPaint(
                stageX.toFloat(),
                stageY.toFloat(),
                Color(0xF5, 0xC6, 0xB8),
                stageX.toFloat(),
                (stageY + stageH).toFloat(),
                Color(0xFA, 0xF7, 0xF2),
            )
        g.fillRoundRect(stageX, stageY, stageW, stageH, 36, 36)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.5f)
        g.drawRoundRect(stageX, stageY, stageW, stageH, 36, 36)

        g.color = Color(53, 34, 51, 32)
        g.fill(
            Ellipse2D.Double(
                (stageX + stageW / 2 - 110).toDouble(),
                (stageY + 378).toDouble(),
                220.0,
                34.0,
            )
        )

        SpatialStudioProofGraphics.drawMirrorScene(
            g = g,
            identity = selfIdentity,
            x = (stageX + stageW / 2 - 165).toDouble(),
            y = (stageY + 42).toDouble(),
            width = 330.0,
            height = 350.0,
            framing = MirrorFraming.FULL_BODY,
        )

        val pillY = y + 670
        val halfW = (stageW - 18) / 2
        drawTactilePill(g, stageX, pillY, halfW, 56, "Try another look", false)
        drawTactilePill(g, stageX + halfW + 18, pillY, halfW, 56, "Open Your Look", true)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.ITALIC, 16)
        g.drawString(
            "36 hand-crafted characters & 38 lineless wardrobes — change anytime.",
            stageX + 8,
            y + 772,
        )
    }

    private fun drawStep3PlaceHorizonPhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawWizardFrame(
            g,
            x,
            y,
            w,
            h,
            "3 · Beat 3 — Place your Horizon (Zero-GPS Picker)",
            2,
            "Continue",
        )

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 34)
        g.drawString("Place your Horizon", x + 36, y + 124)

        val vpX = x + 36
        val vpY = y + 140
        val (step3Layout, _) =
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = g,
                xPx = vpX,
                yPx = vpY,
                viewportWidthPt = (w - 72) / 2f,
                uiState =
                    LivingHorizonUiState(
                        expandFraction = 0.62f,
                        fullFillHeightDp = 112f,
                        localMinuteOfDay = 17 * 60 + 35,
                        showInSpaceBroadcastStrip = false,
                        placeId = "us/nyc/brooklyn/williamsburg",
                        peers =
                            listOf(
                                HorizonPeerPresence(
                                    peerId = "self",
                                    displayName = "You",
                                    zone = HorizonPresenceZone.CAFE,
                                    avatarSlot = 0,
                                )
                            ),
                    ),
                pxPerPt = 2.0f,
                cornerRadiusPx = 28.0,
            )
        val afterVpY = vpY + (step3Layout.canvasHeightPt * 2f).roundToInt()

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 15)
        g.drawString(
            "Neighborhood only · only people you choose · never exact coordinates · never public",
            x + 36,
            afterVpY + 22,
        )

        val searchY = afterVpY + 34
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x + 36, searchY, w - 72, 46, 22, 22)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.3f)
        g.drawRoundRect(x + 36, searchY, w - 72, 46, 22, 22)
        drawSearchGlyph(g, x + 60, searchY + 23, SpatialStudioProofGraphics.SECONDARY)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 17)
        g.drawString("Search city or neighborhood…", x + 84, searchY + 29)

        val bcY = searchY + 56
        drawTactilePill(g, x + 36, bcY, 132, 36, "All places", false)
        drawTactilePill(
            g,
            x + 178,
            bcY,
            396,
            36,
            "United States → New York City → Brooklyn",
            true,
        )

        val atlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1
        val samplePlaces =
            listOf(
                    "us/nyc/brooklyn/williamsburg",
                    "us/nyc/brooklyn/park_slope",
                    "us/nyc/manhattan/midtown",
                    "jp/kyoto/higashiyama/gion",
                )
                .mapNotNull { atlas.resolveById(it) }

        var cy = bcY + 46
        samplePlaces.forEachIndexed { idx, place ->
            val sel = idx == 0
            g.color = SpatialStudioProofGraphics.SURFACE
            g.fillRoundRect(x + 36, cy, w - 72, 54, 20, 20)
            g.color = if (sel) Color(0xD9, 0x5B, 0x5B) else SpatialStudioProofGraphics.SEPARATOR
            g.stroke = BasicStroke(if (sel) 2.2f else 1.2f)
            g.drawRoundRect(x + 36, cy, w - 72, 54, 20, 20)

            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", Font.BOLD, 18)
            g.drawString(place.name, x + 56, cy + 24)
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 14)
            g.drawString(place.breadcrumb.joinToString(" → "), x + 56, cy + 43)
            if (sel) {
                drawCheckCircleGlyph(g, x + w - 68, cy + 27, Color(0xD9, 0x5B, 0x5B))
            }
            cy += 61
        }

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 16)
        g.drawString("Optional later: update neighborhood with GPS", x + 36, y + 812)
        drawToggleSwitch(g, x + w - 96, y + 792, checked = false)
    }

    private fun drawStep4YourRhythmPhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawWizardFrame(
            g,
            x,
            y,
            w,
            h,
            "4 · Beat 4 — Your Rhythm (Live Day-Scrub + 54 Buildings)",
            3,
            "Continue",
        )

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 34)
        g.drawString("Your Rhythm", x + 36, y + 122)

        val cfg =
            MeHorizonRhythmConfig(
                primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                morningVibe = MeMorningVibe.COFFEE_RUN,
                commuteMode = MeCommuteMode.TRAIN_SUBWAY,
                daytimeAnchor = MeDaytimeAnchor.STUDIO_WORKSHOP,
                secondaryDaytimePlaceId = "us/nyc/manhattan/midtown",
                eveningAnchors =
                    listOf(MeEveningAnchor.COOKING_DINNER, MeEveningAnchor.READING_WIND_DOWN),
                slowerWeekends = true,
            )
        val middayPlacement =
            MeRoutinePlacementResolver.resolve(
                config = cfg,
                dayOfWeekIso1To7 = 3,
                localMinuteOfDay = MeDayScrubStop.MIDDAY_1300.minuteOfDay,
            )

        val vpX = x + 36
        val vpY = y + 138
        val vpWPx = w - 72
        val (step4Layout, _) =
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = g,
                xPx = vpX,
                yPx = vpY,
                viewportWidthPt = vpWPx / 2f,
                uiState =
                    LivingHorizonUiState(
                        expandFraction = 0.62f,
                        fullFillHeightDp = 104f,
                        localMinuteOfDay = MeDayScrubStop.MIDDAY_1300.minuteOfDay,
                        showInSpaceBroadcastStrip = false,
                        placeId = middayPlacement.neighborhoodId,
                        peers =
                            listOf(
                                HorizonPeerPresence(
                                    peerId = "self",
                                    displayName = "You",
                                    zone = HorizonPresenceZone.WORK,
                                    avatarSlot = 0,
                                )
                            ),
                    ),
                pxPerPt = 2.0f,
                cornerRadiusPx = 26.0,
            )
        val vpHPx = (step4Layout.canvasHeightPt * 2f).roundToInt()
        drawStudioBuildingOverlay(
            g = g,
            buildingId = middayPlacement.buildingId,
            centerX = vpX + vpWPx * 0.72,
            baselineY = vpY + vpHPx * 0.86,
            targetWidthPx = 152.0,
            nightGlow = 0.1f,
        )

        val stops =
            listOf(
                "Morning 08:00" to false,
                "Midday 13:00" to true,
                "Evening 18:30" to false,
                "Night 23:00" to false,
            )
        val stopW = (vpWPx - 24) / 4
        val scrubY = vpY + vpHPx + 12
        stops.forEachIndexed { idx, (lbl, active) ->
            drawTactilePill(
                g,
                vpX + idx * (stopW + 8),
                scrubY,
                stopW,
                40,
                lbl,
                active,
                filled = active,
            )
        }

        var ry = scrubY + 62
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 16)
        g.drawString("Morning start · 07:30", vpX, ry)
        drawTactilePill(g, vpX, ry + 10, 118, 40, "Home", false)
        drawTactilePill(g, vpX + 128, ry + 10, 148, 40, "Coffee Run", true)
        drawTactilePill(g, vpX + 286, ry + 10, 164, 40, "Morning Walk", false)

        ry += 72
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 16)
        g.drawString("Transit", vpX, ry)
        drawTactilePill(g, vpX, ry + 10, 112, 40, "Walk", false)
        drawTactilePill(g, vpX + 122, ry + 10, 112, 40, "Bike", false)
        drawTactilePill(g, vpX + 244, ry + 10, 178, 40, "Train / Subway", true)
        drawTactilePill(g, vpX + 432, ry + 10, 114, 40, "Drive", false)

        ry += 72
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 16)
        g.drawString("Daytime anchor · 09:30–17:30 · Second spot: Midtown", vpX, ry)
        drawTactilePill(g, vpX, ry + 10, 198, 40, "Studio / Workshop", true)
        drawTactilePill(g, vpX + 208, ry + 10, 118, 40, "Office", false)
        drawTactilePill(g, vpX + 336, ry + 10, 112, 40, "Cafe", false)
        drawTactilePill(g, vpX + 458, ry + 10, 174, 40, "Work from Home", false)

        ry += 72
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 16)
        g.drawString("Evening anchors", vpX, ry)
        drawTactilePill(g, vpX, ry + 10, 184, 40, "Cooking / Dinner", true)
        drawTactilePill(g, vpX + 194, ry + 10, 212, 40, "Reading / Wind-Down", true)
        drawTactilePill(g, vpX + 416, ry + 10, 140, 40, "Park Walk", false)

        ry += 68
        drawTactilePill(
            g,
            vpX,
            ry,
            516,
            40,
            "Slower weekends · later mornings, parks & cafes",
            true,
        )
        drawTactilePill(g, vpX + 528, ry, vpWPx - 528, 40, "Quiet 22:30–07:30", true)
    }
}
