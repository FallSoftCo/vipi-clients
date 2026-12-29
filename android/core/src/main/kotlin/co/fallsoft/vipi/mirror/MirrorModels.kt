package co.fallsoft.vipi.mirror

import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Canonical protocol constants for Vipi's extensible layered & animatable `Mirror` vector avatar
 * engine (`Floor -1`), shared 1:1 with Swift `VipiCore` via
 * `qa/protocol/mirror-avatar-vectors-v1.json`.
 */
object MirrorPolicy {
    const val SCHEMA_VERSION: Int = 1
    const val PACK_FORMAT_ID: String = "vipi-avatar-pack-v1"
    const val PACK_MIME_TYPE: String = "application/x-vipi-avatar-pack"
    const val PACK_FILE_EXTENSION: String = ".vipiavatarpack"
    const val PACK_UTI: String = "co.fallsoft.vipi.avatarpack"

    const val VIEWBOX_SIZE: Double = 256.0
    const val FULL_BODY_VIEWBOX_WIDTH: Double = 256.0
    const val FULL_BODY_VIEWBOX_HEIGHT: Double = 340.0
    const val FULL_BODY_GROUND_Y: Double = 318.0
    const val OPTICAL_CENTER_X: Double = 128.0
    const val OPTICAL_CENTER_Y: Double = 128.0
    const val SAFE_PORTRAIT_RADIUS: Double = 104.0
    const val OUTER_MASK_RADIUS: Double = 120.0
    const val MAX_STARTER_V3_GZIP_BYTES: Int = 2_097_152
    const val CORE_PACK_V3_SHA256: String =
        "dbe53576b2cacf1083c1ff9c91c16a7d68072b9e613f8bc1b8b3d432b497ab6d"

    const val MIN_COORDINATE: Double = -512.0
    const val MAX_COORDINATE: Double = 768.0
    const val MAX_PART_BYTES: Int = 16_384
    const val MAX_PATHS_PER_PART: Int = 32
    const val MAX_COMMANDS_PER_PART: Int = 512
    const val MAX_STROKE_WIDTH: Double = 24.0

    const val MAX_BONE_DEPTH: Int = 8
    const val MAX_CUSTOM_BONES_PER_PACK: Int = 32
    const val MAX_PARTS_PER_PACK: Int = 24
    const val MAX_CLIPS_PER_PACK: Int = 16
    const val MAX_PACK_BYTES: Int = 262_144
    const val MAX_STARTER_PACK_GZIP_BYTES: Int = 40_960
    const val MAX_IDENTITY_WIRE_BYTES: Int = 4_096

    const val MIN_Z_INDEX: Int = 0
    const val MAX_Z_INDEX: Int = 1_000
    const val MIN_Z_OFFSET: Int = -50
    const val MAX_Z_OFFSET: Int = 50
    const val DEFAULT_UNKNOWN_SLOT_Z: Int = 155
    const val REMOVED_PART_SENTINEL: String = "none"

    val CANONICAL_SLOT_Z: Map<String, Int> =
        linkedMapOf(
            "bg_shape" to 10,
            "aura_back" to 15,
            "tail" to 25,
            "wings" to 28,
            "hair_back" to 30,
            "torso" to 40,
            "outfit_base" to 50,
            "outfit_outer" to 55,
            "head" to 60,
            "ears_back" to 65,
            "ears_front" to 75,
            "markings" to 80,
            "eyes" to 90,
            "eyebrows" to 100,
            "nose_muzzle" to 110,
            "mouth" to 120,
            "glasses" to 130,
            "hair_front" to 140,
            "headwear" to 150,
            "prop_hand" to 160,
            "fx_overlay" to 170,
        )

