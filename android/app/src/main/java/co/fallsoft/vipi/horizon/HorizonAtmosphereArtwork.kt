package co.fallsoft.vipi.horizon

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Pure material & craft metadata for each illustrated VipiTown structure archetype. */
data class HorizonStructureRecipe(
    val structureId: HorizonStructureId,
    val windowPaneCount: Int,
    val hasAwningScallops: Boolean,
    val hasChimneySmoke: Boolean,
    val foliageClusterCount: Int,
    val hasGroundContactShadow: Boolean,
    val hasLightSpill: Boolean,
    val hasRoofTilesOrRidge: Boolean,
    val dimmedSanctuaryGlowFactor: Float,
    val wallTintArgb: Long,
    val roofTintArgb: Long,
    val trimAccentArgb: Long,
    val awningPrimaryArgb: Long,
    val foliageDeepArgb: Long,
    val foliageMidArgb: Long,
    val foliageLightArgb: Long,
)

/** Deterministic watercolor pigment bloom anchoring wet-on-wet sky depth. */
data class HorizonWatercolorBloomSpec(
    val centerXFrac: Float,
    val centerYFrac: Float,
    val radiusFrac: Float,
    val colorArgb: Long,
    val alpha: Float,
)

/** Soft atmospheric cloud puff rendered in daylight, dawn, and golden hour skies. */
data class HorizonCloudSpec(
    val centerXFrac: Float,
    val centerYFrac: Float,
    val widthFrac: Float,
    val heightPt: Float,
    val driftSpeed: Float,
    val alpha: Float,
)

/** Delicate star/sparkle point rendered strictly in twilight and low-light dawn skies. */
data class HorizonStarSpec(
    val xFrac: Float,
    val yFrac: Float,
    val radiusPt: Float,
    val isFourPointSparkle: Boolean,
    val phaseOffset: Float,
)

/** Single organic foliage puff inside a multi-tier dappled watercolor canopy. */
data class HorizonFoliagePuff(
    val dxFrac: Float,
    val dyFrac: Float,
    val radiusFrac: Float,
    val tier: Int,
)

/** Small grass tuft or wildflower accent grounded on the foreground watercolor meadow. */
data class HorizonGrassTuftSpec(
    val xFrac: Float,
    val yOffsetFromRidgePt: Float,
    val scale: Float,
    val hasBlossom: Boolean,
    val blossomArgb: Long,
)

/** Stylized friend animal archetype strolling along the ground-level horizon promenade. */
enum class PromenadeFriendArchetype(val slot: Int) {
    FOX(0),
    BEAR(1),
    CAT(2),
    OWL(3);

    companion object {
        fun fromSlot(slot: Int): PromenadeFriendArchetype =
            entries[Math.floorMod(slot, entries.size)]
    }
}

/** Deterministic strolling offset & stride posture for a friend walking on the town horizon. */
data class PromenadeWalkPose(
    val xOffsetPt: Float,
    val bobYPt: Float,
    val stridePhase: Float,
    val facingRight: Boolean,
)

/** Pure ground-level low sight-line geometry metrics shared by Canvas, SwiftUI & proof renderer. */
data class PromenadeHorizonMetrics(
    val groundYPt: Float,
    val sidewalkTopYPt: Float,
    val curbBottomYPt: Float,
    val skyHeightFraction: Float,
    val buildingScaleMultiplier: Float,
    val characterHeightPt: Float,
    val streetLampFracs: List<Float>,
)

/** Complete pure atmospheric specification derived from the current sky phase and expand state. */
data class HorizonAtmosphereSpec(
    val phase: HorizonSkyPhase,
    val blooms: List<HorizonWatercolorBloomSpec>,
    val clouds: List<HorizonCloudSpec>,
    val stars: List<HorizonStarSpec>,
    val grassTufts: List<HorizonGrassTuftSpec>,
    val rayCount: Int,
    val showSunRays: Boolean,
    val showMoonSparkles: Boolean,
    val paperFiberCount: Int,
)

/**
 * Pure architectural craft catalog & ground-level low sight-line promenade geometry for Floor
 * `+0.5`.
 */
object HorizonArchitectureCatalog {
    const val MIN_PARK_CANOPY_PUFFS = 6
    const val AWNING_SCALLOP_COUNT = 5
    const val GRASS_TUFT_COUNT = 16
    const val RESTING_PROMENADE_GROUND_FRAC = 0.80f
    const val EXPANDED_PROMENADE_GROUND_FRAC = 0.69f

