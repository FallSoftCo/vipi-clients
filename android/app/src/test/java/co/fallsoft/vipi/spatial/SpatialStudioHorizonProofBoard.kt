package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastsDeckEngine
import co.fallsoft.vipi.broadcasts.BroadcastsLocalState
import co.fallsoft.vipi.broadcasts.DailyRitualContextualMoment
import co.fallsoft.vipi.broadcasts.DailyRitualMomentKind
import co.fallsoft.vipi.broadcasts.DailyRitualMomentPolicy
import co.fallsoft.vipi.broadcasts.DailyRitualProceduralCatalog
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.horizon.HorizonBroadcastBubbleItem
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * High-resolution (`2680×2040`) UX evaluation proof board renderer for:
 * 1. **Floor `0` Chat Floor** with low sight-line `v6.2` Horizon strip + **contextual Daily Ritual
 *    strip nestled right below the Horizon and above the chat list** + Archived Chats at bottom,
 * 2. **Floor `+0.5` Unfolded Multi-Timezone Living Horizon** (`v6.2` biomes + physical seam
 *    connectors + strolling `36×38` Mirror friends + horizontally scrollable in-space Broadcast
 *    postcards anchored to live Mirror portraits).
 */
internal object SpatialStudioHorizonProofBoard {
    private data class SampleChatRow(
        val name: String,
        val preview: String,
        val time: String,
        val slot: Int,
        val unread: Int = 0,
    )

    fun renderFloorPlus05LivingHorizonProof(outFile: File) {
        val w = 2680
        val h = 2040
        val (img, g) = SpatialStudioProofGraphics.newBoard(w, h)
        SpatialStudioProofGraphics.drawBoardTitle(
            g = g,
            title =
                "Floor 0 Contextual Daily Rituals & Floor +0.5 Unfolded Multi-Timezone Living Horizon",
            subtitle =
                "Low sight-line Horizon strip + contextual Daily Ritual strip above chats (Morning & Evening) · Seamless multi-timezone v6.2 panorama + in-space Broadcast postcards",
            width = w,
        )

        val peers =
            listOf(
                HorizonPeerPresence(
                    peerId = "maya",
                    displayName = "Maya Lin",
                    zone = HorizonPresenceZone.CAFE,
                    isWalkieReady = true,
                    avatarSlot = 0,
                ),
                HorizonPeerPresence(
                    peerId = "kenji",
                    displayName = "Kenji Sato",
                    zone = HorizonPresenceZone.PARK,
                    avatarSlot = 3,
                ),
                HorizonPeerPresence(
                    peerId = "sofia",
                    displayName = "Sofia Alvarez",
                    zone = HorizonPresenceZone.STUDY,
                    isWalkieReady = true,
                    avatarSlot = 2,
                ),
                HorizonPeerPresence(
                    peerId = "omar",
                    displayName = "Omar Haddad",
                    zone = HorizonPresenceZone.HOME,
                    avatarSlot = 1,
                ),
            )
        val broadcasts =
            listOf(
                HorizonBroadcastBubbleItem("maya", "Maya Lin", 0, true),
                HorizonBroadcastBubbleItem("kenji", "Kenji Sato", 3, true),
                HorizonBroadcastBubbleItem("sofia", "Sofia Alvarez", 2, false),
            )
        val snippets =
            mapOf(
                "maya" to "Cardamom buns on the pier…",
                "kenji" to "Udon by the canal lanterns…",
                "sofia" to "Reading in the conservatory",
            )

        val morningNowMs = 1_766_650_500_000L // 2026-12-25T08:15:00Z
        val nightNowMs = 1_766_695_500_000L // 2026-12-25T20:45:00Z
        val morningMoment = buildEvaluatedRitualMoment(morningNowMs, GreetingRitualKind.MORNING)
        val nightMoment = buildEvaluatedRitualMoment(nightNowMs, GreetingRitualKind.GOODNIGHT)

        // Screen 1A: Floor 0 Morning Sunrise Window
        drawFloor0PhoneScreen(
            g = g,
            x = 68,
            y = 152,
            caption = "1A · Floor 0 Chat Floor — Morning Sunrise (08:15 · Williamsburg)",
            placeId = "us/ny/nyc/brooklyn/williamsburg",
            minuteOfDay = 8 * 60 + 15,
            peers = peers.take(3),
            moment = morningMoment,
        )

        // Screen 1B: Floor 0 Evening Lantern Window
        drawFloor0PhoneScreen(
            g = g,
            x = 892,
            y = 152,
            caption = "1B · Floor 0 Chat Floor — Evening Lanterns (20:45 · Park Slope)",
            placeId = "us/nyc/brooklyn/park_slope",
            minuteOfDay = 20 * 60 + 45,
            peers = peers.take(3),
            moment = nightMoment,
        )

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.ITALIC, 16)
        g.drawString(
            "Outside sunrise/twilight/transit moments (or once sent, dismissed, or scrolled >= 72pt), DailyRitualMomentPolicy hides the strip so Floor 0 stays completely calm.",
            68,
            1994,
        )

