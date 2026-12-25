package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Pure Compose `DrawScope` terrain & multi-plane parallax background painters for all 8
 * `HorizonWorldBiome` classes — giving every biome unmistakably distinct density, elevation,
 * terrain surface, flora, and horizon silhouette (never "the same endless flat street"!).
 */
object HorizonBiomeArtwork {
    fun DrawScope.drawBiomeBackdrop(biome: HorizonWorldBiome, groundY: Float, isNight: Boolean) {
        when (biome) {
            HorizonWorldBiome.ALPINE_MOUNTAIN -> drawAlpineBackdrop(groundY, isNight)
            HorizonWorldBiome.COASTAL_HARBOR -> drawCoastalBackdrop(groundY, isNight)
            HorizonWorldBiome.DESERT_OASIS -> drawDesertBackdrop(groundY, isNight)
            HorizonWorldBiome.RURAL_COUNTRYSIDE -> drawFarmlandBackdrop(groundY, isNight)
            HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD -> drawSuburbanBackdrop(groundY, isNight)
            HorizonWorldBiome.HISTORIC_OLD_TOWN -> drawOldTownBackdrop(groundY, isNight)
            HorizonWorldBiome.DENSE_METROPOLIS -> drawMetropolisBackdrop(groundY, isNight)
            HorizonWorldBiome.TROPICAL_RAINFOREST_VILLAGE ->
                drawRainforestBackdrop(groundY, isNight)
        }
    }

    fun DrawScope.drawBiomeGroundPlane(
        biome: HorizonWorldBiome,
        groundY: Float,
        curbY: Float,
        isNight: Boolean,
    ) {
        val h = (curbY - groundY).coerceAtLeast(10f)
        when (biome) {
            HorizonWorldBiome.ALPINE_MOUNTAIN -> {
                drawRect(
                    if (isNight) Color(0xFF2E3842L) else Color(0xFF9E9282L),
                    Offset(0f, groundY),
                    Size(size.width, h),
                )
                drawRect(
                    if (isNight) Color(0xFF285872L) else Color(0xFF5FA2B8L),
                    Offset(size.width * 0.44f, groundY + 2f),
                    Size(size.width * 0.14f, h),
                )
            }
            HorizonWorldBiome.COASTAL_HARBOR -> {
                drawRect(
                    if (isNight) Color(0xFF1F384CL) else Color(0xFF3E7E96L),
                    Offset(0f, groundY + h * 0.56f),
                    Size(size.width, size.height - groundY),
                )
                drawRect(
                    if (isNight) Color(0xFF3E302CL) else Color(0xFFAD845CL),
                    Offset(0f, groundY),
                    Size(size.width, h * 0.58f),
                )
            }
            HorizonWorldBiome.DESERT_OASIS -> {
                drawRect(
                    if (isNight) Color(0xFF4C3434L) else Color(0xFFD6A478L),
                    Offset(0f, groundY),
                    Size(size.width, h),
                )
                drawOval(
                    if (isNight) Color(0xFF285A64L) else Color(0xFF4CA4A6L),
                    Offset(size.width * 0.34f, groundY + h * 0.25f),
                    Size(size.width * 0.32f, h * 0.64f),
                )
            }
            HorizonWorldBiome.RURAL_COUNTRYSIDE ->
                drawRect(
                    if (isNight) Color(0xFF3A3432L) else Color(0xFFCBB288L),
                    Offset(0f, groundY),
                    Size(size.width, h),
                )
            HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD ->
                drawRect(
                    if (isNight) Color(0xFF3B3646L) else Color(0xFFD8D0C2L),
                    Offset(0f, groundY),
                    Size(size.width, h),
                )
            HorizonWorldBiome.HISTORIC_OLD_TOWN ->
                drawRect(
                    if (isNight) Color(0xFF352F42L) else Color(0xFFC2B2A2L),
                    Offset(0f, groundY),
                    Size(size.width, h),
                )
            HorizonWorldBiome.DENSE_METROPOLIS -> {
                drawRect(
                    if (isNight) Color(0xFF222030L) else Color(0xFF7D8392L),
                    Offset(0f, groundY),
                    Size(size.width, h),
                )
                drawRect(
                    Color(0xFFD6DEEA.toInt()).copy(alpha = if (isNight) 0.35f else 0.50f),
                    Offset(0f, groundY + h * 0.60f),
                    Size(size.width, 2f),
                )
            }
            HorizonWorldBiome.TROPICAL_RAINFOREST_VILLAGE -> {
                drawRect(
                    if (isNight) Color(0xFF1A3028L) else Color(0xFF3E684AL),
                    Offset(0f, groundY),
                    Size(size.width, h),
                )
                drawRect(
                    if (isNight) Color(0xFF423228L) else Color(0xFF8C6644L),
                    Offset(0f, groundY),
                    Size(size.width, h * 0.48f),
                )
            }
        }
    }