    private val recipesById: Map<HorizonStructureId, HorizonStructureRecipe> =
        listOf(
                recipe(
                    HorizonStructureId.CAFE_BAKERY,
                    4,
                    true,
                    true,
                    2,
                    0.42f,
                    RecipeColors(
                        0xFFFCF2E4L,
                        0xFFBA6C5BL,
                        0xFF6B483EL,
                        0xFFC9605CL,
                        0xFF5D765BL,
                        0xFF7E9870L,
                        0xFFAEC08CL,
                    ),
                ),
                recipe(
                    HorizonStructureId.PARK,
                    0,
                    false,
                    false,
                    9,
                    0.45f,
                    RecipeColors(
                        0xFFD9C3A8L,
                        0xFF6A4E3CL,
                        0xFF533E36L,
                        0xFF8FA072L,
                        0xFF4F6B52L,
                        0xFF739268L,
                        0xFFB4C58BL,
                    ),
                    hasRoof = false,
                ),
                recipe(
                    HorizonStructureId.HOME,
                    4,
                    false,
                    true,
                    4,
                    0.48f,
                    RecipeColors(
                        0xFFFBF1E3L,
                        0xFF8D6466L,
                        0xFF5F4442L,
                        0xFFC9876BL,
                        0xFF5A725BL,
                        0xFF7E9672L,
                        0xFFB2C391L,
                    ),
                ),
                recipe(
                    HorizonStructureId.SLEEPING,
                    2,
                    false,
                    false,
                    3,
                    0.34f,
                    RecipeColors(
                        0xFFEDE2DCL,
                        0xFF5D536BL,
                        0xFF423A4DL,
                        0xFF817492L,
                        0xFF4A585BL,
                        0xFF667473L,
                        0xFF8C9A93L,
                    ),
                ),
                recipe(
                    HorizonStructureId.LIBRARY,
                    6,
                    false,
                    false,
                    2,
                    0.44f,
                    RecipeColors(
                        0xFFF5E6D6L,
                        0xFF6E8279L,
                        0xFF514343L,
                        0xFF8A9E94L,
                        0xFF546D58L,
                        0xFF769170L,
                        0xFFA5B98CL,
                    ),
                ),
                recipe(
                    HorizonStructureId.OFFICE,
                    6,
                    false,
                    false,
                    1,
                    0.40f,
                    RecipeColors(
                        0xFFEFE3E8L,
                        0xFF756577L,
                        0xFF4E404FL,
                        0xFFB5A4C2L,
                        0xFF5A7260L,
                        0xFF7E9676L,
                        0xFFADC094L,
                    ),
                ),
                recipe(
                    HorizonStructureId.TRAIN_SUBWAY,
                    2,
                    true,
                    false,
                    1,
                    0.42f,
                    RecipeColors(
                        0xFFF1E3CDL,
                        0xFF879A6BL,
                        0xFF5A483FL,
                        0xFFB5C496L,
                        0xFF596F56L,
                        0xFF7D936FL,
                        0xFFABB98BL,
                    ),
                ),
                recipe(
                    HorizonStructureId.MARKET_BAZAAR,
                    2,
                    true,
                    false,
                    1,
                    0.44f,
                    RecipeColors(
                        0xFFFAF0E1L,
                        0xFFD47B5EL,
                        0xFF664438L,
                        0xFFDF9E52L,
                        0xFF5B7358L,
                        0xFF80966EL,
                        0xFFB5C48BL,
                    ),
                ),
                recipe(
                    HorizonStructureId.GYM_POOL,
                    4,
                    false,
                    false,
                    2,
                    0.42f,
                    RecipeColors(
                        0xFFF3ECE6L,
                        0xFF7CA0A6L,
                        0xFF47575CL,
                        0xFFA2C4C9L,
                        0xFF567060L,
                        0xFF78947DL,
                        0xFFA8BFA5L,
                    ),
                ),
                recipe(
                    HorizonStructureId.AIRPORT,
                    5,
                    false,
                    false,
                    1,
                    0.40f,
                    RecipeColors(
                        0xFFF6EFE7L,
                        0xFF6E7D8EL,
                        0xFF464E59L,
                        0xFFA9B9C8L,
                        0xFF5B7062L,
                        0xFF7D937FL,
                        0xFFABBBA5L,
                    ),
                ),
            )
            .associateBy { it.structureId }

    private data class RecipeColors(
        val wall: Long,
        val roof: Long,
        val trim: Long,
        val awning: Long,
        val leafDeep: Long,
        val leafMid: Long,
        val leafLight: Long,
    )

    private fun recipe(
        id: HorizonStructureId,
        windows: Int,
        awning: Boolean,
        smoke: Boolean,
        foliage: Int,
        dimFactor: Float,
        colors: RecipeColors,
        hasRoof: Boolean = true,
    ) =
        HorizonStructureRecipe(
            structureId = id,
            windowPaneCount = windows,
            hasAwningScallops = awning,
            hasChimneySmoke = smoke,
            foliageClusterCount = foliage,
            hasGroundContactShadow = true,
            hasLightSpill = true,
            hasRoofTilesOrRidge = hasRoof,
            dimmedSanctuaryGlowFactor = dimFactor,
            wallTintArgb = colors.wall,
            roofTintArgb = colors.roof,
            trimAccentArgb = colors.trim,
            awningPrimaryArgb = colors.awning,
            foliageDeepArgb = colors.leafDeep,
            foliageMidArgb = colors.leafMid,
            foliageLightArgb = colors.leafLight,
        )

    fun recipeFor(id: HorizonStructureId): HorizonStructureRecipe = recipesById.getValue(id)

    fun promenadeMetrics(
        canvasHeightPt: Float,
        expandFraction: Float,
    ): PromenadeHorizonMetrics {
        val e = expandFraction.coerceIn(0f, 1f)
        val groundFrac =
            HorizonSceneGeometry.lerpFloat(
                RESTING_PROMENADE_GROUND_FRAC,
                EXPANDED_PROMENADE_GROUND_FRAC,
                e,
            )
        val groundY = canvasHeightPt * groundFrac
        val sidewalkDepth = HorizonSceneGeometry.lerpFloat(10f, 34f, e)
        return PromenadeHorizonMetrics(
            groundYPt = groundY,
            sidewalkTopYPt = groundY - sidewalkDepth * 0.35f,
            curbBottomYPt = groundY + sidewalkDepth * 0.75f,
            skyHeightFraction = groundFrac,
            buildingScaleMultiplier = HorizonSceneGeometry.lerpFloat(1.22f, 1.48f, e),
            characterHeightPt = HorizonSceneGeometry.lerpFloat(18f, 44f, e),
            streetLampFracs = if (e < 0.25f) listOf(0.28f, 0.72f) else listOf(0.14f, 0.50f, 0.86f),
        )
    }

