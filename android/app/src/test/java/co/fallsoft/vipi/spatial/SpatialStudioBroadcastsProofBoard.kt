package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.broadcasts.BroadcastCodecResult
import co.fallsoft.vipi.broadcasts.BroadcastDeckCard
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastsDeckEngine
import co.fallsoft.vipi.broadcasts.BroadcastsInnerCodec
import co.fallsoft.vipi.broadcasts.BroadcastsLocalState
import co.fallsoft.vipi.broadcasts.DailyRitualMomentPolicy
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.spatial.SpatialStudioBroadcastsProofChrome.DockContact
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.geom.RoundRectangle2D
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * High-resolution (`2680×2020`) UX evaluation proof board renderer for **Floor `+1` Full-View
 * Broadcasts Over the Full-Screen Living Horizon**:
 * 1. **Golden-Hour Contact Spotlight (`Maya Lin · Williamsburg · 17:45`)** — spotlighted `#01 Red
 *    Fox` character on the street linked by an upward alabaster speech-tail & luminous pointer beam
 *    to her warm serif Postcard Moment + tactile reactions + private 1:1 reply + floating bottom
 *    contact avatar toolbar,
 * 2. **Horizontal Contact Focus Switch (`Kenji Sato · Marrakech / Kyoto Night · 22:15`)** —
 *    spotlight & speech-tail shift to Kenji on the lantern-lit Night Horizon with his warm sunset
 *    Voice Postcard (`0:18` waveform + `> 13:1` italic Serif whisper),
 * 3. **Joyful `+ Post` Floating Postcard Sheet Over Park Slope Dusk Horizon** — warm 2-mode
 *    composer (`Postcard Note` · `Voice Postcard`, zero Daily Ritual clutter!) floating over the
 *    live streetscape.
 */
