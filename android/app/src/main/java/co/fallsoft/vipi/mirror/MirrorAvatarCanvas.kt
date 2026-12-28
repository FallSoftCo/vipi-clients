package co.fallsoft.vipi.mirror

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Axis-aligned & radial bounds for a transformed [MirrorPathCommand] sequence (`256×256`). */
data class MirrorPathBounds(
    val empty: Boolean,
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double,
    val maxRadiusFromOpticalCenter: Double,
) {
    val width: Double
        get() = if (empty) 0.0 else maxX - minX

    val height: Double
        get() = if (empty) 0.0 else maxY - minY
}

/** Pure geometry, color, gradient, shadow, and `3×3` matrix bridge for Compose [Canvas]. */
object MirrorVectorGraphics {
    val DEFAULT_IDLE_CLIPS: List<MirrorActiveClipInstance> =
        listOf(MirrorActiveClipInstance(clipId = "idle_alive"))

    internal data class GrainSpeck(val x: Float, val y: Float, val r: Float, val warm: Boolean)

    internal val PAPER_GRAIN_SPECKS: List<GrainSpeck> by lazy {
        val list = ArrayList<GrainSpeck>(180)
        var s = 0x517CC1B727220A95uL
        repeat(180) { i ->
            s = (s xor (s shl 13))
            s = (s xor (s shr 7))
            s = (s xor (s shl 17))
            val x = 18f + ((s and 0xFFFFuL).toFloat() / 65535f) * 220f
            val y = 18f + (((s shr 16) and 0xFFFFuL).toFloat() / 65535f) * 220f
            val r = 0.55f + (((s shr 32) and 0xFFuL).toFloat() / 255f) * 0.95f
            list.add(GrainSpeck(x, y, r, warm = (i and 1) == 0))
        }
        list
    }

    fun buildComposePath(
        commands: List<MirrorPathCommand>,
        fillRule: MirrorFillRule = MirrorFillRule.NONZERO,
    ): Path = MirrorRenderCache.getOrBuildPath(commands, fillRule)

    /**
     * Converts [MirrorTransform2D] (`[a, c, tx; b, d, ty; 0, 0, 1]`) into Compose's column-major
     * [Matrix] so `matrix.map(Offset(x, y))` equals `transform.transformPoint(MirrorPoint(x, y))`.
     */
    fun toComposeMatrix(transform: MirrorTransform2D): Matrix {
        val matrix = Matrix()
        matrix.values[Matrix.ScaleX] = transform.a.toFloat()
        matrix.values[Matrix.SkewX] = transform.c.toFloat()
        matrix.values[Matrix.TranslateX] = transform.tx.toFloat()
        matrix.values[Matrix.SkewY] = transform.b.toFloat()
        matrix.values[Matrix.ScaleY] = transform.d.toFloat()
        matrix.values[Matrix.TranslateY] = transform.ty.toFloat()
        return matrix
    }

    /** Converts [MirrorTransform2D] into a `3×3` row-major float array for `Matrix.setValues`. */
    fun toRowMajor3x3(transform: MirrorTransform2D): FloatArray =
        floatArrayOf(
            transform.a.toFloat(),
            transform.c.toFloat(),
            transform.tx.toFloat(),
            transform.b.toFloat(),
            transform.d.toFloat(),
            transform.ty.toFloat(),
            0f,
            0f,
            1f,
        )

    fun mapStrokeCap(lineCap: MirrorLineCap): StrokeCap =
        when (lineCap) {
            MirrorLineCap.ROUND -> StrokeCap.Round
            MirrorLineCap.BUTT -> StrokeCap.Butt
            MirrorLineCap.SQUARE -> StrokeCap.Square
        }

    fun parseHexArgb(rawHex: String, opacity: Double = 1.0): Long? {
        val normalized = MirrorGuavaPalette.normalizeHexColor(rawHex) ?: return null
        val rgb = normalized.substring(1).toLongOrNull(16) ?: return null
        val clampedOpacity = if (opacity.isFinite()) opacity.coerceIn(0.0, 1.0) else 0.0
        val alpha = (clampedOpacity * 255.0).roundToInt().coerceIn(0, 255).toLong()
        return (alpha shl 24) or rgb
    }

