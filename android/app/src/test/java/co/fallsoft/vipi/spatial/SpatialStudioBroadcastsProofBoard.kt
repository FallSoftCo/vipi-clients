package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.broadcasts.BroadcastCodecResult
import co.fallsoft.vipi.broadcasts.BroadcastDeckCard
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastsDeckEngine
import co.fallsoft.vipi.broadcasts.BroadcastsInnerCodec
import co.fallsoft.vipi.broadcasts.BroadcastsLocalState
import co.fallsoft.vipi.broadcasts.DailyRitualProceduralCatalog
import co.fallsoft.vipi.broadcasts.DailyRitualSceneSpec
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.broadcasts.RitualClusterEntry
import co.fallsoft.vipi.broadcasts.RitualKeepsakeLedger
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.io.File
import javax.imageio.ImageIO

/**
 * High-resolution (`2640×1980`) UX evaluation proof board renderer for Floor `+1` Broadcasts &
 * Daily Rituals floating in open sky across Daylight and Dusk.
 */
internal object SpatialStudioBroadcastsProofBoard {
    fun renderFloorPlus1BroadcastsProof(outFile: File) {
        val w = 2640
        val h = 1980
        val (img, g) = SpatialStudioProofGraphics.newBoard(w, h)
        SpatialStudioProofGraphics.drawBoardTitle(
            g = g,
            title =
                "Floor +1 · Broadcasts & Daily Rituals — Open-Sky Floating Postcards Across Daylight & Dusk",
            subtitle =
                "Continuous Horizon Solar Sky · Single-layer editorial postcards floating in horizontal space · >= 44dp/pt hairline rail & actions · zero corner boxes or nested cards",
            width = w,
        )

        val nowMs = 1_766_651_400_000L
        val mayaId = "33333333-3333-4333-8333-333333333333"
        val kenjiId = "44444444-4444-4444-8444-444444444444"
        val sofiaId = "55555555-5555-4555-8555-555555555555"
        val selfId = "11111111-1111-4111-8111-111111111111"

        val momentRec =
            DecryptedBroadcastRecord(
                authenticatedSenderId = mayaId,
                senderDisplayName = "Maya Lin",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                        sentAtMs = nowMs - 7_200_000L,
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
                                caption = "First pour-over by the sunny Williamsburg window sill.",
                                thumbnailRef = "moment.jpg",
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
                        sentAtMs = nowMs - 5_400_000L,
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
                                        24,
                                        42,
                                        68,
                                        86,
                                        72,
                                        50,
                                        62,
                                        92,
                                        80,
                                        58,
                                        38,
                                        54,
                                        78,
                                        94,
                                        66,
                                        46,
                                        60,
                                        74,
                                        52,
                                        34,
                                    ),
                                transcriptHint =
                                    "Walking past the river tram—thought of our Kyoto afternoon.",
                            ),
                    ),
                receivedAtMs = nowMs - 5_000_000L,
            )
        val statusRec =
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
                        content =
                            BroadcastInnerContent.StatusNote(
                                text =
                                    BroadcastsInnerCodec.truncateStatusNote(
                                        "Quiet evening reading in the warm botanical conservatory"
                                    ),
                                moodEmoji = "🍵",
                            ),
                    ),
                receivedAtMs = nowMs - 3_500_000L,
            )
        val morningRitual =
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
        val nightRitual =
            DecryptedBroadcastRecord(
                authenticatedSenderId = kenjiId,
                senderDisplayName = "Kenji Sato",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
                        sentAtMs = nowMs - 1_200_000L,
                        expiresAtMs = nowMs + 12 * 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content =
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = GreetingRitualKind.GOODNIGHT,
                                sceneId = "paper_lanterns",
                                note = "Lanterns lit along Kamo River—goodnight.",
                            ),
                    ),
                receivedAtMs = nowMs - 1_100_000L,
            )
        val digestRec =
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

        val bState =
            BroadcastsLocalState()
                .withPeerTimezone(kenjiId, "Asia/Tokyo", nowMs)
                .withPeerTimezone(sofiaId, "Europe/Madrid", nowMs)
        var ledger = RitualKeepsakeLedger(optedIn = true)
        for (i in 1..30) ledger = ledger.recordRitual(kenjiId, "k-$i", GreetingRitualKind.GOODNIGHT)
        val deck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records =
                    listOf(
                        momentRec,
                        voiceRec,
                        statusRec,
                        morningRitual,
                        nightRitual,
                        digestRec,
                    ),
                nowMs = nowMs,
                localZoneId = "UTC",
                peerTimezoneHints = bState.peerTimezoneHints,
                selfUserId = selfId,
            )
        val dmReply =
            (BroadcastsDeckEngine.buildPrivateDmReplyStub(
                    momentRec,
                    selfId,
                    "Save me a cup before studio!",
                    nowMs,
                ) as BroadcastCodecResult.Ok)
                .value
        val ritualCluster =
            deck.cards.filterIsInstance<BroadcastDeckCard.RitualClusterCard>().first()
        val digestCard = deck.cards.filterIsInstance<BroadcastDeckCard.SundayDigestCard>().first()

        drawFloor1SkyBand(
            g = g,
            x = 68,
            y = 148,
            w = w - 136,
            h = 876,
            minuteOfDay = 8 * 60 + 30,
            bandTitle = "Daylight Solar Sky · 08:30 (Continuous with Floor +0.5 Morning Horizon)",
            activeIndex = 0,
            totalCards = deck.cards.size,
            darkSky = false,
        ) { bx, by, bw, bh ->
            val cw = (bw - 120) / 3
            val cy = by + 136
            val ch = bh - 168
            drawPostcardMoment(g, bx + 32, cy, cw, ch, momentRec, dmReply.replyText)
            drawPostcardVoice(g, bx + 32 + cw + 28, cy, cw, ch, voiceRec)
            drawPostcardRitual(
                g,
                bx + 32 + (cw + 28) * 2,
                cy,
                cw,
                ch,
                DailyRitualProceduralCatalog.resolve("sunrise_bloom", GreetingRitualKind.MORNING),
                ritualCluster.entries
                    .filter { it.ritualKind == GreetingRitualKind.MORNING }
                    .ifEmpty { ritualCluster.entries.take(1) },
                ledger,
                "Send Good Morning",
            )
        }

        drawFloor1SkyBand(
            g = g,
            x = 68,
            y = 1058,
            w = w - 136,
            h = 876,
            minuteOfDay = 20 * 60 + 15,
            bandTitle =
                "Dusk / Starry Evening Sky · 20:15 (Continuous with Floor +0.5 Dusk Horizon)",
            activeIndex = 3,
            totalCards = deck.cards.size,
            darkSky = true,
        ) { bx, by, bw, bh ->
            val cw = (bw - 120) / 3
            val cy = by + 136
            val ch = bh - 168
            drawPostcardStatus(g, bx + 32, cy, cw, ch, statusRec)
            drawPostcardRitual(
                g,
                bx + 32 + cw + 28,
                cy,
                cw,
                ch,
                DailyRitualProceduralCatalog.resolve(
                    "paper_lanterns",
                    GreetingRitualKind.GOODNIGHT,
                ),
                ritualCluster.entries
                    .filter { it.ritualKind == GreetingRitualKind.GOODNIGHT }
                    .ifEmpty { ritualCluster.entries.takeLast(1) },
                ledger,
                "Send Goodnight",
            )
            drawPostcardDigest(g, bx + 32 + (cw + 28) * 2, cy, cw, ch, digestCard)
        }

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawFloor1SkyBand(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        minuteOfDay: Int,
        bandTitle: String,
        activeIndex: Int,
        totalCards: Int,
        darkSky: Boolean,
        content: (Int, Int, Int, Int) -> Unit,
    ) {
        val wash =
            HorizonSceneGeometry.resolveSkyWash(
                minuteOfDay,
                darkTheme = darkSky,
                aloneTimeActive = false,
                activeRitualWindow = darkSky,
                expandFraction = 1f,
            )
        val cg = g.create() as Graphics2D
        try {
            cg.clip(
                RoundRectangle2D.Double(
                    x.toDouble(),
                    y.toDouble(),
                    w.toDouble(),
                    h.toDouble(),
                    34.0,
                    34.0,
                )
            )
            val skyColors =
                if (!darkSky) {
                    arrayOf(
                        Color(0xF9, 0xE2, 0xD2),
                        Color(0xFD, 0xEB, 0xDC),
                        SpatialStudioProofGraphics.argbColor(wash.horizonGlowArgb),
                        Color(0xFF, 0xF8, 0xEF),
                    )
                } else {
                    arrayOf(
                        SpatialStudioProofGraphics.argbColor(wash.zenithArgb),
                        SpatialStudioProofGraphics.argbColor(wash.upperMidArgb),
                        SpatialStudioProofGraphics.argbColor(wash.lowerMidArgb),
                        SpatialStudioProofGraphics.argbColor(wash.horizonGlowArgb),
                    )
                }
            cg.paint =
                LinearGradientPaint(
                    x.toFloat(),
                    y.toFloat(),
                    x.toFloat(),
                    (y + h).toFloat(),
                    floatArrayOf(0f, 0.36f, 0.72f, 1f),
                    skyColors,
                )
            cg.fillRect(x, y, w, h)
            cg.color = SpatialStudioProofGraphics.argbColor(wash.lampHaloArgb, 0.24f)
            cg.fillOval(x + w - 460, y - 90, 420, 420)
            val ridge =
                Path2D.Float().apply {
                    moveTo(x.toFloat(), y + h * 0.91f)
                    quadTo(x + w * 0.34f, y + h * 0.85f, x + w * 0.68f, y + h * 0.90f)
                    quadTo(x + w * 0.86f, y + h * 0.93f, (x + w).toFloat(), y + h * 0.88f)
                    lineTo((x + w).toFloat(), (y + h).toFloat())
                    lineTo(x.toFloat(), (y + h).toFloat())
                    closePath()
                }
            cg.color = SpatialStudioProofGraphics.argbColor(wash.distantHillArgb, 0.26f)
            cg.fill(ridge)

            val chromeInk = if (darkSky) Color(0xFA, 0xF0, 0xE8) else SpatialStudioProofGraphics.INK
            val chromeSub =
                if (darkSky) Color(0xD8, 0xC6, 0xCE) else SpatialStudioProofGraphics.SECONDARY
            val chromeAction =
                if (darkSky) Color(0xF6, 0xB8, 0xA8) else SpatialStudioProofGraphics.ACTION
            cg.color = chromeInk
            cg.font = Font("SansSerif", Font.PLAIN, 21)
            cg.drawString("↓ Back to Horizon", x + 36, y + 48)
            cg.color = chromeSub
            cg.font = Font("SansSerif", Font.BOLD, 18)
            val mid = "${activeIndex + 1} / $totalCards  ·  $bandTitle"
            cg.drawString(mid, x + (w - cg.fontMetrics.stringWidth(mid)) / 2, y + 48)
            cg.color = chromeAction
            cg.font = Font("SansSerif", Font.BOLD, 21)
            val share = "+ Share to Circle"
            cg.drawString(share, x + w - 36 - cg.fontMetrics.stringWidth(share), y + 48)

            var rx = x + 36
            for (i in 0 until totalCards) {
                val segW = if (i == activeIndex) 210 else 64
                cg.color =
                    if (i == activeIndex) chromeAction
                    else Color(chromeInk.red, chromeInk.green, chromeInk.blue, 54)
                cg.fillRoundRect(rx, y + 86, segW, 5, 5, 5)
                rx += segW + 12
            }

            cg.color = Color(255, 253, 248, 216)
            cg.fillRoundRect(x + w - 20, y + 166, 72, h - 228, 36, 36)
            content(x, y, w, h)
        } finally {
            cg.dispose()
        }
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.5f)
        g.drawRoundRect(x, y, w, h, 34, 34)
    }

    private fun drawPostcardShell(g: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        g.color = Color(36, 22, 32, 26)
        g.fillRoundRect(x + 3, y + 7, w, h, 36, 36)
        g.color = SpatialStudioProofGraphics.SURFACE
        g.fillRoundRect(x, y, w, h, 36, 36)
        g.color = SpatialStudioProofGraphics.EDGE
        g.stroke = BasicStroke(1.5f)
        g.drawRoundRect(x, y, w, h, 36, 36)
    }

    private fun drawPostcardHeader(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        name: String,
        speciesId: String,
        expiry: String,
    ) {
        SpatialStudioProofGraphics.drawMirrorScene(
            g = g,
            identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = speciesId,
                    parts = mapOf("glasses" to "glasses_round"),
                ),
            x = x.toDouble(),
            y = y.toDouble(),
            width = 48.0,
            height = 48.0,
            framing = MirrorFraming.PORTRAIT,
            includeBackdrop = true,
        )
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 21)
        g.drawString(name, x + 62, y + 32)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 18)
        g.drawString(expiry, x + w - g.fontMetrics.stringWidth(expiry), y + 31)
    }

    private fun drawPostcardReplyFooter(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        text: String,
        placeholder: Boolean,
    ) {
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x, y, w, 1)
        g.color =
            if (placeholder) SpatialStudioProofGraphics.SECONDARY
            else SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.PLAIN, 19)
        g.drawString(text, x, y + 40)
        g.color = SpatialStudioProofGraphics.ACTION
        g.font = Font("SansSerif", Font.BOLD, 19)
        val cta = "Reply 1:1"
        g.drawString(cta, x + w - g.fontMetrics.stringWidth(cta), y + 40)
    }

    private fun drawPostcardMoment(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        rec: DecryptedBroadcastRecord,
        reply: String,
    ) {
        drawPostcardShell(g, x, y, w, h)
        drawPostcardHeader(g, x + 36, y + 32, w - 72, rec.senderDisplayName, "red_fox", "18h left")
        val px = x + 36
        val py = y + 102
        val pw = w - 72
        val ph = 360
        val cg = g.create() as Graphics2D
        cg.clip(
            RoundRectangle2D.Float(px.toFloat(), py.toFloat(), pw.toFloat(), ph.toFloat(), 28f, 28f)
        )
        cg.paint =
            GradientPaint(
                px.toFloat(),
                py.toFloat(),
                Color(0xFB, 0xE2, 0xD1),
                (px + pw).toFloat(),
                (py + ph).toFloat(),
                Color(0xEA, 0xCC, 0xBC),
            )
        cg.fillRect(px, py, pw, ph)
        cg.color = Color(0xFF, 0xF9, 0xEE, 200)
        cg.fillOval(px + pw - 210, py + 24, 172, 172)
        cg.color = Color(0x87, 0x38, 0x52, 46)
        cg.fillRect(px, py + ph - 88, pw, 88)
        cg.color = Color(0x7B, 0x9A, 0x6D, 130)
        cg.fillOval(px + pw - 246, py + 148, 86, 118)
        cg.color = Color(0xC2, 0x7A, 0x5C)
        cg.fillRoundRect(px + pw - 232, py + 234, 58, 48, 12, 12)
        cg.color = Color(0x64, 0x33, 0x4E)
        cg.fillRoundRect(px + 216, py + 174, 124, 106, 28, 28)
        cg.stroke = BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        cg.drawOval(px + 326, py + 194, 36, 58)
        val steam =
            Path2D.Float().apply {
                moveTo(px + 278f, py + 158f)
                curveTo(px + 260f, py + 124f, px + 298f, py + 106f, px + 278f, py + 76f)
            }
        cg.color = Color(0xFF, 0xFD, 0xF8, 205)
        cg.stroke = BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        cg.draw(steam)
        cg.dispose()

        val cap = (rec.envelope.content as BroadcastInnerContent.CircleMoment).caption.orEmpty()
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.PLAIN, 25)
        SpatialStudioProofGraphics.drawWrapped(g, cap, x + 36, py + ph + 52, w - 72, 36)
        drawPostcardReplyFooter(g, x + 36, y + h - 78, w - 72, reply, placeholder = false)
    }

    private fun drawPostcardVoice(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        rec: DecryptedBroadcastRecord,
    ) {
        drawPostcardShell(g, x, y, w, h)
        drawPostcardHeader(
            g,
            x + 36,
            y + 32,
            w - 72,
            rec.senderDisplayName,
            "shiba_inu",
            "19h left",
        )
        val wy = y + 250
        g.color = SpatialStudioProofGraphics.ACTION
        g.fillOval(x + 36, wy - 38, 76, 76)
        g.color = SpatialStudioProofGraphics.ON_ACTION
        g.font = Font("SansSerif", Font.BOLD, 24)
        g.drawString("❚❚", x + 62, wy + 9)
        val samples = (rec.envelope.content as BroadcastInnerContent.VoicePostcard).waveformSamples
        val barsX = x + 136
        val barsW = w - 246
        val step = barsW.toFloat() / samples.size
        samples.forEachIndexed { i, s ->
            val bh = (96f * (s / 100f)).toInt().coerceAtLeast(12)
            g.color = if (i < 11) SpatialStudioProofGraphics.ACTION else Color(152, 123, 129, 140)
            g.fillRoundRect(
                (barsX + i * step).toInt(),
                wy - bh / 2,
                (step * 0.56f).toInt().coerceAtLeast(8),
                bh,
                8,
                8,
            )
        }
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 20)
        g.drawString("18s", x + w - 82, wy + 7)
        g.font = Font("Serif", Font.ITALIC, 25)
        SpatialStudioProofGraphics.drawWrapped(
            g,
            (rec.envelope.content as BroadcastInnerContent.VoicePostcard).transcriptHint.orEmpty(),
            x + 36,
            y + 392,
            w - 72,
            38,
        )
        drawPostcardReplyFooter(
            g,
            x + 36,
            y + h - 78,
            w - 72,
            "Reply privately in 1:1 chat…",
            placeholder = true,
        )
    }

    private fun drawPostcardStatus(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        rec: DecryptedBroadcastRecord,
    ) {
        drawPostcardShell(g, x, y, w, h)
        drawPostcardHeader(
            g,
            x + 36,
            y + 32,
            w - 72,
            rec.senderDisplayName,
            "tuxedo_cat",
            "20h left",
        )
        val note = rec.envelope.content as BroadcastInnerContent.StatusNote
        g.color = Color(0x64, 0x3A, 0x48)
        g.fillRoundRect(x + 36, y + 158, 52, 34, 18, 18)
        g.color = Color(0x7B, 0x9A, 0x6D)
        g.fillOval(x + 40, y + 153, 44, 13)
        g.color = Color(0xBC, 0x9C, 0x8F)
        g.stroke = BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawArc(x + 50, y + 136, 10, 14, 70, 210)
        g.drawArc(x + 64, y + 134, 10, 16, 70, 210)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.PLAIN, 40)
        SpatialStudioProofGraphics.drawWrapped(g, note.text, x + 36, y + 258, w - 72, 54)
        drawPostcardReplyFooter(
            g,
            x + 36,
            y + h - 78,
            w - 72,
            "Reply privately in 1:1 chat…",
            placeholder = true,
        )
    }

    private fun drawPostcardRitual(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        spec: DailyRitualSceneSpec,
        entries: List<RitualClusterEntry>,
        ledger: RitualKeepsakeLedger,
        ctaLabel: String,
    ) {
        drawPostcardShell(g, x, y, w, h)
        val sx = x + 36
        val sy = y + 36
        val sw = w - 72
        val sh = 276
        val cg = g.create() as Graphics2D
        cg.clip(
            RoundRectangle2D.Float(sx.toFloat(), sy.toFloat(), sw.toFloat(), sh.toFloat(), 28f, 28f)
        )
        cg.paint =
            GradientPaint(
                sx.toFloat(),
                sy.toFloat(),
                SpatialStudioProofGraphics.argbColor(spec.skyTopArgb),
                sx.toFloat(),
                (sy + sh).toFloat(),
                SpatialStudioProofGraphics.argbColor(spec.skyHorizonArgb),
            )
        cg.fillRect(sx, sy, sw, sh)
        if (spec.sceneId == "sunrise_bloom") {
            cg.color = SpatialStudioProofGraphics.argbColor(spec.accentSecondaryArgb, 0.36f)
            cg.fill(Ellipse2D.Float(sx + sw * 0.5f - 104f, sy + sh * 0.58f - 104f, 208f, 208f))
            cg.color = SpatialStudioProofGraphics.argbColor(spec.accentPrimaryArgb, 0.88f)
            cg.fill(Ellipse2D.Float(sx + sw * 0.5f - 58f, sy + sh * 0.58f - 58f, 116f, 116f))
            val hill =
                Path2D.Float().apply {
                    moveTo(sx.toFloat(), sy + sh * 0.76f)
                    quadTo(sx + sw * 0.32f, sy + sh * 0.58f, sx + sw * 0.65f, sy + sh * 0.74f)
                    quadTo(sx + sw * 0.84f, sy + sh * 0.82f, (sx + sw).toFloat(), sy + sh * 0.70f)
                    lineTo((sx + sw).toFloat(), (sy + sh).toFloat())
                    lineTo(sx.toFloat(), (sy + sh).toFloat())
                    closePath()
                }
            cg.color = SpatialStudioProofGraphics.argbColor(spec.silhouetteArgb, 0.24f)
            cg.fill(hill)
            cg.stroke = BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            for ((nx, ny) in spec.motifPositions) {
                val bx = (sx + sw * nx).toInt()
                val by = (sy + sh * ny).toInt()
                cg.color = SpatialStudioProofGraphics.argbColor(spec.silhouetteArgb, 0.58f)
                cg.drawLine(bx, sy + sh, bx, by)
                cg.color = SpatialStudioProofGraphics.argbColor(spec.accentPrimaryArgb)
                cg.fillOval(bx - 12, by - 12, 24, 24)
                cg.color = SpatialStudioProofGraphics.argbColor(spec.accentSecondaryArgb)
                cg.fillOval(bx - 5, by - 5, 10, 10)
            }
        } else {
            cg.color = SpatialStudioProofGraphics.argbColor(spec.silhouetteArgb, 0.38f)
            cg.fillRect(sx, sy + (sh * 0.74f).toInt(), sw, (sh * 0.26f).toInt())
            for ((nx, ny) in spec.motifPositions) {
                val lx = (sx + sw * nx).toInt()
                val ly = (sy + sh * ny).toInt()
                cg.color = SpatialStudioProofGraphics.argbColor(spec.accentSecondaryArgb, 0.28f)
                cg.fillOval(lx - 44, ly - 44, 88, 88)
                cg.color = SpatialStudioProofGraphics.argbColor(spec.accentPrimaryArgb)
                cg.fillRoundRect(lx - 20, ly - 28, 40, 56, 16, 16)
                cg.color = SpatialStudioProofGraphics.argbColor(spec.accentSecondaryArgb, 0.42f)
                cg.fillOval(lx - 24, sy + (sh * 0.82f).toInt(), 48, 12)
            }
        }
        cg.dispose()

        val entry = entries.first()
        val ry = sy + sh + 42
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("SansSerif", Font.BOLD, 21)
        g.drawString(entry.senderDisplayName, sx, ry)
        DailyRitualProceduralCatalog.formatCrossTimezoneClock(entry.crossTimezoneBridge)?.let { tz
            ->
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 18)
            g.drawString(tz, sx + 168, ry)
        }
        g.color = SpatialStudioProofGraphics.ACTION
        g.font = Font("SansSerif", Font.BOLD, 18)
        g.drawString("Reply 1:1", sx + sw - g.fontMetrics.stringWidth("Reply 1:1"), ry)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.PLAIN, 23)
        SpatialStudioProofGraphics.drawWrapped(g, entry.note.orEmpty(), sx, ry + 42, sw, 32)
        ledger.unlockedMilestones(entry.senderId).maxOrNull()?.let { ms ->
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 16)
            g.drawString("$ms shared greetings keepsake", sx, ry + 84)
        }

        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(sx, y + h - 78, sw, 1)
        g.color = SpatialStudioProofGraphics.ACTION
        g.font = Font("SansSerif", Font.BOLD, 21)
        g.drawString(ctaLabel, sx, y + h - 36)
    }

    private fun drawPostcardDigest(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        card: BroadcastDeckCard.SundayDigestCard,
    ) {
        drawPostcardShell(g, x, y, w, h)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 19)
        g.drawString("Week of ${card.digest.weekStartIsoDate}", x + 36, y + 62)
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.PLAIN, 36)
        SpatialStudioProofGraphics.drawWrapped(
            g,
            card.digest.summaryLine,
            x + 36,
            y + 178,
            w - 72,
            52,
        )
        g.color = SpatialStudioProofGraphics.SEPARATOR
        g.fillRect(x + 36, y + h - 78, w - 72, 1)
        g.color = SpatialStudioProofGraphics.SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 20)
        g.drawString(card.digest.friendDisplayNames.joinToString(" · "), x + 36, y + h - 36)
    }
}
