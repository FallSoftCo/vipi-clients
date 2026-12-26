package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.chat.WalkieMorphingCircleVisualState
import co.fallsoft.vipi.chat.WalkieSwipeRowMath
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.ExpressCaptureMode
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * High-resolution (`2720×1980`) UX evaluation proof board renderer for Floor `0` Inline Walkie PTT
 * (`48–132dp`) + Zero-Reflow Floating `172dp` Morphing-Circle Video Circle (`>= 132dp`, `<= 15s`)
 * expanding directly from the row's circular avatar anchor (`ΔY = 0dp` on every neighboring chat
 * row!).
 */
internal object SpatialStudioWalkieVideoCircleProofBoard {
    private data class ProofChatThread(
        val id: String,
        val name: String,
        val preview: String,
        val time: String,
        val slot: Int,
        val unread: Int = 0,
    )

    private val sampleThreads =
        listOf(
            ProofChatThread(
                "maya",
                "Maya Lin",
                "Cardamom buns on the pier before sunset?",
                "17:42",
                0,
                2,
            ),
            ProofChatThread(
                "kenji",
                "Kenji Sato",
                "Sent a voice postcard from Gion canal",
                "17:18",
                3,
                0,
            ),
            ProofChatThread(
                "sofia",
                "Sofia Alvarez",
                "Reading in the conservatory — join later",
                "16:05",
                2,
                0,
            ),
            ProofChatThread(
                "omar",
                "Omar Haddad",
                "Mint tea on the rooftop terrace tonight",
                "15:11",
                1,
                1,
            ),
        )

    private val selfCameraIdentity =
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

