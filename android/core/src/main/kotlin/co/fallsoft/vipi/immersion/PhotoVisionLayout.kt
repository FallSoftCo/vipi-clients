package co.fallsoft.vipi.immersion

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Pure pixel-space rectangle in viewport coordinates. */
data class ViewportRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float
        get() = max(0f, right - left)

    val height: Float
        get() = max(0f, bottom - top)

    val centerX: Float
        get() = (left + right) * 0.5f

    val centerY: Float
        get() = (top + bottom) * 0.5f
}

data class ViewportPoint(val x: Float, val y: Float)

/** Snapshot of full-screen photo viewer transform used to map `0..1000` photo coordinates. */
data class PhotoViewportTransform(
    val containerWidth: Float,
    val containerHeight: Float,
    val imageWidth: Int,
    val imageHeight: Int,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val dismissDragY: Float = 0f,
)

/** Unplaced floating pill with its live transformed image anchor and measured size. */
data class PinLayoutInput(
    val id: String,
    val anchorX: Float,
    val anchorY: Float,
    val width: Float,
    val height: Float,
    val priority: Int = 0,
)

/** Collision-resolved pill placement tracking both true anchor and nudged pill center. */
data class ResolvedPinLayout(
    val id: String,
    val anchorX: Float,
    val anchorY: Float,
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val nudged: Boolean,
) {
    val left: Float
        get() = centerX - width * 0.5f

    val top: Float
        get() = centerY - height * 0.5f

    val right: Float
        get() = centerX + width * 0.5f

    val bottom: Float
        get() = centerY + height * 0.5f
}

