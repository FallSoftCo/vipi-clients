package co.fallsoft.vipi.mirror

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

/**
 * Pure-JVM loader & decoder for the canonical Mirror v3 full-body per-species-fitted catalog
 * (`data/mirror/core-pack-v3.json.gz`, verified against [MirrorPolicy.CORE_PACK_V3_SHA256]).
 */
object MirrorV3CatalogCodec {
    private const val RESOURCE_PATH = "/mirror/core-pack-v3.json.gz"

    val CORE_PACK_V3: MirrorCatalog by lazy {
        val bytes =
            MirrorV3CatalogCodec::class.java.getResourceAsStream(RESOURCE_PATH)?.use {
                it.readBytes()
            } ?: error("Missing Mirror v3 pack resource at $RESOURCE_PATH")
        require(bytes.size <= MirrorPolicy.MAX_STARTER_V3_GZIP_BYTES) {
            "Mirror v3 pack gzipped size ${bytes.size} exceeds ${MirrorPolicy.MAX_STARTER_V3_GZIP_BYTES}"
        }
        val json = gunzipUtf8(bytes)
        val digest = MirrorPackCodec.sha256Hex(json)
        require(digest == MirrorPolicy.CORE_PACK_V3_SHA256) {
            "Mirror v3 pack SHA-256 mismatch: expected ${MirrorPolicy.CORE_PACK_V3_SHA256}, got $digest"
        }
        decodeCatalogJson(json) ?: error("Failed to decode Mirror v3 core pack JSON")
    }

    private val LEGACY_SPECIES_TO_V3: Map<String, String> =
        mapOf(
            "calico_cat" to "tuxedo_cat",
            "moon_bear" to "grizzly_bear",
            "lop_rabbit" to "cottontail_rabbit",
        )

    private val LEGACY_PART_TO_V3: Map<String, String> =
        mapOf(
            "beret" to "beret_guava",
            "beanie" to "beanie_knit",
            "sunhat" to "straw_sunhat",
            "turban" to "dastar_turban",
            "sweater" to "cozy_cardigan",
            "scarf_coat" to "cozy_cardigan",
            "hoodie" to "hoodie_cozy",
            "kimono_collar" to "linen_tunic",
            "glasses_round_wire" to "glasses_round",
            "glasses_sun_shades" to "cat_eye_glasses",
            "matcha_cup" to "coffee_cup",
            "headphones" to "canvas_tote",
            "lantern" to "umbrella",
            "crescent_moon" to "open_book",
            "ramen_bowl" to "boba_tea",
            "eyes_warm_almond" to "expr_eyes_calm_warm",
            "eyes_chill_round" to "expr_eyes_curious_tilt",
            "eyes_sleepy_closed" to "expr_eyes_sleepy_cozy",
            "brows_soft_arc" to "expr_brows_calm_warm",
            "brows_curious_tilt" to "expr_brows_curious_tilt",
            "brows_shiba_dots" to "brows_default",
            "mouth_warm_smile" to "expr_mouth_joyful_smile",
            "mouth_sip_smile" to "expr_mouth_calm_warm",
            "mouth_calm_rest" to "expr_mouth_sleepy_cozy",
        )

    private val LEGACY_CLIP_TO_V3: Map<String, String> =
        mapOf(
            "wave_hello" to "wave_hi",
            "morning_coffee" to "sip_coffee",
            "listening_vinyl" to "listening_music",
            "alone_time_sleepy" to "stargaze",
            "walkie_talk" to "wave_hi",
            "tickle_bounce" to "happy_hop",
        )

    /**
     * Upgrades legacy starter v2 species and wardrobe IDs to their v3 zero-stroke counterparts when
     * rendering or editing against [catalog], while acting as a strict no-op if IDs already exist
     * in [catalog] (preserving v2 `MirrorStarterAnimalPack` golden tests).
     */
    fun upgradeLegacyIdentity(
        identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog = CORE_PACK_V3,
    ): MirrorIdentityDescriptor {
        val nextSpecies =
            if (identity.speciesId in catalog.species) {
                identity.speciesId
            } else {
                LEGACY_SPECIES_TO_V3[identity.speciesId]?.takeIf { it in catalog.species }
                    ?: identity.speciesId
            }
        var partsChanged = false
        val nextParts = LinkedHashMap<String, String>(identity.parts.size)
        for ((slot, partId) in identity.parts) {
            if (partId == MirrorPolicy.REMOVED_PART_SENTINEL || partId in catalog.parts) {
                nextParts[slot] = partId
            } else {
                val mapped = LEGACY_PART_TO_V3[partId]
                if (mapped != null && catalog.parts[mapped]?.slot == slot) {
                    nextParts[slot] = mapped
                    partsChanged = true
                } else if (partId == "aura_morning_halo" || partId.startsWith("fx_")) {
                    partsChanged = true
                } else {
                    nextParts[slot] = partId
                }
            }
        }
        return if (nextSpecies == identity.speciesId && !partsChanged) {
            identity
        } else {
            identity.copy(speciesId = nextSpecies, parts = nextParts)
        }
    }