internal object SpatialStudioBroadcastsProofBoard {
    fun renderFloorPlus1BroadcastsProof(outFile: File) {
        val w = 2680
        val h = 2020
        val (img, g) = SpatialStudioProofGraphics.newBoard(w, h)
        SpatialStudioProofGraphics.drawBoardTitle(
            g = g,
            title =
                "Floor +1 · Full-View Broadcasts Over the Full-Screen Living Horizon — Warm Postcards & Contact-Docked Toolbar",
            subtitle =
                "Full-screen live Living Horizon behind thumb-height contact toolbar · Spotlighted street character tethered via speech-tail to >13:1 warm Serif postcard · Daily Rituals moved to Floor 0",
            width = w,
        )

        val nowMs = 1_766_684_700_000L // 17:45 UTC
        val mayaId = "33333333-3333-4333-8333-333333333333"
        val kenjiId = "44444444-4444-4444-8444-444444444444"
        val sofiaId = "55555555-5555-4555-8555-555555555555"
        val omarId = "66666666-6666-4666-8666-666666666666"
        val selfId = "11111111-1111-4111-8111-111111111111"

        val momentRec =
            DecryptedBroadcastRecord(
                authenticatedSenderId = mayaId,
                senderDisplayName = "Maya Lin",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                        sentAtMs = nowMs - 5_400_000L,
                        expiresAtMs = nowMs + 18 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content =
                            BroadcastInnerContent.CircleMoment(
                                mediaBlobId = "99999999-9999-4999-8999-999999999999",
                                mediaSha256 = "a".repeat(64),
                                mimeType = "image/jpeg",
                                widthPx = 1440,
                                heightPx = 1080,
                                caption =
                                    "Golden light on the Williamsburg pier — cardamom buns before sunset.",
                                thumbnailRef = "pier_sunset.jpg",
                            ),
                    ),
                receivedAtMs = nowMs - 3_600_000L,
            )
        val voiceRec =
            DecryptedBroadcastRecord(
                authenticatedSenderId = kenjiId,
                senderDisplayName = "Kenji Sato",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                        sentAtMs = nowMs - 3_600_000L,
                        expiresAtMs = nowMs + 19 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content =
                            BroadcastInnerContent.VoicePostcard(
                                mediaBlobId = "88888888-8888-4888-8888-888888888888",
                                mediaSha256 = "b".repeat(64),
                                mimeType = "audio/ogg",
                                durationMs = 18_000L,
                                waveformSamples =
                                    listOf(
                                        26,
                                        44,
                                        72,
                                        88,
                                        74,
                                        52,
                                        64,
                                        94,
                                        82,
                                        60,
                                        40,
                                        56,
                                        80,
                                        96,
                                        68,
                                        48,
                                        62,
                                        76,
                                        54,
                                        36,
                                    ),
                                transcriptHint =
                                    "Late-night udon by the canal — rain tapping on the paper lanterns.",
                            ),
                    ),
                receivedAtMs = nowMs - 3_200_000L,
            )
        val statusRec =
            DecryptedBroadcastRecord(
                authenticatedSenderId = sofiaId,
                senderDisplayName = "Sofia Alvarez",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
                        sentAtMs = nowMs - 2_400_000L,
                        expiresAtMs = nowMs + 20 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content =
                            BroadcastInnerContent.StatusNote(
                                text =
                                    BroadcastsInnerCodec.truncateStatusNote(
                                        "Quiet afternoon reading in the warm conservatory"
                                    ),
                                moodEmoji = "🍵",
                            ),
                    ),
                receivedAtMs = nowMs - 2_300_000L,
            )
        val ritualRec =
            DecryptedBroadcastRecord(
                authenticatedSenderId = sofiaId,
                senderDisplayName = "Sofia Alvarez",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd",
                        sentAtMs = nowMs - 1_800_000L,
                        expiresAtMs = nowMs + 12 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content =
                            BroadcastInnerContent.GreetingRitual(
                                GreetingRitualKind.GOODNIGHT,
                                "paper_lanterns",
                                "Goodnight!",
                            ),
                    ),
                receivedAtMs = nowMs - 1_700_000L,
            )

        val deck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records = listOf(momentRec, voiceRec, statusRec, ritualRec),
                nowMs = nowMs,
                localZoneId = "UTC",
                peerTimezoneHints = BroadcastsLocalState().peerTimezoneHints,
                selfUserId = selfId,
            )
        // Verify DailyRitualMomentPolicy strips RitualClusterCard completely from Floor +1!
        val floor1Cards = DailyRitualMomentPolicy.floor1BroadcastCards(deck)
        check(floor1Cards.none { it is BroadcastDeckCard.RitualClusterCard })

        val dmReply =
            (BroadcastsDeckEngine.buildPrivateDmReplyStub(
                    momentRec,
                    selfId,
                    "Save me a cardamom bun — walking over!",
                    nowMs,
                ) as BroadcastCodecResult.Ok)
                .value

        val peers =
            listOf(
                HorizonPeerPresence(
                    mayaId,
                    "Maya Lin",
                    HorizonPresenceZone.CAFE,
                    isWalkieReady = true,
                    avatarSlot = 0,
                ),
                HorizonPeerPresence(
                    kenjiId,
                    "Kenji Sato",
                    HorizonPresenceZone.PARK,
                    avatarSlot = 3,
                ),
                HorizonPeerPresence(
                    sofiaId,
                    "Sofia Alvarez",
                    HorizonPresenceZone.STUDY,
                    isWalkieReady = true,
                    avatarSlot = 2,
                ),
                HorizonPeerPresence(
                    omarId,
                    "Omar Haddad",
                    HorizonPresenceZone.HOME,
                    avatarSlot = 1,
                ),
            )
        val contacts =
            listOf(
                DockContact(mayaId, "Maya", 0, true),
                DockContact(kenjiId, "Kenji", 3, true),
                DockContact(sofiaId, "Sofia", 2, false),
                DockContact(omarId, "Omar", 1, true),
            )

        // Screen 1: Golden-Hour Contact Spotlight (Maya Lin · Williamsburg · 17:45)
        drawFloor1PhoneScreen(
            g = g,
            x = 68,
            y = 154,
            caption = "1 · Golden-Hour Spotlight & Tether (Maya · Williamsburg 17:45)",
            placeId = "us/ny/nyc/brooklyn/williamsburg",
            placeBadge = "Williamsburg · 17:45",
            minuteOfDay = 17 * 60 + 45,
            peers = peers,
            focusedPeerId = mayaId,
            contacts = contacts,
            composerOpen = false,
        ) { cg, sx, sy, sw, sh, anchorXFrac ->
            val cardH = 668
            val cardY = sy + sh - 134 - cardH - 18
            SpatialStudioBroadcastsProofChrome.drawPointerBeamAndSpeechTail(
                cg,
                sx,
                sw,
                cardY,
                anchorXFrac,
            )
            drawWarmTetheredMomentCard(
                g = cg,
                x = sx + 28,
                y = cardY,
                w = sw - 56,
                h = cardH,
                rec = momentRec,
                subtitle = "Williamsburg · 17:45 · 18h left",
                replyText = dmReply.replyText,
                replySent = true,
            )
        }

        // Screen 2: Horizontal Focus Switch (Kenji Sato · Marrakech / Kyoto Night · 22:15)
        drawFloor1PhoneScreen(
            g = g,
            x = 940,
            y = 154,
            caption = "2 · Contact Switch Over Night Horizon (Kenji · Voice Postcard 22:15)",
            placeId = "ma/marrakech/medina/jemaa",
            placeBadge = "Jemaa Lanterns · 22:15",
            minuteOfDay = 22 * 60 + 15,
            peers = peers,
            focusedPeerId = kenjiId,
            contacts = contacts,
            composerOpen = false,
        ) { cg, sx, sy, sw, sh, anchorXFrac ->
            val cardH = 588
            val cardY = sy + sh - 134 - cardH - 18
            SpatialStudioBroadcastsProofChrome.drawPointerBeamAndSpeechTail(
                cg,
                sx,
                sw,
                cardY,
                anchorXFrac,
            )
            drawWarmTetheredVoiceCard(
                g = cg,
                x = sx + 28,
                y = cardY,
                w = sw - 56,
                h = cardH,
                rec = voiceRec,
                subtitle = "Kyoto · 22:15 · 19h left",
            )
        }

        // Screen 3: Joyful `+ Post` Floating Postcard Sheet Over Park Slope Dusk Horizon
        drawFloor1PhoneScreen(
            g = g,
            x = 1812,
            y = 154,
            caption = "3 · Quick '+ Post' Floating Postcard Sheet (Park Slope Dusk 19:40)",
            placeId = "us/nyc/brooklyn/park_slope",
            placeBadge = "Park Slope · 19:40",
            minuteOfDay = 19 * 60 + 40,
            peers = peers,
            focusedPeerId = null,
            contacts = contacts,
            composerOpen = true,
        ) { cg, sx, sy, sw, sh, _ ->
            val sheetH = 618
            val sheetY = sy + sh - 134 - sheetH - 18
            drawWarmFloatingComposerSheet(cg, sx + 28, sheetY, sw - 56, sheetH)
        }

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawFloor1PhoneScreen(
        g: Graphics2D,
        x: Int,
        y: Int,
        caption: String,
        placeId: String,
        placeBadge: String,
        minuteOfDay: Int,
        peers: List<HorizonPeerPresence>,
        focusedPeerId: String?,
        contacts: List<DockContact>,
        composerOpen: Boolean,
        drawOverlayCard: (Graphics2D, Int, Int, Int, Int, Float) -> Unit,
    ) {
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString(caption, x, y + 24)

        val pxPerPt = 2.05f
        val phoneW = (390f * pxPerPt).roundToInt()
        val phoneH = (844f * pxPerPt).roundToInt()
        val py = y + 44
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
            // 1. Elevated Living Horizon streetscape in upper 54% (456pt of 844pt) so the v6.2
            //    neighborhood buildings AND spotlighted street friends stand 100% visible right
            //    above the broadcast card, flowing seamlessly into a grounded promenade apron!
            val stageHeightPt = 456f
            val (layout, _) =
                SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                    g = cg,
                    xPx = x,
                    yPx = py,
                    viewportWidthPt = 390f,
                    uiState =
                        LivingHorizonUiState(
                            expandFraction = 1f,
                            fullFillHeightDp = stageHeightPt,
                            localMinuteOfDay = minuteOfDay,
                            peers = peers,
                            focusedPeerId = focusedPeerId,
                            showInSpaceBroadcastStrip = false,
                            placeId = placeId,
                        ),
                    pxPerPt = pxPerPt,
                    cornerRadiusPx = 0.0,
                )
            val stageHPx = (stageHeightPt * pxPerPt).roundToInt()
            val glowCol = SpatialStudioProofGraphics.argbColor(layout.skyWash.horizonGlowArgb)
            val apronTop =
                Color(
                    (glowCol.red * 0.42f).roundToInt().coerceIn(22, 92),
                    (glowCol.green * 0.36f).roundToInt().coerceIn(18, 78),
                    (glowCol.blue * 0.42f).roundToInt().coerceIn(24, 92),
                )
            val apronBot =
                Color(
                    (apronTop.red * 0.62f).roundToInt(),
                    (apronTop.green * 0.58f).roundToInt(),
                    (apronTop.blue * 0.66f).roundToInt(),
                )
            cg.paint =
                LinearGradientPaint(
                    0f,
                    (py + stageHPx - 6).toFloat(),
                    0f,
                    (py + phoneH).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(apronTop, apronBot),
                )
            cg.fillRect(x, py + stageHPx - 2, phoneW, phoneH - stageHPx + 4)

            // Re-draw spotlighted character badge on top of seam if slightly overlapping
            val anchorXFrac =
                HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(layout, focusedPeerId)

            // 2. Whisper-minimal top floating circular `⌄` dismiss + warm place/clock pill
            SpatialStudioBroadcastsProofChrome.drawFloatingTopChromeAwt(
                cg,
                x,
                py,
                phoneW,
                placeBadge,
            )

            // 3. Tethered Postcard Reader OR Floating `+ Post` Sheet
            drawOverlayCard(cg, x, py, phoneW, phoneH, anchorXFrac)

            // 4. Thumb-height floating capsule Bottom Contact Toolbar
            SpatialStudioBroadcastsProofChrome.drawBottomContactToolbarAwt(
                g = cg,
                x = x + 24,
                y = py + phoneH - 122,
                w = phoneW - 48,
                contacts = contacts,
                focusedPeerId = focusedPeerId,
                composerOpen = composerOpen,
            )
        } finally {
            cg.dispose()
        }
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, py, phoneW, phoneH, 38, 38)
    }

    private fun drawWarmPostcardCardStock(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        headerTintTop: Color,
    ) {
        g.color = Color(22, 14, 20, 56)
        g.fillRoundRect(x + 3, y + 10, w, h, 52, 52)
        g.color = Color(0xFF, 0xFD, 0xF9)
        g.fillRoundRect(x, y, w, h, 52, 52)

        val hg = g.create() as Graphics2D
        hg.clip(
            RoundRectangle2D.Float(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat(), 52f, 52f)
        )
        hg.paint =
            GradientPaint(
                x.toFloat(),
                y.toFloat(),
                headerTintTop,
                x.toFloat(),
                (y + 150).toFloat(),
                Color(0xFF, 0xFD, 0xF9, 0),
            )
        hg.fillRect(x, y, w, 150)
        hg.dispose()

        g.color = Color(0xC2, 0x4D, 0x3C, 54)
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, y, w, h, 52, 52)
    }

    private fun drawContactCardHeaderAwt(
        g: Graphics2D,
        x: Int,
        y: Int,
        name: String,
        subtitle: String,
        slot: Int,
    ) {
        g.color = Color(0xC2, 0x4D, 0x3C, 68)
        g.fillOval(x - 3, y - 3, 86, 86)
        SpatialStudioProofGraphics.drawPortraitSlot(g, slot, x, y, 80)
        g.color = Color(0x22, 0x15, 0x1E)
        g.font = Font("SansSerif", Font.BOLD, 28)
        g.drawString(name, x + 98, y + 36)
        g.color = Color(0x63, 0x4A, 0x56)
        g.font = Font("Serif", Font.PLAIN, 21)
        g.drawString(subtitle, x + 98, y + 68)
    }

    private fun drawReactionsAndReplyBarAwt(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        activeReactionIdx: Int,
        replyText: String,
        sentState: Boolean,
    ) {
        val counts = listOf("3", "1", "2")
        var rx = x
        counts.forEachIndexed { idx, cnt ->
            val active = idx == activeReactionIdx
            val pw = 98
            g.color = if (active) Color(0xFA, 0xE3, 0xD6) else Color(0xF6, 0xEE, 0xE4)
            g.fillRoundRect(rx, y, pw, 52, 52, 52)
            g.color = if (active) Color(0xC2, 0x4D, 0x3C) else Color(53, 34, 51, 34)
            g.stroke = BasicStroke(if (active) 1.8f else 1.2f)
            g.drawRoundRect(rx, y, pw, 52, 52, 52)
            SpatialStudioProofGraphics.drawWarmReactionGlyph(g, idx, rx + 26, y + 26)
            g.color = if (active) Color(0x9C, 0x34, 0x26) else Color(0x22, 0x15, 0x1E)
            g.font = Font("SansSerif", Font.BOLD, 20)
            g.drawString(cnt, rx + 56, y + 33)
            rx += pw + 12
        }

        val pillY = y + 68
        val pillH = 74
        g.color = Color(0xF7, 0xF0, 0xE6)
        g.fillRoundRect(x, pillY, w, pillH, 74, 74)
        g.color = Color(53, 34, 51, 36)
        g.stroke = BasicStroke(1.3f)
        g.drawRoundRect(x, pillY, w, pillH, 74, 74)
        g.color = if (sentState) Color(0x22, 0x15, 0x1E) else Color(0x6B, 0x53, 0x5E)
        g.font = Font("SansSerif", if (sentState) Font.BOLD else Font.PLAIN, 21)
        g.drawString(replyText, x + 26, pillY + 45)

        val btnD = 56
        val bx = x + w - btnD - 9
        val by = pillY + (pillH - btnD) / 2
        g.color = Color(0xC2, 0x4D, 0x3C)
        g.fillOval(bx, by, btnD, btnD)
        g.color = Color(0xFF, 0xFC, 0xF7)
        g.font = Font("SansSerif", Font.BOLD, 26)
        g.drawString("↑", bx + 20, by + 37)
    }

    private fun drawWarmTetheredMomentCard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        rec: DecryptedBroadcastRecord,
        subtitle: String,
        replyText: String,
        replySent: Boolean,
    ) {
        drawWarmPostcardCardStock(g, x, y, w, h, Color(0xFD, 0xE3, 0xCE))
        drawContactCardHeaderAwt(g, x + 32, y + 26, rec.senderDisplayName, subtitle, slot = 0)

        val px = x + 32
        val py = y + 124
        val pw = w - 64
        val ph = 246
        val pg = g.create() as Graphics2D
        pg.clip(
            RoundRectangle2D.Float(px.toFloat(), py.toFloat(), pw.toFloat(), ph.toFloat(), 32f, 32f)
        )
        pg.paint =
            GradientPaint(
                px.toFloat(),
                py.toFloat(),
                Color(0xFC, 0xC9, 0x9C),
                px.toFloat(),
                (py + ph).toFloat(),
                Color(0xE3, 0x8D, 0x6B),
            )
        pg.fillRect(px, py, pw, ph)
        pg.color = Color(0xFF, 0xF5, 0xDC, 220)
        pg.fillOval(px + pw - 190, py + 22, 132, 132)
        pg.color = Color(0x4E, 0x35, 0x3D, 165)
        pg.fillRect(px, py + ph - 68, pw, 68)
        // Warm ceramic cup & cardamom bun on pier rail
        pg.color = Color(0xFF, 0xF9, 0xF0)
        pg.fillOval(px + 92, py + 156, 152, 42)
        pg.color = Color(0xC9, 0x7A, 0x3E)
        pg.fillOval(px + 118, py + 126, 98, 56)
        pg.color = Color(0x7A, 0x33, 0x42)
        pg.fillRoundRect(px + 286, py + 114, 96, 84, 24, 24)
        pg.dispose()

        val caption = (rec.envelope.content as BroadcastInnerContent.CircleMoment).caption.orEmpty()
        g.color = Color(0x22, 0x15, 0x1E)
        g.font = Font("Serif", Font.PLAIN, 28)
        SpatialStudioProofGraphics.drawWrapped(g, caption, x + 32, py + ph + 44, w - 64, 38)

        drawReactionsAndReplyBarAwt(
            g = g,
            x = x + 32,
            y = y + h - 168,
            w = w - 64,
            activeReactionIdx = 0,
            replyText = replyText,
            sentState = replySent,
        )
    }

    private fun drawWarmTetheredVoiceCard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        rec: DecryptedBroadcastRecord,
        subtitle: String,
    ) {
        drawWarmPostcardCardStock(g, x, y, w, h, Color(0xFA, 0xDF, 0xB9))
        drawContactCardHeaderAwt(g, x + 32, y + 26, rec.senderDisplayName, subtitle, slot = 3)

        val wy = y + 186
        g.color = Color(0xFA, 0xEF, 0xE2)
        g.fillRoundRect(x + 32, wy - 52, w - 64, 104, 34, 34)
        g.color = Color(0xC2, 0x4D, 0x3C)
        g.fillOval(x + 50, wy - 38, 76, 76)
        g.color = Color(0xFF, 0xFC, 0xF7)
        g.font = Font("SansSerif", Font.BOLD, 24)
        g.drawString("❚❚", x + 76, wy + 9)

        val vp = rec.envelope.content as BroadcastInnerContent.VoicePostcard
        val barsX = x + 146
        val barsW = w - 280
        val step = barsW.toFloat() / vp.waveformSamples.size
        vp.waveformSamples.forEachIndexed { idx, s ->
            val bh = (72f * (s / 100f)).toInt().coerceAtLeast(12)
            g.color = if (idx < 12) Color(0xC2, 0x4D, 0x3C) else Color(0xD8, 0xA4, 0x7F)
            g.fillRoundRect(
                (barsX + idx * step).toInt(),
                wy - bh / 2,
                (step * 0.58f).toInt().coerceAtLeast(8),
                bh,
                8,
                8,
            )
        }
        g.color = Color(0x5B, 0x43, 0x50)
        g.font = Font("SansSerif", Font.BOLD, 20)
        g.drawString("0:18", x + w - 108, wy + 8)

        g.color = Color(0x22, 0x15, 0x1E)
        g.font = Font("Serif", Font.ITALIC, 30)
        SpatialStudioProofGraphics.drawWrapped(
            g = g,
            text = "“${vp.transcriptHint.orEmpty()}”",
            x = x + 32,
            startY = y + 292,
            maxW = w - 64,
            lineH = 42,
        )

        drawReactionsAndReplyBarAwt(
            g = g,
            x = x + 32,
            y = y + h - 168,
            w = w - 64,
            activeReactionIdx = 2,
            replyText = "Reply privately to Kenji…",
            sentState = false,
        )
    }

    private fun drawWarmFloatingComposerSheet(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        drawWarmPostcardCardStock(g, x, y, w, h, Color(0xFD, 0xE2, 0xCF))
        g.color = Color(0x22, 0x15, 0x1E)
        g.font = Font("Serif", Font.BOLD, 32)
        g.drawString("Send a postcard", x + 34, y + 60)

        g.color = Color(0xF3, 0xE9, 0xDF)
        g.fillOval(x + w - 92, y + 22, 58, 58)
        g.color = Color(0x5B, 0x43, 0x50)
        g.font = Font("SansSerif", Font.BOLD, 22)
        g.drawString("✕", x + w - 71, y + 59)

        // 2-mode pill toggle (Postcard Note · Voice Postcard — zero Daily Ritual clutter!)
        val tabY = y + 96
        val tabW = (w - 80) / 2
        g.color = Color(0xC2, 0x4D, 0x3C)
        g.fillRoundRect(x + 34, tabY, tabW, 60, 60, 60)
        g.color = Color(0xFF, 0xFC, 0xF7)
        g.font = Font("SansSerif", Font.BOLD, 21)
        g.drawString(
            "Postcard Note",
            x + 34 + (tabW - g.fontMetrics.stringWidth("Postcard Note")) / 2,
            tabY + 38,
        )

        val tab2X = x + 34 + tabW + 12
        g.color = Color(0xF4, 0xEC, 0xE2)
        g.fillRoundRect(tab2X, tabY, tabW, 60, 60, 60)
        g.color = Color(0x22, 0x15, 0x1E)
        g.drawString(
            "Voice Postcard",
            tab2X + (tabW - g.fontMetrics.stringWidth("Voice Postcard")) / 2,
            tabY + 38,
        )

        // Warm circular mood medallions (crisp vector glyphs — zero Linux font tofu!)
        val my = tabY + 84
        for (idx in 0 until 6) {
            val mx = x + 34 + idx * 96
            val active = idx == 4
            g.color = if (active) Color(0xFA, 0xDF, 0xCF) else Color(0xF6, 0xEF, 0xE6)
            g.fillOval(mx, my, 76, 76)
            g.color = if (active) Color(0xC2, 0x4D, 0x3C) else Color(53, 34, 51, 28)
            g.stroke = BasicStroke(if (active) 2.2f else 1.1f)
            g.drawOval(mx, my, 76, 76)
            SpatialStudioProofGraphics.drawWarmMoodGlyph(g, idx, mx + 38, my + 38)
        }

        // Handwritten-feel warm Serif note draft area
        val noteY = my + 102
        val noteH = 198
        g.color = Color(0xFB, 0xF6, 0xEE)
        g.fillRoundRect(x + 34, noteY, w - 68, noteH, 32, 32)
        g.color = Color(53, 34, 51, 34)
        g.stroke = BasicStroke(1.3f)
        g.drawRoundRect(x + 34, noteY, w - 68, noteH, 32, 32)
        g.color = Color(0x22, 0x15, 0x1E)
        g.font = Font("Serif", Font.PLAIN, 30)
        SpatialStudioProofGraphics.drawWrapped(
            g = g,
            text = "Rooftop jazz drifting over Park Slope — kettle is on.",
            x = x + 58,
            startY = noteY + 58,
            maxW = w - 116,
            lineH = 44,
        )

        val fy = y + h - 88
        g.color = Color(0x63, 0x4A, 0x56)
        g.font = Font("SansSerif", Font.PLAIN, 20)
        g.drawString("53 / 60 · Vanishes gently in 24h", x + 38, fy + 42)

        val shareW = 176
        g.color = Color(0xC2, 0x4D, 0x3C)
        g.fillRoundRect(x + w - 34 - shareW, fy, shareW, 64, 64, 64)
        g.color = Color(0xFF, 0xFC, 0xF7)
        g.font = Font("SansSerif", Font.BOLD, 23)
        g.drawString("Share", x + w - 34 - shareW + 54, fy + 41)
    }
}
