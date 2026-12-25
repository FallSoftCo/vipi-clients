package co.fallsoft.vipi.mirror

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies `qa/protocol/mirror-avatar-vectors-v1.json` (`>= 80` shared cross-platform golden
 * vectors asserted identically by Apple Silicon Swift 6.2 `MirrorAvatarVectorTests`), starter
 * humanoid-animal pack `< 40 KB` gzip budget & `r <= 104` safe-zone geometry, and edge branches.
 */
class MirrorAvatarVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/mirror-avatar-vectors-v1.json"),
                File("../qa/protocol/mirror-avatar-vectors-v1.json"),
                File("qa/protocol/mirror-avatar-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/mirror-avatar-vectors-v1.json")
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun CollabJsonValue.Obj.str(k: String): String =
        (entries[k] as CollabJsonValue.Str).value

    private fun CollabJsonValue.Obj.optStr(k: String): String? =
        (entries[k] as? CollabJsonValue.Str)?.value

    private fun CollabJsonValue.Obj.long(k: String): Long =
        requireNotNull(entries[k]?.asLongOrNull()) { "Missing long '$k'" }

    private fun CollabJsonValue.Obj.optLong(k: String): Long? = entries[k]?.asLongOrNull()

    private fun CollabJsonValue.Obj.bool(k: String): Boolean =
        (entries[k] as CollabJsonValue.Bool).value

    private fun CollabJsonValue.Obj.double(k: String): Double =
        when (val v = entries[k]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing double '$k'")
        }

    private fun CollabJsonValue.Obj.arr(k: String): List<CollabJsonValue> =
        (entries[k] as CollabJsonValue.Arr).items

    private fun CollabJsonValue.Obj.obj(k: String): CollabJsonValue.Obj =
        entries[k] as CollabJsonValue.Obj

    private fun commandToWireTuple(cmd: MirrorPathCommand): Pair<String, List<Double>> =
        when (cmd) {
            is MirrorPathCommand.MoveTo -> "M" to listOf(cmd.x, cmd.y)
            is MirrorPathCommand.LineTo -> "L" to listOf(cmd.x, cmd.y)
            is MirrorPathCommand.QuadTo -> "Q" to listOf(cmd.x1, cmd.y1, cmd.x, cmd.y)
            is MirrorPathCommand.CubicTo ->
                "C" to listOf(cmd.x1, cmd.y1, cmd.x2, cmd.y2, cmd.x, cmd.y)
            MirrorPathCommand.Close -> "Z" to emptyList()
        }

    private fun parseActiveClips(arr: List<CollabJsonValue>): List<MirrorActiveClipInstance> =
        arr.map { item ->
            val m = item as CollabJsonValue.Obj
            MirrorActiveClipInstance(
                clipId = m.str("clip_id"),
                startTimeMs = m.optLong("start_ms") ?: 0L,
                weight =
                    if (
                        m.entries["weight"] != null && m.entries["weight"] != CollabJsonValue.Null
                    ) {
                        m.double("weight")
                    } else {
                        1.0
                    },
                layerOverride = m.optLong("layer_override")?.toInt(),
                priorityOverride = m.optLong("priority_override")?.toInt(),
                holdEndFrame = (m.entries["hold_end"] as? CollabJsonValue.Bool)?.value ?: false,
            )
        }

    @Test
    fun goldenVectorCountConstantsAndStarterPackAuditMatch() {
        val declaredTotal = root.long("total_vector_count").toInt()
        assertTrue("Expected >= 80 golden vectors, found $declaredTotal", declaredTotal >= 80)

        val sections =
            listOf(
                "path_sandbox_cases",
                "layer_graph_cases",
                "surface_mode_cases",
                "bone_kinematics_cases",
                "animation_rig_cases",
                "pack_envelope_cases",
                "compact_wire_cases",
                "hygiene_cases",
            )
        assertEquals(declaredTotal, sections.sumOf { root.arr(it).size })

        val c = root.obj("constants")
        assertEquals(c.long("schema_version").toInt(), MirrorPolicy.SCHEMA_VERSION)
        assertEquals(c.str("pack_format_id"), MirrorPolicy.PACK_FORMAT_ID)
        assertEquals(c.str("pack_mime_type"), MirrorPolicy.PACK_MIME_TYPE)
        assertEquals(c.str("pack_file_extension"), MirrorPolicy.PACK_FILE_EXTENSION)
        assertEquals(c.str("pack_uti"), MirrorPolicy.PACK_UTI)
        assertEquals(c.double("viewbox_size"), MirrorPolicy.VIEWBOX_SIZE, 0.0)
        assertEquals(c.double("safe_portrait_radius"), MirrorPolicy.SAFE_PORTRAIT_RADIUS, 0.0)
        assertEquals(c.double("outer_mask_radius"), MirrorPolicy.OUTER_MASK_RADIUS, 0.0)
        assertEquals(c.double("min_coordinate"), MirrorPolicy.MIN_COORDINATE, 0.0)
        assertEquals(c.double("max_coordinate"), MirrorPolicy.MAX_COORDINATE, 0.0)
        assertEquals(c.long("max_part_bytes").toInt(), MirrorPolicy.MAX_PART_BYTES)
        assertEquals(c.long("max_paths_per_part").toInt(), MirrorPolicy.MAX_PATHS_PER_PART)
        assertEquals(c.long("max_commands_per_part").toInt(), MirrorPolicy.MAX_COMMANDS_PER_PART)
        assertEquals(c.long("max_bone_depth").toInt(), MirrorPolicy.MAX_BONE_DEPTH)
        assertEquals(c.long("max_parts_per_pack").toInt(), MirrorPolicy.MAX_PARTS_PER_PACK)
        assertEquals(c.long("max_pack_bytes").toInt(), MirrorPolicy.MAX_PACK_BYTES)
        assertEquals(
            c.long("max_starter_pack_gzip_bytes").toInt(),
            MirrorPolicy.MAX_STARTER_PACK_GZIP_BYTES,
        )

        val expectedSlotZ =
            c.obj("canonical_slot_z").entries.mapValues { it.value.asLongOrNull()!!.toInt() }
        assertEquals(expectedSlotZ, MirrorPolicy.CANONICAL_SLOT_Z)
        assertEquals(
            c.arr("canonical_tint_roles").map { it.asStringOrNull()!! }.toSet(),
            MirrorPolicy.CANONICAL_TINT_ROLES,
        )
        assertEquals(
            c.arr("local_only_vault_kinds").map { it.asStringOrNull()!! }.toSet(),
            MirrorPolicy.LOCAL_ONLY_VAULT_KINDS,
        )
        assertEquals(
            c.arr("local_only_vault_keys").map { it.asStringOrNull()!! },
            MirrorPolicy.LOCAL_ONLY_VAULT_KEYS,
        )

        val audit = root.obj("starter_catalog_audit")
        val catalog = MirrorStarterAnimalPack.CATALOG
        assertEquals(
            audit.arr("species_ids").map { it.asStringOrNull()!! },
            catalog.species.keys.sorted(),
        )
        for (reqId in
            (audit.arr("required_headwear_ids") +
                audit.arr("required_outfit_ids") +
                audit.arr("required_prop_ids"))) {
            assertTrue(
                "Missing starter part ${reqId.asStringOrNull()}",
                reqId.asStringOrNull()!! in catalog.parts,
            )
        }
        for (reqClip in audit.arr("required_clip_ids")) {
            assertTrue(
                "Missing starter clip ${reqClip.asStringOrNull()}",
                reqClip.asStringOrNull()!! in catalog.clips,
            )
        }
        assertEquals(audit.long("part_count").toInt(), catalog.parts.size)
        assertEquals(audit.long("clip_count").toInt(), catalog.clips.size)
        assertEquals(audit.long("bone_count").toInt(), catalog.skeleton.size)

        val canonicalJson = MirrorStarterAnimalPack.exportCanonicalJson()
        assertEquals(
            audit.str("canonical_json_sha256"),
            MirrorPackCodec.sha256Hex(canonicalJson),
        )
        val gzipSize = MirrorStarterAnimalPack.gzippedByteSize()
        assertTrue(
            "Starter pack gzipped size $gzipSize must be in 500..<40960",
            gzipSize in 500 until MirrorPolicy.MAX_STARTER_PACK_GZIP_BYTES,
        )
    }

    @Test
    fun starterPackEveryVectorCoordinateStaysInsideSafePortraitZone() {
        val catalog = MirrorStarterAnimalPack.CATALOG
        for (part in catalog.parts.values) {
            val sandbox = MirrorPathSandbox.validatePart(part)
            assertTrue(
                "Starter part ${part.partId} failed sandbox: ${sandbox.errorReason}",
                sandbox.valid,
            )
            for (cmdList in sandbox.parsedPaths) {
                for (cmd in cmdList) {
                    val pts =
                        when (cmd) {
                            is MirrorPathCommand.MoveTo -> listOf(MirrorPoint(cmd.x, cmd.y))
                            is MirrorPathCommand.LineTo -> listOf(MirrorPoint(cmd.x, cmd.y))
                            is MirrorPathCommand.QuadTo -> listOf(MirrorPoint(cmd.x, cmd.y))
                            is MirrorPathCommand.CubicTo -> listOf(MirrorPoint(cmd.x, cmd.y))
                            MirrorPathCommand.Close -> emptyList()
                        }
                    for (pt in pts) {
                        assertTrue(
                            "Part ${part.partId} endpoint (${pt.x}, ${pt.y}) exceeds r<=104: ${pt.distanceFromOpticalCenter()}",
                            pt.distanceFromOpticalCenter() <=
                                MirrorPolicy.SAFE_PORTRAIT_RADIUS + 1e-6,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun pathSandboxVectorsMatchAllCases() {
        val cases = root.arr("path_sandbox_cases")
        assertTrue(cases.size >= 15)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val maxCmds =
                entry.optLong("max_commands")?.toInt() ?: MirrorPolicy.MAX_COMMANDS_PER_PART
            val res = MirrorPathSandbox.parsePathData(entry.str("d"), maxCommands = maxCmds)
            val expectedValid = entry.bool("expected_valid")
            assertEquals("valid '$name'", expectedValid, res.valid)
            assertEquals("error '$name'", entry.optStr("expected_error"), res.errorReason)
            if (expectedValid) {
                assertEquals(
                    "cmdCount '$name'",
                    entry.long("expected_command_count").toInt(),
                    res.commands.size,
                )
                val expectedCmds = entry.arr("expected_commands")
                assertEquals(expectedCmds.size, res.commands.size)
                for (i in expectedCmds.indices) {
                    val expObj = expectedCmds[i] as CollabJsonValue.Obj
                    val (actualOp, actualArgs) = commandToWireTuple(res.commands[i])
                    assertEquals("op[$i] '$name'", expObj.str("op"), actualOp)
                    val expArgs =
                        expObj.arr("args").map {
                            (it as? CollabJsonValue.DoubleNum)?.value
                                ?: it.asLongOrNull()!!.toDouble()
                        }
                    assertEquals("argLen[$i] '$name'", expArgs.size, actualArgs.size)
                    for (j in expArgs.indices) {
                        assertEquals("arg[$i][$j] '$name'", expArgs[j], actualArgs[j], 1e-6)
                    }
                }
            }
        }
    }

    @Test
    fun layerGraphExtensibilityClipMasksAndTintResolutionMatchAllVectors() {
        val cases = root.arr("layer_graph_cases")
        assertTrue(cases.size >= 12)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val idRes = MirrorPackCodec.decodeIdentityJson(entry.str("identity_json"))
            val identity =
                requireNotNull(idRes.identity) { "identity decode '$name': ${idRes.errorReason}" }
            val appearance = requireNotNull(MirrorAppearance.fromWireName(entry.str("appearance")))

            var catalog = MirrorStarterAnimalPack.CATALOG
            entry.optStr("custom_parts_pack_json")?.let { packJson ->
                val packRes = MirrorPackCodec.validateAndDecodePackJson(packJson)
                assertTrue("pack valid '$name': ${packRes.errorReason}", packRes.valid)
                val env = requireNotNull(packRes.envelope)
                catalog = catalog.mergingPack(env)
            }

            val clips = parseActiveClips(entry.arr("active_clips"))
            val scene =
                MirrorLayerGraph.compileScene(
                    identity = identity,
                    catalog = catalog,
                    appearance = appearance,
                    activeClips = clips,
                    timeMs = entry.long("time_ms"),
                    reduceMotion = entry.bool("reduce_motion"),
                )
            val expectedValid = entry.bool("expected_valid")
            assertEquals("scene.valid '$name'", expectedValid, scene.valid)
            assertEquals("scene.error '$name'", entry.optStr("expected_error"), scene.errorReason)
            if (!expectedValid) continue

            assertEquals(
                "slots '$name'",
                entry.arr("expected_layer_slots").map { it.asStringOrNull()!! },
                scene.layers.map { it.slot },
            )
            assertEquals(
                "parts '$name'",
                entry.arr("expected_layer_part_ids").map { it.asStringOrNull()!! },
                scene.layers.map { it.partId },
            )
            assertEquals(
                "zs '$name'",
                entry.arr("expected_layer_zs").map { it.asLongOrNull()!!.toInt() },
                scene.layers.map { it.effectiveZ },
            )
            assertEquals(
                "masks '$name'",
                entry.arr("expected_active_clip_masks").map { it.asStringOrNull()!! },
                scene.activeClipMaskIds,
            )
            assertEquals(
                "degraded '$name'",
                entry.arr("expected_degraded_slots").map { it.asStringOrNull()!! },
                scene.degradedSlots,
            )
            val expectedFallbacks =
                entry.obj("expected_fallback_slots").entries.mapValues {
                    it.value.asStringOrNull()!!
                }
            assertEquals("fallbacks '$name'", expectedFallbacks, scene.usedFallbackSlots)

            val expectedClipped =
                entry.obj("expected_clipped_slots").entries.mapValues { (_, v) ->
                    (v as CollabJsonValue.Arr).items.map { it.asStringOrNull()!! }
                }
            for ((slot, maskIds) in expectedClipped) {
                val layer = scene.layers.first { it.slot == slot }
                assertEquals(
                    "clipped[$slot] '$name'",
                    maskIds,
                    layer.appliedClipMasks.map { it.maskId },
                )
            }

            val expectedFills =
                entry.obj("expected_sample_fills").entries.mapValues { it.value.asStringOrNull()!! }
            for ((slot, hex) in expectedFills) {
                val layer = scene.layers.first { it.slot == slot }
                assertEquals("fill[$slot] '$name'", hex, layer.primitives.first().fillHex)
            }
        }
    }

    @Test
    fun surfaceIdentityModePresentationMatchesAllVectors() {
        val cases = root.arr("surface_mode_cases")
        assertTrue(cases.size >= 10)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val hasIdentity = entry.bool("has_identity")
            val identity =
                if (!hasIdentity) {
                    null
                } else {
                    val mode = requireNotNull(MirrorIdentityMode.fromWireName(entry.str("mode")))
                    MirrorIdentityDescriptor(revision = 1L, mode = mode, speciesId = "red_fox")
                }
            val surface = requireNotNull(MirrorRenderSurface.fromWireName(entry.str("surface")))
            val actual =
                MirrorLayerGraph.resolveSurfacePresentation(
                    identity = identity,
                    surface = surface,
                    hasProfilePhoto = entry.bool("has_profile_photo"),
                )
            assertEquals("surface '$name'", entry.str("expected_presentation"), actual.wireName)
        }
    }

    @Test
    fun boneKinematicsAndCycleRejectionMatchAllVectors() {
        val cases = root.arr("bone_kinematics_cases")
        assertTrue(cases.size >= 10)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val customBones =
                entry.arr("custom_bones").map { item ->
                    val m = item as CollabJsonValue.Obj
                    val piv = m.arr("pivot")
                    val px =
                        (piv[0] as? CollabJsonValue.DoubleNum)?.value
                            ?: piv[0].asLongOrNull()!!.toDouble()
                    val py =
                        (piv[1] as? CollabJsonValue.DoubleNum)?.value
                            ?: piv[1].asLongOrNull()!!.toDouble()
                    MirrorBoneDefinition(
                        m.str("boneId"),
                        m.optStr("parentBoneId"),
                        MirrorPoint(px, py),
                    )
                }
            var catalog = MirrorStarterAnimalPack.CATALOG
            if (
                entry.entries["custom_clip"] != null &&
                    entry.entries["custom_clip"] != CollabJsonValue.Null
            ) {
                val cm = entry.obj("custom_clip")
                val kfs =
                    cm.arr("keyframes").map { kItem ->
                        val km = kItem as CollabJsonValue.Obj
                        MirrorKeyframe(
                            km.long("t"),
                            km.double("v"),
                            MirrorEasing.fromWireName(km.str("e"))!!,
                        )
                    }
                val clip =
                    MirrorAnimationClip(
                        clipId = cm.str("clipId"),
                        layer = 1,
                        blendMode = MirrorBlendMode.OVERRIDE,
                        playbackMode = MirrorPlaybackMode.LOOP,
                        durationMs = cm.long("durationMs"),
                        boneTracks =
                            listOf(
                                MirrorBoneTrack(
                                    cm.str("boneId"),
                                    MirrorAnimProperty.fromWireName(cm.str("property"))!!,
                                    kfs,
                                )
                            ),
                    )
                catalog = catalog.copy(clips = catalog.clips + (clip.clipId to clip))
            }
            val identity = MirrorIdentityDescriptor(revision = 1L, speciesId = "red_fox")
            val res =
                MirrorAnimationRig.evaluateRig(
                    identity = identity,
                    catalog = catalog,
                    customBones = customBones,
                    activeClips = parseActiveClips(entry.arr("active_clips")),
                    timeMs = entry.long("time_ms"),
                    reduceMotion = false,
                )
            val expectedValid = entry.bool("expected_valid")
            assertEquals("valid '$name'", expectedValid, res.valid)
            assertEquals("error '$name'", entry.optStr("expected_error"), res.errorReason)
            if (!expectedValid) continue

            val targetBone = requireNotNull(res.bones[entry.str("target_bone_id")])
            assertEquals("depth '$name'", entry.long("expected_depth").toInt(), targetBone.depth)
            assertEquals(
                "opacity '$name'",
                entry.double("expected_world_opacity"),
                targetBone.worldOpacity,
                1e-6,
            )
            val expMat =
                entry.arr("expected_matrix").map {
                    (it as? CollabJsonValue.DoubleNum)?.value ?: it.asLongOrNull()!!.toDouble()
                }
            val wt = targetBone.worldTransform
            val actMat = listOf(wt.a, wt.b, wt.c, wt.d, wt.tx, wt.ty)
            for (i in 0 until 6) {
                assertEquals("mat[$i] '$name'", expMat[i], actMat[i], 1e-6)
            }
            val probeArr = entry.arr("probe_point")
            val probePt =
                MirrorPoint(
                    (probeArr[0] as? CollabJsonValue.DoubleNum)?.value
                        ?: probeArr[0].asLongOrNull()!!.toDouble(),
                    (probeArr[1] as? CollabJsonValue.DoubleNum)?.value
                        ?: probeArr[1].asLongOrNull()!!.toDouble(),
                )
            val transformed = wt.transformPoint(probePt)
            val expPt = entry.arr("expected_transformed_point")
            val expX =
                (expPt[0] as? CollabJsonValue.DoubleNum)?.value
                    ?: expPt[0].asLongOrNull()!!.toDouble()
            val expY =
                (expPt[1] as? CollabJsonValue.DoubleNum)?.value
                    ?: expPt[1].asLongOrNull()!!.toDouble()
            assertEquals("pt.x '$name'", expX, transformed.x, 1e-6)
            assertEquals("pt.y '$name'", expY, transformed.y, 1e-6)
        }
    }

    @Test
    fun animationRigMultiLayerBlendingPhaseOffsetsAndReduceMotionMatchAllVectors() {
        val cases = root.arr("animation_rig_cases")
        assertTrue(cases.size >= 14)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = entry.str("species_id"),
                    phaseSeed = entry.optStr("phase_seed"),
                )
            var catalog = MirrorStarterAnimalPack.CATALOG
            if (entry.entries["extra_ping_pong_clip"] == CollabJsonValue.Bool(true)) {
                val pp =
                    MirrorAnimationClip(
                        clipId = "ping_pong_test",
                        layer = 1,
                        blendMode = MirrorBlendMode.OVERRIDE,
                        playbackMode = MirrorPlaybackMode.PING_PONG,
                        durationMs = 1_000L,
                        staticHeroMs = 500L,
                        boneTracks =
                            listOf(
                                MirrorBoneTrack(
                                    "head",
                                    MirrorAnimProperty.TX,
                                    listOf(
                                        MirrorKeyframe(0L, 0.0),
                                        MirrorKeyframe(1_000L, 20.0, MirrorEasing.LINEAR),
                                    ),
                                )
                            ),
                    )
                catalog = catalog.copy(clips = catalog.clips + (pp.clipId to pp))
            }
            val rig =
                MirrorAnimationRig.evaluateRig(
                    identity = identity,
                    catalog = catalog,
                    activeClips = parseActiveClips(entry.arr("active_clips")),
                    timeMs = entry.long("time_ms"),
                    reduceMotion = entry.bool("reduce_motion"),
                )
            assertTrue("rig.valid '$name'", rig.valid)
            val expOffsets =
                entry.obj("expected_phase_offsets").entries.mapValues { it.value.asLongOrNull()!! }
            assertEquals("phaseOffsets '$name'", expOffsets, rig.phaseOffsetsByClip)

            val expOverrides =
                entry.obj("expected_slot_overrides").entries.mapValues {
                    it.value.asStringOrNull()!!
                }
            assertEquals("slotOverrides '$name'", expOverrides, rig.slotPartOverrides)

            val bone = requireNotNull(rig.bones[entry.str("probe_bone_id")])
            assertEquals("localTx '$name'", entry.double("expected_local_tx"), bone.localTx, 1e-6)
            assertEquals("localTy '$name'", entry.double("expected_local_ty"), bone.localTy, 1e-6)
            assertEquals(
                "localRot '$name'",
                entry.double("expected_local_rot"),
                bone.localRotationDeg,
                1e-6,
            )
            val expMat =
                entry.arr("expected_world_matrix").map {
                    (it as? CollabJsonValue.DoubleNum)?.value ?: it.asLongOrNull()!!.toDouble()
                }
            val wt = bone.worldTransform
            val actMat = listOf(wt.a, wt.b, wt.c, wt.d, wt.tx, wt.ty)
            for (i in 0 until 6) {
                assertEquals("worldMat[$i] '$name'", expMat[i], actMat[i], 1e-6)
            }
        }
    }

    @Test
    fun packEnvelopeSha256AndTamperRejectionMatchAllVectors() {
        val cases = root.arr("pack_envelope_cases")
        assertTrue(cases.size >= 10)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val res =
                MirrorPackCodec.validateAndDecodePackJson(
                    rawJson = entry.str("pack_json"),
                    isTrustedSender = entry.bool("is_trusted_sender"),
                )
            val expectedValid = entry.bool("expected_valid")
            assertEquals("valid '$name'", expectedValid, res.valid)
            assertEquals("error '$name'", entry.optStr("expected_error"), res.errorReason)
            if (expectedValid) {
                val env = requireNotNull(res.envelope)
                assertEquals("packId '$name'", entry.str("expected_pack_id"), env.packId)
                assertEquals("kind '$name'", entry.str("expected_kind"), env.kind.wireName)
                assertEquals(
                    "partCount '$name'",
                    entry.long("expected_part_count").toInt(),
                    env.parts.size,
                )
                assertEquals(
                    "dedup '$name'",
                    entry.arr("expected_deduplicated_ids").map { it.asStringOrNull()!! },
                    res.deduplicatedPartIds,
                )
            }
        }
    }

    @Test
    fun compactWireIdentityRevisionAndRigDeltaMatchAllVectors() {
        val cases = root.arr("compact_wire_cases")
        assertTrue(cases.size >= 10)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            when (val kind = entry.str("kind")) {
                "identity_roundtrip" -> {
                    val res = MirrorPackCodec.decodeIdentityJson(entry.str("raw_json"))
                    val expectedValid = entry.bool("expected_valid")
                    assertEquals("valid '$name'", expectedValid, res.identity != null)
                    assertEquals("error '$name'", entry.optStr("expected_error"), res.errorReason)
                    if (expectedValid) {
                        val encoded = MirrorPackCodec.encodeIdentityJson(res.identity!!)
                        assertEquals(
                            "canonical '$name'",
                            entry.str("expected_canonical_json"),
                            encoded,
                        )
                        assertTrue(
                            "byteSize '$name': ${encoded.encodeToByteArray().size}",
                            encoded.encodeToByteArray().size <=
                                entry.long("expected_max_bytes").toInt(),
                        )
                    }
                }
                "identity_revision" -> {
                    val current =
                        entry.optLong("current_revision")?.let {
                            MirrorIdentityDescriptor(revision = it, speciesId = "red_fox")
                        }
                    val incoming =
                        MirrorIdentityDescriptor(
                            version = entry.optLong("incoming_version")?.toInt() ?: 1,
                            revision = entry.long("incoming_revision"),
                            speciesId = "red_fox",
                        )
                    val dec = MirrorPackCodec.shouldAcceptIdentityUpdate(current, incoming)
                    assertEquals(
                        "accepted '$name'",
                        entry.bool("expected_update_accepted"),
                        dec.accepted,
                    )
                    assertEquals("reason '$name'", entry.str("expected_update_reason"), dec.reason)
                }
                "rig_delta" -> {
                    val res = MirrorPackCodec.decodeRigDeltaJson(entry.str("raw_json"))
                    val expectedValid = entry.bool("expected_valid")
                    assertEquals("valid '$name'", expectedValid, res.delta != null)
                    assertEquals("error '$name'", entry.optStr("expected_error"), res.errorReason)
                    if (expectedValid) {
                        val encoded = MirrorPackCodec.encodeRigDeltaJson(res.delta!!)
                        assertEquals(
                            "canonical '$name'",
                            entry.str("expected_canonical_json"),
                            encoded,
                        )
                        assertTrue(
                            encoded.encodeToByteArray().size <=
                                entry.long("expected_max_bytes").toInt()
                        )
                    }
                }
                else -> error("Unknown wire case kind '$kind'")
            }
        }
    }

    @Test
    fun accountDeletionAndPeerErasureHygieneMatchAllVectors() {
        val cases = root.arr("hygiene_cases")
        assertTrue(cases.size >= 5)
        val seededState =
            MirrorLocalVaultState(
                activeIdentity = MirrorIdentityDescriptor(revision = 7L, speciesId = "red_fox"),
                peerIdentities =
                    linkedMapOf(
                        "peer-maya" to
                            MirrorIdentityDescriptor(revision = 3L, speciesId = "calico_cat"),
                        "peer-sam" to
                            MirrorIdentityDescriptor(revision = 5L, speciesId = "moon_bear"),
                    ),
                customPartsById = emptyMap(),
                installedPackIds =
                    linkedSetOf("vpack1:maya_gift", "vpack1:sam_gift", "vpack1:community"),
                giftSenderByPackId =
                    linkedMapOf(
                        "vpack1:maya_gift" to "peer-maya",
                        "vpack1:sam_gift" to "peer-sam",
                    ),
            )
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val trigger = requireNotNull(MirrorErasureTrigger.fromWireName(entry.str("trigger")))
            val res =
                MirrorPackCodec.eraseLocalMirrorState(
                    state = seededState,
                    trigger = trigger,
                    peerId = entry.optStr("peer_id"),
                )
            assertEquals(
                "wipedKinds '$name'",
                entry.arr("expected_wiped_kinds").map { it.asStringOrNull()!! },
                res.wipedVaultKinds,
            )
            assertEquals(
                "wipedKeys '$name'",
                entry.arr("expected_wiped_keys").map { it.asStringOrNull()!! },
                res.wipedVaultKeys,
            )
            assertEquals(
                "activeNil '$name'",
                entry.bool("expected_active_identity_nil"),
                res.remainingState.activeIdentity == null,
            )
            assertEquals(
                "peers '$name'",
                entry.arr("expected_remaining_peer_ids").map { it.asStringOrNull()!! },
                res.remainingState.peerIdentities.keys.sorted(),
            )
            assertEquals(
                "packs '$name'",
                entry.arr("expected_remaining_pack_ids").map { it.asStringOrNull()!! },
                res.remainingState.installedPackIds.sorted(),
            )
        }
    }

    @Test
    fun defensiveValidationBranchesAndEnumHelpersCovered() {
        assertNull(MirrorIdentityMode.fromWireName("unknown"))
        assertNull(MirrorAppearance.fromWireName("unknown"))
        assertNull(MirrorRenderSurface.fromWireName("unknown"))
        assertNull(MirrorSurfacePresentation.fromWireName("unknown"))
        assertNull(MirrorFillRule.fromWireName("unknown"))
        assertNull(MirrorLineCap.fromWireName("unknown"))
        assertNull(MirrorAnimProperty.fromWireName("unknown"))
        assertNull(MirrorEasing.fromWireName("unknown"))
        assertNull(MirrorPlaybackMode.fromWireName("unknown"))
        assertNull(MirrorBlendMode.fromWireName("unknown"))
        assertNull(MirrorPackKind.fromWireName("unknown"))
        assertNull(MirrorErasureTrigger.fromWireName("unknown"))
        assertEquals(0.0, MirrorAnimProperty.TX.defaultRestValue, 0.0)
        assertEquals(1.0, MirrorAnimProperty.SCALE_X.defaultRestValue, 0.0)
        assertEquals(
            MirrorSurfacePresentation.VECTOR_AVATAR,
            MirrorSurfacePresentation.fromWireName("vector_avatar"),
        )
        assertEquals(MirrorLineCap.SQUARE, MirrorLineCap.fromWireName("square"))

        // Sandbox metadata & primitive validation error paths
        val validPrim = MirrorVectorPrimitive(d = "M 10 10 L 20 20 Z", fillRole = "fur_primary")
        val oversized =
            MirrorPathSandbox.validatePart(
                MirrorPartDefinition("part_ok", "Ok", "headwear", paths = listOf(validPrim)),
                serializedByteCount = 20_000,
            )
        assertEquals("part_exceeds_16kib", oversized.errorReason)
        assertEquals(
            "invalid_part_id",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition("BAD", "Ok", "headwear", paths = listOf(validPrim))
                )
                .errorReason,
        )
        assertEquals(
            "invalid_part_name",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition("part_ok", "   ", "headwear", paths = listOf(validPrim))
                )
                .errorReason,
        )
        assertEquals(
            "invalid_slot_name",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition("part_ok", "Ok", "ab", paths = listOf(validPrim))
                )
                .errorReason,
        )
        assertEquals(
            "invalid_bone_id",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        boneId = "X",
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "z_offset_out_of_bounds",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        zOffset = 99,
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "base_z_out_of_bounds",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        baseZIndex = 2000,
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "anchor_out_of_bounds",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        anchorPoint = MirrorPoint(999.0, 0.0),
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_clip_mask_id",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        clipMaskIds = listOf("BAD"),
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_fallback_part_id",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        fallbackPartId = "X",
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_tint_role_key",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        tintRoles = mapOf("X" to "fur_primary"),
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_tint_role_target",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        tintRoles = mapOf("primary" to "NOT_HEX"),
                        paths = listOf(validPrim),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_path_count",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition("part_ok", "Ok", "headwear", paths = emptyList())
                )
                .errorReason,
        )
        assertEquals(
            "invalid_stroke_width",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        paths = listOf(validPrim.copy(strokeWidth = 99.0)),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_opacity",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        paths = listOf(validPrim.copy(opacity = 1.5)),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invisible_primitive_missing_fill_and_stroke",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        paths =
                            listOf(
                                MirrorVectorPrimitive(
                                    d = "M 0 0 L 1 1",
                                    fillRole = null,
                                    strokeRole = null,
                                )
                            ),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_fill_role",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        paths = listOf(validPrim.copy(fillRole = "NOT_VALID")),
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_stroke_role",
            MirrorPathSandbox.validatePart(
                    MirrorPartDefinition(
                        "part_ok",
                        "Ok",
                        "headwear",
                        paths = listOf(validPrim.copy(strokeRole = "NOT_VALID", strokeWidth = 1.0)),
                    )
                )
                .errorReason,
        )

        // Bone hierarchy extra guards
        assertEquals(
            "empty_skeleton",
            MirrorAnimationRig.validateAndOrderBones(emptyList()).errorReason,
        )
        val tooManyBones =
            (1..33).map { MirrorBoneDefinition("cb_$it", "root", MirrorPoint(128.0, 128.0)) }
        assertEquals(
            "too_many_custom_bones",
            MirrorAnimationRig.validateAndOrderBones(
                    MirrorStarterAnimalPack.DEFAULT_SKELETON,
                    tooManyBones,
                )
                .errorReason,
        )

        // Unknown species & slot mismatch in LayerGraph
        val badSpecies =
            MirrorLayerGraph.compileScene(
                MirrorIdentityDescriptor(revision = 1L, speciesId = "dragon_99"),
                MirrorStarterAnimalPack.CATALOG,
            )
        assertFalse(badSpecies.valid)
        assertEquals("unknown_species", badSpecies.errorReason)

        val mismatchedCatalog =
            MirrorStarterAnimalPack.CATALOG.let { cat ->
                val wrongSlotPart =
                    cat.parts.getValue("beret").copy(partId = "wrong_hat", slot = "glasses")
                cat.copy(parts = cat.parts + ("wrong_hat" to wrongSlotPart))
            }
        val slotMismatchScene =
            MirrorLayerGraph.compileScene(
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = "red_fox",
                    parts = mapOf("headwear" to "wrong_hat"),
                ),
                mismatchedCatalog,
            )
        assertFalse(slotMismatchScene.valid)
        assertEquals("slot_mismatch_for_part", slotMismatchScene.errorReason)

        // Scale & opacity tracks in AnimationRig
        val opacityScaleClip =
            MirrorAnimationClip(
                clipId = "fade_pulse",
                layer = 1,
                blendMode = MirrorBlendMode.ADDITIVE,
                playbackMode = MirrorPlaybackMode.LOOP,
                durationMs = 1_000L,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "torso",
                            MirrorAnimProperty.SCALE_X,
                            listOf(MirrorKeyframe(0L, 1.1), MirrorKeyframe(1_000L, 1.1)),
                        ),
                        MirrorBoneTrack(
                            "torso",
                            MirrorAnimProperty.OPACITY,
                            listOf(MirrorKeyframe(0L, 0.5), MirrorKeyframe(1_000L, 0.5)),
                        ),
                    ),
            )
        val catWithPulse =
            MirrorStarterAnimalPack.CATALOG.let {
                it.copy(clips = it.clips + ("fade_pulse" to opacityScaleClip))
            }
        val pulseScene =
            MirrorLayerGraph.compileScene(
                identity = MirrorIdentityDescriptor(revision = 1L, speciesId = "red_fox"),
                catalog = catWithPulse,
                activeClips = listOf(MirrorActiveClipInstance("fade_pulse", weight = 1.0)),
                timeMs = 500L,
            )
        assertTrue(pulseScene.valid)
        val headBone = pulseScene.rig.bones.getValue("head")
        assertTrue(abs(headBone.worldOpacity - 0.5) < 1e-6)
        assertNotEquals(1.0, pulseScene.rig.bones.getValue("torso").localScaleX, 1e-6)
    }

    @Test
    fun v2GradientsShadowsTemperatureShiftAndPackRoundTripAreStrictlyEnforced() {
        val cat = MirrorStarterAnimalPack.CATALOG
        val foxScene =
            MirrorLayerGraph.compileScene(
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "red_fox",
                        parts = mapOf("headwear" to "beret"),
                    ),
                catalog = cat,
                appearance = MirrorAppearance.LIGHT,
            )
        assertTrue(foxScene.valid)

        val bgPrim = foxScene.layers.first { it.slot == "bg_shape" }.primitives.first()
        val bgGrad = requireNotNull(bgPrim.fillGradient)
        assertEquals(MirrorGradientKind.RADIAL, bgGrad.kind)
        assertEquals(listOf("#FBDCC0", "#FAD2AF", "#EAC3A4"), bgGrad.stops.map { it.hex })

        val headPrim = foxScene.layers.first { it.slot == "head" }.primitives.first()
        val headGrad = requireNotNull(headPrim.fillGradient)
        assertEquals(MirrorGradientKind.LINEAR, headGrad.kind)
        assertEquals(listOf("#E18C67", "#D86E42", "#C0633E"), headGrad.stops.map { it.hex })
        val headShadow = requireNotNull(headPrim.shadow)
        assertEquals("#3B242D", headShadow.hex)
        assertEquals(6.0, headShadow.blur, 1e-6)

        val beretPrim = foxScene.layers.first { it.slot == "headwear" }.primitives.first()
        assertEquals(
            listOf("#AF7E89", "#8A455A", "#783D50"),
            requireNotNull(beretPrim.fillGradient).stops.map { it.hex },
        )
        assertEquals(5.5, requireNotNull(beretPrim.shadow).blur, 1e-6)

        // Borderless +0.5 Horizon promenade omits bg_shape cleanly.
        val walkScene =
            MirrorLayerGraph.compileScene(
                identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = "red_fox",
                        parts = mapOf("bg_shape" to MirrorPolicy.REMOVED_PART_SENTINEL),
                        phaseSeed = "horizon-maya",
                    ),
                catalog = cat,
                activeClips = listOf(MirrorActiveClipInstance("walking_stroll")),
                timeMs = 275L,
            )
        assertTrue(walkScene.valid)
        assertFalse(walkScene.layers.any { it.slot == "bg_shape" })
        assertTrue(walkScene.rig.phaseOffsetsByClip.getValue("walking_stroll") > 0L)

        // Sandbox validation rejects invalid gradient radius, stop count, offset, color, and shadow
        // blur/opacity.
        val validGrad =
            MirrorGradientSpec(
                kind = MirrorGradientKind.LINEAR,
                x0 = 0.0,
                y0 = 0.0,
                x1 = 100.0,
                y1 = 100.0,
                stops =
                    listOf(
                        MirrorGradientStop(0.0, "fur_primary:+0.20"),
                        MirrorGradientStop(1.0, "fur_primary:-0.20"),
                    ),
            )
        val validSh = MirrorShadowSpec(0.0, 4.0, 6.0, "line_ink", 0.22)
        val basePart =
            MirrorPartDefinition(
                partId = "vp1:test",
                name = "Grad Test",
                slot = "headwear",
                paths =
                    listOf(
                        MirrorVectorPrimitive(
                            d = "M 10 10 L 40 40",
                            fillGradient = validGrad,
                            shadow = validSh,
                        )
                    ),
            )
        assertTrue(MirrorPathSandbox.validatePart(basePart).valid)
        assertEquals(
            "invalid_gradient_radius",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths
                                    .first()
                                    .copy(
                                        fillGradient =
                                            validGrad.copy(
                                                kind = MirrorGradientKind.RADIAL,
                                                radius = 0.0,
                                            )
                                    )
                            )
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_gradient_stop_count",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths
                                    .first()
                                    .copy(
                                        fillGradient =
                                            validGrad.copy(
                                                stops =
                                                    listOf(MirrorGradientStop(0.0, "fur_primary"))
                                            )
                                    )
                            )
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_gradient_stop_offset",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths
                                    .first()
                                    .copy(
                                        fillGradient =
                                            validGrad.copy(
                                                stops =
                                                    listOf(
                                                        MirrorGradientStop(-0.1, "fur_primary"),
                                                        MirrorGradientStop(1.0, "line_ink"),
                                                    )
                                            )
                                    )
                            )
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_gradient_stop_opacity",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths
                                    .first()
                                    .copy(
                                        fillGradient =
                                            validGrad.copy(
                                                stops =
                                                    listOf(
                                                        MirrorGradientStop(0.0, "fur_primary", 1.5),
                                                        MirrorGradientStop(1.0, "line_ink"),
                                                    )
                                            )
                                    )
                            )
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_gradient_stop_color",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths
                                    .first()
                                    .copy(
                                        fillGradient =
                                            validGrad.copy(
                                                stops =
                                                    listOf(
                                                        MirrorGradientStop(0.0, "javascript:bad"),
                                                        MirrorGradientStop(1.0, "line_ink"),
                                                    )
                                            )
                                    )
                            )
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_gradient_geometry",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths
                                    .first()
                                    .copy(fillGradient = validGrad.copy(x0 = 999.0))
                            )
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_shadow_geometry",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(basePart.paths.first().copy(shadow = validSh.copy(blur = 40.0)))
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_shadow_opacity",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths.first().copy(shadow = validSh.copy(opacity = -0.1))
                            )
                    )
                )
                .errorReason,
        )
        assertEquals(
            "invalid_shadow_color",
            MirrorPathSandbox.validatePart(
                    basePart.copy(
                        paths =
                            listOf(
                                basePart.paths
                                    .first()
                                    .copy(shadow = validSh.copy(colorRef = "NOPE"))
                            )
                    )
                )
                .errorReason,
        )

        // Signed v2 pack round-trip preserves fillGradient & shadow and detects 1-byte tamper.
        val draft = basePart.copy(partId = "vp1:pending")
        val signedPart = draft.copy(partId = MirrorPackCodec.computeContentAddressedPartId(draft))
        val unsignedPack =
            MirrorAvatarPackEnvelope(
                packId = "vpack1:pending",
                kind = MirrorPackKind.SINGLE_PART_GIFT,
                title = "Shaded Gift",
                createdAtMs = 1_766_000_000_000L,
                parts = listOf(signedPart),
            )
        val signedPack =
            unsignedPack.copy(packId = MirrorPackCodec.computeContentAddressedPackId(unsignedPack))
        val encoded = MirrorPackCodec.encodePackJson(signedPack)
        val decoded = MirrorPackCodec.validateAndDecodePackJson(encoded)
        assertTrue("Expected valid v2 pack: ${decoded.errorReason}", decoded.valid)
        val rtPrim = decoded.envelope!!.parts.first().paths.first()
        assertEquals(validGrad, rtPrim.fillGradient)
        assertEquals(validSh, rtPrim.shadow)
        assertEquals(
            "part_sha256_mismatch",
            MirrorPackCodec.validateAndDecodePackJson(encoded.replace("\"b\":6", "\"b\":7"))
                .errorReason,
        )
    }
}
