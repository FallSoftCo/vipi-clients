import Foundation
import XCTest
@testable import VipiCore

final class VipiCoreCoverageOverhaulTests: XCTestCase {
    // MARK: - SourceReferencePresentation

    func testImmersionPresentationCompleteAndSourceOnly() {
        let span = ImmersionSpan(
            range: NSRange(location: 6, length: 5),
            original: "world",
            translated: "mundo",
            targetRange: NSRange(location: 5, length: 5),
            romanization: nil
        )
        let complete = ImmersionPresentation.complete(
            ImmersionResult(original: "Hello world!", translation: "Hola mundo!", spans: [span])
        )
        XCTAssertEqual(complete.original, "Hello world!")
        XCTAssertEqual(complete.translation, "Hola mundo!")
        XCTAssertEqual(complete.spans, [span])
        XCTAssertEqual(
            complete.speech(source: "en", target: "es"),
            [
                SpeechSpan(text: "Hello ", language: "en"),
                SpeechSpan(text: "mundo", language: "es"),
                SpeechSpan(text: "!", language: "en")
            ]
        )
        XCTAssertEqual(
            complete.speech(source: "en", target: "es", revealed: [span.id]),
            [
                SpeechSpan(text: "Hello ", language: "en"),
                SpeechSpan(text: "world", language: "en"),
                SpeechSpan(text: "!", language: "en")
            ]
        )

        let sourceOnly = ImmersionPresentation.sourceOnly(original: "Hola", target: "es")
        XCTAssertEqual(sourceOnly.original, "Hola")
        XCTAssertNil(sourceOnly.translation)
        XCTAssertEqual(sourceOnly.spans, [])
        XCTAssertEqual(sourceOnly.speech(source: "en", target: "es"), [SpeechSpan(text: "Hola", language: "en")])

        let emptySourceOnly = ImmersionPresentation.sourceOnly(original: "", target: "es")
        XCTAssertEqual(emptySourceOnly.speech(source: "en", target: "es"), [])
    }

    // MARK: - ImmersionPresentationState

    func testImmersionRequestIdentityDistinguishesRawUTF8Encoding() {
        let gen = UUID()
        let composed = ImmersionRequestIdentity(
            messageID: "m1", text: "caf\u{00E9}", source: "en", target: "fr", inputLanguage: "en", generation: gen)
        let decomposed = ImmersionRequestIdentity(
            messageID: "m1", text: "cafe\u{0301}", source: "en", target: "fr", inputLanguage: "en", generation: gen)
        XCTAssertEqual(composed.text, decomposed.text)
        XCTAssertNotEqual(composed, decomposed)
        XCTAssertEqual(Set([composed, decomposed]).count, 2)
    }

    func testFullMessageTranslationCodablePresentationAndPracticeSpeech() throws {
        let words = [
            WordReplacement(start: 0, length: 4, source: "Good", target: "Buenos", reading: nil),
            WordReplacement(start: 5, length: 7, source: "morning", target: "días", reading: "DE-as"),
            WordReplacement(start: 17, length: 6, source: "friend", target: "amigo", reading: nil)
        ]
        let translation = FullMessageTranslation(
            original: "Good morning, my friend!",
            practiceText: "Buenos días, mi amigo!",
            meaningText: "Good morning, my friend!",
            inputLanguage: "en",
            practiceLanguage: "es",
            meaningLanguage: "en",
            practiceReading: "BWE-nos DE-as",
            readingState: FullMessageReadingState(status: .available, policy: "v1"),
            words: words
        )

        let encoded = try JSONEncoder().encode(translation)
        let decoded = try JSONDecoder().decode(FullMessageTranslation.self, from: encoded)
        XCTAssertEqual(decoded, translation)

        // Damaged derivative reading metadata must not break decoding of the translated message.
        let damagedJSON = """
            {
              "original": "Hello",
              "practiceText": "Hola",
              "meaningText": "Hello",
              "inputLanguage": "en",
              "practiceLanguage": "es",
              "meaningLanguage": "en",
              "practiceReading": 12345,
              "readingState": "corrupted"
            }
            """.data(using: .utf8)!
        let recovered = try JSONDecoder().decode(FullMessageTranslation.self, from: damagedJSON)
        XCTAssertEqual(recovered.practiceText, "Hola")
        XCTAssertNil(recovered.practiceReading)
        XCTAssertNil(recovered.readingState)
        XCTAssertEqual(recovered.practiceSpeech, [SpeechSpan(text: "Hola", language: "es")])

        let updated = recovered.withReading(
            "OH-la", state: FullMessageReadingState(status: .available, policy: "v2"))
        XCTAssertEqual(updated.practiceReading, "OH-la")
        XCTAssertEqual(updated.readingState?.policy, "v2")

        let presentation = translation.presentation
        XCTAssertEqual(presentation.spans.count, 3)
        XCTAssertEqual(presentation.spans[0].targetRange, NSRange(location: 0, length: 6))
        XCTAssertEqual(presentation.spans[1].targetRange, NSRange(location: 7, length: 4))
        XCTAssertEqual(presentation.spans[1].displayedTarget, "DE-as")
        XCTAssertEqual(presentation.spans[0].displayedTarget, "Buenos")

        // Adjacent words separated only by space merge into one speech span; non-adjacent stays separate.
        XCTAssertEqual(
            translation.practiceSpeech,
            [
                SpeechSpan(text: "Buenos días", language: "es"),
                SpeechSpan(text: "amigo", language: "es")
            ]
        )
    }

    // MARK: - SavedMessageModel

    func testSavedMessageRecordReminderPresetsAndExcerptSanitization() throws {
        let msgID = UUID()
        let senderID = UUID()
        let accountID = UUID()
        let record = SavedMessageRecord(
            conversationKey: "direct:peer",
            messageID: msgID,
            messageTimestampMs: 1_700_000_000_000,
            savedAtMs: 1_700_000_001_000,
            outgoing: false,
            senderID: senderID,
            excerpt: "  Hello\u{0007}\t\n  world   ",
            attachmentKind: nil
        )
        XCTAssertEqual(record.id, SavedMessageRecord.storageKey(conversationKey: "direct:peer", messageID: msgID))
        XCTAssertEqual(record.excerpt, "Hello world")
        let roundTripped = try JSONDecoder().decode(SavedMessageRecord.self, from: JSONEncoder().encode(record))
        XCTAssertEqual(roundTripped, record)

        let notifID = MessageReminderRecord.makeNotificationIdentifier(
            account: accountID, conversationKey: "direct:peer", messageID: msgID)
        XCTAssertTrue(notifID.hasPrefix(MessageReminderRecord.accountPrefix(for: accountID)))
        let reminder = MessageReminderRecord(
            notificationIdentifier: notifID,
            conversationKey: "direct:peer",
            messageID: msgID,
            messageTimestampMs: 100,
            fireAtMs: 200
        )
        XCTAssertEqual(reminder.id, notifID)

        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(secondsFromGMT: 0)!
        let morning = utc.date(from: DateComponents(year: 2026, month: 6, day: 10, hour: 10, minute: 0))!
        let lateEvening = utc.date(from: DateComponents(year: 2026, month: 6, day: 10, hour: 21, minute: 0))!

        XCTAssertEqual(MessageReminderPreset.inOneHour.id, "inOneHour")
        XCTAssertEqual(MessageReminderPreset.inOneHour.defaultTitle, "In 1 hour")
        XCTAssertEqual(MessageReminderPreset.tonight8PM.defaultTitle, "Tonight · 8:00 PM")
        XCTAssertEqual(MessageReminderPreset.tomorrow9AM.defaultTitle, "Tomorrow · 9:00 AM")

        XCTAssertEqual(
            MessageReminderPreset.inOneHour.fireDate(from: morning, calendar: utc),
            morning.addingTimeInterval(3600))
        let tonightFromMorning = MessageReminderPreset.tonight8PM.fireDate(from: morning, calendar: utc)
        XCTAssertEqual(utc.component(.day, from: tonightFromMorning), 10)
        XCTAssertEqual(utc.component(.hour, from: tonightFromMorning), 20)

        let tonightFromLate = MessageReminderPreset.tonight8PM.fireDate(from: lateEvening, calendar: utc)
        XCTAssertEqual(utc.component(.day, from: tonightFromLate), 11)
        XCTAssertEqual(utc.component(.hour, from: tonightFromLate), 20)

        let tomorrow = MessageReminderPreset.tomorrow9AM.fireDate(from: morning, calendar: utc)
        XCTAssertEqual(utc.component(.day, from: tomorrow), 11)
        XCTAssertEqual(utc.component(.hour, from: tomorrow), 9)

        XCTAssertEqual(SavedMessageText.excerpt(from: "", attachmentKind: "photo"), "Photo")
        XCTAssertEqual(SavedMessageText.excerpt(from: "   ", attachmentKind: "video"), "Video")
        XCTAssertEqual(SavedMessageText.excerpt(from: "Mensaje de voz", attachmentKind: "voice"), "Voice note")
        XCTAssertEqual(SavedMessageText.excerpt(from: "", attachmentKind: nil), "Saved message")
        let longText = String(repeating: "a", count: 200)
        let truncated = SavedMessageText.excerpt(from: longText, maxChars: 20)
        XCTAssertTrue(truncated.hasSuffix("…"))
        XCTAssertLessThanOrEqual(truncated.count, 20)
    }

