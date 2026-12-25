package co.fallsoft.vipi.immersion

import android.database.sqlite.SQLiteDatabase

/**
 * Compact Egyptian Arabic verb fallback powered by Camel Morph EGY (SIGMORPHON 2022, CC BY 4.0)
 * tables inside `arabic-grammar-msa-v1.sqlite`.
 *
 * Ownership: Borrows the caller's single read-only [SQLiteDatabase] handle and does NOT open or
 * close its own connection.
 */
internal class ArabicEgyFallback(private val db: SQLiteDatabase) {
    private val ab = HashSet<String>(512)
    private val bc = HashSet<String>(8_192)
    private val ac = HashSet<String>(1_024)
    private val available: Boolean

    private data class EgyPrefix(
        val cat: String,
        val diac: String,
        val gloss: String,
        val prc1: String,
        val prc15: String,
    )

    private data class EgySuffix(
        val cat: String,
        val diac: String,
        val gloss: String,
        val per: String,
        val num: String,
        val enc2: String,
    )

    init {
        available =
            db.rawQuery(
                    "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='egy_compat_ab'",
                    null,
                )
                .use { c -> c.moveToFirst() && c.getInt(0) > 0 }
        if (available) {
            db.rawQuery("SELECT p_cat, s_cat FROM egy_compat_ab", null).use { c ->
                while (c.moveToNext()) ab += "${c.getString(0)}|${c.getString(1)}"
            }
            db.rawQuery("SELECT s_cat, x_cat FROM egy_compat_bc", null).use { c ->
                while (c.moveToNext()) bc += "${c.getString(0)}|${c.getString(1)}"
            }
            db.rawQuery("SELECT p_cat, x_cat FROM egy_compat_ac", null).use { c ->
                while (c.moveToNext()) ac += "${c.getString(0)}|${c.getString(1)}"
            }
        }
    }

    fun analyze(wordNorm: String): UniversalEntry? {
        if (!available || wordNorm.isEmpty()) return null
        val n = wordNorm.length
        val prefs = loadPrefixes(wordNorm, n)
        val suffs = loadSuffixes(wordNorm, n)
        var bestScore = -999.0
        var best: UniversalEntry? = null
        for ((plen, pRows) in prefs) {
            for ((slen, xRows) in suffs) {
                if (plen + slen >= n) continue
                val stemSurf = wordNorm.substring(plen, n - slen)
                val (score, entry) =
                    scoreStem(wordNorm, stemSurf, pRows, xRows, bestScore) ?: continue
                bestScore = score
                best = entry
            }
        }
        return best
    }