    /** Extended Mirror v3 full-body slot Z-band map (keeps v1/v2 [CANONICAL_SLOT_Z] unchanged). */
    val FULL_BODY_SLOT_Z: Map<String, Int> =
        linkedMapOf(
            "shadow_ground" to 5,
            "bg_shape" to 10,
            "aura_back" to 15,
            "tail" to 25,
            "wings" to 28,
            "hair_back" to 30,
            "leg_l" to 34,
            "leg_r" to 35,
            "foot_l" to 36,
            "foot_r" to 37,
            "bottoms" to 38,
            "shoes" to 39,
            "pose_legs" to 39,
            "torso" to 40,
            "arm_l" to 44,
            "arm_r" to 46,
            "outfit_base" to 50,
            "outfit_outer" to 54,
            "hand_l" to 56,
            "hand_r" to 56,
            "pose_arms" to 57,
            "scarf" to 58,
            "head" to 60,
            "ears_back" to 65,
            "ears_front" to 75,
            "markings" to 80,
            "eyes" to 90,
            "eyebrows" to 100,
            "nose_muzzle" to 110,
            "mouth" to 120,
            "glasses" to 130,
            "hair_front" to 140,
            "headwear" to 150,
            "prop_hand" to 160,
            "fx_overlay" to 170,
        )

    fun resolveSlotZ(slot: String): Int =
        FULL_BODY_SLOT_Z[slot] ?: CANONICAL_SLOT_Z[slot] ?: DEFAULT_UNKNOWN_SLOT_Z

    val SLOT_TO_WIRE_SHORT: Map<String, String> =
        linkedMapOf(
            "bg_shape" to "bg",
            "aura_back" to "ab",
            "tail" to "tl",
            "wings" to "wg",
            "hair_back" to "hb",
            "torso" to "tr",
            "outfit_base" to "ob",
            "outfit_outer" to "oo",
            "head" to "hd",
            "ears_back" to "eb",
            "ears_front" to "ef",
            "markings" to "mk",
            "eyes" to "ey",
            "eyebrows" to "bw",
            "nose_muzzle" to "nm",
            "mouth" to "mt",
            "glasses" to "gl",
            "hair_front" to "hf",
            "headwear" to "hw",
            "prop_hand" to "ph",
            "fx_overlay" to "fx",
        )

    val WIRE_SHORT_TO_SLOT: Map<String, String> =
        SLOT_TO_WIRE_SHORT.entries.associate { (k, v) -> v to k }

    val CANONICAL_TINT_ROLES: Set<String> =
        linkedSetOf(
            "fur_primary",
            "fur_secondary",
            "inner_ear",
            "eye",
            "accent_primary",
            "accent_secondary",
            "line_ink",
            "bg",
        )

    val TINT_TO_WIRE_SHORT: Map<String, String> =
        linkedMapOf(
            "fur_primary" to "fp",
            "fur_secondary" to "fs",
            "inner_ear" to "ie",
            "eye" to "ey",
            "accent_primary" to "a1",
            "accent_secondary" to "a2",
            "line_ink" to "ik",
            "bg" to "bg",
        )

    val WIRE_SHORT_TO_TINT: Map<String, String> =
        TINT_TO_WIRE_SHORT.entries.associate { (k, v) -> v to k }

    val OVERRIDE_CHANNEL_TO_SLOT: Map<String, String> =
        linkedMapOf(
            "eyeState" to "eyes",
            "mouthState" to "mouth",
            "browState" to "eyebrows",
            "propOverride" to "prop_hand",
        )

    val LOCAL_ONLY_VAULT_KINDS: Set<String> =
        linkedSetOf(
            "mirror-identity",
            "mirror-peer-identities",
            "mirror-custom-parts",
            "mirror-gift-inbox",
            "mirror-pack-catalog",
        )

    val LOCAL_ONLY_VAULT_KEYS: List<String> =
        listOf(
            "mirror-active-identity-v1",
            "mirror-custom-parts-index-v1",
            "mirror-equipped-packs-v1",
            "mirror-gift-receipts-v1",
            "mirror-peer-avatar-cache-v1",
        )

    fun isValidIdentifier(raw: String, minLen: Int = 2, maxLen: Int = 64): Boolean {
        if (raw.length !in minLen..maxLen) return false
        val first = raw[0]
        if (first !in 'a'..'z') return false
        for (ch in raw) {
            if (ch !in 'a'..'z' && ch !in '0'..'9' && ch != '_' && ch != ':') return false
        }
        return true
    }

    fun isValidOpenSlotName(raw: String): Boolean {
        if (raw.length !in 3..32) return false
        if (raw[0] !in 'a'..'z') return false
        return raw.all { it in 'a'..'z' || it in '0'..'9' || it == '_' }
    }

