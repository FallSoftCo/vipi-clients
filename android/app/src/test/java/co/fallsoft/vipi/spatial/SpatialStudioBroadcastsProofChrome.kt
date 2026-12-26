package co.fallsoft.vipi.spatial

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.geom.Path2D
import kotlin.math.roundToInt

/** Shared spatial chrome & envelope helpers for JVM UX evaluation proof renderers. */
internal object SpatialStudioBroadcastsProofChrome {
    data class DockContact(
        val id: String,
        val firstName: String,
        val slot: Int,
        val fresh: Boolean,
    )

    fun drawFloatingTopChromeAwt(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        placeBadge: String,
    ) {
        val bx = x + 28
        val by = y + 26
        g.color = Color(0xFF, 0xFC, 0xF7, 230)
        g.fillOval(bx, by, 76, 76)
        g.color = Color(36, 23, 32, 38)
        g.stroke = BasicStroke(1.5f)
        g.drawOval(bx, by, 76, 76)
        g.color = Color(0x22, 0x15, 0x1E)
        g.font = Font("SansSerif", Font.BOLD, 34)
        g.drawString("⌄", bx + 25, by + 48)

        g.font = Font("Serif", Font.BOLD, 23)
        val pw = g.fontMetrics.stringWidth(placeBadge) + 44
        val px = x + w - 28 - pw
        g.color = Color(0xFF, 0xFC, 0xF7, 224)
        g.fillRoundRect(px, by + 8, pw, 60, 60, 60)
        g.color = Color(36, 23, 32, 34)
        g.drawRoundRect(px, by + 8, pw, 60, 60, 60)
        g.color = Color(0x22, 0x15, 0x1E)
        g.drawString(placeBadge, px + 22, by + 46)
    }

    fun drawPointerBeamAndSpeechTail(
        g: Graphics2D,
        screenX: Int,
        screenW: Int,
        cardTopY: Int,
        anchorXFrac: Float,
    ) {
        val ax = (screenX + screenW * anchorXFrac.coerceIn(0.16f, 0.84f)).roundToInt()
        val beamTop = cardTopY - 82
        g.paint =
            GradientPaint(
                ax.toFloat(),
                beamTop.toFloat(),
                Color(0xFF, 0xE6, 0xB8, 36),
                ax.toFloat(),
                (cardTopY - 16).toFloat(),
                Color(0xFF, 0xFD, 0xF9, 230),
            )
        g.stroke =
            BasicStroke(
                4.2f,
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
                1f,
                floatArrayOf(9f, 9f),
                0f,
            )
        g.drawLine(ax, beamTop, ax, cardTopY - 18)
        g.color = Color(0xFF, 0xE5, 0xA8, 225)
        g.fillOval(ax - 8, beamTop - 8, 16, 16)

        val tail =
            Path2D.Float().apply {
                moveTo(ax - 22f, (cardTopY + 2).toFloat())
                lineTo(ax.toFloat(), (cardTopY - 22).toFloat())
                lineTo(ax + 22f, (cardTopY + 2).toFloat())
                closePath()
            }
        g.color = Color(0xFF, 0xFD, 0xF9)
        g.fill(tail)
    }

    fun drawBottomContactToolbarAwt(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        contacts: List<DockContact>,
        focusedPeerId: String?,
        composerOpen: Boolean,
    ) {
        val h = 98
        g.color = Color(18, 11, 16, 62)
        g.fillRoundRect(x + 2, y + 7, w, h, 98, 98)
        g.color = Color(0xFF, 0xFD, 0xF9, 244)
        g.fillRoundRect(x, y, w, h, 98, 98)
        g.color = Color(36, 23, 32, 36)
        g.stroke = BasicStroke(1.5f)
        g.drawRoundRect(x, y, w, h, 98, 98)

        var cx = x + 16
        for (c in contacts) {
            val active = !composerOpen && c.id == focusedPeerId
            if (active) {
                g.font = Font("SansSerif", Font.BOLD, 21)
                val pillW = 74 + g.fontMetrics.stringWidth(c.firstName) + 32
                g.color = Color(0xFA, 0xE3, 0xD5)
                g.fillRoundRect(cx, y + 12, pillW, 74, 74, 74)
                g.color = Color(0xC2, 0x4D, 0x3C)
                g.stroke = BasicStroke(2.4f)
                g.drawRoundRect(cx, y + 12, pillW, 74, 74, 74)
                SpatialStudioProofGraphics.drawPortraitSlot(g, c.slot, cx + 6, y + 18, 62)
                g.color = Color(0x22, 0x15, 0x1E)
                g.drawString(c.firstName, cx + 78, y + 57)
                cx += pillW + 12
            } else {
                if (c.fresh) {
                    g.color = Color(0xE8, 0x7A, 0x56, 175)
                    g.stroke = BasicStroke(2.2f)
                    g.drawOval(cx - 2, y + 14, 70, 70)
                }
                SpatialStudioProofGraphics.drawPortraitSlot(g, c.slot, cx, y + 16, 66)
                cx += 80
            }
        }

        val ctaLabel = if (composerOpen) "Close" else "+ Post"
        g.font = Font("SansSerif", Font.BOLD, 22)
        val btnW = g.fontMetrics.stringWidth(ctaLabel) + 46
        val bx = x + w - 14 - btnW
        g.color = if (composerOpen) Color(0x36, 0x26, 0x31) else Color(0xC2, 0x4D, 0x3C)
        g.fillRoundRect(bx, y + 14, btnW, 70, 70, 70)
        g.color = Color(0xFF, 0xFC, 0xF7)
        g.drawString(ctaLabel, bx + 23, y + 57)
    }

    fun drawEnvelopePebbleAwt(g: Graphics2D, cx: Float, cy: Float, pxPerPt: Float) {
        val ink = SpatialStudioProofGraphics.INK
        val w = (40f * pxPerPt).roundToInt()
        val h = (27f * pxPerPt).roundToInt()
        val eg = g.create() as Graphics2D
        try {
            eg.translate(cx.toDouble(), cy.toDouble())
            eg.rotate(Math.toRadians(-6.0))
            eg.color = Color(24, 16, 24, 48)
            eg.fillOval(-w / 2 + 4, h / 2 - 4, w - 8, 9)
            eg.color = Color(0xFF, 0xFB, 0xF3)
            eg.fillRoundRect(-w / 2, -h / 2, w, h, 14, 14)
            eg.color = Color(ink.red, ink.green, ink.blue, 86)
            eg.stroke = BasicStroke(1.6f * pxPerPt, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            eg.drawRoundRect(-w / 2, -h / 2, w, h, 14, 14)
            val flap =
                Path2D.Float().apply {
                    moveTo(-w * 0.38f, -h * 0.30f)
                    lineTo(0f, h * 0.08f)
                    lineTo(w * 0.38f, -h * 0.30f)
                }
            eg.draw(flap)
            val sr = (4.2f * pxPerPt).roundToInt()
            eg.color = SpatialStudioProofGraphics.ACTION
            eg.fillOval(-sr, (h * 0.08f).roundToInt() - sr, sr * 2, sr * 2)
            eg.color = Color(0xFF, 0xE5, 0xA3, 190)
            eg.fillOval(-sr / 2, (h * 0.08f).roundToInt() - sr / 2, sr, sr)
        } finally {
            eg.dispose()
        }
    }
}
