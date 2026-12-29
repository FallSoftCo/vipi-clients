package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import co.fallsoft.vipi.alonetime.AloneTimeConstants
import co.fallsoft.vipi.alonetime.AloneTimeDurationPreset
import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.alonetime.AloneTimePhase
import co.fallsoft.vipi.alonetime.AloneTimeShelfItem
import co.fallsoft.vipi.alonetime.AloneTimeShelfKind
import co.fallsoft.vipi.alonetime.AloneTimeVipCandidate
import co.fallsoft.vipi.alonetime.MomentsKeptLedger
import co.fallsoft.vipi.alonetime.SanctuaryChatCandidate
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.horizon.HorizonAtlasDestination
import co.fallsoft.vipi.horizon.OmnibarRouteKind
import co.fallsoft.vipi.horizon.UniversalOmnibarController
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeBotEngine
import co.fallsoft.vipi.mebot.MeBotIntent
import co.fallsoft.vipi.mebot.MeComposerMode
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeTimelineEntryKind
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real JVM unit verification for Floor `-1` (`"Me"`, `Alone Time` Sanctuary, and `UniversalOmnibar`
 * + `[ ⊞ ]` Capability Atlas) stores, persistence, 15-step Undo, narrative guard, VIP cap, 30m
 *   anti-nag cooldown, `Moments Kept` ledger, and zero-residue `AccountDeletion` wipe.
 */
class FloorMinus1StoresAndUiUnitTest {
    private val trustedContacts =
        listOf(
            MeBotContact(
                id = "peer-maya",
                displayName = "Maya Chen",
                handle = "maya_c",
                trusted = true,
            ),
            MeBotContact(
                id = "peer-alex",
                displayName = "Alex Rivera",
                handle = "alex_r",
                trusted = true,
            ),
            MeBotContact(
                id = "peer-sam",
                displayName = "Samira Patel",
                handle = "samira_p",
                trusted = true,
            ),
            MeBotContact(
                id = "peer-guest",
                displayName = "Stranger",
                handle = "guest_99",
                trusted = false,
            ),
        )

