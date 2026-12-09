package co.fallsoft.vipi.immersion

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoVisionPipelineCoreTest {
    private fun logitForProb(p: Float): Float = ln(p / (1f - p))

    private fun packFp16Le(values: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in values) buf.putShort(PhotoVisionPipelineCore.floatToFp16Bits(v))
        return buf.array()
    }

    private fun unitVec(dim: Int, vararg entries: Pair<Int, Float>): FloatArray {
        val v = FloatArray(dim)
        for ((idx, value) in entries) v[idx] = value
        return PhotoVisionPipelineCore.l2NormalizeInPlace(v)
    }

    private fun matrixFromRows(rows: List<FloatArray>, dim: Int): FloatArray {
        val out = FloatArray(rows.size * dim)
        rows.forEachIndexed { r, row -> row.copyInto(out, destinationOffset = r * dim) }
        return out
    }

    @Test
    fun fp16DecodeAndMatrixDotProduct() {
        // Exact IEEE-754 half-precision test vectors
        assertEquals(0.0f, PhotoVisionPipelineCore.fp16ToFloat(0x0000), 0f)
        assertEquals(-0.0f, PhotoVisionPipelineCore.fp16ToFloat(0x8000), 0f)
        assertEquals(1.0f, PhotoVisionPipelineCore.fp16ToFloat(0x3C00), 0f)
        assertEquals(-2.0f, PhotoVisionPipelineCore.fp16ToFloat(0xC000), 0f)
        assertEquals(65504.0f, PhotoVisionPipelineCore.fp16ToFloat(0x7BFF), 0f)
        assertEquals(0.33325195f, PhotoVisionPipelineCore.fp16ToFloat(0x3555), 1e-6f)
        // Smallest positive subnormal: 2^-24
        assertEquals(5.9604645e-8f, PhotoVisionPipelineCore.fp16ToFloat(0x0001), 1e-12f)
        assertTrue(PhotoVisionPipelineCore.fp16ToFloat(0x7C00).isInfinite())
        assertTrue(PhotoVisionPipelineCore.fp16ToFloat(0xFC00) < 0f)
        assertTrue(PhotoVisionPipelineCore.fp16ToFloat(0x7E00).isNaN())

        val source = floatArrayOf(0.5f, -0.25f, 0.125f, 0.0f, -1.5f, 0.75f, 0.0625f, 1.0f)
        val encoded = packFp16Le(source)
        val decoded = PhotoVisionPipelineCore.decodeFp16Matrix(encoded, count = 2, dim = 4)
        for (i in source.indices) {
            assertEquals(source[i], decoded[i], 1e-3f)
        }

        val norm = PhotoVisionPipelineCore.l2Normalize(floatArrayOf(3f, 4f, 0f, 0f))
        assertEquals(0.6f, norm[0], 1e-6f)
        assertEquals(0.8f, norm[1], 1e-6f)
        val dot = PhotoVisionPipelineCore.dotProduct(norm, 0, norm, 0, 4)
        assertEquals(1.0f, dot, 1e-5f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fp16MatrixRejectsWrongLength() {
        PhotoVisionPipelineCore.decodeFp16Matrix(ByteArray(10), count = 2, dim = 4)
    }

    @Test
    fun metadataJsonRoundTripWithUnicodeAndEscapes() {
        val original =
            PhotoVisionMetadata(
                schema = 1,
                engine = PhotoVisionMetadata.ENGINE_FULL_VISION,
                generatedAtEpochMs = 1_765_432_109_876L,
                tags =
                    listOf(
                        PhotoVisionTag(
                            id = "obj-0",
                            kind = PhotoVisionKind.OBJECT,
                            label = "almond croissant",
                            score = 92,
                            bbox = PhotoVisionBox(120, 240, 480, 620),
                            anchor = PhotoVisionAnchor(300, 430),
                            pack = "food",
                            script = null,
                        ),
                        PhotoVisionTag(
                            id = "txt-0",
                            kind = PhotoVisionKind.TEXT,
                            label = "珈琲 \"Special\" \\ Café\n抹茶",
                            score = 88,
                            bbox = PhotoVisionBox(500, 100, 910, 210),
                            anchor = PhotoVisionAnchor(705, 155),
                            pack = null,
                            script = "Jpan",
                        ),
                    ),
            )
        val encoded = original.encodeJson()
        val parsed = PhotoVisionMetadata.parseJson(encoded)
        assertEquals(original, parsed)
    }

    @Test
    fun metadataJsonRejectsMalformedInputs() {
        val badInputs =
            listOf(
                "",
                "{}",
                "{\"schema\":2,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":1,\"tags\":[]}",
                "{\"schema\":1,\"engine\":\"\",\"generated_at_epoch_ms\":1,\"tags\":[]}",
                "{\"schema\":1,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":-5,\"tags\":[]}",
                "{\"schema\":1,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":1,\"tags\":[]} trailing",
                "{\"schema\":1,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":1.5,\"tags\":[]}",
                "{\"schema\":1,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":1,\"tags\":[{\"id\":\"t\",\"kind\":\"unknown\",\"label\":\"x\",\"score\":50,\"bbox\":[1,1,2,2],\"anchor\":[1,1]}]}",
                "{\"schema\":1,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":1,\"tags\":[{\"id\":\"t\",\"kind\":\"object\",\"label\":\"x\",\"score\":101,\"bbox\":[1,1,2,2],\"anchor\":[1,1]}]}",
                "{\"schema\":1,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":1,\"tags\":[{\"id\":\"t\",\"kind\":\"object\",\"label\":\"x\",\"score\":50,\"bbox\":[50,50,50,60],\"anchor\":[50,55]}]}",
                "{\"schema\":1,\"engine\":\"os-ocr-v1\",\"generated_at_epoch_ms\":1,\"tags\":[{\"id\":\"t\",\"kind\":\"object\",\"label\":\"x\",\"score\":50,\"bbox\":[1,1,10,10],\"anchor\":[1001,5]}]}",
            )
        for (bad in badInputs) {
            assertNull(
                "Should reject malformed JSON: $bad",
                PhotoVisionMetadata.parseJsonOrNull(bad),
            )
        }
    }

    @Test
    fun dfineDecodeFiltersNoneScoreAreaAndAppliesClassAgnosticNms() {
        val labels = listOf("None", "Person", "Dog", "Cup", "Chair")
        val numQueries = 15
        val numClasses = labels.size
        val logits = FloatArray(numQueries * numClasses) { -10f }
        val boxes = FloatArray(numQueries * 4)

        fun setQuery(q: Int, cls: Int, prob: Float, cx: Float, cy: Float, bw: Float, bh: Float) {
            logits[q * numClasses + cls] = logitForProb(prob)
            boxes[q * 4] = cx
            boxes[q * 4 + 1] = cy
            boxes[q * 4 + 2] = bw
            boxes[q * 4 + 3] = bh
        }

        // q0: None class with high logit -> excluded
        setQuery(0, 0, 0.99f, 0.5f, 0.5f, 0.4f, 0.4f)
        // q1: score 0.34 < 0.35 -> excluded
        setQuery(1, 2, 0.34f, 0.2f, 0.2f, 0.2f, 0.2f)
        // q2: tiny area 0.05*0.05 = 0.0025 < 0.0035 -> excluded
        setQuery(2, 3, 0.90f, 0.8f, 0.8f, 0.05f, 0.05f)
        // q3: strong Dog box
        setQuery(3, 2, 0.92f, 0.3f, 0.3f, 0.2f, 0.2f)
        // q4: nearly identical overlapping box with different class (Person) -> class-agnostic NMS
        // drops it
        setQuery(4, 1, 0.80f, 0.31f, 0.30f, 0.2f, 0.2f)
        // q5..q14: 10 distinct Chair boxes to test top-10 cap
        for (i in 0 until 10) {
            val col = i % 5
            val row = i / 5
            setQuery(
                5 + i,
                4,
                0.50f + i * 0.03f,
                0.1f + col * 0.2f,
                0.65f + row * 0.25f,
                0.12f,
                0.12f,
            )
        }

        val proposals =
            PhotoVisionPipelineCore.decodeDfineProposals(
                logits = logits,
                boxes = boxes,
                dfineLabels = labels,
                numQueries = numQueries,
                numClasses = numClasses,
            )
        assertEquals(10, proposals.size)
        assertEquals("Dog", proposals[0].rawLabel)
        assertEquals(0.92f, proposals[0].score, 1e-3f)
        assertTrue(proposals.none { it.rawLabel == "None" })
        assertTrue(proposals.none { it.rawLabel == "Person" })
    }

    @Test
    fun neighborAwareCropPaddingTightensWhenCrowded() {
        val isolated = DfineProposal(2, "Dog", 0.9f, 0.10f, 0.10f, 0.30f, 0.30f)
        val farOther = DfineProposal(3, "Cup", 0.8f, 0.70f, 0.70f, 0.90f, 0.90f)
        val wideCrop = PhotoVisionPipelineCore.neighborAwareCropRect(listOf(isolated, farOther), 0)
        // +12% of width 0.20 = 0.024
        assertEquals(0.076f, wideCrop.x1, 1e-4f)
        assertEquals(0.324f, wideCrop.x2, 1e-4f)

        // Neighbor placed so IoU with +12% padded box > 0.10
        val crowdedLeft = DfineProposal(2, "Dog", 0.9f, 0.20f, 0.20f, 0.40f, 0.40f)
        val crowdedRight = DfineProposal(3, "Cup", 0.85f, 0.34f, 0.20f, 0.54f, 0.40f)
        val tightCrop =
            PhotoVisionPipelineCore.neighborAwareCropRect(listOf(crowdedLeft, crowdedRight), 0)
        // +4% of width 0.20 = 0.008
        assertEquals(0.192f, tightCrop.x1, 1e-4f)
        assertEquals(0.408f, tightCrop.x2, 1e-4f)
    }

    @Test
    fun guardrail2ProposalFloorAndRescue() {
        val dim = 8
        val coreLabels = listOf("coffee", "mug")
        val coreMatrix = matrixFromRows(listOf(unitVec(dim, 0 to 1f), unitVec(dim, 1 to 1f)), dim)
        val coreIndex = coreLabels.withIndex().associate { it.value to it.index }
        val proposal = DfineProposal(11, "Cup", 0.38f, 0.2f, 0.2f, 0.5f, 0.5f)

        // Core sim 0.12 < 0.130 with dfineScore 0.38 < 0.42 -> dropped
        val weakEmb = FloatArray(dim).apply { this[0] = 0.12f }
        assertNull(
            PhotoVisionPipelineCore.classifyProposal(
                proposal,
                weakEmb,
                coreLabels,
                coreMatrix,
                coreIndex,
                emptyMap(),
                { null },
                dim,
            )
        )

        // Core sim 0.135 >= 0.130 rescues proposal with dfineScore 0.38
        val strongEmb = FloatArray(dim).apply { this[0] = 0.135f }
        val rescued =
            PhotoVisionPipelineCore.classifyProposal(
                proposal,
                strongEmb,
                coreLabels,
                coreMatrix,
                coreIndex,
                emptyMap(),
                { null },
                dim,
            )
        assertNotNull(rescued)
        assertEquals("coffee", rescued!!.label)

        // Hard floor < 0.35 always dropped even with huge core similarity
        val belowHard = proposal.copy(score = 0.34f)
        assertNull(
            PhotoVisionPipelineCore.classifyProposal(
                belowHard,
                FloatArray(dim).apply { this[0] = 0.99f },
                coreLabels,
                coreMatrix,
                coreIndex,
                emptyMap(),
                { null },
                dim,
            )
        )
    }

    @Test
    fun guardrail1PersonSemanticLockRestrictsToHumanRoleNouns() {
        val dim = 8
        val coreLabels = listOf("person", "jacket", "backpack", "chef")
        val coreMatrix =
            matrixFromRows(
                listOf(
                    unitVec(dim, 0 to 1f),
                    unitVec(dim, 1 to 1f),
                    unitVec(dim, 2 to 1f),
                    unitVec(dim, 3 to 1f),
                ),
                dim,
            )
        val coreIndex = coreLabels.withIndex().associate { it.value to it.index }
        val personProposal = DfineProposal(1, "Person", 0.88f, 0.1f, 0.1f, 0.5f, 0.9f)

        // Embedding strongly matches "jacket" (0.25) and weakly "person" (0.115): MUST stay
        // "person"
        val jacketEmb =
            FloatArray(dim).apply {
                this[0] = 0.115f
                this[1] = 0.25f
            }
        val locked =
            PhotoVisionPipelineCore.classifyProposal(
                personProposal,
                jacketEmb,
                coreLabels,
                coreMatrix,
                coreIndex,
                emptyMap(),
                { null },
                dim,
            )
        assertNotNull(locked)
        assertEquals("person", locked!!.label)

        // Embedding strongly matches human role noun "chef" (0.16) beating "person" (0.11) by >=
        // 0.015
        val chefEmb =
            FloatArray(dim).apply {
                this[0] = 0.11f
                this[1] = 0.25f
                this[3] = 0.16f
            }
        val roleRefined =
            PhotoVisionPipelineCore.classifyProposal(
                personProposal,
                chefEmb,
                coreLabels,
                coreMatrix,
                coreIndex,
                emptyMap(),
                { null },
                dim,
            )
        assertNotNull(roleRefined)
        assertEquals("chef", roleRefined!!.label)
    }

    @Test
    fun guardrail4HighConfDfineProtectionVsCoarseClass() {
        val dim = 8
        val coreLabels = listOf("laptop", "tablet", "ramen", "bowl")
        val coreMatrix =
            matrixFromRows(
                listOf(
                    unitVec(dim, 0 to 1f),
                    unitVec(dim, 1 to 1f),
                    unitVec(dim, 2 to 1f),
                    unitVec(dim, 3 to 1f),
                ),
                dim,
            )
        val coreIndex = coreLabels.withIndex().associate { it.value to it.index }

        // Non-coarse Laptop with dfineScore 0.85: tablet=0.125 (< 0.128) -> keeps "laptop"
        val laptop = DfineProposal(74, "Laptop", 0.85f, 0.1f, 0.2f, 0.7f, 0.8f)
        val embWeakOverride =
            FloatArray(dim).apply {
                this[0] = 0.100f
                this[1] = 0.125f
            }
        assertEquals(
            "laptop",
            PhotoVisionPipelineCore.classifyProposal(
                    laptop,
                    embWeakOverride,
                    coreLabels,
                    coreMatrix,
                    coreIndex,
                    emptyMap(),
                    { null },
                    dim,
                )!!
                .label,
        )

        // tablet=0.132 >= 0.128, but laptop=0.122 (margin 0.010 < 0.015) -> keeps "laptop"
        val embSmallMargin =
            FloatArray(dim).apply {
                this[0] = 0.122f
                this[1] = 0.132f
            }
        assertEquals(
            "laptop",
            PhotoVisionPipelineCore.classifyProposal(
                    laptop,
                    embSmallMargin,
                    coreLabels,
                    coreMatrix,
                    coreIndex,
                    emptyMap(),
                    { null },
                    dim,
                )!!
                .label,
        )

        // tablet=0.145 >= 0.128 AND margin 0.025 >= 0.015 -> allows override to "tablet"
        val embStrongOverride =
            FloatArray(dim).apply {
                this[0] = 0.120f
                this[1] = 0.145f
            }
        assertEquals(
            "tablet",
            PhotoVisionPipelineCore.classifyProposal(
                    laptop,
                    embStrongOverride,
                    coreLabels,
                    coreMatrix,
                    coreIndex,
                    emptyMap(),
                    { null },
                    dim,
                )!!
                .label,
        )

        // Coarse "Bowl/Basin" with dfineScore 0.90 accepts "ramen" at 0.105 >= 0.102!
        val bowl = DfineProposal(27, "Bowl/Basin", 0.90f, 0.1f, 0.2f, 0.7f, 0.8f)
        val embCoarse = FloatArray(dim).apply { this[2] = 0.105f }
        val bowlResult =
            PhotoVisionPipelineCore.classifyProposal(
                bowl,
                embCoarse,
                coreLabels,
                coreMatrix,
                coreIndex,
                emptyMap(),
                { null },
                dim,
            )
        assertEquals("ramen", bowlResult!!.label)
    }

    @Test
    fun scopedZoomInUpgradeGatesAndHybridPetRescue() {
        val dim = 8
        val coreLabels = listOf("coffee", "dog", "wolf")
        val coreMatrix =
            matrixFromRows(
                listOf(unitVec(dim, 0 to 1f), unitVec(dim, 1 to 1f), unitVec(dim, 2 to 1f)),
                dim,
            )
        val coreIndex = coreLabels.withIndex().associate { it.value to it.index }
        val coreToSub = mapOf("coffee" to "food", "dog" to "animals_nature")

        val foodPack =
            VisionSubPack(
                name = "food",
                labels = listOf("cappuccino", "espresso"),
                embeddings =
                    matrixFromRows(listOf(unitVec(dim, 3 to 1f), unitVec(dim, 4 to 1f)), dim),
            )
        val animalsPack =
            VisionSubPack(
                name = "animals_nature",
                labels = listOf("golden retriever", "labrador retriever"),
                embeddings =
                    matrixFromRows(listOf(unitVec(dim, 5 to 1f), unitVec(dim, 6 to 1f)), dim),
            )
        val subPacks = mapOf("food" to foodPack, "animals_nature" to animalsPack)

        // 1. Core picks coffee (0.120); cappuccino=0.132 (+0.012 >= 0.008, >= 0.115),
        // espresso=0.124 (gap 0.008 >= 0.004) -> upgrades!
        val cup = DfineProposal(11, "Cup", 0.82f, 0.2f, 0.2f, 0.5f, 0.5f)
        val goodUpgradeEmb =
            FloatArray(dim).apply {
                this[0] = 0.120f
                this[3] = 0.132f
                this[4] = 0.124f
            }
        val upgraded =
            PhotoVisionPipelineCore.classifyProposal(
                cup,
                goodUpgradeEmb,
                coreLabels,
                coreMatrix,
                coreIndex,
                coreToSub,
                { subPacks[it] },
                dim,
            )
        assertEquals("cappuccino", upgraded!!.label)
        assertEquals("food", upgraded.pack)

        // 2. Runner-up margin too tight (0.132 - 0.130 = 0.002 < 0.004) -> falls back to "coffee"
        val tightRunnerUpEmb =
            FloatArray(dim).apply {
                this[0] = 0.120f
                this[3] = 0.132f
                this[4] = 0.130f
            }
        val fallbackRunnerUp =
            PhotoVisionPipelineCore.classifyProposal(
                cup,
                tightRunnerUpEmb,
                coreLabels,
                coreMatrix,
                coreIndex,
                coreToSub,
                { subPacks[it] },
                dim,
            )
        assertEquals("coffee", fallbackRunnerUp!!.label)
        assertEquals("core", fallbackRunnerUp.pack)

        // 3. Sub-pack delta too small (0.126 < 0.120 + 0.008) -> falls back to "coffee"
        val smallDeltaEmb =
            FloatArray(dim).apply {
                this[0] = 0.120f
                this[3] = 0.126f
                this[4] = 0.100f
            }
        assertEquals(
            "coffee",
            PhotoVisionPipelineCore.classifyProposal(
                    cup,
                    smallDeltaEmb,
                    coreLabels,
                    coreMatrix,
                    coreIndex,
                    coreToSub,
                    { subPacks[it] },
                    dim,
                )!!
                .label,
        )

        // 4. Hybrid pet rescue: D-FINE says "Dog" (0.85), Core picked "wolf" (0.120, blocked by
        // high-conf D-FINE protection -> dfine wins!)
        // Hybrid rescue still triggers animals_nature and upgrades to "golden retriever"!
        val dogProposal = DfineProposal(93, "Dog", 0.85f, 0.1f, 0.1f, 0.6f, 0.7f)
        val petRescueEmb =
            FloatArray(dim).apply {
                this[1] = 0.110f // dog core sim
                this[2] = 0.120f // wolf core sim (blocked by high-conf protection)
                this[5] = 0.135f // golden retriever sub-pack sim
                this[6] = 0.120f // labrador runner-up (gap 0.015 >= 0.004)
            }
        val petRescued =
            PhotoVisionPipelineCore.classifyProposal(
                dogProposal,
                petRescueEmb,
                coreLabels,
                coreMatrix,
                coreIndex,
                coreToSub,
                { subPacks[it] },
                dim,
            )
        assertEquals("golden retriever", petRescued!!.label)
        assertEquals("animals_nature", petRescued.pack)
    }

    @Test
    fun deduplicationBackgroundFillerDemotionAndOcrCapping() {
        fun makeClassified(label: String, score: Int, x1: Float): ClassifiedProposal =
            ClassifiedProposal(
                label = label,
                score = score,
                pack = "core",
                source = "siglip2_core",
                similarity = score / 1000f,
                proposal = DfineProposal(1, label, score / 100f, x1, 0.1f, x1 + 0.15f, 0.4f),
            )

        val classified =
            listOf(
                makeClassified("sky", 99, 0.0f),
                makeClassified("wall", 98, 0.1f),
                makeClassified("croissant", 70, 0.2f),
                makeClassified("Croissant", 91, 0.25f), // duplicate, higher score wins
                makeClassified("espresso", 88, 0.3f),
                makeClassified("laptop", 85, 0.4f),
                makeClassified("notebook", 82, 0.5f),
                makeClassified("pen", 79, 0.6f),
                makeClassified("eyeglasses", 76, 0.7f),
                makeClassified("watch", 72, 0.8f),
            )
        val selected = PhotoVisionPipelineCore.selectObjectTags(classified)
        assertEquals(6, selected.size)
        assertEquals(
            listOf("Croissant", "espresso", "laptop", "notebook", "pen", "eyeglasses"),
            selected.map { it.label },
        )
        assertEquals(91, selected.first().score)

        // OCR filtering: drops noise/tiny/single-Latin, keeps single CJK ideograph & caps at 4
        val ocr =
            PhotoVisionPipelineCore.filterOcrCandidates(
                listOf(
                    OcrCandidate("a", 0.1f, 0.1f, 0.2f, 0.2f, 0.99f), // single Latin -> drop
                    OcrCandidate("12:34", 0.1f, 0.1f, 0.3f, 0.2f, 0.99f), // digits/punct -> drop
                    OcrCandidate("!!!", 0.1f, 0.1f, 0.3f, 0.2f, 0.99f), // punct -> drop
                    OcrCandidate("Tiny", 0.1f, 0.1f, 0.11f, 0.11f, 0.99f), // tiny box -> drop
                    OcrCandidate("茶", 0.1f, 0.1f, 0.2f, 0.2f, 0.95f, "Jpan"), // CJK -> keep
                    OcrCandidate("  Boulangerie  ", 0.2f, 0.1f, 0.6f, 0.2f, 0.92f, "Latn"),
                    OcrCandidate("boulangerie", 0.2f, 0.1f, 0.6f, 0.2f, 0.80f, "Latn"), // dup
                    OcrCandidate("Menu", 0.1f, 0.3f, 0.3f, 0.4f, 0.90f, "Latn"),
                    OcrCandidate("Ouvert", 0.1f, 0.5f, 0.3f, 0.6f, 0.88f, "Latn"),
                    OcrCandidate("Paris", 0.1f, 0.7f, 0.3f, 0.8f, 0.82f, "Latn"), // 5th -> capped
                )
            )
        assertEquals(4, ocr.size)
        assertEquals(listOf("茶", "Boulangerie", "Menu", "Ouvert"), ocr.map { it.label })
    }

    @Test
    fun viewportProjectionAndPinCollisionAvoidance() {
        // Landscape 2000x1000 photo inside 1000x2000 portrait viewport -> fitted height 500, top
        // 750..1250
        val fitted = PhotoVisionLayout.fittedImageRect(1000f, 2000f, 2000, 1000)
        assertEquals(0f, fitted.left, 1e-3f)
        assertEquals(750f, fitted.top, 1e-3f)
        assertEquals(1000f, fitted.right, 1e-3f)
        assertEquals(1250f, fitted.bottom, 1e-3f)

        // Unzoomed center anchor (500, 500) -> (500, 1000)
        val baseTransform = PhotoViewportTransform(1000f, 2000f, 2000, 1000)
        val center = PhotoVisionLayout.mapPoint(500, 500, baseTransform)
        assertEquals(500f, center.x, 1e-3f)
        assertEquals(1000f, center.y, 1e-3f)

        // Double-tap zoom 2.5x centered on tap (250, 875) keeps (250, 875) invariant!
        val tapX = 250f // normX = 250
        val tapY = 875f // normY = 250 in 750..1250
        val zoom = 2.5f
        val zoomed =
            baseTransform.copy(
                scale = zoom,
                offsetX = (500f - tapX) * (zoom - 1f),
                offsetY = (1000f - tapY) * (zoom - 1f),
            )
        val mapped = PhotoVisionLayout.mapPoint(250, 250, zoomed)
        assertEquals(tapX, mapped.x, 1e-2f)
        assertEquals(tapY, mapped.y, 1e-2f)

        // Collision avoidance with 4 tightly clustered pills + 1 isolated pill near safe center
        val safe = ViewportRect(24f, 120f, 976f, 1800f)
        val pins =
            listOf(
                PinLayoutInput("p0", 500f, 900f, 180f, 44f, priority = 90),
                PinLayoutInput("p1", 500f, 900f, 180f, 44f, priority = 85),
                PinLayoutInput("p2", 510f, 905f, 170f, 44f, priority = 80),
                PinLayoutInput("p3", 10f, 90f, 180f, 44f, priority = 70), // outside safe top-left
                PinLayoutInput("p4", 820f, 1400f, 140f, 44f, priority = 60), // isolated
            )
        val resolved = PhotoVisionLayout.resolvePinLayout(pins, safe, spacing = 10f)
        assertEquals(pins.size, resolved.size)

        // Every pin strictly inside safeBounds
        for (pin in resolved) {
            assertTrue("${pin.id} left=${pin.left} < ${safe.left}", pin.left >= safe.left - 0.5f)
            assertTrue(
                "${pin.id} right=${pin.right} > ${safe.right}",
                pin.right <= safe.right + 0.5f,
            )
            assertTrue("${pin.id} top=${pin.top} < ${safe.top}", pin.top >= safe.top - 0.5f)
            assertTrue(
                "${pin.id} bottom=${pin.bottom} > ${safe.bottom}",
                pin.bottom <= safe.bottom + 0.5f,
            )
        }
        // Zero pairwise overlaps
        for (i in resolved.indices) {
            for (j in (i + 1) until resolved.size) {
                val a = resolved[i]
                val b = resolved[j]
                val overlapX = (a.width + b.width) * 0.5f + 9f - abs(a.centerX - b.centerX)
                val overlapY = (a.height + b.height) * 0.5f + 9f - abs(a.centerY - b.centerY)
                assertFalse(
                    "Pins ${a.id} and ${b.id} overlap (ox=$overlapX, oy=$overlapY)",
                    overlapX > 0f && overlapY > 0f,
                )
            }
        }
        // Out-of-bounds pin was nudged; isolated pin was NOT nudged
        assertTrue(resolved.first { it.id == "p3" }.nudged)
        assertFalse(resolved.first { it.id == "p4" }.nudged)
    }

    @Test
    fun offscreenZoomedOutPinsDoNotRepelVisibleEdgePins() {
        val safe = ViewportRect(24f, 120f, 976f, 1800f)
        val visibleEdgePin = PinLayoutInput("visible", 110f, 300f, 160f, 48f, priority = 70)
        // Multiple high-priority pins panned far off the left edge while zoomed in.
        val ghost1 = PinLayoutInput("ghost-1", -420f, 300f, 160f, 48f, priority = 99)
        val ghost2 = PinLayoutInput("ghost-2", -250f, 305f, 160f, 48f, priority = 95)

        val resolved =
            PhotoVisionLayout.resolvePinLayout(
                items = listOf(ghost1, ghost2, visibleEdgePin),
                safeBounds = safe,
                spacing = 10f,
                excludeOffscreen = true,
                offscreenMargin = 64f,
            )
        assertEquals(listOf("visible"), resolved.map { it.id })
        val placed = resolved.single()
        assertEquals(110f, placed.centerX, 1e-3f)
        assertEquals(300f, placed.centerY, 1e-3f)
        assertFalse(placed.nudged)
    }

    @Test
    fun personLockIncludesCoreHumanRoleNouns() {
        for (noun in listOf("boy", "girl", "elderly person", "vendor", "skateboarder")) {
            assertTrue(
                "Expected $noun in HUMAN_ROLE_NOUNS",
                noun in PhotoVisionPipelineCore.HUMAN_ROLE_NOUNS,
            )
        }
    }
}