    fun resolveOverrideSlot(channel: String): String = OVERRIDE_CHANNEL_TO_SLOT[channel] ?: channel
}

/** Exact Guava & Ink (`design/palette.json` v4) tokens for offline avatar tinting. */
object MirrorGuavaPalette {
    val AVATAR_LIGHT: List<String> = listOf("#FAD2AF", "#E4D4E6", "#D8DCB4", "#F3C3C3")
    val AVATAR_DARK: List<String> = listOf("#5C4233", "#4F3E52", "#434832", "#5E3C45")

    const val LIGHT_INK: String = "#352233"
    const val DARK_INK: String = "#F9ECE4"
    const val HIGH_CONTRAST_LIGHT_INK: String = "#2B1627"
    const val HIGH_CONTRAST_DARK_INK: String = "#FFF9F1"

    const val LIGHT_ACTION: String = "#873852"
    const val DARK_ACTION: String = "#F3ABAB"
    const val HIGH_CONTRAST_LIGHT_ACTION: String = "#552239"

    const val PRACTICE_GOLD_LIGHT: String = "#F6DB8D"
    const val PRACTICE_GOLD_DARK: String = "#FFE5A6"
    const val OUTGOING_GUAVA: String = "#F4BAAA"
    const val OUTGOING_EDGE: String = "#C38779"
    const val SURFACE_PARCHMENT: String = "#FFFDF8"
    const val TWILIGHT_CANVAS: String = "#221B22"

    fun normalizeHexColor(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.length != 7 || trimmed[0] != '#') return null
        val upper = trimmed.uppercase(Locale.ROOT)
        for (i in 1..6) {
            val c = upper[i]
            if (c !in '0'..'9' && c !in 'A'..'F') return null
        }
        return upper
    }

    fun resolveBackgroundSlotHex(slotIndex: Int, appearance: MirrorAppearance): String {
        val safeIdx = ((slotIndex % 4) + 4) % 4
        return when (appearance) {
            MirrorAppearance.LIGHT,
            MirrorAppearance.INCREASED_CONTRAST_LIGHT -> AVATAR_LIGHT[safeIdx]
            MirrorAppearance.DARK,
            MirrorAppearance.INCREASED_CONTRAST_DARK -> AVATAR_DARK[safeIdx]
        }
    }

    fun defaultLineInk(appearance: MirrorAppearance): String =
        when (appearance) {
            MirrorAppearance.INCREASED_CONTRAST_LIGHT,
            MirrorAppearance.INCREASED_CONTRAST_DARK -> HIGH_CONTRAST_LIGHT_INK
            MirrorAppearance.LIGHT,
            MirrorAppearance.DARK -> LIGHT_INK
        }
}

enum class MirrorIdentityMode(val wireName: String) {
    AVATAR("avatar"),
    PHOTO("photo"),
    HYBRID("hybrid");

