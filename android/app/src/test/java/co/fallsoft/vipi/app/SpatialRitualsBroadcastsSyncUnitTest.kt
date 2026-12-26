package co.fallsoft.vipi.app

import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.broadcasts.BroadcastDeckCard
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.broadcasts.DailyRitualMomentKind
import co.fallsoft.vipi.broadcasts.DailyRitualMomentPolicy
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.horizon.HorizonConnectorPackCodec
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mirror.MirrorLocalVault
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying:
 * 1. Contextual Floor `0` Daily Ritual moment surfacing ([DailyRitualMomentPolicy.evaluate]) across
 *    sunrise, twilight, cross-midnight, active transit, midday quiet, scroll `>= 72pt`, Alone Time,
 *    dismiss, and completion.
 * 2. Floor `+1` Broadcasts separation ([DailyRitualMomentPolicy.floor1BroadcastCards]) and
 *    contact-to-broadcast focus tether
 *    ([HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac] &
 *    [SpatialShellCoordinator.openBroadcasts]).
 * 3. Multi-place neighborhood normalization & connector pack resolution.
 */
class SpatialRitualsBroadcastsSyncUnitTest {
    @Test
    fun contextualFloor0RitualsFloor1BroadcastSeparationAndContactFocusTetherInvariants() {
        val rootDir = Files.createTempDirectory("vipi-ritual-broadcast-sync").toFile()
        try {
            val noBackup = File(rootDir, "no_backup").apply { mkdirs() }
            val morningMs = 1_766_650_500_000L // 2026-12-25T08:15:00Z
            val middayMs = 1_766_671_200_000L // 2026-12-25T14:00:00Z
            val nightMs = 1_766_695_500_000L // 2026-12-25T20:45:00Z
            val crossMidnightMs = 1_766_711_700_000L // 2026-12-26T01:15:00Z
            val quietLateMs = 1_766_719_800_000L // 2026-12-26T03:30:00Z

            val shell =
                SpatialShellCoordinator(
                    meStore =
                        MeSpaceStore(
                            noBackupFilesDir = noBackup,
                            prefs = null,
                            knownLanguage = "en",
                            targetLanguage = "es",
                        ),
                    aloneTimeStore = AloneTimeLocalStore(noBackupFilesDir = noBackup, prefs = null),
                    mirrorVault =
                        MirrorLocalVault.createForDirectory(
                            File(noBackup, "mirror_v1"),
                            File(rootDir, "gifts"),
                        ),
                    broadcastsStore =
                        BroadcastsLocalStore(
                            noBackupFilesDir = noBackup,
                            prefs = null,
                            selfUserId = "self-user",
                            selfDisplayName = "You",
                            zoneIdProvider = { ZoneId.of("UTC") },
                        ),
                )

            shell.broadcastsStore.ingestDecryptedRecord(
                DecryptedBroadcastRecord(
                    authenticatedSenderId = "peer-alex",
                    senderDisplayName = "Alex Rivera",
                    envelope =
                        BroadcastInnerEnvelope(
                            broadcastId = "aaaaaaaa-1111-4222-8333-444444444444",
                            sentAtMs = morningMs - 60_000L,
                            expiresAtMs = morningMs + 20 * 3_600_000L,
                            audienceSubsetId = "circle.close",
                            keyEpoch = 1,
                            content =
                                BroadcastInnerContent.StatusNote(
                                    text = "Cardamom buns on the pier",
                                    moodEmoji = "☕",
                                ),
                        ),
                    receivedAtMs = morningMs,
                ),
                nowMs = morningMs,
            )
            shell.broadcastsStore.ingestDecryptedRecord(
                DecryptedBroadcastRecord(
                    authenticatedSenderId = "peer-mina",
                    senderDisplayName = "Mina Park",
                    envelope =
                        BroadcastInnerEnvelope(
                            broadcastId = "bbbbbbbb-1111-4222-8333-444444444444",
                            sentAtMs = morningMs - 30_000L,
                            expiresAtMs = morningMs + 12 * 3_600_000L,
                            audienceSubsetId = "circle.close",
                            keyEpoch = 1,
                            content =
                                BroadcastInnerContent.GreetingRitual(
                                    ritualKind = GreetingRitualKind.MORNING,
                                    sceneId = "sunrise_bloom",
                                    note = "Morning warmth!",
                                ),
                        ),
                    receivedAtMs = morningMs,
                ),
                nowMs = morningMs,
            )

            val deck = shell.broadcastsStore.currentDeck(nowMs = morningMs)
            assertTrue(deck.cards.any { it is BroadcastDeckCard.RitualClusterCard })
            val floor1Cards = DailyRitualMomentPolicy.floor1BroadcastCards(deck)
            assertTrue(floor1Cards.none { it is BroadcastDeckCard.RitualClusterCard })
            assertEquals("peer-alex", DailyRitualMomentPolicy.senderIdForCard(floor1Cards.first()))
            assertNull(DailyRitualMomentPolicy.senderIdForCard(floor1Cards.first(), "peer-alex"))
            assertEquals(0, DailyRitualMomentPolicy.cardIndexForSender(floor1Cards, "peer-alex"))
            assertEquals(-1, DailyRitualMomentPolicy.cardIndexForSender(floor1Cards, "unknown"))
            assertEquals(
                "☕ Cardamom buns on the pier",
                DailyRitualMomentPolicy.previewSnippetForCard(floor1Cards.first()),
            )

            val mMorning = DailyRitualMomentPolicy.evaluate(morningMs, "UTC", deck)
            assertNotNull(mMorning)
            assertEquals(DailyRitualMomentKind.MORNING_SUNRISE, mMorning!!.kind)
            assertEquals(listOf("Mina"), mMorning.peerSenderNames)

            assertNull(
                DailyRitualMomentPolicy.evaluate(morningMs, "UTC", deck, riverScrollOffsetPt = 72)
            )
            assertNull(
                DailyRitualMomentPolicy.evaluate(morningMs, "UTC", deck, aloneTimeActive = true)
            )
            assertNull(DailyRitualMomentPolicy.evaluate(middayMs, "UTC", deck))
            assertNull(DailyRitualMomentPolicy.evaluate(quietLateMs, "UTC", deck))

            val mTransit =
                DailyRitualMomentPolicy.evaluate(
                    middayMs,
                    "UTC",
                    deck,
                    hasActiveTransitSignal = true,
                )
            assertEquals(DailyRitualMomentKind.ON_MY_WAY, mTransit?.kind)

            val mNight = DailyRitualMomentPolicy.evaluate(nightMs, "UTC", deck)
            val mCrossMidnight = DailyRitualMomentPolicy.evaluate(crossMidnightMs, "UTC", deck)
            assertEquals(DailyRitualMomentKind.GOODNIGHT_LANTERN, mNight?.kind)
            assertEquals(mNight?.momentKey, mCrossMidnight?.momentKey)

            shell.dismissContextualRitualMoment(mMorning.momentKey)
            assertNull(
                DailyRitualMomentPolicy.evaluate(
                    morningMs,
                    "UTC",
                    deck,
                    dismissedMomentKeys = shell.dismissedRitualMomentKeys,
                )
            )
            shell.completeContextualRitualMoment(mNight!!.momentKey)
            assertNull(
                DailyRitualMomentPolicy.evaluate(
                    crossMidnightMs,
                    "UTC",
                    deck,
                    completedMomentKeys = shell.completedRitualMomentKeys,
                )
            )

            assertTrue(shell.openBroadcasts(focusedSenderId = "peer-alex"))
            assertEquals(SpatialFloor.PLUS_1_BROADCASTS, shell.currentFloor)
            assertEquals("peer-alex", shell.focusedBroadcastSenderId)
            shell.stepDownFromBroadcasts()
            assertNull(shell.focusedBroadcastSenderId)

            shell.openBroadcasts(focusedSenderId = "peer-mina")
            shell.resetForSignOutOrErasure(noBackupFilesDir = noBackup, isAccountDeletion = true)
            assertNull(shell.focusedBroadcastSenderId)
            assertTrue(shell.dismissedRitualMomentKeys.isEmpty())
            assertTrue(shell.completedRitualMomentKeys.isEmpty())

            // Verify multi-place normalization + character viewport + focus anchor tether
            val vp0 = HorizonFlattenedWorldPainter.computePlaceSceneViewport(390f, 116f, 0f)
            val vp1 = HorizonFlattenedWorldPainter.computePlaceSceneViewport(390f, 540f, 1f)
            assertEquals(34f, vp0.characterHeightPt, 0.01f)
            assertEquals(64f, vp1.characterHeightPt, 0.01f)

            val places =
                HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(
                    "us/ny/nyc/brooklyn/williamsburg",
                    listOf(
                        "us/nyc/brooklyn/williamsburg",
                        "ch/bernese_oberland/lauterbrunnen",
                        "ma/marrakech/medina/jemaa",
                        "jp/kyoto/gion",
                        "fr/paris/marais",
                    ),
                )
            assertEquals(
                listOf(
                    "us/nyc/brooklyn/williamsburg",
                    "ch/bernese_oberland/lauterbrunnen",
                    "ma/marrakech/medina/jemaa",
                    "jp/kyoto/gion",
                ),
                places,
            )
            assertEquals(36, HorizonConnectorPackCodec.CONNECTORS_PACK_V1.connectors.size)

            val scene =
                HorizonSceneGeometry.resolveScene(
                    HorizonSceneInput(
                        viewportWidthPt = 390f,
                        viewportHeightPt = 760f,
                        expandFraction = 1f,
                        localMinuteOfDay = 1065,
                        peers =
                            listOf(
                                HorizonPeerPresence("peer-alex", "Alex", HorizonPresenceZone.CAFE),
                                HorizonPeerPresence("peer-mina", "Mina", HorizonPresenceZone.PARK),
                            ),
                    )
                )
            val alexFrac =
                HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(scene, "peer-alex")
            val minaFrac =
                HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(scene, "peer-mina")
            assertNotEquals(alexFrac, minaFrac)
            assertEquals(
                0.5f,
                HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(scene, null),
                0.001f,
            )
        } finally {
            rootDir.deleteRecursively()
        }
    }
}