    fun parseComposeColor(rawHex: String, opacity: Double = 1.0): Color? {
        val base = MirrorRenderCache.getOrParseBaseColor(rawHex) ?: return null
        val clamped = if (opacity.isFinite()) opacity.coerceIn(0.0, 1.0).toFloat() else 0f
        return if (clamped >= 0.999f) base else base.copy(alpha = clamped)
    }

    internal fun parseComposeColorUncached(rawHex: String, opacity: Double = 1.0): Color? {
        val argb = parseHexArgb(rawHex, opacity) ?: return null
        return Color(argb.toInt())
    }

    fun buildComposeBrush(gradient: MirrorResolvedGradient): Brush? {
        if (gradient.stops.size < 2) return null
        val colorStops =
            gradient.stops
                .sortedBy { it.offset }
                .map { stop ->
                    val color = parseComposeColor(stop.hex, stop.opacity) ?: return null
                    stop.offset.toFloat().coerceIn(0f, 1f) to color
                }
                .toTypedArray()
        return when (gradient.kind) {
            MirrorGradientKind.LINEAR ->
                Brush.linearGradient(
                    colorStops = colorStops,
                    start = Offset(gradient.x0.toFloat(), gradient.y0.toFloat()),
                    end = Offset(gradient.x1.toFloat(), gradient.y1.toFloat()),
                )
            MirrorGradientKind.RADIAL ->
                Brush.radialGradient(
                    colorStops = colorStops,
                    center = Offset(gradient.x0.toFloat(), gradient.y0.toFloat()),
                    radius = gradient.radius.toFloat().coerceAtLeast(0.5f),
                )
        }
    }

    /** Computes exact control/endpoint bounds of [commands] transformed by [transform]. */
    fun computeBounds(
        commands: List<MirrorPathCommand>,
        transform: MirrorTransform2D = MirrorTransform2D.IDENTITY,
    ): MirrorPathBounds {
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        var maxR = 0.0
        var hasPoints = false

        fun include(px: Double, py: Double, isEndpoint: Boolean) {
            val pt = transform.transformPoint(MirrorPoint(px, py))
            minX = min(minX, pt.x)
            minY = min(minY, pt.y)
            maxX = max(maxX, pt.x)
            maxY = max(maxY, pt.y)
            if (isEndpoint) {
                val r =
                    hypot(
                        pt.x - MirrorPolicy.OPTICAL_CENTER_X,
                        pt.y - MirrorPolicy.OPTICAL_CENTER_Y,
                    )
                maxR = max(maxR, r)
            }
            hasPoints = true
        }

        for (cmd in commands) {
            when (cmd) {
                is MirrorPathCommand.MoveTo -> include(cmd.x, cmd.y, isEndpoint = true)
                is MirrorPathCommand.LineTo -> include(cmd.x, cmd.y, isEndpoint = true)
                is MirrorPathCommand.QuadTo -> {
                    include(cmd.x1, cmd.y1, isEndpoint = false)
                    include(cmd.x, cmd.y, isEndpoint = true)
                }
                is MirrorPathCommand.CubicTo -> {
                    include(cmd.x1, cmd.y1, isEndpoint = false)
                    include(cmd.x2, cmd.y2, isEndpoint = false)
                    include(cmd.x, cmd.y, isEndpoint = true)
                }
                MirrorPathCommand.Close -> Unit
            }
        }
        return if (!hasPoints) {
            MirrorPathBounds(true, 0.0, 0.0, 0.0, 0.0, 0.0)
        } else {
            MirrorPathBounds(false, minX, minY, maxX, maxY, maxR)
        }
    }