    private fun DrawScope.drawAlpineBackdrop(groundY: Float, isNight: Boolean) {
        val far =
            Path().apply {
                moveTo(0f, groundY)
                lineTo(size.width * 0.16f, groundY - 125f)
                lineTo(size.width * 0.34f, groundY - 40f)
                lineTo(size.width * 0.52f, groundY - 150f)
                lineTo(size.width * 0.72f, groundY - 46f)
                lineTo(size.width * 0.88f, groundY - 134f)
                lineTo(size.width, groundY - 60f)
                lineTo(size.width, groundY)
                close()
            }
        drawPath(far, if (isNight) Color(0xFF2F3452L) else Color(0xFF7B94B2L))
        val snow = if (isNight) Color(0xFFB8C4DAL) else Color(0xFFF6F8FAL)
        for ((px, py) in listOf(0.16f to 125f, 0.52f to 150f, 0.88f to 134f)) {
            val cap =
                Path().apply {
                    moveTo(size.width * px, groundY - py)
                    lineTo(size.width * (px - 0.06f), groundY - py + 38f)
                    lineTo(size.width * px, groundY - py + 24f)
                    lineTo(size.width * (px + 0.06f), groundY - py + 38f)
                    close()
                }
            drawPath(cap, snow)
        }
    }

    private fun DrawScope.drawCoastalBackdrop(groundY: Float, isNight: Boolean) {
        val seaTop = groundY - 46f
        drawRect(
            Brush.verticalGradient(
                listOf(
                    if (isNight) Color(0xFF1D344EL) else Color(0xFF5694B2L),
                    if (isNight) Color(0xFF152438L) else Color(0xFF3E7896L),
                ),
                seaTop,
                groundY,
            ),
            Offset(0f, seaTop),
            Size(size.width, 48f),
        )
        val headland =
            Path().apply {
                moveTo(size.width * 0.72f, seaTop + 10f)
                quadraticTo(size.width * 0.86f, seaTop - 44f, size.width, seaTop - 22f)
                lineTo(size.width, groundY)
                lineTo(size.width * 0.72f, groundY)
                close()
            }
        drawPath(headland, if (isNight) Color(0xFF282638L) else Color(0xFF7B8E82L))
    }

    private fun DrawScope.drawDesertBackdrop(groundY: Float, isNight: Boolean) {
        val mesa =
            Path().apply {
                moveTo(size.width * 0.08f, groundY)
                lineTo(size.width * 0.14f, groundY - 68f)
                lineTo(size.width * 0.34f, groundY - 68f)
                lineTo(size.width * 0.40f, groundY)
                close()
            }
        drawPath(mesa, if (isNight) Color(0xFF4A2E3CL) else Color(0xFFC87D58L))
        val dune =
            Path().apply {
                moveTo(0f, groundY - 12f)
                cubicTo(
                    size.width * 0.30f,
                    groundY - 58f,
                    size.width * 0.62f,
                    groundY - 6f,
                    size.width,
                    groundY - 46f,
                )
                lineTo(size.width, groundY)
                lineTo(0f, groundY)
                close()
            }
        drawPath(dune, if (isNight) Color(0xFF583842L) else Color(0xFFE0A472L))
    }

