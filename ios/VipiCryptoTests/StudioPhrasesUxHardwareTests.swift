import Foundation
import VipiCore
import XCTest
@testable import Vipi

/// Physical `arm64` iOS (`iPhone SE`) hardware verification for Wave 6 `studio-phrases-v1/`
/// Everyday Conversational Phrases (`65` languages, `259,372` phrases):
/// 1. Live BunnyCDN `https://voices.mambovipi.app/studio-phrases-v1/catalog-v1.json`, dynamic
///    high-bits bucket routing (`num_buckets = 64`), `VBF1` Bloom lookup, CoreAudio `OggOpusDecoder`
///    hardware decode, and `license_id = 7` Open-License exclusion.
/// 2. Chat contiguous `2...6` word practice-run tap (`ImmersionBubble.resolvePracticeWordAudio`),
///    Composer `2...6` word selection (`LiveComposerLensController`), multi-span Studio phrase
///    playback, and offline greedy `6 -> 2` sub-phrase DSP stitching (`HumanSpeechStitcher`).
/// 3. Full 3-way (`Pronunciation*` vs `StudioVoice*` vs `StudioPhrase*`) directory isolation and
///    cascaded `resetForAccountDeletion()` / `clearTransientCache()` lifecycle erasure.
@MainActor
final class StudioPhrasesUxHardwareTests: XCTestCase {

    func testChatPracticePhraseRunAndComposerSelectionUxParity() {
        // 1. Shallow Chat contiguous 3-word phrase run ("cómo estás hoy") vs isolated single words
        let orig = "Hey, how are today friend"
        let spans = [
            ImmersionSpan(
                range: NSRange(location: 5, length: 3),
                original: "how",
                translated: "cómo",
                targetRange: NSRange(location: 5, length: 4)
            ),
            ImmersionSpan(
                range: NSRange(location: 9, length: 3),
                original: "are",
                translated: "estás",
                targetRange: NSRange(location: 10, length: 5)
            ),
            ImmersionSpan(
                range: NSRange(location: 13, length: 5),
                original: "today",
                translated: "hoy",
                targetRange: NSRange(location: 16, length: 3)
            )
        ]
        let result = ImmersionPresentation.complete(
            ImmersionResult(original: orig, translation: "Oye, cómo estás hoy amigo", spans: spans)
        )

        // Tapping any word in the contiguous 3-word phrase resolves the full conversational phrase!
        for span in spans {
            let audio = ImmersionBubble.resolvePracticeWordAudio(
                result: result,
                wordID: span.id,
                targetLanguage: "es"
            )
            XCTAssertNotNil(audio)
            XCTAssertEqual(audio?.spans.count, 1)
            XCTAssertEqual(audio?.spans.first?.text, "cómo estás hoy")
            XCTAssertEqual(audio?.wordID, 5)
            XCTAssertEqual(audio?.phraseWordIDs, Set([5, 9, 13]))
        }

        // Non-adjacent single words ("I want pan and agua") stay isolated!
        let sepOrig = "I want bread and water"
        let sepSpans = [
            ImmersionSpan(
                range: NSRange(location: 7, length: 5),
                original: "bread",
                translated: "pan",
                targetRange: NSRange(location: 7, length: 3)
            ),
            ImmersionSpan(
                range: NSRange(location: 17, length: 5),
                original: "water",
                translated: "agua",
                targetRange: NSRange(location: 15, length: 4)
            )
        ]
        let sepResult = ImmersionPresentation.complete(
            ImmersionResult(original: sepOrig, translation: "Quiero pan y agua", spans: sepSpans)
        )
        let panAudio = ImmersionBubble.resolvePracticeWordAudio(
            result: sepResult, wordID: 7, targetLanguage: "es")
        let aguaAudio = ImmersionBubble.resolvePracticeWordAudio(
            result: sepResult, wordID: 17, targetLanguage: "es")
        XCTAssertEqual(panAudio?.spans.first?.text, "pan")
        XCTAssertNil(panAudio?.phraseWordIDs)
        XCTAssertEqual(aguaAudio?.spans.first?.text, "agua")
        XCTAssertNil(aguaAudio?.phraseWordIDs)

        // 2. Composer 2...6 word phrase selection enables speak button cleanly
        let lens = LiveComposerLensController()
        let draft = "Hey Maya, Have you seen it? Let me know tonight."
        lens.handleTextChange(draft)
        lens.handleSelectionChange(NSRange(location: 0, length: 0), in: draft)
        XCTAssertNil(lens.selectedConversationalPhrase)

        let nsDraft = draft as NSString
        let phraseRange = nsDraft.range(of: "Have you seen it?")
        lens.handleSelectionChange(phraseRange, in: draft)
        XCTAssertEqual(lens.selectedConversationalPhrase?.canonicalKey, "have you seen it")
        XCTAssertEqual(lens.selectedConversationalPhrase?.wordCount, 4)

        // 1-word selection ("Maya") and 7+ word selection reject cleanly
        lens.handleSelectionChange(nsDraft.range(of: "Maya"), in: draft)
        XCTAssertNil(lens.selectedConversationalPhrase)
        lens.handleSelectionChange(NSRange(location: 0, length: nsDraft.length), in: draft)
        XCTAssertNil(lens.selectedConversationalPhrase)
    }

