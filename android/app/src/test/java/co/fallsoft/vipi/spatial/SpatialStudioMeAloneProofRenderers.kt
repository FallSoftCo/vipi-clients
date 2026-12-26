package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorViewAngle
import co.fallsoft.vipi.spatial.SpatialStudioProofGraphics.drawPhoneCardShell
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.geom.Arc2D
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Center `"Me"` (Apple Journal + Insight Timer editorial date-margin) and Trailing `Alone Time`
 * (Waking Up + TIDE twilight lunar ring dial) phone renderers for the Floor `-1` UX proof board.
 */
internal object SpatialStudioMeAloneProofRenderers {
    fun drawCenterMePhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        val paper = Color(0xFA, 0xF7, 0xF2)
        drawPhoneCardShell(g, x, y, w, h, paper)
        val pad = 30

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 44)
        g.drawString("Me", x + pad, y + 66)

        val btnSize = 56
        val btnGap = 14
        val moreX = x + w - pad - btnSize
        val moonX = moreX - btnGap - btnSize
        val faceX = moonX - btnGap - btnSize
        val btnY = y + 22

        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillOval(faceX, btnY, btnSize, btnSize)
        SpatialStudioProofGraphics.drawMirrorScene(
            g = g,
            identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = "red_fox",
                    parts = mapOf("glasses" to "glasses_round", "headwear" to "beret_guava"),
                ),
            x = (faceX + 3).toDouble(),
            y = (btnY + 3).toDouble(),
            width = (btnSize - 6).toDouble(),
            height = (btnSize - 6).toDouble(),
            framing = MirrorFraming.PORTRAIT,
            viewAngle = MirrorViewAngle.FRONT,
            includeBackdrop = true,
        )
        g.color = Color(0xD9, 0x5B, 0x5B, 145)
        g.stroke = BasicStroke(2.2f)
        g.drawOval(faceX, btnY, btnSize, btnSize)

        drawEditorialTopCircle(g, moonX, btnY, btnSize) { cx, cy ->
            val outer = Area(Ellipse2D.Double((cx - 9).toDouble(), (cy - 9).toDouble(), 18.0, 18.0))
            val cutout =
                Area(Ellipse2D.Double((cx - 3).toDouble(), (cy - 11).toDouble(), 16.0, 16.0))
            outer.subtract(cutout)
            g.color = SpatialStudioProofGraphics.INK
            g.fill(outer)
        }

        drawEditorialTopCircle(g, moreX, btnY, btnSize) { cx, cy ->
            g.color = SpatialStudioProofGraphics.INK
            for (dx in listOf(-8, 0, 8)) {
                g.fillOval(cx + dx - 2, cy - 2, 5, 5)
            }
        }

        var curY = y + 132
        curY =
            drawEditorialJournalEntry(
                g = g,
                x = x + pad,
                y = curY,
                month = "DEC",
                day = "25",
                time = "18:20",
                lines =
                    listOf(
                        "Golden light on the Williamsburg pier",
                        "before dinner with Maya and Kenji.",
                        "Picked up a roll of Portra 400.",
                    ),
            )

        curY += 38
        curY =
            drawEditorialChecklistEntry(
                g = g,
                x = x + pad,
                y = curY,
                month = "DEC",
                day = "25",
                time = "19:05",
                items =
                    listOf(
                        true to "Pack 35mm film camera & sketchbook",
                        false to "Cardamom buns on Bedford Ave",
                        false to "Send Goodnight lantern to Tokyo",
                    ),
            )

        curY += 38
        drawEditorialJournalEntry(
            g = g,
            x = x + pad,
            y = curY,
            month = "DEC",
            day = "24",
            time = "21:40",
            lines =
                listOf(
                    "Chamomile tea and twenty quiet pages",
                    "of short stories before sleep.",
                ),
        )

        val compH = 74
        val compY = y + h - compH - 26
        g.color = Color(28, 25, 23, 18)
        g.fillRoundRect(x + 22, compY + 4, w - 44, compH, compH, compH)
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x + 22, compY, w - 44, compH, compH, compH)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.3f)
        g.drawRoundRect(x + 22, compY, w - 44, compH, compH, compH)

        val chkCx = x + 22 + 38
        val chkCy = compY + compH / 2
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.stroke = BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawRoundRect(chkCx - 11, chkCy - 11, 22, 22, 6, 6)
        g.drawLine(chkCx - 5, chkCy, chkCx - 1, chkCy + 4)
        g.drawLine(chkCx - 1, chkCy + 4, chkCx + 6, chkCy - 4)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 18)
        g.drawString("Write a note or adjust Vipi…", x + 22 + 76, compY + 44)

        val sendSize = 54
        val sendX = x + w - 22 - 10 - sendSize
        val sendY = compY + (compH - sendSize) / 2
        g.color = Color(0xC2, 0x41, 0x41)
        g.fillOval(sendX, sendY, sendSize, sendSize)
        g.color = SpatialStudioProofGraphics.ON_ACTION
        g.stroke = BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val scx = sendX + sendSize / 2
        val scy = sendY + sendSize / 2
        g.drawLine(scx, scy + 9, scx, scy - 9)
        g.drawLine(scx - 7, scy - 2, scx, scy - 9)
        g.drawLine(scx + 7, scy - 2, scx, scy - 9)
    }

    fun drawTrailingAloneTimePhone(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawPhoneCardShell(g, x, y, w, h, Color(0x1D, 0x18, 0x2C))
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
            cg.paint =
                LinearGradientPaint(
                    x.toFloat(),
                    y.toFloat(),
                    x.toFloat(),
                    (y + h).toFloat(),
                    floatArrayOf(0f, 0.46f, 0.82f, 1f),
                    arrayOf(
                        Color(0x1D, 0x18, 0x2C),
                        Color(0x30, 0x26, 0x46),
                        Color(0x4E, 0x37, 0x55),
                        Color(0x6B, 0x48, 0x5D),
                    ),
                )
            cg.fillRect(x, y, w, h)

            val twilightInk = Color(0xFF, 0xF6, 0xEC)
            val twilightSecondary = Color(0xD9, 0xCB, 0xD8)
            val lunarGold = Color(0xF5, 0xD1, 0xA2)

            cg.color = Color(0xF5, 0xD1, 0xA2, 92)
            for ((fx, fy) in
                listOf(
                    0.18 to 0.14,
                    0.76 to 0.12,
                    0.84 to 0.24,
                    0.14 to 0.31,
                    0.64 to 0.19,
                )) {
                cg.fillOval((x + w * fx).roundToInt(), (y + h * fy).roundToInt(), 4, 4)
            }

            val bx = x + 28
            val by = y + 26
            cg.color = Color(255, 255, 255, 32)
            cg.fillOval(bx, by, 56, 56)
            cg.color = Color(255, 255, 255, 58)
            cg.stroke = BasicStroke(1.5f)
            cg.drawOval(bx, by, 56, 56)
            cg.color = twilightInk
            cg.stroke = BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            val bcx = bx + 28
            val bcy = by + 28
            cg.drawLine(bcx + 8, bcy, bcx - 8, bcy)
            cg.drawLine(bcx - 2, bcy - 7, bcx - 8, bcy)
            cg.drawLine(bcx - 2, bcy + 7, bcx - 8, bcy)

            val dialCx = x + w / 2
            val dialCy = y + h / 2 - 64
            val radius = 176
            cg.paint =
                RadialGradientPaint(
                    dialCx.toFloat(),
                    dialCy.toFloat(),
                    (radius * 1.25f),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xF5, 0xD1, 0xA2, 74), Color(0xF5, 0xD1, 0xA2, 0)),
                )
            cg.fillOval(
                (dialCx - radius * 1.25).roundToInt(),
                (dialCy - radius * 1.25).roundToInt(),
                (radius * 2.5).roundToInt(),
                (radius * 2.5).roundToInt(),
            )

            cg.color = Color(255, 255, 255, 42)
            cg.stroke = BasicStroke(3.2f)
            cg.drawOval(dialCx - radius, dialCy - radius, radius * 2, radius * 2)

            val sweepDeg = 165.0
            cg.color = lunarGold
            cg.stroke = BasicStroke(4.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            cg.draw(
                Arc2D.Double(
                    (dialCx - radius).toDouble(),
                    (dialCy - radius).toDouble(),
                    (radius * 2).toDouble(),
                    (radius * 2).toDouble(),
                    90.0,
                    -sweepDeg,
                    Arc2D.OPEN,
                )
            )

            val rad = Math.toRadians(sweepDeg - 90.0)
            val knobX = (dialCx + cos(rad) * radius).roundToInt()
            val knobY = (dialCy + sin(rad) * radius).roundToInt()
            cg.color = Color(0xF5, 0xD1, 0xA2, 92)
            cg.fillOval(knobX - 20, knobY - 20, 40, 40)
            cg.color = twilightInk
            cg.fillOval(knobX - 10, knobY - 10, 20, 20)

            cg.color = twilightInk
            cg.font = Font("SansSerif", Font.PLAIN, 76)
            val timeStr = "45:00"
            cg.drawString(timeStr, dialCx - cg.fontMetrics.stringWidth(timeStr) / 2, dialCy + 20)

            cg.color = twilightSecondary
            cg.font = Font("SansSerif", Font.PLAIN, 19)
            val sub = "45m"
            cg.drawString(sub, dialCx - cg.fontMetrics.stringWidth(sub) / 2, dialCy + 58)

            val ctaW = 224
            val ctaH = 68
            val ctaX = dialCx - ctaW / 2
            val ctaY = dialCy + radius + 54
            cg.color = lunarGold
            cg.fillRoundRect(ctaX, ctaY, ctaW, ctaH, ctaH, ctaH)
            cg.color = Color(0x22, 0x1A, 0x30)
            cg.font = Font("SansSerif", Font.BOLD, 22)
            val beginStr = "Begin"
            cg.drawString(
                beginStr,
                ctaX + (ctaW - cg.fontMetrics.stringWidth(beginStr)) / 2,
                ctaY + 42,
            )

            val botY = y + h - 46
            cg.color = twilightSecondary
            cg.font = Font("SansSerif", Font.PLAIN, 18)
            cg.drawString("Allow through · 1", x + 36, botY)
            val rightTrigger = "Quiet ideas"
            cg.drawString(rightTrigger, x + w - 36 - cg.fontMetrics.stringWidth(rightTrigger), botY)
        } finally {
            cg.dispose()
        }
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, y, w, h, 38, 38)
    }

    private fun drawEditorialTopCircle(
        g: Graphics2D,
        x: Int,
        y: Int,
        size: Int,
        drawIcon: (Int, Int) -> Unit,
    ) {
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillOval(x, y, size, size)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.4f)
        g.drawOval(x, y, size, size)
        drawIcon(x + size / 2, y + size / 2)
    }

    private fun drawEditorialJournalEntry(
        g: Graphics2D,
        x: Int,
        y: Int,
        month: String,
        day: String,
        time: String,
        lines: List<String>,
    ): Int {
        val bodyH = 34 + lines.size * 34
        drawDateMarginColumn(g, x, y, month, day, bodyH)

        val contentX = x + 84
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 15)
        g.drawString(time, contentX, y + 18)

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.PLAIN, 23)
        lines.forEachIndexed { idx, line ->
            g.drawString(line, contentX, y + 54 + idx * 34)
        }
        return y + bodyH + 16
    }

    private fun drawEditorialChecklistEntry(
        g: Graphics2D,
        x: Int,
        y: Int,
        month: String,
        day: String,
        time: String,
        items: List<Pair<Boolean, String>>,
    ): Int {
        val bodyH = 34 + items.size * 50
        drawDateMarginColumn(g, x, y, month, day, bodyH)

        val contentX = x + 84
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 15)
        g.drawString(time, contentX, y + 18)

        items.forEachIndexed { idx, (checked, text) ->
            val ry = y + 56 + idx * 50
            g.color = if (checked) Color(0xD9, 0x5B, 0x5B) else SpatialStudioProofGraphics.SECONDARY
            g.stroke = BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.drawRoundRect(contentX, ry - 20, 24, 24, 7, 7)
            if (checked) {
                g.fillRoundRect(contentX, ry - 20, 24, 24, 7, 7)
                g.color = SpatialStudioProofGraphics.ON_ACTION
                g.drawLine(contentX + 6, ry - 8, contentX + 10, ry - 4)
                g.drawLine(contentX + 10, ry - 4, contentX + 18, ry - 13)
            }
            g.color =
                if (checked) SpatialStudioProofGraphics.SECONDARY
                else SpatialStudioProofGraphics.INK
            g.font = Font("Serif", Font.PLAIN, 22)
            g.drawString(text, contentX + 38, ry)
            if (checked) {
                val tw = g.fontMetrics.stringWidth(text)
                g.stroke = BasicStroke(1.4f)
                g.drawLine(contentX + 38, ry - 7, contentX + 38 + tw, ry - 7)
            }
        }
        return y + bodyH + 12
    }

    private fun drawDateMarginColumn(
        g: Graphics2D,
        x: Int,
        y: Int,
        month: String,
        day: String,
        height: Int,
    ) {
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.BOLD, 13)
        val mw = g.fontMetrics.stringWidth(month)
        g.drawString(month, x + 52 - mw, y + 16)

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 27)
        val dw = g.fontMetrics.stringWidth(day)
        g.drawString(day, x + 52 - dw, y + 46)

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + 66, y + 2, 2, height)
    }
}
