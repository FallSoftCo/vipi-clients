import Foundation
import XCTest

@testable import VipiCore

/// Verifies `GrammarSentenceExplainer` against the shared canonical golden vectors
/// in `qa/protocol/grammar-sentence-explainer-vectors-v1.json` plus offline SQLite edge cases.
final class GrammarSentenceExplainerTests: XCTestCase {
    private func loadVectors() throws -> [[String: Any]] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/grammar-sentence-explainer-vectors-v1.json")
        let data = try Data(contentsOf: url)
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        return try XCTUnwrap(root["cases"] as? [[String: Any]])
    }

    private func makeMessage(from obj: [String: Any]) throws -> UniversalMessage {
        let lang = try XCTUnwrap(obj["lang"] as? String)
        let input = try XCTUnwrap(obj["input"] as? String)
        let registerStatus = (obj["registerStatus"] as? String) ?? "standard"
        let rawTokens = try XCTUnwrap(obj["tokens"] as? [[String: Any]])
        var offset = 0
        let tokens: [UniversalToken] = rawTokens.map { item in
            let raw = (item["raw"] as? String) ?? ""
            let lemma = (item["lemma"] as? String) ?? raw
            let pos = (item["pos"] as? String) ?? ""
            let gloss = (item["gloss"] as? String) ?? ""
            let features = (item["features"] as? [String: String]) ?? [:]
            let start = offset
            let end = start + (raw as NSString).length
            offset = end + 1
            let entry = UniversalEntry(
                surface: raw,
                reading: "",
                shortGloss: gloss,
                senses: gloss.isEmpty ? [] : [gloss],
                lemma: lemma,
                pos: pos,
                subpos: "",
                morphemes: [],
                features: features,
                paradigm: [:],
                chars: [],
                extraNote: "",
                cards: [],
                conceptIds: []
            )
            return UniversalToken(
                kind: "word",
                raw: raw,
                startUtf16: start,
                endUtf16: end,
                resolved: true,
                chatNotes: [],
                primary: entry
            )
        }
        let rawPhrases = (obj["phrases"] as? [[String: Any]]) ?? []
        let phrases = rawPhrases.map { p in
            UniversalPhrase(
                phraseId: (p["id"] as? String) ?? "",
                displayForm: (p["displayForm"] as? String) ?? "",
                meaning: (p["meaning"] as? String) ?? "",
                explanation: (p["explanation"] as? String) ?? ""
            )
        }
        let rawConstrs = (obj["constructions"] as? [[String: Any]]) ?? []
        let constructions = rawConstrs.map { c in
            ClauseBracket(
                type: (c["type"] as? String) ?? "clause",
                shortLabel: (c["shortLabel"] as? String) ?? "",
                label: (c["label"] as? String) ?? "",
                surface: (c["surface"] as? String) ?? "",
                explanation: (c["explanation"] as? String) ?? ""
            )
        }
        return UniversalMessage(
            lang: lang,
            isRtl: GrammarLanguage.resolve(lang)?.isRTL ?? false,
            input: input,
            registerStatus: registerStatus,
            registerFlags: [],
            phrases: phrases,
            constructions: constructions,
            conceptOccurrences: [:],
            tokens: tokens
        )
    }

    func testSharedGoldenVectors() throws {
        let cases = try loadVectors()
        XCTAssertFalse(cases.isEmpty)
        for obj in cases {
            let name = try XCTUnwrap(obj["name"] as? String)
            let message = try makeMessage(from: obj)
            let explanation = GrammarSentenceExplainer.explain(message)

            XCTAssertFalse(explanation.summary.isEmpty, "\(name): summary must not be empty")
            XCTAssertFalse(explanation.paragraph.isEmpty, "\(name): paragraph must not be empty")

            let summaryReq = (obj["summaryMustContainAll"] as? [String]) ?? []
            for needle in summaryReq {
                XCTAssertTrue(
                    explanation.summary.localizedCaseInsensitiveContains(needle),
                    "\(name): summary '\(explanation.summary)' missing '\(needle)'"
                )
            }
            let paragraphReq = (obj["paragraphMustContainAll"] as? [String]) ?? []
            for needle in paragraphReq {
                XCTAssertTrue(
                    explanation.paragraph.localizedCaseInsensitiveContains(needle),
                    "\(name): paragraph '\(explanation.paragraph)' missing '\(needle)'"
                )
            }
            let forbidden = (obj["mustNotContain"] as? [String]) ?? []
            for bad in forbidden {
                XCTAssertFalse(
                    explanation.summary.localizedCaseInsensitiveContains(bad),
                    "\(name): summary contains forbidden '\(bad)': \(explanation.summary)"
                )
                XCTAssertFalse(
                    explanation.paragraph.localizedCaseInsensitiveContains(bad),
                    "\(name): paragraph contains forbidden '\(bad)': \(explanation.paragraph)"
                )
            }
        }
    }

    func testSpanishStationSentenceWithoutMoodSubStillExplainsSubjunctive() {
        let specs: [(String, String, String, String, [String: String])] = [
            ("Ya", "ya", "adv", "already / now", [:]),
            ("te", "te", "pron", "you (object)", [:]),
            ("llamo", "llamar", "verb", "call", ["tense": "pres", "per": "1", "num": "sg"]),
            ("en", "en", "prep", "in / on / at", [:]),
            ("cinco", "cinco", "num", "five", [:]),
            ("minutos", "minuto", "noun", "minute", ["gen": "m", "num": "pl"]),
            ("cuando", "cuando", "conj_sub", "when", [:]),
            ("llegue", "llegar", "verb", "arrive", [:]),
            ("a", "a", "prep", "to / at", [:]),
            ("la", "el", "det", "the (f.)", ["gen": "f", "num": "sg"]),
            ("estación", "estación", "noun", "station", ["gen": "f", "num": "sg"])
        ]
        var cursor = 0
        let tokens = specs.map { raw, lemma, pos, gloss, feats -> UniversalToken in
            let end = cursor + raw.count
            defer { cursor = end + 1 }
            return UniversalToken(
                kind: "word",
                raw: raw,
                startUtf16: cursor,
                endUtf16: end,
                resolved: true,
                primary: UniversalEntry(
                    surface: raw, reading: "", shortGloss: gloss, senses: [gloss],
                    lemma: lemma, pos: pos, subpos: "", morphemes: [],
                    features: feats, paradigm: [:], chars: [], extraNote: "",
                    cards: [], conceptIds: []
                )
            )
        }
        let message = UniversalMessage(
            lang: "es",
            isRtl: false,
            input: "Ya te llamo en cinco minutos cuando llegue a la estación",
            registerStatus: "standard",
            registerFlags: [],
            phrases: [],
            constructions: [],
            conceptOccurrences: [:],
            tokens: tokens
        )
        let explanation = GrammarSentenceExplainer.explain(message)

        XCTAssertTrue(explanation.summary.contains("te llamo"), explanation.summary)
        XCTAssertTrue(explanation.summary.contains("cuando llegue"), explanation.summary)
        XCTAssertTrue(explanation.summary.localizedCaseInsensitiveContains("subjunctive"), explanation.summary)
        XCTAssertTrue(explanation.paragraph.contains("te llamo"), explanation.paragraph)
        XCTAssertTrue(explanation.paragraph.localizedCaseInsensitiveContains("object pronoun"), explanation.paragraph)
        XCTAssertTrue(explanation.paragraph.contains("cuando llegue"), explanation.paragraph)
        XCTAssertTrue(explanation.paragraph.localizedCaseInsensitiveContains("subjunctive"), explanation.paragraph)
        XCTAssertTrue(explanation.paragraph.contains("a la estación"), explanation.paragraph)
        XCTAssertTrue(explanation.paragraph.localizedCaseInsensitiveContains("feminine"), explanation.paragraph)
        XCTAssertFalse(explanation.paragraph.contains("POS:"))
    }

    func testSpanishPreteriteAfterCuandoIsNotMislabeledAsSubjunctive() {
        let tokens = [
            UniversalToken(
                kind: "word", raw: "cuando", startUtf16: 0, endUtf16: 6, resolved: true,
                primary: UniversalEntry(
                    surface: "cuando", reading: "", shortGloss: "when", senses: [],
                    lemma: "cuando", pos: "conj_sub", subpos: "", morphemes: [],
                    features: [:], paradigm: [:], chars: [], extraNote: "", cards: [], conceptIds: []
                )
            ),
            UniversalToken(
                kind: "word", raw: "llegué", startUtf16: 7, endUtf16: 13, resolved: true,
                primary: UniversalEntry(
                    surface: "llegué", reading: "", shortGloss: "arrived", senses: [],
                    lemma: "llegar", pos: "verb", subpos: "", morphemes: [],
                    features: ["mood": "ind", "tense": "pret"], paradigm: [:], chars: [],
                    extraNote: "", cards: [], conceptIds: []
                )
            )
        ]
        let message = UniversalMessage(
            lang: "es", isRtl: false, input: "cuando llegué",
            registerStatus: "standard", registerFlags: [], phrases: [], constructions: [],
            conceptOccurrences: [:], tokens: tokens
        )
        let explanation = GrammarSentenceExplainer.explain(message)
        XCTAssertFalse(
            explanation.paragraph.localizedCaseInsensitiveContains("subjunctive"),
            "Indicative preterite must not be labeled subjunctive: \(explanation.paragraph)"
        )
    }

    func testConceptMarkupStrippingAndShortGreetingFallback() {
        let phrase = UniversalPhrase(
            phraseId: "es_subj",
            displayForm: "cuando llegue",
            meaning: "when I arrive",
            explanation: "Triggers the [[es:mood:SBJV|present subjunctive]] for future time."
        )
        let hola = UniversalToken(
            kind: "word", raw: "Hola", startUtf16: 0, endUtf16: 4, resolved: true,
            primary: UniversalEntry(
                surface: "Hola", reading: "", shortGloss: "hello", senses: ["hello"],
                lemma: "hola", pos: "intj", subpos: "", morphemes: [],
                features: [:], paradigm: [:], chars: [], extraNote: "", cards: [],
                conceptIds: ["core:greeting"]
            )
        )
        let withMarkup = UniversalMessage(
            lang: "es", isRtl: false, input: "cuando llegue",
            registerStatus: "standard", registerFlags: [], phrases: [phrase], constructions: [],
            conceptOccurrences: [:], tokens: [hola]
        )
        let markupResult = GrammarSentenceExplainer.explain(withMarkup)
        XCTAssertTrue(markupResult.summary.contains("present subjunctive"))
        XCTAssertFalse(markupResult.summary.contains("[["))
        XCTAssertFalse(markupResult.paragraph.contains("]]"))

        let greeting = UniversalMessage(
            lang: "es", isRtl: false, input: "¡Hola!",
            registerStatus: "standard", registerFlags: [], phrases: [], constructions: [],
            conceptOccurrences: [:], tokens: [hola]
        )
        let greetingResult = GrammarSentenceExplainer.explain(greeting)
        XCTAssertTrue(greetingResult.summary.contains("Hola"))
        XCTAssertTrue(greetingResult.paragraph.contains("hello"))
        XCTAssertFalse(greetingResult.summary.contains("POS:"))
    }

    func testPrintsSampleExplanationForManualInspection() {
        let message = UniversalMessage(
            lang: "es",
            isRtl: false,
            input: "Ya te llamo en cinco minutos cuando llegue a la estación",
            registerStatus: "casual",
            registerFlags: [],
            phrases: [],
            constructions: [],
            conceptOccurrences: [:],
            tokens: [
                ("Ya", "ya", "adv", "already / now", [:]),
                ("te", "tú", "pron", "you (object)", ["Case": "Acc", "Person": "2"]),
                ("llamo", "llamar", "verb", "call", ["Mood": "Ind", "Tense": "Pres", "Person": "1", "Number": "Sing"]),
                ("en", "en", "prep", "in / on / at", [:]),
                ("cinco", "cinco", "num", "five", [:]),
                ("minutos", "minuto", "noun", "minute", ["Gender": "Masc", "Number": "Plur"]),
                ("cuando", "cuando", "conj", "when", [:]),
                ("llegue", "llegar", "verb", "arrive", [:]),
                ("a", "a", "prep", "to / at", [:]),
                ("la", "el", "det", "the (f.)", ["Gender": "Fem", "Number": "Sing"]),
                ("estación", "estación", "noun", "station", ["Gender": "Fem", "Number": "Sing"])
            ].enumerated().map { idx, tuple in
                let (raw, lemma, pos, gloss, feats) = tuple
                return UniversalToken(
                    kind: "word", raw: raw, startUtf16: idx, endUtf16: idx + raw.count, resolved: true,
                    primary: UniversalEntry(
                        surface: raw, reading: "", shortGloss: gloss, senses: [gloss],
                        lemma: lemma, pos: pos, subpos: "", morphemes: [], features: feats,
                        paradigm: [:], chars: [], extraNote: "", cards: [], conceptIds: []
                    )
                )
            }
        )
        let exp = GrammarSentenceExplainer.explain(message)
        XCTAssertFalse(exp.summary.isEmpty)
        XCTAssertFalse(exp.paragraph.isEmpty)
        print("EXPLAINER_SAMPLE_SUMMARY: \(exp.summary)")
        print("EXPLAINER_SAMPLE_PARAGRAPH: \(exp.paragraph)")
    }
}
