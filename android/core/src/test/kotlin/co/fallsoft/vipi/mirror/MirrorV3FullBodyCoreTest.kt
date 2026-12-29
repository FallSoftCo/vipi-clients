package co.fallsoft.vipi.mirror

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Mirror v3 full-body per-species-fitted pack integrity, SHA-256 pinning, gzip size budget
 * (`<= 80 KiB`), `speciesFits` resolution & missing-override fallback, per-species `bonePivots`
 * forward kinematics, full-body `walking_stroll` / clip animations, and `portrait` vs `full_body`
 * framing against shared golden fixture `qa/protocol/mirror/mirror-v3-fullbody-vectors.json`.
 */
class MirrorV3FullBodyCoreTest {
    private val vectors: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/mirror/mirror-v3-fullbody-vectors.json"),
                File("../qa/protocol/mirror/mirror-v3-fullbody-vectors.json"),
                File("qa/protocol/mirror/mirror-v3-fullbody-vectors.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/mirror/mirror-v3-fullbody-vectors.json")
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun CollabJsonValue.Obj.obj(k: String): CollabJsonValue.Obj =
        entries[k] as CollabJsonValue.Obj

    private fun CollabJsonValue.Obj.arr(k: String): List<CollabJsonValue> =
        (entries[k] as CollabJsonValue.Arr).items

    private fun CollabJsonValue.Obj.str(k: String): String =
        (entries[k] as CollabJsonValue.Str).value

    private fun CollabJsonValue.Obj.long(k: String): Long =
        requireNotNull(entries[k]?.asLongOrNull()) { "Missing long '$k'" }

    private fun CollabJsonValue.Obj.dbl(k: String): Double =
        when (val v = entries[k]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing double '$k'")
        }

    @Test
    fun corePackV3AuditIntegrityAndTamperRejectionMatch() {
        val audit = vectors.obj("pack_audit")
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        assertEquals(audit.long("species_count").toInt(), cat.species.size)
        assertEquals(
            audit.arr("species_ids").map { it.asStringOrNull()!! },
            cat.species.keys.sorted(),
        )
        assertEquals(audit.long("part_count").toInt(), cat.parts.size)
        assertEquals(audit.long("clip_count").toInt(), cat.clips.size)
        assertEquals(audit.long("bone_count").toInt(), cat.skeleton.size)
        assertTrue(audit.long("gzip_bytes") <= audit.long("max_gzip_bytes"))
        assertEquals(audit.str("canonical_json_sha256"), MirrorPolicy.CORE_PACK_V3_SHA256)

        // Tamper / wrong SHA-256 must fail closed!
        val rawGz =
            requireNotNull(
                    MirrorV3CatalogCodec::class
                        .java
                        .getResourceAsStream("/mirror/core-pack-v3.json.gz")
                ) {
                    "Missing /mirror/core-pack-v3.json.gz resource"
                }
                .use { it.readBytes() }
        assertTrue(rawGz.size <= MirrorPolicy.MAX_STARTER_V3_GZIP_BYTES)
        val rawJson = MirrorV3CatalogCodec.gunzipUtf8(rawGz)
        assertNotNull(
            MirrorV3CatalogCodec.decodeCatalogJson(rawJson, MirrorPolicy.CORE_PACK_V3_SHA256)
        )
        assertNull(MirrorV3CatalogCodec.decodeCatalogJson(rawJson, "0".repeat(64)))
        assertNull(
            MirrorV3CatalogCodec.decodeCatalogJson(
                rawJson.replace("\"red_fox\"", "\"tampered_fox\""),
                MirrorPolicy.CORE_PACK_V3_SHA256,
            )
        )
    }