    fun computeWalkPose(
        peerId: String,
        expandFraction: Float,
        ambientPhase: Float,
        reduceMotion: Boolean,
    ): PromenadeWalkPose {
        val hash = Math.floorMod(peerId.hashCode(), 1000) / 1000f
        if (reduceMotion) {
            return PromenadeWalkPose(0f, 0f, 0f, facingRight = hash >= 0.5f)
        }
        val angle = (ambientPhase + hash) * 2f * PI.toFloat()
        val maxSpan = HorizonSceneGeometry.lerpFloat(8f, 22f, expandFraction.coerceIn(0f, 1f))
        val stride = sin(angle * 4f)
        val bob = -abs(stride) * HorizonSceneGeometry.lerpFloat(1.2f, 3.0f, expandFraction)
        return PromenadeWalkPose(sin(angle) * maxSpan, bob, stride, facingRight = cos(angle) >= 0f)
    }

    fun parkCanopyPuffs(): List<HorizonFoliagePuff> =
        listOf(
            HorizonFoliagePuff(-0.24f, -0.58f, 0.23f, 0),
            HorizonFoliagePuff(-0.10f, -0.53f, 0.19f, 0),
            HorizonFoliagePuff(-0.28f, -0.66f, 0.18f, 1),
            HorizonFoliagePuff(-0.16f, -0.68f, 0.21f, 1),
            HorizonFoliagePuff(-0.21f, -0.76f, 0.14f, 2),
            HorizonFoliagePuff(0.18f, -0.49f, 0.20f, 0),
            HorizonFoliagePuff(0.28f, -0.46f, 0.15f, 0),
            HorizonFoliagePuff(0.21f, -0.59f, 0.18f, 1),
            HorizonFoliagePuff(0.24f, -0.67f, 0.12f, 2),
        )

    fun awningScallopCenters(
        left: Float,
        right: Float,
        scallopCount: Int = AWNING_SCALLOP_COUNT,
    ): List<Pair<Float, Float>> {
        val count = scallopCount.coerceAtLeast(1)
        val seg = (right - left) / count.toFloat()
        return List(count) { i -> (left + i * seg) to (left + (i + 1) * seg) }
    }

    fun atmosphereFor(
        phase: HorizonSkyPhase,
        darkTheme: Boolean,
        aloneTimeActive: Boolean,
    ): HorizonAtmosphereSpec {
        val blooms =
            skyBloomsFor(phase).map { b ->
                when {
                    aloneTimeActive -> b.copy(alpha = b.alpha * 0.56f)
                    darkTheme -> b.copy(alpha = b.alpha * 0.72f)
                    else -> b
                }
            }
        val cloudScale =
            when {
                aloneTimeActive -> 0.45f
                phase == HorizonSkyPhase.TWILIGHT -> 0.18f
                darkTheme -> 0.32f
                else -> 0.68f
            }
        val clouds =
            listOf(
                HorizonCloudSpec(0.20f, 0.18f, 0.28f, 16f, 0.015f, 0.72f * cloudScale),
                HorizonCloudSpec(0.74f, 0.15f, 0.24f, 14f, 0.011f, 0.60f * cloudScale),
                HorizonCloudSpec(0.48f, 0.28f, 0.22f, 11f, 0.009f, 0.48f * cloudScale),
            )
        return HorizonAtmosphereSpec(
            phase = phase,
            blooms = blooms,
            clouds = clouds,
            stars = skyStarsFor(phase),
            grassTufts = meadowTufts(),
            rayCount = 12,
            showSunRays = phase != HorizonSkyPhase.TWILIGHT,
            showMoonSparkles = phase == HorizonSkyPhase.TWILIGHT,
            paperFiberCount = 34,
        )
    }

