import Foundation
import VipiCore
import XCTest

final class Wave6A2CoreTests: XCTestCase {
    // MARK: - JumpBackAnchor & JumpBackStack

    func testJumpBackStackRecordsPreservesOriginalConsumesAndAutoClears() {
        var stack = JumpBackStack()
        XCTAssertFalse(stack.isVisible)

        let origin = UUID()
        let firstTarget = UUID()
        let secondTarget = UUID()

        // Jumping to same message is a no-op.
        stack.recordJump(from: origin, to: origin, source: .quotedReply)
        XCTAssertNil(stack.current)

        // First jump records origin anchor.
        stack.recordJump(
            from: origin,
            to: firstTarget,
            wasFollowingLatest: true,
            label: "Back to reading",
            source: .quotedReply
        )
        XCTAssertTrue(stack.isVisible)
        XCTAssertEqual(stack.current?.returnMessageID, origin)
        XCTAssertEqual(stack.current?.label, "Back to reading")
        XCTAssertEqual(stack.current?.wasFollowingLatest, true)

        // Chained jump preserves original reading anchor by default.
        stack.recordJump(from: firstTarget, to: secondTarget, wasFollowingLatest: false, source: .mediaDrawer)
        XCTAssertEqual(stack.current?.returnMessageID, origin)
        XCTAssertEqual(stack.current?.source, .quotedReply)

        // Scrolling near bottom auto-clears when origin was following latest.
        stack.clearIfReached(visibleMessageIDs: [secondTarget], nearBottom: false)
        XCTAssertTrue(stack.isVisible)
        stack.clearIfReached(visibleMessageIDs: [secondTarget], nearBottom: true)
        XCTAssertFalse(stack.isVisible)

        // Mid-timeline anchor auto-clears when return message becomes visible.
        stack.recordJump(from: origin, to: firstTarget, wasFollowingLatest: false, source: .search)
        stack.clearIfReached(visibleMessageIDs: [firstTarget], nearBottom: true)
        XCTAssertTrue(stack.isVisible)
        stack.clearIfReached(visibleMessageIDs: [origin], nearBottom: false)
        XCTAssertFalse(stack.isVisible)

        // Consume returns anchor and clears; dismiss clears cleanly.
        stack.recordJump(from: origin, to: firstTarget, source: .digest)
        let consumed = stack.consume()
        XCTAssertEqual(consumed?.returnMessageID, origin)
        XCTAssertNil(stack.current)

        stack.recordJump(from: origin, to: firstTarget, source: .mediaDrawer)
        stack.dismiss()
        XCTAssertNil(stack.current)
    }

    // MARK: - PeerTimezoneHint Wire Parity & Cross-Timezone Policy

