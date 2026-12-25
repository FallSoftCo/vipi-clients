package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * High-DPI (`2880×2040` @ 2x Retina) Java2D visual proof renderer executing the REAL `:core` +
 * `:app` Floor `+1` Broadcasts & Daily Rituals engine (`BroadcastsDeckEngine.buildBroadcastDeck`,
 * `BroadcastsDeckEngine.buildPrivateDmReplyStub`, `BroadcastsInnerCodec.truncateStatusNote`,
 * `DailyRitualProceduralCatalog`) in Vipi's serene Guava & Ink editorial postcard language.
 *
 * Restraint & Spatial UX invariants:
 * - Full-bleed open watercolor Solar Sky (`HorizonSceneGeometry.resolveSkyWash`) with single-layer
 *   postcards floating horizontally in open space (never collated in a corner widget drawer).
 * - ZERO nested cards-in-cards, ZERO ALL-CAPS micro-eyebrows, ZERO metadata pill soup, and ZERO
 *   explanatory helper subtitles.
 */
object Floor1BroadcastsVisualProofRenderer {
    const val WIDTH_PX = 2880
    const val HEIGHT_PX = 2040

    // Canonical Guava & Ink light-mode roles from VipiPalette (`design/palette.json`)
    private val CANVAS = Color(0xFF, 0xF8, 0xEF)
    private val SURFACE = Color(0xFF, 0xFD, 0xF8)
    private val INK = Color(0x35, 0x22, 0x33)
    private val SECONDARY = Color(0x6D, 0x52, 0x63)
    private val ACTION = Color(0x87, 0x38, 0x52)
    private val ON_ACTION = Color(0xFF, 0xF4, 0xE9)
    private val OUTLINE = Color(0x98, 0x7B, 0x81)
    private val INCOMING_EDGE = Color(0xBC, 0xA6, 0x9C)
    private val SEPARATOR = Color(0xDD, 0xCE, 0xC5)
    private val SAGE = Color(0x7B, 0x9A, 0x6D)
    private val AVATARS =
        listOf(
            Color(0xFA, 0xD2, 0xAF),
            Color(0xE4, 0xD4, 0xE6),
            Color(0xD8, 0xDC, 0xB4),
            Color(0xF3, 0xC3, 0xC3),
        )

    fun renderProofPng(outputFile: File): BroadcastDeckResult {
        outputFile.parentFile?.mkdirs()
        val nowMs = 1_766_651_400_000L // 2026-12-25T08:30:00Z (Morning ritual window active)
        val mayaId = "33333333-3333-4333-8333-333333333333"
        val kenjiId = "44444444-4444-4444-8444-444444444444"
        val sofiaId = "55555555-5555-4555-8555-555555555555"
        val selfId = "11111111-1111-4111-8111-111111111111"

        val momentRecord =
            DecryptedBroadcastRecord(
                authenticatedSenderId = mayaId,
                senderDisplayName = "Maya Lin",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                        sentAtMs = nowMs - 2 * 3_600_000L,
                        expiresAtMs = nowMs + 18 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 3,
                        content =
                            BroadcastInnerContent.CircleMoment(
                                mediaBlobId = "99999999-9999-4999-8999-999999999999",
                                mediaSha256 = "a".repeat(64),
                                mimeType = "image/jpeg",
                                widthPx = 1440,
                                heightPx = 1080,
                                caption = "First pour-over by the sunny kitchen sill.",
                                thumbnailRef = "moment_kitchen.jpg",
                            ),
                    ),
                receivedAtMs = nowMs - 3_600_000L,
            )

