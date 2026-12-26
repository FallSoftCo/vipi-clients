package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorLookCategory
import co.fallsoft.vipi.mirror.MirrorPreviewCropZone
import co.fallsoft.vipi.mirror.MirrorTintChannel
import co.fallsoft.vipi.mirror.MirrorViewAngle
import co.fallsoft.vipi.mirror.updateDraftSlot
import co.fallsoft.vipi.spatial.SpatialStudioProofGraphics.drawPhoneCardShell
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * High-resolution (`2860 × 1620`) UX evaluation proof board renderer for Floor `-1` (`Your Look` ·
 * `Me` · `Alone Time`), grounded in Snapchat Bitmoji, Reddit Avatar, Duolingo, Insight Timer, and
 * Waking Up craft — zero stacked text-pill form-soup, zero `"Animal Companion"` copy, true `9:18.5`
 * modern phone aspect ratio.
 */
internal object SpatialStudioSanctuaryHorizonProofBoards {
    fun renderFloorMinus1MirrorStudioProof(outFile: File) {
        val w = 2860
        val h = 1620
        val (img, g) = SpatialStudioProofGraphics.newBoard(w, h)
        SpatialStudioProofGraphics.drawBoardTitle(
            g = g,
            title = "Floor -1 · Your Look · Me · Alone Time",
            subtitle =
                "Full-bleed Horizon stage · Single icon tab bar & 3-col visual item previews · Insight Timer editorial journal · Waking Up twilight lunar dial",
            width = w,
        )

        val phoneW = 640
        val phoneH = 1320
        val gap = 54
        val startX = 69
        val topY = 168

        drawYourLookCharacterPhone(g, startX, topY, phoneW, phoneH)
        drawYourLookWardrobePhone(g, startX + (phoneW + gap), topY, phoneW, phoneH)
        SpatialStudioMeAloneProofRenderers.drawCenterMePhone(
            g,
            startX + (phoneW + gap) * 2,
            topY,
            phoneW,
            phoneH,
        )
        SpatialStudioMeAloneProofRenderers.drawTrailingAloneTimePhone(
            g,
            startX + (phoneW + gap) * 3,
            topY,
            phoneW,
            phoneH,
        )

        val captions =
            listOf(
                "1 · Leading: Your Look (You · 3-Col Characters)",
                "2 · Leading: Your Look (Visual Tiles + Color Rail)",
                "3 · Center: Me (Live Portrait + Editorial Margin)",
                "4 · Trailing: Alone Time (Lunar Ring Dial · 45:00)",
            )
        g.font = Font("SansSerif", Font.BOLD, 17)
        g.color = SpatialStudioProofGraphics.SECONDARY
        captions.forEachIndexed { idx, cap ->
            val px = startX + idx * (phoneW + gap)
            val cw = g.fontMetrics.stringWidth(cap)
            g.drawString(cap, px + (phoneW - cw) / 2, topY + phoneH + 40)
        }

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawYourLookCharacterPhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawPhoneCardShell(g, x, y, w, h, SpatialStudioProofGraphics.PARCHMENT)
        val cg = g.create() as Graphics2D
        cg.clip(
            RoundRectangle2D.Double(
                x.toDouble(),
                y.toDouble(),
                w.toDouble(),
                h.toDouble(),
                38.0,
                38.0,
            )
        )
        try {
            val stageH = (h * 0.465).roundToInt()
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
            drawFullBleedHorizonStage(
                g = cg,
                x = x,
                y = y,
                w = w,
                stageH = stageH,
                hero = hero,
                angle = MirrorViewAngle.THREE_QUARTER_RIGHT,
                showColorRail = false,
            )

            val drawerY = y + stageH - 18
            val drawerH = h - stageH + 18
            drawDrawerShellAndIconTabs(
                g = cg,
                x = x,
                y = drawerY,
                w = w,
                h = drawerH,
                activeCategory = MirrorLookCategory.YOU,
                headerTitle = "You",
                showRemove = false,
            )

            val pad = 24
            val colGap = 14
            val tileW = (w - pad * 2 - colGap * 2) / 3
            val tileH = 210

            cg.color = SpatialStudioProofGraphics.SECONDARY
            cg.font = Font("SansSerif", Font.BOLD, 16)
            val sec1Y = drawerY + 148
            cg.drawString("Woodland", x + pad + 4, sec1Y)

            val woodland =
                listOf(
                    Triple("red_fox", "Red Fox", true),
                    Triple("cottontail_rabbit", "Rabbit", false),
                    Triple("grizzly_bear", "Grizzly Bear", false),
                )
            woodland.forEachIndexed { idx, (sid, name, active) ->
                val tx = x + pad + idx * (tileW + colGap)
                drawVisualPreviewTile(
                    g = cg,
                    x = tx,
                    y = sec1Y + 14,
                    w = tileW,
                    h = tileH,
                    label = name,
                    active = active,
                    identity = MirrorIdentityDescriptor(revision = 1L, speciesId = sid),
                    cropZone = MirrorPreviewCropZone.FULL_BODY,
                    showGroundCrescent = true,
                )
            }

            val sec2Y = sec1Y + 14 + tileH + 30
            cg.color = SpatialStudioProofGraphics.SECONDARY
            cg.font = Font("SansSerif", Font.BOLD, 16)
            cg.drawString("Dinosaurs & Sea", x + pad + 4, sec2Y)

            val secondRow =
                listOf(
                    Triple("triceratops", "Triceratops", false),
                    Triple("octopus", "Octopus", false),
                    Triple("sea_otter", "Sea Otter", false),
                )
            secondRow.forEachIndexed { idx, (sid, name, active) ->
                val tx = x + pad + idx * (tileW + colGap)
                drawVisualPreviewTile(
                    g = cg,
                    x = tx,
                    y = sec2Y + 14,
                    w = tileW,
                    h = tileH,
                    label = name,
                    active = active,
                    identity = MirrorIdentityDescriptor(revision = 1L, speciesId = sid),
                    cropZone = MirrorPreviewCropZone.FULL_BODY,
                    showGroundCrescent = true,
                )
            }
        } finally {
            cg.dispose()
        }
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, y, w, h, 38, 38)
    }

    private fun drawYourLookWardrobePhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawPhoneCardShell(g, x, y, w, h, SpatialStudioProofGraphics.PARCHMENT)
        val cg = g.create() as Graphics2D
        cg.clip(
            RoundRectangle2D.Double(
                x.toDouble(),
                y.toDouble(),
                w.toDouble(),
                h.toDouble(),
                38.0,
                38.0,
            )
        )
        try {
            val stageH = (h * 0.465).roundToInt()
            val hero =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = "red_fox",
                    parts =
                        mapOf(
                            "glasses" to "cat_eye_glasses",
                            "outfit_outer" to "turtleneck_blazer",
                            "shoes" to "chunky_sneakers",
                        ),
                    tints = mapOf("accent_primary" to "#64334E"),
                )
            drawFullBleedHorizonStage(
                g = cg,
                x = x,
                y = y,
                w = w,
                stageH = stageH,
                hero = hero,
                angle = MirrorViewAngle.FRONT,
                showColorRail = true,
            )

            val drawerY = y + stageH - 18
            val drawerH = h - stageH + 18
            drawDrawerShellAndIconTabs(
                g = cg,
                x = x,
                y = drawerY,
                w = w,
                h = drawerH,
                activeCategory = MirrorLookCategory.EYEWEAR,
                headerTitle = "Eyewear & Outfits",
                showRemove = true,
            )

            val pad = 24
            val colGap = 14
            val tileW = (w - pad * 2 - colGap * 2) / 3
            val tileH = 224
            val gridTop = drawerY + 138

            val wardrobeItems =
                listOf(
                    listOf("glasses", "cat_eye_glasses", "Cat-Eye Glasses") to
                        MirrorPreviewCropZone.FACE,
                    listOf("glasses", "glasses_round", "Round Glasses") to
                        MirrorPreviewCropZone.FACE,
                    listOf("headwear", "beret_guava", "Guava Beret") to MirrorPreviewCropZone.HAT,
                    listOf("outfit_outer", "turtleneck_blazer", "Blazer") to
                        MirrorPreviewCropZone.TORSO,
                    listOf("outfit_outer", "trench_editorial", "Editorial Trench") to
                        MirrorPreviewCropZone.TORSO,
                    listOf("outfit_outer", "kimono_haori", "Kimono Haori") to
                        MirrorPreviewCropZone.TORSO,
                )
            wardrobeItems.forEachIndexed { idx, (spec, zone) ->
                val (slot, partId, label) = spec
                val col = idx % 3
                val row = idx / 3
                val tx = x + pad + col * (tileW + colGap)
                val ty = gridTop + row * (tileH + 16)
                val candidate = updateDraftSlot(hero, slot, partId)
                drawVisualPreviewTile(
                    g = cg,
                    x = tx,
                    y = ty,
                    w = tileW,
                    h = tileH,
                    label = label,
                    active = partId == "cat_eye_glasses" || partId == "turtleneck_blazer",
                    identity = candidate,
                    cropZone = zone,
                    showGroundCrescent = false,
                )
            }
        } finally {
            cg.dispose()
        }
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, y, w, h, 38, 38)
    }

    private fun drawFullBleedHorizonStage(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        stageH: Int,
        hero: MirrorIdentityDescriptor,
        angle: MirrorViewAngle,
        showColorRail: Boolean,
    ) {
        val sg = g.create() as Graphics2D
        sg.clipRect(x, y, w, stageH)
        try {
            // Soft warm Horizon sky & neighborhood street vignette behind your character
            sg.paint =
                LinearGradientPaint(
                    x.toFloat(),
                    y.toFloat(),
                    x.toFloat(),
                    (y + stageH).toFloat(),
                    floatArrayOf(0f, 0.68f, 1f),
                    arrayOf(
                        Color(0xF6, 0xD8, 0xC6),
                        Color(0xFD, 0xEE, 0xE2),
                        SpatialStudioProofGraphics.PARCHMENT,
                    ),
                )
            sg.fillRect(x, y, w, stageH)

            // Sunlit Horizon orb
            val sunCx = x + (w * 0.73f)
            val sunCy = y + (stageH * 0.25f)
            sg.paint =
                java.awt.RadialGradientPaint(
                    sunCx,
                    sunCy,
                    118f,
                    floatArrayOf(0f, 0.5f, 1f),
                    arrayOf(
                        Color(0xFF, 0xF0, 0xC8, 210),
                        Color(0xFF, 0xE4, 0xB5, 84),
                        Color(0xFF, 0xE4, 0xB5, 0),
                    ),
                )
            sg.fillOval((sunCx - 118).roundToInt(), (sunCy - 118).roundToInt(), 236, 236)
            sg.color = Color(0xFF, 0xF3, 0xD1, 215)
            sg.fillOval((sunCx - 42).roundToInt(), (sunCy - 42).roundToInt(), 84, 84)

            // Soft distant Williamsburg brownstones & bridge roofline silhouette
            val hy = (y + stageH * 0.74).toDouble()
            val skyline =
                Path2D.Double().apply {
                    moveTo(x.toDouble(), hy)
                    lineTo(x.toDouble(), hy - 58)
                    lineTo((x + 86).toDouble(), hy - 58)
                    lineTo((x + 86).toDouble(), hy - 92)
                    lineTo((x + 168).toDouble(), hy - 92)
                    lineTo((x + 168).toDouble(), hy - 44)
                    lineTo((x + w - 176).toDouble(), hy - 44)
                    lineTo((x + w - 156).toDouble(), hy - 86)
                    lineTo((x + w - 82).toDouble(), hy - 86)
                    lineTo((x + w - 82).toDouble(), hy - 56)
                    lineTo((x + w).toDouble(), hy - 56)
                    lineTo((x + w).toDouble(), hy)
                    closePath()
                }
            sg.color = Color(0x6D, 0x52, 0x63, 24)
            sg.fill(skyline)
            sg.color = Color(0xDD, 0xCE, 0xC5, 110)
            sg.fillRect(x, hy.roundToInt(), w, 2)

            val pedW = (w * 0.36).roundToInt()
            sg.color = Color(0x35, 0x22, 0x33, 46)
            sg.fillOval(x + (w - pedW) / 2, y + stageH - 102, pedW, 34)

            SpatialStudioProofGraphics.drawMirrorScene(
                g = sg,
                identity = hero,
                x = (x + w / 2 - 196).toDouble(),
                y = (y + 52).toDouble(),
                width = 392.0,
                height = (stageH - 106).toDouble(),
                framing = MirrorFraming.FULL_BODY,
                viewAngle = angle,
                clipIds = listOf("idle_alive"),
            )

            drawFloatingCircleButton(sg, x + 22, y + 22, 56, false) { cx, cy ->
                sg.color = SpatialStudioProofGraphics.INK
                sg.stroke = BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                sg.drawLine(cx - 8, cy - 8, cx + 8, cy + 8)
                sg.drawLine(cx + 8, cy - 8, cx - 8, cy + 8)
            }
            drawFloatingCircleButton(sg, x + w - 22 - 116 - 12 - 56, y + 22, 56, false) { cx, cy ->
                sg.color = SpatialStudioProofGraphics.INK
                sg.stroke = BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                sg.drawRoundRect(cx - 9, cy - 4, 18, 14, 4, 4)
                sg.drawLine(cx - 11, cy - 4, cx + 11, cy - 4)
                sg.drawLine(cx, cy - 8, cx, cy + 10)
            }
            sg.color = SpatialStudioProofGraphics.ACTION
            sg.fillRoundRect(x + w - 22 - 116, y + 22, 116, 56, 56, 56)
            sg.color = SpatialStudioProofGraphics.ON_ACTION
            sg.font = Font("SansSerif", Font.BOLD, 18)
            val saveLabel = "Save"
            sg.drawString(
                saveLabel,
                x + w - 22 - 116 + (116 - sg.fontMetrics.stringWidth(saveLabel)) / 2,
                y + 57,
            )

            val leftMidY = y + stageH / 2 - 60
            drawFloatingCircleButton(sg, x + 22, leftMidY, 56, false) { cx, cy ->
                sg.color = SpatialStudioProofGraphics.INK
                sg.stroke = BasicStroke(2.1f)
                sg.drawRoundRect(cx - 10, cy - 10, 20, 20, 6, 6)
                for ((dx, dy) in listOf(-5 to -5, 5 to -5, 0 to 0, -5 to 5, 5 to 5)) {
                    sg.fillOval(cx + dx - 2, cy + dy - 2, 4, 4)
                }
            }
            drawFloatingCircleButton(sg, x + 22, leftMidY + 70, 56, false) { cx, cy ->
                sg.color = Color(0x35, 0x22, 0x33, 180)
                sg.stroke = BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                sg.drawArc(cx - 8, cy - 6, 16, 14, 0, 210)
                sg.drawLine(cx - 8, cy - 1, cx - 12, cy - 6)
                sg.drawLine(cx - 8, cy - 1, cx - 3, cy - 6)
            }

            val palY = if (showColorRail) y + 112 else leftMidY + 35
            drawFloatingCircleButton(sg, x + w - 22 - 56, palY, 56, showColorRail) { cx, cy ->
                if (showColorRail) {
                    sg.color = SpatialStudioProofGraphics.ON_ACTION
                    sg.fillOval(cx - 7, cy - 5, 8, 8)
                    sg.fillOval(cx + 1, cy - 6, 7, 7)
                    sg.fillOval(cx - 3, cy + 1, 8, 8)
                } else {
                    sg.color = Color(0x87, 0x38, 0x52)
                    sg.fillOval(cx - 9, cy - 6, 10, 10)
                    sg.color = Color(0xDF, 0x9A, 0x57)
                    sg.fillOval(cx, cy - 7, 9, 9)
                    sg.color = Color(0x3B, 0x5B, 0x6D)
                    sg.fillOval(cx - 4, cy + 1, 10, 10)
                }
            }

            if (showColorRail) {
                val railX = x + w - 22 - 56
                val railY = palY + 68
                val railH = 278
                sg.color = Color(255, 253, 248, 232)
                sg.fillRoundRect(railX, railY, 56, railH, 28, 28)
                sg.color = SpatialStudioProofGraphics.SEPARATOR
                sg.stroke = BasicStroke(1.2f)
                sg.drawRoundRect(railX, railY, 56, railH, 28, 28)

                val swatches = MirrorTintChannel.ACCENT_PRIMARY.swatches.take(5)
                swatches.forEachIndexed { sIdx, hex ->
                    val sy = railY + 18 + sIdx * 50
                    sg.color = SpatialStudioProofGraphics.parseHexColor(hex) ?: Color.DARK_GRAY
                    sg.fillOval(railX + 12, sy, 32, 32)
                    val selected = hex.equals("#64334E", ignoreCase = true)
                    sg.color =
                        if (selected) SpatialStudioProofGraphics.ACTION else Color(0, 0, 0, 45)
                    sg.stroke = BasicStroke(if (selected) 3f else 1.2f)
                    sg.drawOval(railX + 12, sy, 32, 32)
                }
            }

            sg.color = SpatialStudioProofGraphics.INK
            sg.font = Font("SansSerif", Font.PLAIN, 15)
            val cap = "How you appear on friends’ Horizons"
            sg.drawString(cap, x + (w - sg.fontMetrics.stringWidth(cap)) / 2, y + stageH - 36)

            drawFloatingCircleButton(sg, x + w - 22 - 56, y + stageH - 82, 56, false) { cx, cy ->
                sg.color = SpatialStudioProofGraphics.INK
                sg.stroke = BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                sg.drawArc(cx - 9, cy - 9, 18, 18, 35, 285)
                sg.drawLine(cx + 8, cy - 5, cx + 11, cy + 1)
                sg.drawLine(cx + 8, cy - 5, cx + 3, cy - 2)
            }
        } finally {
            sg.dispose()
        }
    }

    private fun drawDrawerShellAndIconTabs(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        activeCategory: MirrorLookCategory,
        headerTitle: String,
        showRemove: Boolean,
    ) {
        g.color = Color(40, 24, 34, 22)
        g.fillRoundRect(x, y - 4, w, h, 44, 44)
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x, y, w, h, 44, 44)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRoundRect(x + (w - 52) / 2, y + 14, 52, 6, 6, 6)

        val categories = MirrorLookCategory.entries
        val slotW = (w - 32) / categories.size
        val iconY = y + 34
        categories.forEachIndexed { idx, cat ->
            val cx = x + 16 + idx * slotW + slotW / 2
            val cy = iconY + 18
            val active = cat == activeCategory
            val col =
                if (active) SpatialStudioProofGraphics.ACTION
                else SpatialStudioProofGraphics.SECONDARY
            drawCategoryGlyphAwt(g, cat, cx, cy, col)
            if (active) {
                g.color = SpatialStudioProofGraphics.ACTION
                g.fillRoundRect(cx - 16, iconY + 42, 32, 4, 4, 4)
            }
        }

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x, iconY + 48, w, 1)

        val headerY = iconY + 86
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 22)
        g.drawString(headerTitle, x + 26, headerY)

        if (showRemove) {
            g.color = SpatialStudioProofGraphics.ACTION
            g.font = Font("SansSerif", Font.BOLD, 17)
            val rem = "Remove"
            g.drawString(rem, x + w - 26 - g.fontMetrics.stringWidth(rem), headerY)
        }
    }

    private fun drawVisualPreviewTile(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        label: String,
        active: Boolean,
        identity: MirrorIdentityDescriptor,
        cropZone: MirrorPreviewCropZone,
        showGroundCrescent: Boolean,
    ) {
        g.color = if (active) Color(0xFA, 0xEA, 0xE2) else SpatialStudioProofGraphics.PARCHMENT
        g.fillRoundRect(x, y, w, h, 26, 26)
        g.color =
            if (active) SpatialStudioProofGraphics.ACTION else SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(if (active) 2.8f else 1.3f)
        g.drawRoundRect(x, y, w, h, 26, 26)

        val previewX = x + 8
        val previewY = y + 8
        val previewW = w - 16
        val previewH = h - 42

        val tg = g.create() as Graphics2D
        tg.clip(
            RoundRectangle2D.Double(
                previewX.toDouble(),
                previewY.toDouble(),
                previewW.toDouble(),
                previewH.toDouble(),
                18.0,
                18.0,
            )
        )
        try {
            if (showGroundCrescent) {
                val cw = (previewW * 0.68).roundToInt()
                val ch = (previewH * 0.14).roundToInt()
                tg.color = Color(0xDD, 0xCE, 0xC5, 145)
                tg.fillOval(
                    previewX + (previewW - cw) / 2,
                    previewY + (previewH * 0.81).roundToInt(),
                    cw,
                    ch,
                )
            }
            val (tx, ty) = cropZone.computeTranslationPx(previewW.toFloat(), previewH.toFloat())
            val cx = previewX + previewW * 0.5
            val cy = previewY + previewH * 0.5
            tg.translate(tx.toDouble(), ty.toDouble())
            tg.translate(cx, cy)
            tg.scale(cropZone.zoom.toDouble(), cropZone.zoom.toDouble())
            tg.translate(-cx, -cy)
            SpatialStudioProofGraphics.drawMirrorScene(
                g = tg,
                identity = identity,
                x = previewX.toDouble(),
                y = previewY.toDouble(),
                width = previewW.toDouble(),
                height = previewH.toDouble(),
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.FRONT,
                clipIds = emptyList(),
            )
        } finally {
            tg.dispose()
        }

        g.color = if (active) SpatialStudioProofGraphics.ACTION else SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", if (active) Font.BOLD else Font.PLAIN, 15)
        val lw = g.fontMetrics.stringWidth(label)
        g.drawString(label, x + (w - lw) / 2, y + h - 13)
    }

    private fun drawFloatingCircleButton(
        g: Graphics2D,
        x: Int,
        y: Int,
        size: Int,
        highlighted: Boolean,
        drawIcon: (Int, Int) -> Unit,
    ) {
        g.color = Color(30, 18, 26, 22)
        g.fillOval(x, y + 3, size, size)
        g.color = if (highlighted) SpatialStudioProofGraphics.ACTION else Color(255, 253, 248, 224)
        g.fillOval(x, y, size, size)
        drawIcon(x + size / 2, y + size / 2)
    }

    private fun drawCategoryGlyphAwt(
        g: Graphics2D,
        cat: MirrorLookCategory,
        cx: Int,
        cy: Int,
        col: Color,
    ) {
        g.color = col
        g.stroke = BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        when (cat) {
            MirrorLookCategory.YOU -> {
                g.drawOval(cx - 5, cy - 9, 10, 10)
                g.drawArc(cx - 9, cy + 2, 18, 12, 0, 180)
            }
            MirrorLookCategory.OUTFITS -> {
                val p = Path2D.Double()
                p.moveTo(cx.toDouble(), (cy - 4).toDouble())
                p.lineTo((cx - 10).toDouble(), (cy + 5).toDouble())
                p.lineTo((cx + 10).toDouble(), (cy + 5).toDouble())
                p.closePath()
                g.draw(p)
                g.drawLine(cx, cy - 9, cx, cy - 4)
            }
            MirrorLookCategory.TOPS -> {
                val p = Path2D.Double()
                p.moveTo((cx - 5).toDouble(), (cy - 8).toDouble())
                p.lineTo((cx - 10).toDouble(), (cy - 3).toDouble())
                p.lineTo((cx - 6).toDouble(), (cy + 1).toDouble())
                p.lineTo((cx - 6).toDouble(), (cy + 9).toDouble())
                p.lineTo((cx + 6).toDouble(), (cy + 9).toDouble())
                p.lineTo((cx + 6).toDouble(), (cy + 1).toDouble())
                p.lineTo((cx + 10).toDouble(), (cy - 3).toDouble())
                p.lineTo((cx + 5).toDouble(), (cy - 8).toDouble())
                p.closePath()
                g.draw(p)
            }
            MirrorLookCategory.EYEWEAR -> {
                g.drawOval(cx - 10, cy - 4, 8, 8)
                g.drawOval(cx + 2, cy - 4, 8, 8)
                g.drawLine(cx - 2, cy, cx + 2, cy)
            }
            MirrorLookCategory.HATS -> {
                g.drawArc(cx - 7, cy - 7, 14, 12, 0, 180)
                g.drawLine(cx - 11, cy - 1, cx + 11, cy - 1)
            }
            MirrorLookCategory.SHOES -> {
                val p = Path2D.Double()
                p.moveTo((cx - 9).toDouble(), (cy - 4).toDouble())
                p.lineTo((cx - 2).toDouble(), (cy - 4).toDouble())
                p.lineTo((cx + 2).toDouble(), (cy + 1).toDouble())
                p.lineTo((cx + 10).toDouble(), (cy + 2).toDouble())
                p.lineTo((cx + 10).toDouble(), (cy + 7).toDouble())
                p.lineTo((cx - 9).toDouble(), (cy + 7).toDouble())
                p.closePath()
                g.draw(p)
            }
            MirrorLookCategory.PROPS -> {
                g.drawRoundRect(cx - 7, cy - 5, 11, 12, 3, 3)
                g.drawArc(cx + 2, cy - 3, 6, 8, -90, 180)
            }
            MirrorLookCategory.MOOD -> {
                g.drawOval(cx - 9, cy - 9, 18, 18)
                g.drawArc(cx - 5, cy - 3, 10, 8, 200, 140)
            }
        }
    }
}