    private fun skyBloomsFor(phase: HorizonSkyPhase): List<HorizonWatercolorBloomSpec> =
        when (phase) {
            HorizonSkyPhase.DAWN ->
                listOf(
                    HorizonWatercolorBloomSpec(0.14f, 0.16f, 0.48f, 0xFF836F9EL, 0.34f),
                    HorizonWatercolorBloomSpec(0.62f, 0.20f, 0.52f, 0xFFFFDFB0L, 0.38f),
                    HorizonWatercolorBloomSpec(0.84f, 0.44f, 0.44f, 0xFFF3B3B8L, 0.30f),
                    HorizonWatercolorBloomSpec(0.32f, 0.56f, 0.46f, 0xFFFFEAE0L, 0.28f),
                )
            HorizonSkyPhase.DAYLIGHT ->
                listOf(
                    HorizonWatercolorBloomSpec(0.18f, 0.18f, 0.48f, 0xFFB8D4D8L, 0.34f),
                    HorizonWatercolorBloomSpec(0.56f, 0.14f, 0.46f, 0xFFFFEFCAL, 0.36f),
                    HorizonWatercolorBloomSpec(0.86f, 0.32f, 0.44f, 0xFFD9C5D2L, 0.26f),
                    HorizonWatercolorBloomSpec(0.38f, 0.52f, 0.48f, 0xFFFDF0DFL, 0.30f),
                )
            HorizonSkyPhase.GOLDEN_HOUR ->
                listOf(
                    HorizonWatercolorBloomSpec(0.12f, 0.14f, 0.50f, 0xFF7B6C98L, 0.38f),
                    HorizonWatercolorBloomSpec(0.54f, 0.18f, 0.54f, 0xFFFFD88CL, 0.44f),
                    HorizonWatercolorBloomSpec(0.86f, 0.38f, 0.48f, 0xFFF39C8EL, 0.34f),
                    HorizonWatercolorBloomSpec(0.28f, 0.58f, 0.46f, 0xFFFBE2C6L, 0.26f),
                )
            HorizonSkyPhase.TWILIGHT ->
                listOf(
                    HorizonWatercolorBloomSpec(0.18f, 0.16f, 0.48f, 0xFF3F3860L, 0.40f),
                    HorizonWatercolorBloomSpec(0.76f, 0.26f, 0.46f, 0xFF76526BL, 0.30f),
                    HorizonWatercolorBloomSpec(0.46f, 0.56f, 0.52f, 0xFF8C5D68L, 0.26f),
                    HorizonWatercolorBloomSpec(0.22f, 0.48f, 0.38f, 0xFF2B243EL, 0.28f),
                )
        }

    private fun skyStarsFor(phase: HorizonSkyPhase): List<HorizonStarSpec> =
        when (phase) {
            HorizonSkyPhase.TWILIGHT ->
                listOf(
                    HorizonStarSpec(0.12f, 0.10f, 1.8f, true, 0.0f),
                    HorizonStarSpec(0.25f, 0.20f, 1.1f, false, 0.22f),
                    HorizonStarSpec(0.36f, 0.08f, 1.6f, true, 0.41f),
                    HorizonStarSpec(0.49f, 0.16f, 0.9f, false, 0.58f),
                    HorizonStarSpec(0.61f, 0.11f, 1.5f, true, 0.14f),
                    HorizonStarSpec(0.73f, 0.22f, 1.0f, false, 0.76f),
                    HorizonStarSpec(0.84f, 0.13f, 1.9f, true, 0.33f),
                    HorizonStarSpec(0.91f, 0.28f, 0.9f, false, 0.88f),
                )
            HorizonSkyPhase.DAWN ->
                listOf(
                    HorizonStarSpec(0.14f, 0.11f, 1.4f, true, 0.12f),
                    HorizonStarSpec(0.32f, 0.09f, 1.0f, false, 0.45f),
                    HorizonStarSpec(0.78f, 0.12f, 1.3f, true, 0.72f),
                )
            HorizonSkyPhase.DAYLIGHT,
            HorizonSkyPhase.GOLDEN_HOUR -> emptyList()
        }

    private fun meadowTufts(): List<HorizonGrassTuftSpec> {
        val tints = longArrayOf(0xFFF3C6C1L, 0xFFFFEAB5L, 0xFFD9C8E4L)
        return List(GRASS_TUFT_COUNT) { idx ->
            val frac = 0.04f + (idx.toFloat() / (GRASS_TUFT_COUNT - 1).toFloat()) * 0.92f
            val hash = Math.floorMod(idx * 37 + 11, 13)
            HorizonGrassTuftSpec(
                xFrac = frac,
                yOffsetFromRidgePt = 12f + hash * 3.6f,
                scale = 0.76f + (hash % 4) * 0.14f,
                hasBlossom = hash % 3 == 0,
                blossomArgb = tints[idx % tints.size],
            )
        }
    }

    fun resolvedWindowGlowAlpha(
        baseOpacity: Float,
        recipe: HorizonStructureRecipe,
        wash: HorizonSkyWash,
    ): Float {
        val scale = if (wash.isSanctuaryDesaturated) recipe.dimmedSanctuaryGlowFactor else 1.0f
        return (0.90f * baseOpacity * scale).coerceIn(0f, 1f)
    }
}

private const val WATERCOLOR_SKY_AGSL =
    """
    uniform float2 uResolution;
    uniform float4 uZenith;
    uniform float4 uUpperMid;
    uniform float4 uLowerMid;
    uniform float4 uHorizon;
    uniform float4 uBloomA;
    uniform float4 uBloomB;
    uniform float uGrainAlpha;
    uniform float uTimePhase;
    float hash21(float2 p) {
        p = fract(p * float2(123.34, 456.21));
        p += dot(p, p + 45.32);
        return fract(p.x * p.y);
    }
    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(uResolution, float2(1.0));
        float3 col = mix(uZenith.rgb, uUpperMid.rgb, smoothstep(0.0, 0.36, uv.y));
        col = mix(col, uLowerMid.rgb, smoothstep(0.32, 0.68, uv.y));
        col = mix(col, uHorizon.rgb, smoothstep(0.64, 1.0, uv.y));
        float wobble = sin(uv.x * 5.2 + uTimePhase * 6.28318) * 0.03;
        float dA = length((uv - float2(0.20, 0.22 + wobble)) * float2(1.0, 1.18));
        col = mix(col, uBloomA.rgb, smoothstep(0.56, 0.0, dA) * uBloomA.a);
        float dB = length((uv - float2(0.60, 0.18 - wobble * 0.6)) * float2(0.95, 1.2));
        col = mix(col, uBloomB.rgb, smoothstep(0.60, 0.0, dB) * uBloomB.a);
        float grain = (hash21(floor(fragCoord * 0.72)) - 0.5) * uGrainAlpha * 1.9;
        return half4(clamp(col + grain, 0.0, 1.0), 1.0);
    }
    """