    fun renderWalkieVideoCircleProof(outFile: File) {
        val boardW = 2720
        val boardH = 1980
        val (img, g) = SpatialStudioProofGraphics.newBoard(boardW, boardH)

        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 38)
        g.drawString(
            "Floor 0 — Inline Walkie PTT Pulsing Avatar Ring & Zero-Reflow 172dp Morphing Video Circle",
            68,
            64,
        )
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 19)
        g.drawString(
            "1 · Resting Chat List (0dp)  →  2 · Short Pull (76dp) Inline Waveform + Live Audio-Level Avatar Pulse  →  3 · Deep Pull (152dp) Floating 172dp Video Circle (15s Arc + '→ Maya' Badge, ZERO Vertical Reflow!)",
            68,
            98,
        )

        val phoneW = 790
        val phoneH = 1664
        val pxPerPt = 2.0f
        val xs = intArrayOf(68, 965, 1862)
        val topY = 172

        // Dashed horizontal alignment guide lines across all 3 phones proving 0dp vertical reflow!
        val listStartYPx = topY + 286
        val rowHeightPx = 156
        g.color = Color(0x87, 0x38, 0x52, 68)
        g.stroke =
            BasicStroke(
                1.5f,
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
                1f,
                floatArrayOf(8f, 8f),
                0f,
            )
        for (idx in 0..sampleThreads.size) {
            val guideY = listStartYPx + idx * rowHeightPx
            g.drawLine(xs[0], guideY, xs[2] + phoneW, guideY)
        }

        drawFloor0SwipePhone(
            g = g,
            x = xs[0],
            y = topY,
            w = phoneW,
            h = phoneH,
            pxPerPt = pxPerPt,
            caption = "1 · Resting Chat List (IDLE · 0dp)",
            phase = ChatRowSwipePhase.IDLE,
            logicalOffsetDp = 0,
            activeMode = null,
            elapsedMs = 0L,
        )

        drawFloor0SwipePhone(
            g = g,
            x = xs[1],
            y = topY,
            w = phoneW,
            h = phoneH,
            pxPerPt = pxPerPt,
            caption = "2 · Short Pull (76dp · Walkie PTT + Avatar Pulse)",
            phase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
            logicalOffsetDp = 76,
            activeMode = ExpressCaptureMode.WALKIE_PTT,
            elapsedMs = 4_200L,
        )

        drawFloor0SwipePhone(
            g = g,
            x = xs[2],
            y = topY,
            w = phoneW,
            h = phoneH,
            pxPerPt = pxPerPt,
            caption = "3 · Deep Pull (152dp · 172dp Morphing Video Circle)",
            phase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
            logicalOffsetDp = 152,
            activeMode = ExpressCaptureMode.VIDEO_CIRCLE,
            elapsedMs = 6_000L,
        )

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.ITALIC, 17)
        g.drawString(
            "Dashed baseline guides verify ΔY = 0dp across Kenji Sato, Sofia Alvarez, and Omar Haddad rows during 172dp Video Circle expansion; sliding back < 88dp shrinks smoothly into Maya's avatar circle and cancels.",
            68,
            1916,
        )

        g.dispose()
        outFile.parentFile?.mkdirs()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawFloor0SwipePhone(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        pxPerPt: Float,
        caption: String,
        phase: ChatRowSwipePhase,
        logicalOffsetDp: Int,
        activeMode: ExpressCaptureMode?,
        elapsedMs: Long,
    ) {
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString(caption, x + 6, y - 16)

        g.color = Color(40, 24, 34, 24)
        g.fillRoundRect(x + 4, y + 8, w, h, 56, 56)
        g.color = SpatialStudioProofGraphics.PARCHMENT
        g.fillRoundRect(x, y, w, h, 56, 56)
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(2f)
        g.drawRoundRect(x, y, w, h, 56, 56)

        // Low sight-line v6.2 Williamsburg Horizon strip at top of Floor 0
        val peers =
            sampleThreads.take(3).map {
                HorizonPeerPresence(
                    peerId = it.id,
                    displayName = it.name,
                    zone = HorizonPresenceZone.CAFE,
                    avatarSlot = it.slot,
                )
            }
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            g = g,
            xPx = x + 16,
            yPx = y + 18,
            viewportWidthPt = (w - 32) / pxPerPt,
            uiState =
                LivingHorizonUiState(
                    expandFraction = 0.0f,
                    fullFillHeightDp = 540f,
                    localMinuteOfDay = 17 * 60 + 42,
                    showInSpaceBroadcastStrip = false,
                    placeId = "us/nyc/brooklyn/williamsburg",
                    peers = peers,
                ),
            pxPerPt = pxPerPt,
            cornerRadiusPx = 38.0,
        )

        val listStartY = y + 286
        val rowH = 156
        var activeMorphOverlay: Pair<WalkieMorphingCircleVisualState, Int>? = null

        sampleThreads.forEachIndexed { idx, thread ->
            val ry = listStartY + idx * rowH
            val isTarget = idx == 0
            val rowPhase = if (isTarget) phase else ChatRowSwipePhase.IDLE
            val rowOffsetDp = if (isTarget) logicalOffsetDp else 0
            val rowMode = if (isTarget) activeMode else null
            val visual =
                WalkieSwipeRowMath.computeMorphingVisualState(
                    phase = rowPhase,
                    logicalOffsetDp = rowOffsetDp,
                    activeMode = rowMode,
                    audioLevel = 0.82f,
                    elapsedMs = elapsedMs,
                    reduceMotion = false,
                    displayName = thread.name,
                )

            drawSingleChatRow(
                g = g,
                x = x + 16,
                y = ry,
                w = w - 32,
                h = rowH,
                pxPerPt = pxPerPt,
                thread = thread,
                phase = rowPhase,
                logicalOffsetDp = rowOffsetDp,
                elapsedMs = elapsedMs,
                visual = visual,
            )

            if (visual.showMorphingVideoCircle) {
                activeMorphOverlay = visual to ry
            }
        }

        // Render floating 172dp morphing Video Circle overlay ABOVE neighboring rows (0dp reflow!)
        val overlayPair = activeMorphOverlay
        if (overlayPair != null && activeMode != null) {
            val (visual, targetRowY) = overlayPair
            drawFloatingMorphingVideoCircle(
                g = g,
                phoneInnerX = x + 16,
                rowY = targetRowY,
                rowH = rowH,
                pxPerPt = pxPerPt,
                visual = visual,
                elapsedMs = elapsedMs,
            )
        }

        // Bottom Universal Omnibar
        val omniY = y + h - 122
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x + 28, omniY, w - 56, 88, 44, 44)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.5f)
        g.drawRoundRect(x + 28, omniY, w - 56, 88, 44, 44)
        g.color = Color(0xF9, 0xE2, 0xDC)
        g.fillRoundRect(x + 42, omniY + 16, 86, 56, 28, 28)
        g.color = SpatialStudioProofGraphics.ACTION
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString("Me", x + 68, omniY + 52)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 19)
        g.drawString("Search chats, notes, or jump…", x + 150, omniY + 51)
    }

    private fun drawSingleChatRow(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        pxPerPt: Float,
        thread: ProofChatThread,
        phase: ChatRowSwipePhase,
        logicalOffsetDp: Int,
        elapsedMs: Long,
        visual: WalkieMorphingCircleVisualState,
    ) {
        val cg = g.create() as Graphics2D
        try {
            cg.clipRect(x, y, w, h)
            val shiftPx = (logicalOffsetDp * pxPerPt).roundToInt()

            if (shiftPx > 0) {
                cg.color =
                    if (phase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE) Color(0xF5, 0xE4, 0xDC)
                    else Color(0xF8, 0xE8, 0xDF)
                cg.fillRoundRect(x, y + 6, w, h - 12, 28, 28)

                if (phase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT) {
                    val countdown =
                        WalkieSwipeRowMath.computeCountdown(
                            ExpressCaptureMode.WALKIE_PTT,
                            startedAtMs = 0L,
                            nowMs = elapsedMs,
                        )
                    val bars = WalkieSwipeRowMath.computeWaveformBars(elapsedMs, 0.82f, false)
                    val wfX = x + 24
                    val wfW = 104
                    val wfH = 44
                    val wfY = y + (h - wfH) / 2
                    val step = wfW.toFloat() / bars.size
                    cg.color = SpatialStudioProofGraphics.ACTION
                    cg.stroke = BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    bars.forEachIndexed { bIdx, amp ->
                        val bh = (wfH * amp).roundToInt().coerceAtLeast(8)
                        val bx = (wfX + bIdx * step + step * 0.5f).roundToInt()
                        val by = wfY + (wfH - bh) / 2
                        cg.drawLine(bx, by, bx, by + bh)
                    }
                    cg.font = Font("Monospaced", Font.BOLD, 21)
                    cg.drawString(countdown.formattedElapsed, x + 26, y + h - 16)
                }
            }

            // Foreground slid row card
            val fgX = x + shiftPx
            if (shiftPx > 0) {
                cg.color = SpatialStudioProofGraphics.SURFACE
                cg.fillRoundRect(fgX, y + 4, w, h - 8, 28, 28)
            }

            val avD = (WalkieSwipeRowMath.AVATAR_RESTING_DIAMETER_DP * pxPerPt).roundToInt()
            val avX = fgX + (16f * pxPerPt).roundToInt()
            val avY = y + (h - avD) / 2

            // Warm live audio-level pulse ring around the row's circular avatar during Walkie PTT!
            if (visual.showWalkieAvatarPulse) {
                val cx = avX + avD * 0.5
                val cy = avY + avD * 0.5
                val rOuter = (avD * 0.5) * (visual.avatarPulseScale * 1.12)
                val rMid = (avD * 0.5) * (1.0 + (visual.avatarPulseScale * 1.12 - 1.0) * 0.55)
                cg.color = Color(0xC2, 0x41, 0x41, 56)
                cg.fill(Ellipse2D.Double(cx - rOuter, cy - rOuter, rOuter * 2, rOuter * 2))
                cg.color = Color(0xC2, 0x41, 0x41, 224)
                cg.stroke = BasicStroke(4.5f)
                cg.draw(Ellipse2D.Double(cx - rOuter, cy - rOuter, rOuter * 2, rOuter * 2))
                cg.color = Color(0xD9, 0x5B, 0x5B, 180)
                cg.stroke = BasicStroke(2.6f)
                cg.draw(Ellipse2D.Double(cx - rMid, cy - rMid, rMid * 2, rMid * 2))
            }

            if (!visual.showMorphingVideoCircle) {
                val ens = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(thread.slot)
                SpatialStudioProofGraphics.drawMirrorScene(
                    g = cg,
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = ens.speciesId,
                            parts = ens.parts,
                        ),
                    x = avX.toDouble(),
                    y = avY.toDouble(),
                    width = avD.toDouble(),
                    height = avD.toDouble(),
                    framing = MirrorFraming.PORTRAIT,
                    includeBackdrop = true,
                )
                cg.color = SpatialStudioProofGraphics.SEPARATOR
                cg.stroke = BasicStroke(1.6f)
                cg.drawOval(avX, avY, avD, avD)
            }

            val tx = avX + avD + 26
            cg.color = SpatialStudioProofGraphics.INK
            cg.font = Font("SansSerif", Font.BOLD, 24)
            cg.drawString(thread.name, tx, y + 64)

            cg.color = SpatialStudioProofGraphics.SECONDARY
            cg.font = Font("SansSerif", Font.PLAIN, 19)
            cg.drawString(thread.preview, tx, y + 104)

            cg.font = Font("SansSerif", Font.PLAIN, 16)
            cg.drawString(thread.time, fgX + w - 82, y + 62)

            if (thread.unread > 0) {
                cg.color = SpatialStudioProofGraphics.ACTION
                cg.fillOval(fgX + w - 66, y + 84, 30, 30)
                cg.color = SpatialStudioProofGraphics.ON_ACTION
                cg.font = Font("SansSerif", Font.BOLD, 15)
                cg.drawString(thread.unread.toString(), fgX + w - 56, y + 105)
            }

            cg.color = Color(221, 206, 197, 130)
            cg.fillRect(x + 24, y + h - 2, w - 48, 1)
        } finally {
            cg.dispose()
        }
    }

    private fun drawFloatingMorphingVideoCircle(
        g: Graphics2D,
        phoneInnerX: Int,
        rowY: Int,
        rowH: Int,
        pxPerPt: Float,
        visual: WalkieMorphingCircleVisualState,
        elapsedMs: Long,
    ) {
        val countdown =
            WalkieSwipeRowMath.computeCountdown(
                mode = ExpressCaptureMode.VIDEO_CIRCLE,
                startedAtMs = 0L,
                nowMs = elapsedMs,
            )
        val diameterPx = (visual.circleDiameterDp * pxPerPt).roundToInt()
        val centerX = phoneInnerX + (visual.anchorCenterXDp * pxPerPt).roundToInt()
        val centerY = rowY + rowH / 2
        val leftX = centerX - diameterPx / 2
        val topY = centerY - diameterPx / 2

        // Soft floating elevation shadow (zero vertical list shift — floats cleanly over Kenji's
        // row!)
        g.color = Color(28, 16, 24, 52)
        g.fillOval(leftX + 4, topY + 12, diameterPx, diameterPx)

        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillOval(leftX, topY, diameterPx, diameterPx)

        val innerInset = 12
        val innerD = diameterPx - innerInset * 2
        val innerX = leftX + innerInset
        val innerY = topY + innerInset

        val lensG = g.create() as Graphics2D
        try {
            lensG.clip(
                Ellipse2D.Double(
                    innerX.toDouble(),
                    innerY.toDouble(),
                    innerD.toDouble(),
                    innerD.toDouble(),
                )
            )
            lensG.paint =
                RadialGradientPaint(
                    centerX.toFloat(),
                    (centerY - 18).toFloat(),
                    (innerD * 0.65f).coerceAtLeast(10f),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xFB, 0xDF, 0xD1), Color(0xE8, 0xC5, 0xB8)),
                )
            lensG.fillRect(innerX, innerY, innerD, innerD)

            // Live 1:1 circular camera preview (user's live look inside the Video Circle lens!)
            SpatialStudioProofGraphics.drawMirrorScene(
                g = lensG,
                identity = selfCameraIdentity,
                x = (innerX + 12).toDouble(),
                y = (innerY + 22).toDouble(),
                width = (innerD - 24).toDouble(),
                height = (innerD - 14).toDouble(),
                framing = MirrorFraming.PORTRAIT,
                includeBackdrop = false,
            )
        } finally {
            lensG.dispose()
        }

        // Top elapsed timer pill inside ring
        val timerW = 92
        val timerH = 34
        val timerX = centerX - timerW / 2
        val timerY = topY + 22
        g.color = Color(255, 253, 248, 236)
        g.fillRoundRect(timerX, timerY, timerW, timerH, 34, 34)
        g.color = Color(0xC2, 0x41, 0x41)
        g.fillOval(timerX + 12, timerY + 12, 10, 10)
        g.font = Font("Monospaced", Font.BOLD, 18)
        g.drawString(countdown.formattedElapsed, timerX + 28, timerY + 23)

        // Crisp 15s radial progress arc around 172dp circle!
        val arcInset = 4.0
        val arcD = diameterPx - arcInset * 2
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Ellipse2D.Double(leftX + arcInset, topY + arcInset, arcD, arcD))

        g.color = Color(0xC2, 0x41, 0x41)
        g.stroke = BasicStroke(7.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val sweep = -360.0 * countdown.progressFraction.toDouble()
        g.draw(
            Arc2D.Double(
                leftX + arcInset,
                topY + arcInset,
                arcD,
                arcD,
                90.0,
                sweep,
                Arc2D.OPEN,
            )
        )

        // Compact recipient badge ('-> Maya' + mini recipient avatar) tucked cleanly at bottom
        // edge!
        val badgeW = 166
        val badgeH = 48
        val badgeX = centerX - badgeW / 2
        val badgeY = topY + diameterPx - 28
        g.color = Color(28, 16, 24, 38)
        g.fillRoundRect(badgeX + 2, badgeY + 4, badgeW, badgeH, 48, 48)
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(badgeX, badgeY, badgeW, badgeH, 48, 48)
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.stroke = BasicStroke(1.6f)
        g.drawRoundRect(badgeX, badgeY, badgeW, badgeH, 48, 48)

        val miniD = 34
        val mayaEns = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(0)
        SpatialStudioProofGraphics.drawMirrorScene(
            g = g,
            identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = mayaEns.speciesId,
                    parts = mayaEns.parts,
                ),
            x = (badgeX + 8).toDouble(),
            y = (badgeY + 7).toDouble(),
            width = miniD.toDouble(),
            height = miniD.toDouble(),
            framing = MirrorFraming.PORTRAIT,
            includeBackdrop = true,
        )
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 20)
        g.drawString("→ ${visual.recipientFirstName}", badgeX + 50, badgeY + 31)
    }
}