    func testPeerTimezoneHintWireRoundTripAndFaultTolerance() throws {
        struct WireContainer: Codable {
            let text: String
            let timezone_hint: EncodedTimezoneHint?
        }

        // Active timezone hint encodes exact keys: version, revision, tz.
        let active = try PeerTimezoneHint(revision: 1_734_145_000_000, tz: "Asia/Tokyo")
        let encodedActive = try JSONEncoder().encode(
            WireContainer(text: "Hi", timezone_hint: EncodedTimezoneHint(active)))
        let activeJSON = try XCTUnwrap(
            JSONSerialization.jsonObject(with: encodedActive) as? [String: Any]
        )
        let hintObj = try XCTUnwrap(activeJSON["timezone_hint"] as? [String: Any])
        XCTAssertEqual(hintObj["version"] as? Int, 1)
        XCTAssertEqual((hintObj["revision"] as? NSNumber)?.int64Value, 1_734_145_000_000)
        XCTAssertEqual(hintObj["tz"] as? String, "Asia/Tokyo")
        XCTAssertEqual(Set(hintObj.keys), Set(["version", "revision", "tz"]))

        let decodedActive = try JSONDecoder().decode(WireContainer.self, from: encodedActive)
        XCTAssertEqual(decodedActive.timezone_hint?.value, active)
        XCTAssertEqual(decodedActive.timezone_hint?.value?.isShared, true)

        // Cleared tombstone MUST explicitly emit `"tz": null` on the wire.
        let cleared = try PeerTimezoneHint.cleared(revision: 1_734_145_005_000)
        let encodedCleared = try JSONEncoder().encode(
            WireContainer(text: "Bye", timezone_hint: EncodedTimezoneHint(cleared))
        )
        let clearedString = try XCTUnwrap(String(data: encodedCleared, encoding: .utf8))
        XCTAssertTrue(clearedString.contains("\"tz\":null"), "Expected explicit tz:null tombstone in \(clearedString)")
        let decodedCleared = try JSONDecoder().decode(WireContainer.self, from: encodedCleared)
        XCTAssertEqual(decodedCleared.timezone_hint?.value?.revision, 1_734_145_005_000)
        XCTAssertNil(decodedCleared.timezone_hint?.value?.tz)
        XCTAssertEqual(decodedCleared.timezone_hint?.value?.isShared, false)

        // Fault tolerance: future version or invalid IANA tz never drops the parent message.
        let malformedJSON = Data(
            #"{"text":"Still arrives","timezone_hint":{"version":99,"revision":10,"tz":"Mars/Olympus"}}"#.utf8
        )
        let decodedMalformed = try JSONDecoder().decode(WireContainer.self, from: malformedJSON)
        XCTAssertEqual(decodedMalformed.text, "Still arrives")
        XCTAssertNil(decodedMalformed.timezone_hint?.value)

        let invalidTZJSON = Data(
            #"{"text":"Valid text","timezone_hint":{"version":1,"revision":10,"tz":"Not/A_Zone"}}"#.utf8
        )
        let decodedInvalidTZ = try JSONDecoder().decode(WireContainer.self, from: invalidTZJSON)
        XCTAssertEqual(decodedInvalidTZ.text, "Valid text")
        XCTAssertNil(decodedInvalidTZ.timezone_hint?.value)
    }

    func testPeerLocalTimePolicyEnforcesTwoHourDeltaAndQuietHours() throws {
        // Fixed instant: 2026-01-15 14:40:00 UTC.
        // In America/New_York (UTC-5): 09:40 AM
        // In America/Chicago (UTC-6):  08:40 AM (1h delta -> suppressed)
        // In Asia/Tokyo (UTC+9):       11:40 PM (14h delta -> shown + quiet hours!)
        // In Europe/London (UTC+0):    02:40 PM (5h delta -> shown, daytime)
        let formatter = ISO8601DateFormatter()
        let fixedNow = try XCTUnwrap(formatter.date(from: "2026-01-15T14:40:00Z"))
        let nyc = try XCTUnwrap(TimeZone(identifier: "America/New_York"))
        let enUS = Locale(identifier: "en_US_POSIX")

        // 1h difference -> suppressed (< 7200s).
        XCTAssertNil(
            PeerLocalTimePolicy.evaluate(
                peerTimeZoneID: "America/Chicago",
                localTimeZone: nyc,
                now: fixedNow,
                locale: enUS
            )
        )

        // Tokyo (23:40 -> quiet hours!).
        let tokyo = try XCTUnwrap(
            PeerLocalTimePolicy.evaluate(
                peerTimeZoneID: "Asia/Tokyo",
                localTimeZone: nyc,
                now: fixedNow,
                locale: enUS
            )
        )
        XCTAssertEqual(tokyo.peerHour24, 23)
        XCTAssertEqual(tokyo.peerMinute, 40)
        XCTAssertEqual(tokyo.offsetDeltaSeconds, 14 * 3600)
        XCTAssertTrue(tokyo.isQuietHours)
        XCTAssertEqual(tokyo.relativeOffsetLabel, "+14h")
        XCTAssertTrue(tokyo.whisperLabel(peerName: "Maya").contains("for Maya"))

        let tokyoJa = try XCTUnwrap(
            PeerLocalTimePolicy.evaluate(
                peerTimeZoneID: "Asia/Tokyo",
                localTimeZone: nyc,
                now: fixedNow,
                locale: Locale(identifier: "ja_JP")
            )
        )
        XCTAssertFalse(tokyoJa.whisperLabel(peerName: "マヤ").contains("for "))
        XCTAssertTrue(tokyoJa.whisperLabel(peerName: "マヤ").hasSuffix("（マヤ）"))

        // London (14:40 -> daytime, not quiet hours).
        let london = try XCTUnwrap(
            PeerLocalTimePolicy.evaluate(
                peerTimeZoneID: "Europe/London",
                localTimeZone: nyc,
                now: fixedNow,
                locale: enUS
            )
        )
        XCTAssertEqual(london.peerHour24, 14)
        XCTAssertFalse(london.isQuietHours)
        XCTAssertEqual(london.relativeOffsetLabel, "+5h")

        // Quiet hour boundary checks: 22:00..06:59 quiet, 07:00..21:59 awake.
        XCTAssertFalse(PeerLocalTimePolicy.isQuietHour(21))
        XCTAssertTrue(PeerLocalTimePolicy.isQuietHour(22))
        XCTAssertTrue(PeerLocalTimePolicy.isQuietHour(0))
        XCTAssertTrue(PeerLocalTimePolicy.isQuietHour(6))
        XCTAssertFalse(PeerLocalTimePolicy.isQuietHour(7))
    }

