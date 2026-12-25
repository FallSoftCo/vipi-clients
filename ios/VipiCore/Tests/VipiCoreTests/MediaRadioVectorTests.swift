import Foundation
import VipiCore
import XCTest

/// Verifies every cross-platform golden vector in `qa/protocol/media-radio-vectors-v1.json`
/// (shared identically with Android `:core:test`) across Phase 6 Layers 0–6.
final class MediaRadioVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("media-radio-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(
            JSONSerialization.jsonObject(with: data) as? [String: Any],
            "Expected top-level JSON object in \(fixtureURL.path)"
        )
    }

    private static func int64Value(_ raw: Any?) -> Int64? {
        if let num = raw as? NSNumber {
            return num.int64Value
        }
        return nil
    }

    private static func doubleValue(_ raw: Any?) -> Double? {
        if let num = raw as? NSNumber {
            return num.doubleValue
        }
        return nil
    }

    private static func parseE2eeMeta(_ raw: Any?) -> E2eeTrackMetadata? {
        guard let dict = raw as? [String: Any] else { return nil }
        return E2eeTrackMetadata(
            isrc: dict["isrc"] as? String,
            title: dict["title"] as? String,
            artist: dict["artist"] as? String,
            durationMs: int64Value(dict["duration_ms"])
        )
    }

    func testProtocolConstantsAndTotalVectorCountMeetSpecFloor() throws {
        let root = try Self.loadVectors()
        XCTAssertEqual(Self.int64Value(root["schema_version"]), 1)
        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(Self.int64Value(c["max_url_utf8_bytes"]), Int64(MediaLinkExtractor.maxUrlUtf8Bytes))
        XCTAssertEqual(
            Self.int64Value(c["max_extracted_links_per_message"]),
            Int64(MediaLinkExtractor.maxExtractedLinksPerMessage)
        )
        XCTAssertEqual(
            Self.int64Value(c["max_youtube_start_sec"]),
            Int64(MediaLinkExtractor.maxYouTubeStartSec)
        )
        XCTAssertEqual(
            Self.int64Value(c["youtube_watch_videos_max_ids"]),
            Int64(YouTubeWatchVideosPlanner.maxVideoIds)
        )
        XCTAssertEqual(
            Self.int64Value(c["spotify_playlist_max_window"]),
            Int64(SpotifyNonStreamingPlanner.maxPlaylistWindow)
        )
        XCTAssertEqual(
            c["spotify_default_playlist_name"] as? String,
            SpotifyNonStreamingPlanner.defaultPlaylistName
        )
        XCTAssertEqual(
            Self.int64Value(c["spotify_refresh_token_max_age_ms"]),
            SpotifyNonStreamingPlanner.refreshTokenMaxAgeMs
        )
        XCTAssertEqual(
            Self.int64Value(c["spotify_transient_ttl_ms"]),
            TransientSpotifyMetadata.spotifyTransientTtlMs
        )
        XCTAssertEqual(
            Self.int64Value(c["cross_provider_duration_tolerance_ms"]),
            CrossProviderTrackMatcher.durationToleranceMs
        )
        XCTAssertEqual(Self.int64Value(c["live_radio_min_ttl_ms"]), LiveRadioPresenceBeacon.minTtlMs)
        XCTAssertEqual(Self.int64Value(c["live_radio_default_ttl_ms"]), LiveRadioPresenceBeacon.defaultTtlMs)
        XCTAssertEqual(Self.int64Value(c["live_radio_max_ttl_ms"]), LiveRadioPresenceBeacon.maxTtlMs)
        XCTAssertEqual(
            Self.int64Value(c["watch_together_drift_seek_threshold_ms"]),
            WatchTogetherSyncEngine.driftSeekThresholdMs
        )
        XCTAssertEqual(
            Self.int64Value(c["watch_together_min_viewport_width_px"]),
            Int64(WatchTogetherSyncEngine.minViewportWidthPx)
        )
        XCTAssertEqual(
            Self.int64Value(c["watch_together_min_viewport_height_px"]),
            Int64(WatchTogetherSyncEngine.minViewportHeightPx)
        )
        XCTAssertEqual(
            Self.int64Value(c["watch_together_max_consecutive_error_skips"]),
            Int64(WatchTogetherSyncEngine.maxConsecutiveErrorSkips)
        )

        let allowedScopes = try XCTUnwrap(c["spotify_allowed_non_streaming_scopes"] as? [String])
        XCTAssertEqual(Set(allowedScopes), SpotifyNonStreamingPlanner.allowedNonStreamingScopes)
        let forbiddenScopes = try XCTUnwrap(c["spotify_forbidden_streaming_scopes"] as? [String])
        XCTAssertEqual(Set(forbiddenScopes), SpotifyNonStreamingPlanner.forbiddenStreamingScopes)

        let stripped = try XCTUnwrap(c["history_backup_stripped_vault_kinds"] as? [String])
        XCTAssertEqual(Set(stripped), MediaVaultPersistencePolicy.historyBackupStrippedVaultKinds)
        for kind in stripped {
            XCTAssertTrue(MediaVaultPersistencePolicy.shouldStripVaultKindFromBackup(kind))
        }
        XCTAssertFalse(MediaVaultPersistencePolicy.shouldStripVaultKindFromBackup("incoming"))

        let sections = [
            "url_extraction_cases",
            "thread_queue_and_lifecycle_cases",
            "youtube_watch_videos_cases",
            "apple_music_planner_cases",
            "spotify_non_streaming_sda_cases",
            "cross_provider_resolution_cases",
            "live_radio_presence_cases",
            "watch_together_sync_cases"
        ]
        var total = 0
        for sec in sections {
            let arr = try XCTUnwrap(root[sec] as? [[String: Any]])
            total += arr.count
        }
        XCTAssertGreaterThanOrEqual(total, 90)
        XCTAssertEqual(total, 116)
    }

    func testLayer0UrlExtractionMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["url_extraction_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 34)
        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let outcome = MediaLinkExtractor.inspect(input)
            XCTAssertEqual(outcome.isAccepted, entry["accepted"] as? Bool, id)
            XCTAssertEqual(outcome.rejectionReason?.rawValue, entry["rejection_reason"] as? String, id)
            XCTAssertEqual(outcome.link?.provider.rawValue, entry["provider"] as? String, id)
            XCTAssertEqual(outcome.link?.queueKind.rawValue, entry["queue_kind"] as? String, id)
            XCTAssertEqual(outcome.link?.providerTrackId, entry["provider_track_id"] as? String, id)
            XCTAssertEqual(outcome.link?.canonicalUrl, entry["canonical_url"] as? String, id)
            XCTAssertEqual(outcome.link?.storefront, entry["storefront"] as? String, id)
            let expStart = Self.int64Value(entry["start_timestamp_sec"]).map(Int.init)
            XCTAssertEqual(outcome.link?.startTimestampSec, expStart, id)
        }
    }

    func testLayer0ThreadQueuesCursorsBackupScrubAndAccountDeletionMatchVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["thread_queue_and_lifecycle_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 10)
        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let kind = try XCTUnwrap(entry["kind"] as? String)
            try verifyLifecycleCase(id: id, kind: kind, entry: entry)
        }
    }

    private func verifyLifecycleCase(id: String, kind: String, entry: [String: Any]) throws {
        switch kind {
        case "build_queues":
            let msgs = try Self.parseQueueMessages(entry["messages"])
            let queues = ThreadMediaQueueEngine.buildQueues(
                threadId: try XCTUnwrap(entry["thread_id"] as? String),
                messages: msgs
            )
            XCTAssertEqual(queues.musicQueue.map(\.itemId), entry["expected_music_item_ids"] as? [String], id)
            XCTAssertEqual(
                queues.musicQueue.map(\.link.provider.rawValue),
                entry["expected_music_providers"] as? [String],
                id
            )
            XCTAssertEqual(
                queues.youtubeQueue.map(\.itemId),
                entry["expected_youtube_item_ids"] as? [String],
                id
            )
            XCTAssertEqual(
                queues.youtubeQueue.map(\.link.providerTrackId),
                entry["expected_youtube_video_ids"] as? [String],
                id
            )
        case "play_from_here":
            let msgs = try Self.parseQueueMessages(entry["messages"])
            let queues = ThreadMediaQueueEngine.buildQueues(
                threadId: try XCTUnwrap(entry["thread_id"] as? String),
                messages: msgs
            )
            let qKind = try XCTUnwrap(MediaQueueKind.fromWire(entry["queue_kind"] as? String))
            let res = ThreadMediaQueueEngine.playFromHere(
                queues: queues,
                queueKind: qKind,
                targetItemId: try XCTUnwrap(entry["target_item_id"] as? String),
                startPositionMs: try XCTUnwrap(Self.int64Value(entry["start_position_ms"])),
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"]))
            )
            XCTAssertEqual(res != nil, entry["expected_accepted"] as? Bool, id)
            if let expCursor = entry["expected_cursor"] as? [String: Any] {
                let unwrapped = try XCTUnwrap(res, id)
                XCTAssertEqual(unwrapped.cursor.itemId, expCursor["item_id"] as? String, id)
                XCTAssertEqual(unwrapped.cursor.positionMs, Self.int64Value(expCursor["position_ms"]), id)
                XCTAssertEqual(unwrapped.cursor.updatedAtMs, Self.int64Value(expCursor["updated_at_ms"]), id)
                XCTAssertEqual(
                    unwrapped.activeSlice.map(\.itemId),
                    entry["expected_slice_item_ids"] as? [String],
                    id
                )
            } else {
                XCTAssertNil(res, id)
            }
        case "cursor_reconcile_on_delete":
            let msgs = try Self.parseQueueMessages(entry["messages"])
            let rawCur = try XCTUnwrap(entry["existing_music_cursor"] as? [String: Any])
            let existing = PlaybackCursor(
                itemId: try XCTUnwrap(rawCur["item_id"] as? String),
                positionMs: try XCTUnwrap(Self.int64Value(rawCur["position_ms"])),
                updatedAtMs: try XCTUnwrap(Self.int64Value(rawCur["updated_at_ms"]))
            )
            let queues = ThreadMediaQueueEngine.buildQueues(
                threadId: try XCTUnwrap(entry["thread_id"] as? String),
                messages: msgs,
                existingMusicCursor: existing
            )
            if let exp = entry["expected_reconciled_cursor"] as? [String: Any] {
                let actual = try XCTUnwrap(queues.musicCursor, id)
                XCTAssertEqual(actual.itemId, exp["item_id"] as? String, id)
                XCTAssertEqual(actual.positionMs, Self.int64Value(exp["position_ms"]), id)
                XCTAssertEqual(actual.updatedAtMs, Self.int64Value(exp["updated_at_ms"]), id)
            } else {
                XCTAssertNil(queues.musicCursor, id)
            }
        case "backup_scrub_spotify":
            let link = try XCTUnwrap(
                MediaLinkExtractor.extract(try XCTUnwrap(entry["provider_url"] as? String))
            )
            let transient: TransientSpotifyMetadata?
            if let tDict = entry["transient_spotify"] as? [String: Any] {
                transient = TransientSpotifyMetadata(
                    spotifyTrackId: try XCTUnwrap(tDict["spotify_track_id"] as? String),
                    title: tDict["title"] as? String,
                    artist: tDict["artist"] as? String,
                    artworkUrl: tDict["artwork_url"] as? String,
                    fetchedAtMs: try XCTUnwrap(Self.int64Value(tDict["fetched_at_ms"]))
                )
            } else {
                transient = nil
            }
            let item = MediaQueueItem(
                itemId: "m1:0",
                messageId: "m1",
                trackIndex: 0,
                createdAtMs: 1_000,
                senderUserId: "u1",
                link: link,
                e2eeMetadata: Self.parseE2eeMeta(entry["e2ee_metadata"]),
                transientSpotifyMetadata: transient
            )
            let scrubbed = item.scrubbedForHistoryBackup()
            XCTAssertEqual(
                scrubbed.e2eeMetadata != nil,
                entry["expected_backup_e2ee_metadata_present"] as? Bool,
                id
            )
            XCTAssertEqual(
                scrubbed.transientSpotifyMetadata != nil,
                entry["expected_backup_transient_present"] as? Bool,
                id
            )
            if let expIsrc = entry["expected_backup_normalized_isrc"] as? String {
                XCTAssertEqual(scrubbed.e2eeMetadata?.isrc, expIsrc, id)
            }
        case "transient_ttl":
            let meta = TransientSpotifyMetadata(
                spotifyTrackId: "4uLU6hMCjMI75M1A2tKUQC",
                title: "Song",
                artist: "Artist",
                artworkUrl: "https://i.scdn.co/image/abc",
                fetchedAtMs: try XCTUnwrap(Self.int64Value(entry["fetched_at_ms"]))
            )
            let aliveAt = try XCTUnwrap(Self.int64Value(entry["check_alive_at_ms"]))
            let expiredAt = try XCTUnwrap(Self.int64Value(entry["check_expired_at_ms"]))
            XCTAssertEqual(!meta.isExpired(nowMs: aliveAt), entry["expected_alive"] as? Bool, id)
            XCTAssertEqual(meta.isExpired(nowMs: expiredAt), entry["expected_expired"] as? Bool, id)
        case "account_deletion":
            let populated = AccountMediaRadioState(
                musicProvider: MusicProviderPreference.fromWire(entry["initial_music_provider"] as? String),
                threadsById: ["t1": ThreadMediaQueues(threadId: "t1", musicQueue: [], youtubeQueue: [])],
                hasSpotifyRefreshToken: try XCTUnwrap(entry["initial_has_refresh_token"] as? Bool),
                vipiRadioPlaylistId: entry["initial_playlist_id"] as? String,
                crossProviderCache: ["apple:1": "4uLU6hMCjMI75M1A2tKUQC"],
                activePresenceThreads: ["t1"],
                activeWatchTogetherSessions: ["s1"]
            )
            XCTAssertFalse(populated.isCompletelyErased)
            let erased = populated.eraseForAccountDeletion()
            XCTAssertEqual(erased.musicProvider.rawValue, entry["expected_erased_provider"] as? String, id)
            XCTAssertEqual(erased.isCompletelyErased, entry["expected_is_completely_erased"] as? Bool, id)
        default:
            XCTFail("Unknown lifecycle kind \(kind)")
        }
    }

    func testLayer1And2And3SequencingPlannersMatchAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let ytCases = try XCTUnwrap(root["youtube_watch_videos_cases"] as? [[String: Any]])
        XCTAssertEqual(ytCases.count, 10)
        for entry in ytCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            if (entry["kind"] as? String) == "plan_queue" {
                let vids = try XCTUnwrap(entry["video_ids"] as? [String])
                let queue = try vids.enumerated().map { idx, vid -> MediaQueueItem in
                    let link = try XCTUnwrap(
                        MediaLinkExtractor.extract("https://www.youtube.com/watch?v=\(vid)")
                    )
                    return MediaQueueItem(
                        itemId: "yt-\(idx):0",
                        messageId: "yt-\(idx)",
                        trackIndex: 0,
                        createdAtMs: Int64((idx + 1) * 1_000),
                        senderUserId: "u1",
                        link: link
                    )
                }
                let cursorId = Self.int64Value(entry["cursor_index"]).map { "yt-\($0):0" }
                let plan = try XCTUnwrap(
                    YouTubeWatchVideosPlanner.planFromQueue(youtubeQueue: queue, cursorItemId: cursorId),
                    id
                )
                XCTAssertEqual(plan.videoIds.first, entry["expected_start_video_id"] as? String, id)
                XCTAssertEqual(Int64(plan.videoIds.count), Self.int64Value(entry["expected_slice_count"]), id)
                if let expLast = entry["expected_last_video_id"] as? String {
                    XCTAssertEqual(plan.videoIds.last, expLast, id)
                }
                if let expUrl = entry["expected_watch_videos_url"] as? String {
                    XCTAssertEqual(plan.watchVideosUrl, expUrl, id)
                }
                if let expFb = entry["expected_fallback_url"] as? String {
                    XCTAssertEqual(plan.fallbackSingleVideoUrl, expFb, id)
                }
                XCTAssertEqual(plan.cacheable, entry["expected_cacheable"] as? Bool, id)
            } else {
                let res = YouTubeWatchVideosPlanner.resolveRedirectOrFallback(
                    statusCode: Self.int64Value(entry["status_code"]).map(Int.init),
                    locationHeader: entry["location_header"] as? String,
                    expectedFirstVideoId: try XCTUnwrap(entry["expected_first_video_id"] as? String),
                    fallbackSingleVideoUrl: try XCTUnwrap(entry["fallback_url"] as? String)
                )
                XCTAssertEqual(res.launchUrl, entry["expected_launch_url"] as? String, id)
                XCTAssertEqual(res.tlggPlaylistId, entry["expected_tlgg_id"] as? String, id)
                XCTAssertEqual(res.usedFallback, entry["expected_used_fallback"] as? Bool, id)
                XCTAssertEqual(res.cacheable, entry["expected_cacheable"] as? Bool, id)
            }
        }

        let amCases = try XCTUnwrap(root["apple_music_planner_cases"] as? [[String: Any]])
        XCTAssertEqual(amCases.count, 5)
        for entry in amCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let platform = try XCTUnwrap(ClientOsPlatform.fromWire(entry["platform"] as? String))
            let sfs = try XCTUnwrap(entry["item_storefronts"] as? [String])
            let sids = try XCTUnwrap(entry["song_ids"] as? [String])
            let items = try sids.enumerated().map { idx, sid -> MediaQueueItem in
                let link = try XCTUnwrap(
                    MediaLinkExtractor.extract("https://music.apple.com/\(sfs[idx])/song/\(sid)")
                )
                return MediaQueueItem(
                    itemId: "msg-\(idx + 1):0",
                    messageId: "msg-\(idx + 1)",
                    trackIndex: 0,
                    createdAtMs: Int64((idx + 1) * 1_000),
                    senderUserId: "u1",
                    link: link
                )
            }
            let plan = AppleMusicQueuePlanner.planQueueHandoff(
                platform: platform,
                userStorefront: entry["user_storefront"] as? String,
                itemsFromCursor: items,
                threadId: try XCTUnwrap(entry["thread_id"] as? String),
                activePlayingThreadId: entry["active_playing_thread_id"] as? String,
                currentSystemEntryItemId: entry["current_entry_item_id"] as? String,
                allThreadMusicItemIds: Set(items.map(\.itemId))
            )
            XCTAssertEqual(plan.supportedOnPlatform, entry["expected_supported"] as? Bool, id)
            XCTAssertEqual(plan.needsFindEquivalents, entry["expected_needs_find_equivalents"] as? Bool, id)
            XCTAssertEqual(plan.shouldAppendTailLive, entry["expected_should_append_tail"] as? Bool, id)
        }

        let spCases = try XCTUnwrap(root["spotify_non_streaming_sda_cases"] as? [[String: Any]])
        XCTAssertEqual(spCases.count, 12)
        for entry in spCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            switch try XCTUnwrap(entry["kind"] as? String) {
            case "handoff_plan":
                let session = SpotifyNonStreamingPlanner.evaluateSessionState(
                    hasRefreshToken: try XCTUnwrap(entry["has_refresh_token"] as? Bool),
                    tokenIssuedAtMs: Self.int64Value(entry["token_issued_at_ms"]),
                    nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                    lastOAuthErrorCode: entry["last_oauth_error"] as? String
                )
                let plan = SpotifyNonStreamingPlanner.planHandoff(
                    sessionState: session,
                    spotifyTrackIdsFromCursor: try XCTUnwrap(entry["track_ids"] as? [String]),
                    existingVipiRadioPlaylistId: entry["existing_playlist_id"] as? String
                )
                XCTAssertEqual(plan.sessionState.rawValue, entry["expected_session_state"] as? String, id)
                XCTAssertEqual(
                    plan.requiresInlineReconnectPrompt,
                    entry["expected_reconnect_prompt"] as? Bool,
                    id
                )
                XCTAssertEqual(Int64(plan.trackUris.count), Self.int64Value(entry["expected_uri_count"]), id)
                let expSteps = try XCTUnwrap(entry["expected_steps"] as? [[String: String]]).map {
                    SpotifyApiStep(method: $0["method"]!, path: $0["path"]!)
                }
                XCTAssertEqual(plan.apiSteps, expSteps, id)
                XCTAssertEqual(plan.deepLinkUrl, entry["expected_deep_link"] as? String, id)
                XCTAssertEqual(
                    plan.usesRemotePlaybackWakeEndpoint,
                    entry["expected_uses_remote_playback_wake"] as? Bool,
                    id
                )
            case "endpoint_guard":
                let allowed = SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint(
                    method: try XCTUnwrap(entry["method"] as? String),
                    path: try XCTUnwrap(entry["path"] as? String)
                )
                XCTAssertEqual(allowed, entry["expected_allowed"] as? Bool, id)
            case "scope_guard":
                let scopes = try XCTUnwrap(entry["scopes"] as? [String])
                XCTAssertEqual(
                    SpotifyNonStreamingPlanner.areScopesCompliant(scopes),
                    entry["expected_allowed"] as? Bool,
                    id
                )
            default:
                XCTFail("Unknown spotify kind in \(id)")
            }
        }
    }

    func testLayer4And5And6MatchAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let xCases = try XCTUnwrap(root["cross_provider_resolution_cases"] as? [[String: Any]])
        XCTAssertEqual(xCases.count, 22)
        for entry in xCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            if (entry["kind"] as? String) == "lazy_plan" {
                let plan = CrossProviderTrackMatcher.planLazyResolution(
                    trigger: try XCTUnwrap(ResolutionTrigger.fromWire(entry["trigger"] as? String)),
                    receiverProvider: MusicProviderPreference.fromWire(entry["receiver_provider"] as? String),
                    link: try XCTUnwrap(
                        MediaLinkExtractor.extract(try XCTUnwrap(entry["link_url"] as? String))
                    ),
                    e2eeMetadata: Self.parseE2eeMeta(entry["e2ee_metadata"]),
                    cachedTargetTrackId: entry["cached_target_id"] as? String
                )
                XCTAssertEqual(plan.strategy.rawValue, entry["expected_strategy"] as? String, id)
                XCTAssertEqual(
                    Int64(plan.estimatedMaxNetworkCalls),
                    Self.int64Value(entry["expected_max_network_calls"]),
                    id
                )
                XCTAssertEqual(
                    plan.hydrateSourceViaKeylessEndpoint,
                    entry["expected_hydrate_source"] as? Bool,
                    id
                )
                XCTAssertEqual(plan.normalizedIsrcQuery, entry["expected_isrc_query"] as? String, id)
            } else {
                let src = try XCTUnwrap(entry["source"] as? [String: Any])
                let source = TrackMatchDescriptor(
                    trackId: try XCTUnwrap(src["track_id"] as? String),
                    isrc: src["isrc"] as? String,
                    title: try XCTUnwrap(src["title"] as? String),
                    artist: try XCTUnwrap(src["artist"] as? String),
                    durationMs: Self.int64Value(src["duration_ms"])
                )
                let rawCands = try XCTUnwrap(entry["candidates"] as? [[String: Any]])
                let cands = try rawCands.map { co in
                    TrackMatchDescriptor(
                        trackId: try XCTUnwrap(co["track_id"] as? String),
                        isrc: co["isrc"] as? String,
                        title: try XCTUnwrap(co["title"] as? String),
                        artist: try XCTUnwrap(co["artist"] as? String),
                        durationMs: Self.int64Value(co["duration_ms"])
                    )
                }
                let out = CrossProviderTrackMatcher.matchBestCandidate(source: source, candidates: cands)
                XCTAssertEqual(out.matchedTrackId, entry["expected_matched_id"] as? String, id)
                XCTAssertEqual(out.method?.rawValue, entry["expected_method"] as? String, id)
            }
        }

        try verifyLiveRadioCases(try XCTUnwrap(root["live_radio_presence_cases"] as? [[String: Any]]))
        try verifyWatchTogetherCases(try XCTUnwrap(root["watch_together_sync_cases"] as? [[String: Any]]))
    }

    private func verifyLiveRadioCases(_ cases: [[String: Any]]) throws {
        XCTAssertEqual(cases.count, 9)
        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let kind = try XCTUnwrap(entry["kind"] as? String)
            if kind == "beacon_wire_codec" {
                let decoded = LiveRadioPresenceBeacon.decodeWire(try XCTUnwrap(entry["raw_json"] as? String))
                XCTAssertEqual(decoded != nil, entry["expected_valid"] as? Bool, id)
                if let decoded {
                    XCTAssertEqual(decoded.ttlMs, Self.int64Value(entry["expected_clamped_ttl_ms"]), id)
                    XCTAssertEqual(decoded.isrc, entry["expected_normalized_isrc"] as? String, id)
                    XCTAssertEqual(LiveRadioPresenceBeacon.decodeWire(decoded.canonicalJSONString), decoded, id)
                }
                continue
            }
            let threadId = try XCTUnwrap(entry["thread_id"] as? String)
            let queue = try Self.parsePresenceQueue(threadId: threadId, raw: entry["queue_messages"])
            let rawTrust = try XCTUnwrap(entry["trust"] as? [String: [String: Any]])
            var trust: [String: MediaPeerTrust] = [:]
            for (k, v) in rawTrust {
                trust[k] = MediaPeerTrust(
                    isTrusted: try XCTUnwrap(v["is_trusted"] as? Bool),
                    isBlocked: try XCTUnwrap(v["is_blocked"] as? Bool)
                )
            }
            let rawBeacons = try XCTUnwrap(entry["beacons"] as? [[String: Any]])
            let beacons = try rawBeacons.map { bo in
                LiveRadioPresenceBeacon(
                    threadId: try XCTUnwrap(bo["thread_id"] as? String),
                    userId: try XCTUnwrap(bo["user_id"] as? String),
                    displayName: try XCTUnwrap(bo["display_name"] as? String),
                    isListening: try XCTUnwrap(bo["is_listening"] as? Bool),
                    inThreadRadio: try XCTUnwrap(bo["in_thread_radio"] as? Bool),
                    queueItemId: bo["queue_item_id"] as? String,
                    provider: MediaLinkProvider.fromWire(bo["provider"] as? String),
                    providerTrackId: bo["provider_track_id"] as? String,
                    isrc: bo["isrc"] as? String,
                    trackTitle: bo["track_title"] as? String,
                    artistName: bo["artist_name"] as? String,
                    emittedAtMs: try XCTUnwrap(Self.int64Value(bo["emitted_at_ms"])),
                    ttlMs: try XCTUnwrap(Self.int64Value(bo["ttl_ms"]))
                )
            }
            let nowMs = try XCTUnwrap(Self.int64Value(entry["now_ms"]))
            let state = LiveRadioPresenceEngine.reducePresence(
                threadId: threadId,
                selfUserId: try XCTUnwrap(entry["self_user_id"] as? String),
                nowMs: nowMs,
                beacons: beacons,
                trustByUserId: trust,
                threadMusicQueue: queue
            )
            if kind == "reduce_presence" {
                XCTAssertEqual(
                    state.activeListeners.map(\.userId),
                    entry["expected_active_user_ids"] as? [String],
                    id
                )
                XCTAssertEqual(state.calmPillText, entry["expected_pill_text"] as? String, id)
                let expAvatars = try XCTUnwrap(entry["expected_avatars_by_item"] as? [String: [String]])
                let actualAvatars = state.avatarsByItemId.mapValues { $0.map(\.userId) }
                XCTAssertEqual(actualAvatars, expAvatars, id)
                let tuneIn = LiveRadioPresenceEngine.resolveTuneInTarget(
                    presence: state,
                    threadMusicQueue: queue,
                    nowMs: nowMs
                )
                XCTAssertEqual(tuneIn?.targetItemId, entry["expected_tune_in_default_item_id"] as? String, id)
                XCTAssertEqual(tuneIn?.cursor.positionMs, Self.int64Value(entry["expected_tune_in_position_ms"]), id)
            } else {
                let tuneIn = try XCTUnwrap(
                    LiveRadioPresenceEngine.resolveTuneInTarget(
                        presence: state,
                        threadMusicQueue: queue,
                        nowMs: nowMs,
                        preferredUserId: entry["preferred_user_id"] as? String
                    ),
                    id
                )
                XCTAssertEqual(tuneIn.targetItemId, entry["expected_target_item_id"] as? String, id)
                XCTAssertEqual(tuneIn.cursor.positionMs, Self.int64Value(entry["expected_cursor_position_ms"]), id)
            }
        }
    }

    private func verifyWatchTogetherCases(_ cases: [[String: Any]]) throws {
        XCTAssertEqual(cases.count, 14)
        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            switch try XCTUnwrap(entry["kind"] as? String) {
            case "drift_eval":
                let anchor = try Self.parseAnchor(entry["anchor"])
                let synced = WatchTogetherSyncEngine.syncedNowMs(
                    localClockMs: try XCTUnwrap(Self.int64Value(entry["local_clock_ms"])),
                    ntpOffsetMs: try XCTUnwrap(Self.int64Value(entry["ntp_offset_ms"]))
                )
                let dec = WatchTogetherSyncEngine.evaluateDrift(
                    anchor: anchor,
                    syncedNowMs: synced,
                    localVideoId: entry["local_video_id"] as? String,
                    localPositionMs: try XCTUnwrap(Self.int64Value(entry["local_position_ms"])),
                    localIsPlaying: try XCTUnwrap(entry["local_is_playing"] as? Bool),
                    videoDurationMs: Self.int64Value(entry["video_duration_ms"])
                )
                XCTAssertEqual(dec.expectedPositionMs, Self.int64Value(entry["expected_position_ms"]), id)
                XCTAssertEqual(dec.action.rawValue, entry["expected_action"] as? String, id)
                XCTAssertEqual(dec.seekToMs, Self.int64Value(entry["expected_seek_to_ms"]), id)
                XCTAssertEqual(dec.shouldPlay, entry["expected_should_play"] as? Bool, id)
            case "lww_conflict":
                let winner = WatchTogetherSyncEngine.resolveAnchorConflict(
                    current: try Self.parseAnchor(entry["current"]),
                    incoming: try Self.parseAnchor(entry["incoming"]),
                    hostUserId: try XCTUnwrap(entry["host_user_id"] as? String)
                )
                XCTAssertEqual(winner.actorUserId, entry["expected_winner_actor"] as? String, id)
                XCTAssertEqual(winner.revision, Self.int64Value(entry["expected_winner_revision"]), id)
                XCTAssertEqual(winner.playing, entry["expected_winner_playing"] as? Bool, id)
            case "iframe_error":
                let vids = try XCTUnwrap(entry["queue_video_ids"] as? [String])
                let queue = try vids.enumerated().map { idx, vid in
                    MediaQueueItem(
                        itemId: "yt-\(idx):0",
                        messageId: "yt-\(idx)",
                        trackIndex: 0,
                        createdAtMs: Int64((idx + 1) * 1_000),
                        senderUserId: "u-host",
                        link: try XCTUnwrap(
                            MediaLinkExtractor.extract("https://www.youtube.com/watch?v=\(vid)")
                        )
                    )
                }
                let curIdx = Int(try XCTUnwrap(Self.int64Value(entry["current_index"])))
                let anchor = WatchTogetherAnchorState(
                    sessionId: "sess-err",
                    videoId: vids[curIdx],
                    queueItemId: "yt-\(curIdx):0",
                    playing: true,
                    anchorPositionMs: 15_000,
                    anchorServerEpochMs: 1_990_000,
                    revision: 2,
                    actorUserId: "u-host"
                )
                let res = WatchTogetherSyncEngine.handleIframeError(
                    errorCode: Int(try XCTUnwrap(Self.int64Value(entry["error_code"]))),
                    currentAnchor: anchor,
                    youtubeQueue: queue,
                    syncedNowMs: try XCTUnwrap(Self.int64Value(entry["synced_now_ms"])),
                    actorUserId: try XCTUnwrap(entry["actor_user_id"] as? String),
                    hasValidHttpsOriginBaseUrl: try XCTUnwrap(entry["has_https_origin"] as? Bool),
                    consecutiveErrorCount: Int(try XCTUnwrap(Self.int64Value(entry["consecutive_errors"])))
                )
                XCTAssertEqual(res.action.rawValue, entry["expected_action"] as? String, id)
                XCTAssertEqual(res.nextAnchor.videoId, entry["expected_next_video_id"] as? String, id)
                XCTAssertEqual(res.nextAnchor.playing, entry["expected_next_playing"] as? Bool, id)
                XCTAssertEqual(res.fallbackNativeUrl, entry["expected_fallback_url"] as? String, id)
            case "webview_policy":
                let check = { (dict: [String: Any]) throws -> Bool in
                    WatchTogetherSyncEngine.isCompliantWebViewSetup(
                        baseUrl: try XCTUnwrap(dict["base_url"] as? String),
                        viewportWidthPx: Int(try XCTUnwrap(Self.int64Value(dict["width_px"]))),
                        viewportHeightPx: Int(try XCTUnwrap(Self.int64Value(dict["height_px"]))),
                        hasOverlayOccludingPlayer: try XCTUnwrap(dict["has_overlay"] as? Bool),
                        playsInlineEnabled: try XCTUnwrap(dict["plays_inline"] as? Bool)
                    )
                }
                XCTAssertEqual(
                    try check(try XCTUnwrap(entry["valid_setup"] as? [String: Any])),
                    entry["expected_valid_setup"] as? Bool,
                    id
                )
                XCTAssertEqual(
                    try check(try XCTUnwrap(entry["invalid_file_origin_setup"] as? [String: Any])),
                    entry["expected_file_origin_setup"] as? Bool,
                    id
                )
                XCTAssertEqual(
                    try check(try XCTUnwrap(entry["invalid_small_box_setup"] as? [String: Any])),
                    entry["expected_small_box_setup"] as? Bool,
                    id
                )
                XCTAssertEqual(
                    WatchTogetherSyncEngine.shouldPauseWebViewOnHostBackground(isHostResumed: false),
                    entry["expected_pause_when_host_paused"] as? Bool,
                    id
                )
                XCTAssertEqual(
                    WatchTogetherSyncEngine.shouldPauseWebViewOnHostBackground(isHostResumed: true),
                    entry["expected_pause_when_host_resumed"] as? Bool,
                    id
                )
            case "comments":
                let activeVid = try XCTUnwrap(entry["active_video_id"] as? String)
                let dur = try XCTUnwrap(Self.int64Value(entry["video_duration_ms"]))
                let rawComments = try XCTUnwrap(entry["comments"] as? [[String: Any]])
                let comments = try rawComments.map { co in
                    WatchTogetherComment(
                        commentId: try XCTUnwrap(co["comment_id"] as? String),
                        videoId: try XCTUnwrap(co["video_id"] as? String),
                        authorUserId: try XCTUnwrap(co["author_user_id"] as? String),
                        atMs: try XCTUnwrap(Self.int64Value(co["at_ms"])),
                        text: try XCTUnwrap(co["text"] as? String),
                        createdAtMs: try XCTUnwrap(Self.int64Value(co["created_at_ms"]))
                    )
                }
                let sorted = WatchTogetherSyncEngine.sortCommentsForVideo(comments: comments, videoId: activeVid)
                XCTAssertEqual(
                    sorted.map(\.commentId),
                    entry["expected_sorted_comment_ids"] as? [String],
                    id
                )
                let clamped = sorted.compactMap {
                    WatchTogetherSyncEngine.clampSeekToComment(
                        comment: $0,
                        activeVideoId: activeVid,
                        videoDurationMs: dur
                    )
                }
                let expSeeks = try XCTUnwrap(entry["expected_clamped_seeks_ms"] as? [NSNumber]).map(\.int64Value)
                XCTAssertEqual(clamped, expSeeks, id)
                let wrong = try XCTUnwrap(comments.first { $0.videoId != activeVid })
                XCTAssertNil(
                    WatchTogetherSyncEngine.clampSeekToComment(
                        comment: wrong,
                        activeVideoId: activeVid,
                        videoDurationMs: dur
                    ),
                    id
                )
            default:
                XCTFail("Unknown watch together kind in \(id)")
            }
        }
    }

    func testMutationKillingLifecycleAndSecurityBranches() throws {
        XCTAssertEqual(MusicProviderPreference.parseStrict("spotify"), .spotify)
        XCTAssertNil(MusicProviderPreference.parseStrict("tidal"))
        XCTAssertNil(CrossProviderTrackMatcher.normalizeIsrc("USRC1760783!"))
        XCTAssertEqual(MediaLinkExtractor.inspect("http:opaque").rejectionReason, .unsafeScheme)
        XCTAssertEqual(MediaLinkExtractor.inspect("https:opaque").rejectionReason, .unsafeScheme)
        XCTAssertEqual(MediaLinkExtractor.inspect("spotify:track:short").rejectionReason, .invalidTrackId)
        XCTAssertEqual(
            MediaLinkExtractor.inspect("https://music.apple.com/12/song/1440857781").rejectionReason,
            .unsupportedResourceKind
        )
        XCTAssertEqual(
            MediaLinkExtractor.inspect("https://localhost/watch?v=dQw4w9WgXcQ").rejectionReason,
            .untrustedHost
        )
        XCTAssertEqual(
            CrossProviderTrackMatcher.foldUnicodeText("Straße Æon Cœur Röyksopp Łódź Đor Þule"),
            "strasse aeon coeur royksopp lodz dor thule"
        )
        XCTAssertNil(YouTubeWatchVideosPlanner.planFromQueue(youtubeQueue: []))
        XCTAssertFalse(SpotifyNonStreamingPlanner.areScopesCompliant([]))
        XCTAssertTrue(SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint(method: "GET", path: "/v1/search"))
        XCTAssertFalse(SpotifyNonStreamingPlanner.isAllowedNonStreamingEndpoint(method: "DELETE", path: "/v1/unknown"))
        let a1 = WatchTogetherAnchorState(
            sessionId: "s1",
            videoId: "9bZkp7q19f0",
            playing: true,
            anchorPositionMs: 1_000,
            anchorServerEpochMs: 50_000,
            revision: 1,
            actorUserId: "u1"
        )
        XCTAssertEqual(
            WatchTogetherSyncEngine.expectedPositionMs(anchor: a1, syncedNowMs: 55_000, videoDurationMs: nil),
            6_000
        )
        XCTAssertTrue(WatchTogetherSyncEngine.sortCommentsForVideo(comments: [], videoId: "bad").isEmpty)
    }

    private static func parseQueueMessages(_ raw: Any?) throws -> [ThreadMessageMediaInput] {
        let arr = try XCTUnwrap(raw as? [[String: Any]])
        return try arr.map { o in
            ThreadMessageMediaInput(
                messageId: try XCTUnwrap(o["message_id"] as? String),
                createdAtMs: try XCTUnwrap(int64Value(o["created_at_ms"])),
                senderUserId: try XCTUnwrap(o["sender_user_id"] as? String),
                bodyText: try XCTUnwrap(o["body_text"] as? String),
                isDeleted: try XCTUnwrap(o["is_deleted"] as? Bool)
            )
        }
    }

    private static func parsePresenceQueue(threadId: String, raw: Any?) throws -> [MediaQueueItem] {
        let arr = try XCTUnwrap(raw as? [[String: Any]])
        let msgs = try arr.map { o in
            ThreadMessageMediaInput(
                messageId: try XCTUnwrap(o["message_id"] as? String),
                createdAtMs: try XCTUnwrap(int64Value(o["created_at_ms"])),
                senderUserId: try XCTUnwrap(o["sender_user_id"] as? String),
                bodyText: try XCTUnwrap(o["body_text"] as? String),
                metadataByTrackIndex: [
                    0: E2eeTrackMetadata(
                        isrc: o["isrc"] as? String,
                        title: o["title"] as? String,
                        artist: o["artist"] as? String,
                        durationMs: 240_000
                    )
                ]
            )
        }
        return ThreadMediaQueueEngine.buildQueues(threadId: threadId, messages: msgs).musicQueue
    }

    private static func parseAnchor(_ raw: Any?) throws -> WatchTogetherAnchorState {
        let o = try XCTUnwrap(raw as? [String: Any])
        return WatchTogetherAnchorState(
            sessionId: try XCTUnwrap(o["session_id"] as? String),
            videoId: try XCTUnwrap(o["video_id"] as? String),
            queueItemId: o["queue_item_id"] as? String,
            playing: try XCTUnwrap(o["playing"] as? Bool),
            anchorPositionMs: try XCTUnwrap(int64Value(o["anchor_position_ms"])),
            anchorServerEpochMs: try XCTUnwrap(int64Value(o["anchor_server_epoch_ms"])),
            revision: try XCTUnwrap(int64Value(o["revision"])),
            playbackRate: try XCTUnwrap(doubleValue(o["playback_rate"])),
            actorUserId: try XCTUnwrap(o["actor_user_id"] as? String)
        )
    }
}