        val postcardRecord =
            DecryptedBroadcastRecord(
                authenticatedSenderId = kenjiId,
                senderDisplayName = "Kenji Sato",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                        sentAtMs = nowMs - 5_400_000L,
                        expiresAtMs = nowMs + 19 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 2,
                        content =
                            BroadcastInnerContent.VoicePostcard(
                                mediaBlobId = "88888888-8888-4888-8888-888888888888",
                                mediaSha256 = "b".repeat(64),
                                mimeType = "audio/ogg",
                                durationMs = 18_000L,
                                waveformSamples =
                                    listOf(
                                        22,
                                        38,
                                        64,
                                        82,
                                        71,
                                        48,
                                        56,
                                        90,
                                        84,
                                        62,
                                        35,
                                        50,
                                        76,
                                        94,
                                        68,
                                        44,
                                        58,
                                        73,
                                        61,
                                        39,
                                        28,
                                        52,
                                    ),
                                transcriptHint =
                                    "Walking past the river tram—thought of our Kyoto trip.",
                            ),
                    ),
                receivedAtMs = nowMs - 5_000_000L,
            )

        val cappedStatus =
            BroadcastsInnerCodec.truncateStatusNote(
                "Quiet afternoon reading in the botanical conservatory"
            )
        val statusRecord =
            DecryptedBroadcastRecord(
                authenticatedSenderId = sofiaId,
                senderDisplayName = "Sofia Alvarez",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
                        sentAtMs = nowMs - 3_600_000L,
                        expiresAtMs = nowMs + 20 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content = BroadcastInnerContent.StatusNote(cappedStatus, moodEmoji = "🍵"),
                    ),
                receivedAtMs = nowMs - 3_500_000L,
            )

        val morningRitualSofia =
            DecryptedBroadcastRecord(
                authenticatedSenderId = sofiaId,
                senderDisplayName = "Sofia Alvarez",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd",
                        sentAtMs = nowMs - 2_400_000L,
                        expiresAtMs = nowMs + 12 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content =
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = GreetingRitualKind.MORNING,
                                sceneId = "sunrise_bloom",
                                note = "Warm sunlight across the courtyard today.",
                            ),
                    ),
                receivedAtMs = nowMs - 2_300_000L,
            )

        val nightRitualKenji =
            DecryptedBroadcastRecord(
                authenticatedSenderId = kenjiId,
                senderDisplayName = "Kenji Sato",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
                        sentAtMs = nowMs - 1_200_000L,
                        expiresAtMs = nowMs + 12 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 2,
                        content =
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = GreetingRitualKind.GOODNIGHT,
                                sceneId = "paper_lanterns",
                                note = "Lanterns lit along Kamo River—goodnight.",
                            ),
                    ),
                receivedAtMs = nowMs - 1_100_000L,
            )

        val digestRecord =
            DecryptedBroadcastRecord(
                authenticatedSenderId = selfId,
                senderDisplayName = "Vipi",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "ffffffff-ffff-4fff-8fff-ffffffffffff",
                        sentAtMs = nowMs - 600_000L,
                        expiresAtMs = nowMs + 22 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content =
                            BroadcastInnerContent.SundayDigest(
                                weekStartIsoDate = "2026-12-20",
                                highlightsCount = 4,
                                friendDisplayNames =
                                    listOf("Maya Lin", "Kenji Sato", "Sofia Alvarez"),
                                summaryLine =
                                    "A calm week of pour-over mornings, river tram postcards, and cross-timezone greetings.",
                            ),
                    ),
                receivedAtMs = nowMs - 500_000L,
            )

        var state =
            BroadcastsLocalState()
                .withPeerTimezone(kenjiId, "Asia/Tokyo", nowMs)
                .withPeerTimezone(sofiaId, "Europe/Madrid", nowMs)
        var ledger = RitualKeepsakeLedger(optedIn = true)
        for (i in 1..30) {
            ledger = ledger.recordRitual(kenjiId, "hist-$i", GreetingRitualKind.GOODNIGHT)
        }
        state = state.copy(ritualKeepsakes = ledger)

        val deck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records =
                    listOf(
                        momentRecord,
                        postcardRecord,
                        statusRecord,
                        morningRitualSofia,
                        nightRitualKenji,
                        digestRecord,
                    ),
                nowMs = nowMs,
                localZoneId = "UTC",
                peerTimezoneHints = state.peerTimezoneHints,
                selfUserId = selfId,
            )
        val dmStub =
            (BroadcastsDeckEngine.buildPrivateDmReplyStub(
                    record = momentRecord,
                    selfUserId = selfId,
                    replyText = "Save me a cup before studio!",
                    nowMs = nowMs,
                ) as BroadcastCodecResult.Ok)
                .value

        val img = BufferedImage(WIDTH_PX, HEIGHT_PX, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        configureHints(g)

        // Full-bleed open watercolor Solar Sky canvas continuous with Horizon +0.5
        val skyWash =
            HorizonSceneGeometry.resolveSkyWash(
                localMinuteOfDay = 8 * 60 + 30,
                darkTheme = false,
                aloneTimeActive = false,
                activeRitualWindow = true,
                expandFraction = 1f,
            )
        drawOpenSolarSky(g, skyWash)
        drawMinimalOpenSkyHeader(g, totalCards = deck.cards.size)

        // Top horizontal stream across open space:
        // 1. Circle Moment photo postcard   2. Voice Postcard   3. 60-char Status Note
        // (+ subtle peeking postcard edge at right margin showing continuous horizontal scroll)
        val topY = 176
        val topH = 856
        val cardW = 864
        val gap = 48
        val x1 = 72
        val x2 = x1 + cardW + gap
        val x3 = x2 + cardW + gap

        drawPeekingNeighborEdge(g, WIDTH_PX - 26, topY + 34, 80, topH - 68)
        drawMomentPostcard(g, x1, topY, cardW, topH, momentRecord, dmStub)
        drawVoicePostcard(g, x2, topY, cardW, topH, postcardRecord)
        drawStatusNotePostcard(g, x3, topY, cardW, topH, statusRecord)

        // Bottom horizontal stream across open space:
        // 4. Morning Sunrise Bloom Ritual postcard   5. Dusk Paper Lanterns Ritual postcard
        // 6. Weekly Sunday Digest postcard
        val botY = 1094
        val botH = 864
        val ritualCluster =
            deck.cards.filterIsInstance<BroadcastDeckCard.RitualClusterCard>().first()
        val digestCard = deck.cards.filterIsInstance<BroadcastDeckCard.SundayDigestCard>().first()

        drawPeekingNeighborEdge(g, WIDTH_PX - 26, botY + 34, 80, botH - 68)
        drawMorningRitualPostcard(g, x1, botY, cardW, botH, ritualCluster, ledger)
        drawGoodnightRitualPostcard(g, x2, botY, cardW, botH, ritualCluster, ledger)
        drawSundayDigestPostcard(g, x3, botY, cardW, botH, digestCard)

        g.dispose()
        ImageIO.write(img, "PNG", outputFile)
        return deck
    }

    private fun drawOpenSolarSky(g: Graphics2D, skyWash: co.fallsoft.vipi.horizon.HorizonSkyWash) {
        val warmMorningZenith = Color(0xFA, 0xE6, 0xD6)
        val warmHorizon = argbToAwt(skyWash.horizonGlowArgb)
        g.paint =
            GradientPaint(
                0f,
                0f,
                warmMorningZenith,
                0f,
                (HEIGHT_PX * 0.65f),
                warmHorizon,
            )
        g.fillRect(0, 0, WIDTH_PX, HEIGHT_PX)
        g.paint =
            GradientPaint(
                0f,
                (HEIGHT_PX * 0.55f),
                Color(CANVAS.red, CANVAS.green, CANVAS.blue, 0),
                0f,
                HEIGHT_PX.toFloat(),
                CANVAS,
            )
        g.fillRect(0, (HEIGHT_PX * 0.55f).toInt(), WIDTH_PX, (HEIGHT_PX * 0.45f).toInt())

        g.color = Color(0xF6, 0xC8, 0xA8, 72)
        g.fillOval(WIDTH_PX - 820, -180, 820, 820)

        val ridge = Path2D.Float()
        ridge.moveTo(0f, HEIGHT_PX * 0.91f)
        ridge.quadTo(WIDTH_PX * 0.34f, HEIGHT_PX * 0.85f, WIDTH_PX * 0.68f, HEIGHT_PX * 0.90f)
        ridge.quadTo(WIDTH_PX * 0.86f, HEIGHT_PX * 0.93f, WIDTH_PX.toFloat(), HEIGHT_PX * 0.88f)
        ridge.lineTo(WIDTH_PX.toFloat(), HEIGHT_PX.toFloat())
        ridge.lineTo(0f, HEIGHT_PX.toFloat())
        ridge.closePath()
        g.color = Color(0xDF, 0xC4, 0xB6, 76)
        g.fill(ridge)
    }

    private fun drawMinimalOpenSkyHeader(g: Graphics2D, totalCards: Int) {
        g.color = INK
        g.font = Font("SansSerif", Font.PLAIN, 26)
        g.drawString("↓ Back to Horizon", 76, 82)

        g.color = SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 24)
        g.drawString("1 / $totalCards", WIDTH_PX / 2 - 28, 82)

        g.color = ACTION
        g.font = Font("SansSerif", Font.BOLD, 26)
        val composeLabel = "+ Share to Circle"
        val composeW = g.fontMetrics.stringWidth(composeLabel)
        g.drawString(composeLabel, WIDTH_PX - 76 - composeW, 82)

        // Thin hairline progress segments directly on the sky
        val railY = 118
        val activeW = 280
        val dotW = 64
        var rx = 76
        for (i in 0 until totalCards) {
            val w = if (i == 0) activeW else dotW
            g.color = if (i == 0) ACTION else Color(INK.red, INK.green, INK.blue, 38)
            g.fillRoundRect(rx, railY, w, 6, 6, 6)
            rx += w + 14
        }
    }

    private fun drawPeekingNeighborEdge(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        g.color = Color(SURFACE.red, SURFACE.green, SURFACE.blue, 214)
        g.fillRoundRect(x, y, w, h, 44, 44)
        g.color = INCOMING_EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, y, w, h, 44, 44)
    }

    private fun drawMomentPostcard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        momentRec: DecryptedBroadcastRecord,
        dmStub: BroadcastDmReplyStub,
    ) {
        drawSinglePostcardStock(g, x, y, w, h)
        drawMinimalFriendHeader(g, x + 48, y + 46, w - 96, "Maya Lin", "18h left", 0)

        // Clean warm photo directly on the postcard
        val photoX = x + 48
        val photoY = y + 132
        val photoW = w - 96
        val photoH = 448
        val photoClip =
            RoundRectangle2D.Float(
                photoX.toFloat(),
                photoY.toFloat(),
                photoW.toFloat(),
                photoH.toFloat(),
                32f,
                32f,
            )
        val prevClip = g.clip
        g.clip(photoClip)
        g.paint =
            GradientPaint(
                photoX.toFloat(),
                photoY.toFloat(),
                Color(0xFB, 0xE2, 0xD1),
                (photoX + photoW).toFloat(),
                (photoY + photoH).toFloat(),
                Color(0xEA, 0xCC, 0xBC),
            )
        g.fillRect(photoX, photoY, photoW, photoH)

        // Sunlit window wash & ceramic pour-over cup
        g.color = Color(0xFF, 0xF9, 0xEE, 195)
        g.fillOval(photoX + photoW - 260, photoY + 34, 210, 210)
        g.color = Color(SAGE.red, SAGE.green, SAGE.blue, 88)
        g.fillOval(photoX + photoW - 310, photoY + 188, 108, 148)
        g.color = Color(0x87, 0x38, 0x52, 48)
        g.fillRect(photoX, photoY + 340, photoW, 108)
        g.color = Color(0x64, 0x33, 0x4E)
        g.fillRoundRect(photoX + 270, photoY + 212, 148, 128, 32, 32)
        g.stroke = BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawOval(photoX + 402, photoY + 236, 44, 72)

        val steam = Path2D.Float()
        steam.moveTo(photoX + 344f, photoY + 194f)
        steam.curveTo(
            photoX + 324f,
            photoY + 156f,
            photoX + 368f,
            photoY + 136f,
            photoX + 346f,
            photoY + 98f,
        )
        g.color = Color(0xFF, 0xFD, 0xF8, 195)
        g.stroke = BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(steam)
        g.clip = prevClip

        val moment = momentRec.envelope.content as BroadcastInnerContent.CircleMoment
        g.color = INK
        g.font = Font("Serif", Font.PLAIN, 31)
        g.drawString(moment.caption.orEmpty(), x + 48, photoY + photoH + 74)

        drawMinimalPrivateReplyFooter(
            g = g,
            x = x + 48,
            y = y + h - 104,
            w = w - 96,
            text = dmStub.replyText,
            isPlaceholder = false,
        )
    }

    private fun drawVoicePostcard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        voiceRec: DecryptedBroadcastRecord,
    ) {
        drawSinglePostcardStock(g, x, y, w, h)
        drawMinimalFriendHeader(g, x + 48, y + 46, w - 96, "Kenji Sato", "19h left", 1)

        // Play button + waveform bars directly on card stock (zero inner box!)
        val waveCenterY = y + 328
        g.color = ACTION
        g.fillOval(x + 48, waveCenterY - 46, 92, 92)
        g.color = ON_ACTION
        g.font = Font("SansSerif", Font.BOLD, 28)
        g.drawString("❚❚", x + 78, waveCenterY + 10)

        val postcard = voiceRec.envelope.content as BroadcastInnerContent.VoicePostcard
        val samples = postcard.waveformSamples
        val barsStartX = x + 172
        val barsW = w - 310
        val step = barsW.toFloat() / samples.size
        for (i in samples.indices) {
            val barH = (116f * (samples[i] / 100f)).toInt().coerceAtLeast(14)
            val bx = (barsStartX + i * step).toInt()
            val by = waveCenterY - barH / 2
            g.color = if (i < 12) ACTION else Color(OUTLINE.red, OUTLINE.green, OUTLINE.blue, 145)
            g.fillRoundRect(bx, by, (step * 0.54f).toInt().coerceAtLeast(10), barH, 10, 10)
        }

        g.color = SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 24)
        g.drawString("18s", x + w - 96, waveCenterY + 9)

        g.color = SECONDARY
        g.font = Font("Serif", Font.ITALIC, 30)
        drawWrappedText(
            g = g,
            text = postcard.transcriptHint.orEmpty(),
            x = x + 48,
            startY = y + 492,
            maxWidth = w - 96,
            lineHeight = 44,
        )

        drawMinimalPrivateReplyFooter(
            g = g,
            x = x + 48,
            y = y + h - 104,
            w = w - 96,
            text = "Reply privately in 1:1 chat…",
            isPlaceholder = true,
        )
    }

    private fun drawStatusNotePostcard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        statusRec: DecryptedBroadcastRecord,
    ) {
        drawSinglePostcardStock(g, x, y, w, h)
        drawMinimalFriendHeader(g, x + 48, y + 46, w - 96, "Sofia Alvarez", "20h left", 2)

        val note = statusRec.envelope.content as BroadcastInnerContent.StatusNote
        drawWarmMatchaCupIcon(g, x + 48, y + 214)

        // Handwritten-feeling editorial typography directly on warm card stock (zero inner box!)
        g.color = INK
        g.font = Font("Serif", Font.PLAIN, 48)
        drawWrappedText(
            g = g,
            text = note.text,
            x = x + 48,
            startY = y + 356,
            maxWidth = w - 96,
            lineHeight = 66,
        )

        drawMinimalPrivateReplyFooter(
            g = g,
            x = x + 48,
            y = y + h - 104,
            w = w - 96,
            text = "Reply privately in 1:1 chat…",
            isPlaceholder = true,
        )
    }

    private fun drawMorningRitualPostcard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        cluster: BroadcastDeckCard.RitualClusterCard,
        ledger: RitualKeepsakeLedger,
    ) {
        drawSinglePostcardStock(g, x, y, w, h)
        val morningSpec =
            DailyRitualProceduralCatalog.resolve("sunrise_bloom", GreetingRitualKind.MORNING)
        drawProceduralSceneAwt(g, x + 48, y + 48, w - 96, 336, morningSpec)

        var rowY = y + 428
        for ((idx, entry) in cluster.entries.take(2).withIndex()) {
            if (idx > 0) {
                g.color = SEPARATOR
                g.fillRect(x + 48, rowY - 22, w - 96, 2)
            }
            drawCleanRitualMemberRow(g, x + 48, rowY, w - 96, entry, idx + 1, ledger)
            rowY += 156
        }

        g.color = SEPARATOR
        g.fillRect(x + 48, y + h - 104, w - 96, 2)
        g.color = ACTION
        g.font = Font("SansSerif", Font.BOLD, 25)
        g.drawString("Send Good Morning", x + 48, y + h - 50)
    }

    private fun drawGoodnightRitualPostcard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        cluster: BroadcastDeckCard.RitualClusterCard,
        ledger: RitualKeepsakeLedger,
    ) {
        drawSinglePostcardStock(g, x, y, w, h)
        val nightSpec =
            DailyRitualProceduralCatalog.resolve("paper_lanterns", GreetingRitualKind.GOODNIGHT)
        drawProceduralSceneAwt(g, x + 48, y + 48, w - 96, 336, nightSpec)

        val kenjiEntry =
            cluster.entries.firstOrNull { it.ritualKind == GreetingRitualKind.GOODNIGHT }
                ?: cluster.entries.last()
        drawCleanRitualMemberRow(g, x + 48, y + 438, w - 96, kenjiEntry, 1, ledger)

        g.color = SEPARATOR
        g.fillRect(x + 48, y + h - 104, w - 96, 2)
        g.color = ACTION
        g.font = Font("SansSerif", Font.BOLD, 25)
        g.drawString("Send Goodnight", x + 48, y + h - 50)
    }

    private fun drawCleanRitualMemberRow(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        entry: RitualClusterEntry,
        avatarIdx: Int,
        ledger: RitualKeepsakeLedger,
    ) {
        g.color = AVATARS[avatarIdx % AVATARS.size]
        g.fillOval(x, y, 52, 52)
        g.color = INK
        g.font = Font("SansSerif", Font.BOLD, 23)
        g.drawString(entry.senderDisplayName.take(1), x + 17, y + 35)
        g.drawString(entry.senderDisplayName, x + 70, y + 34)

        val abroad =
            DailyRitualProceduralCatalog.formatCrossTimezoneClock(entry.crossTimezoneBridge)
        if (abroad != null) {
            val nameW = g.fontMetrics.stringWidth(entry.senderDisplayName)
            g.color = SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 21)
            g.drawString(abroad, x + 88 + nameW, y + 34)
        }

        g.color = ACTION
        g.font = Font("SansSerif", Font.BOLD, 22)
        val replyLabel = "Reply 1:1"
        val rw = g.fontMetrics.stringWidth(replyLabel)
        g.drawString(replyLabel, x + w - rw, y + 34)

        g.color = INK
        g.font = Font("Serif", Font.PLAIN, 26)
        g.drawString(entry.note.orEmpty(), x + 70, y + 82)

        val milestone = ledger.unlockedMilestones(entry.senderId).maxOrNull()
        if (milestone != null) {
            g.color = SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 19)
            g.drawString("$milestone shared greetings keepsake", x + 70, y + 114)
        }
    }

    private fun drawProceduralSceneAwt(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        spec: DailyRitualSceneSpec,
    ) {
        val oldClip = g.clip
        val shape =
            RoundRectangle2D.Float(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat(), 32f, 32f)
        g.clip(shape)
        g.paint =
            GradientPaint(
                x.toFloat(),
                y.toFloat(),
                argbToAwt(spec.skyTopArgb),
                x.toFloat(),
                (y + h).toFloat(),
                argbToAwt(spec.skyHorizonArgb),
            )
        g.fillRect(x, y, w, h)

        if (spec.sceneId == "sunrise_bloom") {
            val cx = x + w / 2
            val cy = y + (h * 0.58).toInt()
            g.color = argbToAwt(spec.accentSecondaryArgb, 95)
            g.fill(Ellipse2D.Float(cx - 128f, cy - 128f, 256f, 256f))
            g.color = argbToAwt(spec.accentPrimaryArgb, 225)
            g.fill(Ellipse2D.Float(cx - 74f, cy - 74f, 148f, 148f))
            val hill = Path2D.Float()
            hill.moveTo(x.toFloat(), y + h * 0.76f)
            hill.quadTo(x + w * 0.34f, y + h * 0.56f, x + w * 0.68f, y + h * 0.74f)
            hill.quadTo(x + w * 0.86f, y + h * 0.82f, (x + w).toFloat(), y + h * 0.70f)
            hill.lineTo((x + w).toFloat(), (y + h).toFloat())
            hill.lineTo(x.toFloat(), (y + h).toFloat())
            hill.closePath()
            g.color = argbToAwt(spec.silhouetteArgb, 62)
            g.fill(hill)
            g.stroke = BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            for ((nx, ny) in spec.motifPositions) {
                val bx = (x + w * nx).toInt()
                val by = (y + h * ny).toInt()
                g.color = argbToAwt(spec.silhouetteArgb, 150)
                g.drawLine(bx, y + h, bx, by)
                g.color = argbToAwt(spec.accentPrimaryArgb)
                g.fillOval(bx - 14, by - 14, 28, 28)
                g.color = argbToAwt(spec.accentSecondaryArgb)
                g.fillOval(bx - 6, by - 6, 12, 12)
            }
        } else {
            g.color = argbToAwt(spec.silhouetteArgb, 110)
            g.fillRect(x, y + (h * 0.74).toInt(), w, (h * 0.26).toInt())
            for ((nx, ny) in spec.motifPositions) {
                val lx = (x + w * nx).toInt()
                val ly = (y + h * ny).toInt()
                g.color = argbToAwt(spec.accentSecondaryArgb, 75)
                g.fillOval(lx - 52, ly - 52, 104, 104)
                g.color = argbToAwt(spec.accentPrimaryArgb)
                g.fillRoundRect(lx - 24, ly - 34, 48, 68, 20, 20)
                g.color = argbToAwt(spec.accentSecondaryArgb, 115)
                g.fillOval(lx - 28, y + (h * 0.82).toInt(), 56, 14)
            }
        }
        g.clip = oldClip
    }

    private fun drawSundayDigestPostcard(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        card: BroadcastDeckCard.SundayDigestCard,
    ) {
        drawSinglePostcardStock(g, x, y, w, h)

        g.color = SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 23)
        g.drawString("Week of ${card.digest.weekStartIsoDate}", x + 48, y + 76)

        g.color = INK
        g.font = Font("Serif", Font.PLAIN, 44)
        drawWrappedText(
            g = g,
            text = card.digest.summaryLine,
            x = x + 48,
            startY = y + 216,
            maxWidth = w - 96,
            lineHeight = 64,
        )

        g.color = SEPARATOR
        g.fillRect(x + 48, y + h - 104, w - 96, 2)

        g.color = SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 24)
        g.drawString(card.digest.friendDisplayNames.joinToString(" · "), x + 48, y + h - 50)
    }

    private fun drawWarmMatchaCupIcon(g: Graphics2D, x: Int, y: Int) {
        g.color = Color(0x64, 0x3A, 0x48)
        g.fillRoundRect(x, y + 18, 52, 34, 18, 18)
        g.color = SAGE
        g.fillOval(x + 4, y + 13, 44, 13)
        g.color = Color(0xBC, 0x9C, 0x8F)
        g.stroke = BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawArc(x + 14, y - 4, 10, 14, 70, 210)
        g.drawArc(x + 28, y - 6, 10, 16, 70, 210)
    }

    private fun drawSinglePostcardStock(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        g.color = Color(72, 47, 56, 18)
        g.fillRoundRect(x + 3, y + 8, w, h, 44, 44)
        g.color = SURFACE
        g.fillRoundRect(x, y, w, h, 44, 44)
        g.color = INCOMING_EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, y, w, h, 44, 44)
    }

    private fun drawMinimalFriendHeader(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        name: String,
        expiryText: String,
        avatarIdx: Int,
    ) {
        g.color = AVATARS[avatarIdx % AVATARS.size]
        g.fillOval(x, y, 56, 56)
        g.color = INK
        g.font = Font("SansSerif", Font.BOLD, 24)
        g.drawString(name.take(1), x + 19, y + 37)
        g.drawString(name, x + 76, y + 37)

        g.color = SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 22)
        val expW = g.fontMetrics.stringWidth(expiryText)
        g.drawString(expiryText, x + w - expW, y + 36)
    }

    private fun drawMinimalPrivateReplyFooter(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        text: String,
        isPlaceholder: Boolean,
    ) {
        g.color = SEPARATOR
        g.fillRect(x, y, w, 2)

        g.color = if (isPlaceholder) SECONDARY else INK
        g.font = Font("SansSerif", Font.PLAIN, 24)
        g.drawString(text, x, y + 54)

        g.color = ACTION
        g.font = Font("SansSerif", Font.BOLD, 24)
        val cta = "Reply 1:1"
        val ctaW = g.fontMetrics.stringWidth(cta)
        g.drawString(cta, x + w - ctaW, y + 54)
    }

    private fun drawWrappedText(
        g: Graphics2D,
        text: String,
        x: Int,
        startY: Int,
        maxWidth: Int,
        lineHeight: Int,
    ) {
        val fm = g.fontMetrics
        val words = text.split(" ")
        var line = StringBuilder()
        var cy = startY
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (fm.stringWidth(candidate) > maxWidth && line.isNotEmpty()) {
                g.drawString(line.toString(), x, cy)
                line = StringBuilder(word)
                cy += lineHeight
            } else {
                line = StringBuilder(candidate)
            }
        }
        if (line.isNotEmpty()) {
            g.drawString(line.toString(), x, cy)
        }
    }

    private fun argbToAwt(argb: Long, alphaOverride: Int? = null): Color {
        val r = ((argb ushr 16) and 0xFF).toInt()
        val gr = ((argb ushr 8) and 0xFF).toInt()
        val b = (argb and 0xFF).toInt()
        val a = alphaOverride ?: ((argb ushr 24) and 0xFF).toInt()
        return Color(r, gr, b, a)
    }

    private fun configureHints(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB,
        )
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    }
}