    // MARK: - SavedMessageModel & Reminder Presets

    func testSavedMessageExcerptAndReminderPresets() throws {
        XCTAssertEqual(SavedMessageText.excerpt(from: "Voice message", attachmentKind: "voice"), "Voice note")
        XCTAssertEqual(SavedMessageText.excerpt(from: "   ", attachmentKind: "photo"), "Photo")
        XCTAssertEqual(SavedMessageText.excerpt(from: "Hello\n\tworld  from   Vipi"), "Hello world from Vipi")

        let longText = String(repeating: "a", count: 200)
        let bounded = SavedMessageText.excerpt(from: longText)
        XCTAssertLessThanOrEqual(bounded.count, SavedMessageText.maxExcerptChars)
        XCTAssertTrue(bounded.hasSuffix("…"))

        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "UTC"))
        let morning = try XCTUnwrap(ISO8601DateFormatter().date(from: "2026-06-10T10:30:00Z"))

        let inOneHour = MessageReminderPreset.inOneHour.fireDate(from: morning, calendar: calendar)
        XCTAssertEqual(inOneHour.timeIntervalSince(morning), 3600, accuracy: 1)

        let tonight = MessageReminderPreset.tonight8PM.fireDate(from: morning, calendar: calendar)
        XCTAssertEqual(calendar.component(.day, from: tonight), 10)
        XCTAssertEqual(calendar.component(.hour, from: tonight), 20)
        XCTAssertEqual(calendar.component(.minute, from: tonight), 0)

        let tomorrow = MessageReminderPreset.tomorrow9AM.fireDate(from: morning, calendar: calendar)
        XCTAssertEqual(calendar.component(.day, from: tomorrow), 11)
        XCTAssertEqual(calendar.component(.hour, from: tomorrow), 9)
        XCTAssertEqual(calendar.component(.minute, from: tomorrow), 0)

        // Past 8 PM, Tonight · 8:00 PM advances to the next strictly future 8:00 PM.
        let lateNight = try XCTUnwrap(ISO8601DateFormatter().date(from: "2026-06-10T21:15:00Z"))
        let next8PM = MessageReminderPreset.tonight8PM.fireDate(from: lateNight, calendar: calendar)
        XCTAssertGreaterThan(next8PM, lateNight)
        XCTAssertEqual(calendar.component(.day, from: next8PM), 11)
        XCTAssertEqual(calendar.component(.hour, from: next8PM), 20)
    }

    // MARK: - UnreadDigestBuilder

    func testUnreadDigestBuilderRequiresThresholdAndExtractsDeterministicTargets() throws {
        // 14 unread messages -> below threshold -> nil.
        let tooFew = (0..<14).map { idx in
            UnreadDigestMessage(
                id: UUID(),
                timestampMs: Int64(1_000 + idx),
                text: "Msg \(idx)",
                isFromSelf: false
            )
        }
        XCTAssertNil(UnreadDigestBuilder.build(from: tooFew))

        // 16 unread incoming + 2 self messages mixed in out-of-order.
        let firstUnreadID = UUID()
        let firstReplyID = UUID()
        let secondReplyID = UUID()
        let firstLinkID = UUID()
        let secondLinkID = UUID()
        let firstPhotoID = UUID()
        let firstVoiceID = UUID()

        var batch: [UnreadDigestMessage] = [
            // Out-of-order self message (ignored).
            UnreadDigestMessage(
                id: UUID(), timestampMs: 500, text: "My own", isFromSelf: true, replyToSenderIsSelf: true,
                photoCount: 2, voiceCount: 1
            ),
            UnreadDigestMessage(
                id: firstUnreadID, timestampMs: 1_000, text: "Morning!", isFromSelf: false
            ),
            UnreadDigestMessage(
                id: firstReplyID, timestampMs: 2_000, text: "Yes let's go", isFromSelf: false,
                replyToSenderIsSelf: true
            ),
            UnreadDigestMessage(
                id: firstLinkID, timestampMs: 3_000,
                text: "Listen https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                isFromSelf: false,
                linkPreviewURL: "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                linkPreviewTitle: "Track"
            ),
            UnreadDigestMessage(
                id: firstPhotoID, timestampMs: 4_000, text: "Look at this ramen", isFromSelf: false,
                photoCount: 2
            ),
            UnreadDigestMessage(
                id: firstVoiceID, timestampMs: 5_000, text: "Voice message", isFromSelf: false,
                voiceCount: 1
            ),
            UnreadDigestMessage(
                id: secondReplyID, timestampMs: 6_000, text: "Sounds good", isFromSelf: false,
                replyToSenderIsSelf: true
            ),
            UnreadDigestMessage(
                id: secondLinkID, timestampMs: 7_000,
                text: "Meet here https://maps.google.com/?q=Shibuya",
                isFromSelf: false
            )
        ]
        for idx in 0..<9 {
            batch.append(
                UnreadDigestMessage(
                    id: UUID(), timestampMs: Int64(8_000 + idx * 100), text: "Chatter \(idx)", isFromSelf: false
                )
            )
        }
        // Shuffle input to confirm deterministic chronological ordering.
        let digest = try XCTUnwrap(UnreadDigestBuilder.build(from: batch.reversed()))
        XCTAssertEqual(digest.totalUnreadCount, 16)
        XCTAssertEqual(digest.firstUnreadMessageID, firstUnreadID)
        XCTAssertEqual(digest.rows.map(\.category), [.repliesToYou, .linksAndPlaces, .photos, .voiceNotes])

        let replies = try XCTUnwrap(digest.rows.first { $0.category == .repliesToYou })
        XCTAssertEqual(replies.count, 2)
        XCTAssertEqual(replies.firstTargetMessageID, firstReplyID)

        // First link was both preview + inline text -> deduplicated to 1 + 1 Maps link = 2 total.
        let links = try XCTUnwrap(digest.rows.first { $0.category == .linksAndPlaces })
        XCTAssertEqual(links.count, 2)
        XCTAssertEqual(links.firstTargetMessageID, firstLinkID)
        XCTAssertEqual(links.detailHint, "Spotify")

        let photos = try XCTUnwrap(digest.rows.first { $0.category == .photos })
        XCTAssertEqual(photos.count, 2)
        XCTAssertEqual(photos.firstTargetMessageID, firstPhotoID)

        let voice = try XCTUnwrap(digest.rows.first { $0.category == .voiceNotes })
        XCTAssertEqual(voice.count, 1)
        XCTAssertEqual(voice.firstTargetMessageID, firstVoiceID)
    }
}