    @Test
    fun allFullBodySpeciesCompileAndPassGoldenAnimationVectors() {
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        val cases = vectors.arr("animation_cases")
        assertTrue(cases.size >= 10)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val sid = c.str("species_id")
            val cid = c.str("clip_id")
            val tMs = c.long("time_ms")
            val scene =
                MirrorLayerGraph.compileScene(
                    identity = MirrorIdentityDescriptor(revision = 1L, speciesId = sid),
                    catalog = cat,
                    activeClips = listOf(MirrorActiveClipInstance(clipId = cid)),
                    timeMs = tMs,
                    reduceMotion = false,
                    framing = MirrorFraming.FULL_BODY,
                )
            assertTrue("scene.valid '$name': ${scene.errorReason}", scene.valid)
            assertEquals("framing '$name'", MirrorFraming.FULL_BODY, scene.framing)
            assertEquals("vbW '$name'", 256.0, scene.viewBoxWidth, 0.0)
            assertEquals("vbH '$name'", 340.0, scene.viewBoxHeight, 0.0)

            val expectedBones = c.obj("expected_bones")
            for ((bid, rawMat) in expectedBones.entries) {
                val bone = requireNotNull(scene.rig.bones[bid]) { "Missing bone $bid in $name" }
                val exp =
                    (rawMat as CollabJsonValue.Arr).items.map {
                        (it as? CollabJsonValue.DoubleNum)?.value ?: it.asLongOrNull()!!.toDouble()
                    }
                val wt = bone.worldTransform
                val act = listOf(wt.a, wt.b, wt.c, wt.d, wt.tx, wt.ty)
                for (i in 0 until 6) {
                    assertEquals("mat[$i] bone=$bid '$name'", exp[i], act[i], 1e-4)
                }
            }
            val expOverrides =
                c.obj("expected_slot_overrides").entries.mapValues { it.value.asStringOrNull()!! }
            assertEquals("overrides '$name'", expOverrides, scene.rig.slotPartOverrides)
        }
    }

    @Test
    fun speciesFitsHiddenSlotsAndMissingOverrideFallbackMatchVectors() {
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        val fullWardrobe =
            mapOf(
                "headwear" to "beanie_knit",
                "glasses" to "glasses_round",
                "scarf" to "scarf_knit",
                "outfit_base" to "hoodie_cozy",
                "outfit_outer" to "trench_editorial",
                "bottoms" to "jeans_cuffed",
                "shoes" to "sneakers_canvas",
                "prop_hand" to "coffee_cup",
            )
        for (raw in vectors.arr("species_fit_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val sid = c.str("species_id")
            val scene =
                MirrorLayerGraph.compileScene(
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = sid,
                            parts = fullWardrobe,
                        ),
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                )
            assertTrue("valid '$name': ${scene.errorReason}", scene.valid)
            assertEquals(
                "fitSlots '$name'",
                c.arr("expected_fit_slots").map { it.asStringOrNull()!! },
                scene.appliedSpeciesFitSlots.keys.sorted(),
            )
            val hiddenSlots = c.arr("expected_hidden_slots").map { it.asStringOrNull()!! }
            for (hs in hiddenSlots) {
                assertFalse(
                    "hidden slot $hs should not render in $name",
                    scene.layers.any { it.slot == hs },
                )
            }
            assertEquals(
                "layerCount '$name'",
                c.long("expected_layer_count").toInt(),
                scene.layers.size,
            )
            assertEquals(
                "cropY '$name'",
                c.dbl("expected_portrait_crop_y"),
                requireNotNull(scene.portraitCrop).centerY,
                1e-6,
            )
            assertEquals(
                "cropSize '$name'",
                c.dbl("expected_portrait_crop_size"),
                requireNotNull(scene.portraitCrop).size,
                1e-6,
            )
        }

        // Portrait framing must resolve 256×256 while preserving portraitCrop metadata!
        val portraitScene =
            MirrorLayerGraph.compileScene(
                identity = MirrorIdentityDescriptor(revision = 1L, speciesId = "red_fox"),
                catalog = cat,
                framing = MirrorFraming.PORTRAIT,
            )
        assertTrue(portraitScene.valid)
        assertEquals(MirrorFraming.PORTRAIT, portraitScene.framing)
        assertEquals(256.0, portraitScene.viewBoxWidth, 0.0)
        assertEquals(256.0, portraitScene.viewBoxHeight, 0.0)
        assertNotNull(portraitScene.portraitCrop)

        // Missing speciesFit override falls back cleanly to part.paths!
        val fallbackPart =
            MirrorPartDefinition(
                partId = "test_shared_hat",
                name = "Shared Hat",
                slot = "headwear",
                boneId = "headwear",
                paths =
                    listOf(
                        MirrorVectorPrimitive(
                            d = "M 100 60 L 156 60 L 128 30 Z",
                            fillRole = "accent_primary",
                        )
                    ),
                speciesFits =
                    mapOf(
                        "grizzly_bear" to
                            MirrorSpeciesFit(
                                paths =
                                    listOf(
                                        MirrorVectorPrimitive(
                                            d = "M 92 60 L 164 60 L 128 24 Z",
                                            fillRole = "accent_secondary",
                                        )
                                    )
                            )
                    ),
            )
        val extCat = cat.copy(parts = cat.parts + (fallbackPart.partId to fallbackPart))
        val foxFb =
            MirrorLayerGraph.compileScene(
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "red_fox",
                        parts = mapOf("headwear" to "test_shared_hat"),
                    ),
                catalog = extCat,
                framing = MirrorFraming.FULL_BODY,
            )
        assertTrue(foxFb.valid)
        assertFalse("red_fox has no fit override", "headwear" in foxFb.appliedSpeciesFitSlots)
        val bearFit =
            MirrorLayerGraph.compileScene(
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "grizzly_bear",
                        parts = mapOf("headwear" to "test_shared_hat"),
                    ),
                catalog = extCat,
                framing = MirrorFraming.FULL_BODY,
            )
        assertTrue(bearFit.valid)
        assertEquals("grizzly_bear", bearFit.appliedSpeciesFitSlots["headwear"])

        // Per-species zOffset override must shift compiled effectiveZ with true 3D ear occlusion
        // (red_fox beanie_knit: -88 -> 62 behind ears_front on FRONT, 150 on BACK; bucket_hat: +3
        // -> 153).
        val foxBeanie =
            MirrorLayerGraph.compileScene(
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "red_fox",
                        parts = mapOf("headwear" to "beanie_knit"),
                    ),
                catalog = cat,
                framing = MirrorFraming.FULL_BODY,
            )
        assertEquals(62, foxBeanie.layers.first { it.slot == "headwear" }.effectiveZ)
        val foxBeanieBack =
            MirrorLayerGraph.compileScene(
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "red_fox",
                        parts = mapOf("headwear" to "beanie_knit"),
                    ),
                catalog = cat,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.BACK,
            )
        assertEquals(150, foxBeanieBack.layers.first { it.slot == "headwear" }.effectiveZ)
        val foxBucket =
            MirrorLayerGraph.compileScene(
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "red_fox",
                        parts = mapOf("headwear" to "bucket_hat"),
                    ),
                catalog = cat,
                framing = MirrorFraming.FULL_BODY,
            )
        assertEquals(153, foxBucket.layers.first { it.slot == "headwear" }.effectiveZ)

        // Pre-baked pose anti-ghosting: wave_hi MUST suppress static arm_r trench sleeve
        // sub-layers!
        val waveScene =
            MirrorLayerGraph.compileScene(
                identity = MirrorIdentityDescriptor(revision = 1L, speciesId = "red_fox"),
                catalog = cat,
                activeClips = listOf(MirrorActiveClipInstance(clipId = "wave_hi")),
                timeMs = 250L,
                framing = MirrorFraming.FULL_BODY,
            )
        assertTrue(waveScene.valid)
        assertTrue(waveScene.layers.any { it.partId == "pose_wave_1" })
        assertFalse(waveScene.layers.any { it.boneId == "arm_r" })

        // Pre-baked 8-frame walk cycle: stride_4 (500ms) MUST hide static legs/shoes and render
        // pose_stride_4!
        val walkScene =
            MirrorLayerGraph.compileScene(
                identity = MirrorIdentityDescriptor(revision = 1L, speciesId = "red_fox"),
                catalog = cat,
                activeClips = listOf(MirrorActiveClipInstance(clipId = "walking_stroll")),
                timeMs = 500L,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.THREE_QUARTER_RIGHT,
            )
        assertTrue(walkScene.valid)
        assertEquals(MirrorViewAngle.THREE_QUARTER_RIGHT, walkScene.resolvedViewAngle)
        assertFalse(walkScene.mirrorHorizontal)
        assertTrue(walkScene.layers.any { it.partId == "pose_stride_4" })
        assertFalse(walkScene.layers.any { it.slot == "shoes" || it.slot == "bottoms" })

        // All 10 Mirror v3.2 editorial expressions must compile cleanly on mammal, bird & frog!
        val exprIds = vectors.arr("expression_ids").map { it.asStringOrNull()!! }
        assertEquals(10, exprIds.size)
        for (eid in exprIds) {
            val expr = requireNotNull(MirrorExpression.fromWireName(eid))
            for (sid in listOf("red_fox", "capybara", "barn_owl", "tree_frog")) {
                val sc =
                    MirrorLayerGraph.compileScene(
                        identity =
                            MirrorIdentityDescriptor(
                                revision = 1L,
                                speciesId = sid,
                                parts = expr.slotOverrides(),
                            ),
                        catalog = cat,
                        framing = MirrorFraming.PORTRAIT,
                    )
                assertTrue("expr $eid on $sid: ${sc.errorReason}", sc.valid)
                assertTrue(sc.layers.any { it.partId == "expr_eyes_$eid" })
                assertTrue(sc.layers.any { it.partId == "expr_brows_$eid" })
            }
        }

        // Celebrate pose must swap in front-facing pose_celebrate_legs!
        val celebrateScene =
            MirrorLayerGraph.compileScene(
                identity = MirrorIdentityDescriptor(revision = 1L, speciesId = "red_panda"),
                catalog = cat,
                activeClips = listOf(MirrorActiveClipInstance(clipId = "celebrate")),
                timeMs = 260L,
                framing = MirrorFraming.FULL_BODY,
            )
        assertTrue(celebrateScene.valid)
        assertTrue(celebrateScene.layers.any { it.partId == "pose_celebrate_legs" })
        assertFalse(celebrateScene.layers.any { it.slot == "shoes" || it.slot == "bottoms" })
    }

    @Test
    fun viewAngleTurnaroundMirrorAndFallbackMatchVectors() {
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        val cases = vectors.arr("view_angle_cases")
        assertTrue(cases.size >= 8)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val sid = c.str("species_id")
            val angle =
                requireNotNull(MirrorViewAngle.fromWireName(c.str("view_angle"))) {
                    "Unknown viewAngle in $name"
                }
            val expectedResolved =
                requireNotNull(MirrorViewAngle.fromWireName(c.str("expected_resolved_angle")))
            val expectedMirror = c.entries["expected_mirror_horizontal"]?.asBoolOrNull() ?: false
            val expectedFallback = c.entries["expected_used_fallback"]?.asBoolOrNull() ?: false
            val scene =
                MirrorLayerGraph.compileScene(
                    identity = MirrorIdentityDescriptor(revision = 1L, speciesId = sid),
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = angle,
                )
            assertTrue("valid '$name': ${scene.errorReason}", scene.valid)
            assertEquals("angle '$name'", angle, scene.viewAngle)
            assertEquals("resolved '$name'", expectedResolved, scene.resolvedViewAngle)
            assertEquals("mirror '$name'", expectedMirror, scene.mirrorHorizontal)
            assertEquals("fallback '$name'", expectedFallback, scene.usedAngleFallback)
            assertEquals(
                "head '$name'",
                c.str("expected_head_part_id"),
                scene.layers.first { it.slot == "head" }.partId,
            )
            val expBottoms = c.entries["expected_bottoms_part_id"]?.asStringOrNull()
            if (expBottoms != null) {
                assertEquals(
                    "bottoms '$name'",
                    expBottoms,
                    scene.layers.first { it.slot == "bottoms" }.partId,
                )
            }
        }
        // Explicitly assert missing-angle fallback invariant even when all 36 prod species carry
        // all 5 angles.
        val foxSpec = requireNotNull(cat.species["red_fox"])
        val strippedCat =
            cat.copy(
                species =
                    cat.species +
                        (foxSpec.speciesId to foxSpec.copy(defaultPartsByAngle = emptyMap()))
            )
        val fbScene =
            MirrorLayerGraph.compileScene(
                identity = MirrorIdentityDescriptor(revision = 1L, speciesId = foxSpec.speciesId),
                catalog = strippedCat,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.PROFILE_RIGHT,
            )
        assertTrue(fbScene.valid)
        assertEquals(MirrorViewAngle.FRONT, fbScene.resolvedViewAngle)
        assertTrue("Expected usedAngleFallback when angle map is absent", fbScene.usedAngleFallback)
    }

    @Test
    fun v4FamilyTaxonomyAndBiomeOutfitsCompileAcrossAll36Species() {
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        assertEquals(36, cat.species.size)
        for (raw in vectors.arr("v4_species_family_checks")) {
            val c = raw as CollabJsonValue.Obj
            val sid = c.str("species_id")
            val expFam = requireNotNull(MirrorSpeciesFamily.fromWireName(c.str("expected_family")))
            val sp = requireNotNull(cat.species[sid]) { "Missing species $sid" }
            assertEquals("family $sid", expFam, sp.family)
            for (angle in
                listOf(
                    MirrorViewAngle.FRONT,
                    MirrorViewAngle.THREE_QUARTER_RIGHT,
                    MirrorViewAngle.BACK,
                )) {
                val sc =
                    MirrorLayerGraph.compileScene(
                        identity = MirrorIdentityDescriptor(revision = 1L, speciesId = sid),
                        catalog = cat,
                        framing = MirrorFraming.FULL_BODY,
                        viewAngle = angle,
                    )
                assertTrue("compile $sid@$angle: ${sc.errorReason}", sc.valid)
            }
        }
        for (raw in vectors.arr("v4_biome_part_checks")) {
            val c = raw as CollabJsonValue.Obj
            val pid = c.str("part_id")
            val expBiome = requireNotNull(MirrorOutfitBiome.fromWireName(c.str("expected_biome")))
            val part = requireNotNull(cat.parts[pid]) { "Missing part $pid" }
            assertEquals("biome $pid", expBiome, part.biome)
        }
        // Check family totals match golden fixture
        val famCounts = vectors.obj("family_counts")
        for ((fk, fv) in famCounts.entries) {
            val fam = requireNotNull(MirrorSpeciesFamily.fromWireName(fk))
            assertEquals(
                "count $fk",
                fv.asLongOrNull()!!.toInt(),
                cat.species.values.count { it.family == fam },
            )
        }
    }

    @Test
    fun perAngleGlassesFitsResolveAcrossAllTurnaroundAnglesAndHideOnBack() {
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        for ((sid, gid) in listOf("red_fox" to "cat_eye_glasses", "t_rex" to "glasses_round")) {
            val front =
                MirrorLayerGraph.compileScene(
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = sid,
                            parts = mapOf("glasses" to gid),
                        ),
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = MirrorViewAngle.FRONT,
                )
            val qRight =
                MirrorLayerGraph.compileScene(
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = sid,
                            parts = mapOf("glasses" to gid),
                        ),
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = MirrorViewAngle.THREE_QUARTER_RIGHT,
                )
            val qLeft =
                MirrorLayerGraph.compileScene(
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = sid,
                            parts = mapOf("glasses" to gid),
                        ),
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = MirrorViewAngle.THREE_QUARTER_LEFT,
                )
            val profile =
                MirrorLayerGraph.compileScene(
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = sid,
                            parts = mapOf("glasses" to gid),
                        ),
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = MirrorViewAngle.PROFILE_RIGHT,
                )
            val back =
                MirrorLayerGraph.compileScene(
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = sid,
                            parts = mapOf("glasses" to gid),
                        ),
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = MirrorViewAngle.BACK,
                )
            assertTrue(front.valid && qRight.valid && qLeft.valid && profile.valid && back.valid)
            val fCmds = front.layers.first { it.slot == "glasses" }.primitives.map { it.commands }
            val qCmds = qRight.layers.first { it.slot == "glasses" }.primitives.map { it.commands }
            val lCmds = qLeft.layers.first { it.slot == "glasses" }.primitives.map { it.commands }
            val pCmds = profile.layers.first { it.slot == "glasses" }.primitives.map { it.commands }
            assertNotEquals("3/4 R must use angle-specific glasses for $sid/$gid", fCmds, qCmds)
            assertEquals("3/4 L must mirror 3/4 R glasses fit", qCmds, lCmds)
            assertTrue("3/4 L must mirror horizontally", qLeft.mirrorHorizontal)
            assertTrue(
                "Profile must use single-lens fit ($sid/$gid)",
                pCmds.size < fCmds.size,
            )
            assertTrue(
                "Back must hide glasses ($sid/$gid)",
                back.layers.none { it.slot == "glasses" },
            )
        }
    }

    @Test
    fun multiAngleWardrobePartsAndBackRigSuppression() {
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        val equipped =
            MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = "red_fox",
                parts =
                    mapOf(
                        "outfit_outer" to "trench_editorial",
                        "headwear" to "beret_guava",
                        "scarf" to "scarf_knit",
                        "shoes" to "hiking_boots",
                        "prop_hand" to "open_book",
                    ),
            )
        val idle = listOf(MirrorActiveClipInstance(clipId = "idle_breathe", startTimeMs = 0L))
        val front =
            MirrorLayerGraph.compileScene(
                equipped,
                catalog = cat,
                activeClips = idle,
                timeMs = 0L,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.FRONT,
            )
        val qRight =
            MirrorLayerGraph.compileScene(
                equipped,
                catalog = cat,
                activeClips = idle,
                timeMs = 0L,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.THREE_QUARTER_RIGHT,
            )
        val qLeft =
            MirrorLayerGraph.compileScene(
                equipped,
                catalog = cat,
                activeClips = idle,
                timeMs = 0L,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.THREE_QUARTER_LEFT,
            )
        val prof =
            MirrorLayerGraph.compileScene(
                equipped,
                catalog = cat,
                activeClips = idle,
                timeMs = 0L,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.PROFILE_RIGHT,
            )
        val back =
            MirrorLayerGraph.compileScene(
                equipped,
                catalog = cat,
                activeClips = idle,
                timeMs = 0L,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.BACK,
            )
        assertTrue(front.valid && qRight.valid && qLeft.valid && prof.valid && back.valid)
        assertEquals("trench_editorial", front.layers.first { it.slot == "outfit_outer" }.partId)
        assertEquals(
            "trench_editorial__3q",
            qRight.layers.first { it.slot == "outfit_outer" }.partId,
        )
        assertEquals(
            "trench_editorial__3q",
            qLeft.layers.first { it.slot == "outfit_outer" }.partId,
        )
        assertTrue(qLeft.mirrorHorizontal)
        assertEquals(
            "trench_editorial__prof",
            prof.layers.first { it.slot == "outfit_outer" }.partId,
        )
        assertEquals(
            "trench_editorial__back",
            back.layers.first { it.slot == "outfit_outer" }.partId,
        )
        assertEquals("beret_guava__3q", qRight.layers.first { it.slot == "headwear" }.partId)
        assertEquals("hiking_boots__prof", prof.layers.first { it.slot == "shoes" }.partId)
        assertEquals("scarf_knit__back", back.layers.first { it.slot == "scarf" }.partId)
        assertTrue(
            "open_book must hide on BACK",
            back.layers.none { it.slot == "prop_hand" },
        )
        assertTrue(
            "idle_breathe must NOT inject eyes onto BACK",
            back.layers.none { it.slot == "eyes" },
        )
        assertEquals(
            "idle_breathe must keep sculpted 3/4 eyes on THREE_QUARTER_RIGHT",
            "eyes_red_fox_3q",
            qRight.layers.first { it.slot == "eyes" }.partId,
        )
    }

    @Test
    fun profileLeftResolvesToProfileRightAndMirrorsHorizontallyAcrossAll36Species() {
        val cat = MirrorV3CatalogCodec.CORE_PACK_V3
        assertEquals(36, cat.species.size)
        assertEquals(
            MirrorViewAngle.PROFILE_LEFT,
            MirrorViewAngle.fromWireName("profile_left"),
        )
        assertTrue(MirrorViewAngle.PROFILE_LEFT.isMirroredHorizontal)
        assertTrue(MirrorViewAngle.THREE_QUARTER_LEFT.isMirroredHorizontal)
        assertFalse(MirrorViewAngle.PROFILE_RIGHT.isMirroredHorizontal)
        assertEquals(MirrorViewAngle.PROFILE_RIGHT, MirrorViewAngle.PROFILE_LEFT.effectiveAngle())
        assertEquals(
            MirrorViewAngle.THREE_QUARTER_RIGHT,
            MirrorViewAngle.THREE_QUARTER_LEFT.effectiveAngle(),
        )

        for (sid in cat.species.keys.sorted()) {
            val identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = sid,
                    parts =
                        mapOf(
                            "outfit_outer" to "trench_editorial",
                            "shoes" to "hiking_boots",
                            "glasses" to "glasses_round",
                        ),
                )
            val profRight =
                MirrorLayerGraph.compileScene(
                    identity = identity,
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = MirrorViewAngle.PROFILE_RIGHT,
                )
            val profLeft =
                MirrorLayerGraph.compileScene(
                    identity = identity,
                    catalog = cat,
                    framing = MirrorFraming.FULL_BODY,
                    viewAngle = MirrorViewAngle.PROFILE_LEFT,
                )
            assertTrue("PROFILE_RIGHT failed for $sid: ${profRight.errorReason}", profRight.valid)
            assertTrue("PROFILE_LEFT failed for $sid: ${profLeft.errorReason}", profLeft.valid)
            assertEquals(MirrorViewAngle.PROFILE_LEFT, profLeft.viewAngle)
            assertEquals(
                "PROFILE_LEFT must resolve to PROFILE_RIGHT for $sid",
                MirrorViewAngle.PROFILE_RIGHT,
                profLeft.resolvedViewAngle,
            )
            assertTrue(
                "PROFILE_LEFT must mirror horizontally for $sid",
                profLeft.mirrorHorizontal,
            )
            assertFalse(
                "PROFILE_LEFT must not fall back to FRONT for $sid",
                profLeft.usedAngleFallback,
            )
            assertEquals(
                "trench_editorial__prof",
                profLeft.layers.first { it.slot == "outfit_outer" }.partId,
            )
            assertEquals(
                profRight.layers.firstOrNull { it.slot == "shoes" }?.partId,
                profLeft.layers.firstOrNull { it.slot == "shoes" }?.partId,
            )
            if (sid !in setOf("emperor_penguin", "octopus", "tree_frog")) {
                assertEquals(
                    "hiking_boots__prof",
                    profLeft.layers.first { it.slot == "shoes" }.partId,
                )
            }
            val rGlasses =
                profRight.layers.first { it.slot == "glasses" }.primitives.map { it.commands }
            val lGlasses =
                profLeft.layers.first { it.slot == "glasses" }.primitives.map { it.commands }
            assertEquals(
                "PROFILE_LEFT must share @profile_right glasses fit for $sid",
                rGlasses,
                lGlasses,
            )
            // Verify all 6 turnaround angles compile cleanly across all 36/36 species.
            for (angle in MirrorViewAngle.entries) {
                val sc =
                    MirrorLayerGraph.compileScene(
                        identity = identity,
                        catalog = cat,
                        framing = MirrorFraming.FULL_BODY,
                        viewAngle = angle,
                    )
                assertTrue("$sid @ $angle failed: ${sc.errorReason}", sc.valid)
            }
        }
    }
}
