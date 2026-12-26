package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorViewAngle
import co.fallsoft.vipi.spatial.SpatialStudioProofGraphics.drawCompactPill
import co.fallsoft.vipi.spatial.SpatialStudioProofGraphics.drawPhoneCardShell
import co.fallsoft.vipi.spatial.SpatialStudioProofGraphics.drawPill
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.io.File
import javax.imageio.ImageIO

/**
 * High-resolution (`2640×1980` and `2640×2080`) UX evaluation proof board renderers for Floor `-1`
 * Personal Sanctuary (`Mirror Studio` + `"Me"` + `Alone Time`) and Floor `+0.5` Living Horizon.
 */
internal object SpatialStudioSanctuaryHorizonProofBoards {
    fun renderFloorMinus1MirrorStudioProof(outFile: File) {
        val w = 2640
        val h = 1980
        val (img, g) = SpatialStudioProofGraphics.newBoard(w, h)
        SpatialStudioProofGraphics.drawBoardTitle(
            g = g,
            title =
                "Floor -1 · Personal Sanctuary — Leading Mirror Studio · Center \"Me\" · Trailing Alone Time",
            subtitle =
                "Live core-pack-v3.json.gz (36 species × 7 families · 38 zero-stroke wardrobes · 5-angle turnaround · z=104 per-angle glasses · >= 44dp/pt targets · zero AI-isms)",
            width = w,
        )

        val phoneW = 804
        val phoneH = 980
        val gap = 46
        val startX = 68
        val topY = 148
        drawMirrorStudioPhoneFrame(g, startX, topY, phoneW, phoneH)
        drawCenterMePhoneFrame(g, startX + phoneW + gap, topY, phoneW, phoneH)
        drawTrailingAloneTimePhoneFrame(g, startX + (phoneW + gap) * 2, topY, phoneW, phoneH)

        val stripY = topY + phoneH + 38
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 30)
        g.drawString(
            "36 × 38 Live Turnaround & z=104 Per-Angle Eyewear Inspection (FRONT · 3/4 RIGHT · PROFILE — Zero Nose Overlap)",
            startX,
            stripY + 26,
        )