    @Test
    fun meSpaceStoreExecutesOfflineTurnsNarrativeProtectionAnd15StepUndo() {
        withTempDir { root ->
            val app = FloorMinus1TestApplication(root)
            var now = 1_760_000_000_000L
            val store =
                MeSpaceStore.fromContext(
                    context = app,
                    knownLanguage = "en",
                    targetLanguage = "ja",
                    initialContacts = trustedContacts,
                    clockMs = { now },
                )

            // 1. Hold-to-reveal toggles chrome uniformly between targetLanguage ("ja") and
            // knownLanguage ("en").
            assertEquals("メモを書くかVipiを調整…", store.resolveChrome("composer"))
            store.setHoldingToRevealValue(true)
            assertEquals("Write a note or adjust Vipi…", store.resolveChrome("composer"))
            store.setHoldingToRevealValue(false)

            // 2. Narrative-vs-Command Guard: reflective prose mentioning sleep/hours/espresso never
            // mutates settings or theme.
            val narrativeTurn =
                store.processTurn(
                    "couldn't sleep 11 to 7 last night after a warm espresso #tokyo @maya_c",
                    nowMs = now,
                )
            assertNotNull(narrativeTurn)
            assertEquals(MeBotIntent.JOURNAL_CAPTURE, narrativeTurn!!.intent)
            assertTrue(narrativeTurn.narrativeCaptured)
            assertEquals(MeSpaceAppTheme.GUAVA_CREAM, store.activeTheme)
            val shortReflectiveThemeMention =
                store.processTurn("yesterday theme was warm espresso", nowMs = now + 200L)
            assertNotNull(shortReflectiveThemeMention)
            assertEquals(MeBotIntent.JOURNAL_CAPTURE, shortReflectiveThemeMention!!.intent)
            assertTrue(shortReflectiveThemeMention.narrativeCaptured)
            assertEquals(MeSpaceAppTheme.GUAVA_CREAM, store.activeTheme)
            assertTrue(store.vaultState.routineWindows.isEmpty())
            assertEquals(0, store.undoDepth)
            assertEquals(2, store.timeline.size)
            assertEquals(MeTimelineEntryKind.JOURNAL_NOTE, store.timeline.first().kind)
            assertTrue("#tokyo" in store.timeline.first().protectedLiterals)
            assertTrue("@maya_c" in store.timeline.first().protectedLiterals)

            // 3. Direct natural-language command execution mutates vault and increments Undo depth.
            now += 1_000L
            val downtimeTurn = store.processTurn("set downtime 22:00 to 07:00", nowMs = now)
            assertNotNull(downtimeTurn)
            assertEquals(MeBotIntent.SET_ROUTINE_WINDOW, downtimeTurn!!.intent)
            assertTrue(downtimeTurn.mutatedVault)
            assertEquals(
                22 * 60,
                store.vaultState.routineWindows[RoutineWindowKind.DOWNTIME]?.startMin,
            )
            assertEquals(
                7 * 60,
                store.vaultState.routineWindows[RoutineWindowKind.DOWNTIME]?.endMin,
            )
            assertEquals(1, store.undoDepth)

            // 4. Push 17 more checklist/reminder mutations (total 18 > 15 cap) -> Undo depth
            // strictly caps at 15.
            for (step in 1..17) {
                now += 1_000L
                val clTurn =
                    store.submitChecklist(listOf("Item $step-A", "Item $step-B"), nowMs = now)
                assertNotNull(clTurn)
                assertEquals(step, store.vaultState.checklists.size)
            }
            assertEquals(MeBotEngine.MAX_UNDO_STEPS, store.undoDepth)
            assertEquals(15, store.undoDepth)

            // Toggle interactive checklist checkbox and verify state updates cleanly.
            val latestChecklistEntry =
                store.timeline.last { it.kind == MeTimelineEntryKind.CHECKLIST }
            assertFalse(latestChecklistEntry.checklistItems[0].checked)
            store.toggleChecklistItem(latestChecklistEntry.id, 0)
            val toggledEntry = store.timeline.first { it.id == latestChecklistEntry.id }
            assertTrue(toggledEntry.checklistItems[0].checked)

            // 5. Pop all 15 undo steps cleanly back to checklist count == 2 (since 17 checklists -
            // 15 undos = 2).
            for (remaining in 14 downTo 0) {
                now += 500L
                val undoRes = store.undoLast(nowMs = now)
                assertEquals(MeBotIntent.UNDO_LAST, undoRes.intent)
                assertEquals(remaining, store.undoDepth)
            }
            assertEquals(2, store.vaultState.checklists.size)
            assertEquals(0, store.undoDepth)

            // 16th undo when buffer is empty is a safe idempotent no-op.
            val emptyUndo = store.undoLast(nowMs = now + 500L)
            assertEquals(0, emptyUndo.undoDepth)
            assertFalse(emptyUndo.mutatedVault)
        }
    }

