package co.fallsoft.vipi.immersion

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.ref.WeakReference
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.exp
import kotlin.math.ln
import org.json.JSONObject

/**
 * Local offline IndicXlit v1.0 INT8 ONNX transliteration engine + MIT native frequency lexicon
 * rescorer for Tier 1 Indic `-Latn` languages (`hi`, `ur`, `bn`, `mr`, `gu`, `ta`, `te`, `kn`).
 *
 * All inference runs strictly on-device on CPU (zero cloud calls) with lazy model initialization,
 * bounded LRU word caching, contextual Hindi `main`/`mein` disambiguation, and strict Pedagogical
 * Abstention whenever any non-loanword content token lacks native lexicon attestation.
 */
internal class IndicXlitNormalizer(private val assets: AssetManager) : AutoCloseable {
    private data class Vocab(
        val padIdx: Int,
        val eosIdx: Int,
        val unkIdx: Int,
        val srcTokenToId: Map<String, Int>,
        val tgtSyms: List<String>,
        val langTokenIds: Map<String, Int>,
    )

    private data class Rules(
        val polysemy: Map<String, Set<String>>,
        val hiMainFollowers: Set<String>,
        val preferredForms: Map<String, Map<String, String>>,
        val attestedLoanwords: Set<String>,
    )

    private val lock = Any()
    private var env: OrtEnvironment? = null
    private var encoder: OrtSession? = null
    private var decoder: OrtSession? = null
    @Volatile private var vocab: Vocab? = null
    @Volatile private var rules: Rules? = null
    @Volatile private var lexicon: Map<String, Map<String, Double>>? = null

    init {
        registerInstance(this)
    }

