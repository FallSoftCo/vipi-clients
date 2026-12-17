package co.fallsoft.vipi.immersion

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Curated Objects365 label cleaning rules, Round-2 guardrail vocabularies, anti-clutter selection,
 * and OCR fragment filtering for on-device photo tagging.
 */
object PhotoVisionVocabRules {
    const val MAX_OBJECT_TAGS = 6
    const val MAX_TEXT_TAGS = 4

    /** Allowed human/role labels when Guardrail #1 locks a high-confidence `"person"` detection. */
    val HUMAN_ROLE_NOUNS: Set<String> =
        setOf(
            "person",
            "man",
            "woman",
            "child",
            "baby",
            "boy",
            "girl",
            "elderly person",
            "vendor",
            "skateboarder",
            "hiker",
            "cyclist",
            "pedestrian",
            "musician",
            "chef",
            "runner",
            "swimmer",
            "skier",
            "surfer",
            "artist",
            "singer",
            "dancer",
            "student",
            "worker",
            "athlete",
            "traveler",
            "baker",
            "barista",
            "farmer",
            "gardener",
            "photographer",
            "waiter",
            "driver",
            "passenger",
            "bride",
            "groom",
            "doctor",
            "nurse",
            "firefighter",
            "police officer",
            "astronaut",
            "soldier",
            "clown",
        )

    /**
     * Coarse, compound-slash, container, or catch-all Objects365 classes where SigLIP2 Core uses
     * the relaxed `0.102` acceptance gate and is not blocked by high-confidence D-FINE protection.
     */
    val COARSE_DFINE: Set<String> =
        setOf(
            "other shoes",
            "other fish",
            "other balls",
            "cabinet/shelf",
            "handbag/satchel",
            "picture/frame",
            "storage box",
            "bowl/basin",
            "monitor/tv",
            "trash bin can",
            "barrel/bucket",
            "pen/pencil",
            "blackboard/whiteboard",
            "orange/tangerine",
            "cutting/chopping board",
            "cigar/cigarette",
            "washing machine/drying machine",
            "wallet/purse",
            "router/modem",
            "tape measure/ruler",
            "cosmetics brush/eyeliner pencil",
            "skating and skiing shoes",
            "wild bird",
            "stuffed toy",
            "canned",
            "toiletry",
            "machinery vehicle",
            "green vegetables",
            "dessert",
            "cleaning products",
            "cosmetics",
            "french",
            "potted plant",
            "flower",
            "plate",
            "cup",
            "bottle",
            "pot",
            "jug",
            "basket",
            "cake",
            "bread",
            "meat ball",
            "noddles",
            "cookies",
        )

    /** Low-value scene fillers demoted whenever concrete foreground objects are present. */
    val BACKGROUND_FILLERS: Set<String> =
        setOf("wall", "floor", "ceiling", "sky", "background", "indoor", "outdoor", "shadow")

    private val dfineCleanedOverrides: Map<String, String> =
        mapOf(
            "other shoes" to "shoe",
            "other fish" to "fish",
            "other balls" to "ball",
            "cabinet/shelf" to "cabinet",
            "handbag/satchel" to "handbag",
            "picture/frame" to "picture frame",
            "bowl/basin" to "bowl",
            "monitor/tv" to "television",
            "trash bin can" to "trash bin",
            "barrel/bucket" to "bucket",
            "pen/pencil" to "pen",
            "wild bird" to "bird",
            "cell phone" to "smartphone",
            "dinning table" to "dining table",
            "blackboard/whiteboard" to "whiteboard",
            "orange/tangerine" to "orange",
            "green vegetables" to "vegetable",
            "tea pot" to "teapot",
            "head phone" to "headphones",
            "couch" to "sofa",
            "luggage" to "suitcase",
            "remote" to "remote control",
            "coffee machine" to "coffee maker",
            "skating and skiing shoes" to "ski",
            "cutting/chopping board" to "cutting board",
            "cigar/cigarette" to "cigarette",
            "washing machine/drying machine" to "washing machine",
            "wallet/purse" to "wallet",
            "router/modem" to "router",
            "tape measure/ruler" to "tape measure",
            "cosmetics brush/eyeliner pencil" to "cosmetics",
            "table tennis paddle" to "ping pong paddle",
            "computer box" to "desktop computer",
            "street lights" to "street light",
            "hot-air balloon" to "hot air balloon",
            "kiwi fruit" to "kiwi",
            "noddles" to "noodles",
            "meat ball" to "meatball",
            "cookies" to "cookie",
            "spring rolls" to "spring roll",
            "green beans" to "green bean",
            "poker card" to "playing cards",
            "game board" to "board game",
            "american football" to "football",
            "soccer" to "soccer ball",
            "french" to "bread",
        )

    /** Normalizes Objects365 raw labels (fixing dataset typos and slash compounds). */
    fun cleanDfineLabel(raw: String): String {
        val lower = raw.trim().lowercase(Locale.ROOT)
        dfineCleanedOverrides[lower]?.let {
            return it
        }
        val slash = lower.indexOf('/')
        return if (slash > 0) lower.substring(0, slash).trim() else lower
    }

    /** Converts normalized `0..1` coordinates into a valid `PhotoVisionBox(0..1000)`. */
    fun toVisionBox(x1: Float, y1: Float, x2: Float, y2: Float): PhotoVisionBox {
        val sx1 = if (x1.isFinite()) x1.coerceIn(0f, 1f) else 0f
        val sy1 = if (y1.isFinite()) y1.coerceIn(0f, 1f) else 0f
        val sx2 = if (x2.isFinite()) x2.coerceIn(0f, 1f) else 1f
        val sy2 = if (y2.isFinite()) y2.coerceIn(0f, 1f) else 1f
        val ix1 = (sx1 * 1000f).roundToInt().coerceIn(0, 999)
        val iy1 = (sy1 * 1000f).roundToInt().coerceIn(0, 999)
        val ix2 = (sx2 * 1000f).roundToInt().coerceIn(ix1 + 1, 1000)
        val iy2 = (sy2 * 1000f).roundToInt().coerceIn(iy1 + 1, 1000)
        return PhotoVisionBox(ix1, iy1, ix2, iy2)
    }