    private fun DrawScope.drawFarmlandBackdrop(groundY: Float, isNight: Boolean) {
        val f1 =
            Path().apply {
                moveTo(0f, groundY - 26f)
                cubicTo(
                    size.width * 0.28f,
                    groundY - 82f,
                    size.width * 0.62f,
                    groundY - 12f,
                    size.width,
                    groundY - 44f,
                )
                lineTo(size.width, groundY)
                lineTo(0f, groundY)
                close()
            }
        drawPath(f1, if (isNight) Color(0xFF2A3A36L) else Color(0xFF94B072L))
        val f2 =
            Path().apply {
                moveTo(0f, groundY - 10f)
                cubicTo(
                    size.width * 0.35f,
                    groundY - 46f,
                    size.width * 0.70f,
                    groundY - 6f,
                    size.width,
                    groundY - 22f,
                )
                lineTo(size.width, groundY)
                lineTo(0f, groundY)
                close()
            }
        drawPath(f2, if (isNight) Color(0xFF3A342CL) else Color(0xFFD8BE74L))
    }

    private fun DrawScope.drawSuburbanBackdrop(groundY: Float, isNight: Boolean) {
        val hill =
            Path().apply {
                moveTo(0f, groundY - 18f)
                cubicTo(
                    size.width * 0.32f,
                    groundY - 56f,
                    size.width * 0.68f,
                    groundY - 8f,
                    size.width,
                    groundY - 36f,
                )
                lineTo(size.width, groundY)
                lineTo(0f, groundY)
                close()
            }
        drawPath(hill, if (isNight) Color(0xFF2B3242L) else Color(0xFF8AA882L))
    }

    private fun DrawScope.drawOldTownBackdrop(groundY: Float, isNight: Boolean) {
        val roofCol = if (isNight) Color(0xFF342638L) else Color(0xFFA86452L)
        var x = 0f
        var i = 0
        while (x < size.width) {
            val w = 44f + (i % 3) * 14f
            val h = 48f + (i % 4) * 18f
            val gable =
                Path().apply {
                    moveTo(x, groundY)
                    lineTo(x, groundY - h)
                    lineTo(x + w * 0.5f, groundY - h - 22f)
                    lineTo(x + w, groundY - h)
                    lineTo(x + w, groundY)
                    close()
                }
            drawPath(gable, roofCol.copy(alpha = 0.58f))
            x += w * 0.85f
            i++
        }
    }

    private fun DrawScope.drawMetropolisBackdrop(groundY: Float, isNight: Boolean) {
        val towerCol = if (isNight) Color(0xFF1F1B34L) else Color(0xFF6B7F98L)
        val count = 18
        val bw = size.width / count
        for (i in 0 until count) {
            val bh = 78f + ((i * 61) % 108)
            drawRoundRect(
                towerCol.copy(alpha = 0.72f),
                Offset(i * bw, groundY - bh),
                Size(bw + 2f, bh),
                CornerRadius(2f),
            )
        }
    }

    private fun DrawScope.drawRainforestBackdrop(groundY: Float, isNight: Boolean) {
        val peak =
            Path().apply {
                moveTo(0f, groundY)
                quadraticTo(size.width * 0.24f, groundY - 128f, size.width * 0.48f, groundY - 30f)
                quadraticTo(size.width * 0.72f, groundY - 142f, size.width, groundY - 24f)
                lineTo(size.width, groundY)
                close()
            }
        drawPath(peak, if (isNight) Color(0xFF1D3A34L) else Color(0xFF3F765CL))
        val canopy = if (isNight) Color(0xFF163028L) else Color(0xFF2E6244L)
        var x = 0f
        var i = 0
        while (x < size.width + 40f) {
            val r = 24f + (i % 3) * 10f
            drawOval(canopy, Offset(x - r, groundY - r * 1.15f), Size(r * 2f, r * 1.4f))
            x += 34f
            i++
        }
    }
}