    fun computeSceneEndpointMaxRadius(scene: MirrorCompiledScene): Double {
        var maxRadius = 0.0
        for (layer in scene.layers) {
            for (primitive in layer.primitives) {
                val bounds = computeBounds(primitive.commands, layer.worldTransform)
                if (!bounds.empty) {
                    maxRadius = max(maxRadius, bounds.maxRadiusFromOpticalCenter)
                }
            }
        }
        return maxRadius
    }
}

/** Deterministic motion policy for `MirrorAvatarCanvas` (`ANIMATOR_DURATION_SCALE == 0f`). */
object MirrorMotionPolicy {
    fun shouldReduceMotion(
        explicitReduceMotion: Boolean,
        animatorDurationScale: Float,
        powerSaveActive: Boolean = false,
    ): Boolean =
        explicitReduceMotion ||
            !animatorDurationScale.isFinite() ||
            animatorDurationScale <= 0f ||
            powerSaveActive

    fun readAnimatorDurationScale(context: Context): Float {
        val raw =
            try {
                Settings.Global.getString(
                        context.contentResolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                    )
                    ?.toFloatOrNull()
            } catch (_: SecurityException) {
                null
            } catch (_: RuntimeException) {
                null
            }
        if (raw != null) return raw
        return if (ValueAnimator.areAnimatorsEnabled()) 1f else 0f
    }

    fun resolveStaticHeroTimestampMs(clipId: String, catalog: MirrorCatalog): Long {
        val clip = catalog.clips[clipId] ?: return 0L
        return clip.staticHeroMs.coerceIn(0L, clip.durationMs)
    }

    fun hasContinuousOrActiveMotion(
        activeClips: List<MirrorActiveClipInstance>,
        catalog: MirrorCatalog,
        elapsedTimeMs: Long,
        reduceMotion: Boolean,
    ): Boolean {
        if (reduceMotion || activeClips.isEmpty()) return false
        for (inst in activeClips) {
            val clip = catalog.clips[inst.clipId] ?: continue
            if (inst.weight <= 0.0 || clip.durationMs <= 0L) continue
            when (clip.playbackMode) {
                MirrorPlaybackMode.LOOP,
                MirrorPlaybackMode.PING_PONG -> return true
                MirrorPlaybackMode.ONE_SHOT -> {
                    val local = elapsedTimeMs - inst.startTimeMs
                    if (local < clip.durationMs) return true
                }
            }
        }
        return false
    }

    fun resolveAppearance(isDark: Boolean, increasedContrast: Boolean): MirrorAppearance =
        when {
            isDark && increasedContrast -> MirrorAppearance.INCREASED_CONTRAST_DARK
            isDark -> MirrorAppearance.DARK
            increasedContrast -> MirrorAppearance.INCREASED_CONTRAST_LIGHT
            else -> MirrorAppearance.LIGHT
        }
}

/** Optional presentation transforms for `MirrorAvatarCanvas` (`full_body`, `viewAngle`, walk). */
data class MirrorAvatarStageOptions(
    val facingLeft: Boolean = false,
    val borderless: Boolean = false,
    val framing: MirrorFraming = MirrorFraming.PORTRAIT,
    val viewAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
)

/**
 * Live animated Guava & Ink v2 storybook vector character renderer (`32dp` chat token -> `240dp`
 * Floor `-1` Mirror Studio stage, plus borderless `facingLeft` promenade support for the `+0.5`
 * Living Horizon street).
 */
