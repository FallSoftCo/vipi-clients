import Foundation
import VipiCore
import XCTest

final class Wave5A3CoreTests: XCTestCase {
    func testSpeechCadencePolicyTogglesWithin5sAndResetsOnExpiryOrNewMessage() {
        var policy = SpeechCadencePolicy()
        XCTAssertEqual(SpeechCadencePolicy.normalRate, 1.0, accuracy: 0.0001)
        XCTAssertEqual(SpeechCadencePolicy.slowRate, 0.78, accuracy: 0.0001)
        XCTAssertEqual(SpeechCadencePolicy.repeatWindowSeconds, 5.0, accuracy: 0.0001)

        // First tap on msg-1 -> 1.0
        XCTAssertEqual(policy.nextRate(for: "msg-1", at: 100.0), 1.0, accuracy: 0.0001)
        // Repeat tap within 5s -> 0.78
        XCTAssertEqual(policy.nextRate(for: "msg-1", at: 102.5), 0.78, accuracy: 0.0001)
        // Third tap within 5s -> 1.0
        XCTAssertEqual(policy.nextRate(for: "msg-1", at: 104.0), 1.0, accuracy: 0.0001)
        // Fourth tap exactly at 5.0s boundary -> 0.78
        XCTAssertEqual(policy.nextRate(for: "msg-1", at: 109.0), 0.78, accuracy: 0.0001)

        // Switching to a different message resets cleanly to 1.0
        XCTAssertEqual(policy.nextRate(for: "msg-2", at: 110.0), 1.0, accuracy: 0.0001)
        // Switching back to msg-1 resets cleanly to 1.0
        XCTAssertEqual(policy.nextRate(for: "msg-1", at: 111.0), 1.0, accuracy: 0.0001)

        // After > 5.0s elapsed -> resets to 1.0
        XCTAssertEqual(policy.nextRate(for: "msg-1", at: 116.5), 1.0, accuracy: 0.0001)

        // Completion window refresh keeps rate at 1.0 and extends the 5s window
        policy.refreshWindow(for: "msg-1", at: 120.0)
        XCTAssertEqual(policy.nextRate(for: "msg-1", at: 124.0), 0.78, accuracy: 0.0001)

        // System utterance scaling clamps within platform bounds
        XCTAssertEqual(
            SpeechCadencePolicy.utteranceRate(for: 0.78, defaultRate: 0.5, minRate: 0.0, maxRate: 1.0),
            0.39,
            accuracy: 0.001
        )
        XCTAssertEqual(
            SpeechCadencePolicy.utteranceRate(for: 0.1, defaultRate: 0.5, minRate: 0.15, maxRate: 1.0),
            0.15,
            accuracy: 0.001
        )
    }

    func testAmbientChromeLocalePlaceholdersAndRelativeDates() {
        let expected: [(String, String)] = [
            ("es", "Mensaje"),
            ("ja", "メッセージ"),
            ("de", "Nachricht"),
            ("ko", "메시지"),
            ("zh", "消息"),
            ("ar", "رسالة"),
            ("sw", "Ujumbe"),
            ("ru", "Сообщение"),
            ("pt", "Mensagem"),
            ("it", "Messaggio"),
            ("es-MX", "Mensaje"),
            ("pt_BR", "Mensagem"),
            ("en", "Message"),
            ("xx-unknown", "Message")
        ]
        for (language, placeholder) in expected {
            XCTAssertEqual(AmbientChromeLocale.composerPlaceholder(for: language), placeholder, language)
        }

        let calendar = Calendar(identifier: .gregorian)
        let now = Date()
        let yesterday = calendar.date(byAdding: .day, value: -1, to: now)!
        let fallback = Locale(identifier: "en_US")

        let esToday = TimelineDayGrouping.dayLabel(
            for: now, targetLanguage: "es", showingMeaning: false, fallbackLocale: fallback, calendar: calendar
        )
        let esYesterday = TimelineDayGrouping.dayLabel(
            for: yesterday, targetLanguage: "es", showingMeaning: false, fallbackLocale: fallback, calendar: calendar
        )
        XCTAssertEqual(esToday.lowercased(), "hoy")
        XCTAssertEqual(esYesterday.lowercased(), "ayer")

        let jaToday = TimelineDayGrouping.dayLabel(
            for: now, targetLanguage: "ja", showingMeaning: false, fallbackLocale: fallback, calendar: calendar
        )
        let jaYesterday = TimelineDayGrouping.dayLabel(
            for: yesterday, targetLanguage: "ja", showingMeaning: false, fallbackLocale: fallback, calendar: calendar
        )
        XCTAssertEqual(jaToday, "今日")
        XCTAssertEqual(jaYesterday, "昨日")

        let deToday = TimelineDayGrouping.dayLabel(
            for: now, targetLanguage: "de", showingMeaning: false, fallbackLocale: fallback, calendar: calendar
        )
        let deYesterday = TimelineDayGrouping.dayLabel(
            for: yesterday, targetLanguage: "de", showingMeaning: false, fallbackLocale: fallback, calendar: calendar
        )
        XCTAssertEqual(deToday.lowercased(), "heute")
        XCTAssertEqual(deYesterday.lowercased(), "gestern")

        // When showingMeaning == true, reverts cleanly to OS/fallback locale.
        XCTAssertEqual(
            TimelineDayGrouping.dayLabel(
                for: now, targetLanguage: "es", showingMeaning: true, fallbackLocale: fallback, calendar: calendar
            ),
            "Today"
        )
        XCTAssertEqual(
            TimelineDayGrouping.dayLabel(
                for: yesterday, targetLanguage: "ja", showingMeaning: true, fallbackLocale: fallback, calendar: calendar
            ),
            "Yesterday"
        )
    }