/** Pure-JVM viewport coordinate projection (`ContentScale.Fit` + live zoom/pan) & 2D pin layout. */
object PhotoVisionLayout {
    /** Computes the unzoomed `ContentScale.Fit` image rectangle inside the container. */
    fun fittedImageRect(
        containerWidth: Float,
        containerHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
    ): ViewportRect {
        if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
            return ViewportRect(0f, 0f, 0f, 0f)
        }
        val fitScale =
            min(containerWidth / imageWidth.toFloat(), containerHeight / imageHeight.toFloat())
        val fittedW = imageWidth * fitScale
        val fittedH = imageHeight * fitScale
        val left = (containerWidth - fittedW) * 0.5f
        val top = (containerHeight - fittedH) * 0.5f
        return ViewportRect(left, top, left + fittedW, top + fittedH)
    }

    /** Maps a normalized `0..1000` photo point into live viewport pixels. */
    fun mapPoint(normX: Int, normY: Int, transform: PhotoViewportTransform): ViewportPoint =
        mapPointFloat(normX.toFloat(), normY.toFloat(), transform)

    /** Maps a normalized floating-point `0..1000` photo point into live viewport pixels. */
    fun mapPointFloat(
        normX: Float,
        normY: Float,
        transform: PhotoViewportTransform,
    ): ViewportPoint {
        val fitted =
            fittedImageRect(
                transform.containerWidth,
                transform.containerHeight,
                transform.imageWidth,
                transform.imageHeight,
            )
        if (fitted.width <= 0f || fitted.height <= 0f) return ViewportPoint(0f, 0f)
        val baseX = fitted.left + (normX / 1000f) * fitted.width
        val baseY = fitted.top + (normY / 1000f) * fitted.height
        val cx = transform.containerWidth * 0.5f
        val cy = transform.containerHeight * 0.5f
        val tx = transform.offsetX
        val ty = if (transform.scale > 1.05f) transform.offsetY else transform.dismissDragY
        return ViewportPoint(
            x = cx + (baseX - cx) * transform.scale + tx,
            y = cy + (baseY - cy) * transform.scale + ty,
        )
    }

    fun mapAnchor(anchor: PhotoVisionAnchor, transform: PhotoViewportTransform): ViewportPoint =
        mapPoint(anchor.x, anchor.y, transform)

    fun mapBox(box: PhotoVisionBox, transform: PhotoViewportTransform): ViewportRect {
        val tl = mapPoint(box.x1, box.y1, transform)
        val br = mapPoint(box.x2, box.y2, transform)
        return ViewportRect(tl.x, tl.y, br.x, br.y)
    }

    /**
     * Resolves 2D floating-pill collisions inside [safeBounds] while keeping pills near their true
     * image anchors and marking [ResolvedPinLayout.nudged] when displaced beyond [nudgeThreshold].
     *
     * When [excludeOffscreen] is true, pins whose true anchor falls outside [safeBounds] expanded
     * by [offscreenMargin] are skipped BEFORE collision relaxation so off-screen zoomed-out pins
     * never pile up on viewport edges or repel visible pills.
     */
    fun resolvePinLayout(
        items: List<PinLayoutInput>,
        safeBounds: ViewportRect,
        spacing: Float = 8f,
        maxIterations: Int = 28,
        nudgeThreshold: Float = 8f,
        excludeOffscreen: Boolean = false,
        offscreenMargin: Float = 0f,
    ): List<ResolvedPinLayout> {
        if (items.isEmpty()) return emptyList()
        val visibleItems =
            if (excludeOffscreen) {
                val minX = safeBounds.left - offscreenMargin
                val maxX = safeBounds.right + offscreenMargin
                val minY = safeBounds.top - offscreenMargin
                val maxY = safeBounds.bottom + offscreenMargin
                items.filter { it.anchorX in minX..maxX && it.anchorY in minY..maxY }
            } else {
                items
            }
        if (visibleItems.isEmpty()) return emptyList()
        val n = visibleItems.size
        val cx = FloatArray(n)
        val cy = FloatArray(n)

        fun clampX(x: Float, width: Float): Float {
            val half = width * 0.5f
            return if (safeBounds.width <= width) safeBounds.centerX
            else x.coerceIn(safeBounds.left + half, safeBounds.right - half)
        }

        fun clampY(y: Float, height: Float): Float {
            val half = height * 0.5f
            return if (safeBounds.height <= height) safeBounds.centerY
            else y.coerceIn(safeBounds.top + half, safeBounds.bottom - half)
        }

        for (i in 0 until n) {
            cx[i] = clampX(visibleItems[i].anchorX, visibleItems[i].width)
            cy[i] = clampY(visibleItems[i].anchorY, visibleItems[i].height)
        }

        for (iter in 0 until maxIterations) {
            var anyOverlap = false
            for (i in 0 until n) {
                for (j in (i + 1) until n) {
                    val reqX = (visibleItems[i].width + visibleItems[j].width) * 0.5f + spacing
                    val reqY = (visibleItems[i].height + visibleItems[j].height) * 0.5f + spacing
                    val dx = cx[j] - cx[i]
                    val dy = cy[j] - cy[i]
                    val overlapX = reqX - abs(dx)
                    val overlapY = reqY - abs(dy)
                    if (overlapX > 0.01f && overlapY > 0.01f) {
                        anyOverlap = true
                        val weightI =
                            when {
                                visibleItems[i].priority > visibleItems[j].priority -> 0.35f
                                visibleItems[i].priority < visibleItems[j].priority -> 0.65f
                                else -> 0.5f
                            }
                        val weightJ = 1f - weightI
                        if (overlapY <= overlapX * 1.15f) {
                            val dir =
                                when {
                                    dy > 0.01f -> 1f
                                    dy < -0.01f -> -1f
                                    visibleItems[i].anchorY <= visibleItems[j].anchorY -> 1f
                                    else -> -1f
                                }
                            val push = overlapY + 0.5f
                            cy[i] = clampY(cy[i] - dir * push * weightI, visibleItems[i].height)
                            cy[j] = clampY(cy[j] + dir * push * weightJ, visibleItems[j].height)
                        } else {
                            val dir =
                                when {
                                    dx > 0.01f -> 1f
                                    dx < -0.01f -> -1f
                                    visibleItems[i].anchorX <= visibleItems[j].anchorX -> 1f
                                    else -> -1f
                                }
                            val push = overlapX + 0.5f
                            cx[i] = clampX(cx[i] - dir * push * weightI, visibleItems[i].width)
                            cx[j] = clampX(cx[j] + dir * push * weightJ, visibleItems[j].width)
                        }
                    }
                }
            }
            if (!anyOverlap) break
        }

        // Greedy local fallback if two pills remained pinned against a corner/edge.
        for (j in 1 until n) {
            val overlapsEarlier =
                (0 until j).any { i ->
                    pinsOverlap(
                        cx[i],
                        cy[i],
                        visibleItems[i],
                        cx[j],
                        cy[j],
                        visibleItems[j],
                        spacing,
                    )
                }
            if (!overlapsEarlier) continue
            val stepY = visibleItems[j].height + spacing
            val stepX = visibleItems[j].width * 0.5f + spacing
            var bestX = cx[j]
            var bestY = cy[j]
            var bestDist = Float.POSITIVE_INFINITY
            for (dyMul in listOf(0, -1, 1, -2, 2, -3, 3)) {
                for (dxMul in listOf(0, -1, 1, -2, 2)) {
                    if (dyMul == 0 && dxMul == 0) continue
                    val candX =
                        clampX(visibleItems[j].anchorX + dxMul * stepX, visibleItems[j].width)
                    val candY =
                        clampY(visibleItems[j].anchorY + dyMul * stepY, visibleItems[j].height)
                    val free =
                        (0 until j).none { i ->
                            pinsOverlap(
                                cx[i],
                                cy[i],
                                visibleItems[i],
                                candX,
                                candY,
                                visibleItems[j],
                                spacing,
                            )
                        }
                    if (free) {
                        val dist =
                            hypot(candX - visibleItems[j].anchorX, candY - visibleItems[j].anchorY)
                        if (dist < bestDist) {
                            bestDist = dist
                            bestX = candX
                            bestY = candY
                        }
                    }
                }
            }
            if (bestDist.isFinite()) {
                cx[j] = bestX
                cy[j] = bestY
            }
        }

        return List(n) { i ->
            val item = visibleItems[i]
            val dist = hypot(cx[i] - item.anchorX, cy[i] - item.anchorY)
            ResolvedPinLayout(
                id = item.id,
                anchorX = item.anchorX,
                anchorY = item.anchorY,
                centerX = cx[i],
                centerY = cy[i],
                width = item.width,
                height = item.height,
                nudged = dist > nudgeThreshold,
            )
        }
    }

    private fun pinsOverlap(
        ax: Float,
        ay: Float,
        a: PinLayoutInput,
        bx: Float,
        by: Float,
        b: PinLayoutInput,
        spacing: Float,
    ): Boolean {
        val reqX = (a.width + b.width) * 0.5f + spacing - 0.01f
        val reqY = (a.height + b.height) * 0.5f + spacing - 0.01f
        return abs(ax - bx) < reqX && abs(ay - by) < reqY
    }
}