    // MARK: - SourceOrthography & ImmersionCopyText

    func testSourceOrthographyArabicJoinersSurrogatesAndBounds() {
        let arabicWord = "الكتاب"
        // Splitting inside an Arabic orthographic word must be forbidden.
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: arabicWord, range: NSRange(location: 0, length: 2)))
        // Replacing the full Arabic word is permitted.
        XCTAssertTrue(
            SourceOrthography.permitsReplacement(
                in: arabicWord, range: NSRange(location: 0, length: arabicWord.utf16.count)))

        // Splitting across combining vowel marks / tatweel between Arabic letters must also be forbidden.
        let voweled = "كِـ\u{200D}تَاب"
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: voweled, range: NSRange(location: 0, length: 2)))
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: voweled, range: NSRange(location: 2, length: 2)))

        // Surrogate pairs (emoji) and out-of-bounds ranges.
        let emojiText = "😀 hello 😀"
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: emojiText, range: NSRange(location: 1, length: 1)))
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: emojiText, range: NSRange(location: -1, length: 2)))
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: emojiText, range: NSRange(location: 0, length: 0)))
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: emojiText, range: NSRange(location: 0, length: 99)))
        XCTAssertTrue(SourceOrthography.permitsReplacement(in: emojiText, range: NSRange(location: 3, length: 5)))
    }

    func testImmersionCopyTextEdgeCasesAndLatinBoundarySpacing() {
        let span = ImmersionSpan(
            range: NSRange(location: 0, length: 5),
            original: "hello",
            translated: "こんにちは",
            targetRange: NSRange(location: 0, length: 5),
            romanization: "konnichiwa"
        )
        let presentation = ImmersionPresentation.complete(
            ImmersionResult(original: "hello world", translation: "こんにちは world", spans: [span])
        )

        // Invalid ranges return empty run.
        let badSpan = ImmersionSpan(
            range: NSRange(location: 50, length: 2), original: "x", translated: "y",
            targetRange: NSRange(location: 0, length: 1))
        XCTAssertEqual(ImmersionCopyText.run(for: badSpan, in: presentation, showingOriginal: false).text, "")
        XCTAssertEqual(
            ImmersionCopyText.run(
                for: span, in: presentation, showingOriginal: true,
                selectedOriginalRange: NSRange(location: 100, length: 1)
            ).text,
            "")
        XCTAssertEqual(
            ImmersionCopyText.run(
                for: span, in: presentation, showingOriginal: true,
                selectedOriginalRange: NSRange(location: 6, length: 5)
            ).text,
            "")

        // Script vs romanization vs original slice.
        XCTAssertEqual(
            ImmersionCopyText.run(for: span, in: presentation, showingOriginal: false, script: false).text,
            "konnichiwa")
        XCTAssertEqual(
            ImmersionCopyText.run(for: span, in: presentation, showingOriginal: false, script: true).text,
            "こんにちは")
        XCTAssertEqual(
            ImmersionCopyText.run(
                for: span, in: presentation, showingOriginal: true,
                selectedOriginalRange: NSRange(location: 1, length: 3)
            ).text,
            "ell")

        // Adjacent distinct translated Latin slots gain a space (including combining marks),
        // while both-original runs or non-Latin/emoji edges do not insert extra spaces.
        XCTAssertEqual(
            ImmersionCopyText.compose([
                ImmersionCopyRun(text: "cafe\u{0301}", slotID: 1, showsOriginal: false),
                ImmersionCopyRun(text: "caliente", slotID: 2, showsOriginal: false)
            ]),
            "cafe\u{0301} caliente")
        XCTAssertEqual(
            ImmersionCopyText.compose([
                ImmersionCopyRun(text: "hot", slotID: 1, showsOriginal: true),
                ImmersionCopyRun(text: "coffee", slotID: 2, showsOriginal: true)
            ]),
            "hotcoffee")
        XCTAssertEqual(
            ImmersionCopyText.compose([
                ImmersionCopyRun(text: "😀", slotID: 1, showsOriginal: false),
                ImmersionCopyRun(text: "hola", slotID: 2, showsOriginal: false)
            ]),
            "😀hola")
    }

    // MARK: - IndoAryanReadings

    func testIndoAryanReadingsAllLanguagesAndPhonologyRules() {
        XCTAssertTrue(IndoAryanReadings.supports("hi"))
        XCTAssertTrue(IndoAryanReadings.supports("mr"))
        XCTAssertTrue(IndoAryanReadings.supports("gu"))
        XCTAssertTrue(IndoAryanReadings.supports("bn"))
        XCTAssertFalse(IndoAryanReadings.supports("en"))

        // Hindi: schwa deletion, conjuncts, nukta, homorganic nasal (m before p/b/m, n before others),
        // chandrabindu medial vs final, visarga, and independent vowels + matras.
        let hindi = IndoAryanReadings.resolve(
            "नमस्ते भारत! ज़िंदगी क़लम फ़ूल संबंध चाँद माँ अतः अआइईउऊऋऑएऐओऔ", language: "hi")
        XCTAssertFalse(hindi.reading.isEmpty)
        XCTAssertTrue(hindi.reading.contains("namaste"))
        XCTAssertTrue(hindi.reading.contains("z"))
        XCTAssertTrue(hindi.reading.contains("q"))
        XCTAssertTrue(hindi.reading.contains("f"))
        XCTAssertTrue(hindi.reading.contains("mb"))
        XCTAssertTrue(hindi.reading.contains("ḥ"))
        XCTAssertEqual(hindi.pieces.first?.startUTF16, 0)
        XCTAssertEqual(hindi.pieces.last?.endUTF16, "नमस्ते भारत! ज़िंदगी क़लम फ़ूल संबंध चाँद माँ अतः अआइईउऊऋऑएऐओऔ".utf16.count)

        // Hindi final -y retention after i/ī/u (प्रिय -> priya, not priy).
        let priya = IndoAryanReadings.resolve("प्रिय", language: "hi")
        XCTAssertTrue(priya.reading.hasSuffix("ya"))

        // Precomposed nukta codepoints and Marathi ळ + ZWNJ/ZWJ.
        let marathi = IndoAryanReadings.resolve(
            "बाळ \u{0958}\u{0959}\u{095A}\u{095B}\u{095C}\u{095D}\u{095E}\u{095F}\u{200C}\u{200D}", language: "mr")
        XCTAssertTrue(marathi.reading.contains("ḷ"))
        XCTAssertTrue(marathi.reading.contains("q"))

        // Gujarati independent vowels, matras, conjuncts, anusvara/visarga.
        let gujarati = IndoAryanReadings.resolve("નમસ્તે ગુજરાત અઆઇઈઉઊઋઍએઐઑઓઔ કંકુ અં અઃ", language: "gu")
        XCTAssertTrue(gujarati.reading.contains("namaste"))
        XCTAssertTrue(gujarati.reading.contains("gujrāt") || gujarati.reading.contains("gujarāt"))

        // Bengali: inherent 'o', 2-unit final -ch keeping 'o', 3-unit initial o->a shift, nukta, independent vowels & matras.
        let bengali = IndoAryanReadings.resolve(
            "নমস্কার বাংলা অআইঈউঊঋএঐওঔ কখগঘঙচছজঝঞটঠডঢণতথদধনপফবভমযরলশষসহ ড় ঢ় য় ৎ অং অঁ অঃ গছ কলম", language: "bn")
        XCTAssertTrue(bengali.reading.contains("nomoskār") || bengali.reading.contains("namoskār"))
        XCTAssertTrue(bengali.reading.contains("ṛ"))
        XCTAssertTrue(bengali.reading.contains("ḥ"))
    }

    // MARK: - HandleGenerator

    func testHandleGeneratorValidationAndDeterministicExclusion() {
        struct SeededRNG: RandomNumberGenerator {
            var state: UInt64
            mutating func next() -> UInt64 {
                state = state &* 6364136223846793005 &+ 1442695040888963407
                return state
            }
        }

        XCTAssertFalse(HandleGenerator.isValid("vipi"))
        XCTAssertFalse(HandleGenerator.isValid("admin"))
        XCTAssertFalse(HandleGenerator.isValid("system"))
        XCTAssertFalse(HandleGenerator.isValid("ab"))
        XCTAssertFalse(HandleGenerator.isValid("1abc"))
        XCTAssertFalse(HandleGenerator.isValid("BadCase"))
        XCTAssertFalse(HandleGenerator.isValid(String(repeating: "a", count: 25)))
        XCTAssertTrue(HandleGenerator.isValid("sunny_otter_12345"))

        var rng1 = SeededRNG(state: 42)
        let first = HandleGenerator.generate(using: &rng1)
        XCTAssertTrue(HandleGenerator.isValid(first))

        var rng2 = SeededRNG(state: 42)
        let excluded = HandleGenerator.generate(excluding: "  \(first.uppercased())  ", using: &rng2)
        XCTAssertNotEqual(first, excluded)
        XCTAssertTrue(HandleGenerator.isValid(excluded))
    }

    // MARK: - CallMeModels

    func testCallMeModelsValidationSerializationAndActiveRecordState() throws {
        for urgency in CallMeUrgency.allCases {
            XCTAssertFalse(urgency.title.isEmpty)
            XCTAssertFalse(urgency.subtitle.isEmpty)
        }
        XCTAssertTrue(CallMeUrgency.casual.sendsSilently)
        XCTAssertFalse(CallMeUrgency.soon.sendsSilently)
        XCTAssertFalse(CallMeUrgency.urgent.sendsSilently)

        for preset in CallMeTimingPreset.allCases {
            XCTAssertFalse(preset.id.isEmpty)
            XCTAssertFalse(preset.title.isEmpty)
            XCTAssertGreaterThan(preset.ttlMs, 0)
        }

        let nowMs: Int64 = 1_700_000_000_000
        let request = CallMePayload.makeRequest(
            urgency: .urgent,
            preset: .in20Min,
            topic: "Quick\r\ncheck\u{0007} " + String(repeating: "x", count: 100),
            nowMs: nowMs
        )
        XCTAssertEqual(request.topic?.count, CallMePayload.maxTopicLength)
        XCTAssertFalse(request.shouldSendSilently)
        XCTAssertTrue(request.fallbackText().contains("Urgent"))
        XCTAssertEqual(request.windowSummary, "In 20 min")
        XCTAssertNotNil(request.validated())

        let encoded = try JSONEncoder().encode(request)
        let decoded = try JSONDecoder().decode(CallMePayload.self, from: encoded)
        XCTAssertEqual(decoded, request)

        // Follow-ups & window summaries.
        XCTAssertTrue(request.makeFollowUp(action: .ack).shouldSendSilently)
        XCTAssertTrue(request.makeFollowUp(action: .ack).fallbackText().contains("Can’t call today"))
        XCTAssertTrue(request.makeFollowUp(action: .cancel).fallbackText().contains("Never mind"))
        XCTAssertTrue(request.makeFollowUp(action: .resolved).fallbackText().contains("resolved"))

        let afterTwoHours = CallMePayload(
            id: UUID().uuidString, action: .request, urgency: .casual, window: .afterDelay,
            delayMin: 120, expiresAtMs: nowMs + 10_000, topic: nil)
        XCTAssertTrue(afterTwoHours.shouldSendSilently)
        XCTAssertEqual(afterTwoHours.windowSummary, "After 2 hr")
        XCTAssertEqual(
            CallMePayload(
                id: UUID().uuidString, action: .request, urgency: .soon, window: .afterDelay,
                delayMin: 60, expiresAtMs: nowMs + 10_000
            ).windowSummary, "After 1 hr")
        XCTAssertEqual(
            CallMePayload(
                id: UUID().uuidString, action: .request, urgency: .soon, window: .afterDelay,
                delayMin: 0, expiresAtMs: nowMs + 10_000
            ).windowSummary, "Later")
        XCTAssertEqual(
            CallMePayload(
                id: UUID().uuidString, action: .request, urgency: .soon, window: .availableFor,
                delayMin: 30, expiresAtMs: nowMs + 10_000
            ).windowSummary, "Free for 30m")
        XCTAssertEqual(
            CallMePayload(
                id: UUID().uuidString, action: .request, urgency: .soon, window: .availableFor,
                delayMin: 0, expiresAtMs: nowMs + 10_000
            ).windowSummary, "Free now")
        XCTAssertEqual(
            CallMePayload(
                id: UUID().uuidString, action: .request, urgency: .soon, window: .whenFree,
                delayMin: 0, expiresAtMs: nowMs + 10_000
            ).windowSummary, "When free")

        // Rejection cases.
        XCTAssertNil(
            CallMePayload(
                version: 99, id: UUID().uuidString, action: .request, urgency: .soon, window: .whenFree,
                expiresAtMs: nowMs + 1
            ).validated())
        XCTAssertNil(
            CallMePayload(
                id: "not-a-uuid", action: .request, urgency: .soon, window: .whenFree, expiresAtMs: nowMs + 1
            ).validated())
        XCTAssertNil(
            CallMePayload(
                id: UUID().uuidString, action: .request, urgency: .soon, window: .whenFree, expiresAtMs: 0
            ).validated())
        XCTAssertNil(
            CallMePayload(
                id: UUID().uuidString, action: .request, urgency: .soon, window: .afterDelay,
                delayMin: 2000, expiresAtMs: nowMs + 1
            ).validated())
        XCTAssertNil(CallMePayload.sanitizeTopic("   \n\t  "))

        // Fault-tolerant EncodedCallMePayload wrapper.
        let wrappedValid = try JSONDecoder().decode(
            EncodedCallMePayload.self, from: JSONEncoder().encode(EncodedCallMePayload(request)))
        XCTAssertEqual(wrappedValid.value, request)
        let wrappedMalformed = try JSONDecoder().decode(
            EncodedCallMePayload.self, from: Data(#"{"bad":true}"#.utf8))
        XCTAssertNil(wrappedMalformed.value)

        // CallMeActiveRecord lifecycle.
        let account = UUID()
        var incoming = CallMeActiveRecord(
            payload: request, peerID: UUID().uuidString, outgoing: false, createdAtMs: nowMs)
        XCTAssertEqual(incoming.inboxBadgeText, "Wants a call · Urgent")
        XCTAssertTrue(incoming.isActionable(at: nowMs))
        incoming.snoozedUntilMs = nowMs + 60_000
        XCTAssertTrue(incoming.isSnoozed(at: nowMs + 1_000))
        XCTAssertFalse(incoming.isActionable(at: nowMs + 1_000, includeSnoozed: false))
        XCTAssertTrue(incoming.isActionable(at: nowMs + 1_000, includeSnoozed: true))
        XCTAssertTrue(incoming.isTerminal(at: request.expiresAtMs))

        let outgoing = CallMeActiveRecord(
            payload: afterTwoHours, peerID: UUID().uuidString, outgoing: true, createdAtMs: nowMs,
            snoozedUntilMs: nowMs + 60_000)
        XCTAssertEqual(outgoing.inboxBadgeText, "Asked for a call · Casual")
        XCTAssertTrue(outgoing.isActionable(at: nowMs + 1_000))

        let snoozeID = CallMeActiveRecord.snoozeNotificationIdentifier(
            account: account, peerKey: "PEER", pingID: "PING")
        XCTAssertTrue(snoozeID.hasPrefix(CallMeActiveRecord.snoozeAccountPrefix(account: account)))
    }

    // MARK: - PeerLearningContext & LanguageBridgePolicy

    func testPeerLearningContextValidationCodableAndBridgePolicy() throws {
        XCTAssertThrowsError(try PeerLearningContext(version: 2, revision: 1, practice: "es"))
        XCTAssertThrowsError(try PeerLearningContext(revision: 0, practice: "es"))
        XCTAssertThrowsError(try PeerLearningContext(revision: 1, practice: "not a valid code!"))

        let ctx = try PeerLearningContext(revision: 5, practice: "ES_mx", known: "EN", mode: .deep)
        XCTAssertTrue(ctx.isShared)
        XCTAssertEqual(ctx.practice, "es-mx")
        XCTAssertEqual(ctx.known, "en")
        XCTAssertEqual(ctx.fingerprint, "1|es-mx|en|deep")

        let encoded = try JSONEncoder().encode(ctx)
        let decoded = try JSONDecoder().decode(PeerLearningContext.self, from: encoded)
        XCTAssertEqual(decoded, ctx)

        let cleared = try PeerLearningContext.cleared(revision: 6)
        XCTAssertFalse(cleared.isShared)
        XCTAssertEqual(cleared.fingerprint, "0|||")
        let clearedRoundTrip = try JSONDecoder().decode(
            PeerLearningContext.self, from: JSONEncoder().encode(cleared))
        XCTAssertEqual(clearedRoundTrip, cleared)
        XCTAssertEqual(cleared.validated(allowedLanguageCodes: ["en"]), cleared)

        // Missing practice key decodes as cleared.
        let omittedPractice = try JSONDecoder().decode(
            PeerLearningContext.self, from: Data(#"{"version":1,"revision":3}"#.utf8))
        XCTAssertFalse(omittedPractice.isShared)

        // Unknown practice rejected by catalog; disallowed known stripped.
        XCTAssertNil(ctx.validated(allowedLanguageCodes: ["en", "fr"]))
        let strippedKnown = ctx.validated(allowedLanguageCodes: ["es-mx"])
        XCTAssertEqual(strippedKnown?.practice, "es-mx")
        XCTAssertNil(strippedKnown?.known)

        // Fault-tolerant EncodedLearningContext.
        let wrapped = try JSONDecoder().decode(
            EncodedLearningContext.self, from: JSONEncoder().encode(EncodedLearningContext(ctx)))
        XCTAssertEqual(wrapped.value, ctx)
        let badWrapped = try JSONDecoder().decode(
            EncodedLearningContext.self, from: Data(#"{"version":99,"revision":0}"#.utf8))
        XCTAssertNil(badWrapped.value)

        // LanguageBridgePolicy & ReactionCornerHintPolicy.
        let tandemPeer = try PeerLearningContext(revision: 1, practice: "en", known: "es", mode: .shallow)
        let sharedPeer = try PeerLearningContext(revision: 1, practice: "es", known: "fr", mode: .deep)
        let oneWayPeer = try PeerLearningContext(revision: 1, practice: "ja", known: "en", mode: .shallow)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: tandemPeer), .tandem)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: sharedPeer), .sharedTarget)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: oneWayPeer), .oneWay)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: nil), .unshared)

        XCTAssertEqual(
            LanguageBridgePolicy.suggestedMatchTarget(
                myKnown: "en", myPractice: "es", peer: oneWayPeer, allowedLanguageCodes: ["en", "es", "ja"]),
            "ja")
        XCTAssertNil(
            LanguageBridgePolicy.suggestedMatchTarget(myKnown: "en", myPractice: "es", peer: sharedPeer))
        XCTAssertNil(
            LanguageBridgePolicy.suggestedMatchTarget(myKnown: "en", myPractice: "es", peer: tandemPeer))
        XCTAssertEqual(LanguageBridgePolicy.shortCode("zh-Hans"), "ZH")

        XCTAssertFalse(ReactionCornerHintPolicy.isRetired(openCount: 2))
        XCTAssertTrue(ReactionCornerHintPolicy.isRetired(openCount: 3))
        XCTAssertTrue(
            ReactionCornerHintPolicy.shouldShowRestingCue(
                openCount: 0, isLatestReactionCapableWithoutReactions: true))
        XCTAssertFalse(
            ReactionCornerHintPolicy.shouldShowRestingCue(
                openCount: 3, isLatestReactionCapableWithoutReactions: true))
    }

    // MARK: - ImmersionBrowserCore

    func testImmersionBrowserCoreCodecPolicyAndUrlValidation() throws {
        XCTAssertEqual(BrowserDomMode.coercedLiveMode(from: "deep"), .shallow)
        XCTAssertEqual(BrowserDomMode.coercedLiveMode(from: "SHALLOW"), .shallow)
        XCTAssertEqual(BrowserDomMode.coercedLiveMode(from: nil), .off)

        XCTAssertEqual(BrowserImmersionMode.off.next(), .shallow)
        XCTAssertEqual(BrowserImmersionMode.shallow.next(), .reader)
        XCTAssertEqual(BrowserImmersionMode.reader.next(), .off)
        XCTAssertEqual(BrowserImmersionMode.reader.liveDomMode, .off)
        XCTAssertEqual(ImmersionBrowserPolicy.liveWebViewMode(for: .shallow), .shallow)

        // Unknown reader block kind falls back safely to .paragraph.
        let decodedKind = try JSONDecoder().decode(BrowserReaderBlockKind.self, from: Data(#""callout""#.utf8))
        XCTAssertEqual(decodedKind, .paragraph)

        let p1 = BrowserReaderParagraph(id: "p1", kind: .heading, text: "First heading")
        let p2 = BrowserReaderParagraph(id: "p2", kind: .paragraph, text: "Second paragraph with plenty of words")
        let notReaderable = BrowserReaderArticle(
            requestId: "r1", title: "T", byline: "", siteName: "S", url: "https://example.com",
            isReaderable: false, paragraphs: [p1])
        XCTAssertFalse(notReaderable.canPresentReader)
        XCTAssertEqual(
            ImmersionBrowserPolicy.resolveReaderArticle(notReaderable),
            .fallbackToShallow(reason: .notReaderable))

        let emptyArticle = BrowserReaderArticle(
            requestId: "r2", title: "T", byline: "", siteName: "S", url: "https://example.com",
            isReaderable: true, paragraphs: [])
        XCTAssertEqual(
            ImmersionBrowserPolicy.resolveReaderArticle(emptyArticle),
            .fallbackToShallow(reason: .emptyContent))

        let article = BrowserReaderArticle(
            requestId: "r3", title: "Main Title", byline: "Author", siteName: "Site", url: "https://www.example.com",
            isReaderable: true, paragraphs: [p1, p2])
        XCTAssertTrue(article.canPresentReader)
        XCTAssertEqual(ImmersionBrowserPolicy.resolveReaderArticle(article), .showReader(article))
        XCTAssertEqual(
            ImmersionBrowserPolicy.readerSpeechText(
                article: article, translatedTitle: "Título", translations: ["p1": "Uno", "p2": "Dos"], maxChars: 0),
            "")
        XCTAssertEqual(
            ImmersionBrowserPolicy.readerSpeechText(
                article: article, translatedTitle: "Título", translations: ["p1": "Uno", "p2": "Dos"],
                visibleParagraphIDs: ["p2"], revealingOriginal: false),
            "Dos")
        XCTAssertEqual(
            ImmersionBrowserPolicy.readerSpeechText(
                article: article, translatedTitle: "Título", translations: ["p1": "Uno", "p2": "Dos"],
                revealingOriginal: true, maxChars: 24),
            "Main Title\n\nFirst")

        // URL policy edge cases: non-canonical numeric/octal/hex IPs, blocked ranges, displayHost.
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://0177.0.0.1/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://0x7f.0.0.1/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://127.1/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://192.168.1.1/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://169.254.169.254/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://100.64.0.1/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://203.0.113.5/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://app.internal/"))
        XCTAssertTrue(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://www.example.com/article"))
        XCTAssertEqual(ImmersionBrowserUrlPolicy.displayHost("https://www.example.com/a"), "example.com")
        XCTAssertEqual(ImmersionBrowserUrlPolicy.displayHost("not a url"), "")

        // Bridge codec inbound & outbound.
        XCTAssertNil(ImmersionBrowserBridgeCodec.decodeInbound("{invalid"))
        XCTAssertNil(ImmersionBrowserBridgeCodec.decodeInbound(#"{"type":"unknown"}"#))
        XCTAssertNil(ImmersionBrowserBridgeCodec.decodeInbound(#"{"type":"translateBatch"}"#))
        XCTAssertEqual(
            ImmersionBrowserBridgeCodec.decodeInbound(
                #"{"type":"ready","mode":"deep","discoveredNodes":7,"cspStyleBlocked":true}"#),
            .ready(mode: .shallow, discoveredNodes: 7, cspStyleBlocked: true))
        XCTAssertEqual(
            ImmersionBrowserBridgeCodec.decodeInbound(
                #"{"type":"speechText","requestId":"req1","text":"Hola","segmentCount":1}"#),
            .speechText(requestId: "req1", text: "Hola", segmentCount: 1))
        XCTAssertEqual(
            ImmersionBrowserBridgeCodec.decodeInbound(#"{"type":"revealChanged","revealed":true,"source":"touch"}"#),
            .revealChanged(revealed: true, source: "touch"))
        let palette = BrowserPaletteColors(practiceFill: "#111", practiceInk: "#fff", highlightBorder: "#0f0")
        XCTAssertNotNil(
            ImmersionBrowserBridgeCodec.encodeInit(
                mode: .shallow, sourceLanguage: "en", targetLanguage: "es", palette: palette))
        XCTAssertNotNil(
            ImmersionBrowserBridgeCodec.encodeSetMode(
                mode: .reader, sourceLanguage: "en", targetLanguage: "es", palette: palette))
        XCTAssertNotNil(
            ImmersionBrowserBridgeCodec.encodeTranslations(
                batchId: "b1", mode: .shallow,
                results: [
                    BrowserTranslatedSegment(
                        id: "s1", originalText: "hello", immersedText: "hola",
                        highlights: [BrowserHighlightSpan(start: 0, end: 4)])
                ]))
        XCTAssertNotNil(ImmersionBrowserBridgeCodec.encodeSpeechRequest(requestId: "r1"))
        XCTAssertNotNil(ImmersionBrowserBridgeCodec.encodeExtractReader(requestId: "r2"))
        XCTAssertNotNil(ImmersionBrowserBridgeCodec.encodeDestroy())
    }

    // MARK: - PaymentProfileCore

    func testPaymentProfileCoreAllRailsValidationDeepLinksAndCurrencies() throws {
        for kind in PaymentRailKind.allCases {
            XCTAssertEqual(kind.id, kind.rawValue)
            XCTAssertFalse(kind.displayName.isEmpty)
            XCTAssertEqual(kind.defaultCurrency.count, 3)
            XCTAssertFalse(kind.handlePlaceholder.isEmpty)
            XCTAssertFalse(kind.systemImage.isEmpty)
        }
        for scope in PaymentProfileVisibilityScope.allCases {
            XCTAssertEqual(scope.id, scope.rawValue)
            XCTAssertFalse(scope.title.isEmpty)
            XCTAssertFalse(scope.subtitle.isEmpty)
        }

        // Validate every rail kind and build deep-link / copy-only actions.
        let sampleRails: [PaymentRail] = [
            PaymentRail(kind: .venmo, handle: "@maya-chen", currency: "usd", priority: 1),
            PaymentRail(kind: .cashapp, handle: "$mayachen", currency: "USD", priority: 2),
            PaymentRail(kind: .paypal, handle: "@mayachen", currency: "EUR", priority: 3),
            PaymentRail(kind: .revolut, handle: "@mayac", currency: "EUR", priority: 4),
            PaymentRail(kind: .monzo, handle: "@mayachen", currency: "GBP", priority: 5),
            PaymentRail(kind: .wise, handle: "@mayachen", currency: "USD", priority: 6),
            PaymentRail(kind: .upi, handle: "Maya@OKAxis", currency: "INR", priority: 7),
            PaymentRail(kind: .pixEvp, handle: "123e4567-e89b-12d3-a456-426614174000", currency: "BRL", priority: 8),
            PaymentRail(kind: .zelle, handle: "maya@example.com", currency: "USD", priority: 9),
            PaymentRail(kind: .appleCash, handle: "+1-555-123-4567", currency: "USD", priority: 10),
            PaymentRail(kind: .sepaIban, handle: "DE89 3704 0044 0532 0130 00", currency: "EUR", priority: 11)
        ]
        for rail in sampleRails {
            let valid = try XCTUnwrap(rail.validated())
            XCTAssertTrue(PaymentHandleValidator.isValid(rail.handle, kind: rail.kind))
            let action = try XCTUnwrap(
                PaymentDeepLinkBuilder.buildAction(
                    rail: valid, amountMinor: 1250, currency: valid.currency, memo: "Dinner\u{0007} "))
            XCTAssertEqual(action.isCopyOnly, valid.kind.isCopyOnly)
            if valid.kind.isCopyOnly {
                XCTAssertNil(action.url)
            } else {
                XCTAssertNotNil(action.url)
            }
        }
        // Invalid handles & anti-phishing checks.
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("https://evil.com", kind: .venmo))
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("maya?amount=999", kind: .venmo))
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("maya chen", kind: .paypal))
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("mаya", kind: .venmo))  // Cyrillic 'а'
        XCTAssertFalse(PaymentHandleValidator.verifyIBANChecksum("DE00370400440532013000"))
        XCTAssertFalse(PaymentHandleValidator.verifyIBANChecksum("SHORT"))
        XCTAssertFalse(PaymentHandleValidator.verifyIBANChecksum("DE8937040044053201300!"))

        // PeerPaymentProfile validation, deduplication, clearing tombstone, and fault-tolerant decoding.
        let profile = PeerPaymentProfile(
            revision: 10, defaultCurrency: "usd",
            rails: [sampleRails[1], sampleRails[0], sampleRails[0]]
        )
        let validated = try XCTUnwrap(profile.validated())
        XCTAssertEqual(validated.rails.count, 2)
        XCTAssertEqual(validated.rails[0].kind, .venmo)
        XCTAssertFalse(validated.fingerprint.isEmpty)
        XCTAssertFalse(validated.isEmpty)

        let cleared = PeerPaymentProfile.cleared(revision: 11, defaultCurrency: "eur")
        XCTAssertTrue(cleared.isEmpty)
        XCTAssertNotNil(cleared.validated())

        let encodedWrapped = try JSONEncoder().encode(EncodedPaymentProfile(validated))
        XCTAssertEqual(try JSONDecoder().decode(EncodedPaymentProfile.self, from: encodedWrapped).value, validated)
        // All-invalid rails must NOT decode as an empty clearing tombstone.
        let allInvalidJSON = Data(
            #"{"version":1,"revision":12,"default_currency":"USD","rails":[{"kind":"venmo","handle":"https://bad","currency":"USD","priority":1}]}"#
                .utf8)
        XCTAssertNil(try JSONDecoder().decode(EncodedPaymentProfile.self, from: allInvalidJSON).value)

        // Prioritization favors shared rails & matching currency & non-copy-only.
        let prioritized = PaymentDeepLinkBuilder.prioritizedRails(
            creditorRails: [sampleRails[10], sampleRails[2], sampleRails[0]],
            debtorRails: [sampleRails[2]],
            currency: "EUR"
        )
        XCTAssertEqual(prioritized.first?.kind, .paypal)

        // PaymentRequestPayload round-trip, validation & fallbackText.
        let req = PaymentRequestPayload(
            splitID: UUID().uuidString, groupID: UUID().uuidString, title: "Ramen",
            amountMinor: 2450, currency: "usd", memo: "", creditorID: UUID().uuidString,
            creditorRails: [sampleRails[0]]
        )
        let validReq = try XCTUnwrap(req.validated())
        XCTAssertEqual(validReq.memo, "Ramen")
        XCTAssertTrue(validReq.fallbackText().contains("$24.50"))
        let reqWrapped = try JSONDecoder().decode(
            EncodedPaymentRequest.self, from: JSONEncoder().encode(EncodedPaymentRequest(validReq)))
        XCTAssertEqual(reqWrapped.value, validReq)
        XCTAssertNil(
            PaymentRequestPayload(
                splitID: "bad", title: "X", amountMinor: 100, currency: "USD", memo: "",
                creditorID: UUID().uuidString, creditorRails: []
            ).validated())

        // TabSplitCurrency formatting & parsing across currencies.
        for cur in ["USD", "EUR", "GBP", "JPY", "INR", "BRL", "KRW", "CHF", "SEK"] {
            XCTAssertFalse(TabSplitCurrency.format(minor: 1234, currency: cur).isEmpty)
            XCTAssertFalse(TabSplitCurrency.decimalString(minor: -500, currency: cur).isEmpty)
        }
        XCTAssertEqual(TabSplitCurrency.parseUserAmount("€14,50", currency: "EUR"), 1450)
        XCTAssertEqual(TabSplitCurrency.parseUserAmount("1,234.50", currency: "USD"), 123_450)
        XCTAssertEqual(TabSplitCurrency.parseUserAmount("¥1,200", currency: "JPY"), 1200)
        XCTAssertNil(TabSplitCurrency.parseUserAmount("", currency: "USD"))
        XCTAssertNil(TabSplitCurrency.parseUserAmount("-5", currency: "USD"))
    }

    // MARK: - CallSignalingCore

    func testCallSignalingCoreValidationSdpPolicyAndStateMachine() throws {
        let callID = UUID()
        let nowMs: Int64 = 1_700_000_000_000
        let fp = Array(repeating: "AA", count: 32).joined(separator: ":")
        let sampleSdp = """
            v=0\r
            o=- 1 2 IN IP4 127.0.0.1\r
            s=-\r
            t=0 0\r
            a=fingerprint:sha-256 \(fp)\r
            m=audio 9 UDP/TLS/RTP/SAVPF 111 0\r
            c=IN IP4 0.0.0.0\r
            a=rtpmap:111 opus/48000/2\r
            a=fmtp:111 minptime=10\r
            a=rtpmap:0 PCMU/8000\r
            """

        // All signal types, factories, fallbackText, staleness, and rejections.
        let offer = CallSignalPayload.makeOffer(callID: callID, sdp: sampleSdp, sentAtMs: nowMs)
        XCTAssertFalse(offer.shouldSendSilently)
        XCTAssertEqual(offer.transportUrgency, "call")
        XCTAssertTrue(offer.isOfferFresh(nowMs: nowMs + 10_000))
        XCTAssertTrue(offer.isOfferStale(nowMs: nowMs + 50_000))
        XCTAssertTrue(offer.isOfferStale(nowMs: nowMs - 70_000))
        XCTAssertEqual(offer.callUUID, callID)
        XCTAssertNotNil(offer.validated())

        let answer = CallSignalPayload.makeAnswer(callID: callID, sdp: sampleSdp, sentAtMs: nowMs)
        let ice = CallSignalPayload.makeIce(
            callID: callID,
            candidate: IceCandidatePayload(
                sdpMid: "0", sdpMLineIndex: 0, candidate: "candidate:1 1 udp 1 1.2.3.4 9 typ host"),
            sentAtMs: nowMs)
        let ringing = CallSignalPayload.makeRinging(callID: callID, sentAtMs: nowMs)
        let busy = CallSignalPayload.makeBusy(callID: callID, sentAtMs: nowMs)
        let restart = CallSignalPayload.makeIceRestart(callID: callID, sdp: sampleSdp, sentAtMs: nowMs)
        let modeSwitch = CallSignalPayload.makeInstantClipModeSwitch(callID: callID, sentAtMs: nowMs)
        let clip = CallSignalPayload.makeInstantClip(
            callID: callID, audioData: Data([1, 2, 3, 4]), durationMs: 1200, mime: "AUDIO/MP4", sentAtMs: nowMs)

        for sig in [offer, answer, ice, ringing, busy, restart, modeSwitch, clip] {
            XCTAssertNotNil(sig.validated())
            XCTAssertFalse(sig.fallbackText().isEmpty)
            let round = try JSONDecoder().decode(
                EncodedCallSignal.self, from: JSONEncoder().encode(EncodedCallSignal(sig)))
            XCTAssertEqual(round.value, sig)
        }
        for reason in CallHangupReason.allCases {
            let hangup = CallSignalPayload.makeHangup(callID: callID, reason: reason, sentAtMs: nowMs)
            XCTAssertFalse(hangup.fallbackText().isEmpty)
        }
        XCTAssertNil(try JSONDecoder().decode(EncodedCallSignal.self, from: Data(#"{"bad":1}"#.utf8)).value)

        // Rejection cases: invalid ICE, invalid clip mime, missing SDP.
        XCTAssertNil(IceCandidatePayload(sdpMid: "0\n1", sdpMLineIndex: 0, candidate: "cand").validated())
        XCTAssertNil(IceCandidatePayload(sdpMid: "0", sdpMLineIndex: -1, candidate: "cand").validated())
        XCTAssertNil(
            CallSignalPayload(callID: callID.uuidString, type: .offer, sentAtMs: nowMs, sdp: nil).validated())
        XCTAssertNil(
            CallSignalPayload.makeInstantClip(
                callID: callID, audioData: Data([1]), durationMs: 500, mime: "text/plain", sentAtMs: nowMs
            ).validated())

        // SDP audio policy: normal, weakSignal, dynamic RED creation & existing RED reordering, DTLS prefix.
        let redSdp = SdpAudioPolicy.configureAudioSdp(sampleSdp, packetLossPercent: 8.0, spottyTier1: true)
        XCTAssertTrue(redSdp.contains("useinbandfec=1"))
        XCTAssertTrue(redSdp.contains("usedtx=1"))
        XCTAssertTrue(redSdp.contains("red/48000/2"))
        XCTAssertTrue(redSdp.contains("a=ptime:20"))
        // Re-applying with existing RED and then clean link (Opus-first).
        let redAgain = SdpAudioPolicy.applyDynamicRed(in: redSdp, packetLossPercent: 6.0)
        XCTAssertTrue(redAgain.contains("a=fmtp:63 111/111"))
        let cleanAgain = SdpAudioPolicy.applyAudioPolicy(redAgain, enableRed: false, weakSignal: false)
        XCTAssertTrue(cleanAgain.contains("m=audio 9 UDP/TLS/RTP/SAVPF 111"))
        XCTAssertEqual(SdpAudioPolicy.shortFingerprintPrefix(from: sampleSdp), "AA:AA:AA:AA")
        XCTAssertNil(SdpAudioPolicy.extractDtlsFingerprint(from: "a=fingerprint:sha-256 BAD"))

        // State machine full lifecycle (incoming pre-ring -> answer -> connected -> handoff -> clips -> resume -> end).
        var sm = CallSessionStateMachine()
        XCTAssertFalse(sm.state.isActive)
        XCTAssertTrue(sm.apply(.receiveOffer(callID: callID, preRingWarm: true)))
        XCTAssertFalse(sm.microphoneEnabled)
        XCTAssertFalse(sm.remotePlayoutEnabled)
        XCTAssertTrue(sm.apply(.localAnswer))
        XCTAssertTrue(sm.microphoneEnabled)
        XCTAssertTrue(sm.apply(.mediaConnected))
        XCTAssertTrue(sm.apply(.networkHandoffStarted))
        XCTAssertTrue(sm.apply(.mediaReconnected))
        XCTAssertTrue(sm.apply(.enterInstantClips))
        XCTAssertFalse(sm.microphoneEnabled)
        XCTAssertTrue(sm.apply(.resumeLiveAudio))
        XCTAssertTrue(sm.apply(.end(.completed)))
        XCTAssertTrue(sm.state.isTerminal)
        XCTAssertFalse(sm.apply(.end(.missed)))
        sm.reset()
        XCTAssertEqual(sm.state, .idle)
        XCTAssertTrue(sm.apply(.startOutgoing(callID: callID)))
        XCTAssertTrue(sm.apply(.receiveRinging))
        XCTAssertTrue(sm.apply(.receiveAnswer))
    }

    // MARK: - CollabPlansCodec

    func testCollabPlansCodecTripChecklistAvailabilityDecisionAndDrawerProjector() throws {
        let alice = UUID()
        let bob = UUID()
        let nowMs: Int64 = 1_780_000_000_000
        let utc = TimeZone(secondsFromGMT: 0)!
        let enUS = Locale(identifier: "en_US_POSIX")

        for cat in TripStopCategory.allCases {
            XCTAssertEqual(cat.id, cat.rawValue)
            XCTAssertFalse(cat.displayName.isEmpty)
            XCTAssertFalse(cat.symbolName.isEmpty)
        }
        for rsvp in AvailabilityRSVP.allCases {
            XCTAssertEqual(rsvp.id, rsvp.rawValue)
            XCTAssertFalse(rsvp.displayName.isEmpty)
        }

        // TripPlaceSuggestion detection for Yelp/Airbnb/Eventbrite/Maps.
        let foodHint = try XCTUnwrap(
            TripPlaceSuggestion.detect(
                previewURL: "https://www.yelp.com/biz/ichiran-tokyo", previewTitle: "Ichiran Ramen"))
        XCTAssertEqual(foodHint.suggestedCategory, .food)
        let stayHint = try XCTUnwrap(
            TripPlaceSuggestion.detect(
                previewURL: nil, previewTitle: nil, messageText: "Check https://www.airbnb.com/rooms/123456"))
        XCTAssertEqual(stayHint.suggestedCategory, .stay)
        XCTAssertNil(TripPlaceSuggestion.detect(previewURL: "https://127.0.0.1/place", previewTitle: "Local"))

        // 1. Trip create + upsert + vote + delete + parse + activeTrips + fallback text.
        let stop1 = TripStopInput(
            day: 1, category: .food, title: "Tsukiji Market", time: "8:30",
            url: "https://example.com/tsukiji", notes: "Arrive early")
        let tripCreate = TripCollabCodec.makeCreatePayload(
            title: "Tokyo Week", destination: "Tokyo", startDate: "2026-06-10", endDate: "2026-06-12",
            timeZoneID: "Asia/Tokyo", stops: [stop1], actorID: alice, nowMs: nowMs)
        var tripObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: tripCreate))
        let stop2 = TripStopInput(day: 2, category: .activity, title: "TeamLab", time: "14:00")
        let upsert = TripCollabCodec.makeUpsertStopPatch(
            tripID: tripObj.id, stop: stop2, existingRank: nil, existingItems: tripObj.items,
            actorID: bob, lastHlc: tripObj.hlc, nowMs: nowMs + 1_000)
        tripObj = try XCTUnwrap(VipiCollabReducer.merge(local: tripObj, incoming: upsert))
        let vote = TripCollabCodec.makeToggleVotePatch(
            tripID: tripObj.id, stopID: stop1.id, upvote: true, actorID: bob,
            lastHlc: tripObj.hlc, nowMs: nowMs + 2_000)
        tripObj = try XCTUnwrap(VipiCollabReducer.merge(local: tripObj, incoming: vote))
        let tripVM = try XCTUnwrap(TripCollabCodec.parseState(from: tripObj))
        XCTAssertEqual(tripVM.dayCount, 3)
        XCTAssertEqual(tripVM.stops(forDay: 1).first?.upvoteCount, 1)
        XCTAssertTrue(tripVM.stops(forDay: 1).first?.isUpvoted(by: bob.uuidString) == true)
        XCTAssertNotNil(tripVM.dateLabel(forDay: 1, locale: enUS))
        XCTAssertTrue(tripVM.dateRangeText.contains("2026-06-10"))
        XCTAssertTrue(tripVM.summaryLine.contains("Tokyo"))
        XCTAssertFalse(TripCollabCodec.activeTrips(from: [tripObj], nowMs: nowMs).isEmpty)
        XCTAssertTrue(
            TripCollabCodec.fallbackCreateText(
                title: "Tokyo Week", destination: "Tokyo", startDate: "2026-06-10", endDate: "2026-06-12", stopCount: 2
            ).contains("2 stops"))
        XCTAssertEqual(
            TripCollabCodec.formatISODate(TripCollabCodec.parseISODate("2026-06-10")!, timeZone: utc), "2026-06-10")
        let delStop = TripCollabCodec.makeDeleteStopPatch(
            tripID: tripObj.id, stopID: stop2.id, existingItem: tripObj.items[stop2.id]!,
            actorID: alice, lastHlc: tripObj.hlc, nowMs: nowMs + 3_000)
        tripObj = try XCTUnwrap(VipiCollabReducer.merge(local: tripObj, incoming: delStop))
        XCTAssertEqual(TripCollabCodec.parseState(from: tripObj)?.stops.count, 1)

        // 2. Checklist create + add + toggle done + claim + delete.
        let listCreate = ChecklistCollabCodec.makeCreatePayload(
            title: "Camping Gear", claimable: true, items: ["Tent"], actorID: alice, nowMs: nowMs)
        var listObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: listCreate))
        let addItem = ChecklistCollabCodec.makeAddItemPatch(
            checklistID: listObj.id, text: "Lantern", existingItems: listObj.items,
            actorID: bob, lastHlc: listObj.hlc, nowMs: nowMs + 1_000)
        listObj = try XCTUnwrap(VipiCollabReducer.merge(local: listObj, incoming: addItem))
        let firstItemID = try XCTUnwrap(listObj.items.keys.sorted().first)
        let toggleDone = ChecklistCollabCodec.makeToggleDonePatch(
            checklistID: listObj.id, itemID: firstItemID, existingItem: listObj.items[firstItemID]!,
            done: true, actorID: alice, lastHlc: listObj.hlc, nowMs: nowMs + 2_000)
        listObj = try XCTUnwrap(VipiCollabReducer.merge(local: listObj, incoming: toggleDone))
        let claim = ChecklistCollabCodec.makeToggleClaimPatch(
            checklistID: listObj.id, itemID: firstItemID, claimed: true, actorID: bob,
            lastHlc: listObj.hlc, nowMs: nowMs + 3_000)
        listObj = try XCTUnwrap(VipiCollabReducer.merge(local: listObj, incoming: claim))
        let listVM = try XCTUnwrap(ChecklistCollabCodec.parseState(from: listObj))
        XCTAssertEqual(listVM.totalCount, 2)
        XCTAssertEqual(listVM.doneCount, 1)
        XCTAssertEqual(listVM.claimedCount, 1)
        XCTAssertGreaterThan(listVM.progressFraction, 0)
        XCTAssertTrue(listVM.progressSummary.contains("claimed"))
        XCTAssertTrue(listVM.items.first(where: { $0.id == firstItemID })?.isClaimed(by: bob.uuidString) == true)
        XCTAssertTrue(
            ChecklistCollabCodec.fallbackCreateText(title: "Camping Gear", claimable: true, itemCount: 2)
                .contains("Claim list"))
        let delItem = ChecklistCollabCodec.makeDeleteItemPatch(
            checklistID: listObj.id, itemID: firstItemID, existingItem: listObj.items[firstItemID]!,
            actorID: alice, lastHlc: listObj.hlc, nowMs: nowMs + 4_000)
        listObj = try XCTUnwrap(VipiCollabReducer.merge(local: listObj, incoming: delItem))
        XCTAssertEqual(ChecklistCollabCodec.parseState(from: listObj)?.totalCount, 1)

        // 3. Availability create + RSVP + bestSlot + lockSlot + summaryLine.
        let s1 = AvailabilitySlotInput(startMs: nowMs + 3_600_000, endMs: nowMs + 7_200_000, label: "Morning")
        let s2 = AvailabilitySlotInput(startMs: nowMs + 10_800_000, label: "Evening")
        let availCreate = AvailabilityCollabCodec.makeCreatePayload(
            title: "Coffee Chat", note: "Pick one", slots: [s1, s2], actorID: alice, nowMs: nowMs)
        var availObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: availCreate))
        availObj = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: availObj,
                incoming: AvailabilityCollabCodec.makeRSVPPatch(
                    availabilityID: availObj.id, slotID: s1.id, rsvp: .yes, actorID: alice,
                    lastHlc: availObj.hlc, nowMs: nowMs + 1_000)))
        availObj = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: availObj,
                incoming: AvailabilityCollabCodec.makeRSVPPatch(
                    availabilityID: availObj.id, slotID: s2.id, rsvp: .maybe, actorID: bob,
                    lastHlc: availObj.hlc, nowMs: nowMs + 2_000)))
        let openAvail = try XCTUnwrap(AvailabilityCollabCodec.parseState(from: availObj))
        XCTAssertEqual(openAvail.bestSlotID, s1.id)
        XCTAssertEqual(openAvail.bestSlot?.rsvp(for: alice.uuidString), .yes)
        XCTAssertTrue(openAvail.summaryLine(timeZone: utc, locale: enUS).contains("Best:"))
        availObj = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: availObj,
                incoming: AvailabilityCollabCodec.makeLockSlotPatch(
                    availabilityID: availObj.id, slotID: s1.id, actorID: alice,
                    lastHlc: availObj.hlc, nowMs: nowMs + 3_000)))
        let lockedAvail = try XCTUnwrap(AvailabilityCollabCodec.parseState(from: availObj))
        XCTAssertEqual(lockedAvail.lockedSlot?.id, s1.id)
        XCTAssertTrue(lockedAvail.summaryLine(timeZone: utc, locale: enUS).contains("Locked"))
        XCTAssertTrue(
            AvailabilityCollabCodec.fallbackCreateText(title: "Coffee Chat", slotCount: 2).contains("2 options"))

        // 4. Decision create + activeDecisions + bannerText + archive + Drawer projector & filter.
        let decCreate = DecisionCollabCodec.makeCreatePayload(
            title: "Dinner Spot", summary: "Meet at Ichiran", eventDateMs: nowMs + 86_400_000,
            sourceMsgID: UUID().uuidString, actorID: alice, nowMs: nowMs)
        var decObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: decCreate))
        let activeDecs = DecisionCollabCodec.activeDecisions(from: [decObj], nowMs: nowMs)
        XCTAssertEqual(activeDecs.count, 1)
        XCTAssertTrue(activeDecs[0].bannerText(timeZone: utc, locale: enUS).contains("Ichiran"))
        XCTAssertTrue(
            DecisionCollabCodec.fallbackCreateText(
                summary: "Meet at Ichiran", eventDateMs: nowMs + 86_400_000, timeZone: utc, locale: enUS
            ).contains("Decision:"))

        let projected = CollabPlansDrawerProjector.project(
            objects: [tripObj, listObj, availObj, decObj], nowMs: nowMs, timeZone: utc, locale: enUS)
        XCTAssertEqual(projected.count, 4)
        for item in projected {
            XCTAssertFalse(item.kindLabel.isEmpty)
            XCTAssertFalse(item.symbolName.isEmpty)
        }
        XCTAssertEqual(CollabPlansDrawerProjector.filter(projected, query: "").count, 4)
        XCTAssertEqual(CollabPlansDrawerProjector.filter(projected, query: "Tokyo").count, 1)

        let archivePatch = DecisionCollabCodec.makeArchivePatch(
            decisionID: decObj.id, archived: true, actorID: alice, lastHlc: decObj.hlc, nowMs: nowMs + 5_000)
        decObj = try XCTUnwrap(VipiCollabReducer.merge(local: decObj, incoming: archivePatch))
        XCTAssertTrue(DecisionCollabCodec.activeDecisions(from: [decObj], nowMs: nowMs).isEmpty)
    }
}