    @Test
    fun meSpaceStoreThemePersistenceAndFullAccountDeletionWipe() {
        withTempDir { root ->
            val app = FloorMinus1TestApplication(root)
            val store1 =
                MeSpaceStore.fromContext(
                    context = app,
                    knownLanguage = "en",
                    targetLanguage = "es",
                    initialContacts = trustedContacts,
                )

            // Switch theme both visually and via explicit command, plus verify Sanctuary
            // desaturation.
            store1.selectTheme(MeSpaceAppTheme.WARM_ESPRESSO, nowMs = 1_000L)
            assertEquals(MeSpaceAppTheme.WARM_ESPRESSO, store1.activeTheme)
            store1.processTurn("switch theme to cedar dusk", nowMs = 2_000L)
            assertEquals(MeSpaceAppTheme.CEDAR_DUSK, store1.activeTheme)
            store1.setComposerModeValue(MeComposerMode.CHECKLIST)
            store1.submitChecklist(listOf("Pack passport", "Charge headphones"), nowMs = 3_000L)
            store1.processTurn("set downtime 23:00 to 06:30", nowMs = 4_000L)

            val normalColors =
                MeSpaceAppTheme.GUAVA_CREAM.resolveColors(sanctuaryDesaturated = false)
            val sanctuaryColors =
                MeSpaceAppTheme.GUAVA_CREAM.resolveColors(sanctuaryDesaturated = true)
            assertNotEquals(normalColors.canvas, sanctuaryColors.canvas)
            assertNotEquals(normalColors.accentSwatch, sanctuaryColors.accentSwatch)

            val stateFile =
                File(
                    app.noBackupFilesDir,
                    "${MeSpaceStore.DIR_NAME}/${MeSpaceStore.STATE_FILE_NAME}",
                )
            assertTrue("Expected persisted MeSpace state file on disk", stateFile.isFile)

            // Reload fresh store instance from disk -> restores theme, vault, checklists, and
            // timeline!
            val store2 =
                MeSpaceStore.fromContext(
                    context = app,
                    knownLanguage = "en",
                    targetLanguage = "es",
                    initialContacts = trustedContacts,
                )
            assertEquals(MeSpaceAppTheme.CEDAR_DUSK, store2.activeTheme)
            assertEquals(1, store2.vaultState.checklists.size)
            assertEquals(
                23 * 60,
                store2.vaultState.routineWindows[RoutineWindowKind.DOWNTIME]?.startMin,
            )
            assertTrue(store2.timeline.isNotEmpty())

            // Execute AccountDeletion wipe -> zero files, zero prefs, live instance reset to clean
            // default!
            MeSpaceStore.clearForAccountDeletion(app)
            assertFalse(File(app.noBackupFilesDir, MeSpaceStore.DIR_NAME).exists())
            assertTrue(
                app.getSharedPreferences(MeSpaceStore.PREFS_NAME, Context.MODE_PRIVATE)
                    .all
                    .isEmpty()
            )
            assertEquals(MeSpaceAppTheme.GUAVA_CREAM, store2.activeTheme)
            assertTrue(store2.timeline.isEmpty())
            assertTrue(store2.vaultState.checklists.isEmpty())
            assertTrue(store2.vaultState.journalEntries.isEmpty())
            assertEquals(0, store2.undoDepth)
        }
    }