    func testLiveBunnyCdnSubPhraseStitchingMultiSpanAndThreeWayCascadedAccountErasure() async throws {
        XCTAssertFalse(StudioPhraseResolver.isOpenLicenseEligible(.studioVoice))
        XCTAssertTrue(StudioPhraseResolver.isOpenLicenseEligible(.ccBy4_0))

        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-wave6-phrases-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.wave6.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: workDir)
        }

        // 1. Live CDN catalog + dynamic high-bits bucket fetch for "Have you seen it?"
        let phrasesClient = PronunciationCdnClient.studioPhrases(requestTimeout: 60)
        let catalog = try await phrasesClient.fetchCatalog()
        XCTAssertTrue(catalog.isStudioCatalog)
        XCTAssertTrue(catalog.isStudioPhrasesCatalog)
        XCTAssertEqual(catalog.orderedLanguages.count, 65)

        let enEntry = try XCTUnwrap(catalog.entry(for: "en"))
        XCTAssertEqual(enEntry.buckets.numBuckets, 64)
        let samplePhrase = "Have you seen it?"
        let canonicalKey = PronunciationTextNormalizer.normalize(samplePhrase, language: "en")
        let bucketHex = try StudioPhrasesStore.routeBucketHex(
            language: "en",
            canonicalPhraseKey: canonicalKey,
            numBuckets: enEntry.buckets.numBuckets
        )

        // 2. Wire 3 strictly isolated directories: Human v1/ + Studio Words studio-v1/ + Studio Phrases studio-phrases-v1/
        let humanPacks = workDir.appendingPathComponent("PronunciationPacks", isDirectory: true)
        let humanBuckets = workDir.appendingPathComponent("PronunciationBuckets", isDirectory: true)
        let wordPacks = workDir.appendingPathComponent("StudioVoicePacks", isDirectory: true)
        let wordBuckets = workDir.appendingPathComponent("StudioVoiceBuckets", isDirectory: true)
        let phrasePacks = workDir.appendingPathComponent("StudioPhrasePacks", isDirectory: true)
        let phraseBuckets = workDir.appendingPathComponent("StudioPhraseBuckets", isDirectory: true)

        let humanStorage = NativePronunciationStorage(
            corePacksDirectory: humanPacks,
            bucketCacheDirectory: humanBuckets,
            allowStudio: false
        )
        let wordStorage = NativePronunciationStorage(
            corePacksDirectory: wordPacks,
            bucketCacheDirectory: wordBuckets,
            allowStudio: true,
            isStudioPhrases: false
        )
        let phraseStorage = NativePronunciationStorage(
            corePacksDirectory: phrasePacks,
            bucketCacheDirectory: phraseBuckets,
            allowStudio: true,
            isStudioPhrases: true
        )

        let wordWrapper = StudioVoiceStore(
            storage: wordStorage,
            cdnClient: .studio(requestTimeout: 60),
            defaults: defaults
        )
        let phraseWrapper = StudioPhrasesStore(
            storage: phraseStorage,
            cdnClient: phrasesClient,
            defaults: defaults
        )
        let humanStore = NativePronunciationStore(
            storage: humanStorage,
            cdnClient: PronunciationCdnClient(),
            defaults: defaults
        )
        humanStore.companionStudioStore = wordWrapper.store
        humanStore.companionStudioPhrasesStore = phraseWrapper.store

        // Populate live Stage-2 phrase bucket ("Have you seen it?") + live studio-v1 Stage-2 word bucket
        let phraseHit = await humanStore.lookupTerm(rawText: samplePhrase, language: "en", allowNetwork: true)
        XCTAssertNotNil(phraseHit)

        let wordClient = PronunciationCdnClient.studio(requestTimeout: 60)
        let wordCatalog = try await wordClient.fetchCatalog()
        let enWordEntry = try XCTUnwrap(wordCatalog.entry(for: "en"))
        let wordBucketHex = enWordEntry.buckets.numBuckets <= 256 ? "00" : "000"
        let wordBucketPath = try enWordEntry.buckets.resolveBucketPath(bucketHex: wordBucketHex)
        let wordBucketData = try await wordClient.fetchBucket(
            language: "en", bucketHex: wordBucketHex, relativePath: wordBucketPath)
        let wordBucketReader = try VpackReader.parseStudio(wordBucketData)
        let liveWordKey = try XCTUnwrap(extractFirstSingleWordKey(from: wordBucketData, reader: wordBucketReader))
        wordStorage.recordBloomMetadata(
            language: "en",
            sha256: enWordEntry.bloom?.sha256 ?? String(repeating: "a", count: 64),
            bucketCount: enWordEntry.buckets.numBuckets,
            urlTemplate: enWordEntry.buckets.urlTemplate
        )
        _ = try wordStorage.storeVerifiedBucket(wordBucketData, language: "en", bucketHex: wordBucketHex)

        let wordHit = wordWrapper.store.cachedLookupTerm(rawText: liveWordKey, language: "en")
        XCTAssertNotNil(wordHit)

        // Verify bucket files live in strictly separate directories!
        XCTAssertTrue(FileManager.default.fileExists(atPath: phraseBuckets.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: wordBuckets.path))
        XCTAssertNotEqual(phraseBuckets.standardizedFileURL, wordBuckets.standardizedFileURL)
        XCTAssertNotEqual(phraseBuckets.standardizedFileURL, humanBuckets.standardizedFileURL)

        // 3. Multi-span capability & stitching: [(liveWordKey, "en"), ("Have you seen it?", "en")]
        let multiSpans: [(text: String, language: String)] = [
            (text: liveWordKey, language: "en"),
            (text: samplePhrase, language: "en")
        ]
        let multiCaps = humanStore.cachedCapabilities(for: multiSpans, hasNeuralTts: true)
        XCTAssertEqual(multiCaps.totalWordCount, 5)
        XCTAssertEqual(multiCaps.matchedStudioWordCount, 5)

        // 4. Offline greedy 6 -> 2 sub-phrase DSP stitching inside a 5-word single span ("<liveWordKey>, Have you seen it?")
        let sentenceText = "\(liveWordKey), Have you seen it?"
        let sentenceCaps = humanStore.cachedCapabilities(
            for: [(text: sentenceText, language: "en")], hasNeuralTts: true)
        XCTAssertEqual(sentenceCaps.totalWordCount, 5)
        XCTAssertEqual(sentenceCaps.matchedStudioWordCount, 5)

        let decisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: sentenceCaps)
        let studioDecision = try XCTUnwrap(decisions.first { $0.mode == .studioVoiceNormal })
        let stitched = try await HumanSpeechStitcher.renderSpan(
            text: sentenceText,
            language: "en",
            decision: studioDecision,
            store: humanStore,
            allowNetwork: false,
            ttsWordBridge: { _, _ in nil }
        )
        let rendered = try XCTUnwrap(stitched)
        XCTAssertEqual(rendered.studioWordCount, 5)
        XCTAssertEqual(rendered.humanWordCount, 0)
        XCTAssertEqual(rendered.rendered.marks.count, 5)
        XCTAssertTrue(rendered.rendered.marks.allSatisfy { $0.source == "studio_vpack" })
        let samples = try XCTUnwrap(rendered.rendered.pcm?.samples)
        let rms = sqrt(samples.reduce(0.0) { $0 + Double($1 * $1) } / Double(max(1, samples.count)))
        XCTAssertGreaterThan(rms, 0.005, "CoreAudio stitched arm64 PCM must be audible")

        // Open Licenses strictly exclude license_id = 7 (.studioVoice)
        let credits = await humanStore.loadAttributionEntries()
        XCTAssertFalse(credits.contains { $0.license == .studioVoice })

        // 5. Cascaded resetForAccountDeletion() wipes BOTH companion studio-v1 buckets AND studio-phrases-v1 packs+buckets!
        humanStore.resetForAccountDeletion()
        XCTAssertNil(phraseWrapper.store.cachedLookupTerm(rawText: samplePhrase, language: "en"))
        XCTAssertNil(wordWrapper.store.cachedLookupTerm(rawText: liveWordKey, language: "en"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: phrasePacks.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: phraseBuckets.path))
        print(
            "VIPI_WAVE6_PHRASES_HW platform=ios langs=65 word=\(liveWordKey) bucket=\(bucketHex) rms=\(rms) erasure=verified"
        )
    }

    private func extractFirstSingleWordKey(from data: Data, reader: VpackReader) -> String? {
        let termBase = Int(reader.header.termOffset)
        let strBase = Int(reader.header.stringOffset)
        let count = min(Int(reader.header.termCount), 80)
        for i in 0..<count {
            let off = termBase + i * VpackReader.termRecordBytes
            let keyOff = Int(
                UInt32(data[off + 8])
                    | (UInt32(data[off + 9]) << 8)
                    | (UInt32(data[off + 10]) << 16)
                    | (UInt32(data[off + 11]) << 24))
            let keyLen = Int(UInt16(data[off + 12]) | (UInt16(data[off + 13]) << 8))
            let slice = data.subdata(in: (strBase + keyOff)..<(strBase + keyOff + keyLen))
            if let key = String(data: slice, encoding: .utf8),
                !key.contains(" "),
                PronunciationTokenizer.tokenize(key, language: "en").count == 1
            {
                return key
            }
        }
        return nil
    }
}