@Composable
fun rememberWatercolorSkyShaderBrush(layout: HorizonSceneLayout, phase: Float): ShaderBrush? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val shader =
        remember { runCatching { RuntimeShader(WATERCOLOR_SKY_AGSL) }.getOrNull() } ?: return null
    val wash = layout.skyWash
    val atmo =
        remember(wash.phase, wash.isSanctuaryDesaturated) {
            HorizonArchitectureCatalog.atmosphereFor(wash.phase, false, wash.isSanctuaryDesaturated)
        }
    return remember(wash, phase, layout.canvasWidthPt, layout.canvasHeightPt) {
        val z = Color(wash.zenithArgb)
        val u = Color(wash.upperMidArgb)
        val l = Color(wash.lowerMidArgb)
        val h = Color(wash.horizonGlowArgb)
        val bA = Color(atmo.blooms[0].colorArgb)
        val bB = Color(atmo.blooms[1].colorArgb)
        shader.setFloatUniform(
            "uResolution",
            layout.canvasWidthPt.coerceAtLeast(1f) * 3f,
            layout.canvasHeightPt.coerceAtLeast(1f) * 3f,
        )
        shader.setFloatUniform("uZenith", z.red, z.green, z.blue, 1f)
        shader.setFloatUniform("uUpperMid", u.red, u.green, u.blue, 1f)
        shader.setFloatUniform("uLowerMid", l.red, l.green, l.blue, 1f)
        shader.setFloatUniform("uHorizon", h.red, h.green, h.blue, 1f)
        shader.setFloatUniform("uBloomA", bA.red, bA.green, bA.blue, atmo.blooms[0].alpha)
        shader.setFloatUniform("uBloomB", bB.red, bB.green, bB.blue, atmo.blooms[1].alpha)
        shader.setFloatUniform("uGrainAlpha", wash.paperGrainAlpha)
        shader.setFloatUniform("uTimePhase", phase)
        ShaderBrush(shader)
    }
}

fun DrawScope.drawWatercolorAtmosphereAndHills(
    layout: HorizonSceneLayout,
    grainBrush: ShaderBrush,
    skyShaderBrush: ShaderBrush?,
    ripplePhase: Float,
) {
    val wash = layout.skyWash
    val darkTheme =
        Color(wash.zenithArgb).let {
            0.299f * it.red + 0.587f * it.green + 0.114f * it.blue < 0.35f
        }
    val atmo =
        HorizonArchitectureCatalog.atmosphereFor(wash.phase, darkTheme, wash.isSanctuaryDesaturated)
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val groundPx = metrics.groundYPt.dp.toPx()

    drawSkyWashAndBlooms(layout, atmo, skyShaderBrush, groundPx)
    drawSkyStarsAndClouds(layout, atmo, ripplePhase)
    drawLayeredHills(wash, groundPx)
    drawPromenadeSidewalkAndLamps(layout, metrics, atmo, groundPx)
    drawRect(brush = grainBrush)
}

private fun DrawScope.drawSkyWashAndBlooms(
    layout: HorizonSceneLayout,
    atmo: HorizonAtmosphereSpec,
    skyShaderBrush: ShaderBrush?,
    groundPx: Float,
) {
    val wash = layout.skyWash
    if (skyShaderBrush != null) {
        drawRect(brush = skyShaderBrush)
    } else {
        drawRect(
            brush =
                Brush.verticalGradient(
                    0.00f to Color(wash.zenithArgb),
                    0.32f to Color(wash.upperMidArgb),
                    0.60f to Color(wash.lowerMidArgb),
                    0.78f to Color(wash.horizonGlowArgb),
                    1.00f to Color(wash.foregroundMeadowArgb),
                )
        )
    }
    val boost = if (skyShaderBrush != null) 0.45f else 1.0f
    for (bloom in atmo.blooms) {
        val center = Offset(size.width * bloom.centerXFrac, size.height * bloom.centerYFrac)
        val radius = size.width * bloom.radiusFrac
        val col = Color(bloom.colorArgb)
        drawCircle(
            brush =
                Brush.radialGradient(
                    listOf(col.copy(alpha = bloom.alpha * boost), Color.Transparent),
                    center,
                    radius,
                ),
            radius = radius,
            center = center,
        )
    }
    if (wash.ritualVignetteAlpha > 0f) {
        val c = Offset(size.width * 0.5f, groundPx)
        drawRect(
            Brush.radialGradient(
                listOf(
                    Color(wash.lampHaloArgb).copy(alpha = wash.ritualVignetteAlpha),
                    Color.Transparent,
                ),
                c,
                size.width * 0.78f,
            )
        )
    }
}