    /**
     * Deduplicates object detections by label (keeping highest score), skips low-value background
     * fillers when concrete objects exist, and caps to [maxObjects].
     */
    fun selectObjectTags(
        classified: List<ClassifiedProposal>,
        maxObjects: Int = MAX_OBJECT_TAGS,
    ): List<PhotoVisionTag> {
        if (classified.isEmpty() || maxObjects <= 0) return emptyList()
        val deduped = LinkedHashMap<String, ClassifiedProposal>()
        for (item in classified) {
            val key = item.label.trim().lowercase(Locale.ROOT)
            if (key.isEmpty()) continue
            val existing = deduped[key]
            if (
                existing == null ||
                    item.score > existing.score ||
                    (item.score == existing.score && item.proposal.area > existing.proposal.area)
            ) {
                deduped[key] = item
            }
        }
        val all = deduped.values.toList()
        val concrete = all.filterNot {
            it.label.trim().lowercase(Locale.ROOT) in BACKGROUND_FILLERS
        }
        val pool = if (concrete.isNotEmpty()) concrete else all
        return pool
            .sortedWith(
                compareByDescending<ClassifiedProposal> { it.score }
                    .thenByDescending { it.proposal.area }
            )
            .take(maxObjects)
            .mapIndexed { idx, item ->
                val box =
                    toVisionBox(
                        item.proposal.x1,
                        item.proposal.y1,
                        item.proposal.x2,
                        item.proposal.y2,
                    )
                PhotoVisionTag(
                    id = "obj-$idx",
                    kind = PhotoVisionKind.OBJECT,
                    label = item.label.trim(),
                    score = item.score,
                    bbox = box,
                    anchor = PhotoVisionAnchor(box.centerX, box.centerY),
                    pack = item.pack,
                )
            }
    }

    /** Filters noisy OCR fragments, deduplicates identical text, and caps to [maxText]. */
    fun filterOcrCandidates(
        candidates: List<OcrCandidate>,
        maxText: Int = MAX_TEXT_TAGS,
    ): List<PhotoVisionTag> {
        if (candidates.isEmpty() || maxText <= 0) return emptyList()
        val cleaned = LinkedHashMap<String, Pair<OcrCandidate, Int>>()
        for (cand in candidates) {
            if (
                !cand.x1.isFinite() ||
                    !cand.y1.isFinite() ||
                    !cand.x2.isFinite() ||
                    !cand.y2.isFinite()
            ) {
                continue
            }
            val normalizedText = cand.text.trim().replace(Regex("\\s+"), " ")
            if (!isCleanOcrText(normalizedText)) continue
            val w = (cand.x2.coerceIn(0f, 1f) - cand.x1.coerceIn(0f, 1f)).coerceAtLeast(0f)
            val h = (cand.y2.coerceIn(0f, 1f) - cand.y1.coerceIn(0f, 1f)).coerceAtLeast(0f)
            if (w < 0.02f || h < 0.015f || w * h < 0.0015f) continue
            val safeConf = cand.confidence?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.85f
            val score = (safeConf * 100f).roundToInt().coerceIn(1, 100)
            val key = normalizedText.lowercase(Locale.ROOT)
            val prev = cleaned[key]
            val area = w * h
            val prevArea =
                prev?.first?.let {
                    (it.x2 - it.x1).coerceAtLeast(0f) * (it.y2 - it.y1).coerceAtLeast(0f)
                } ?: 0f
            if (prev == null || score > prev.second || (score == prev.second && area > prevArea)) {
                cleaned[key] = cand.copy(text = normalizedText) to score
            }
        }
        return cleaned.values
            .sortedWith(
                compareByDescending<Pair<OcrCandidate, Int>> { it.second }
                    .thenByDescending { (c, _) -> (c.x2 - c.x1) * (c.y2 - c.y1) }
            )
            .take(maxText)
            .mapIndexed { idx, (cand, score) ->
                val box = toVisionBox(cand.x1, cand.y1, cand.x2, cand.y2)
                PhotoVisionTag(
                    id = "txt-$idx",
                    kind = PhotoVisionKind.TEXT,
                    label = cand.text,
                    score = score,
                    bbox = box,
                    anchor = PhotoVisionAnchor(box.centerX, box.centerY),
                    script = cand.script,
                )
            }
    }

    internal fun isCleanOcrText(text: String): Boolean {
        if (text.isEmpty() || text.length > 64) return false
        var letters = 0
        var cjkLetters = 0
        var nonSpace = 0
        var offset = 0
        while (offset < text.length) {
            val cp = text.codePointAt(offset)
            offset += Character.charCount(cp)
            if (Character.isWhitespace(cp)) continue
            nonSpace++
            if (Character.isLetter(cp)) {
                letters++
                val script = Character.UnicodeScript.of(cp)
                if (
                    script == Character.UnicodeScript.HAN ||
                        script == Character.UnicodeScript.HIRAGANA ||
                        script == Character.UnicodeScript.KATAKANA ||
                        script == Character.UnicodeScript.HANGUL
                ) {
                    cjkLetters++
                }
            }
        }
        if (letters == 0 || nonSpace == 0) return false
        if (letters == 1 && cjkLetters == 0) return false
        return letters * 2 >= nonSpace
    }
}
