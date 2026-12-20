import CoreML
import Foundation
import os
import VipiCore

/// Local offline IndicXlit v1.0 INT8 CoreML transliteration engine + MIT native frequency lexicon
/// rescorer for Tier 1 Indic `-Latn` languages (`hi`, `ur`, `bn`, `mr`, `gu`, `ta`, `te`, `kn`).
///
/// Runs 100% on-device using Apple's built-in CoreML runtime (zero cloud calls, zero external
/// runtime binary overhead) with lazy model loading, bounded LRU word caching, contextual Hindi
/// `main`/`mein` disambiguation, and strict Pedagogical Abstention on OOV tokens.
final class IndicXlitNormalizer: @unchecked Sendable {
    private struct Vocab: Decodable {
        let pad_idx: Int
        let eos_idx: Int
        let unk_idx: Int
        let src_syms: [String]
        let tgt_syms: [String]
        let lang_token_ids: [String: Int]
    }

    private struct Rules: Decodable {
        let polysemy_requires_context: [String: [String]]
        let hi_pronoun_main_followers: [String]
        let preferred_function_forms: [String: [String: String]]
        let attested_codemix_tokens: [String]
    }

    private struct LoadedRules {
        let polysemy: [String: Set<String>]
        let hiMainFollowers: Set<String>
        let preferredForms: [String: [String: String]]
        let attestedLoanwords: Set<String>
    }

    private final class WeakNormalizerRef: @unchecked Sendable {
        weak var value: IndicXlitNormalizer?
        init(_ value: IndicXlitNormalizer) { self.value = value }
    }
    private static let activeInstances = OSAllocatedUnfairLock<[ObjectIdentifier: WeakNormalizerRef]>(
        initialState: [:])
    static let maxWordCacheEntries = 512

    private static func registerActive(_ instance: IndicXlitNormalizer) {
        activeInstances.withLock { instances in
            if instances.count > 16 {
                instances = instances.filter { $0.value.value != nil }
            }
            instances[ObjectIdentifier(instance)] = WeakNormalizerRef(instance)
        }
    }

    static func evictActiveMemoryCaches() {
        let live: [IndicXlitNormalizer] = activeInstances.withLock { instances in
            var retained: [ObjectIdentifier: WeakNormalizerRef] = [:]
            var result: [IndicXlitNormalizer] = []
            for (id, ref) in instances {
                guard let instance = ref.value else { continue }
                retained[id] = ref
                result.append(instance)
            }
            instances = retained
            return result
        }
        for instance in live {
            instance.handleMemoryWarning()
        }
    }

    private let bundle: Bundle
    private let lock = NSLock()
    private var encoder: MLModel?
    private var decoder: MLModel?
    private var vocab: Vocab?
    private var srcTokenToId: [String: Int]?
    private var rules: LoadedRules?
    private var lexicon: [String: [String: Double]]?
    private var wordCache: [String: [(String, Double)]] = [:]
    private var cacheOrder: [String] = []

    init(bundle: Bundle = .main) {
        self.bundle = bundle
        Self.registerActive(self)
    }

    var wordCacheCount: Int {
        lock.withLock { wordCache.count }
    }

    private func touchWordCache(_ key: String) {
        cacheOrder.removeAll { $0 == key }
        cacheOrder.append(key)
    }

    private func storeWordCache(_ key: String, ranked: [(String, Double)]) {
        if wordCache.count >= Self.maxWordCacheEntries, let oldest = cacheOrder.first {
            cacheOrder.removeFirst()
            wordCache.removeValue(forKey: oldest)
        }
        wordCache[key] = ranked
        cacheOrder.append(key)
    }

    #if DEBUG
    func seedWordCacheForTesting(key: String, ranked: [(String, Double)]) {
        lock.withLock { storeWordCache(key, ranked: ranked) }
    }
    #endif

    func handleMemoryWarning() {
        lock.withLock {
            wordCache.removeAll()
            cacheOrder.removeAll()
            encoder = nil
            decoder = nil
            lexicon = nil
        }
    }

    func attestedLoanwords() -> Set<String> {
        loadRules()?.attestedLoanwords ?? []
    }

    func isPolysemous(language: String, nativeForm: String) -> Bool {
        let code = RomanizedScriptShield.canonicalBase(language)
        let norm = IncrementalWords.normalized(nativeForm, language: code)
        return loadRules()?.polysemy[code]?.contains(norm) == true
    }