    private fun loadPrefixes(wordNorm: String, n: Int): Map<Int, List<EgyPrefix>> {
        val prefs = HashMap<Int, List<EgyPrefix>>()
        for (plen in 0..minOf(4, n - 1)) {
            val rows = mutableListOf<EgyPrefix>()
            db.rawQuery(
                    "SELECT cat, diac, gloss, prc1, prc15 FROM egy_prefixes WHERE surf = ?",
                    arrayOf(wordNorm.substring(0, plen)),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        rows +=
                            EgyPrefix(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                            )
                    }
                }
            if (rows.isNotEmpty()) prefs[plen] = rows
        }
        return prefs
    }

    private fun loadSuffixes(wordNorm: String, n: Int): Map<Int, List<EgySuffix>> {
        val suffs = HashMap<Int, List<EgySuffix>>()
        for (slen in 0..minOf(6, n - 1)) {
            val ss = if (slen == 0) "" else wordNorm.substring(n - slen)
            val rows = mutableListOf<EgySuffix>()
            db.rawQuery(
                    "SELECT cat, diac, gloss, per, num, enc2 FROM egy_suffixes WHERE surf = ?",
                    arrayOf(ss),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        rows +=
                            EgySuffix(
                                c.getString(0),
                                c.getString(1),
                                c.getString(2),
                                c.getString(3),
                                c.getString(4),
                                c.getString(5),
                            )
                    }
                }
            if (rows.isNotEmpty()) suffs[slen] = rows
        }
        return suffs
    }

    private fun scoreStem(
        wordNorm: String,
        stemSurf: String,
        pRows: List<EgyPrefix>,
        xRows: List<EgySuffix>,
        currentBest: Double,
    ): Pair<Double, UniversalEntry>? {
        var bestScore = currentBest
        var bestEntry: UniversalEntry? = null
        db.rawQuery(
                "SELECT cat, diac, lex, gloss, root, asp FROM egy_stems WHERE surf = ?",
                arrayOf(stemSurf),
            )
            .use { c ->
                while (c.moveToNext()) {
                    val sCat = c.getString(0)
                    val sDiac = c.getString(1)
                    val lex = c.getString(2)
                    val gloss = c.getString(3).replace('_', ' ')
                    val root = c.getString(4)
                    val candidate =
                        pickBestForStem(
                            wordNorm,
                            sCat,
                            sDiac,
                            lex,
                            gloss,
                            root,
                            pRows,
                            xRows,
                            bestScore,
                        )
                    if (candidate != null) {
                        bestScore = candidate.first
                        bestEntry = candidate.second
                    }
                }
            }
        return bestEntry?.let { bestScore to it }
    }

    private fun pickBestForStem(
        wordNorm: String,
        sCat: String,
        sDiac: String,
        lex: String,
        gloss: String,
        root: String,
        pRows: List<EgyPrefix>,
        xRows: List<EgySuffix>,
        currentBest: Double,
    ): Pair<Double, UniversalEntry>? {
        var bestScore = currentBest
        var best: UniversalEntry? = null
        for (p in pRows) {
            if ("${p.cat}|$sCat" !in ab) continue
            for (x in xRows) {
                if ("$sCat|${x.cat}" !in bc || "${p.cat}|${x.cat}" !in ac) continue
                val sc =
                    1.0 +
                        (if (x.enc2 == "part_neg") 0.6 else 0.0) +
                        (if (p.prc1 in setOf("bi_prog", "Ha_fut")) 0.4 else 0.0)
                if (sc <= bestScore) continue
                bestScore = sc
                best = buildEntry(wordNorm, p, sDiac, x, lex, gloss, root)
            }
        }
        return best?.let { bestScore to it }
    }

    private fun buildEntry(
        wordNorm: String,
        p: EgyPrefix,
        sDiac: String,
        x: EgySuffix,
        lex: String,
        gloss: String,
        root: String,
    ): UniversalEntry {
        val short = gloss.substringBefore(';').trim().take(16)
        val wd = "${p.diac}$sDiac${x.diac}".replace("#", "").replace("\u0640", "")
        val morphs = buildList {
            if (p.diac.isNotEmpty()) {
                add(MorphemePiece(p.diac.replace("#", ""), p.gloss.replace('_', ' '), "prefix"))
            }
            add(MorphemePiece(sDiac.replace("#", ""), short, "stem"))
            if (x.diac.isNotEmpty()) {
                add(MorphemePiece(x.diac.replace("#", ""), x.gloss.replace('_', ' '), "suffix"))
            }
        }
        val feats = buildMap {
            if (x.per != "na") put("per", x.per)
            if (x.num != "na") put("num", x.num)
            if (x.enc2 == "part_neg") put("neg", "ش")
        }
        return UniversalEntry(
            surface = wordNorm,
            reading = wd,
            shortGloss = short,
            senses = gloss.split(';').map { it.trim() }.filter { it.isNotEmpty() }.take(3),
            lemma = lex,
            pos = "verb",
            subpos = "Egyptian",
            morphemes = morphs,
            features = feats,
            paradigm = emptyMap(),
            chars = emptyList(),
            extraNote = "Parsed via Camel Morph EGY (CC BY 4.0) colloquial verb analyzer.",
            cards = emptyList(),
            conceptIds = listOf("core:verb", "ar:msa_vs_dialect"),
            root = root,
            dialectTag = "EGY",
        )
    }
}
