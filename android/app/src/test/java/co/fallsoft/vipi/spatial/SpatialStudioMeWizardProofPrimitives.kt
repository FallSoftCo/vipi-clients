package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeZeroLlmOverrideParser
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.geom.Path2D

/**
 * Shared frame, Beat 5 (`Your Feel`), settled `Me` journal card, studio building overlay, and
 * vector glyph primitives for [SpatialStudioMeWizardProofBoard].
 */
internal object SpatialStudioMeWizardProofPrimitives {
    fun drawWizardFrame(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        caption: String,
        stepIndex: Int,
        ctaLabel: String,
    ) {
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString(caption, x + 6, y - 14)

        g.color = Color(40, 24, 34, 24)
        g.fillRoundRect(x + 4, y + 8, w, h, 52, 52)
        g.color = Color(0xFA, 0xF7, 0xF2)
        g.fillRoundRect(x, y, w, h, 52, 52)
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(2f)
        g.drawRoundRect(x, y, w, h, 52, 52)

        if (stepIndex >= 0) {
            if (stepIndex > 0) {
                g.color = SpatialStudioProofGraphics.SURFACE
                g.fillOval(x + 28, y + 22, 48, 48)
                g.color = SpatialStudioProofGraphics.SEPARATOR
                g.stroke = BasicStroke(1.4f)
                g.drawOval(x + 28, y + 22, 48, 48)
                drawLeftArrowGlyph(g, x + 52, y + 46, SpatialStudioProofGraphics.INK)
            }

            var dotX = x + w / 2 - 58
            for (idx in 0 until 5) {
                val dw = if (idx == stepIndex) 34 else 11
                g.color =
                    when {
                        idx == stepIndex -> Color(0xD9, 0x5B, 0x5B)
                        idx < stepIndex -> Color(0xD9, 0x5B, 0x5B, 118)
                        else -> SpatialStudioProofGraphics.SEPARATOR
                    }
                g.fillRoundRect(dotX, y + 42, dw, 8, 8, 8)
                dotX += dw + 8
            }

            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 17)
            g.drawString("Skip for now", x + w - 142, y + 52)

            val btnY = y + h - 84
            g.color = Color(0xC2, 0x41, 0x41)
            g.fillRoundRect(x + 32, btnY, w - 64, 58, 58, 58)
            g.color = Color(0xFA, 0xF7, 0xF2)
            g.font = Font("SansSerif", Font.BOLD, 20)
            val fm = g.fontMetrics
            g.drawString(ctaLabel, x + (w - fm.stringWidth(ctaLabel)) / 2, btnY + 36)
        }
    }

    fun drawStep5YourFeelPhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawWizardFrame(g, x, y, w, h, "5 · Beat 5 — Your Feel (Themes & Comfort)", 4, "Open Me")

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 34)
        g.drawString("Your Feel", x + 36, y + 126)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 18)
        g.drawString(
            "Choose a paper palette paired with your Horizon sky, and gentle sound defaults.",
            x + 36,
            y + 160,
        )

        val themes =
            listOf(
                Triple("Guava Cream", MeSpaceAppTheme.GUAVA_CREAM, true),
                Triple("Warm Espresso", MeSpaceAppTheme.WARM_ESPRESSO, false),
                Triple("Cedar Dusk", MeSpaceAppTheme.CEDAR_DUSK, false),
                Triple("Mist Paper", MeSpaceAppTheme.MIST_PAPER, false),
            )
        var ty = y + 192
        for ((title, theme, sel) in themes) {
            val canvasCol = SpatialStudioProofGraphics.argbColor(theme.canvasArgb)
            val inkCol = SpatialStudioProofGraphics.argbColor(theme.inkArgb)
            val accCol = SpatialStudioProofGraphics.argbColor(theme.accentSwatchArgb)
            val sepCol = SpatialStudioProofGraphics.argbColor(theme.separatorArgb)
            g.color = canvasCol
            g.fillRoundRect(x + 36, ty, w - 72, 92, 26, 26)
            g.color = if (sel) accCol else sepCol
            g.stroke = BasicStroke(if (sel) 2.6f else 1.4f)
            g.drawRoundRect(x + 36, ty, w - 72, 92, 26, 26)

            g.color = inkCol
            g.font = Font("Serif", Font.BOLD, 23)
            g.drawString(title, x + 64, ty + 54)

            val skyX = x + w - 256
            g.paint =
                GradientPaint(
                    skyX.toFloat(),
                    (ty + 28).toFloat(),
                    SpatialStudioProofGraphics.argbColor(theme.horizonSky.skyTopArgb),
                    (skyX + 126).toFloat(),
                    (ty + 28).toFloat(),
                    SpatialStudioProofGraphics.argbColor(theme.horizonSky.skyHorizonArgb),
                )
            g.fillRoundRect(skyX, ty + 28, 126, 36, 18, 18)
            g.color = sepCol
            g.drawRoundRect(skyX, ty + 28, 126, 36, 18, 18)

            g.color = accCol
            g.fillOval(x + w - 106, ty + 32, 28, 28)
            ty += 110
        }

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 19)
        g.drawString("Gentle friend chimes", x + 36, y + 676)
        drawToggleSwitch(g, x + w - 96, y + 654, checked = true)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.ITALIC, 16)
        g.drawString("Hold anywhere in Me to reveal your home language.", x + 36, y + 736)
        g.drawString("Re-open Setup & Horizon Rhythm anytime from Me → '…'", x + 36, y + 766)
    }

    fun drawSettledMeAfterWizardPhone(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        selfIdentity: MirrorIdentityDescriptor,
    ) {
        drawWizardFrame(
            g,
            x,
            y,
            w,
            h,
            "6 · Settled 'Me' After Dissolve + Zero-LLM Chat Override",
            -1,
            "",
        )

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 42)
        g.drawString("Me", x + 40, y + 78)

        val avX = x + w - 208
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillOval(avX, y + 34, 52, 52)
        SpatialStudioProofGraphics.drawMirrorScene(
            g = g,
            identity = selfIdentity,
            x = (avX + 3).toDouble(),
            y = (y + 37).toDouble(),
            width = 46.0,
            height = 46.0,
            framing = MirrorFraming.PORTRAIT,
            includeBackdrop = true,
        )
        g.color = Color(0xD9, 0x5B, 0x5B)
        g.stroke = BasicStroke(1.8f)
        g.drawOval(avX, y + 34, 52, 52)

        for (idx in 0..1) {
            val bx = avX + 64 + idx * 62
            g.color = SpatialStudioProofGraphics.SURFACE
            g.fillOval(bx, y + 34, 52, 52)
            g.color = SpatialStudioProofGraphics.SEPARATOR
            g.drawOval(bx, y + 34, 52, 52)
            if (idx == 0) {
                SpatialStudioProofGraphics.drawWarmMoodGlyph(g, 5, bx + 26, y + 60)
            } else {
                g.color = SpatialStudioProofGraphics.INK
                for (d in -1..1) g.fillOval(bx + 23 + d * 8, y + 57, 5, 5)
            }
        }

        val parsed =
            MeZeroLlmOverrideParser.parse(
                rawText = "working from a cafe in Park Slope today",
                nowMs = 1_766_651_400_000L,
            )
        val chipLabel = parsed?.summaryLabel ?: "Williamsburg · Studio"
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x + 40, y + 104, 296, 44, 44, 44)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.3f)
        g.drawRoundRect(x + 40, y + 104, 296, 44, 44, 44)
        drawPinGlyph(g, x + 64, y + 126, Color(0xD9, 0x5B, 0x5B))
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.BOLD, 16)
        g.drawString(chipLabel, x + 84, y + 132)

        var ey = y + 190
        val entries =
            listOf(
                Triple("08:40", "Sketched ceramic glazes before heading across Brooklyn.", false),
                Triple("11:15", "working from a cafe in Park Slope today", false),
                Triple(
                    "11:15",
                    "Horizon updated · ${parsed?.summaryLabel ?: "Park Slope · Cafe"}",
                    true,
                ),
            )
        for ((time, body, isReceipt) in entries) {
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.BOLD, 13)
            g.drawString("DEC", x + 44, ey + 16)
            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("Serif", Font.BOLD, 24)
            g.drawString("26", x + 46, ey + 44)
            g.color = SpatialStudioProofGraphics.SEPARATOR
            g.fillRect(x + 92, ey, 2, 86)

            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 15)
            g.drawString(time, x + 114, ey + 18)
            if (isReceipt) {
                drawCheckCircleGlyph(g, x + 124, ey + 48, Color(0xC2, 0x41, 0x41))
                g.color = SpatialStudioProofGraphics.SECONDARY
                g.font = Font("SansSerif", Font.BOLD, 18)
                g.drawString(body, x + 146, ey + 55)
            } else {
                g.color = SpatialStudioProofGraphics.INK
                g.font = Font("Serif", Font.PLAIN, 22)
                g.drawString(body, x + 114, ey + 54)
            }
            ey += 126
        }

        val compY = y + h - 94
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x + 32, compY, w - 64, 64, 56, 56)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.4f)
        g.drawRoundRect(x + 32, compY, w - 64, 64, 56, 56)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 18)
        g.drawString("Write a note or adjust Vipi…", x + 98, compY + 39)
        g.color = Color(0xC2, 0x41, 0x41)
        g.fillOval(x + w - 88, compY + 10, 44, 44)
        g.color = Color.WHITE
        g.stroke = BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val cxUp = x + w - 66
        val cyUp = compY + 32
        g.drawLine(cxUp, cyUp + 8, cxUp, cyUp - 8)
        g.drawLine(cxUp, cyUp - 8, cxUp - 6, cyUp - 2)
        g.drawLine(cxUp, cyUp - 8, cxUp + 6, cyUp - 2)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.stroke = BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawRoundRect(x + 54, compY + 23, 18, 18, 4, 4)
        g.drawLine(x + 58, compY + 32, x + 62, compY + 36)
        g.drawLine(x + 62, compY + 36, x + 68, compY + 28)
    }

    fun drawStudioBuildingOverlay(
        g: Graphics2D,
        buildingId: String,
        centerX: Double,
        baselineY: Double,
        targetWidthPx: Double,
        nightGlow: Float,
    ) {
        val pack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1
        val bld = pack.byId(buildingId) ?: return
        val sc = targetWidthPx / bld.viewBoxW.coerceAtLeast(1f).toDouble()
        val bg = g.create() as Graphics2D
        try {
            bg.translate(centerX - bld.viewBoxW * sc * 0.5, baselineY - pack.groundY * sc)
            bg.scale(sc, sc)
            for (p in bld.primitives) SpatialStudioProofGraphics.drawPackPrimAwt(bg, p, 1f)
            if (nightGlow > 0.01f) {
                for (p in bld.litPrimitives) {
                    SpatialStudioProofGraphics.drawPackPrimAwt(bg, p, nightGlow)
                }
            }
        } finally {
            bg.dispose()
        }
    }

    fun drawTactilePill(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        label: String,
        selected: Boolean,
        filled: Boolean = false,
    ) {
        g.color =
            when {
                filled -> Color(0xC2, 0x41, 0x41)
                selected -> Color(0xD9, 0x5B, 0x5B, 38)
                else -> SpatialStudioProofGraphics.SURFACE
            }
        g.fillRoundRect(x, y, w, h, h, h)
        g.color =
            if (selected || filled) Color(0xC2, 0x41, 0x41)
            else SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(if (selected) 1.8f else 1.2f)
        g.drawRoundRect(x, y, w, h, h, h)

        g.color =
            when {
                filled -> Color(0xFA, 0xF7, 0xF2)
                selected -> SpatialStudioProofGraphics.INK
                else -> SpatialStudioProofGraphics.SECONDARY
            }
        g.font = Font("SansSerif", if (selected || filled) Font.BOLD else Font.PLAIN, 15)
        val fm = g.fontMetrics
        g.drawString(
            label,
            x + (w - fm.stringWidth(label)) / 2,
            y + (h + fm.ascent - fm.descent) / 2,
        )
    }

    fun drawToggleSwitch(g: Graphics2D, x: Int, y: Int, checked: Boolean) {
        g.color = if (checked) Color(0xD9, 0x5B, 0x5B) else SpatialStudioProofGraphics.SEPARATOR
        g.fillRoundRect(x, y, 56, 32, 32, 32)
        g.color = SpatialStudioProofGraphics.SURFACE
        val knobX = if (checked) x + 28 else x + 4
        g.fillOval(knobX, y + 4, 24, 24)
    }

    fun drawLockGlyph(g: Graphics2D, cx: Int, cy: Int, color: Color) {
        g.color = color
        g.stroke = BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawArc(cx - 11, cy - 18, 22, 20, 0, 180)
        g.fillRoundRect(cx - 15, cy - 6, 30, 24, 8, 8)
    }

    fun drawCheckCircleGlyph(g: Graphics2D, cx: Int, cy: Int, color: Color) {
        g.color = color
        g.fillOval(cx - 11, cy - 11, 22, 22)
        g.color = Color.WHITE
        g.stroke = BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val p =
            Path2D.Float().apply {
                moveTo(cx - 5f, cy.toFloat())
                lineTo(cx - 1f, cy + 4f)
                lineTo(cx + 6f, cy - 4f)
            }
        g.draw(p)
    }

    fun drawLeftArrowGlyph(g: Graphics2D, cx: Int, cy: Int, color: Color) {
        g.color = color
        g.stroke = BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawLine(cx + 7, cy, cx - 7, cy)
        g.drawLine(cx - 7, cy, cx - 1, cy - 6)
        g.drawLine(cx - 7, cy, cx - 1, cy + 6)
    }

    fun drawSearchGlyph(g: Graphics2D, cx: Int, cy: Int, color: Color) {
        g.color = color
        g.stroke = BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawOval(cx - 8, cy - 8, 13, 13)
        g.drawLine(cx + 3, cy + 3, cx + 9, cy + 9)
    }

    fun drawPinGlyph(g: Graphics2D, cx: Int, cy: Int, color: Color) {
        g.color = color
        g.fillOval(cx - 7, cy - 9, 14, 14)
        val p =
            Path2D.Float().apply {
                moveTo(cx - 6f, cy.toFloat())
                lineTo(cx + 6f, cy.toFloat())
                lineTo(cx.toFloat(), cy + 10f)
                closePath()
            }
        g.fill(p)
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillOval(cx - 3, cy - 5, 6, 6)
    }
}