    private val wordCache =
        object : LinkedHashMap<Pair<String, String>, List<Pair<String, Double>>>(256, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<Pair<String, String>, List<Pair<String, Double>>>?
            ): Boolean = size > 512
        }

    fun attestedLoanwords(): Set<String> = loadRules().attestedLoanwords

    fun isPolysemous(language: String, nativeForm: String): Boolean {
        val code = canonicalLanguageTag(language)
        val norm = IncrementalWords.normalized(nativeForm, code)
        return loadRules().polysemy[code]?.contains(norm) == true
    }

    fun normalizeSentence(text: String, language: String): NormalizationResult? {
        val lang = canonicalLanguageTag(language)
        if (lang !in RomanizedScriptShield.tier1IndicLanguages) return null
        val loadedRules = loadRules()
        val langLex = loadLexicon()[lang] ?: return null
        val matches = wordRegex.findAll(text).toList()
        if (matches.isEmpty()) return null

        val alphaMatches = matches.filter {
            it.value.any { ch -> ch in 'A'..'Z' || ch in 'a'..'z' }
        }
        if (alphaMatches.isEmpty()) return null

        val out = StringBuilder(text.length)
        val tokens = mutableListOf<NormalizedToken>()
        var cursor = 0
        var alphaIdx = 0
        var loanwordCount = 0

        for (match in matches) {
            if (match.range.first > cursor) {
                out.append(text, cursor, match.range.first)
            }
            val raw = match.value
            val lower = raw.lowercase(Locale.ROOT)
            val hasAlpha = lower.any { it in 'a'..'z' }
            if (!hasAlpha) {
                out.append(raw)
                cursor = match.range.last + 1
                continue
            }
            val nextAlpha = alphaMatches.getOrNull(alphaIdx + 1)?.value?.lowercase(Locale.ROOT)
            val resolved =
                resolveToken(
                    lower = lower,
                    position = alphaIdx,
                    nextWord = nextAlpha,
                    lang = lang,
                    rules = loadedRules,
                    langLex = langLex,
                )
            alphaIdx++
            if (resolved != null) {
                out.append(resolved.first)
                tokens +=
                    NormalizedToken(
                        start = match.range.first,
                        end = match.range.last + 1,
                        raw = raw,
                        nativeForm = resolved.first,
                        confidenceMargin = resolved.second,
                    )
            } else if (lower in loadedRules.attestedLoanwords) {
                loanwordCount++
                out.append(raw)
                tokens +=
                    NormalizedToken(
                        start = match.range.first,
                        end = match.range.last + 1,
                        raw = raw,
                        nativeForm = raw,
                        confidenceMargin = 1.0,
                        isCodeMixLoanword = true,
                    )
            } else {
                // Pedagogical Abstention: unattested word aborts normalization cleanly.
                return null
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) out.append(text, cursor, text.length)
        val alphaTotal = alphaMatches.size
        if (alphaTotal == 0 || loanwordCount == alphaTotal || loanwordCount * 2 > alphaTotal) {
            return null
        }
        return NormalizationResult(lang, out.toString(), tokens)
    }

    private fun resolveToken(
        lower: String,
        position: Int,
        nextWord: String?,
        lang: String,
        rules: Rules,
        langLex: Map<String, Double>,
    ): Pair<String, Double>? {
        if (lang == "hi" && (lower == "main" || lower == "mein")) {
            val isPronoun = position == 0 || (nextWord != null && nextWord in rules.hiMainFollowers)
            return (if (isPronoun) "मैं" else "में") to 1.0
        }
        rules.preferredForms[lang]?.get(lower)?.let { preferred ->
            return preferred to 1.5
        }
        val candidates = beamWord(lower, lang)
        if (candidates.isEmpty()) return null
        val attested = mutableListOf<Pair<String, Double>>()
        for ((surface, neuralScore) in candidates) {
            val lp = langLex[surface] ?: continue
            val combined = neuralScore + 0.18 * lp
            attested += surface to combined
        }
        if (attested.isEmpty()) return null
        attested.sortByDescending { it.second }
        val best = attested.first()
        val margin = if (attested.size >= 2) best.second - attested[1].second else 10.0
        return best.first to margin
    }

    private fun beamWord(
        word: String,
        lang: String,
        beamSize: Int = 6,
    ): List<Pair<String, Double>> {
        synchronized(lock) {
            wordCache[lang to word]?.let {
                return it
            }
        }
        val v = loadVocab()
        val langId = v.langTokenIds[lang] ?: return emptyList()
        val charIds = word.mapNotNull { ch -> v.srcTokenToId[ch.toString()] }
        if (charIds.isEmpty() || charIds.size > 32) return emptyList()

        val result =
            synchronized(lock) {
                wordCache[lang to word]?.let {
                    return it
                }
                ensureSessions()
                val ortEnv = requireNotNull(env)
                val enc = requireNotNull(encoder)
                val dec = requireNotNull(decoder)

                val srcLen = charIds.size + 2
                val srcArray = LongArray(srcLen)
                srcArray[0] = langId.toLong()
                for (i in charIds.indices) srcArray[i + 1] = charIds[i].toLong()
                srcArray[srcLen - 1] = v.eosIdx.toLong()

                val encOutFlat: FloatArray
                val encPadBool: BooleanArray
                OnnxTensor.createTensor(
                        ortEnv,
                        LongBuffer.wrap(srcArray),
                        longArrayOf(1L, srcLen.toLong()),
                    )
                    .use { srcTensor ->
                        enc.run(mapOf("src_tokens" to srcTensor)).use { encRes ->
                            val outTensor = encRes.get("encoder_out").get() as OnnxTensor
                            val padTensor = encRes.get("encoder_padding_mask").get() as OnnxTensor
                            val fb = outTensor.floatBuffer
                            encOutFlat = FloatArray(fb.remaining())
                            fb.get(encOutFlat)
                            val padRaw = padTensor.value as Array<BooleanArray>
                            encPadBool = padRaw[0]
                        }
                    }

                val hiddenDim = 256
                data class Beam(val tokens: IntArray, val score: Double)
                var beams = listOf(Beam(intArrayOf(v.eosIdx), 0.0))
                val completed = HashMap<String, Double>()
                val maxSteps = minOf(32, charIds.size * 2 + 6)

                for (step in 0 until maxSteps) {
                    if (beams.isEmpty()) break
                    val batchSize = beams.size
                    val tgtLen = beams[0].tokens.size
                    val prevTokens = LongArray(batchSize * tgtLen)
                    for (b in 0 until batchSize) {
                        val seq = beams[b].tokens
                        for (t in 0 until tgtLen) prevTokens[b * tgtLen + t] = seq[t].toLong()
                    }
                    // Tile encoder_out from [srcLen, 1, 256] -> [srcLen, batchSize, 256]
                    val tiledEncOut = FloatArray(srcLen * batchSize * hiddenDim)
                    for (s in 0 until srcLen) {
                        val srcBase = s * hiddenDim
                        for (b in 0 until batchSize) {
                            val dstBase = (s * batchSize + b) * hiddenDim
                            System.arraycopy(encOutFlat, srcBase, tiledEncOut, dstBase, hiddenDim)
                        }
                    }
                    val tiledPad = Array(batchSize) { encPadBool.copyOf() }

                    val logits2D: Array<FloatArray>
                    OnnxTensor.createTensor(
                            ortEnv,
                            LongBuffer.wrap(prevTokens),
                            longArrayOf(batchSize.toLong(), tgtLen.toLong()),
                        )
                        .use { prevTensor ->
                            OnnxTensor.createTensor(
                                    ortEnv,
                                    FloatBuffer.wrap(tiledEncOut),
                                    longArrayOf(
                                        srcLen.toLong(),
                                        batchSize.toLong(),
                                        hiddenDim.toLong(),
                                    ),
                                )
                                .use { encOutTensor ->
                                    OnnxTensor.createTensor(ortEnv, tiledPad).use { padTensor ->
                                        dec.run(
                                                mapOf(
                                                    "prev_output_tokens" to prevTensor,
                                                    "encoder_out" to encOutTensor,
                                                    "encoder_padding_mask" to padTensor,
                                                )
                                            )
                                            .use { decRes ->
                                                val logitsTensor =
                                                    decRes.get("logits").get() as OnnxTensor
                                                logits2D = logitsTensor.value as Array<FloatArray>
                                            }
                                    }
                                }
                        }

                    val nextBeams = ArrayList<Beam>(batchSize * beamSize)
                    for (b in 0 until batchSize) {
                        val logProbs = logSoftmax(logits2D[b])
                        val topIndices = topKIndices(logProbs, beamSize)
                        val parent = beams[b]
                        for (tok in topIndices) {
                            val nextScore = parent.score + logProbs[tok]
                            if (tok == v.eosIdx) {
                                val sb = StringBuilder()
                                for (k in 1 until parent.tokens.size) {
                                    val id = parent.tokens[k]
                                    if (
                                        id != 0 &&
                                            id != v.padIdx &&
                                            id != v.eosIdx &&
                                            id != v.unkIdx
                                    ) {
                                        sb.append(v.tgtSyms[id])
                                    }
                                }
                                val surface = sb.toString()
                                if (surface.isNotEmpty()) {
                                    val normScore = nextScore / maxOf(1, parent.tokens.size - 1)
                                    val prev = completed[surface]
                                    if (prev == null || normScore > prev) {
                                        completed[surface] = normScore
                                    }
                                }
                            } else {
                                val grown = parent.tokens.copyOf(parent.tokens.size + 1)
                                grown[parent.tokens.size] = tok
                                nextBeams += Beam(grown, nextScore)
                            }
                        }
                    }
                    nextBeams.sortByDescending { it.score }
                    beams = nextBeams.take(beamSize)
                    if (completed.size >= beamSize * 2) break
                }

                val ranked =
                    completed.entries.sortedByDescending { it.value }.map { it.key to it.value }
                wordCache[lang to word] = ranked
                ranked
            }
        return result
    }

    private fun logSoftmax(logits: FloatArray): DoubleArray {
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in logits) if (v > maxVal) maxVal = v
        var sumExp = 0.0
        for (v in logits) sumExp += exp((v - maxVal).toDouble())
        val logDenom = ln(sumExp)
        val out = DoubleArray(logits.size)
        for (i in logits.indices) out[i] = (logits[i] - maxVal).toDouble() - logDenom
        return out
    }

    private fun topKIndices(values: DoubleArray, k: Int): IntArray {
        val topIdx = IntArray(k) { -1 }
        val topVal = DoubleArray(k) { Double.NEGATIVE_INFINITY }
        for (i in values.indices) {
            val v = values[i]
            if (v <= topVal[k - 1]) continue
            var pos = k - 1
            while (pos > 0 && v > topVal[pos - 1]) {
                topVal[pos] = topVal[pos - 1]
                topIdx[pos] = topIdx[pos - 1]
                pos--
            }
            topVal[pos] = v
            topIdx[pos] = i
        }
        return topIdx.filter { it >= 0 }.toIntArray()
    }

    private fun ensureSessions() {
        if (encoder != null && decoder != null) return
        val ortEnv = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions()
        try {
            opts.setIntraOpNumThreads(2)
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            opts.addConfigEntry("session.intra_op.allow_spinning", "0")
            val encBytes =
                assets.open("scriptcore/indicxlit-encoder.int8.onnx").use { it.readBytes() }
            val decBytes =
                assets.open("scriptcore/indicxlit-decoder.int8.onnx").use { it.readBytes() }
            env = ortEnv
            encoder = ortEnv.createSession(encBytes, opts)
            decoder = ortEnv.createSession(decBytes, opts)
        } finally {
            runCatching { opts.close() }
        }
    }

    private fun loadVocab(): Vocab {
        vocab?.let {
            return it
        }
        return synchronized(lock) {
            vocab?.let {
                return it
            }
            val json =
                JSONObject(
                    assets.open("scriptcore/indicxlit-vocab.json").bufferedReader().use {
                        it.readText()
                    }
                )
            val srcArr = json.getJSONArray("src_syms")
            val srcMap = HashMap<String, Int>(srcArr.length())
            for (i in 0 until srcArr.length()) srcMap[srcArr.getString(i)] = i
            val tgtArr = json.getJSONArray("tgt_syms")
            val tgtList = ArrayList<String>(tgtArr.length())
            for (i in 0 until tgtArr.length()) tgtList += tgtArr.getString(i)
            val langObj = json.getJSONObject("lang_token_ids")
            val langMap = HashMap<String, Int>()
            for (k in langObj.keys()) langMap[k] = langObj.getInt(k)
            Vocab(
                    padIdx = json.getInt("pad_idx"),
                    eosIdx = json.getInt("eos_idx"),
                    unkIdx = json.getInt("unk_idx"),
                    srcTokenToId = srcMap,
                    tgtSyms = tgtList,
                    langTokenIds = langMap,
                )
                .also { vocab = it }
        }
    }

    private fun loadRules(): Rules {
        rules?.let {
            return it
        }
        return synchronized(lock) {
            rules?.let {
                return it
            }
            val json =
                JSONObject(
                    assets.open("scriptcore/scriptcore-rules.json").bufferedReader().use {
                        it.readText()
                    }
                )
            val polyObj = json.getJSONObject("polysemy_requires_context")
            val poly = HashMap<String, Set<String>>()
            for (k in polyObj.keys()) {
                val arr = polyObj.getJSONArray(k)
                poly[k] = (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            val mainArr = json.getJSONArray("hi_pronoun_main_followers")
            val mainFollowers = (0 until mainArr.length()).map { mainArr.getString(it) }.toSet()
            val prefObj = json.getJSONObject("preferred_function_forms")
            val pref = HashMap<String, Map<String, String>>()
            for (k in prefObj.keys()) {
                val sub = prefObj.getJSONObject(k)
                val map = HashMap<String, String>()
                for (w in sub.keys()) map[w] = sub.getString(w)
                pref[k] = map
            }
            val loanArr = json.getJSONArray("attested_codemix_tokens")
            val loans = (0 until loanArr.length()).map { loanArr.getString(it) }.toSet()
            Rules(poly, mainFollowers, pref, loans).also { rules = it }
        }
    }

    private fun loadLexicon(): Map<String, Map<String, Double>> {
        lexicon?.let {
            return it
        }
        return synchronized(lock) {
            lexicon?.let {
                return it
            }
            val map = HashMap<String, HashMap<String, Double>>()
            val stream = runCatching {
                assets.open("scriptcore/indic-lexicon.tsv")
            }
                .getOrElse { GZIPInputStream(assets.open("scriptcore/indic-lexicon.tsv.gz")) }
            stream.use { raw ->
                BufferedReader(InputStreamReader(raw, Charsets.UTF_8)).useLines { lines ->
                    for (line in lines) {
                        val t1 = line.indexOf('\t')
                        if (t1 <= 0) continue
                        val t2 = line.indexOf('\t', t1 + 1)
                        if (t2 <= t1 + 1) continue
                        val lang = line.substring(0, t1)
                        val word = line.substring(t1 + 1, t2)
                        val lp = line.substring(t2 + 1).toDoubleOrNull() ?: continue
                        map.getOrPut(lang) { HashMap(20_000) }[word] = lp
                    }
                }
            }
            map.also { lexicon = it }
        }
    }

    override fun close() {
        synchronized(lock) {
            runCatching { encoder?.close() }
            runCatching { decoder?.close() }
            encoder = null
            decoder = null
            lexicon = null
            wordCache.clear()
        }
    }

    companion object {
        private val wordRegex = Regex("[A-Za-z0-9']+")
        private val instancesLock = Any()
        private val instances = ArrayList<WeakReference<IndicXlitNormalizer>>()

        private fun registerInstance(instance: IndicXlitNormalizer) {
            synchronized(instancesLock) {
                instances.removeAll { it.get() == null }
                instances.add(WeakReference(instance))
            }
        }

        fun evictAll() {
            val active =
                synchronized(instancesLock) {
                    instances.removeAll { it.get() == null }
                    instances.mapNotNull { it.get() }
                }
            for (normalizer in active) {
                runCatching { normalizer.close() }
            }
        }
    }
}