        // Right Column: Screen 2A — Unfolded Multi-Timezone Blended v6.2 Panorama
        val rx = 1716
        val rwPt = 456f
        val rPxPerPt = 2.0f
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 24)
        g.drawString(
            "2A · Floor +0.5 Unfolded Multi-Timezone Horizon (expand = 1.0)",
            rx,
            176,
        )
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 16)
        g.drawString(
            "Williamsburg (17:45) ↔ Lauterbrunnen (23:45) ↔ Marrakech · Physical seam connectors + in-space Broadcasts",
            rx,
            202,
        )
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            g = g,
            xPx = rx,
            yPx = 216,
            viewportWidthPt = rwPt,
            uiState =
                LivingHorizonUiState(
                    expandFraction = 1f,
                    fullFillHeightDp = 540f,
                    localMinuteOfDay = 17 * 60 + 45,
                    peers = peers,
                    broadcastItems = broadcasts,
                    broadcastSnippetsBySender = snippets,
                    placeId = "us/ny/nyc/brooklyn/williamsburg",
                    peerPlaceIds =
                        listOf(
                            "ch/bernese_oberland/lauterbrunnen",
                            "ma/marrakech/medina/jemaa",
                        ),
                ),
            pxPerPt = rPxPerPt,
            cornerRadiusPx = 34.0,
        )

        // Right Column Bottom: Screen 2B — 54/54 Studio Building Geo-Atlas Fallback (Sydney)
        val b2Y = 1352
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 23)
        g.drawString(
            "2B · 54/54 Studio Building Geo-Atlas Fallback (au/sydney · Dusk 19:30)",
            rx,
            b2Y,
        )
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 16)
        g.drawString(
            "Sydney Sail Opera + Harbor Warehouses + strolling 36×38 Mirror friends + Routine Lamp",
            rx,
            b2Y + 25,
        )
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            g = g,
            xPx = rx,
            yPx = b2Y + 40,
            viewportWidthPt = rwPt,
            uiState =
                LivingHorizonUiState(
                    expandFraction = 1f,
                    fullFillHeightDp = 284f,
                    localMinuteOfDay = 19 * 60 + 30,
                    peers = peers.take(3),
                    broadcastItems = broadcasts.take(2),
                    broadcastSnippetsBySender = snippets,
                    placeId = "au/sydney",
                ),
            pxPerPt = rPxPerPt,
            cornerRadiusPx = 32.0,
        )

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun buildEvaluatedRitualMoment(
        nowMs: Long,
        kind: GreetingRitualKind,
    ): DailyRitualContextualMoment {
        val sofiaId = "55555555-5555-4555-8555-555555555555"
        val kenjiId = "44444444-4444-4444-8444-444444444444"
        val mayaId = "33333333-3333-4333-8333-333333333333"
        val recs =
            if (kind == GreetingRitualKind.MORNING) {
                listOf(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId = mayaId,
                        senderDisplayName = "Maya Lin",
                        envelope =
                            BroadcastInnerEnvelope(
                                broadcastId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                                sentAtMs = nowMs - 1_800_000L,
                                expiresAtMs = nowMs + 12 * 3_600_000L,
                                audienceSubsetId = "circle.close",
                                keyEpoch = 1,
                                content =
                                    BroadcastInnerContent.GreetingRitual(
                                        ritualKind = GreetingRitualKind.MORNING,
                                        sceneId = "sunrise_bloom",
                                        note = "Morning sun!",
                                    ),
                            ),
                        receivedAtMs = nowMs - 1_700_000L,
                    ),
                    DecryptedBroadcastRecord(
                        authenticatedSenderId = kenjiId,
                        senderDisplayName = "Kenji Sato",
                        envelope =
                            BroadcastInnerEnvelope(
                                broadcastId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd",
                                sentAtMs = nowMs - 1_200_000L,
                                expiresAtMs = nowMs + 12 * 3_600_000L,
                                audienceSubsetId = "circle.close",
                                keyEpoch = 1,
                                content =
                                    BroadcastInnerContent.GreetingRitual(
                                        ritualKind = GreetingRitualKind.GOODNIGHT,
                                        sceneId = "paper_lanterns",
                                        note = "Goodnight from Kyoto!",
                                    ),
                            ),
                        receivedAtMs = nowMs - 1_100_000L,
                    ),
                )
            } else {
                listOf(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId = sofiaId,
                        senderDisplayName = "Sofia Alvarez",
                        envelope =
                            BroadcastInnerEnvelope(
                                broadcastId = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
                                sentAtMs = nowMs - 900_000L,
                                expiresAtMs = nowMs + 12 * 3_600_000L,
                                audienceSubsetId = "circle.close",
                                keyEpoch = 1,
                                content =
                                    BroadcastInnerContent.GreetingRitual(
                                        ritualKind = GreetingRitualKind.GOODNIGHT,
                                        sceneId = "paper_lanterns",
                                        note = "Buenas noches!",
                                    ),
                            ),
                        receivedAtMs = nowMs - 800_000L,
                    ),
                    DecryptedBroadcastRecord(
                        authenticatedSenderId = kenjiId,
                        senderDisplayName = "Kenji Sato",
                        envelope =
                            BroadcastInnerEnvelope(
                                broadcastId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
                                sentAtMs = nowMs - 600_000L,
                                expiresAtMs = nowMs + 12 * 3_600_000L,
                                audienceSubsetId = "circle.close",
                                keyEpoch = 1,
                                content =
                                    BroadcastInnerContent.GreetingRitual(
                                        ritualKind = GreetingRitualKind.MORNING,
                                        sceneId = "sunrise_bloom",
                                        note = "Ohayo from Tokyo!",
                                    ),
                            ),
                        receivedAtMs = nowMs - 500_000L,
                    ),
                )
            }
        val state =
            BroadcastsLocalState()
                .withPeerTimezone(sofiaId, "Europe/Madrid", nowMs)
                .withPeerTimezone(kenjiId, "Asia/Tokyo", nowMs)
        val deck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records = recs,
                nowMs = nowMs,
                localZoneId = "UTC",
                peerTimezoneHints = state.peerTimezoneHints,
                selfUserId = "11111111-1111-4111-8111-111111111111",
            )
        return requireNotNull(
            DailyRitualMomentPolicy.evaluate(nowMs = nowMs, localZoneId = "UTC", deck = deck)
        )
    }

    private fun drawFloor0PhoneScreen(
        g: Graphics2D,
        x: Int,
        y: Int,
        caption: String,
        placeId: String,
        minuteOfDay: Int,
        peers: List<HorizonPeerPresence>,
        moment: DailyRitualContextualMoment,
    ) {
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString(caption, x, y + 24)

        val pxPerPt = 2.0f
        val phoneW = (390f * pxPerPt).roundToInt()
        val phoneH = (844f * pxPerPt).roundToInt()
        val py = y + 42
        SpatialStudioProofGraphics.drawPhoneCardShell(
            g,
            x,
            py,
            phoneW,
            phoneH,
            SpatialStudioProofGraphics.PARCHMENT,
        )

        val cg = g.create() as Graphics2D
        try {
            cg.clip(
                RoundRectangle2D.Double(
                    x.toDouble(),
                    py.toDouble(),
                    phoneW.toDouble(),
                    phoneH.toDouble(),
                    38.0,
                    38.0,
                )
            )
            // 1. Low sight-line Floor 0 Living Horizon strip (390×116pt, expand = 0.0)
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = cg,
                xPx = x,
                yPx = py,
                viewportWidthPt = 390f,
                uiState =
                    LivingHorizonUiState(
                        expandFraction = 0f,
                        fullFillHeightDp = 540f,
                        localMinuteOfDay = minuteOfDay,
                        peers = peers,
                        placeId = placeId,
                    ),
                pxPerPt = pxPerPt,
                cornerRadiusPx = 0.0,
            )

            // 2. Whisper-quiet Floor 0 Contextual Daily Ritual Strip directly below Horizon
            val horizonHPx = (116f * pxPerPt).roundToInt()
            val stripH = drawContextualRitualStripAwt(cg, x, py + horizonHPx, phoneW, moment)

            // 3. Clean Floor 0 Chat List below the ritual strip + Archived at bottom
            val rows =
                listOf(
                    SampleChatRow(
                        "Maya Lin",
                        "Cardamom buns on the pier before sunset?",
                        "17:42",
                        0,
                        2,
                    ),
                    SampleChatRow(
                        "Kenji Sato",
                        "Sent a voice note from Kamo River · 0:18",
                        "16:18",
                        3,
                        0,
                    ),
                    SampleChatRow(
                        "Sofia Alvarez",
                        "¡Qué luz tan bonita en el invernadero hoy!",
                        "15:04",
                        2,
                        1,
                    ),
                    SampleChatRow(
                        "Omar Haddad",
                        "Bringing mint tea & records at eight",
                        "13:50",
                        1,
                        0,
                    ),
                    SampleChatRow(
                        "Brooklyn Studio",
                        "Noor: Saturday ceramics kiln opens at 10",
                        "Yesterday",
                        6,
                        0,
                    ),
                    SampleChatRow(
                        "Lukas Meyer",
                        "Snow just dusted the Lauterbrunnen valley",
                        "Thu",
                        8,
                        0,
                    ),
                )
            var rowY = py + horizonHPx + stripH + 14
            rows.forEachIndexed { idx, row ->
                drawChatRowAwt(cg, x + 28, rowY, phoneW - 56, row)
                rowY += 156
                if (idx < rows.lastIndex) {
                    cg.color = SpatialStudioProofGraphics.SEPARATOR
                    cg.fillRect(x + 124, rowY - 14, phoneW - 152, 1)
                }
            }

            // Archived Chats row cleanly at the bottom of the chat list
            val archY = py + phoneH - 256
            cg.color = SpatialStudioProofGraphics.SUBDUED
            cg.fillRoundRect(x + 28, archY, phoneW - 56, 74, 24, 24)
            cg.color = SpatialStudioProofGraphics.SECONDARY
            cg.font = Font("SansSerif", Font.BOLD, 24)
            cg.drawString("Archived", x + 56, archY + 46)
            val badge = "3"
            val bw = cg.fontMetrics.stringWidth(badge) + 28
            cg.color = Color(53, 34, 51, 24)
            cg.fillRoundRect(x + phoneW - 56 - bw, archY + 17, bw, 40, 20, 20)
            cg.color = SpatialStudioProofGraphics.SECONDARY
            cg.drawString(badge, x + phoneW - 56 - bw + 14, archY + 45)

            // Bottom Universal Omnibar (`Me` · Search/Ask · `[ ⊞ ]`)
            drawUniversalOmnibarAwt(cg, x + 24, py + phoneH - 146, phoneW - 48)
        } finally {
            cg.dispose()
        }
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, py, phoneW, phoneH, 38, 38)
    }

    private fun drawContextualRitualStripAwt(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        moment: DailyRitualContextualMoment,
    ): Int {
        val h = 108
        val isNight = moment.kind == DailyRitualMomentKind.GOODNIGHT_LANTERN
        g.paint =
            if (isNight) {
                GradientPaint(
                    x.toFloat(),
                    y.toFloat(),
                    Color(0x24, 0x1B, 0x2C),
                    (x + w).toFloat(),
                    y.toFloat(),
                    Color(0x36, 0x27, 0x3D),
                )
            } else {
                GradientPaint(
                    x.toFloat(),
                    y.toFloat(),
                    Color(0xFD, 0xF2, 0xE4),
                    (x + w).toFloat(),
                    y.toFloat(),
                    Color(0xF9, 0xE6, 0xD4),
                )
            }
        g.fillRect(x, y, w, h)

        val spec =
            DailyRitualProceduralCatalog.resolve(
                moment.sceneId,
                moment.ritualKind ?: GreetingRitualKind.MORNING,
            )
        val thumbS = 72
        val tx = x + 28
        val ty = y + (h - thumbS) / 2
        val tg = g.create() as Graphics2D
        tg.clip(
            RoundRectangle2D.Float(
                tx.toFloat(),
                ty.toFloat(),
                thumbS.toFloat(),
                thumbS.toFloat(),
                22f,
                22f,
            )
        )
        tg.paint =
            GradientPaint(
                tx.toFloat(),
                ty.toFloat(),
                SpatialStudioProofGraphics.argbColor(spec.skyTopArgb),
                tx.toFloat(),
                (ty + thumbS).toFloat(),
                SpatialStudioProofGraphics.argbColor(spec.skyHorizonArgb),
            )
        tg.fillRect(tx, ty, thumbS, thumbS)
        tg.color = SpatialStudioProofGraphics.argbColor(spec.accentPrimaryArgb)
        if (isNight) {
            tg.fillRoundRect(tx + 16, ty + 20, 16, 24, 8, 8)
            tg.fillRoundRect(tx + 40, ty + 14, 16, 24, 8, 8)
        } else {
            tg.fill(Ellipse2D.Float(tx + 18f, ty + 18f, 36f, 36f))
        }
        tg.dispose()

        val cta = if (isNight) "Goodnight" else "Good morning"
        g.font = Font("SansSerif", Font.BOLD, 20)
        val ctaW = g.fontMetrics.stringWidth(cta) + 38
        val ctaH = 58
        val ctaX = x + w - 74 - ctaW
        val ctaY = y + (h - ctaH) / 2

        val ink = if (isNight) Color(0xFD, 0xF3, 0xE6) else Color(0x23, 0x17, 0x20)
        val sub = if (isNight) Color(0xD7, 0xC4, 0xCF) else Color(0x6B, 0x53, 0x5E)
        val prompt =
            if (moment.peerSenderNames.isNotEmpty()) {
                val names = moment.peerSenderNames.joinToString(", ")
                if (isNight) "$names lit a goodnight lantern" else "$names shared morning warmth"
            } else {
                if (isNight) "Light a quiet evening lantern" else "Good morning to your circle"
            }
        g.color = ink
        g.font = Font("Serif", Font.BOLD, 20)
        g.drawString(
            prompt,
            tx + thumbS + 16,
            y + (if (moment.abroadClockLabel != null) 45 else 61),
        )
        moment.abroadClockLabel?.let { clock ->
            g.color = sub
            g.font = Font("SansSerif", Font.PLAIN, 17)
            g.drawString("Cross-timezone · $clock", tx + thumbS + 16, y + 75)
        }

        g.color = if (isNight) Color(0xF2, 0xB5, 0x62) else Color(0xC2, 0x4D, 0x3C)
        g.fillRoundRect(ctaX, ctaY, ctaW, ctaH, 58, 58)
        g.color = if (isNight) Color(0x1F, 0x16, 0x24) else Color(0xFF, 0xFC, 0xF7)
        g.font = Font("SansSerif", Font.BOLD, 20)
        g.drawString(cta, ctaX + 19, ctaY + 36)

        g.color = sub
        g.font = Font("SansSerif", Font.PLAIN, 28)
        g.drawString("×", x + w - 48, y + 64)

        g.color = if (isNight) Color(242, 181, 98, 68) else Color(59, 36, 48, 30)
        g.fillRect(x, y + h - 2, w, 2)
        return h
    }

    private fun drawChatRowAwt(g: Graphics2D, x: Int, y: Int, w: Int, row: SampleChatRow) {
        val ens = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(row.slot)
        SpatialStudioProofGraphics.drawMirrorScene(
            g = g,
            identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = ens.speciesId,
                    parts = ens.parts,
                ),
            x = x.toDouble(),
            y = (y + 12).toDouble(),
            width = 84.0,
            height = 84.0,
            framing = MirrorFraming.PORTRAIT,
            includeBackdrop = true,
        )
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 27)
        g.drawString(row.name, x + 104, y + 44)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 21)
        g.drawString(row.time, x + w - g.fontMetrics.stringWidth(row.time), y + 42)
        g.font = Font("SansSerif", Font.PLAIN, 23)
        g.drawString(row.preview, x + 104, y + 84)
        if (row.unread > 0) {
            g.color = SpatialStudioProofGraphics.ACTION
            g.fillOval(x + w - 42, y + 58, 38, 38)
            g.color = SpatialStudioProofGraphics.ON_ACTION
            g.font = Font("SansSerif", Font.BOLD, 20)
            g.drawString(row.unread.toString(), x + w - 29, y + 84)
        }
    }

    private fun drawUniversalOmnibarAwt(g: Graphics2D, x: Int, y: Int, w: Int) {
        val h = 98
        g.color = Color(36, 22, 32, 22)
        g.fillRoundRect(x + 2, y + 6, w, h, 98, 98)
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x, y, w, h, 98, 98)
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.6f)
        g.drawRoundRect(x, y, w, h, 98, 98)

        g.color = SpatialStudioProofGraphics.SUBDUED
        g.fillRoundRect(x + 14, y + 14, 108, 70, 70, 70)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 26)
        g.drawString("Me", x + 48, y + 58)

        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 23)
        g.drawString("Search chats, notes, or jump…", x + 144, y + 57)

        val bx = x + w - 84
        val by = y + 14
        g.color = SpatialStudioProofGraphics.SUBDUED
        g.fillOval(bx, by, 70, 70)
        g.color = SpatialStudioProofGraphics.INK
        g.stroke = BasicStroke(2.2f)
        g.drawRoundRect(bx + 21, by + 21, 12, 12, 4, 4)
        g.drawRoundRect(bx + 37, by + 21, 12, 12, 4, 4)
        g.drawRoundRect(bx + 21, by + 37, 12, 12, 4, 4)
        g.drawRoundRect(bx + 37, by + 37, 12, 12, 4, 4)

        val gesturePath =
            Path2D.Float().apply {
                moveTo(x + w * 0.34f, y + h + 24f)
                lineTo(x + w * 0.66f, y + h + 24f)
            }
        g.color = Color(53, 34, 51, 72)
        g.stroke = BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(gesturePath)
    }
}