private fun DrawScope.drawSkyStarsAndClouds(
    layout: HorizonSceneLayout,
    atmo: HorizonAtmosphereSpec,
    ripplePhase: Float,
) {
    val wash = layout.skyWash
    for (star in atmo.stars) {
        val wave = (sin((ripplePhase + star.phaseOffset) * 2f * PI.toFloat()) + 1f) * 0.5f
        val twinkle = if (layout.reduceMotion) 0.78f else 0.48f + 0.52f * wave
        val sx = size.width * star.xFrac
        val sy = size.height * star.yFrac
        val r = star.radiusPt.dp.toPx()
        val sc =
            Color(wash.lampCoreArgb)
                .copy(alpha = twinkle * (if (wash.isSanctuaryDesaturated) 0.55f else 0.90f))
        if (star.isFourPointSparkle) {
            drawLine(sc, Offset(sx - r * 2.1f, sy), Offset(sx + r * 2.1f, sy), 0.8.dp.toPx())
            drawLine(sc, Offset(sx, sy - r * 2.1f), Offset(sx, sy + r * 2.1f), 0.8.dp.toPx())
        } else {
            drawCircle(sc, r, Offset(sx, sy))
        }
    }
    val cloudCol = Color(wash.horizonGlowArgb)
    for (cloud in atmo.clouds) {
        val drift =
            if (layout.reduceMotion) 0f else (ripplePhase - 0.5f) * size.width * cloud.driftSpeed
        val cx = size.width * cloud.centerXFrac + drift
        val cy = size.height * cloud.centerYFrac
        val cw = size.width * cloud.widthFrac
        val ch = cloud.heightPt.dp.toPx() * (0.55f + 0.45f * layout.expandFraction)
        val a = cloud.alpha * (0.55f + 0.45f * layout.expandFraction)
        drawOval(
            cloudCol.copy(alpha = a * 0.82f),
            Offset(cx - cw * 0.5f, cy - ch * 0.42f),
            Size(cw, ch),
        )
        drawOval(
            cloudCol.copy(alpha = a * 0.90f),
            Offset(cx - cw * 0.3f, cy - ch * 0.72f),
            Size(cw * 0.52f, ch * 0.88f),
        )
    }
}