    companion object {
        fun fromWireName(raw: String): MirrorIdentityMode? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class MirrorAppearance(val wireName: String) {
    LIGHT("light"),
    DARK("dark"),
    INCREASED_CONTRAST_LIGHT("increased_contrast_light"),
    INCREASED_CONTRAST_DARK("increased_contrast_dark");

    companion object {
        fun fromWireName(raw: String): MirrorAppearance? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class MirrorRenderSurface(val wireName: String) {
    CHAT_LIST("chat_list"),
    CALL_HEADER("call_header"),
    HORIZON("horizon"),
    VIPITOWN("vipitown"),
    RITUAL_BROADCAST("ritual_broadcast"),
    REACTION_STICKER("reaction_sticker"),
    PARTY_GAME("party_game"),
    MIRROR_STUDIO("mirror_studio");

    companion object {
        fun fromWireName(raw: String): MirrorRenderSurface? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class MirrorSurfacePresentation(val wireName: String) {
    VECTOR_AVATAR("vector_avatar"),
    PROFILE_PHOTO("profile_photo"),
    MONOGRAM_FALLBACK("monogram_fallback");

    companion object {
        fun fromWireName(raw: String): MirrorSurfacePresentation? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class MirrorFillRule(val wireName: String) {
    NONZERO("nonzero"),
    EVENODD("evenodd");

    companion object {
        fun fromWireName(raw: String): MirrorFillRule? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class MirrorLineCap(val wireName: String) {
    ROUND("round"),
    BUTT("butt"),
    SQUARE("square");

    companion object {
        fun fromWireName(raw: String): MirrorLineCap? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

data class MirrorPoint(val x: Double, val y: Double) {
    fun isFiniteAndInBounds(): Boolean =
        x.isFinite() &&
            y.isFinite() &&
            x in MirrorPolicy.MIN_COORDINATE..MirrorPolicy.MAX_COORDINATE &&
            y in MirrorPolicy.MIN_COORDINATE..MirrorPolicy.MAX_COORDINATE

    fun distanceFromOpticalCenter(): Double =
        hypot(x - MirrorPolicy.OPTICAL_CENTER_X, y - MirrorPolicy.OPTICAL_CENTER_Y)
}

sealed interface MirrorPathCommand {
    data class MoveTo(val x: Double, val y: Double) : MirrorPathCommand

    data class LineTo(val x: Double, val y: Double) : MirrorPathCommand

    data class CubicTo(
        val x1: Double,
        val y1: Double,
        val x2: Double,
        val y2: Double,
        val x: Double,
        val y: Double,
    ) : MirrorPathCommand

    data class QuadTo(
        val x1: Double,
        val y1: Double,
        val x: Double,
        val y: Double,
    ) : MirrorPathCommand

    data object Close : MirrorPathCommand
}

enum class MirrorGradientKind(val wireName: String) {
    LINEAR("linear"),
    RADIAL("radial");

    companion object {
        fun fromWireName(raw: String): MirrorGradientKind? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

data class MirrorGradientStop(
    val offset: Double,
    val colorRef: String,
    val opacity: Double = 1.0,
)

data class MirrorGradientSpec(
    val kind: MirrorGradientKind,
    val x0: Double,
    val y0: Double,
    val x1: Double = 0.0,
    val y1: Double = 0.0,
    val radius: Double = 0.0,
    val stops: List<MirrorGradientStop>,
)

data class MirrorShadowSpec(
    val dx: Double,
    val dy: Double,
    val blur: Double,
    val colorRef: String = "line_ink",
    val opacity: Double = 0.24,
)

enum class MirrorFraming(val wireName: String) {
    PORTRAIT("portrait"),
    FULL_BODY("full_body");

    companion object {
        fun fromWireName(raw: String): MirrorFraming? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

/**
 * First-class camera perspective for Mirror v3.1 multi-angle scenes so head, torso, clothing, and
 * shoes share one coherent camera direction.
 */
enum class MirrorViewAngle(val wireName: String) {
    FRONT("front"),
    THREE_QUARTER_RIGHT("three_quarter_right"),
    THREE_QUARTER_LEFT("three_quarter_left"),
    PROFILE_RIGHT("profile_right"),
    PROFILE_LEFT("profile_left"),
    BACK("back");

    val isMirroredHorizontal: Boolean
        get() = this == THREE_QUARTER_LEFT || this == PROFILE_LEFT

    fun effectiveAngle(): MirrorViewAngle =
        when (this) {
            THREE_QUARTER_LEFT -> THREE_QUARTER_RIGHT
            PROFILE_LEFT -> PROFILE_RIGHT
            else -> this
        }

    companion object {
        fun fromWireName(raw: String): MirrorViewAngle? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

/**
 * Ten calm-editorial (non-chibi) facial expressions synced across eyes, brows, and mouth/beak in
 * Mirror v3.2.
 */
enum class MirrorExpression(val wireName: String) {
    CALM_WARM("calm_warm"),
    JOYFUL_SMILE("joyful_smile"),
    LAUGHING_CRINKLE("laughing_crinkle"),
    CURIOUS_TILT("curious_tilt"),
    SLEEPY_COZY("sleepy_cozy"),
    FOCUSED_READING("focused_reading"),
    SURPRISED_OH("surprised_oh"),
    SHY_BLUSH("shy_blush"),
    DETERMINED("determined"),
    PLAYFUL_WINK("playful_wink");

    fun slotOverrides(): Map<String, String> =
        linkedMapOf(
            "eyes" to "expr_eyes_$wireName",
            "eyebrows" to "expr_brows_$wireName",
            "mouth" to "expr_mouth_$wireName",
        )

    companion object {
        fun fromWireName(raw: String): MirrorExpression? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

/** Structured species family taxonomy for scaling Mirror to hundreds of classes (v4.0). */
enum class MirrorSpeciesFamily(val wireName: String) {
    WOODLAND("woodland"),
    COMPANION("companion"),
    BIRD("bird"),
    AMPHIBIAN("amphibian"),
    SEA_CREATURE("sea_creature"),
    DINOSAUR("dinosaur"),
    WILD_EXOTIC("wild_exotic");

    companion object {
        fun fromWireName(raw: String): MirrorSpeciesFamily? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

/**
 * Biome affinity tag matching VipiTown streetscapes (`rural`, `suburban`, `urban`, `universal`).
 */
enum class MirrorOutfitBiome(val wireName: String) {
    RURAL("rural"),
    SUBURBAN("suburban"),
    URBAN("urban"),
    UNIVERSAL("universal");

    companion object {
        fun fromWireName(raw: String): MirrorOutfitBiome? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

data class MirrorPortraitCrop(
    val centerX: Double = 128.0,
    val centerY: Double = 116.0,
    val size: Double = 192.0,
)

data class MirrorSpeciesFit(
    val paths: List<MirrorVectorPrimitive>? = null,
    val boneId: String? = null,
    val zOffset: Int? = null,
    val tx: Double = 0.0,
    val ty: Double = 0.0,
    val scaleX: Double = 1.0,
    val scaleY: Double = 1.0,
    val rotationDeg: Double = 0.0,
    val hidden: Boolean = false,
    val clipMaskIds: List<String>? = null,
)

data class MirrorVectorPrimitive(
    val d: String,
    val fillRole: String? = null,
    val strokeRole: String? = null,
    val strokeWidth: Double = 0.0,
    val fillRule: MirrorFillRule = MirrorFillRule.NONZERO,
    val lineCap: MirrorLineCap = MirrorLineCap.ROUND,
    val opacity: Double = 1.0,
    val fillGradient: MirrorGradientSpec? = null,
    val shadow: MirrorShadowSpec? = null,
    val boneId: String? = null,
)

data class MirrorClipMaskDefinition(
    val maskId: String,
    val targetSlots: Set<String>,
    val clipPathD: String,
)

data class MirrorPartDefinition(
    val partId: String,
    val name: String,
    val slot: String,
    val speciesCompatibility: Set<String> = emptySet(),
    val baseZIndex: Int? = null,
    val zOffset: Int = 0,
    val boneId: String = "head",
    val anchorPoint: MirrorPoint = MirrorPoint(128.0, 128.0),
    val clipMaskIds: List<String> = emptyList(),
    val tintRoles: Map<String, String> = emptyMap(),
    val fallbackPartId: String? = null,
    val paths: List<MirrorVectorPrimitive>,
    val speciesFits: Map<String, MirrorSpeciesFit> = emptyMap(),
    val biome: MirrorOutfitBiome = MirrorOutfitBiome.UNIVERSAL,
) {
    fun resolvedBaseZ(): Int = baseZIndex ?: MirrorPolicy.resolveSlotZ(slot)

    fun effectiveZ(zOffsetOverride: Int? = null): Int =
        (resolvedBaseZ() + (zOffsetOverride ?: zOffset)).coerceIn(
            MirrorPolicy.MIN_Z_INDEX,
            MirrorPolicy.MAX_Z_INDEX,
        )
}

data class MirrorBoneDefinition(
    val boneId: String,
    val parentBoneId: String?,
    val pivot: MirrorPoint,
)

enum class MirrorAnimProperty(val wireName: String, val defaultRestValue: Double) {
    TX("tx", 0.0),
    TY("ty", 0.0),
    ROTATION_DEG("rotationDeg", 0.0),
    SCALE_X("scaleX", 1.0),
    SCALE_Y("scaleY", 1.0),
    OPACITY("opacity", 1.0);

    companion object {
        fun fromWireName(raw: String): MirrorAnimProperty? = entries.firstOrNull {
            it.wireName == raw.trim()
        }
    }
}

enum class MirrorEasing(val wireName: String) {
    LINEAR("linear"),
    EASE_IN_OUT_SINE("easeInOutSine"),
    SPRING_SOFT("springSoft"),
    STEP("step");

    companion object {
        fun fromWireName(raw: String): MirrorEasing? = entries.firstOrNull {
            it.wireName == raw.trim()
        }
    }
}

enum class MirrorPlaybackMode(val wireName: String) {
    LOOP("loop"),
    PING_PONG("ping_pong"),
    ONE_SHOT("one_shot");

    companion object {
        fun fromWireName(raw: String): MirrorPlaybackMode? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class MirrorBlendMode(val wireName: String) {
    ADDITIVE("additive"),
    OVERRIDE("override");

    companion object {
        fun fromWireName(raw: String): MirrorBlendMode? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

data class MirrorKeyframe(
    val timeMs: Long,
    val value: Double,
    val easing: MirrorEasing = MirrorEasing.LINEAR,
)

data class MirrorBoneTrack(
    val boneId: String,
    val property: MirrorAnimProperty,
    val keyframes: List<MirrorKeyframe>,
)

data class MirrorSlotOverrideKeyframe(
    val timeMs: Long,
    val partId: String?,
)

data class MirrorSlotOverrideTrack(
    val channel: String,
    val keyframes: List<MirrorSlotOverrideKeyframe>,
)

data class MirrorAnimationClip(
    val clipId: String,
    val layer: Int = 1,
    val priority: Int = 0,
    val blendMode: MirrorBlendMode = MirrorBlendMode.OVERRIDE,
    val playbackMode: MirrorPlaybackMode = MirrorPlaybackMode.LOOP,
    val durationMs: Long,
    val staticHeroMs: Long = 0L,
    val usePhaseOffset: Boolean = false,
    val suppressWhenReducedMotion: Boolean = false,
    val boneTracks: List<MirrorBoneTrack> = emptyList(),
    val slotOverrides: List<MirrorSlotOverrideTrack> = emptyList(),
)

data class MirrorActiveClipInstance(
    val clipId: String,
    val startTimeMs: Long = 0L,
    val weight: Double = 1.0,
    val layerOverride: Int? = null,
    val priorityOverride: Int? = null,
    val holdEndFrame: Boolean = false,
)

/**
 * 2D affine matrix `[a, c, tx; b, d, ty; 0, 0, 1]` matching CoreGraphics `CGAffineTransform` and
 * Android Canvas `Matrix`.
 */
data class MirrorTransform2D(
    val a: Double,
    val b: Double,
    val c: Double,
    val d: Double,
    val tx: Double,
    val ty: Double,
) {
    fun multiply(local: MirrorTransform2D): MirrorTransform2D =
        MirrorTransform2D(
            a = a * local.a + c * local.b,
            b = b * local.a + d * local.b,
            c = a * local.c + c * local.d,
            d = b * local.c + d * local.d,
            tx = a * local.tx + c * local.ty + tx,
            ty = b * local.tx + d * local.ty + ty,
        )

    fun transformPoint(point: MirrorPoint): MirrorPoint =
        MirrorPoint(
            x = a * point.x + c * point.y + tx,
            y = b * point.x + d * point.y + ty,
        )

    companion object {
        val IDENTITY = MirrorTransform2D(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)

        fun aroundPivot(
            pivot: MirrorPoint,
            dx: Double,
            dy: Double,
            rotationDeg: Double,
            scaleX: Double,
            scaleY: Double,
        ): MirrorTransform2D {
            val rad = rotationDeg * PI / 180.0
            val cosR = cos(rad)
            val sinR = sin(rad)
            val mA = cosR * scaleX
            val mB = sinR * scaleX
            val mC = -sinR * scaleY
            val mD = cosR * scaleY
            val mTx = pivot.x + dx - mA * pivot.x - mC * pivot.y
            val mTy = pivot.y + dy - mB * pivot.x - mD * pivot.y
            return MirrorTransform2D(mA, mB, mC, mD, mTx, mTy)
        }
    }
}

data class MirrorEvaluatedBone(
    val boneId: String,
    val parentBoneId: String?,
    val depth: Int,
    val localTx: Double,
    val localTy: Double,
    val localRotationDeg: Double,
    val localScaleX: Double,
    val localScaleY: Double,
    val localOpacity: Double,
    val worldTransform: MirrorTransform2D,
    val worldOpacity: Double,
)

data class MirrorRigEvaluationResult(
    val valid: Boolean,
    val errorReason: String?,
    val reduceMotionApplied: Boolean,
    val evaluatedAtMs: Long,
    val phaseOffsetsByClip: Map<String, Long>,
    val bones: Map<String, MirrorEvaluatedBone>,
    val slotPartOverrides: Map<String, String>,
)

data class MirrorResolvedGradientStop(
    val offset: Double,
    val hex: String,
    val opacity: Double,
)

data class MirrorResolvedGradient(
    val kind: MirrorGradientKind,
    val x0: Double,
    val y0: Double,
    val x1: Double,
    val y1: Double,
    val radius: Double,
    val stops: List<MirrorResolvedGradientStop>,
)

data class MirrorResolvedShadow(
    val dx: Double,
    val dy: Double,
    val blur: Double,
    val hex: String,
    val opacity: Double,
)

data class MirrorResolvedPrimitive(
    val commands: List<MirrorPathCommand>,
    val fillHex: String?,
    val strokeHex: String?,
    val strokeWidth: Double,
    val fillRule: MirrorFillRule,
    val lineCap: MirrorLineCap,
    val opacity: Double,
    val fillGradient: MirrorResolvedGradient? = null,
    val shadow: MirrorResolvedShadow? = null,
)

data class MirrorResolvedClipMask(
    val maskId: String,
    val commands: List<MirrorPathCommand>,
)

data class MirrorCompiledLayer(
    val slot: String,
    val partId: String,
    val effectiveZ: Int,
    val boneId: String,
    val anchorPoint: MirrorPoint,
    val worldTransform: MirrorTransform2D,
    val worldOpacity: Double,
    val appliedClipMasks: List<MirrorResolvedClipMask>,
    val primitives: List<MirrorResolvedPrimitive>,
)

data class MirrorCompiledScene(
    val valid: Boolean,
    val errorReason: String?,
    val speciesId: String,
    val mode: MirrorIdentityMode,
    val appearance: MirrorAppearance,
    val layers: List<MirrorCompiledLayer>,
    val activeClipMaskIds: List<String>,
    val degradedSlots: List<String>,
    val usedFallbackSlots: Map<String, String>,
    val rig: MirrorRigEvaluationResult,
    val framing: MirrorFraming = MirrorFraming.PORTRAIT,
    val viewBoxWidth: Double = MirrorPolicy.VIEWBOX_SIZE,
    val viewBoxHeight: Double = MirrorPolicy.VIEWBOX_SIZE,
    val portraitCrop: MirrorPortraitCrop? = null,
    val appliedSpeciesFitSlots: Map<String, String> = emptyMap(),
    val viewAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
    val resolvedViewAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
    val mirrorHorizontal: Boolean = false,
    val usedAngleFallback: Boolean = false,
)

data class MirrorSpeciesProfile(
    val speciesId: String,
    val displayName: String,
    val defaultParts: Map<String, String>,
    val defaultTints: Map<String, String>,
    val speciesClass: String = "mammal",
    val fullBody: Boolean = false,
    val portraitCrop: MirrorPortraitCrop? = null,
    val bonePivots: Map<String, MirrorPoint> = emptyMap(),
    val defaultPartsByAngle: Map<String, Map<String, String>> = emptyMap(),
    val family: MirrorSpeciesFamily = MirrorSpeciesFamily.WOODLAND,
    val biome: MirrorOutfitBiome = MirrorOutfitBiome.UNIVERSAL,
)

data class MirrorCatalog(
    val species: Map<String, MirrorSpeciesProfile>,
    val parts: Map<String, MirrorPartDefinition>,
    val clips: Map<String, MirrorAnimationClip>,
    val skeleton: List<MirrorBoneDefinition>,
    val clipMasks: Map<String, MirrorClipMaskDefinition>,
    val fullBodyViewBox: Pair<Double, Double>? = null,
) {
    fun mergingPack(pack: MirrorAvatarPackEnvelope): MirrorCatalog {
        val nextParts = LinkedHashMap(parts)
        for (p in pack.parts) nextParts[p.partId] = p
        val nextClips = LinkedHashMap(clips)
        for (c in pack.customClips) nextClips[c.clipId] = c
        val existingBoneIds = skeleton.map { it.boneId }.toSet()
        val nextBones = skeleton + pack.customBones.filter { it.boneId !in existingBoneIds }
        val nextMasks = LinkedHashMap(clipMasks)
        for (m in pack.customClipMasks) nextMasks[m.maskId] = m
        return copy(
            parts = nextParts,
            clips = nextClips,
            skeleton = nextBones,
            clipMasks = nextMasks,
        )
    }
}

data class MirrorIdentityDescriptor(
    val version: Int = MirrorPolicy.SCHEMA_VERSION,
    val revision: Long,
    val mode: MirrorIdentityMode = MirrorIdentityMode.HYBRID,
    val speciesId: String,
    val parts: Map<String, String> = emptyMap(),
    val tints: Map<String, String> = emptyMap(),
    val fallbacks: Map<String, String> = emptyMap(),
    val phaseSeed: String? = null,
)

data class MirrorIdentityDecodeResult(
    val identity: MirrorIdentityDescriptor?,
    val errorReason: String?,
)

data class MirrorIdentityUpdateDecision(
    val accepted: Boolean,
    val reason: String,
)

data class MirrorRigDelta(
    val clipId: String,
    val layer: Int? = null,
    val weight: Double? = null,
    val seed: Long? = null,
)

data class MirrorRigDeltaDecodeResult(
    val delta: MirrorRigDelta?,
    val errorReason: String?,
)

enum class MirrorPackKind(val wireName: String) {
    SINGLE_PART_GIFT("single_part_gift"),
    FULL_AVATAR_GIFT("full_avatar_gift"),
    COMMUNITY_PACK("community_pack");

    companion object {
        fun fromWireName(raw: String): MirrorPackKind? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

data class MirrorAvatarPackEnvelope(
    val format: String = MirrorPolicy.PACK_FORMAT_ID,
    val schemaVersion: Int = MirrorPolicy.SCHEMA_VERSION,
    val packId: String,
    val kind: MirrorPackKind,
    val title: String,
    val authorLabel: String? = null,
    val createdAtMs: Long,
    val parts: List<MirrorPartDefinition>,
    val customBones: List<MirrorBoneDefinition> = emptyList(),
    val customClipMasks: List<MirrorClipMaskDefinition> = emptyList(),
    val customClips: List<MirrorAnimationClip> = emptyList(),
    val giftedIdentity: MirrorIdentityDescriptor? = null,
    val previewClipId: String? = null,
)

data class MirrorPackValidationResult(
    val valid: Boolean,
    val envelope: MirrorAvatarPackEnvelope?,
    val errorReason: String?,
    val computedPackId: String?,
    val deduplicatedPartIds: List<String> = emptyList(),
)

enum class MirrorErasureTrigger(val wireName: String) {
    ACCOUNT_DELETION("account_deletion"),
    SIGN_OUT("sign_out"),
    PEER_BLOCKED_OR_REMOVED("peer_blocked_or_removed"),
    DEVICE_REPLACEMENT("device_replacement");

    companion object {
        fun fromWireName(raw: String): MirrorErasureTrigger? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

data class MirrorLocalVaultState(
    val activeIdentity: MirrorIdentityDescriptor? = null,
    val peerIdentities: Map<String, MirrorIdentityDescriptor> = emptyMap(),
    val customPartsById: Map<String, MirrorPartDefinition> = emptyMap(),
    val installedPackIds: Set<String> = emptySet(),
    val giftSenderByPackId: Map<String, String> = emptyMap(),
)

data class MirrorErasureResult(
    val trigger: MirrorErasureTrigger,
    val wipedVaultKinds: List<String>,
    val wipedVaultKeys: List<String>,
    val remainingState: MirrorLocalVaultState,
)