    @Test
    fun aloneTimeLocalStoreLifecycleVipCapCooldownLedgerAndAccountDeletionWipe() {
        withTempDir { root ->
            val app = FloorMinus1TestApplication(root)
            val utc = ZoneId.of("UTC")
            var now = 1_760_040_000_000L // 2025-10-09T20:00:00Z
            val store =
                AloneTimeLocalStore(
                    noBackupFilesDir = app.noBackupFilesDir,
                    prefs =
                        app.getSharedPreferences(
                            AloneTimeLocalStore.PREFS_NAME,
                            Context.MODE_PRIVATE,
                        ),
                    selfPeerId = "self-user",
                    zoneIdProvider = { utc },
                    clockMs = { now },
                )

            // 1. Duration presets resolve deterministically including Until Morning (07:00 next
            // morning = 11h).
            assertEquals(
                25L * 60_000L,
                AloneTimeDurationPreset.MINUTES_25.resolveDurationMs(now, utc),
            )
            assertEquals(
                45L * 60_000L,
                AloneTimeDurationPreset.MINUTES_45.resolveDurationMs(now, utc),
            )
            assertEquals(
                90L * 60_000L,
                AloneTimeDurationPreset.MINUTES_90.resolveDurationMs(now, utc),
            )
            assertEquals(
                11L * 3_600_000L,
                AloneTimeDurationPreset.UNTIL_MORNING.resolveDurationMs(now, utc),
            )

            // 2. VIP cap strictly enforces <= 2 trusted peers and rejects self, untrusted/guest,
            // and 3rd peer.
            val vipResult =
                store.configureVipPeers(
                    listOf(
                        AloneTimeVipCandidate("self-user", EtiquetteTrustContext(isTrusted = true)),
                        AloneTimeVipCandidate(
                            "peer-guest",
                            EtiquetteTrustContext(isTrusted = false, isGuest = true),
                        ),
                        AloneTimeVipCandidate("peer-maya", EtiquetteTrustContext(isTrusted = true)),
                        AloneTimeVipCandidate("peer-alex", EtiquetteTrustContext(isTrusted = true)),
                        AloneTimeVipCandidate("peer-sam", EtiquetteTrustContext(isTrusted = true)),
                    )
                )
            assertEquals(listOf("peer-maya", "peer-alex"), vipResult.acceptedPeerIds)
            assertEquals(listOf("peer-maya", "peer-alex"), store.vipPeerIds)
            assertEquals(3, vipResult.rejected.size)
            assertTrue(
                vipResult.rejected.any {
                    it.peerId == "peer-sam" && it.reason == "vip_cap_exceeded"
                }
            )

            // 3. Shelf rejects arbitrary URLs fail-closed and caps at 3 items.
            val shelfValidation =
                store.configureShelf(
                    listOf(
                        AloneTimeShelfItem(
                            "bad",
                            AloneTimeShelfKind.MEDIA_QUEUE,
                            "https://evil.example/feed",
                            20,
                        ),
                        AloneTimeShelfItem(
                            "music_1",
                            AloneTimeShelfKind.MEDIA_QUEUE,
                            "chill_mix",
                            30,
                        ),
                        AloneTimeShelfItem(
                            "book_1",
                            AloneTimeShelfKind.OFFLINE_HOBBY,
                            "read_book",
                            25,
                        ),
                    )
                )
            assertEquals(2, shelfValidation.shelf.items.size)
            assertEquals(1, shelfValidation.rejected.size)

            // 4. Start 45m session -> Sanctuary folds non-VIP threads while keeping Me & 2 VIPs
            // visible.
            val active = store.startSession(AloneTimeDurationPreset.MINUTES_45, nowMs = now)
            assertEquals(AloneTimePhase.ACTIVE, active.phase)
            assertEquals(45, store.remainingSessionMinutes(now))

            val schedule = LocalRoutineSchedule(tz = "UTC", blocks = emptyList())
            val sanctuary =
                store.projectSanctuary(
                    schedule = schedule,
                    threads =
                        listOf(
                            SanctuaryChatCandidate(threadId = "me", isMeThread = true),
                            SanctuaryChatCandidate(threadId = "t-maya", peerId = "peer-maya"),
                            SanctuaryChatCandidate(threadId = "t-alex", peerId = "peer-alex"),
                            SanctuaryChatCandidate(threadId = "t-sam", peerId = "peer-sam"),
                        ),
                    nowMs = now,
                )
            assertTrue(sanctuary.isSanctuaryActive)
            assertTrue(sanctuary.useWarmDesaturatedPalette)
            assertTrue(sanctuary.hideUnreadBadgeCounts)
            assertEquals(listOf("me", "t-maya", "t-alex"), sanctuary.visibleThreadIds)
            assertEquals(1, sanctuary.foldedNonUrgentChatCount)

            // 5. Anti-habituation drift micro-interrupts never repeat modality back-to-back.
            val firstInterrupt = store.recordDriftAndSelectInterrupt(nowMs = now + 60_000L)
            val secondInterrupt = store.recordDriftAndSelectInterrupt(nowMs = now + 120_000L)
            assertNotNull(firstInterrupt)
            assertNotNull(secondInterrupt)
            assertNotEquals(firstInterrupt!!.kind, secondInterrupt!!.kind)
            assertEquals(3, firstInterrupt.waitingRoomSeconds)
            assertEquals(5, secondInterrupt.waitingRoomSeconds)

            // 6. Early exit < 5m (at +2m) -> zero penalty, quietWindowsKept stays 0, enters 30m
            // anti-nag cooldown!
            now += 2L * 60_000L
            val cooldownState = store.earlyExitOneTap(nowMs = now)
            assertEquals(AloneTimePhase.COOLDOWN, cooldownState.phase)
            assertEquals(30, store.remainingCooldownMinutes(now))
            assertEquals(0, store.momentsLedger.quietWindowsKept)

            // 7. Explicit manual re-entry during COOLDOWN honors user intent immediately; >= 5m
            // session increments Moments Kept!
            now += 5L * 60_000L
            store.startSession(AloneTimeDurationPreset.MINUTES_25, nowMs = now)
            assertEquals(AloneTimePhase.ACTIVE, store.sessionState.phase)
            store.recordShelfOffRampEnjoyed(AloneTimeShelfKind.OFFLINE_HOBBY, nowMs = now + 60_000L)

            // Natural end of 25m window -> enters RE_ENTRY_REFLECTION and increments
            // quietWindowsKept to 1.
            now += 25L * 60_000L
            store.advanceClock(nowMs = now)
            assertEquals(AloneTimePhase.RE_ENTRY_REFLECTION, store.sessionState.phase)
            assertEquals(1, store.momentsLedger.quietWindowsKept)
            assertEquals(1, store.momentsLedger.offlineHobbiesEnjoyed)

            var forwardedNote: String? = null
            store.completeReflectionAndSaveUnwindNote(
                noteText = "Quiet tea and three pages of fiction",
                nowMs = now + 5_000L,
                onForwardNoteToMe = { forwardedNote = it },
            )
            assertEquals("Quiet tea and three pages of fiction", forwardedNote)
            assertEquals(AloneTimePhase.INACTIVE, store.sessionState.phase)
            assertEquals(1, store.momentsLedger.unwindJournalNotesSaved)

            // Fail-closed anti-streak invariant on MomentsKeptLedger JSON.
            assertNull(
                MomentsKeptLedger.parseLocalJson(
                    """{"version":1,"quiet_windows_kept":1,"media_off_ramps_enjoyed":0,"offline_hobbies_enjoyed":0,"immersion_bites_enjoyed":0,"unwind_journal_notes_saved":0,"last_updated_epoch_day":20000,"current_streak":5}"""
                )
            )

            // Reload fresh store from disk -> preserves VIPs and Moments Kept ledger.
            store.flushPendingWrites()
            val reloaded =
                AloneTimeLocalStore(
                    noBackupFilesDir = app.noBackupFilesDir,
                    prefs =
                        app.getSharedPreferences(
                            AloneTimeLocalStore.PREFS_NAME,
                            Context.MODE_PRIVATE,
                        ),
                    selfPeerId = "self-user",
                    zoneIdProvider = { utc },
                    clockMs = { now },
                )
            assertEquals(listOf("peer-maya", "peer-alex"), reloaded.vipPeerIds)
            assertEquals(1, reloaded.momentsLedger.quietWindowsKept)
            assertEquals(1, reloaded.momentsLedger.offlineHobbiesEnjoyed)
            assertEquals(1, reloaded.momentsLedger.unwindJournalNotesSaved)

            // 8. AccountDeletion wipes 100% of files, App Group snapshot keys, and live in-memory
            // state.
            val prefs =
                app.getSharedPreferences(AloneTimeLocalStore.PREFS_NAME, Context.MODE_PRIVATE)
            for (key in AloneTimeConstants.APP_GROUP_SNAPSHOT_KEYS) {
                prefs.edit().putString(key, "sensitive").commit()
            }
            AloneTimeLocalStore.clearForAccountDeletion(app)
            assertFalse(File(app.noBackupFilesDir, AloneTimeLocalStore.DIR_NAME).exists())
            assertTrue(prefs.all.isEmpty())
            assertTrue(reloaded.vipPeerIds.isEmpty())
            assertEquals(MomentsKeptLedger.EMPTY, reloaded.momentsLedger)
            assertEquals(AloneTimePhase.INACTIVE, reloaded.sessionState.phase)
        }
    }

