package co.fallsoft.vipi.mediaradio

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads `qa/protocol/media-radio-vectors-v1.json` directly from disk and verifies 100%
 * cross-platform golden vector parity across Phase 6 Layers 0–6 plus defensive edge branches.
 */
class MediaRadioVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse media-radio vectors at ${file.absolutePath}" }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/media-radio-vectors-v1.json"),
                File("../qa/protocol/media-radio-vectors-v1.json"),
                File("qa/protocol/media-radio-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Missing qa/protocol/media-radio-vectors-v1.json (cwd=${File(".").absolutePath})"
            )
    }

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.optObj(key: String): CollabJsonValue.Obj? =
        entries[key] as? CollabJsonValue.Obj

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.long(key: String): Long =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing long key '$key'" }

    private fun CollabJsonValue.Obj.optLong(key: String): Long? = entries[key]?.asLongOrNull()

    private fun CollabJsonValue.Obj.doubleVal(key: String): Double =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing numeric key '$key'")
        }

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun parseE2eeMeta(raw: CollabJsonValue.Obj?): E2eeTrackMetadata? {
        if (raw == null) return null
        return E2eeTrackMetadata(
            isrc = raw.optStr("isrc"),
            title = raw.optStr("title"),
            artist = raw.optStr("artist"),
            durationMs = raw.optLong("duration_ms"),
        )
    }

    @Test
    fun protocolConstantsAndTotalVectorCountMeetSpecFloor() {
        assertEquals(1L, root.long("schema_version"))
        val c = root.obj("constants")
        assertEquals(MediaLinkExtractor.MAX_URL_UTF8_BYTES.toLong(), c.long("max_url_utf8_bytes"))
        assertEquals(
            MediaLinkExtractor.MAX_EXTRACTED_LINKS_PER_MESSAGE.toLong(),
            c.long("max_extracted_links_per_message"),
        )
        assertEquals(
            MediaLinkExtractor.MAX_YOUTUBE_START_SEC.toLong(),
            c.long("max_youtube_start_sec"),
        )
        assertEquals(
            YouTubeWatchVideosPlanner.MAX_VIDEO_IDS.toLong(),
            c.long("youtube_watch_videos_max_ids"),
        )
        assertEquals(
            SpotifyNonStreamingPlanner.MAX_PLAYLIST_WINDOW.toLong(),
            c.long("spotify_playlist_max_window"),
        )
        assertEquals(
            SpotifyNonStreamingPlanner.DEFAULT_PLAYLIST_NAME,
            c.str("spotify_default_playlist_name"),
        )
        assertEquals(
            SpotifyNonStreamingPlanner.REFRESH_TOKEN_MAX_AGE_MS,
            c.long("spotify_refresh_token_max_age_ms"),
        )
        assertEquals(
            TransientSpotifyMetadata.SPOTIFY_TRANSIENT_TTL_MS,
            c.long("spotify_transient_ttl_ms"),
        )
        assertEquals(
            CrossProviderTrackMatcher.DURATION_TOLERANCE_MS,
            c.long("cross_provider_duration_tolerance_ms"),
        )
        assertEquals(LiveRadioPresenceBeacon.MIN_TTL_MS, c.long("live_radio_min_ttl_ms"))
        assertEquals(LiveRadioPresenceBeacon.DEFAULT_TTL_MS, c.long("live_radio_default_ttl_ms"))
        assertEquals(LiveRadioPresenceBeacon.MAX_TTL_MS, c.long("live_radio_max_ttl_ms"))
        assertEquals(
            WatchTogetherSyncEngine.DRIFT_SEEK_THRESHOLD_MS,
            c.long("watch_together_drift_seek_threshold_ms"),
        )
        assertEquals(
            WatchTogetherSyncEngine.MIN_VIEWPORT_WIDTH_PX.toLong(),
            c.long("watch_together_min_viewport_width_px"),
        )
        assertEquals(
            WatchTogetherSyncEngine.MIN_VIEWPORT_HEIGHT_PX.toLong(),
            c.long("watch_together_min_viewport_height_px"),
        )
        assertEquals(
            WatchTogetherSyncEngine.MAX_CONSECUTIVE_ERROR_SKIPS.toLong(),
            c.long("watch_together_max_consecutive_error_skips"),
        )

        val allowedScopes =
            c.arr("spotify_allowed_non_streaming_scopes").mapNotNull { it.asStringOrNull() }.toSet()
        assertEquals(SpotifyNonStreamingPlanner.ALLOWED_NON_STREAMING_SCOPES, allowedScopes)
        val forbiddenScopes =
            c.arr("spotify_forbidden_streaming_scopes").mapNotNull { it.asStringOrNull() }.toSet()
        assertEquals(SpotifyNonStreamingPlanner.FORBIDDEN_STREAMING_SCOPES, forbiddenScopes)

        val stripped =
            c.arr("history_backup_stripped_vault_kinds").mapNotNull { it.asStringOrNull() }.toSet()
        assertEquals(MediaVaultPersistencePolicy.HISTORY_BACKUP_STRIPPED_VAULT_KINDS, stripped)
        for (kind in stripped) {
            assertTrue(MediaVaultPersistencePolicy.shouldStripVaultKindFromBackup(kind))
        }
        assertFalse(MediaVaultPersistencePolicy.shouldStripVaultKindFromBackup("incoming"))

        val sections =
            listOf(
                "url_extraction_cases",
                "thread_queue_and_lifecycle_cases",
                "youtube_watch_videos_cases",
                "apple_music_planner_cases",
                "spotify_non_streaming_sda_cases",
                "cross_provider_resolution_cases",
                "live_radio_presence_cases",
                "watch_together_sync_cases",
            )
        val totalVectors = sections.sumOf { root.arr(it).size }
        assertTrue("Expected >= 90 golden vectors, got $totalVectors", totalVectors >= 90)
        assertEquals(116, totalVectors)
    }

    @Test
    fun layer0UrlExtractionMatchesAllGoldenVectors() {
        val cases = root.arr("url_extraction_cases")
        assertEquals(34, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            val outcome = MediaLinkExtractor.inspect(c.str("input"))
            assertEquals(id, c.bool("accepted"), outcome.isAccepted)
            assertEquals(id, c.optStr("rejection_reason"), outcome.rejectionReason?.wireName)
            assertEquals(id, c.optStr("provider"), outcome.link?.provider?.wireName)
            assertEquals(id, c.optStr("queue_kind"), outcome.link?.queueKind?.wireName)
            assertEquals(id, c.optStr("provider_track_id"), outcome.link?.providerTrackId)
            assertEquals(id, c.optStr("canonical_url"), outcome.link?.canonicalUrl)
            assertEquals(id, c.optStr("storefront"), outcome.link?.storefront)
            assertEquals(
                id,
                c.optLong("start_timestamp_sec")?.toInt(),
                outcome.link?.startTimestampSec,
            )
        }
    }

    @Test
    fun layer0ThreadQueuesCursorsBackupScrubAndAccountDeletionMatchAllGoldenVectors() {
        val cases = root.arr("thread_queue_and_lifecycle_cases")
        assertEquals(10, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            when (c.str("kind")) {
                "build_queues" -> {
                    val messages = parseQueueMessages(c.arr("messages"))
                    val queues = ThreadMediaQueueEngine.buildQueues(c.str("thread_id"), messages)
                    assertEquals(
                        id,
                        c.arr("expected_music_item_ids").mapNotNull { it.asStringOrNull() },
                        queues.musicQueue.map { it.itemId },
                    )
                    assertEquals(
                        id,
                        c.arr("expected_music_providers").mapNotNull { it.asStringOrNull() },
                        queues.musicQueue.map { it.link.provider.wireName },
                    )
                    assertEquals(
                        id,
                        c.arr("expected_youtube_item_ids").mapNotNull { it.asStringOrNull() },
                        queues.youtubeQueue.map { it.itemId },
                    )
                    assertEquals(
                        id,
                        c.arr("expected_youtube_video_ids").mapNotNull { it.asStringOrNull() },
                        queues.youtubeQueue.map { it.link.providerTrackId },
                    )
                }
                "play_from_here" -> {
                    val messages = parseQueueMessages(c.arr("messages"))
                    val queues = ThreadMediaQueueEngine.buildQueues(c.str("thread_id"), messages)
                    val kind = requireNotNull(MediaQueueKind.fromWire(c.str("queue_kind")))
                    val res =
                        ThreadMediaQueueEngine.playFromHere(
                            queues = queues,
                            queueKind = kind,
                            targetItemId = c.str("target_item_id"),
                            startPositionMs = c.long("start_position_ms"),
                            nowMs = c.long("now_ms"),
                        )
                    assertEquals(id, c.bool("expected_accepted"), res != null)
                    val expCursor = c.optObj("expected_cursor")
                    if (expCursor == null) {
                        assertNull(id, res)
                    } else {
                        requireNotNull(res)
                        assertEquals(id, expCursor.str("item_id"), res.cursor.itemId)
                        assertEquals(id, expCursor.long("position_ms"), res.cursor.positionMs)
                        assertEquals(id, expCursor.long("updated_at_ms"), res.cursor.updatedAtMs)
                        assertEquals(
                            id,
                            c.arr("expected_slice_item_ids").mapNotNull { it.asStringOrNull() },
                            res.activeSlice.map { it.itemId },
                        )
                    }
                }
                "cursor_reconcile_on_delete" -> {
                    val messages = parseQueueMessages(c.arr("messages"))
                    val rawExisting = c.obj("existing_music_cursor")
                    val existing =
                        PlaybackCursor(
                            itemId = rawExisting.str("item_id"),
                            positionMs = rawExisting.long("position_ms"),
                            updatedAtMs = rawExisting.long("updated_at_ms"),
                        )
                    val queues =
                        ThreadMediaQueueEngine.buildQueues(
                            threadId = c.str("thread_id"),
                            messages = messages,
                            existingMusicCursor = existing,
                        )
                    val exp = c.optObj("expected_reconciled_cursor")
                    if (exp == null) {
                        assertNull(id, queues.musicCursor)
                    } else {
                        val actual = requireNotNull(queues.musicCursor)
                        assertEquals(id, exp.str("item_id"), actual.itemId)
                        assertEquals(id, exp.long("position_ms"), actual.positionMs)
                        assertEquals(id, exp.long("updated_at_ms"), actual.updatedAtMs)
                    }
                }
                "backup_scrub_spotify" -> {
                    val link = requireNotNull(MediaLinkExtractor.extract(c.str("provider_url")))
                    val e2ee = parseE2eeMeta(c.optObj("e2ee_metadata"))
                    val transient =
                        c.optObj("transient_spotify")?.let { t ->
                            TransientSpotifyMetadata(
                                spotifyTrackId = t.str("spotify_track_id"),
                                title = t.optStr("title"),
                                artist = t.optStr("artist"),
                                artworkUrl = t.optStr("artwork_url"),
                                fetchedAtMs = t.long("fetched_at_ms"),
                            )
                        }
                    val queueItem =
                        MediaQueueItem(
                            itemId = "m1:0",
                            messageId = "m1",
                            trackIndex = 0,
                            createdAtMs = 1000L,
                            senderUserId = "u1",
                            link = link,
                            e2eeMetadata = e2ee,
                            transientSpotifyMetadata = transient,
                        )
                    val scrubbed = queueItem.scrubbedForHistoryBackup()
                    assertEquals(
                        id,
                        c.bool("expected_backup_e2ee_metadata_present"),
                        scrubbed.e2eeMetadata != null,
                    )
                    assertEquals(
                        id,
                        c.bool("expected_backup_transient_present"),
                        scrubbed.transientSpotifyMetadata != null,
                    )
                    c.optStr("expected_backup_normalized_isrc")?.let { expectedIsrc ->
                        assertEquals(id, expectedIsrc, scrubbed.e2eeMetadata?.isrc)
                    }
                }
                "transient_ttl" -> {
                    val entry =
                        TransientSpotifyMetadata(
                            spotifyTrackId = "4uLU6hMCjMI75M1A2tKUQC",
                            title = "Song",
                            artist = "Artist",
                            artworkUrl = "https://i.scdn.co/image/abc",
                            fetchedAtMs = c.long("fetched_at_ms"),
                        )
                    assertEquals(
                        id,
                        c.bool("expected_alive"),
                        !entry.isExpired(c.long("check_alive_at_ms")),
                    )
                    assertEquals(
                        id,
                        c.bool("expected_expired"),
                        entry.isExpired(c.long("check_expired_at_ms")),
                    )
                }
                "account_deletion" -> {
                    val count = c.long("initial_thread_count").toInt()
                    val threads =
                        (1..count).associate { idx ->
                            val tid = "thread-$idx"
                            tid to
                                ThreadMediaQueues(
                                    threadId = tid,
                                    musicQueue = emptyList(),
                                    youtubeQueue = emptyList(),
                                )
                        }
                    val populated =
                        AccountMediaRadioState(
                            musicProvider =
                                MusicProviderPreference.fromWire(c.str("initial_music_provider")),
                            threadsById = threads,
                            hasSpotifyRefreshToken = c.bool("initial_has_refresh_token"),
                            vipiRadioPlaylistId = c.optStr("initial_playlist_id"),
                            transientSpotifyCache =
                                mapOf(
                                    "4uLU6hMCjMI75M1A2tKUQC" to
                                        TransientSpotifyMetadata(
                                            "4uLU6hMCjMI75M1A2tKUQC",
                                            "T",
                                            "A",
                                            null,
                                            1000L,
                                        )
                                ),
                            crossProviderCache =
                                mapOf("apple:617154366" to "22charSpotifyTrackId01"),
                            activePresenceThreads = setOf("thread-1"),
                            activeWatchTogetherSessions = setOf("sess-1"),
                        )
                    assertFalse(populated.isCompletelyErased)
                    val erased = populated.eraseForAccountDeletion()
                    assertEquals(
                        id,
                        c.str("expected_erased_provider"),
                        erased.musicProvider.wireName,
                    )
                    assertEquals(
                        id,
                        c.bool("expected_is_completely_erased"),
                        erased.isCompletelyErased,
                    )
                }
                else -> error("Unknown lifecycle case kind in $id")
            }
        }
    }

    @Test
    fun layer1YouTubeWatchVideosPlannerMatchesAllGoldenVectors() {
        val cases = root.arr("youtube_watch_videos_cases")
        assertEquals(10, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            when (c.str("kind")) {
                "plan_queue" -> {
                    val videoIds = c.arr("video_ids").mapNotNull { it.asStringOrNull() }
                    val queue = videoIds.mapIndexed { idx, vid ->
                        val link =
                            requireNotNull(
                                MediaLinkExtractor.extract("https://www.youtube.com/watch?v=$vid")
                            )
                        MediaQueueItem(
                            itemId = "yt-$idx:0",
                            messageId = "yt-$idx",
                            trackIndex = 0,
                            createdAtMs = (idx + 1) * 1000L,
                            senderUserId = "u1",
                            link = link,
                        )
                    }
                    val cursorItemId = c.optLong("cursor_index")?.toInt()?.let { "yt-$it:0" }
                    val plan =
                        requireNotNull(YouTubeWatchVideosPlanner.planFromQueue(queue, cursorItemId))
                    assertEquals(id, c.str("expected_start_video_id"), plan.videoIds.first())
                    assertEquals(id, c.long("expected_slice_count").toInt(), plan.videoIds.size)
                    c.optStr("expected_last_video_id")?.let { lastVid ->
                        assertEquals(id, lastVid, plan.videoIds.last())
                    }
                    c.optStr("expected_watch_videos_url")?.let { url ->
                        assertEquals(id, url, plan.watchVideosUrl)
                    }
                    c.optStr("expected_fallback_url")?.let { fb ->
                        assertEquals(id, fb, plan.fallbackSingleVideoUrl)
                    }
                    assertEquals(id, c.bool("expected_cacheable"), plan.cacheable)
                    assertFalse(id, plan.followRedirectsAutomatically)
                }
                "resolve_redirect" -> {
                    val res =
                        YouTubeWatchVideosPlanner.resolveRedirectOrFallback(
                            statusCode = c.optLong("status_code")?.toInt(),
                            locationHeader = c.optStr("location_header"),
                            expectedFirstVideoId = c.str("expected_first_video_id"),
                            fallbackSingleVideoUrl = c.str("fallback_url"),
                        )
                    assertEquals(id, c.str("expected_launch_url"), res.launchUrl)
                    assertEquals(id, c.optStr("expected_tlgg_id"), res.tlggPlaylistId)
                    assertEquals(id, c.bool("expected_used_fallback"), res.usedFallback)
                    assertEquals(id, c.bool("expected_cacheable"), res.cacheable)
                }
                else -> error("Unknown youtube case kind in $id")
            }
        }
    }

    @Test
    fun layer2AppleMusicQueuePlannerMatchesAllGoldenVectors() {
        val cases = root.arr("apple_music_planner_cases")
        assertEquals(5, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            val platform = requireNotNull(ClientOsPlatform.fromWire(c.str("platform")))
            val storefronts = c.arr("item_storefronts").mapNotNull { it.asStringOrNull() }
            val songIds = c.arr("song_ids").mapNotNull { it.asStringOrNull() }
            val items = songIds.mapIndexed { idx, sid ->
                val sf = storefronts[idx]
                val link =
                    requireNotNull(
                        MediaLinkExtractor.extract("https://music.apple.com/$sf/song/$sid")
                    )
                MediaQueueItem(
                    itemId = "msg-${idx + 1}:0",
                    messageId = "msg-${idx + 1}",
                    trackIndex = 0,
                    createdAtMs = (idx + 1) * 1000L,
                    senderUserId = "u1",
                    link = link,
                )
            }
            val plan =
                AppleMusicQueuePlanner.planQueueHandoff(
                    platform = platform,
                    userStorefront = c.optStr("user_storefront"),
                    itemsFromCursor = items,
                    threadId = c.str("thread_id"),
                    activePlayingThreadId = c.optStr("active_playing_thread_id"),
                    currentSystemEntryItemId = c.optStr("current_entry_item_id"),
                    allThreadMusicItemIds = items.mapTo(HashSet()) { it.itemId },
                )
            assertEquals(id, c.bool("expected_supported"), plan.supportedOnPlatform)
            assertEquals(
                id,
                c.bool("expected_needs_find_equivalents"),
                plan.needsFindEquivalents,
            )
            assertEquals(id, c.bool("expected_should_append_tail"), plan.shouldAppendTailLive)
        }
    }

    @Test
    fun layer3SpotifyNonStreamingSdaPlannerMatchesAllGoldenVectors() {
        val cases = root.arr("spotify_non_streaming_sda_cases")
        assertEquals(12, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            when (c.str("kind")) {
                "handoff_plan" -> {
                    val session =
                        SpotifyNonStreamingPlanner.evaluateSessionState(
                            hasRefreshToken = c.bool("has_refresh_token"),
                            tokenIssuedAtMs = c.optLong("token_issued_at_ms"),
                            nowMs = c.long("now_ms"),
                            lastOAuthErrorCode = c.optStr("last_oauth_error"),
                        )
                    val trackIds = c.arr("track_ids").mapNotNull { it.asStringOrNull() }
                    val plan =
                        SpotifyNonStreamingPlanner.planHandoff(
                            sessionState = session,
                            spotifyTrackIdsFromCursor = trackIds,
                            existingVipiRadioPlaylistId = c.optStr("existing_playlist_id"),
                        )
                    assertEquals(id, c.str("expected_session_state"), plan.sessionState.wireName)
                    assertEquals(
                        id,
                        c.bool("expected_reconnect_prompt"),
                        plan.requiresInlineReconnectPrompt,
                    )
                    assertEquals(id, c.long("expected_uri_count").toInt(), plan.trackUris.size)
                    val expSteps =
                        c.arr("expected_steps").map { s ->
                            val so = s as CollabJsonValue.Obj
                            SpotifyApiStep(so.str("method"), so.str("path"))
                        }
                    assertEquals(id, expSteps, plan.apiSteps)
                    for (step in plan.apiSteps) {
                        assertTrue(
                            "Planned step must satisfy Non-Streaming SDA guard: $step",
                            SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint(
                                step.method,
                                step.path,
                            ),
                        )
                    }
                    assertEquals(id, c.optStr("expected_deep_link"), plan.deepLinkUrl)
                    assertEquals(
                        id,
                        c.bool("expected_uses_remote_playback_wake"),
                        plan.usesRemotePlaybackWakeEndpoint,
                    )
                }
                "endpoint_guard" -> {
                    assertEquals(
                        id,
                        c.bool("expected_allowed"),
                        SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint(
                            c.str("method"),
                            c.str("path"),
                        ),
                    )
                }
                "scope_guard" -> {
                    val scopes = c.arr("scopes").mapNotNull { it.asStringOrNull() }
                    assertEquals(
                        id,
                        c.bool("expected_allowed"),
                        SpotifyNonStreamingPlanner.areScopesCompliant(scopes),
                    )
                }
                else -> error("Unknown spotify case kind in $id")
            }
        }
    }

    @Test
    fun layer4CrossProviderResolutionAndFuzzyMatcherMatchAllGoldenVectors() {
        val cases = root.arr("cross_provider_resolution_cases")
        assertEquals(22, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            when (c.str("kind")) {
                "lazy_plan" -> {
                    val trigger = requireNotNull(ResolutionTrigger.fromWire(c.str("trigger")))
                    val receiver = MusicProviderPreference.fromWire(c.str("receiver_provider"))
                    val link = requireNotNull(MediaLinkExtractor.extract(c.str("link_url")))
                    val meta = parseE2eeMeta(c.optObj("e2ee_metadata"))
                    val plan =
                        CrossProviderTrackMatcher.planLazyResolution(
                            trigger = trigger,
                            receiverProvider = receiver,
                            link = link,
                            e2eeMetadata = meta,
                            cachedTargetTrackId = c.optStr("cached_target_id"),
                        )
                    assertEquals(id, c.str("expected_strategy"), plan.strategy.wireName)
                    assertEquals(
                        id,
                        c.long("expected_max_network_calls").toInt(),
                        plan.estimatedMaxNetworkCalls,
                    )
                    assertEquals(
                        id,
                        c.bool("expected_hydrate_source"),
                        plan.hydrateSourceViaKeylessEndpoint,
                    )
                    assertEquals(id, c.optStr("expected_isrc_query"), plan.normalizedIsrcQuery)
                }
                "match_candidates" -> {
                    val srcObj = c.obj("source")
                    val source =
                        TrackMatchDescriptor(
                            trackId = srcObj.str("track_id"),
                            isrc = srcObj.optStr("isrc"),
                            title = srcObj.str("title"),
                            artist = srcObj.str("artist"),
                            durationMs = srcObj.optLong("duration_ms"),
                        )
                    val candidates =
                        c.arr("candidates").map { candItem ->
                            val co = candItem as CollabJsonValue.Obj
                            TrackMatchDescriptor(
                                trackId = co.str("track_id"),
                                isrc = co.optStr("isrc"),
                                title = co.str("title"),
                                artist = co.str("artist"),
                                durationMs = co.optLong("duration_ms"),
                            )
                        }
                    val outcome = CrossProviderTrackMatcher.matchBestCandidate(source, candidates)
                    assertEquals(id, c.optStr("expected_matched_id"), outcome.matchedTrackId)
                    assertEquals(id, c.optStr("expected_method"), outcome.method?.wireName)
                }
                else -> error("Unknown cross-provider case kind in $id")
            }
        }
    }

    @Test
    fun layer5LiveRadioPresenceReducerMatchesAllGoldenVectors() {
        val cases = root.arr("live_radio_presence_cases")
        assertEquals(9, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            when (c.str("kind")) {
                "reduce_presence",
                "tune_in_specific" -> {
                    val threadId = c.str("thread_id")
                    val queue = parsePresenceMusicQueue(threadId, c.arr("queue_messages"))
                    val trust =
                        c.obj("trust").entries.mapValues { (_, v) ->
                            val vo = v as CollabJsonValue.Obj
                            MediaPeerTrust(
                                isTrusted = vo.bool("is_trusted"),
                                isBlocked = vo.bool("is_blocked"),
                            )
                        }
                    val beacons =
                        c.arr("beacons").map { bItem ->
                            val bo = bItem as CollabJsonValue.Obj
                            LiveRadioPresenceBeacon(
                                threadId = bo.str("thread_id"),
                                userId = bo.str("user_id"),
                                displayName = bo.str("display_name"),
                                isListening = bo.bool("is_listening"),
                                inThreadRadio = bo.bool("in_thread_radio"),
                                queueItemId = bo.optStr("queue_item_id"),
                                provider = bo.optStr("provider")?.let(MediaLinkProvider::fromWire),
                                providerTrackId = bo.optStr("provider_track_id"),
                                isrc = bo.optStr("isrc"),
                                trackTitle = bo.optStr("track_title"),
                                artistName = bo.optStr("artist_name"),
                                emittedAtMs = bo.long("emitted_at_ms"),
                                ttlMs = bo.long("ttl_ms"),
                            )
                        }
                    val state =
                        LiveRadioPresenceEngine.reducePresence(
                            threadId = threadId,
                            selfUserId = c.str("self_user_id"),
                            nowMs = c.long("now_ms"),
                            beacons = beacons,
                            trustByUserId = trust,
                            threadMusicQueue = queue,
                        )
                    if (c.str("kind") == "reduce_presence") {
                        assertEquals(
                            id,
                            c.arr("expected_active_user_ids").mapNotNull { it.asStringOrNull() },
                            state.activeListeners.map { it.userId },
                        )
                        assertEquals(id, c.optStr("expected_pill_text"), state.calmPillText)
                        val expAvatars =
                            c.obj("expected_avatars_by_item").entries.mapValues { (_, arrVal) ->
                                (arrVal as CollabJsonValue.Arr).items.mapNotNull {
                                    it.asStringOrNull()
                                }
                            }
                        val actualAvatars =
                            state.avatarsByItemId.mapValues { (_, list) ->
                                list.map { it.userId }
                            }
                        assertEquals(id, expAvatars, actualAvatars)

                        val tuneIn =
                            LiveRadioPresenceEngine.resolveTuneInTarget(
                                presence = state,
                                threadMusicQueue = queue,
                                nowMs = c.long("now_ms"),
                            )
                        assertEquals(
                            id,
                            c.optStr("expected_tune_in_default_item_id"),
                            tuneIn?.targetItemId,
                        )
                        assertEquals(
                            id,
                            c.optLong("expected_tune_in_position_ms"),
                            tuneIn?.cursor?.positionMs,
                        )
                    } else {
                        val tuneIn =
                            requireNotNull(
                                LiveRadioPresenceEngine.resolveTuneInTarget(
                                    presence = state,
                                    threadMusicQueue = queue,
                                    nowMs = c.long("now_ms"),
                                    preferredUserId = c.str("preferred_user_id"),
                                )
                            )
                        assertEquals(id, c.str("expected_target_item_id"), tuneIn.targetItemId)
                        assertEquals(
                            id,
                            c.long("expected_cursor_position_ms"),
                            tuneIn.cursor.positionMs,
                        )
                    }
                }
                "beacon_wire_codec" -> {
                    val decoded = LiveRadioPresenceBeacon.decodeWire(c.str("raw_json"))
                    assertEquals(id, c.bool("expected_valid"), decoded != null)
                    if (decoded != null) {
                        assertEquals(id, c.long("expected_clamped_ttl_ms"), decoded.ttlMs)
                        assertEquals(id, c.optStr("expected_normalized_isrc"), decoded.isrc)
                        val reEncoded = decoded.toCanonicalJson()
                        assertEquals(id, decoded, LiveRadioPresenceBeacon.decodeWire(reEncoded))
                    }
                }
                else -> error("Unknown live radio case kind in $id")
            }
        }
    }

    @Test
    fun layer6WatchTogetherSyncAndCommentsMatchAllGoldenVectors() {
        val cases = root.arr("watch_together_sync_cases")
        assertEquals(14, cases.size)
        for (item in cases) {
            val c = item as CollabJsonValue.Obj
            val id = c.str("id")
            when (c.str("kind")) {
                "drift_eval" -> {
                    val anchor = parseAnchor(c.obj("anchor"))
                    val syncedNow =
                        WatchTogetherSyncEngine.syncedNowMs(
                            c.long("local_clock_ms"),
                            c.long("ntp_offset_ms"),
                        )
                    val decision =
                        WatchTogetherSyncEngine.evaluateDrift(
                            anchor = anchor,
                            syncedNowMs = syncedNow,
                            localVideoId = c.optStr("local_video_id"),
                            localPositionMs = c.long("local_position_ms"),
                            localIsPlaying = c.bool("local_is_playing"),
                            videoDurationMs = c.optLong("video_duration_ms"),
                        )
                    assertEquals(id, c.long("expected_position_ms"), decision.expectedPositionMs)
                    assertEquals(id, c.str("expected_action"), decision.action.wireName)
                    assertEquals(id, c.optLong("expected_seek_to_ms"), decision.seekToMs)
                    assertEquals(id, c.bool("expected_should_play"), decision.shouldPlay)
                }
                "lww_conflict" -> {
                    val winner =
                        WatchTogetherSyncEngine.resolveAnchorConflict(
                            current = parseAnchor(c.obj("current")),
                            incoming = parseAnchor(c.obj("incoming")),
                            hostUserId = c.str("host_user_id"),
                        )
                    assertEquals(id, c.str("expected_winner_actor"), winner.actorUserId)
                    assertEquals(id, c.long("expected_winner_revision"), winner.revision)
                    assertEquals(id, c.bool("expected_winner_playing"), winner.playing)
                }
                "iframe_error" -> {
                    val videoIds = c.arr("queue_video_ids").mapNotNull { it.asStringOrNull() }
                    val queue = videoIds.mapIndexed { idx, vid ->
                        MediaQueueItem(
                            itemId = "yt-$idx:0",
                            messageId = "yt-$idx",
                            trackIndex = 0,
                            createdAtMs = (idx + 1) * 1000L,
                            senderUserId = "u-host",
                            link =
                                requireNotNull(
                                    MediaLinkExtractor.extract(
                                        "https://www.youtube.com/watch?v=$vid"
                                    )
                                ),
                        )
                    }
                    val curIdx = c.long("current_index").toInt()
                    val anchor =
                        WatchTogetherAnchorState(
                            sessionId = "sess-err",
                            videoId = videoIds[curIdx],
                            queueItemId = "yt-$curIdx:0",
                            playing = true,
                            anchorPositionMs = 15000L,
                            anchorServerEpochMs = 1990000L,
                            revision = 2L,
                            actorUserId = "u-host",
                        )
                    val res =
                        WatchTogetherSyncEngine.handleIframeError(
                            errorCode = c.long("error_code").toInt(),
                            currentAnchor = anchor,
                            youtubeQueue = queue,
                            syncedNowMs = c.long("synced_now_ms"),
                            actorUserId = c.str("actor_user_id"),
                            hasValidHttpsOriginBaseUrl = c.bool("has_https_origin"),
                            consecutiveErrorCount = c.long("consecutive_errors").toInt(),
                        )
                    assertEquals(id, c.str("expected_action"), res.action.wireName)
                    assertEquals(id, c.str("expected_next_video_id"), res.nextAnchor.videoId)
                    assertEquals(id, c.bool("expected_next_playing"), res.nextAnchor.playing)
                    assertEquals(id, c.str("expected_fallback_url"), res.fallbackNativeUrl)
                }
                "webview_policy" -> {
                    val checkSetup = { obj: CollabJsonValue.Obj ->
                        WatchTogetherSyncEngine.isCompliantWebViewSetup(
                            baseUrl = obj.str("base_url"),
                            viewportWidthPx = obj.long("width_px").toInt(),
                            viewportHeightPx = obj.long("height_px").toInt(),
                            hasOverlayOccludingPlayer = obj.bool("has_overlay"),
                            playsInlineEnabled = obj.bool("plays_inline"),
                        )
                    }
                    assertEquals(
                        id,
                        c.bool("expected_valid_setup"),
                        checkSetup(c.obj("valid_setup")),
                    )
                    assertEquals(
                        id,
                        c.bool("expected_file_origin_setup"),
                        checkSetup(c.obj("invalid_file_origin_setup")),
                    )
                    assertEquals(
                        id,
                        c.bool("expected_small_box_setup"),
                        checkSetup(c.obj("invalid_small_box_setup")),
                    )
                    assertEquals(
                        id,
                        c.bool("expected_pause_when_host_paused"),
                        WatchTogetherSyncEngine.shouldPauseWebViewOnHostBackground(false),
                    )
                    assertEquals(
                        id,
                        c.bool("expected_pause_when_host_resumed"),
                        WatchTogetherSyncEngine.shouldPauseWebViewOnHostBackground(true),
                    )
                }
                "comments" -> {
                    val activeVideoId = c.str("active_video_id")
                    val durationMs = c.long("video_duration_ms")
                    val comments =
                        c.arr("comments").map { cm ->
                            val co = cm as CollabJsonValue.Obj
                            WatchTogetherComment(
                                commentId = co.str("comment_id"),
                                videoId = co.str("video_id"),
                                authorUserId = co.str("author_user_id"),
                                atMs = co.long("at_ms"),
                                text = co.str("text"),
                                createdAtMs = co.long("created_at_ms"),
                            )
                        }
                    val sorted =
                        WatchTogetherSyncEngine.sortCommentsForVideo(comments, activeVideoId)
                    assertEquals(
                        id,
                        c.arr("expected_sorted_comment_ids").mapNotNull { it.asStringOrNull() },
                        sorted.map { it.commentId },
                    )
                    assertEquals(
                        id,
                        c.arr("expected_clamped_seeks_ms").mapNotNull { it.asLongOrNull() },
                        sorted.map {
                            WatchTogetherSyncEngine.clampSeekToComment(
                                it,
                                activeVideoId,
                                durationMs,
                            )
                        },
                    )
                    val wrongVideoComment = comments.first { it.videoId != activeVideoId }
                    assertEquals(
                        id,
                        c.optLong("expected_other_video_seek_ms"),
                        WatchTogetherSyncEngine.clampSeekToComment(
                            wrongVideoComment,
                            activeVideoId,
                            durationMs,
                        ),
                    )
                }
                else -> error("Unknown watch together case kind in $id")
            }
        }
    }

    @Test
    fun defensiveEdgeBranchesCoverCacheHitLigaturesCircuitBreakerAndLwwTiebreaks() {
        // URL extractor edge branches: empty, oversize, control chars, IPv6, traversal, percent
        // decode
        assertEquals(
            MediaUrlRejectionReason.EMPTY_OR_OVERSIZE,
            MediaLinkExtractor.inspect("   ").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.EMPTY_OR_OVERSIZE,
            MediaLinkExtractor.inspect("https://open.spotify.com/track/" + "a".repeat(2100))
                .rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.CONTROL_OR_WHITESPACE,
            MediaLinkExtractor.inspect("https://open.spotify.com/track/4uLU6hMCjMI\u000775M1A2tKUQ")
                .rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNSAFE_SCHEME,
            MediaLinkExtractor.inspect("not_a_url_at_all").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNTRUSTED_HOST,
            MediaLinkExtractor.inspect("https://[::1]/watch?v=dQw4w9WgXcQ").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNTRUSTED_HOST,
            MediaLinkExtractor.inspect(
                    "https://open.spotify.com\\@evil.com/track/4uLU6hMCjMI75M1A2tKUQC"
                )
                .rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND,
            MediaLinkExtractor.inspect("https://open.spotify.com/../track/4uLU6hMCjMI75M1A2tKUQC")
                .rejectionReason,
        )
        val pctDecoded = MediaLinkExtractor.extract("https://youtu.be/dQw4w9WgXcQ?t=1m%330s")
        assertNotNull(pctDecoded)
        assertNull(MediaLinkExtractor.parseYouTubeTimestampSeconds("10s5m"))
        assertNull(MediaLinkExtractor.parseYouTubeTimestampSeconds("99h"))

        // Lazy resolution CACHE_HIT and FUZZY_SEARCH_ONLY branches
        val appleLink =
            requireNotNull(
                MediaLinkExtractor.extract("https://music.apple.com/us/song/first-love/1440857781")
            )
        val cachePlan =
            CrossProviderTrackMatcher.planLazyResolution(
                trigger = ResolutionTrigger.ON_USER_TAP,
                receiverProvider = MusicProviderPreference.SPOTIFY,
                link = appleLink,
                e2eeMetadata = E2eeTrackMetadata(title = "First Love", artist = "Hikaru Utada"),
                cachedTargetTrackId = "7GhIk7Il098yCjg4BQjzvb",
            )
        assertEquals(LazyResolutionStrategy.CACHE_HIT, cachePlan.strategy)
        assertEquals(0, cachePlan.estimatedMaxNetworkCalls)

        val fuzzyOnlyPlan =
            CrossProviderTrackMatcher.planLazyResolution(
                trigger = ResolutionTrigger.ON_USER_TAP,
                receiverProvider = MusicProviderPreference.SPOTIFY,
                link = appleLink,
                e2eeMetadata = E2eeTrackMetadata(title = "First Love", artist = "Hikaru Utada"),
                cachedTargetTrackId = null,
            )
        assertEquals(LazyResolutionStrategy.FUZZY_SEARCH_ONLY, fuzzyOnlyPlan.strategy)
        assertEquals(1, fuzzyOnlyPlan.estimatedMaxNetworkCalls)

        // Ligatures & contractions in CrossProviderTrackMatcher
        assertEquals(
            "strasse aeon coeur royksopp lodz dor thule",
            CrossProviderTrackMatcher.foldUnicodeText("Straße Æon Cœur Röyksopp Łódź Đor Þule"),
        )
        val ligMatch =
            CrossProviderTrackMatcher.matchBestCandidate(
                source =
                    TrackMatchDescriptor(
                        trackId = "s1",
                        title = "Don’t Stop Moving (Straße)",
                        artist = "Röyksopp",
                        durationMs = 200_000L,
                    ),
                candidates =
                    listOf(
                        TrackMatchDescriptor(
                            trackId = "c1",
                            title = "Dont Stop Moving (Strasse)",
                            artist = "Royksopp",
                            durationMs = 201_000L,
                        )
                    ),
            )
        assertEquals("c1", ligMatch.matchedTrackId)

        // Watch Together circuit breaker & peer-vs-peer LWW tiebreakers
        val ytItem =
            MediaQueueItem(
                itemId = "yt-0:0",
                messageId = "yt-0",
                trackIndex = 0,
                createdAtMs = 1000L,
                senderUserId = "u1",
                link = requireNotNull(MediaLinkExtractor.extract("https://youtu.be/dQw4w9WgXcQ")),
            )
        val baseAnchor =
            WatchTogetherAnchorState(
                sessionId = "s1",
                videoId = "dQw4w9WgXcQ",
                queueItemId = "yt-0:0",
                playing = true,
                anchorPositionMs = 5000L,
                anchorServerEpochMs = 100_000L,
                revision = 1L,
                actorUserId = "peer-a",
            )
        val cbRes =
            WatchTogetherSyncEngine.handleIframeError(
                errorCode = 150,
                currentAnchor = baseAnchor,
                youtubeQueue = listOf(ytItem),
                syncedNowMs = 105_000L,
                actorUserId = "peer-a",
                hasValidHttpsOriginBaseUrl = true,
                consecutiveErrorCount = 3,
            )
        assertEquals(WatchTogetherErrorAction.CIRCUIT_BREAKER_OPEN_NATIVE, cbRes.action)

        val peerB = baseAnchor.copy(actorUserId = "peer-b")
        assertEquals(
            "peer-b",
            WatchTogetherSyncEngine.resolveAnchorConflict(baseAnchor, peerB, hostUserId = "host")
                .actorUserId,
        )
        val pausedSamePeer = baseAnchor.copy(playing = false)
        assertFalse(
            WatchTogetherSyncEngine.resolveAnchorConflict(
                    baseAnchor,
                    pausedSamePeer,
                    hostUserId = "host",
                )
                .playing
        )

        // Live Radio provider+trackId fallback match without ISRC or explicit queueItemId
        val spItem =
            MediaQueueItem(
                itemId = "sp-0:0",
                messageId = "sp-0",
                trackIndex = 0,
                createdAtMs = 1000L,
                senderUserId = "u-alex",
                link =
                    requireNotNull(
                        MediaLinkExtractor.extract(
                            "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"
                        )
                    ),
            )
        val radioState =
            LiveRadioPresenceEngine.reducePresence(
                threadId = "t1",
                selfUserId = "me",
                nowMs = 50_000L,
                beacons =
                    listOf(
                        LiveRadioPresenceBeacon(
                            threadId = "t1",
                            userId = "u-alex",
                            displayName = "Alex",
                            isListening = true,
                            inThreadRadio = true,
                            provider = MediaLinkProvider.SPOTIFY,
                            providerTrackId = "4uLU6hMCjMI75M1A2tKUQC",
                            emittedAtMs = 40_000L,
                        )
                    ),
                trustByUserId = mapOf("u-alex" to MediaPeerTrust(isTrusted = true)),
                threadMusicQueue = listOf(spItem),
            )
        assertEquals("1 listening · Alex", radioState.calmPillText)
        assertEquals(listOf("u-alex"), radioState.avatarsByItemId["sp-0:0"]?.map { it.userId })
        assertEquals(
            spItem.transientSpotifyMetadata,
            spItem.activeTransientSpotifyMetadata(50_000L),
        )
    }

    @Test
    fun mutationKillingLifecycleAndSecurityBranches() {
        assertEquals(
            MusicProviderPreference.SPOTIFY,
            MusicProviderPreference.parseStrict("spotify"),
        )
        assertNull(MusicProviderPreference.parseStrict("tidal"))
        assertNull(CrossProviderTrackMatcher.normalizeIsrc("USRC1760783!"))
        assertEquals(
            MediaUrlRejectionReason.UNSAFE_SCHEME,
            MediaLinkExtractor.inspect("http:opaque").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNSAFE_SCHEME,
            MediaLinkExtractor.inspect("https:opaque").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.INVALID_TRACK_ID,
            MediaLinkExtractor.inspect("spotify:track:short").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND,
            MediaLinkExtractor.inspect("https://music.apple.com/12/song/1440857781")
                .rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND,
            MediaLinkExtractor.inspect("https://music.apple.com/us/album/notnumeric?i=1440857781")
                .rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.INVALID_TRACK_ID,
            MediaLinkExtractor.inspect("https://music.apple.com/us/album/617154241?i=bad")
                .rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.INVALID_TRACK_ID,
            MediaLinkExtractor.inspect("https://music.apple.com/us/song/bad").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND,
            MediaLinkExtractor.inspect("https://music.apple.com/us/playlist/pl.123/456")
                .rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.INVALID_VIDEO_ID,
            MediaLinkExtractor.inspect("https://www.youtube.com/shorts/short").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNSUPPORTED_RESOURCE_KIND,
            MediaLinkExtractor.inspect("https://youtu.be/").rejectionReason,
        )
        assertEquals(
            MediaUrlRejectionReason.UNTRUSTED_HOST,
            MediaLinkExtractor.inspect("https://localhost/watch?v=dQw4w9WgXcQ").rejectionReason,
        )
        assertNotNull(MediaLinkExtractor.extract("https://youtu.be/dQw4w9WgXcQ?flag&bad=%ZZ&t=1m"))

        // YouTube playFromHere + cursor wrap-to-first when tail item is deleted
        val queues =
            ThreadMediaQueueEngine.buildQueues(
                threadId = "t-yt",
                messages =
                    listOf(
                        ThreadMessageMediaInput(
                            "m1",
                            1000L,
                            "u1",
                            "https://youtu.be/dQw4w9WgXcQ",
                        ),
                        ThreadMessageMediaInput(
                            "m2",
                            2000L,
                            "u2",
                            "https://youtu.be/9bZkp7q19f0",
                            isDeleted = true,
                        ),
                    ),
                existingYoutubeCursor = PlaybackCursor("m2:0", 5000L, 9000L),
            )
        assertEquals("m1:0", queues.youtubeCursor?.itemId)
        val ytPlay =
            requireNotNull(
                ThreadMediaQueueEngine.playFromHere(
                    queues,
                    MediaQueueKind.YOUTUBE,
                    "m1:0",
                    2000L,
                    12000L,
                )
            )
        assertEquals("m1:0", ytPlay.queues.youtubeCursor?.itemId)

        // YouTube empty queue + port 443 redirect + Spotify search/invalid endpoints
        assertNull(YouTubeWatchVideosPlanner.planFromQueue(emptyList()))
        val port443Redirect =
            YouTubeWatchVideosPlanner.resolveRedirectOrFallback(
                statusCode = 303,
                locationHeader =
                    "https://www.youtube.com:443/watch?v=dQw4w9WgXcQ&list=TLGGp9x8Z7w6V5u4",
                expectedFirstVideoId = "dQw4w9WgXcQ",
                fallbackSingleVideoUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            )
        assertFalse(port443Redirect.usedFallback)
        assertFalse(SpotifyNonStreamingPlanner.areScopesCompliant(emptyList()))
        assertTrue(SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint("GET", "/v1/search"))
        assertFalse(
            SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint("DELETE", "/v1/unknown")
        )

        // Fuzzy matcher empty candidates, trackId tiebreak, and partial artist overlap
        val src =
            TrackMatchDescriptor(
                "s",
                title = "Song",
                artist = "Alpha & Beta",
                durationMs = 180_000L,
            )
        assertNull(CrossProviderTrackMatcher.matchBestCandidate(src, emptyList()).matchedTrackId)
        val tie =
            CrossProviderTrackMatcher.matchBestCandidate(
                src,
                listOf(
                    TrackMatchDescriptor(
                        "cand-b",
                        title = "Song",
                        artist = "Beta & Gamma",
                        durationMs = 180_000L,
                    ),
                    TrackMatchDescriptor(
                        "cand-a",
                        title = "Song",
                        artist = "Beta & Delta",
                        durationMs = 180_000L,
                    ),
                ),
            )
        assertEquals("cand-a", tie.matchedTrackId)

        // LiveRadio invalid provider wire JSON & WatchTogether tiebreakers / unknown error code
        assertNull(
            LiveRadioPresenceBeacon.decodeWire(
                """{"version":1,"thread_id":"t","user_id":"u","display_name":"A","is_listening":true,"in_thread_radio":true,"provider":"unknown","emitted_at_ms":100}"""
            )
        )
        val a1 =
            WatchTogetherAnchorState(
                sessionId = "s1",
                videoId = "9bZkp7q19f0",
                queueItemId = null,
                playing = true,
                anchorPositionMs = 1000L,
                anchorServerEpochMs = 50_000L,
                revision = 1L,
                actorUserId = "u1",
            )
        assertEquals(
            6_000L,
            WatchTogetherSyncEngine.expectedPositionMs(
                a1,
                syncedNowMs = 55_000L,
                videoDurationMs = null,
            ),
        )
        assertEquals(
            a1,
            WatchTogetherSyncEngine.resolveAnchorConflict(
                a1,
                a1.copy(sessionId = "other-session", revision = 99L),
                "u1",
            ),
        )
        assertEquals(
            2000L,
            WatchTogetherSyncEngine.resolveAnchorConflict(
                    a1,
                    a1.copy(anchorPositionMs = 2000L),
                    "u1",
                )
                .anchorPositionMs,
        )
        assertEquals(
            "dQw4w9WgXcQ",
            WatchTogetherSyncEngine.resolveAnchorConflict(
                    a1,
                    a1.copy(videoId = "dQw4w9WgXcQ"),
                    "u1",
                )
                .videoId,
        )
        val errUnknown =
            WatchTogetherSyncEngine.handleIframeError(
                errorCode = 2,
                currentAnchor = a1,
                youtubeQueue = ytPlay.queues.youtubeQueue,
                syncedNowMs = 60_000L,
                actorUserId = "u1",
            )
        assertEquals(WatchTogetherErrorAction.QUEUE_EXHAUSTED_OPEN_NATIVE, errUnknown.action)
        assertTrue(WatchTogetherSyncEngine.sortCommentsForVideo(emptyList(), "bad").isEmpty())
        val comment = WatchTogetherComment("c1", "9bZkp7q19f0", "u1", 5000L, "Nice", 1000L)
        assertEquals(
            5000L,
            WatchTogetherSyncEngine.clampSeekToComment(comment, "9bZkp7q19f0", null),
        )
    }

    private fun parseQueueMessages(items: List<CollabJsonValue>): List<ThreadMessageMediaInput> =
        items.map { item ->
            val o = item as CollabJsonValue.Obj
            ThreadMessageMediaInput(
                messageId = o.str("message_id"),
                createdAtMs = o.long("created_at_ms"),
                senderUserId = o.str("sender_user_id"),
                bodyText = o.str("body_text"),
                isDeleted = o.bool("is_deleted"),
            )
        }

    private fun parsePresenceMusicQueue(
        threadId: String,
        items: List<CollabJsonValue>,
    ): List<MediaQueueItem> {
        val msgs = items.map { item ->
            val o = item as CollabJsonValue.Obj
            ThreadMessageMediaInput(
                messageId = o.str("message_id"),
                createdAtMs = o.long("created_at_ms"),
                senderUserId = o.str("sender_user_id"),
                bodyText = o.str("body_text"),
                metadataByTrackIndex =
                    mapOf(
                        0 to
                            E2eeTrackMetadata(
                                isrc = o.optStr("isrc"),
                                title = o.optStr("title"),
                                artist = o.optStr("artist"),
                                durationMs = 240_000L,
                            )
                    ),
            )
        }
        return ThreadMediaQueueEngine.buildQueues(threadId, msgs).musicQueue
    }

    private fun parseAnchor(o: CollabJsonValue.Obj): WatchTogetherAnchorState =
        WatchTogetherAnchorState(
            sessionId = o.str("session_id"),
            videoId = o.str("video_id"),
            queueItemId = o.optStr("queue_item_id"),
            playing = o.bool("playing"),
            anchorPositionMs = o.long("anchor_position_ms"),
            anchorServerEpochMs = o.long("anchor_server_epoch_ms"),
            revision = o.long("revision"),
            playbackRate = o.doubleVal("playback_rate"),
            actorUserId = o.str("actor_user_id"),
        )
}
