package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.horizon.HorizonBroadcastBubbleItem
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import java.awt.BasicStroke
import java.awt.Font
import java.io.File
import javax.imageio.ImageIO

/**
 * High-resolution (`2640×2080`) UX evaluation proof board renderer for Floor `+0.5` Living Horizon
 * (`place-scenes-v1.json.gz` + `54/54` `buildings-pack-v1.json.gz` fallback + `36×38` Mirror
 * promenade friends + Empty-Day Calm Honesty).
 */
internal object SpatialStudioHorizonProofBoard {
    fun renderFloorPlus05LivingHorizonProof(outFile: File) {
        val w = 2640
        val h = 2080
        val (img, g) = SpatialStudioProofGraphics.newBoard(w, h)
        SpatialStudioProofGraphics.drawBoardTitle(
            g = g,
            title =
                "Floor +0.5 · The Living Horizon — Collapsed Sight-Line (expand=0.0) vs Full Expanded Horizon (expand=1.0)",
            subtitle =
                "Live place-scenes-v1.json.gz (v6.2 8-layer gouache parallax) + strolling 36×38 Mirror friends + interactive Routine Lamp + horizontally scrollable in-space Broadcasts",
            width = w,
        )

        val peers =
            listOf(
                HorizonPeerPresence(
                    "maya",
                    "Maya Lin",
                    HorizonPresenceZone.CAFE,
                    isWalkieReady = true,
                    avatarSlot = 0,
                ),
                HorizonPeerPresence(
                    "kenji",
                    "Kenji Sato",
                    HorizonPresenceZone.PARK,
                    avatarSlot = 1,
                ),
                HorizonPeerPresence(
                    "sofia",
                    "Sofia Alvarez",
                    HorizonPresenceZone.STUDY,
                    isWalkieReady = true,
                    avatarSlot = 2,
                ),
                HorizonPeerPresence(
                    "omar",
                    "Omar Haddad",
                    HorizonPresenceZone.HOME,
                    avatarSlot = 3,
                ),
            )
        val broadcasts =
            listOf(
                HorizonBroadcastBubbleItem("maya", "Maya Lin", 0, true),
                HorizonBroadcastBubbleItem("kenji", "Kenji Sato", 1, true),
                HorizonBroadcastBubbleItem("sofia", "Sofia Alvarez", 2, false),
                HorizonBroadcastBubbleItem("noor", "Noor Rahman", 3, true),
            )

        data class ColumnSpec(val placeId: String, val title: String, val minute: Int)
        val cols =
            listOf(
                ColumnSpec(
                    "us/ny/nyc/brooklyn/williamsburg",
                    "#001 Williamsburg · Golden Hour (17:45)",
                    17 * 60 + 45,
                ),
                ColumnSpec(
                    "us/nyc/manhattan/midtown",
                    "#002 Midtown Manhattan · Dusk (19:45)",
                    19 * 60 + 45,
                ),
                ColumnSpec(
                    "ma/marrakech/medina/jemaa",
                    "#005 Marrakech Jemaa el-Fnaa · Night (21:45)",
                    21 * 60 + 45,
                ),
            )

        val pxPerPt = 2.05f
        val colW = (390f * pxPerPt).toInt()
        val gap = (w - 136 - colW * 3) / 2
        val startX = 68

        cols.forEachIndexed { idx, col ->
            val cx = startX + idx * (colW + gap)
            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("Serif", Font.BOLD, 25)
            g.drawString(col.title, cx, 172)

            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString(
                "(A) Collapsed Ground-Floor Sight-Line · expand = 0.0 (390×116pt)",
                cx,
                200,
            )

            val collapsedState =
                LivingHorizonUiState(
                    expandFraction = 0f,
                    fullFillHeightDp = 540f,
                    localMinuteOfDay = col.minute,
                    peers = peers.take(3),
                    broadcastItems = broadcasts,
                    placeId = col.placeId,
                )
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = g,
                xPx = cx,
                yPx = 214,
                viewportWidthPt = 390f,
                uiState = collapsedState,
                pxPerPt = pxPerPt,
                cornerRadiusPx = 26.0,
            )
            val chatPeekY = 214 + (116f * pxPerPt).toInt() + 6
            g.color = SpatialStudioProofGraphics.PARCHMENT
            g.fillRoundRect(cx, chatPeekY, colW, 70, 20, 20)
            g.color = SpatialStudioProofGraphics.EDGE
            g.stroke = BasicStroke(1.2f)
            g.drawRoundRect(cx, chatPeekY, colW, 70, 20, 20)
            g.color = SpatialStudioProofGraphics.AVATARS[idx % 4]
            g.fillOval(cx + 18, chatPeekY + 13, 44, 44)
            g.color = SpatialStudioProofGraphics.INK
            g.font = Font("SansSerif", Font.BOLD, 18)
            g.drawString("Maya Lin · Floor 0 Conversation Stream", cx + 76, chatPeekY + 34)
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.PLAIN, 15)
            g.drawString("Pull down to unfold the full Living Horizon…", cx + 76, chatPeekY + 55)

            val expLabelY = chatPeekY + 104
            g.color = SpatialStudioProofGraphics.SECONDARY
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString(
                "(B) Full Expanded Living Horizon · expand = 1.0 (390×540pt)",
                cx,
                expLabelY,
            )

            val expandedPeers =
                if (col.placeId.contains("marrakech")) listOf(peers[0], peers[2]) else peers
            val expandedState =
                LivingHorizonUiState(
                    expandFraction = 1f,
                    fullFillHeightDp = 540f,
                    localMinuteOfDay = col.minute,
                    peers = expandedPeers,
                    broadcastItems = broadcasts,
                    heldAlertCount = if (idx == 1) 2 else 0,
                    placeId = col.placeId,
                )
            SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
                g = g,
                xPx = cx,
                yPx = expLabelY + 14,
                viewportWidthPt = 390f,
                uiState = expandedState,
                pxPerPt = pxPerPt,
                cornerRadiusPx = 30.0,
            )
        }

        val botY = 1790
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString(
            "54/54 Studio Building Geo-Atlas Fallback (au/sydney · Dusk) — Sydney Sail Opera, Harbor Warehouse & Conservatory",
            startX,
            botY,
        )
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            g = g,
            xPx = startX,
            yPx = botY + 14,
            viewportWidthPt = 840f,
            uiState =
                LivingHorizonUiState(
                    expandFraction = 0.25f,
                    fullFillHeightDp = 240f,
                    localMinuteOfDay = 19 * 60 + 30,
                    peers = peers.take(3),
                    placeId = "au/sydney",
                ),
            pxPerPt = 1.85f,
            cornerRadiusPx = 24.0,
        )

        val calmX = startX + (840f * 1.85f).toInt() + 42
        g.color = SpatialStudioProofGraphics.INK
        g.font = Font("Serif", Font.BOLD, 22)
        g.drawString("Empty-Day Calm Honesty (0 Active Peers · 76pt)", calmX, botY)
        SpatialStudioProofHorizonRenderer.drawLiveHorizonViewport(
            g = g,
            xPx = calmX,
            yPx = botY + 14,
            viewportWidthPt = 490f,
            uiState =
                LivingHorizonUiState(
                    expandFraction = 0f,
                    localMinuteOfDay = 9 * 60 + 30,
                    peers = emptyList(),
                ),
            pxPerPt = 1.85f,
            cornerRadiusPx = 24.0,
        )

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }
}