    fun upgradeLegacyClips(
        activeClips: List<MirrorActiveClipInstance>,
        catalog: MirrorCatalog = CORE_PACK_V3,
    ): List<MirrorActiveClipInstance> {
        if (activeClips.all { it.clipId in catalog.clips }) return activeClips
        return activeClips.map { inst ->
            if (inst.clipId in catalog.clips) {
                inst
            } else {
                val mapped = LEGACY_CLIP_TO_V3[inst.clipId]?.takeIf { it in catalog.clips }
                if (mapped != null) inst.copy(clipId = mapped) else inst
            }
        }
    }

    fun gunzipUtf8(gzBytes: ByteArray): String =
        GZIPInputStream(ByteArrayInputStream(gzBytes)).use {
            it.readBytes().toString(Charsets.UTF_8)
        }

    fun decodeCatalogJson(rawJson: String, expectedSha256: String? = null): MirrorCatalog? {
        if (expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {
            return null
        }
        val root =
            (CollabJsonValue.parse(rawJson, maxChars = 16_777_216, maxArrayItems = 8_192)
                    as? CollabJsonValue.Obj)
                ?.entries ?: return null
        if (root["format"]?.asStringOrNull() != "vipi-mirror-core-pack-v3") return null
        val skeleton = decodeSkeleton(root["skeleton"]) ?: return null
        val clipMasks = decodeClipMasks(root["clipMasks"]) ?: return null
        val species = decodeSpecies(root["species"]) ?: return null
        val parts = decodeParts(root["parts"]) ?: return null
        val clips = decodeClips(root["clips"]) ?: return null
        val vbArr = (root["fullBodyViewBox"] as? CollabJsonValue.Arr)?.items
        val fullBodyVb =
            if (vbArr != null && vbArr.size == 2) {
                val w = jDouble(vbArr[0]) ?: MirrorPolicy.FULL_BODY_VIEWBOX_WIDTH
                val h = jDouble(vbArr[1]) ?: MirrorPolicy.FULL_BODY_VIEWBOX_HEIGHT
                w to h
            } else {
                MirrorPolicy.FULL_BODY_VIEWBOX_WIDTH to MirrorPolicy.FULL_BODY_VIEWBOX_HEIGHT
            }
        return MirrorCatalog(
            species = species,
            parts = parts,
            clips = clips,
            skeleton = skeleton,
            clipMasks = clipMasks,
            fullBodyViewBox = fullBodyVb,
        )
    }

    private fun decodeSkeleton(raw: CollabJsonValue?): List<MirrorBoneDefinition>? {
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        return items.map { item ->
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val bid = m["boneId"]?.asStringOrNull() ?: return null
            val pid = m["parentBoneId"]?.takeIf { it != CollabJsonValue.Null }?.asStringOrNull()
            val pv = decodePt(m["pivot"]) ?: return null
            MirrorBoneDefinition(bid, pid, pv)
        }
    }

    private fun decodeClipMasks(raw: CollabJsonValue?): Map<String, MirrorClipMaskDefinition>? {
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return emptyMap()
        val out = LinkedHashMap<String, MirrorClipMaskDefinition>(items.size)
        for (item in items) {
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val id = m["maskId"]?.asStringOrNull() ?: return null
            val d = m["clipPathD"]?.asStringOrNull() ?: return null
            val targets =
                (m["targetSlots"] as? CollabJsonValue.Arr)
                    ?.items
                    ?.mapNotNull { it.asStringOrNull() }
                    ?.toSet() ?: return null
            out[id] = MirrorClipMaskDefinition(id, targets, d)
        }
        return out
    }

    private fun decodeSpecies(raw: CollabJsonValue?): Map<String, MirrorSpeciesProfile>? {
        val entries = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val out = LinkedHashMap<String, MirrorSpeciesProfile>(entries.size)
        for ((sid, valNode) in entries) {
            val m = (valNode as? CollabJsonValue.Obj)?.entries ?: return null
            val displayName = m["displayName"]?.asStringOrNull() ?: return null
            val speciesClass = m["speciesClass"]?.asStringOrNull() ?: "mammal"
            val fullBody = m["fullBody"]?.asBoolOrNull() ?: false
            val defaultParts = decodeStrMap(m["defaultParts"]) ?: return null
            val defaultTints = decodeStrMap(m["defaultTints"]) ?: return null
            val crop =
                (m["portraitCrop"] as? CollabJsonValue.Obj)?.entries?.let { cm ->
                    MirrorPortraitCrop(
                        centerX = jDouble(cm["centerX"]) ?: 128.0,
                        centerY = jDouble(cm["centerY"]) ?: 116.0,
                        size = jDouble(cm["size"]) ?: 192.0,
                    )
                }
            val pivots = LinkedHashMap<String, MirrorPoint>()
            (m["bonePivots"] as? CollabJsonValue.Obj)?.entries?.forEach { (bk, bv) ->
                decodePt(bv)?.let { pivots[bk] = it }
            }
            val byAngle = LinkedHashMap<String, Map<String, String>>()
            (m["defaultPartsByAngle"] as? CollabJsonValue.Obj)?.entries?.forEach { (ang, rawMap) ->
                decodeStrMap(rawMap)?.let { byAngle[ang] = it }
            }
            val family =
                m["family"]?.asStringOrNull()?.let(MirrorSpeciesFamily::fromWireName)
                    ?: MirrorSpeciesFamily.WOODLAND
            val biome =
                m["biome"]?.asStringOrNull()?.let(MirrorOutfitBiome::fromWireName)
                    ?: MirrorOutfitBiome.UNIVERSAL
            out[sid] =
                MirrorSpeciesProfile(
                    speciesId = sid,
                    displayName = displayName,
                    defaultParts = defaultParts,
                    defaultTints = defaultTints,
                    speciesClass = speciesClass,
                    fullBody = fullBody,
                    portraitCrop = crop,
                    bonePivots = pivots,
                    defaultPartsByAngle = byAngle,
                    family = family,
                    biome = biome,
                )
        }
        return out
    }

    private fun decodeParts(raw: CollabJsonValue?): Map<String, MirrorPartDefinition>? {
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        val out = LinkedHashMap<String, MirrorPartDefinition>(items.size)
        for (item in items) {
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val partId = m["partId"]?.asStringOrNull() ?: return null
            val name = m["name"]?.asStringOrNull() ?: return null
            val slot = m["slot"]?.asStringOrNull() ?: return null
            val boneId = m["boneId"]?.asStringOrNull() ?: "head"
            val baseZ = m["baseZIndex"]?.asLongOrNull()?.toInt()
            val zOff = (m["zOffset"]?.asLongOrNull() ?: 0L).toInt()
            val anchor = decodePt(m["anchorPoint"]) ?: MirrorPoint(128.0, 128.0)
            val masks =
                (m["clipMaskIds"] as? CollabJsonValue.Arr)?.items?.mapNotNull {
                    it.asStringOrNull()
                } ?: emptyList()
            val tintRoles = decodeStrMap(m["tintRoles"]) ?: emptyMap()
            val paths =
                (m["paths"] as? CollabJsonValue.Arr)?.items?.map {
                    decodePrim(it) ?: return null
                } ?: return null
            val fits = decodeSpeciesFits(m["speciesFits"]) ?: return null
            val biome =
                m["biome"]?.asStringOrNull()?.let(MirrorOutfitBiome::fromWireName)
                    ?: MirrorOutfitBiome.UNIVERSAL
            out[partId] =
                MirrorPartDefinition(
                    partId = partId,
                    name = name,
                    slot = slot,
                    baseZIndex = baseZ,
                    zOffset = zOff,
                    boneId = boneId,
                    anchorPoint = anchor,
                    clipMaskIds = masks,
                    tintRoles = tintRoles,
                    paths = paths,
                    speciesFits = fits,
                    biome = biome,
                )
        }
        return out
    }

    private fun decodeSpeciesFits(raw: CollabJsonValue?): Map<String, MirrorSpeciesFit>? {
        if (raw == null || raw == CollabJsonValue.Null) return emptyMap()
        val entries = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val out = LinkedHashMap<String, MirrorSpeciesFit>(entries.size)
        for ((sid, fVal) in entries) {
            val fm = (fVal as? CollabJsonValue.Obj)?.entries ?: return null
            val paths =
                (fm["paths"] as? CollabJsonValue.Arr)?.items?.map {
                    decodePrim(it) ?: return null
                }
            val masks =
                (fm["clipMaskIds"] as? CollabJsonValue.Arr)?.items?.mapNotNull {
                    it.asStringOrNull()
                }
            out[sid] =
                MirrorSpeciesFit(
                    paths = paths,
                    boneId = fm["boneId"]?.asStringOrNull(),
                    zOffset = fm["zOffset"]?.asLongOrNull()?.toInt(),
                    tx = jDouble(fm["tx"]) ?: 0.0,
                    ty = jDouble(fm["ty"]) ?: 0.0,
                    scaleX = jDouble(fm["scaleX"]) ?: 1.0,
                    scaleY = jDouble(fm["scaleY"]) ?: 1.0,
                    rotationDeg = jDouble(fm["rotationDeg"]) ?: 0.0,
                    hidden = fm["hidden"]?.asBoolOrNull() ?: false,
                    clipMaskIds = masks,
                )
        }
        return out
    }

    private fun decodePrim(raw: CollabJsonValue): MirrorVectorPrimitive? {
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val d = m["d"]?.asStringOrNull() ?: return null
        val fillRole = m["fillRole"]?.takeIf { it != CollabJsonValue.Null }?.asStringOrNull()
        val strokeRole = m["strokeRole"]?.takeIf { it != CollabJsonValue.Null }?.asStringOrNull()
        val strokeWidth = jDouble(m["strokeWidth"]) ?: 0.0
        val fillRule =
            (m["fillRule"]?.asStringOrNull() ?: "nonzero").let(MirrorFillRule::fromWireName)
                ?: return null
        val lineCap =
            (m["lineCap"]?.asStringOrNull() ?: "round").let(MirrorLineCap::fromWireName)
                ?: return null
        val opacity = jDouble(m["opacity"]) ?: 1.0
        val boneId = m["boneId"]?.takeIf { it != CollabJsonValue.Null }?.asStringOrNull()
        val grad = m["fillGradient"]?.takeIf { it != CollabJsonValue.Null }?.let(::decodeGrad)
        val shadow = m["shadow"]?.takeIf { it != CollabJsonValue.Null }?.let(::decodeShadow)
        return MirrorVectorPrimitive(
            d = d,
            fillRole = fillRole,
            strokeRole = strokeRole,
            strokeWidth = strokeWidth,
            fillRule = fillRule,
            lineCap = lineCap,
            opacity = opacity,
            fillGradient = grad,
            shadow = shadow,
            boneId = boneId,
        )
    }

    private fun decodeGrad(raw: CollabJsonValue): MirrorGradientSpec? {
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val kind = m["kind"]?.asStringOrNull()?.let(MirrorGradientKind::fromWireName) ?: return null
        val x0 = jDouble(m["x0"]) ?: return null
        val y0 = jDouble(m["y0"]) ?: return null
        val x1 = jDouble(m["x1"]) ?: 0.0
        val y1 = jDouble(m["y1"]) ?: 0.0
        val radius = jDouble(m["r"]) ?: 0.0
        val stops =
            (m["stops"] as? CollabJsonValue.Arr)?.items?.map { st ->
                val sm = (st as? CollabJsonValue.Obj)?.entries ?: return null
                MirrorGradientStop(
                    offset = jDouble(sm["o"]) ?: return null,
                    colorRef = sm["c"]?.asStringOrNull() ?: return null,
                    opacity = jDouble(sm["op"]) ?: 1.0,
                )
            } ?: return null
        return MirrorGradientSpec(kind, x0, y0, x1, y1, radius, stops)
    }

    private fun decodeShadow(raw: CollabJsonValue): MirrorShadowSpec? {
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        return MirrorShadowSpec(
            dx = jDouble(m["dx"]) ?: return null,
            dy = jDouble(m["dy"]) ?: return null,
            blur = jDouble(m["b"]) ?: return null,
            colorRef = m["c"]?.asStringOrNull() ?: "line_ink",
            opacity = jDouble(m["op"]) ?: 0.24,
        )
    }

    private fun decodeClips(raw: CollabJsonValue?): Map<String, MirrorAnimationClip>? {
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        val out = LinkedHashMap<String, MirrorAnimationClip>(items.size)
        for (item in items) {
            val clip = decodeSingleClip(item) ?: return null
            out[clip.clipId] = clip
        }
        return out
    }

    private fun decodeSingleClip(raw: CollabJsonValue): MirrorAnimationClip? {
        val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val clipId = m["clipId"]?.asStringOrNull() ?: return null
        val durationMs = m["durationMs"]?.asLongOrNull() ?: return null
        val blend =
            (m["blendMode"]?.asStringOrNull() ?: "override").let(MirrorBlendMode::fromWireName)
                ?: return null
        val playback =
            (m["playbackMode"]?.asStringOrNull() ?: "loop").let(MirrorPlaybackMode::fromWireName)
                ?: return null
        val boneTracks = decodeClipBoneTracks(m["boneTracks"]) ?: return null
        val slotTracks = decodeClipSlotTracks(m["slotOverrides"]) ?: return null
        return MirrorAnimationClip(
            clipId = clipId,
            layer = (m["layer"]?.asLongOrNull() ?: 1L).toInt(),
            priority = (m["priority"]?.asLongOrNull() ?: 0L).toInt(),
            blendMode = blend,
            playbackMode = playback,
            durationMs = durationMs,
            staticHeroMs = m["staticHeroMs"]?.asLongOrNull() ?: 0L,
            usePhaseOffset = m["usePhaseOffset"]?.asBoolOrNull() ?: false,
            suppressWhenReducedMotion = m["suppressWhenReducedMotion"]?.asBoolOrNull() ?: false,
            boneTracks = boneTracks,
            slotOverrides = slotTracks,
        )
    }

    private fun decodeClipBoneTracks(raw: CollabJsonValue?): List<MirrorBoneTrack>? {
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return emptyList()
        return items.map { bt ->
            val bm = (bt as? CollabJsonValue.Obj)?.entries ?: return null
            val prop =
                bm["property"]?.asStringOrNull()?.let(MirrorAnimProperty::fromWireName)
                    ?: return null
            val kfs = decodeBoneKeyframes(bm["keyframes"]) ?: return null
            MirrorBoneTrack(bm["boneId"]?.asStringOrNull() ?: return null, prop, kfs)
        }
    }

    private fun decodeBoneKeyframes(raw: CollabJsonValue?): List<MirrorKeyframe>? {
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return null
        return items.map { kf ->
            val km = (kf as? CollabJsonValue.Obj)?.entries ?: return null
            MirrorKeyframe(
                timeMs = km["timeMs"]?.asLongOrNull() ?: return null,
                value = jDouble(km["value"]) ?: return null,
                easing =
                    (km["easing"]?.asStringOrNull() ?: "linear").let(MirrorEasing::fromWireName)
                        ?: return null,
            )
        }
    }

    private fun decodeClipSlotTracks(raw: CollabJsonValue?): List<MirrorSlotOverrideTrack>? {
        val items = (raw as? CollabJsonValue.Arr)?.items ?: return emptyList()
        return items.map { st ->
            val sm = (st as? CollabJsonValue.Obj)?.entries ?: return null
            val kfs =
                (sm["keyframes"] as? CollabJsonValue.Arr)?.items?.map { kf ->
                    val km = (kf as? CollabJsonValue.Obj)?.entries ?: return null
                    MirrorSlotOverrideKeyframe(
                        timeMs = km["timeMs"]?.asLongOrNull() ?: return null,
                        partId =
                            km["partId"]?.takeIf { it != CollabJsonValue.Null }?.asStringOrNull(),
                    )
                } ?: return null
            MirrorSlotOverrideTrack(sm["channel"]?.asStringOrNull() ?: return null, kfs)
        }
    }

    private fun decodePt(raw: CollabJsonValue?): MirrorPoint? {
        val arr = (raw as? CollabJsonValue.Arr)?.items ?: return null
        if (arr.size != 2) return null
        val x = jDouble(arr[0]) ?: return null
        val y = jDouble(arr[1]) ?: return null
        return MirrorPoint(x, y)
    }

    private fun decodeStrMap(raw: CollabJsonValue?): Map<String, String>? {
        val entries = (raw as? CollabJsonValue.Obj)?.entries ?: return null
        val out = LinkedHashMap<String, String>(entries.size)
        for ((k, v) in entries) out[k] = v.asStringOrNull() ?: return null
        return out
    }

    private fun jDouble(raw: CollabJsonValue?): Double? =
        when (raw) {
            is CollabJsonValue.DoubleNum -> raw.value.takeIf { it.isFinite() }
            is CollabJsonValue.IntNum -> raw.value.toDouble()
            else -> null
        }
}