    @Test
    fun universalOmnibarRoutesDeterministicallyAndFiltersCapabilityAtlas() {
        val engine =
            MeBotEngine(
                knownLanguage = "en",
                targetLanguage = "es",
                initialContacts = trustedContacts,
            )
        val controller = UniversalOmnibarController(meEngineProvider = { engine })

        // 1. Empty input -> standard people & messages search.
        assertEquals(OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES, controller.routeDecision.kind)

        // 2. @handle or exact contact name -> FILTER_OR_OPEN_PEER.
        controller.updateQuery("@maya_c")
        assertEquals(OmnibarRouteKind.FILTER_OR_OPEN_PEER, controller.routeDecision.kind)
        assertEquals("peer-maya", controller.routeDecision.matchedPeerId)
        assertTrue(controller.routeDecision.isE2eeSurface)

        // 3. Direct Me command -> ROUTE_ME_COMMAND.
        controller.updateQuery("set downtime 22:30 to 07:00")
        assertEquals(OmnibarRouteKind.ROUTE_ME_COMMAND, controller.routeDecision.kind)
        assertEquals(MeBotIntent.SET_ROUTINE_WINDOW, controller.routeDecision.meIntent)

        // 4. Narrative / tagged note -> ROUTE_ME_JOURNAL.
        controller.updateQuery("note: pick up oat milk #errands")
        assertEquals(OmnibarRouteKind.ROUTE_ME_JOURNAL, controller.routeDecision.kind)

        // 5. Wayfinder query -> ROUTE_WAYFINDER with non-E2EE honesty flag!
        controller.updateQuery("wayfind home")
        assertEquals(OmnibarRouteKind.ROUTE_WAYFINDER, controller.routeDecision.kind)
        assertFalse(controller.routeDecision.isE2eeSurface)

        // 6. Tapping [ ⊞ ] opens Live Capability Atlas and filters all 8 spatial destinations
        // cleanly.
        controller.tapOpenAtlas()
        assertTrue(controller.isAtlasOpen)
        assertEquals(OmnibarRouteKind.OPEN_CAPABILITY_ATLAS, controller.routeDecision.kind)

        val labels =
            mapOf(
                HorizonAtlasDestination.ME to "Me",
                HorizonAtlasDestination.MIRROR to "Mirror",
                HorizonAtlasDestination.ALONE_TIME to "Alone Time",
                HorizonAtlasDestination.BROADCASTS to "Broadcasts",
                HorizonAtlasDestination.APP_THEMES to "App Themes",
                HorizonAtlasDestination.GRAMMAR to "Grammar",
                HorizonAtlasDestination.CUSTOM_SOUNDS to "Custom Sounds",
                HorizonAtlasDestination.ETIQUETTE to "Etiquette",
                HorizonAtlasDestination.SHARE_TARGET to "Share Target",
            )
        assertEquals(9, controller.filterDestinations(labels).size)
        controller.updateAtlasFilter("alone")
        assertEquals(
            listOf(HorizonAtlasDestination.ALONE_TIME),
            controller.filterDestinations(labels),
        )
        controller.dismissAtlas()
        assertFalse(controller.isAtlasOpen)
    }

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("vipi-floor-minus1-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private class FloorMinus1TestApplication(private val rootDir: File) : Application() {
        private val prefsByName = ConcurrentHashMap<String, MemoryPrefs>()

        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(rootDir, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(rootDir, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(rootDir, "cache").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name) { MemoryPrefs() }
    }

    private class MemoryPrefs : SharedPreferences {
        private val map = ConcurrentHashMap<String, Any>()

        override fun getAll(): MutableMap<String, *> = HashMap(map)

        override fun getString(key: String?, defValue: String?): String? =
            (map[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (map[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (map[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (map[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = map.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val staged = LinkedHashMap<String, Any?>()
                private var wipe = false

                override fun putString(key: String?, value: String?) = apply {
                    if (key != null) staged[key] = value
                }

                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                    if (key != null) staged[key] = values?.toSet()
                }

                override fun putInt(key: String?, value: Int) = apply {
                    if (key != null) staged[key] = value
                }

                override fun putLong(key: String?, value: Long) = apply {
                    if (key != null) staged[key] = value
                }

                override fun putFloat(key: String?, value: Float) = apply {
                    if (key != null) staged[key] = value
                }

                override fun putBoolean(key: String?, value: Boolean) = apply {
                    if (key != null) staged[key] = value
                }

                override fun remove(key: String?) = apply {
                    if (key != null) staged[key] = null
                }

                override fun clear() = apply { wipe = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (wipe) map.clear()
                    for ((k, v) in staged) {
                        if (v == null) map.remove(k) else map[k] = v
                    }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }
}