        val specs =
            listOf(
                Triple(
                    "Red Fox · Woodland",
                    "glasses_round + trench_editorial + scarf_knit",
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
                    ),
                ),
                Triple(
                    "Triceratops · Dinosaurs",
                    "glasses_round + bucket_hat + quilted_vest + film_camera",
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "triceratops",
                        parts =
                            mapOf(
                                "glasses" to "glasses_round",
                                "headwear" to "bucket_hat",
                                "outfit_outer" to "quilted_vest",
                                "prop_hand" to "film_camera",
                            ),
                    ),
                ),
                Triple(
                    "Octopus · Sea Creatures",
                    "cat_eye_glasses + beret_guava + scarf_knit",
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "octopus",
                        parts =
                            mapOf(
                                "glasses" to "cat_eye_glasses",
                                "headwear" to "beret_guava",
                                "scarf" to "scarf_knit",
                            ),
                    ),
                ),
                Triple(
                    "Barn Owl · Birds",
                    "glasses_round + turtleneck_blazer + open_book",
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "barn_owl",
                        parts =
                            mapOf(
                                "glasses" to "glasses_round",
                                "outfit_outer" to "turtleneck_blazer",
                                "prop_hand" to "open_book",
                            ),
                    ),
                ),
            )
        val cardW = (w - 136 - 3 * 28) / 4
        val cardH = 740
        val cardY = stripY + 46
        val angles =
            listOf(
                MirrorViewAngle.FRONT to "Front",
                MirrorViewAngle.THREE_QUARTER_RIGHT to "3/4 Right",
                MirrorViewAngle.PROFILE_RIGHT to "Profile",
            )
        specs.forEachIndexed { idx, (title, sub, id) ->
            val cx = startX + idx * (cardW + 28)
            g.color = SpatialStudioProofGraphics.PARCHMENT
            g.fillRoundRect(cx, cardY, cardW, cardH, 32, 32)
            g.color = SpatialStudioProofGraphics.EDGE
            g.stroke = BasicStroke(1.6f)
            g.drawRoundRect(cx, cardY, cardW, cardH, 32, 32)

            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("Serif", Font.BOLD, 24)
            g.drawString(title, cx + 22, cardY + 38)
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 15)
            g.drawString(sub, cx + 22, cardY + 62)

            val slotW = (cardW - 36) / 3.0
            angles.forEachIndexed { aIdx, (ang, angLabel) ->
                val sx = cx + 18.0 + aIdx * slotW
                SpatialStudioProofGraphics.drawMirrorScene(
                    g = g,
                    identity = id,
                    x = sx - 8.0,
                    y = (cardY + 78).toDouble(),
                    width = slotW + 16.0,
                    height = 590.0,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = ang,
                    clipIds = listOf("idle_alive"),
                )
                g.color = SpatialStudioProofGraphics.SECONDARY
                g.font = Font("SansSerif", Font.BOLD, 16)
                val lw = g.fontMetrics.stringWidth(angLabel)
                g.drawString(angLabel, (sx + (slotW - lw) * 0.5).toInt(), cardY + cardH - 22)
            }
        }

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawMirrorStudioPhoneFrame(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawPhoneCardShell(
            g,
            x,
            y,
            w,
            h,
            SpatialStudioProofGraphics.PARCHMENT,
        )
        val pad = 28
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 20)
        g.drawString("Cancel", x + pad, y + 48)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 26)
        val title = "Mirror Studio"
        g.drawString(title, x + (w - g.fontMetrics.stringWidth(title)) / 2, y + 48)
        drawPill(
            g,
            x + w - pad - 110,
            y + 18,
            110,
            48,
            "Save",
            active = true,
        )

        val stageY = y + 80
        val stageH = 390
        g.paint =
            GradientPaint(
                x.toFloat(),
                stageY.toFloat(),
                Color(0xFA, 0xEA, 0xDB),
                x.toFloat(),
                (stageY + stageH).toFloat(),
                SpatialStudioProofGraphics.PARCHMENT,
            )
        g.fillRoundRect(x + 20, stageY, w - 40, stageH, 32, 32)
        val hero =
            MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = "red_fox",
                parts =
                    mapOf(
                        "headwear" to "beret_guava",
                        "glasses" to "glasses_round",
                        "outfit_outer" to "trench_editorial",
                        "scarf" to "scarf_knit",
                        "prop_hand" to "coffee_cup",
                        "shoes" to "sneakers_canvas",
                    ),
            )
        SpatialStudioProofGraphics.drawMirrorScene(
            g = g,
            identity = hero,
            x = (x + w / 2 - 175).toDouble(),
            y = (stageY + 12).toDouble(),
            width = 350.0,
            height = 356.0,
            framing = MirrorFraming.FULL_BODY,
            viewAngle = MirrorViewAngle.THREE_QUARTER_RIGHT,
            clipIds = listOf("idle_alive", "sip_coffee"),
        )

        val angles = listOf("3/4 Left", "Front", "3/4 Right", "Profile", "Back")
        var ax = x + 36
        val ay = stageY + stageH + 14
        for (ang in angles) {
            val pw =
                drawPill(
                    g,
                    ax,
                    ay,
                    0,
                    46,
                    ang,
                    active = ang == "3/4 Right",
                )
            ax += pw + 10
        }

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, ay + 60, w - pad * 2, 1)

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 18)
        g.drawString("Animal Companion · 36 Species Across 7 Families", x + pad, ay + 88)
        val families =
            listOf(
                "Woodland",
                "Felines & Canines",
                "Birds",
                "Small & Cozy",
                "Sea",
                "Dinosaurs",
                "Land & Sky",
            )
        var fx = x + pad
        for (fam in families) {
            val pw =
                drawCompactPill(
                    g,
                    fx,
                    ay + 102,
                    44,
                    fam,
                    active = fam == "Woodland",
                )
            fx += pw + 6
        }

        val previewSpecies =
            listOf(
                "red_fox" to "Red Fox",
                "triceratops" to "Triceratops",
                "octopus" to "Octopus",
                "barn_owl" to "Barn Owl",
            )
        val chipW = (w - pad * 2 - 3 * 14) / 4
        val chipY = ay + 166
        previewSpecies.forEachIndexed { idx, (sid, label) ->
            val cx = x + pad + idx * (chipW + 14)
            val active = idx == 0
            g.color = if (active) Color(0xF6, 0xE2, 0xDC) else SpatialStudioProofGraphics.SUBDUED
            g.fillRoundRect(cx, chipY, chipW, 128, 22, 22)
            if (active) {
                g.color = SpatialStudioProofGraphics.ACTION
                g.stroke = BasicStroke(2.2f)
                g.drawRoundRect(cx, chipY, chipW, 128, 22, 22)
            }
            SpatialStudioProofGraphics.drawMirrorScene(
                g = g,
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = sid,
                        parts = mapOf("glasses" to "glasses_round"),
                    ),
                x = (cx + (chipW - 76) / 2).toDouble(),
                y = (chipY + 10).toDouble(),
                width = 76.0,
                height = 76.0,
                framing = MirrorFraming.PORTRAIT,
                viewAngle = MirrorViewAngle.FRONT,
                includeBackdrop = true,
            )
            g.color =
                if (active) SpatialStudioProofGraphics.ACTION else SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", if (active) Font.BOLD else Font.PLAIN, 15)
            val lw = g.fontMetrics.stringWidth(label)
            g.drawString(label, cx + (chipW - lw) / 2, chipY + 114)
        }

        val tabY = chipY + 144
        val tabs = listOf("Headwear", "Tops", "Outerwear", "Eyewear", "Props", "Expression")
        var tx = x + pad
        for (t in tabs) {
            val pw =
                drawPill(
                    g,
                    tx,
                    tabY,
                    0,
                    44,
                    t,
                    active = t == "Eyewear",
                )
            tx += pw + 8
        }
        val itemY = tabY + 58
        val items = listOf("None" to false, "Round Glasses" to true, "Cat-Eye Glasses" to false)
        var ix = x + pad
        for ((itLabel, active) in items) {
            val pw = drawPill(g, ix, itemY, 224, 52, itLabel, active = active)
            ix += pw + 12
        }
    }

    private fun drawCenterMePhoneFrame(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawPhoneCardShell(
            g,
            x,
            y,
            w,
            h,
            SpatialStudioProofGraphics.PARCHMENT,
        )
        val pad = 28
        g.paint =
            GradientPaint(
                x.toFloat(),
                y.toFloat(),
                Color(0xF8, 0xDF, 0xCE, 180),
                x.toFloat(),
                (y + 150).toFloat(),
                Color(0xFF, 0xF8, 0xEF, 0),
            )
        g.fillRoundRect(x, y, w, 150, 36, 36)

        drawPill(g, x + pad, y + 20, 134, 48, "← Mirror", active = false)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 28)
        val meTitle = "Me"
        g.drawString(meTitle, x + (w - g.fontMetrics.stringWidth(meTitle)) / 2, y + 48)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 15)
        val themeSub = "Guava Cream"
        g.drawString(themeSub, x + (w - g.fontMetrics.stringWidth(themeSub)) / 2, y + 68)
        drawPill(
            g,
            x + w - pad - 170,
            y + 20,
            170,
            48,
            "Alone Time →",
            active = false,
        )

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 17)
        g.drawString("Private offline journal, rhythm & settings", x + pad, y + 114)
        drawPill(
            g,
            x + w - pad - 156,
            y + 86,
            156,
            46,
            "Hold to reveal",
            active = false,
        )

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, y + 144, w - pad * 2, 1)

        g.color = SpatialStudioProofGraphics.ACTION
        g.font = Font("SansSerif", Font.BOLD, 17)
        val undoLabel = "↩ Undo (1)"
        g.drawString(undoLabel, x + w - pad - g.fontMetrics.stringWidth(undoLabel), y + 180)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, y + 196, w - pad * 2, 1)

        val bubbleW = 540
        val bx = x + w - pad - bubbleW
        val by = y + 224
        g.color = Color(0xFA, 0xEB, 0xDE)
        g.fillRoundRect(bx, by, bubbleW, 118, 34, 34)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.PLAIN, 22)
        g.drawString("Sketching the autumn Williamsburg pier walk", bx + 24, by + 48)
        g.drawString("with Maya and Kenji before dinner.", bx + 24, by + 82)
        drawPill(
            g,
            x + w - pad - 324,
            by + 132,
            156,
            46,
            "Message Maya",
            active = false,
        )
        drawPill(
            g,
            x + w - pad - 156,
            by + 132,
            156,
            46,
            "Quiet at 21:30",
            active = false,
        )

        val cy = by + 210
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, cy, w - pad * 2, 1)
        g.color = SpatialStudioProofGraphics.ACTION
        g.font = Font("SansSerif", Font.BOLD, 18)
        g.drawString("Checklist", x + pad, cy + 34)
        val items =
            listOf(
                true to "Pack 35mm film camera & sketchbook",
                false to "Pick up warm cardamom buns on Bedford Ave",
                false to "Send Goodnight lantern postcard to Tokyo",
            )
        items.forEachIndexed { idx, (done, text) ->
            val ry = cy + 66 + idx * 54
            g.color =
                if (done) SpatialStudioProofGraphics.ACTION
                else SpatialStudioProofGraphics.SECONDARY
            g.stroke = BasicStroke(2f)
            g.drawRoundRect(x + pad, ry - 18, 24, 24, 6, 6)
            if (done) g.fillRoundRect(x + pad + 4, ry - 14, 16, 16, 4, 4)
            g.color =
                if (done) SpatialStudioProofGraphics.SECONDARY else SpatialStudioProofGraphics.INK
            g.font = Font("Serif", Font.PLAIN, 21)
            g.drawString(text, x + pad + 40, ry + 1)
        }
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, cy + 236, w - pad * 2, 1)

        val compY = y + h - 154
        drawPill(g, x + pad, compY, 98, 46, "Note", active = true)
        drawPill(
            g,
            x + pad + 110,
            compY,
            128,
            46,
            "Checklist",
            active = false,
        )
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x + pad, compY + 58, w - pad * 2, 68, 34, 34)
        g.color = SpatialStudioProofGraphics.EDGE
        g.drawRoundRect(x + pad, compY + 58, w - pad * 2, 68, 34, 34)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 18)
        g.drawString("Jot a private thought or checklist…", x + pad + 24, compY + 99)
        drawPill(
            g,
            x + w - pad - 132,
            compY + 67,
            122,
            50,
            "Capture",
            active = true,
        )
    }

    private fun drawTrailingAloneTimePhoneFrame(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        val sanctuaryBg = Color(0xF5, 0xEF, 0xE8)
        drawPhoneCardShell(g, x, y, w, h, sanctuaryBg)
        val pad = 28
        drawPill(
            g,
            x + pad,
            y + 20,
            158,
            48,
            "← Back to Me",
            active = false,
        )
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 25)
        val title = "Alone Time"
        g.drawString(title, x + w - pad - g.fontMetrics.stringWidth(title), y + 52)

        val cx = x + w / 2
        val cy = y + 178
        g.color = Color(0xE8, 0xC8, 0x9E, 72)
        g.fillOval(cx - 86, cy - 86, 172, 172)
        g.color = Color(0x87, 0x38, 0x52, 74)
        g.stroke = BasicStroke(2f)
        g.drawOval(cx - 58, cy - 58, 116, 116)
        g.drawOval(cx - 36, cy - 36, 72, 72)
        g.color = SpatialStudioProofGraphics.ACTION
        g.fillOval(cx - 12, cy - 12, 24, 24)
        g.color = sanctuaryBg
        g.fillOval(cx - 4, cy - 16, 20, 20)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 17)
        val sub = "Step off the scroll into quiet stillness. Non-urgent messages wait gently."
        g.drawString(sub, x + (w - g.fontMetrics.stringWidth(sub)) / 2, y + 292)

        val presets = listOf("25m", "45m", "90m", "Until morning")
        var px = x + 114
        for (pr in presets) {
            val pw =
                drawPill(
                    g,
                    px,
                    y + 316,
                    0,
                    48,
                    pr,
                    active = pr == "45m",
                )
            px += pw + 12
        }
        drawPill(
            g,
            x + pad,
            y + 382,
            w - pad * 2,
            56,
            "Begin Alone Time",
            active = true,
        )

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, y + 462, w - pad * 2, 1)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 21)
        g.drawString("VIP Breakthrough (up to 2)", x + pad, y + 498)
        drawPill(
            g,
            x + pad,
            y + 516,
            148,
            48,
            "✓ Maya Lin",
            active = true,
        )
        drawPill(
            g,
            x + pad + 162,
            y + 516,
            152,
            48,
            "Kenji Sato",
            active = false,
        )

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, y + 586, w - pad * 2, 1)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 21)
        g.drawString("Restorative Off-Ramps", x + pad, y + 622)
        val ramps =
            listOf(
                "Queued music & audio" to "15m",
                "Offline book, tea, or walk" to "25m",
                "3-min calm language bite" to "3m",
            )
        ramps.forEachIndexed { idx, (label, dur) ->
            val ry = y + 664 + idx * 54
            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", Font.PLAIN, 18)
            g.drawString(label, x + pad, ry)
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.drawString(dur, x + w - pad - g.fontMetrics.stringWidth(dur), ry)
            if (idx < ramps.lastIndex) {
                g.color = SpatialStudioProofGraphics.SEPARATOR
                g.fillRect(x + pad, ry + 18, w - pad * 2, 1)
            }
        }

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + pad, y + 830, w - pad * 2, 1)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 21)
        g.drawString("Moments Kept", x + pad, y + 866)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 17)
        g.drawString("12 quiet windows · 9 off-ramps enjoyed · 5 unwind notes", x + pad, y + 900)
    }
}