private fun DrawScope.drawLayeredHills(wash: HorizonSkyWash, groundPx: Float) {
    val far =
        Path().apply {
            moveTo(0f, groundPx - 14.dp.toPx())
            cubicTo(
                size.width * 0.22f,
                groundPx - 48.dp.toPx(),
                size.width * 0.54f,
                groundPx - 10.dp.toPx(),
                size.width * 0.78f,
                groundPx - 36.dp.toPx(),
            )
            lineTo(size.width, groundPx - 24.dp.toPx())
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
    drawPath(far, Color(wash.distantHillArgb).copy(alpha = 0.44f))
    val mid =
        Path().apply {
            moveTo(0f, groundPx - 6.dp.toPx())
            cubicTo(
                size.width * 0.30f,
                groundPx - 26.dp.toPx(),
                size.width * 0.66f,
                groundPx - 2.dp.toPx(),
                size.width,
                groundPx - 18.dp.toPx(),
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
    drawPath(mid, Color(wash.distantHillArgb).copy(alpha = 0.74f))
}

private fun DrawScope.drawPromenadeSidewalkAndLamps(
    layout: HorizonSceneLayout,
    metrics: PromenadeHorizonMetrics,
    atmo: HorizonAtmosphereSpec,
    groundPx: Float,
) {
    val wash = layout.skyWash
    val top = metrics.sidewalkTopYPt.dp.toPx()
    val bot = metrics.curbBottomYPt.dp.toPx()
    val endMeadow =
        Color(
            HorizonSceneGeometry.lerpArgb(wash.foregroundMeadowArgb, wash.structureFillArgb, 0.28f)
        )
    drawRect(
        Brush.verticalGradient(
            listOf(Color(wash.foregroundMeadowArgb), endMeadow),
            top,
            size.height,
        ),
        Offset(0f, top),
        Size(size.width, (size.height - top).coerceAtLeast(1f)),
    )
    if (!layout.isCalmEmptyDaySky) {
        val street =
            Color(
                HorizonSceneGeometry.lerpArgb(wash.structureFillArgb, wash.distantHillArgb, 0.32f)
            )
        val ink = Color(wash.structureInkArgb)
        drawRect(
            street.copy(alpha = 0.86f),
            Offset(0f, top),
            Size(size.width, (bot - top).coerceAtLeast(8f)),
        )
        drawLine(
            Color(wash.horizonGlowArgb).copy(alpha = 0.72f),
            Offset(0f, top),
            Offset(size.width, top),
            1.4.dp.toPx(),
        )
        drawLine(ink.copy(alpha = 0.22f), Offset(0f, bot), Offset(size.width, bot), 1.2.dp.toPx())
        val lampH = HorizonSceneGeometry.lerpFloat(16f, 44f, layout.expandFraction).dp.toPx()
        val glowCol = Color(wash.windowWarmGlowArgb)
        for (frac in metrics.streetLampFracs) {
            val lx = size.width * frac
            val ly = groundPx - lampH
            drawLine(ink.copy(alpha = 0.56f), Offset(lx, groundPx), Offset(lx, ly), 1.5.dp.toPx())
            val hr = HorizonSceneGeometry.lerpFloat(10f, 26f, layout.expandFraction).dp.toPx()
            drawCircle(
                Brush.radialGradient(
                    listOf(glowCol.copy(alpha = 0.62f), Color.Transparent),
                    Offset(lx, ly),
                    hr,
                ),
                hr,
                Offset(lx, ly),
            )
            drawCircle(glowCol, 3.dp.toPx(), Offset(lx, ly))
        }
    }
    if (layout.expandFraction > 0.20f) {
        val a = ((layout.expandFraction - 0.20f) / 0.80f).coerceIn(0f, 1f)
        val tuftInk = Color(wash.structureInkArgb).copy(alpha = 0.24f * a)
        for (t in atmo.grassTufts) {
            val tx = size.width * t.xFrac
            val ty = (bot + t.yOffsetFromRidgePt.dp.toPx()).coerceAtMost(size.height - 6.dp.toPx())
            val s = t.scale * 4.2.dp.toPx()
            drawLine(tuftInk, Offset(tx, ty), Offset(tx - s * 0.6f, ty - s), 0.9.dp.toPx())
            drawLine(tuftInk, Offset(tx, ty), Offset(tx + s * 0.7f, ty - s * 0.85f), 0.9.dp.toPx())
            if (t.hasBlossom)
                drawCircle(
                    Color(t.blossomArgb).copy(alpha = 0.80f * a),
                    1.8.dp.toPx(),
                    Offset(tx, ty - s * 1.1f),
                )
        }
    }
}

fun DrawScope.drawPainterlySolarArcAndLamp(layout: HorizonSceneLayout, ripplePhase: Float) {
    val wash = layout.skyWash
    val atmo =
        HorizonArchitectureCatalog.atmosphereFor(wash.phase, false, wash.isSanctuaryDesaturated)
    val arcPath = Path()
    for (step in 0..32) {
        val (xPt, yPt) =
            HorizonSceneGeometry.solarArcPoint(
                ((step / 32f) * 1439f).toInt(),
                layout.canvasWidthPt,
                layout.canvasHeightPt,
                layout.expandFraction,
                layout.isRtl,
            )
        if (step == 0) arcPath.moveTo(xPt.dp.toPx(), yPt.dp.toPx())
        else arcPath.lineTo(xPt.dp.toPx(), yPt.dp.toPx())
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 7.dp.toPx()))
    drawPath(
        arcPath,
        Color(wash.structureInkArgb).copy(alpha = 0.13f),
        style = Stroke(1.0.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash),
    )
    val center = Offset(layout.lamp.centerXPt.dp.toPx(), layout.lamp.centerYPt.dp.toPx())
    val haloPx = layout.lamp.haloRadiusPt.dp.toPx()
    val corePx = layout.lamp.radiusPt.dp.toPx()
    drawCircle(
        Brush.radialGradient(
            listOf(Color(wash.lampHaloArgb).copy(alpha = 0.56f), Color.Transparent),
            center,
            haloPx * 1.18f,
        ),
        haloPx * 1.18f,
        center,
    )
    if (!layout.lamp.isMoonLamp && atmo.showSunRays && layout.expandFraction > 0.22f) {
        val alpha =
            ((layout.expandFraction - 0.22f) / 0.78f) *
                (if (wash.isSanctuaryDesaturated) 0.28f else 0.58f)
        val drift = if (layout.reduceMotion) 0f else ripplePhase * (360f / atmo.rayCount)
        for (i in 0 until atmo.rayCount) {
            val rad = (i * (360f / atmo.rayCount) + drift) * (PI / 180.0)
            val r0 = corePx * 1.24f
            val r1 = corePx * (if (i % 2 == 0) 1.72f else 1.50f)
            drawLine(
                Color(wash.lampCoreArgb).copy(alpha = alpha),
                Offset(center.x + cos(rad).toFloat() * r0, center.y + sin(rad).toFloat() * r0),
                Offset(center.x + cos(rad).toFloat() * r1, center.y + sin(rad).toFloat() * r1),
                2.1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
    drawCircle(Color(wash.lampCoreArgb), corePx, center)
    if (layout.lamp.isMoonLamp) {
        val dx = if (layout.isRtl) -corePx * 0.34f else corePx * 0.34f
        drawCircle(
            Color(wash.upperMidArgb),
            corePx * 0.78f,
            Offset(center.x + dx, center.y - corePx * 0.20f),
        )
    }
}

fun DrawScope.drawPromenadeFriendCharacter(
    orb: HorizonPeerOrbLayout,
    layout: HorizonSceneLayout,
    ripplePhase: Float,
) {
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val pose =
        HorizonArchitectureCatalog.computeWalkPose(
            orb.peerId,
            layout.expandFraction,
            ripplePhase,
            layout.reduceMotion,
        )
    val wash = layout.skyWash
    val cx = (orb.centerXPt + pose.xOffsetPt).dp.toPx()
    val footY = metrics.groundYPt.dp.toPx() + pose.bobYPt.dp.toPx()
    val h = metrics.characterHeightPt.dp.toPx()
    val w = h * 0.56f
    val ink = Color(wash.structureInkArgb).copy(alpha = 0.74f)
    val stroke =
        Stroke((h * 0.032f).coerceIn(0.8f, 1.7f), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val arch = PromenadeFriendArchetype.fromSlot(orb.avatarSlot)

    drawPromenadeFriendRipples(orb, wash, cx, footY, w, ripplePhase, ink)
    drawOval(
        Color(wash.structureInkArgb).copy(alpha = 0.20f),
        Offset(cx - w * 0.48f, footY - h * 0.06f),
        Size(w * 0.96f, h * 0.14f),
    )
    scale(if (pose.facingRight) 1f else -1f, 1f, Offset(cx, footY)) {
        drawFriendBodyAndHead(arch, cx, footY, w, h, pose.stridePhase, ink, stroke)
    }
    if (orb.showsChatterBubble) {
        val bc = Offset(cx + w * 0.44f, footY - h * 0.98f)
        drawCircle(Color(0xFFFFFCF6L).copy(alpha = 0.95f), (h * 0.10f).coerceIn(3.5f, 7f), bc)
        drawCircle(
            ink.copy(alpha = 0.42f),
            (h * 0.10f).coerceIn(3.5f, 7f),
            bc,
            style = Stroke(0.9.dp.toPx()),
        )
    }
}

private fun DrawScope.drawFriendBodyAndHead(
    arch: PromenadeFriendArchetype,
    cx: Float,
    footY: Float,
    w: Float,
    h: Float,
    stride: Float,
    ink: Color,
    stroke: Stroke,
) {
    val (fur, sweater) =
        when (arch) {
            PromenadeFriendArchetype.FOX -> Color(0xFFD98756L) to Color(0xFFE7D3B8L)
            PromenadeFriendArchetype.BEAR -> Color(0xFF9F7A61L) to Color(0xFFD98C82L)
            PromenadeFriendArchetype.CAT -> Color(0xFFEAE3E1L) to Color(0xFFE3C677L)
            PromenadeFriendArchetype.OWL -> Color(0xFFB39986L) to Color(0xFF8AA08DL)
        }
    val sx = stride * w * 0.16f
    drawLine(
        ink,
        Offset(cx - w * 0.10f, footY - h * 0.20f),
        Offset(cx - w * 0.10f + sx, footY - h * 0.02f),
        (w * 0.14f).coerceAtLeast(1.8f),
        StrokeCap.Round,
    )
    drawLine(
        ink,
        Offset(cx + w * 0.10f, footY - h * 0.20f),
        Offset(cx + w * 0.10f - sx, footY - h * 0.02f),
        (w * 0.14f).coerceAtLeast(1.8f),
        StrokeCap.Round,
    )
    drawRoundRect(
        sweater,
        Offset(cx - w * 0.28f, footY - h * 0.56f),
        Size(w * 0.56f, h * 0.38f),
        CornerRadius(w * 0.24f),
    )
    drawRoundRect(
        ink,
        Offset(cx - w * 0.28f, footY - h * 0.56f),
        Size(w * 0.56f, h * 0.38f),
        CornerRadius(w * 0.24f),
        stroke,
    )
    val hy = footY - h * 0.72f
    val hr = w * 0.34f
    if (arch == PromenadeFriendArchetype.BEAR) {
        drawCircle(fur, hr * 0.38f, Offset(cx - hr * 0.68f, hy - hr * 0.72f))
        drawCircle(fur, hr * 0.38f, Offset(cx + hr * 0.68f, hy - hr * 0.72f))
    } else {
        val ears =
            Path().apply {
                moveTo(cx - hr * 0.78f, hy - hr * 0.28f)
                lineTo(cx - hr * 0.62f, hy - hr * 1.24f)
                lineTo(cx - hr * 0.12f, hy - hr * 0.72f)
                close()
                moveTo(cx + hr * 0.12f, hy - hr * 0.72f)
                lineTo(cx + hr * 0.62f, hy - hr * 1.24f)
                lineTo(cx + hr * 0.78f, hy - hr * 0.28f)
                close()
            }
        drawPath(ears, fur)
        drawPath(ears, ink, style = stroke)
    }
    drawOval(fur, Offset(cx - hr, hy - hr * 0.88f), Size(hr * 2f, hr * 1.76f))
    drawOval(ink, Offset(cx - hr, hy - hr * 0.88f), Size(hr * 2f, hr * 1.76f), style = stroke)
    drawOval(
        Color(0xFFFFF6EBL),
        Offset(cx - hr * 0.42f, hy - hr * 0.04f),
        Size(hr * 1.05f, hr * 0.66f),
    )
    drawCircle(ink, (h * 0.025f).coerceAtLeast(1.1f), Offset(cx + hr * 0.28f, hy - hr * 0.12f))
    drawCircle(ink, (h * 0.025f).coerceAtLeast(1.1f), Offset(cx - hr * 0.10f, hy - hr * 0.12f))
}

private fun DrawScope.drawPromenadeFriendRipples(
    orb: HorizonPeerOrbLayout,
    wash: HorizonSkyWash,
    cx: Float,
    footY: Float,
    w: Float,
    phase: Float,
    ink: Color,
) {
    for (ring in 0 until orb.audioRippleRings) {
        val lp = (phase + ring * 0.45f) % 1f
        val rx = w * (0.65f + 0.90f * lp)
        val ry = rx * 0.30f
        val a = (1f - lp) * (if (wash.isSanctuaryDesaturated) 0.20f else 0.42f)
        drawOval(
            Color(wash.lampHaloArgb).copy(alpha = a * 0.4f),
            Offset(cx - rx, footY - ry),
            Size(rx * 2f, ry * 2f),
        )
        drawOval(
            ink.copy(alpha = a * 0.55f),
            Offset(cx - rx, footY - ry),
            Size(rx * 2f, ry * 2f),
            style = Stroke(1.1.dp.toPx()),
        )
    }
}