    private static let wordRegex = try! NSRegularExpression(pattern: #"[A-Za-z0-9']+"#)

    func normalizeSentence(_ text: String, language: String) -> NormalizationResult? {
        let lang = RomanizedScriptShield.canonicalBase(language)
        guard RomanizedScriptShield.tier1IndicLanguages.contains(lang) else { return nil }
        guard let loadedRules = loadRules(), let langLex = loadLexicon()?[lang] else { return nil }

        let ns = text as NSString
        let matches = Self.wordRegex.matches(in: text, range: NSRange(location: 0, length: ns.length))
        guard !matches.isEmpty else { return nil }
        let alphaMatches = matches.filter { match in
            let s = ns.substring(with: match.range)
            return s.contains(where: { ($0 >= "A" && $0 <= "Z") || ($0 >= "a" && $0 <= "z") })
        }
        guard !alphaMatches.isEmpty else { return nil }

        var out = ""
        var tokens: [NormalizedToken] = []
        var cursor = 0
        var alphaIdx = 0
        var loanwordCount = 0

        for match in matches {
            let range = match.range
            if range.location > cursor {
                out += ns.substring(with: NSRange(location: cursor, length: range.location - cursor))
            }
            let raw = ns.substring(with: range)
            let lower = raw.lowercased()
            let hasAlpha = lower.contains(where: { $0 >= "a" && $0 <= "z" })
            if !hasAlpha {
                out += raw
                cursor = NSMaxRange(range)
                continue
            }
            let nextAlpha: String? =
                (alphaIdx + 1 < alphaMatches.count)
                ? ns.substring(with: alphaMatches[alphaIdx + 1].range).lowercased()
                : nil
            let resolved = resolveToken(
                lower: lower, position: alphaIdx, nextWord: nextAlpha,
                lang: lang, rules: loadedRules, langLex: langLex)
            alphaIdx += 1
            if let (nativeForm, margin) = resolved {
                out += nativeForm
                tokens.append(
                    NormalizedToken(
                        startUTF16: range.location, endUTF16: NSMaxRange(range),
                        raw: raw, nativeForm: nativeForm, confidenceMargin: margin))
            } else if loadedRules.attestedLoanwords.contains(lower) {
                loanwordCount += 1
                out += raw
                tokens.append(
                    NormalizedToken(
                        startUTF16: range.location, endUTF16: NSMaxRange(range),
                        raw: raw, nativeForm: raw, confidenceMargin: 1.0, isCodeMixLoanword: true))
            } else {
                // Pedagogical Abstention: unattested word aborts normalization cleanly.
                return nil
            }
            cursor = NSMaxRange(range)
        }
        if cursor < ns.length {
            out += ns.substring(with: NSRange(location: cursor, length: ns.length - cursor))
        }
        let alphaTotal = alphaMatches.count
        guard alphaTotal > 0, loanwordCount < alphaTotal, loanwordCount * 2 <= alphaTotal else { return nil }
        return NormalizationResult(language: lang, normalizedText: out, tokens: tokens)
    }

    private func resolveToken(
        lower: String, position: Int, nextWord: String?, lang: String,
        rules: LoadedRules, langLex: [String: Double]
    ) -> (String, Double)? {
        if lang == "hi" && (lower == "main" || lower == "mein") {
            let isPronoun = position == 0 || (nextWord.map { rules.hiMainFollowers.contains($0) } ?? false)
            return (isPronoun ? "मैं" : "में", 1.0)
        }
        if let preferred = rules.preferredForms[lang]?[lower] {
            return (preferred, 1.5)
        }
        let candidates = beamWord(lower, lang: lang)
        guard !candidates.isEmpty else { return nil }
        var attested: [(String, Double)] = []
        for (surface, neuralScore) in candidates {
            guard let lp = langLex[surface] else { continue }
            attested.append((surface, neuralScore + 0.18 * lp))
        }
        guard !attested.isEmpty else { return nil }
        attested.sort { $0.1 > $1.1 }
        let best = attested[0]
        let margin = attested.count >= 2 ? (best.1 - attested[1].1) : 10.0
        return (best.0, margin)
    }

    private func beamWord(_ word: String, lang: String, beamSize: Int = 6) -> [(String, Double)] {
        let cacheKey = "\(lang)\u{0}\(word)"
        lock.lock()
        if let cached = wordCache[cacheKey] {
            touchWordCache(cacheKey)
            lock.unlock()
            return cached
        }
        lock.unlock()

        guard let (v, srcMap) = loadVocab(), let langId = v.lang_token_ids[lang] else { return [] }
        let charIds: [Int32] = word.compactMap { ch in srcMap[String(ch)].map(Int32.init) }
        guard !charIds.isEmpty, charIds.count <= 32 else { return [] }

        lock.lock()
        defer { lock.unlock() }
        if let cached = wordCache[cacheKey] {
            touchWordCache(cacheKey)
            return cached
        }
        guard ensureModelsLocked(), let enc = encoder, let dec = decoder else { return [] }

        let srcLen = charIds.count + 2
        guard let srcArray = try? MLMultiArray(shape: [1, NSNumber(value: srcLen)], dataType: .int32) else {
            return []
        }
        let srcPtr = srcArray.dataPointer.bindMemory(to: Int32.self, capacity: srcLen)
        srcPtr[0] = Int32(langId)
        for i in charIds.indices { srcPtr[i + 1] = charIds[i] }
        srcPtr[srcLen - 1] = Int32(v.eos_idx)

        guard let encProvider = try? MLDictionaryFeatureProvider(dictionary: ["src_tokens": srcArray]),
            let encOutFeat = try? enc.prediction(from: encProvider).featureValue(for: "encoder_out")?.multiArrayValue
        else { return [] }

        let hiddenDim = 256
        let singleEncCount = srcLen * hiddenDim
        var singleEncData = [Float](repeating: 0, count: singleEncCount)
        copyFloatArray(from: encOutFeat, into: &singleEncData)

        var beams: [([Int], Double)] = [([v.eos_idx], 0.0)]
        var completed: [String: Double] = [:]
        let maxSteps = min(32, charIds.count * 2 + 6)
        let vocabSize = v.tgt_syms.count

        for _ in 0..<maxSteps {
            if beams.isEmpty { break }
            let batchSize = beams.count
            let tgtLen = beams[0].0.count
            guard
                let prevArr = try? MLMultiArray(
                    shape: [NSNumber(value: batchSize), NSNumber(value: tgtLen)], dataType: .int32),
                let tiledEnc = try? MLMultiArray(
                    shape: [NSNumber(value: batchSize), NSNumber(value: srcLen), NSNumber(value: hiddenDim)],
                    dataType: .float32)
            else { break }

            let prevPtr = prevArr.dataPointer.bindMemory(to: Int32.self, capacity: batchSize * tgtLen)
            let encDstPtr = tiledEnc.dataPointer.bindMemory(to: Float.self, capacity: batchSize * singleEncCount)
            for b in 0..<batchSize {
                let seq = beams[b].0
                for t in 0..<tgtLen { prevPtr[b * tgtLen + t] = Int32(seq[t]) }
                singleEncData.withUnsafeBufferPointer { srcBuf in
                    encDstPtr.advanced(by: b * singleEncCount).update(from: srcBuf.baseAddress!, count: singleEncCount)
                }
            }

            guard
                let decProvider = try? MLDictionaryFeatureProvider(dictionary: [
                    "prev_output_tokens": prevArr,
                    "encoder_out": tiledEnc
                ]),
                let logitsArr = try? dec.prediction(from: decProvider).featureValue(for: "logits")?.multiArrayValue
            else { break }

            var flatLogits = [Float](repeating: 0, count: batchSize * vocabSize)
            copyFloatArray(from: logitsArr, into: &flatLogits)

            var nextBeams: [([Int], Double)] = []
            nextBeams.reserveCapacity(batchSize * beamSize)

            for b in 0..<batchSize {
                let rowStart = b * vocabSize
                let logProbs = logSoftmax(flatLogits, offset: rowStart, count: vocabSize)
                let topTokens = topKIndices(logProbs, k: beamSize)
                let (seq, score) = beams[b]
                for tok in topTokens {
                    let nextScore = score + logProbs[tok]
                    if tok == v.eos_idx {
                        var surface = ""
                        for k in 1..<seq.count {
                            let id = seq[k]
                            if id != 0 && id != v.pad_idx && id != v.eos_idx && id != v.unk_idx {
                                surface += v.tgt_syms[id]
                            }
                        }
                        if !surface.isEmpty {
                            let normScore = nextScore / Double(max(1, seq.count - 1))
                            if let prev = completed[surface], prev >= normScore { continue }
                            completed[surface] = normScore
                        }
                    } else {
                        nextBeams.append((seq + [tok], nextScore))
                    }
                }
            }
            nextBeams.sort { $0.1 > $1.1 }
            beams = Array(nextBeams.prefix(beamSize))
            if completed.count >= beamSize * 2 { break }
        }

        let ranked = completed.sorted { $0.value > $1.value }.map { ($0.key, $0.value) }
        storeWordCache(cacheKey, ranked: ranked)
        return ranked
    }

    private func copyFloatArray(from array: MLMultiArray, into dst: inout [Float]) {
        let count = min(dst.count, array.count)
        switch array.dataType {
        case .float32:
            let ptr = array.dataPointer.bindMemory(to: Float.self, capacity: count)
            for i in 0..<count { dst[i] = ptr[i] }
        case .float16:
            let ptr = array.dataPointer.bindMemory(to: Float16.self, capacity: count)
            for i in 0..<count { dst[i] = Float(ptr[i]) }
        default:
            for i in 0..<count { dst[i] = array[i].floatValue }
        }
    }

    private func logSoftmax(_ values: [Float], offset: Int, count: Int) -> [Double] {
        var maxVal: Float = -.infinity
        for i in 0..<count {
            let v = values[offset + i]
            if v > maxVal { maxVal = v }
        }
        var sumExp = 0.0
        for i in 0..<count {
            sumExp += exp(Double(values[offset + i] - maxVal))
        }
        let logDenom = log(sumExp)
        var out = [Double](repeating: 0, count: count)
        for i in 0..<count {
            out[i] = Double(values[offset + i] - maxVal) - logDenom
        }
        return out
    }

    private func topKIndices(_ values: [Double], k: Int) -> [Int] {
        var topIdx = [Int](repeating: -1, count: k)
        var topVal = [Double](repeating: -.infinity, count: k)
        for i in values.indices {
            let v = values[i]
            if v <= topVal[k - 1] { continue }
            var pos = k - 1
            while pos > 0 && v > topVal[pos - 1] {
                topVal[pos] = topVal[pos - 1]
                topIdx[pos] = topIdx[pos - 1]
                pos -= 1
            }
            topVal[pos] = v
            topIdx[pos] = i
        }
        return topIdx.filter { $0 >= 0 }
    }

    private func ensureModelsLocked() -> Bool {
        if encoder != nil && decoder != nil { return true }
        let config = MLModelConfiguration()
        config.computeUnits = .cpuOnly
        guard let encURL = modelURL(named: "IndicXlitEncoder"),
            let decURL = modelURL(named: "IndicXlitDecoder"),
            let encModel = try? MLModel(contentsOf: encURL, configuration: config),
            let decModel = try? MLModel(contentsOf: decURL, configuration: config)
        else { return false }
        encoder = encModel
        decoder = decModel
        return true
    }

    private func modelURL(named name: String) -> URL? {
        if let compiled = bundle.url(forResource: name, withExtension: "mlmodelc") {
            return compiled
        }
        if let pkg = bundle.url(forResource: name, withExtension: "mlpackage"),
            let compiled = try? MLModel.compileModel(at: pkg)
        {
            return compiled
        }
        return nil
    }

    private func loadVocab() -> (Vocab, [String: Int])? {
        lock.lock()
        defer { lock.unlock() }
        if let v = vocab, let m = srcTokenToId { return (v, m) }
        guard let url = bundle.url(forResource: "indicxlit-vocab", withExtension: "json"),
            let data = try? Data(contentsOf: url),
            let decoded = try? JSONDecoder().decode(Vocab.self, from: data)
        else { return nil }
        var map: [String: Int] = [:]
        for (i, sym) in decoded.src_syms.enumerated() { map[sym] = i }
        vocab = decoded
        srcTokenToId = map
        return (decoded, map)
    }

    private func loadRules() -> LoadedRules? {
        lock.lock()
        defer { lock.unlock() }
        if let r = rules { return r }
        guard let url = bundle.url(forResource: "scriptcore-rules", withExtension: "json"),
            let data = try? Data(contentsOf: url),
            let decoded = try? JSONDecoder().decode(Rules.self, from: data)
        else { return nil }
        var poly: [String: Set<String>] = [:]
        for (k, arr) in decoded.polysemy_requires_context { poly[k] = Set(arr) }
        let loaded = LoadedRules(
            polysemy: poly,
            hiMainFollowers: Set(decoded.hi_pronoun_main_followers),
            preferredForms: decoded.preferred_function_forms,
            attestedLoanwords: Set(decoded.attested_codemix_tokens))
        rules = loaded
        return loaded
    }

    private func loadLexicon() -> [String: [String: Double]]? {
        lock.lock()
        defer { lock.unlock() }
        if let l = lexicon { return l }
        guard let url = bundle.url(forResource: "indic-lexicon.tsv", withExtension: "gz"),
            let gzData = try? Data(contentsOf: url),
            let raw = SlavicGreekNormalizer.gunzip(gzData),
            let text = String(data: raw, encoding: .utf8)
        else { return nil }
        var map: [String: [String: Double]] = [:]
        text.enumerateLines { line, _ in
            let parts = line.split(separator: "\t", maxSplits: 2, omittingEmptySubsequences: false)
            guard parts.count == 3, let lp = Double(parts[2]) else { return }
            map[String(parts[0]), default: [:]][String(parts[1])] = lp
        }
        lexicon = map
        return map
    }
}
