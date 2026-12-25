package co.fallsoft.vipi.mirror

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

/**
 * Compact wire codecs (`MirrorIdentityDescriptor` `~250 B`, `MirrorRigDelta` `~12–40 B`), SHA-256
 * content-addressed `.vipiavatarpack` validation (`vipi-avatar-pack-v1`), and local-only
 * `AccountDeletion` hygiene.
 */
object MirrorPackCodec {
    fun sha256Hex(utf8Text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(utf8Text.encodeToByteArray())
        val sb = StringBuilder(64)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4])
            sb.append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    fun gzipBytes(utf8Text: String): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz -> gz.write(utf8Text.encodeToByteArray()) }
        return baos.toByteArray()
    }

    fun computeContentAddressedPartId(part: MirrorPartDefinition): String =
        "vp1:" + sha256Hex(partToJsonObj(part, includePartId = false).toCanonicalJson())

    fun computeContentAddressedPackId(envelope: MirrorAvatarPackEnvelope): String =
        "vpack1:" + sha256Hex(packToJsonObj(envelope, includePackId = false).toCanonicalJson())

    fun encodeIdentityJson(identity: MirrorIdentityDescriptor): String =
        identityToJsonObj(identity).toCanonicalJson()

    fun decodeIdentityJson(rawJson: String): MirrorIdentityDecodeResult {
        if (rawJson.encodeToByteArray().size > MirrorPolicy.MAX_IDENTITY_WIRE_BYTES) {
            return MirrorIdentityDecodeResult(null, "identity_exceeds_max_bytes")
        }
        MirrorPathSandbox.containsForbiddenPayload(rawJson)?.let {
            return MirrorIdentityDecodeResult(null, it)
        }
        val root =
            (CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj)?.entries
                ?: return MirrorIdentityDecodeResult(null, "malformed_json")
        return decodeIdentityFromMap(root)
    }

    fun shouldAcceptIdentityUpdate(
        current: MirrorIdentityDescriptor?,
        incoming: MirrorIdentityDescriptor,
    ): MirrorIdentityUpdateDecision {
        if (incoming.version != MirrorPolicy.SCHEMA_VERSION) {
            return MirrorIdentityUpdateDecision(false, "unsupported_version")
        }
        if (incoming.revision <= 0L) {
            return MirrorIdentityUpdateDecision(false, "invalid_non_positive_revision")
        }
        if (current == null) {
            return MirrorIdentityUpdateDecision(true, "accepted_initial_identity")
        }
        return when {
            incoming.revision < current.revision ->
                MirrorIdentityUpdateDecision(false, "stale_revision")
            incoming.revision == current.revision ->
                MirrorIdentityUpdateDecision(false, "duplicate_revision")
            else -> MirrorIdentityUpdateDecision(true, "accepted_newer_revision")
        }
    }

    fun encodeRigDeltaJson(delta: MirrorRigDelta): String {
        val map = LinkedHashMap<String, CollabJsonValue>()
        map["c"] = CollabJsonValue.Str(delta.clipId)
        delta.layer?.let { map["l"] = CollabJsonValue.IntNum(it.toLong()) }
        delta.weight?.let { map["w"] = CollabJsonValue.DoubleNum(it) }
        delta.seed?.let { map["s"] = CollabJsonValue.IntNum(it) }
        return CollabJsonValue.Obj(map).toCanonicalJson()
    }

    fun decodeRigDeltaJson(rawJson: String): MirrorRigDeltaDecodeResult {
        if (rawJson.encodeToByteArray().size > 256) {
            return MirrorRigDeltaDecodeResult(null, "rig_delta_too_large")
        }
        MirrorPathSandbox.containsForbiddenPayload(rawJson)?.let {
            return MirrorRigDeltaDecodeResult(null, it)
        }
        val root =
            (CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj)?.entries
                ?: return MirrorRigDeltaDecodeResult(null, "malformed_json")
        val clipId =
            root["c"]?.asStringOrNull()
                ?: return MirrorRigDeltaDecodeResult(null, "missing_clip_id")
        if (!MirrorPolicy.isValidIdentifier(clipId, minLen = 2, maxLen = 48)) {
            return MirrorRigDeltaDecodeResult(null, "invalid_clip_id")
        }
        val layer =
            when (val rawL = root["l"]) {
                null,
                CollabJsonValue.Null -> null
                else -> {
                    val v =
                        rawL.asLongOrNull()?.toInt()
                            ?: return MirrorRigDeltaDecodeResult(null, "invalid_layer")
                    if (v !in 0..8) return MirrorRigDeltaDecodeResult(null, "layer_out_of_bounds")
                    v
                }
            }
        val weight =
            when (val rawW = root["w"]) {
                null,
                CollabJsonValue.Null -> null
                is CollabJsonValue.DoubleNum -> rawW.value
                is CollabJsonValue.IntNum -> rawW.value.toDouble()
                else -> return MirrorRigDeltaDecodeResult(null, "invalid_weight")
            }
        if (weight != null && (!weight.isFinite() || weight !in 0.0..1.0)) {
            return MirrorRigDeltaDecodeResult(null, "weight_out_of_bounds")
        }
        val seed =
            when (val rawS = root["s"]) {
                null,
                CollabJsonValue.Null -> null
                else ->
                    rawS.asLongOrNull() ?: return MirrorRigDeltaDecodeResult(null, "invalid_seed")
            }
        return MirrorRigDeltaDecodeResult(MirrorRigDelta(clipId, layer, weight, seed), null)
    }

    fun encodePackJson(envelope: MirrorAvatarPackEnvelope): String =
        packToJsonObj(envelope, includePackId = true).toCanonicalJson()

    fun validateAndDecodePackJson(
        rawJson: String,
        isTrustedSender: Boolean = true,
        baseSkeleton: List<MirrorBoneDefinition> = MirrorStarterAnimalPack.DEFAULT_SKELETON,
    ): MirrorPackValidationResult {
        if (!isTrustedSender) {
            return MirrorPackValidationResult(false, null, "untrusted_sender", null)
        }
        val byteLen = rawJson.encodeToByteArray().size
        if (byteLen > MirrorPolicy.MAX_PACK_BYTES) {
            return MirrorPackValidationResult(false, null, "pack_exceeds_256kib", null)
        }
        MirrorPathSandbox.containsForbiddenPayload(rawJson)?.let {
            return MirrorPackValidationResult(false, null, it, null)
        }
        val root =
            (CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj)?.entries
                ?: return MirrorPackValidationResult(false, null, "malformed_json", null)
        return decodeAndVerifyPackEntries(root, baseSkeleton)
    }

    fun eraseLocalMirrorState(
        state: MirrorLocalVaultState,
        trigger: MirrorErasureTrigger,
        peerId: String? = null,
    ): MirrorErasureResult =
        when (trigger) {
            MirrorErasureTrigger.ACCOUNT_DELETION,
            MirrorErasureTrigger.SIGN_OUT,
            MirrorErasureTrigger.DEVICE_REPLACEMENT ->
                MirrorErasureResult(
                    trigger = trigger,
                    wipedVaultKinds = MirrorPolicy.LOCAL_ONLY_VAULT_KINDS.sorted(),
                    wipedVaultKeys = MirrorPolicy.LOCAL_ONLY_VAULT_KEYS,
                    remainingState = MirrorLocalVaultState(),
                )
            MirrorErasureTrigger.PEER_BLOCKED_OR_REMOVED -> {
                val targetPeer = peerId?.trim().orEmpty()
                val nextPeers = state.peerIdentities.filterKeys { it != targetPeer }
                val removedPacks = state.giftSenderByPackId.filterValues { it == targetPeer }.keys
                val nextInstalled = state.installedPackIds - removedPacks
                val nextGiftSenders = state.giftSenderByPackId - removedPacks
                MirrorErasureResult(
                    trigger = trigger,
                    wipedVaultKinds = listOf("mirror-peer-identities", "mirror-gift-inbox"),
                    wipedVaultKeys =
                        if (targetPeer.isEmpty()) emptyList() else listOf("peer:$targetPeer"),
                    remainingState =
                        state.copy(
                            peerIdentities = nextPeers,
                            installedPackIds = nextInstalled,
                            giftSenderByPackId = nextGiftSenders,
                        ),
                )
            }
        }

    internal fun identityToJsonObj(identity: MirrorIdentityDescriptor): CollabJsonValue.Obj {
        val partsObj = LinkedHashMap<String, CollabJsonValue>()
        for ((slot, partId) in identity.parts) {
            val wireKey = MirrorPolicy.SLOT_TO_WIRE_SHORT[slot] ?: slot
            partsObj[wireKey] = CollabJsonValue.Str(partId)
        }
        val tintsObj = LinkedHashMap<String, CollabJsonValue>()
        for ((role, color) in identity.tints) {
            val wireKey = MirrorPolicy.TINT_TO_WIRE_SHORT[role] ?: role
            tintsObj[wireKey] = CollabJsonValue.Str(color)
        }
        val map = LinkedHashMap<String, CollabJsonValue>()
        map["c"] = CollabJsonValue.Obj(tintsObj)
        if (identity.fallbacks.isNotEmpty()) {
            val fbObj = LinkedHashMap<String, CollabJsonValue>()
            for ((slot, fbId) in identity.fallbacks) {
                val wireKey = MirrorPolicy.SLOT_TO_WIRE_SHORT[slot] ?: slot
                fbObj[wireKey] = CollabJsonValue.Str(fbId)
            }
            map["fb"] = CollabJsonValue.Obj(fbObj)
        }
        map["m"] = CollabJsonValue.Str(identity.mode.wireName)
        map["p"] = CollabJsonValue.Obj(partsObj)
        map["rev"] = CollabJsonValue.IntNum(identity.revision)
        if (!identity.phaseSeed.isNullOrBlank()) {
            map["s"] = CollabJsonValue.Str(identity.phaseSeed)
        }
        map["sp"] = CollabJsonValue.Str(identity.speciesId)
        map["v"] = CollabJsonValue.IntNum(identity.version.toLong())
        return CollabJsonValue.Obj(map)
    }

    private fun decodeIdentityFromMap(
        root: Map<String, CollabJsonValue>
    ): MirrorIdentityDecodeResult {
        val v =
            root["v"]?.asLongOrNull()?.toInt()
                ?: return MirrorIdentityDecodeResult(null, "missing_version")
        if (v != MirrorPolicy.SCHEMA_VERSION) {
            return MirrorIdentityDecodeResult(null, "unsupported_version")
        }
        val rev =
            root["rev"]?.asLongOrNull()
                ?: return MirrorIdentityDecodeResult(null, "missing_revision")
        if (rev <= 0L) return MirrorIdentityDecodeResult(null, "invalid_revision")
        val mode =
            root["m"]?.asStringOrNull()?.let(MirrorIdentityMode::fromWireName)
                ?: return MirrorIdentityDecodeResult(null, "invalid_mode")
        val speciesId =
            root["sp"]?.asStringOrNull()
                ?: return MirrorIdentityDecodeResult(null, "missing_species")
        if (!MirrorPolicy.isValidIdentifier(speciesId, minLen = 3, maxLen = 40)) {
            return MirrorIdentityDecodeResult(null, "invalid_species")
        }
        val parts =
            decodeWireSlotMap(root["p"], allowEmpty = true)
                ?: return MirrorIdentityDecodeResult(null, "invalid_parts_map")
        val tints =
            decodeWireTintMap(root["c"])
                ?: return MirrorIdentityDecodeResult(null, "invalid_tints_map")
        val fallbacks =
            if (root["fb"] == null || root["fb"] == CollabJsonValue.Null) {
                emptyMap()
            } else {
                decodeWireSlotMap(root["fb"], allowEmpty = true)
                    ?: return MirrorIdentityDecodeResult(null, "invalid_fallbacks_map")
            }
        val phaseSeed =
            when (val rawS = root["s"]) {
                null,
                CollabJsonValue.Null -> null
                is CollabJsonValue.Str -> {
                    if (rawS.value.length > 64) {
                        return MirrorIdentityDecodeResult(null, "invalid_phase_seed")
                    }
                    rawS.value.ifBlank { null }
                }
                else -> return MirrorIdentityDecodeResult(null, "invalid_phase_seed")
            }
        return MirrorIdentityDecodeResult(
            MirrorIdentityDescriptor(v, rev, mode, speciesId, parts, tints, fallbacks, phaseSeed),
            null,
        )
    }

    private fun decodeWireSlotMap(
        raw: CollabJsonValue?,
        allowEmpty: Boolean,
    ): Map<String, String>? {
        val entries = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        if (!allowEmpty && entries.isEmpty()) return null
        val out = LinkedHashMap<String, String>(entries.size)
        for ((wireKey, rawVal) in entries) {
            val slot = MirrorPolicy.WIRE_SHORT_TO_SLOT[wireKey] ?: wireKey
            if (!MirrorPolicy.isValidOpenSlotName(slot)) return null
            val partId = rawVal.asStringOrNull() ?: return null
            if (
                partId != MirrorPolicy.REMOVED_PART_SENTINEL &&
                    !MirrorPolicy.isValidIdentifier(partId, minLen = 3, maxLen = 72)
            ) {
                return null
            }
            out[slot] = partId
        }
        return out
    }

    private fun decodeWireTintMap(raw: CollabJsonValue?): Map<String, String>? {
        val entries = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val out = LinkedHashMap<String, String>(entries.size)
        for ((wireKey, rawVal) in entries) {
            val role = MirrorPolicy.WIRE_SHORT_TO_TINT[wireKey] ?: wireKey
            if (!MirrorPolicy.isValidIdentifier(role, minLen = 2, maxLen = 32)) return null
            val token = rawVal.asStringOrNull()?.trim() ?: return null
            val validBgSlot =
                role == "bg" &&
                    token.startsWith("slot:") &&
                    token.removePrefix("slot:").toIntOrNull() != null
            val normalizedHex = MirrorGuavaPalette.normalizeHexColor(token)
            if (!validBgSlot && normalizedHex == null) return null
            out[role] = normalizedHex ?: token
        }
        return out
    }

    internal fun partToJsonObj(
        part: MirrorPartDefinition,
        includePartId: Boolean,
    ): CollabJsonValue.Obj {
        val map = LinkedHashMap<String, CollabJsonValue>()
        map["anchorPoint"] =
            CollabJsonValue.Arr(
                listOf(
                    CollabJsonValue.DoubleNum(part.anchorPoint.x),
                    CollabJsonValue.DoubleNum(part.anchorPoint.y),
                )
            )
        if (part.baseZIndex != null) {
            map["baseZIndex"] = CollabJsonValue.IntNum(part.baseZIndex.toLong())
        }
        map["boneId"] = CollabJsonValue.Str(part.boneId)
        map["clipMaskIds"] = CollabJsonValue.Arr(part.clipMaskIds.map(CollabJsonValue::Str))
        if (part.fallbackPartId != null) {
            map["fallbackPartId"] = CollabJsonValue.Str(part.fallbackPartId)
        }
        map["name"] = CollabJsonValue.Str(part.name)
        if (includePartId) {
            map["partId"] = CollabJsonValue.Str(part.partId)
        }
        map["paths"] =
            CollabJsonValue.Arr(
                part.paths.map { prim ->
                    val pm = LinkedHashMap<String, CollabJsonValue>()
                    pm["d"] = CollabJsonValue.Str(prim.d)
                    prim.fillGradient?.let { grad -> pm["fillGradient"] = gradientToJsonObj(grad) }
                    pm["fillRole"] =
                        prim.fillRole?.let(CollabJsonValue::Str) ?: CollabJsonValue.Null
                    pm["fillRule"] = CollabJsonValue.Str(prim.fillRule.wireName)
                    pm["lineCap"] = CollabJsonValue.Str(prim.lineCap.wireName)
                    pm["opacity"] = CollabJsonValue.DoubleNum(prim.opacity)
                    prim.shadow?.let { sh -> pm["shadow"] = shadowToJsonObj(sh) }
                    pm["strokeRole"] =
                        prim.strokeRole?.let(CollabJsonValue::Str) ?: CollabJsonValue.Null
                    pm["strokeWidth"] = CollabJsonValue.DoubleNum(prim.strokeWidth)
                    CollabJsonValue.Obj(pm)
                }
            )
        map["slot"] = CollabJsonValue.Str(part.slot)
        if (part.speciesCompatibility.isNotEmpty()) {
            map["speciesCompatibility"] =
                CollabJsonValue.Arr(part.speciesCompatibility.sorted().map(CollabJsonValue::Str))
        }
        val tintObj = LinkedHashMap<String, CollabJsonValue>()
        for ((k, v) in part.tintRoles) tintObj[k] = CollabJsonValue.Str(v)
        map["tintRoles"] = CollabJsonValue.Obj(tintObj)
        map["zOffset"] = CollabJsonValue.IntNum(part.zOffset.toLong())
        return CollabJsonValue.Obj(map)
    }

    private fun packToJsonObj(
        env: MirrorAvatarPackEnvelope,
        includePackId: Boolean,
    ): CollabJsonValue.Obj {
        val map = LinkedHashMap<String, CollabJsonValue>()
        if (env.authorLabel != null) {
            map["authorLabel"] = CollabJsonValue.Str(env.authorLabel)
        }
        map["createdAtMs"] = CollabJsonValue.IntNum(env.createdAtMs)
        if (env.customBones.isNotEmpty()) {
            map["customBones"] =
                CollabJsonValue.Arr(
                    env.customBones.map { b ->
                        CollabJsonValue.Obj(
                            linkedMapOf(
                                "boneId" to CollabJsonValue.Str(b.boneId),
                                "parentBoneId" to
                                    (b.parentBoneId?.let(CollabJsonValue::Str)
                                        ?: CollabJsonValue.Null),
                                "pivot" to
                                    CollabJsonValue.Arr(
                                        listOf(
                                            CollabJsonValue.DoubleNum(b.pivot.x),
                                            CollabJsonValue.DoubleNum(b.pivot.y),
                                        )
                                    ),
                            )
                        )
                    }
                )
        }
        if (env.customClipMasks.isNotEmpty()) {
            map["customClipMasks"] =
                CollabJsonValue.Arr(
                    env.customClipMasks.map { m ->
                        CollabJsonValue.Obj(
                            linkedMapOf(
                                "clipPathD" to CollabJsonValue.Str(m.clipPathD),
                                "maskId" to CollabJsonValue.Str(m.maskId),
                                "targetSlots" to
                                    CollabJsonValue.Arr(
                                        m.targetSlots.sorted().map(CollabJsonValue::Str)
                                    ),
                            )
                        )
                    }
                )
        }
        if (env.customClips.isNotEmpty()) {
            map["customClips"] = CollabJsonValue.Arr(env.customClips.map(::clipToJsonObj))
        }
        map["format"] = CollabJsonValue.Str(env.format)
        if (env.giftedIdentity != null) {
            map["giftedIdentity"] = identityToJsonObj(env.giftedIdentity)
        }
        map["kind"] = CollabJsonValue.Str(env.kind.wireName)
        if (includePackId) {
            map["packId"] = CollabJsonValue.Str(env.packId)
        }
        map["parts"] =
            CollabJsonValue.Arr(env.parts.map { partToJsonObj(it, includePartId = true) })
        if (env.previewClipId != null) {
            map["previewClipId"] = CollabJsonValue.Str(env.previewClipId)
        }
        map["schemaVersion"] = CollabJsonValue.IntNum(env.schemaVersion.toLong())
        map["title"] = CollabJsonValue.Str(env.title)
        return CollabJsonValue.Obj(map)
    }

    internal fun clipToJsonObj(clip: MirrorAnimationClip): CollabJsonValue.Obj {
        val map = LinkedHashMap<String, CollabJsonValue>()
        map["blendMode"] = CollabJsonValue.Str(clip.blendMode.wireName)
        map["boneTracks"] =
            CollabJsonValue.Arr(
                clip.boneTracks.map { bt ->
                    CollabJsonValue.Obj(
                        linkedMapOf(
                            "boneId" to CollabJsonValue.Str(bt.boneId),
                            "keyframes" to
                                CollabJsonValue.Arr(
                                    bt.keyframes.map { kf ->
                                        CollabJsonValue.Obj(
                                            linkedMapOf(
                                                "easing" to CollabJsonValue.Str(kf.easing.wireName),
                                                "timeMs" to CollabJsonValue.IntNum(kf.timeMs),
                                                "value" to CollabJsonValue.DoubleNum(kf.value),
                                            )
                                        )
                                    }
                                ),
                            "property" to CollabJsonValue.Str(bt.property.wireName),
                        )
                    )
                }
            )
        map["clipId"] = CollabJsonValue.Str(clip.clipId)
        map["durationMs"] = CollabJsonValue.IntNum(clip.durationMs)
        map["layer"] = CollabJsonValue.IntNum(clip.layer.toLong())
        map["playbackMode"] = CollabJsonValue.Str(clip.playbackMode.wireName)
        map["priority"] = CollabJsonValue.IntNum(clip.priority.toLong())
        map["slotOverrides"] =
            CollabJsonValue.Arr(
                clip.slotOverrides.map { st ->
                    CollabJsonValue.Obj(
                        linkedMapOf(
                            "channel" to CollabJsonValue.Str(st.channel),
                            "keyframes" to
                                CollabJsonValue.Arr(
                                    st.keyframes.map { kf ->
                                        CollabJsonValue.Obj(
                                            linkedMapOf(
                                                "partId" to
                                                    (kf.partId?.let(CollabJsonValue::Str)
                                                        ?: CollabJsonValue.Null),
                                                "timeMs" to CollabJsonValue.IntNum(kf.timeMs),
                                            )
                                        )
                                    }
                                ),
                        )
                    )
                }
            )
        map["staticHeroMs"] = CollabJsonValue.IntNum(clip.staticHeroMs)
        map["suppressWhenReducedMotion"] = CollabJsonValue.Bool(clip.suppressWhenReducedMotion)
        map["usePhaseOffset"] = CollabJsonValue.Bool(clip.usePhaseOffset)
        return CollabJsonValue.Obj(map)
    }

    private data class DecodedPackHeader(
        val format: String,
        val schemaVersion: Int,
        val packId: String,
        val kind: MirrorPackKind,
        val title: String,
        val authorLabel: String?,
        val createdAtMs: Long,
        val previewClipId: String?,
    )

    private fun decodePackHeader(
        root: Map<String, CollabJsonValue>
    ): Pair<DecodedPackHeader?, String?> {
        val format = root["format"]?.asStringOrNull()
        if (format != MirrorPolicy.PACK_FORMAT_ID) return null to "unsupported_pack_format"
        val schemaVer = root["schemaVersion"]?.asLongOrNull()?.toInt()
        if (schemaVer != MirrorPolicy.SCHEMA_VERSION) return null to "unsupported_schema_version"
        val packId = root["packId"]?.asStringOrNull() ?: return null to "missing_pack_id"
        val kind =
            root["kind"]?.asStringOrNull()?.let(MirrorPackKind::fromWireName)
                ?: return null to "invalid_pack_kind"
        val title = root["title"]?.asStringOrNull()?.trim().orEmpty()
        if (title.isEmpty() || title.length > 80) return null to "invalid_pack_title"
        val authorLabel =
            optBoundedString(root["authorLabel"], maxLen = 64)
                ?: return null to "invalid_author_label"
        val createdAtMs = root["createdAtMs"]?.asLongOrNull() ?: return null to "missing_created_at"
        if (createdAtMs < 0L) return null to "invalid_created_at"
        val previewBox =
            optBoundedString(root["previewClipId"], maxLen = 48)
                ?: return null to "invalid_preview_clip_id"
        val previewClipId = previewBox.value
        if (previewClipId != null && !MirrorPolicy.isValidIdentifier(previewClipId, 2, 48)) {
            return null to "invalid_preview_clip_id"
        }
        return DecodedPackHeader(
            format = format,
            schemaVersion = schemaVer,
            packId = packId,
            kind = kind,
            title = title,
            authorLabel = authorLabel.value,
            createdAtMs = createdAtMs,
            previewClipId = previewClipId,
        ) to null
    }

    private fun decodeOptionalGiftedIdentity(
        raw: CollabJsonValue?
    ): Pair<MirrorIdentityDescriptor?, String?> {
        if (raw == null || raw == CollabJsonValue.Null) return null to null
        val idObj =
            (raw as? CollabJsonValue.Obj)?.entries ?: return null to "invalid_gifted_identity"
        val idRes = decodeIdentityFromMap(idObj)
        return if (idRes.identity != null) idRes.identity to null
        else null to (idRes.errorReason ?: "invalid_gifted_identity")
    }

    private fun decodeAndVerifyPackEntries(
        root: Map<String, CollabJsonValue>,
        baseSkeleton: List<MirrorBoneDefinition>,
    ): MirrorPackValidationResult {
        val (hdr, hdrErr) = decodePackHeader(root)
        if (hdr == null) return invalidPack(hdrErr ?: "invalid_pack_header")

        val rawParts =
            (root["parts"] as? CollabJsonValue.Arr)?.items
                ?: return invalidPack("missing_parts_array")
        if (rawParts.size > MirrorPolicy.MAX_PARTS_PER_PACK) {
            return invalidPack("too_many_parts_in_pack")
        }
        val decodedParts = decodeAndVerifyPackParts(rawParts)
        if (decodedParts.errorReason != null) return invalidPack(decodedParts.errorReason)

        val customBones =
            decodeCustomBones(root["customBones"]) ?: return invalidPack("invalid_custom_bones")
        val boneCheck = MirrorAnimationRig.validateAndOrderBones(baseSkeleton, customBones)
        if (!boneCheck.valid) return invalidPack(boneCheck.errorReason ?: "invalid_bone_hierarchy")

        val customMasks =
            decodeCustomClipMasks(root["customClipMasks"])
                ?: return invalidPack("invalid_custom_clip_masks")
        val customClips =
            decodeCustomClips(root["customClips"]) ?: return invalidPack("invalid_custom_clips")

        val (giftedIdentity, giftErr) = decodeOptionalGiftedIdentity(root["giftedIdentity"])
        if (giftErr != null) return invalidPack(giftErr)

        validatePackKindConstraints(
                hdr.kind,
                decodedParts.uniqueParts,
                customClips,
                giftedIdentity,
            )
            ?.let {
                return invalidPack(it)
            }

        val wireCandidate =
            MirrorAvatarPackEnvelope(
                format = hdr.format,
                schemaVersion = hdr.schemaVersion,
                packId = hdr.packId,
                kind = hdr.kind,
                title = hdr.title,
                authorLabel = hdr.authorLabel,
                createdAtMs = hdr.createdAtMs,
                parts = decodedParts.wireParts,
                customBones = customBones,
                customClipMasks = customMasks,
                customClips = customClips,
                giftedIdentity = giftedIdentity,
                previewClipId = hdr.previewClipId,
            )
        val expectedPackId = computeContentAddressedPackId(wireCandidate)
        if (hdr.packId != expectedPackId) {
            return MirrorPackValidationResult(false, null, "pack_sha256_mismatch", expectedPackId)
        }
        return MirrorPackValidationResult(
            valid = true,
            envelope = wireCandidate.copy(parts = decodedParts.uniqueParts),
            errorReason = null,
            computedPackId = expectedPackId,
            deduplicatedPartIds = decodedParts.deduplicatedIds,
        )
    }

    private fun validatePackKindConstraints(
        kind: MirrorPackKind,
        parts: List<MirrorPartDefinition>,
        clips: List<MirrorAnimationClip>,
        giftedIdentity: MirrorIdentityDescriptor?,
    ): String? =
        when (kind) {
            MirrorPackKind.SINGLE_PART_GIFT ->
                if (parts.size != 1) "single_part_gift_requires_exactly_one_part" else null
            MirrorPackKind.FULL_AVATAR_GIFT ->
                if (giftedIdentity == null) "full_avatar_gift_requires_identity" else null
            MirrorPackKind.COMMUNITY_PACK ->
                if (parts.isEmpty() && clips.isEmpty()) "empty_community_pack" else null
        }

    private data class DecodedPackParts(
        val wireParts: List<MirrorPartDefinition>,
        val uniqueParts: List<MirrorPartDefinition>,
        val deduplicatedIds: List<String>,
        val errorReason: String?,
    )

    private fun decodeAndVerifyPackParts(rawParts: List<CollabJsonValue>): DecodedPackParts {
        val wireList = ArrayList<MirrorPartDefinition>(rawParts.size)
        val seen = LinkedHashMap<String, MirrorPartDefinition>()
        val deduped = ArrayList<String>()
        for (raw in rawParts) {
            val partByteSize = raw.toCanonicalJson().encodeToByteArray().size
            val entries =
                (raw as? CollabJsonValue.Obj)?.entries
                    ?: return DecodedPackParts(
                        emptyList(),
                        emptyList(),
                        emptyList(),
                        "malformed_part_object",
                    )
            val part =
                decodePartFromMap(entries)
                    ?: return DecodedPackParts(
                        emptyList(),
                        emptyList(),
                        emptyList(),
                        "invalid_part_schema",
                    )
            val sandbox = MirrorPathSandbox.validatePart(part, serializedByteCount = partByteSize)
            if (!sandbox.valid) {
                return DecodedPackParts(
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    sandbox.errorReason ?: "part_sandbox_rejected",
                )
            }
            if (!part.partId.startsWith("vp1:")) {
                return DecodedPackParts(
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    "custom_part_requires_vp1_sha256_id",
                )
            }
            val expectedPartId = computeContentAddressedPartId(part)
            if (part.partId != expectedPartId) {
                return DecodedPackParts(
                    emptyList(),
                    emptyList(),
                    emptyList(),
                    "part_sha256_mismatch",
                )
            }
            wireList.add(part)
            if (part.partId in seen) {
                deduped.add(part.partId)
            } else {
                seen[part.partId] = part
            }
        }
        return DecodedPackParts(wireList, seen.values.toList(), deduped, null)
    }

    private fun decodePartFromMap(e: Map<String, CollabJsonValue>): MirrorPartDefinition? {
        val partId = e["partId"]?.asStringOrNull() ?: return null
        val name = e["name"]?.asStringOrNull() ?: return null
        val slot = e["slot"]?.asStringOrNull() ?: return null
        val boneId = e["boneId"]?.asStringOrNull() ?: "head"
        val zOffset = (e["zOffset"]?.asLongOrNull() ?: 0L).toInt()
        val baseZIndex = optInt(e["baseZIndex"]) ?: return null
        val anchor = decodePoint(e["anchorPoint"]) ?: MirrorPoint(128.0, 128.0)
        val clipMaskIds = decodeStringList(e["clipMaskIds"]) ?: emptyList()
        val speciesCompat =
            if (e["speciesCompatibility"] == null) emptySet()
            else (decodeStringList(e["speciesCompatibility"]) ?: return null).toSet()
        val fallbackId = optBoundedString(e["fallbackPartId"], 72)?.value
        val tintRoles = decodeStringMap(e["tintRoles"]) ?: emptyMap()
        val rawPaths = (e["paths"] as? CollabJsonValue.Arr)?.items ?: return null
        val paths = rawPaths.map { decodePrimitive(it) ?: return null }
        return MirrorPartDefinition(
            partId = partId,
            name = name,
            slot = slot,
            speciesCompatibility = speciesCompat,
            baseZIndex = baseZIndex.value,
            zOffset = zOffset,
            boneId = boneId,
            anchorPoint = anchor,
            clipMaskIds = clipMaskIds,
            tintRoles = tintRoles,
            fallbackPartId = fallbackId,
            paths = paths,
        )
    }

    private fun gradientToJsonObj(grad: MirrorGradientSpec): CollabJsonValue.Obj {
        val m = LinkedHashMap<String, CollabJsonValue>()
        m["kind"] = CollabJsonValue.Str(grad.kind.wireName)
        if (grad.kind == MirrorGradientKind.RADIAL) {
            m["r"] = CollabJsonValue.DoubleNum(grad.radius)
        }
        m["stops"] =
            CollabJsonValue.Arr(
                grad.stops.map { s ->
                    CollabJsonValue.Obj(
                        linkedMapOf(
                            "c" to CollabJsonValue.Str(s.colorRef),
                            "o" to CollabJsonValue.DoubleNum(s.offset),
                            "op" to CollabJsonValue.DoubleNum(s.opacity),
                        )
                    )
                }
            )
        m["x0"] = CollabJsonValue.DoubleNum(grad.x0)
        if (grad.kind == MirrorGradientKind.LINEAR) {
            m["x1"] = CollabJsonValue.DoubleNum(grad.x1)
        }
        m["y0"] = CollabJsonValue.DoubleNum(grad.y0)
        if (grad.kind == MirrorGradientKind.LINEAR) {
            m["y1"] = CollabJsonValue.DoubleNum(grad.y1)
        }
        return CollabJsonValue.Obj(m)
    }

    private fun shadowToJsonObj(sh: MirrorShadowSpec): CollabJsonValue.Obj =
        CollabJsonValue.Obj(
            linkedMapOf(
                "b" to CollabJsonValue.DoubleNum(sh.blur),
                "c" to CollabJsonValue.Str(sh.colorRef),
                "dx" to CollabJsonValue.DoubleNum(sh.dx),
                "dy" to CollabJsonValue.DoubleNum(sh.dy),
                "op" to CollabJsonValue.DoubleNum(sh.opacity),
            )
        )

    private fun decodeGradient(raw: CollabJsonValue?): MirrorGradientSpec? {
        if (raw == null || raw == CollabJsonValue.Null) return null
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val kind = m["kind"]?.asStringOrNull()?.let(MirrorGradientKind::fromWireName) ?: return null
        val x0 = jsonDouble(m["x0"]) ?: return null
        val y0 = jsonDouble(m["y0"]) ?: return null
        val x1 = jsonDouble(m["x1"]) ?: 0.0
        val y1 = jsonDouble(m["y1"]) ?: 0.0
        val radius = jsonDouble(m["r"]) ?: 0.0
        val rawStops = (m["stops"] as? CollabJsonValue.Arr)?.items ?: return null
        val stops = rawStops.map { item ->
            val sm = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val offset = jsonDouble(sm["o"]) ?: return null
            val colorRef = sm["c"]?.asStringOrNull() ?: return null
            val opacity = jsonDouble(sm["op"]) ?: 1.0
            MirrorGradientStop(offset, colorRef, opacity)
        }
        return MirrorGradientSpec(kind, x0, y0, x1, y1, radius, stops)
    }

    private fun decodeShadow(raw: CollabJsonValue?): MirrorShadowSpec? {
        if (raw == null || raw == CollabJsonValue.Null) return null
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val dx = jsonDouble(m["dx"]) ?: return null
        val dy = jsonDouble(m["dy"]) ?: return null
        val blur = jsonDouble(m["b"]) ?: return null
        val colorRef = m["c"]?.asStringOrNull() ?: "line_ink"
        val opacity = jsonDouble(m["op"]) ?: 0.24
        return MirrorShadowSpec(dx, dy, blur, colorRef, opacity)
    }

    private fun decodePrimitive(raw: CollabJsonValue): MirrorVectorPrimitive? {
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val d = m["d"]?.asStringOrNull() ?: return null
        val fillRole = optBoundedString(m["fillRole"], 32)?.value
        val strokeRole = optBoundedString(m["strokeRole"], 32)?.value
        val strokeWidth = jsonDouble(m["strokeWidth"]) ?: 0.0
        val fillRule =
            (m["fillRule"]?.asStringOrNull() ?: "nonzero").let(MirrorFillRule::fromWireName)
                ?: return null
        val lineCap =
            (m["lineCap"]?.asStringOrNull() ?: "round").let(MirrorLineCap::fromWireName)
                ?: return null
        val opacity = jsonDouble(m["opacity"]) ?: 1.0
        val fillGradient =
            if (m["fillGradient"] != null && m["fillGradient"] != CollabJsonValue.Null) {
                decodeGradient(m["fillGradient"]) ?: return null
            } else {
                null
            }
        val shadow =
            if (m["shadow"] != null && m["shadow"] != CollabJsonValue.Null) {
                decodeShadow(m["shadow"]) ?: return null
            } else {
                null
            }
        return MirrorVectorPrimitive(
            d,
            fillRole,
            strokeRole,
            strokeWidth,
            fillRule,
            lineCap,
            opacity,
            fillGradient,
            shadow,
        )
    }

    private fun decodeCustomBones(raw: CollabJsonValue?): List<MirrorBoneDefinition>? {
        if (raw == null || raw == CollabJsonValue.Null) return emptyList()
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        if (items.size > MirrorPolicy.MAX_CUSTOM_BONES_PER_PACK) return null
        return items.map { item ->
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val boneId = m["boneId"]?.asStringOrNull() ?: return null
            val parent = optBoundedString(m["parentBoneId"], 40) ?: return null
            val pivot = decodePoint(m["pivot"]) ?: return null
            MirrorBoneDefinition(boneId, parent.value, pivot)
        }
    }

    private fun decodeCustomClipMasks(raw: CollabJsonValue?): List<MirrorClipMaskDefinition>? {
        if (raw == null || raw == CollabJsonValue.Null) return emptyList()
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        if (items.size > 16) return null
        return items.map { item ->
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val maskId = m["maskId"]?.asStringOrNull() ?: return null
            if (!MirrorPolicy.isValidIdentifier(maskId, 3, 48)) return null
            val targets = decodeStringList(m["targetSlots"]) ?: return null
            if (targets.isEmpty() || !targets.all(MirrorPolicy::isValidOpenSlotName)) return null
            val pathD = m["clipPathD"]?.asStringOrNull() ?: return null
            if (!MirrorPathSandbox.parsePathData(pathD).valid) return null
            MirrorClipMaskDefinition(maskId, targets.toSet(), pathD)
        }
    }

    private fun decodeCustomClips(raw: CollabJsonValue?): List<MirrorAnimationClip>? {
        if (raw == null || raw == CollabJsonValue.Null) return emptyList()
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        if (items.size > MirrorPolicy.MAX_CLIPS_PER_PACK) return null
        return items.map { decodeSingleClip(it) ?: return null }
    }

    private fun decodeSingleClip(raw: CollabJsonValue): MirrorAnimationClip? {
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val clipId = m["clipId"]?.asStringOrNull() ?: return null
        if (!MirrorPolicy.isValidIdentifier(clipId, 2, 48)) return null
        val layer = (m["layer"]?.asLongOrNull() ?: 1L).toInt()
        if (layer !in 0..8) return null
        val priority = (m["priority"]?.asLongOrNull() ?: 0L).toInt()
        val blendMode =
            (m["blendMode"]?.asStringOrNull() ?: "override").let(MirrorBlendMode::fromWireName)
                ?: return null
        val playback =
            (m["playbackMode"]?.asStringOrNull() ?: "loop").let(MirrorPlaybackMode::fromWireName)
                ?: return null
        val durationMs = m["durationMs"]?.asLongOrNull() ?: return null
        if (durationMs !in 1L..60_000L) return null
        val staticHeroMs = m["staticHeroMs"]?.asLongOrNull() ?: 0L
        if (staticHeroMs !in 0L..durationMs) return null
        val usePhase = m["usePhaseOffset"]?.asBoolOrNull() ?: false
        val suppressReduced = m["suppressWhenReducedMotion"]?.asBoolOrNull() ?: false
        val boneTracks = decodeBoneTracks(m["boneTracks"], durationMs) ?: return null
        val slotOverrides = decodeSlotOverrides(m["slotOverrides"], durationMs) ?: return null
        return MirrorAnimationClip(
            clipId = clipId,
            layer = layer,
            priority = priority,
            blendMode = blendMode,
            playbackMode = playback,
            durationMs = durationMs,
            staticHeroMs = staticHeroMs,
            usePhaseOffset = usePhase,
            suppressWhenReducedMotion = suppressReduced,
            boneTracks = boneTracks,
            slotOverrides = slotOverrides,
        )
    }

    private fun decodeBoneTracks(raw: CollabJsonValue?, durationMs: Long): List<MirrorBoneTrack>? {
        if (raw == null || raw == CollabJsonValue.Null) return emptyList()
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        if (items.size > 64) return null
        return items.map { item ->
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val boneId = m["boneId"]?.asStringOrNull() ?: return null
            if (!MirrorPolicy.isValidIdentifier(boneId, 2, 40)) return null
            val prop =
                m["property"]?.asStringOrNull()?.let(MirrorAnimProperty::fromWireName)
                    ?: return null
            val rawKfs = (m["keyframes"] as? CollabJsonValue.Arr)?.items ?: return null
            if (rawKfs.isEmpty() || rawKfs.size > 64) return null
            val kfs = rawKfs.map { kfRaw ->
                val km = (kfRaw as? CollabJsonValue.Obj)?.entries ?: return null
                val t = km["timeMs"]?.asLongOrNull() ?: return null
                if (t !in 0L..durationMs) return null
                val v = jsonDouble(km["value"]) ?: return null
                if (!v.isFinite() || v !in -360.0..360.0) return null
                val easing =
                    (km["easing"]?.asStringOrNull() ?: "linear").let(MirrorEasing::fromWireName)
                        ?: return null
                MirrorKeyframe(t, v, easing)
            }
            MirrorBoneTrack(boneId, prop, kfs)
        }
    }

    private fun decodeSlotOverrides(
        raw: CollabJsonValue?,
        durationMs: Long,
    ): List<MirrorSlotOverrideTrack>? {
        if (raw == null || raw == CollabJsonValue.Null) return emptyList()
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        if (items.size > 32) return null
        return items.map { item ->
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val channel = m["channel"]?.asStringOrNull() ?: return null
            val resolvedSlot = MirrorPolicy.resolveOverrideSlot(channel)
            if (!MirrorPolicy.isValidOpenSlotName(resolvedSlot)) return null
            val rawKfs = (m["keyframes"] as? CollabJsonValue.Arr)?.items ?: return null
            if (rawKfs.isEmpty() || rawKfs.size > 64) return null
            val kfs = rawKfs.map { kfRaw ->
                val km = (kfRaw as? CollabJsonValue.Obj)?.entries ?: return null
                val t = km["timeMs"]?.asLongOrNull() ?: return null
                if (t !in 0L..durationMs) return null
                val pid = optBoundedString(km["partId"], 72) ?: return null
                if (
                    pid.value != null &&
                        pid.value != MirrorPolicy.REMOVED_PART_SENTINEL &&
                        !MirrorPolicy.isValidIdentifier(pid.value, 3, 72)
                ) {
                    return null
                }
                MirrorSlotOverrideKeyframe(t, pid.value)
            }
            MirrorSlotOverrideTrack(channel, kfs)
        }
    }

    private data class BoxedOptString(val value: String?)

    private data class BoxedOptInt(val value: Int?)

    private fun optBoundedString(raw: CollabJsonValue?, maxLen: Int): BoxedOptString? =
        when (raw) {
            null,
            CollabJsonValue.Null -> BoxedOptString(null)
            is CollabJsonValue.Str -> {
                val trimmed = raw.value.trim()
                if (trimmed.length > maxLen) null else BoxedOptString(trimmed.ifEmpty { null })
            }
            else -> null
        }

    private fun optInt(raw: CollabJsonValue?): BoxedOptInt? =
        when (raw) {
            null,
            CollabJsonValue.Null -> BoxedOptInt(null)
            else -> raw.asLongOrNull()?.toInt()?.let(::BoxedOptInt)
        }

    private fun decodePoint(raw: CollabJsonValue?): MirrorPoint? {
        val arr = (raw as? CollabJsonValue.Arr)?.items ?: return null
        if (arr.size != 2) return null
        val x = jsonDouble(arr[0]) ?: return null
        val y = jsonDouble(arr[1]) ?: return null
        return MirrorPoint(x, y).takeIf { it.isFiniteAndInBounds() }
    }

    private fun decodeStringList(raw: CollabJsonValue?): List<String>? {
        val arr = (raw as? CollabJsonValue.Arr)?.items ?: return null
        return arr.map { it.asStringOrNull() ?: return null }
    }

    private fun decodeStringMap(raw: CollabJsonValue?): Map<String, String>? {
        val entries = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val out = LinkedHashMap<String, String>(entries.size)
        for ((k, v) in entries) {
            out[k] = v.asStringOrNull() ?: return null
        }
        return out
    }

    private fun jsonDouble(raw: CollabJsonValue?): Double? =
        when (raw) {
            is CollabJsonValue.DoubleNum -> raw.value.takeIf { it.isFinite() }
            is CollabJsonValue.IntNum -> raw.value.toDouble()
            else -> null
        }

    private fun invalidPack(reason: String): MirrorPackValidationResult =
        MirrorPackValidationResult(false, null, reason, null)
}