@Composable
fun MirrorAvatarCanvas(
    identity: MirrorIdentityDescriptor?,
    modifier: Modifier = Modifier,
    catalog: MirrorCatalog = MirrorV3CatalogCodec.CORE_PACK_V3,
    surface: MirrorRenderSurface = MirrorRenderSurface.CHAT_LIST,
    activeClips: List<MirrorActiveClipInstance> = MirrorVectorGraphics.DEFAULT_IDLE_CLIPS,
    reduceMotion: Boolean = false,
    profilePhoto: ImageBitmap? = null,
    monogramText: String = "?",
    showHybridCornerBadge: Boolean = true,
    stageOptions: MirrorAvatarStageOptions = MirrorAvatarStageOptions(),
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    val vipiMotionEnabled = rememberVipiMotionEnabled()
    val systemScale =
        remember(context, vipiMotionEnabled) {
            MirrorMotionPolicy.readAnimatorDurationScale(context)
        }
    val effectiveReduceMotion =
        MirrorMotionPolicy.shouldReduceMotion(
            explicitReduceMotion = reduceMotion,
            animatorDurationScale = systemScale,
            powerSaveActive = !vipiMotionEnabled,
        )
    val isDark = palette.canvas.luminance() < 0.5f || isSystemInDarkTheme()
    val increasedContrast = prefersIncreasedContrast()
    val appearance = MirrorMotionPolicy.resolveAppearance(isDark, increasedContrast)

    val presentation =
        MirrorLayerGraph.resolveSurfacePresentation(
            identity = identity,
            surface = surface,
            hasProfilePhoto = profilePhoto != null,
        )

    val resolvedClips =
        remember(activeClips, catalog) {
            MirrorV3CatalogCodec.upgradeLegacyClips(activeClips, catalog)
        }
    val animateContinuously =
        surface == MirrorRenderSurface.MIRROR_STUDIO ||
            resolvedClips != MirrorVectorGraphics.DEFAULT_IDLE_CLIPS
    val isActiveFloor = co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor.current
    var elapsedMs by remember(resolvedClips, effectiveReduceMotion) { mutableLongStateOf(0L) }
    LaunchedEffect(
        isActiveFloor,
        resolvedClips,
        effectiveReduceMotion,
        presentation,
        animateContinuously,
    ) {
        if (!isActiveFloor) return@LaunchedEffect
        if (
            presentation != MirrorSurfacePresentation.VECTOR_AVATAR &&
                !(showHybridCornerBadge && identity?.mode == MirrorIdentityMode.HYBRID)
        ) {
            return@LaunchedEffect
        }
        if (effectiveReduceMotion || resolvedClips.isEmpty() || !animateContinuously) {
            elapsedMs = 0L
            return@LaunchedEffect
        }
        var startNanos = -1L
        while (
            MirrorMotionPolicy.hasContinuousOrActiveMotion(
                activeClips = resolvedClips,
                catalog = catalog,
                elapsedTimeMs = elapsedMs,
                reduceMotion = false,
            )
        ) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                elapsedMs = ((frameNanos - startNanos) / 1_000_000L).coerceAtLeast(0L)
            }
        }
    }

    val a11yMod =
        if (contentDescription != null) {
            modifier.semantics {
                this.contentDescription = contentDescription
                this.role = Role.Image
            }
        } else {
            modifier
        }

    when (presentation) {
        MirrorSurfacePresentation.VECTOR_AVATAR -> {
            val activeIdentity =
                MirrorV3CatalogCodec.upgradeLegacyIdentity(
                    identity ?: MirrorIdentityDescriptor(revision = 1L, speciesId = "red_fox"),
                    catalog,
                )
            val scene =
                remember(
                    activeIdentity,
                    catalog,
                    appearance,
                    resolvedClips,
                    elapsedMs,
                    effectiveReduceMotion,
                    stageOptions.framing,
                    stageOptions.viewAngle,
                ) {
                    MirrorLayerGraph.compileScene(
                        identity = activeIdentity,
                        catalog = catalog,
                        appearance = appearance,
                        activeClips = resolvedClips,
                        timeMs = elapsedMs,
                        reduceMotion = effectiveReduceMotion,
                        framing = stageOptions.framing,
                        viewAngle = stageOptions.viewAngle,
                    )
                }
            Box(modifier = a11yMod, contentAlignment = Alignment.BottomEnd) {
                MirrorCompiledSceneCanvas(
                    scene = scene,
                    modifier = Modifier.fillMaxSize(),
                    facingLeft = stageOptions.facingLeft,
                    borderless = stageOptions.borderless,
                )
                if (
                    showHybridCornerBadge &&
                        activeIdentity.mode == MirrorIdentityMode.HYBRID &&
                        profilePhoto != null &&
                        surface == MirrorRenderSurface.MIRROR_STUDIO
                ) {
                    MirrorPhotoCornerPip(photo = profilePhoto)
                }
            }
        }
        MirrorSurfacePresentation.PROFILE_PHOTO -> {
            Box(modifier = a11yMod, contentAlignment = Alignment.BottomEnd) {
                if (profilePhoto != null) {
                    Image(
                        bitmap = profilePhoto,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier.fillMaxSize()
                                .clip(CircleShape)
                                .border(1.5.dp, palette.separator, CircleShape),
                    )
                } else {
                    MirrorMonogramCircle(monogramText = monogramText, appearance = appearance)
                }
                if (
                    showHybridCornerBadge &&
                        identity != null &&
                        identity.mode == MirrorIdentityMode.HYBRID
                ) {
                    val badgeScene =
                        remember(
                            identity,
                            catalog,
                            appearance,
                            elapsedMs,
                            effectiveReduceMotion,
                        ) {
                            MirrorLayerGraph.compileScene(
                                identity =
                                    MirrorV3CatalogCodec.upgradeLegacyIdentity(identity, catalog),
                                catalog = catalog,
                                appearance = appearance,
                                activeClips = resolvedClips,
                                timeMs = elapsedMs,
                                reduceMotion = effectiveReduceMotion,
                            )
                        }
                    Box(
                        modifier =
                            Modifier.fillMaxSize(0.38f)
                                .clip(CircleShape)
                                .background(palette.surface, CircleShape)
                                .border(1.dp, palette.separator, CircleShape)
                                .padding(1.dp)
                    ) {
                        MirrorCompiledSceneCanvas(
                            scene = badgeScene,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        MirrorSurfacePresentation.MONOGRAM_FALLBACK -> {
            Box(modifier = a11yMod) {
                MirrorMonogramCircle(monogramText = monogramText, appearance = appearance)
            }
        }
    }
}

@Composable
internal fun MirrorCompiledSceneCanvas(
    scene: MirrorCompiledScene,
    modifier: Modifier = Modifier,
    facingLeft: Boolean = false,
    borderless: Boolean = false,
) {
    val outerClipPath = remember {
        Path().apply {
            val r = MirrorPolicy.OUTER_MASK_RADIUS.toFloat()
            val cx = MirrorPolicy.OPTICAL_CENTER_X.toFloat()
            val cy = MirrorPolicy.OPTICAL_CENTER_Y.toFloat()
            addOval(Rect(cx - r, cy - r, cx + r, cy + r))
        }
    }
    Canvas(modifier = modifier) {
        if (!scene.valid || size.minDimension <= 0f) return@Canvas
        val crop = scene.portraitCrop
        val isFullBody = scene.framing == MirrorFraming.FULL_BODY

        val flipHorizontal = facingLeft != scene.mirrorHorizontal
        if (isFullBody) {
            val vbW = scene.viewBoxWidth.toFloat().coerceAtLeast(1f)
            val vbH = scene.viewBoxHeight.toFloat().coerceAtLeast(1f)
            val scaleFactor = min(size.width / vbW, size.height / vbH)
            val offsetX = (size.width - vbW * scaleFactor) * 0.5f
            val offsetY = (size.height - vbH * scaleFactor) * 0.5f
            withTransform({
                translate(left = offsetX, top = offsetY)
                scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero)
                if (flipHorizontal) {
                    scale(scaleX = -1f, scaleY = 1f, pivot = Offset(vbW * 0.5f, vbH * 0.5f))
                }
            }) {
                for (layer in scene.layers) {
                    if (layer.slot == "bg_shape" && borderless) continue
                    drawMirrorLayer(layer)
                }
            }
            return@Canvas
        }

        val side = size.minDimension
        val scaleFactor = side / MirrorPolicy.VIEWBOX_SIZE.toFloat()
        val offsetX = (size.width - side) * 0.5f
        val offsetY = (size.height - side) * 0.5f

        withTransform({
            translate(left = offsetX, top = offsetY)
            scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero)
            if (!borderless) clipPath(outerClipPath)
            if (flipHorizontal) {
                scale(
                    scaleX = -1f,
                    scaleY = 1f,
                    pivot =
                        Offset(
                            MirrorPolicy.OPTICAL_CENTER_X.toFloat(),
                            MirrorPolicy.OPTICAL_CENTER_Y.toFloat(),
                        ),
                )
            }
            if (crop != null) {
                val cropScale = (MirrorPolicy.VIEWBOX_SIZE / crop.size.coerceAtLeast(1.0)).toFloat()
                translate(
                    left = (MirrorPolicy.OPTICAL_CENTER_X - crop.centerX * cropScale).toFloat(),
                    top = (MirrorPolicy.OPTICAL_CENTER_Y - crop.centerY * cropScale).toFloat(),
                )
                scale(scaleX = cropScale, scaleY = cropScale, pivot = Offset.Zero)
            }
        }) {
            val hasMedallion = scene.layers.any { it.slot == "bg_shape" } && !borderless
            for (layer in scene.layers) {
                if (crop != null && layer.slot == "shadow_ground") continue
                drawMirrorLayer(layer)
            }
            if (hasMedallion) {
                drawPaperGrainAndRimLight()
            }
        }
    }
}

internal fun DrawScope.drawMirrorLayer(layer: MirrorCompiledLayer) {
    val layerMatrix = MirrorVectorGraphics.toComposeMatrix(layer.worldTransform)
    val useSingleShadowPass = size.minDimension <= MirrorRenderCache.SMALL_AVATAR_SINGLE_SHADOW_PX
    val maskPaths =
        layer.appliedClipMasks.map { mask ->
            MirrorVectorGraphics.buildComposePath(mask.commands, MirrorFillRule.NONZERO)
        }
    withTransform({
        transform(layerMatrix)
        for (maskPath in maskPaths) {
            clipPath(maskPath)
        }
    }) {
        for (primitive in layer.primitives) {
            if (primitive.opacity <= 0.0) continue
            val path =
                MirrorVectorGraphics.buildComposePath(
                    commands = primitive.commands,
                    fillRule = primitive.fillRule,
                )
            primitive.shadow?.let { sh ->
                drawSoftShadowPass(path, sh, singlePass = useSingleShadowPass)
            }
            val grad = primitive.fillGradient
            if (grad != null) {
                MirrorVectorGraphics.buildComposeBrush(grad)?.let { brush ->
                    drawPath(
                        path = path,
                        brush = brush,
                        alpha = primitive.opacity.toFloat(),
                        style = Fill,
                    )
                }
            } else {
                val fillHex = primitive.fillHex
                if (fillHex != null) {
                    MirrorVectorGraphics.parseComposeColor(fillHex, primitive.opacity)?.let { color
                        ->
                        drawPath(path = path, color = color, style = Fill)
                    }
                }
            }
            val strokeHex = primitive.strokeHex
            if (strokeHex != null && primitive.strokeWidth > 0.0) {
                MirrorVectorGraphics.parseComposeColor(strokeHex, primitive.opacity)?.let { color ->
                    drawPath(
                        path = path,
                        color = color,
                        style =
                            Stroke(
                                width = primitive.strokeWidth.toFloat(),
                                cap = MirrorVectorGraphics.mapStrokeCap(primitive.lineCap),
                                join = StrokeJoin.Round,
                            ),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawSoftShadowPass(
    path: Path,
    sh: MirrorResolvedShadow,
    singlePass: Boolean = false,
) {
    val baseColor = MirrorVectorGraphics.parseComposeColor(sh.hex, sh.opacity) ?: return
    if (singlePass) {
        val c = baseColor.copy(alpha = (baseColor.alpha * 0.42f).coerceIn(0f, 1f))
        withTransform({ translate(left = sh.dx.toFloat(), top = sh.dy.toFloat()) }) {
            drawPath(path = path, color = c, style = Fill)
        }
        return
    }
    val taps = 3
    for (i in 0 until taps) {
        val factor = 0.55f + i * 0.45f
        val alphaScale = (0.48f / taps.toFloat()) * (1.2f - i * 0.28f)
        val c = baseColor.copy(alpha = (baseColor.alpha * alphaScale).coerceIn(0f, 1f))
        withTransform({
            translate(left = sh.dx.toFloat() * factor, top = sh.dy.toFloat() * factor)
        }) {
            drawPath(path = path, color = c, style = Fill)
            if (sh.blur > 0.5) {
                drawPath(
                    path = path,
                    color = c.copy(alpha = c.alpha * 0.55f),
                    style =
                        Stroke(
                            width = (sh.blur * 0.55 * factor).toFloat(),
                            join = StrokeJoin.Round,
                        ),
                )
            }
        }
    }
}

private fun DrawScope.drawPaperGrainAndRimLight() {
    val warmSpeck = Color(0xFFFFF8EE).copy(alpha = 0.105f)
    val inkSpeck = Color(0xFF3A242D).copy(alpha = 0.052f)
    for (speck in MirrorVectorGraphics.PAPER_GRAIN_SPECKS) {
        drawCircle(
            color = if (speck.warm) warmSpeck else inkSpeck,
            radius = speck.r,
            center = Offset(speck.x, speck.y),
        )
    }
    val fiberColor = Color(0xFF3A242D).copy(alpha = 0.032f)
    for (i in MirrorVectorGraphics.PAPER_GRAIN_SPECKS.indices step 4) {
        val sp = MirrorVectorGraphics.PAPER_GRAIN_SPECKS[i]
        drawLine(
            color = fiberColor,
            start = Offset(sp.x, sp.y),
            end = Offset(sp.x + 6.0f, sp.y + 1.9f),
            strokeWidth = 0.95f,
        )
    }
    drawCircle(
        brush =
            Brush.radialGradient(
                colorStops =
                    arrayOf(
                        0f to Color(0xFFFFF8EC).copy(alpha = 0.12f),
                        0.55f to Color.Transparent,
                        1f to Color(0xFF3A232B).copy(alpha = 0.04f),
                    ),
                center = Offset(96f, 84f),
                radius = 175f,
            ),
        radius = 100f,
        center = Offset(128f, 128f),
    )
    drawCircle(
        color = Color(0xFFFFFDF8).copy(alpha = 0.88f),
        radius = 101.2f,
        center = Offset(128f, 128f),
        style = Stroke(width = 3.6f),
    )
}

@Composable
private fun MirrorPhotoCornerPip(photo: ImageBitmap) {
    val palette = vipiPalette()
    Box(
        modifier =
            Modifier.fillMaxSize(0.28f)
                .clip(CircleShape)
                .background(palette.surface, CircleShape)
                .border(1.5.dp, palette.outline, CircleShape)
                .padding(2.dp)
    ) {
        Image(
            bitmap = photo,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape),
        )
    }
}

@Composable
private fun MirrorMonogramCircle(monogramText: String, appearance: MirrorAppearance) {
    val palette = vipiPalette()
    val bgHex = MirrorGuavaPalette.resolveBackgroundSlotHex(0, appearance)
    val bgColor = MirrorVectorGraphics.parseComposeColor(bgHex) ?: palette.subdued
    val glyph = monogramText.trim().takeIf { it.isNotEmpty() }?.take(1)?.uppercase() ?: "?"
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.fillMaxSize()
                .clip(CircleShape)
                .background(bgColor, CircleShape)
                .border(1.dp, palette.separator, CircleShape),
    ) {
        Text(
            text = glyph,
            color = palette.avatarInk,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