    func testSpacedExposureScorerCurveAndFamiliarityGraduation() {
        XCTAssertEqual(SpacedExposureScorer.familiarityThreshold, 5)

        let day0 = SpacedExposureScorer.spacedBoost(daysSinceEncounter: 0.0)
        let day1 = SpacedExposureScorer.spacedBoost(daysSinceEncounter: 1.0)
        let day2 = SpacedExposureScorer.spacedBoost(daysSinceEncounter: 2.0)
        let day3 = SpacedExposureScorer.spacedBoost(daysSinceEncounter: 3.0)
        let day5 = SpacedExposureScorer.spacedBoost(daysSinceEncounter: 5.0)
        let day7 = SpacedExposureScorer.spacedBoost(daysSinceEncounter: 7.0)
        let day14 = SpacedExposureScorer.spacedBoost(daysSinceEncounter: 14.0)

        XCTAssertGreaterThan(day1, day0)
        XCTAssertGreaterThan(day1, day2)
        XCTAssertGreaterThan(day3, day2)
        XCTAssertGreaterThan(day3, day5)
        XCTAssertGreaterThan(day7, day5)
        XCTAssertGreaterThan(day7, day14)
        XCTAssertLessThan(day14, 0.01)

        // Familiarity graduation at count >= 5
        XCTAssertFalse(SpacedExposureScorer.isFamiliar(count: 4))
        XCTAssertFalse(SpacedExposureScorer.shouldSoftenHighlight(count: 4))
        XCTAssertFalse(SpacedExposureScorer.shouldGraduateReading(count: 4))
        XCTAssertTrue(SpacedExposureScorer.isFamiliar(count: 5))
        XCTAssertTrue(SpacedExposureScorer.shouldSoftenHighlight(count: 5))
        XCTAssertTrue(SpacedExposureScorer.shouldGraduateReading(count: 6))

        let t0: TimeInterval = 1_765_000_000
        let unfamiliarBoost = SpacedExposureScorer.spacedBoost(lastSeenAt: t0, now: t0 + 86_400, count: 1)
        let familiarBoost = SpacedExposureScorer.spacedBoost(lastSeenAt: t0, now: t0 + 86_400, count: 5)
        XCTAssertGreaterThan(unfamiliarBoost, familiarBoost)

        let tokens = ["morning", "coffee", "friend"]
        let indices = SpacedExposureScorer.prioritizedIndices(
            for: tokens,
            key: { $0 },
            isPreferred: { _ in true },
            spacedBoosts: ["coffee": unfamiliarBoost]
        )
        XCTAssertEqual(indices.map { tokens[$0] }, ["coffee", "morning", "friend"])
    }

    func testBilingualSearchMatcherHandlesOriginalTranslatedReadingAndDiacritics() {
        XCTAssertEqual(
            BilingualSearchMatcher.matchedField(
                query: "cafe",
                original: "Let's meet for coffee",
                translated: "Nos vemos para tomar café",
                reading: nil
            ),
            .translated
        )
        XCTAssertTrue(
            BilingualSearchMatcher.matches(
                query: "CAFÉ",
                original: "Let's meet for coffee",
                translated: "Nos vemos para tomar cafe",
                reading: nil
            )
        )
        XCTAssertEqual(
            BilingualSearchMatcher.matchedField(
                query: "coffee",
                original: "Let's meet for coffee",
                translated: "Nos vemos para tomar café",
                reading: nil
            ),
            .original
        )
        XCTAssertEqual(
            BilingualSearchMatcher.matchedField(
                query: "kafei",
                original: "Let's drink coffee",
                translated: "我们喝咖啡吧",
                reading: "wǒmen hē kāfēi ba"
            ),
            .reading
        )
        XCTAssertFalse(
            BilingualSearchMatcher.matches(
                query: "biblioteca",
                original: "Let's meet for coffee",
                translated: "Nos vemos para tomar café",
                reading: nil
            )
        )
        XCTAssertTrue(
            BilingualSearchMatcher.matchesAcrossFields(
                query: "maya cafe",
                fields: ["Maya", "Coffee tomorrow?", "Mañana café?"]
            )
        )
    }
}
