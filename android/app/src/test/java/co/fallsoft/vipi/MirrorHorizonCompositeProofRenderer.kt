package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonStructureId
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Renders the unified-universe in-world composite proof combining REAL `HorizonV3ScenePainter` +
 * `HorizonV3StructuresPainter` streetscapes (`DAWN`, `GOLDEN_HOUR`, `TWILIGHT` Starry Night) with
 * REAL `Mirror v3.2` full-body characters exported from `core-pack-v3.json`, plus a 3x zoomed
 * street-level close-up strip.
 */
class MirrorHorizonCompositeProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
    private val spriteDir = File("/tmp/vipi_v32_sprites")

    private data class StreetCast(
        val spriteName: String,
        val fracX: Double,
        val yOffsetPx: Double,
        val scaleMul: Double,
        val nearGlow: Boolean = false,
    )

    @Test
    fun renderMirrorHorizonCompositeProof() {
        if (!outputDir.exists() || !spriteDir.exists()) return
        val out = File(outputDir, "mirror_horizon_v32_composite_proof.png")
        val sprites = loadSprites()
        if (sprites.isEmpty()) return

        val W = 2700
        val H = 2240
        val img = BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_INTERPOLATION,
            RenderingHints.VALUE_INTERPOLATION_BICUBIC,
        )
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB,
        )
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)

        g.color = Color(0xFFF6F1E8.toInt())
        g.fillRect(0, 0, W, H)
        HorizonV3ScenePainter.drawPaperGrain(
            g,
            0.0,
            0.0,
            W.toDouble(),
            H.toDouble(),
            Color(0xFF3E2735.toInt()),
            0.020f,
        )

        g.color = Color(0xFF3E2735.toInt())
        g.font = Font("Noto Serif Display", Font.BOLD, 44)
        g.drawString("Mirror v3.2 × Living Horizon — Unified World Composite", 68, 86)
        g.color = Color(0xFF6A565A.toInt())
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "Actual Mirror v3.2 full-body characters walking on live Horizon streetscapes across Dawn, Golden Hour, and Starry Night",
            68,
            120,
        )

        val phases =
            listOf(
                Triple(
                    HorizonSkyPhase.DAWN,
                    "Dawn · 06:20",
                    "Morning lavender-peach wash, cool return shadows",
                ),
                Triple(
                    HorizonSkyPhase.GOLDEN_HOUR,
                    "Golden Hour · 17:40",
                    "Amber directional sun & warm cobblestone bounce",
                ),
                Triple(
                    HorizonSkyPhase.TWILIGHT,
                    "Starry Night · 22:15",
                    "Deep indigo ambience with warm lamp & café rim-light",
                ),
            )
        val cast =
            listOf(
                StreetCast("red_fox_walk_3qr", 0.16, 18.0, 1.0, nearGlow = true),
                StreetCast("capybara_stroll_3ql", 0.34, 24.0, 1.02, nearGlow = false),
                StreetCast("red_panda_wave_front", 0.52, 22.0, 1.0, nearGlow = false),
                StreetCast("barn_owl_read_front", 0.69, 17.0, 1.0, nearGlow = true),
                StreetCast("tuxedo_cat_prof", 0.85, 22.0, 0.98, nearGlow = true),
            )

        val panelW = 2564.0
        val panelH = 445.0
        var curY = 152.0
        for ((phase, title, sub) in phases) {
            g.color = Color(0xFF3E2735.toInt())
            g.font = Font("Noto Serif Display", Font.BOLD, 22)
            g.drawString(title, 68, (curY + 24).toInt())
            g.color = Color(0xFF705C60.toInt())
            g.font = Font("Lato", Font.PLAIN, 15)
            g.drawString(sub, 340, (curY + 23).toInt())
            renderStreetPanel(
                g,
                68.0,
                curY + 34.0,
                panelW,
                panelH,
                phase,
                cast,
                sprites,
                zoom = 1.0,
            )
            curY += panelH + 62.0
        }

        // Bottom 3x zoomed street-level close-up strip (2×2 panels side-by-side in Golden Hour &
        // Starry Night!)
        g.color = Color(0xFF3E2735.toInt())
        g.font = Font("Noto Serif Display", Font.BOLD, 22)
        g.drawString("Street-Level 3× Close-Up Check", 68, (curY + 24).toInt())
        g.color = Color(0xFF705C60.toInt())
        g.font = Font("Lato", Font.PLAIN, 15)
        g.drawString(
            "Parisian Café · Cat-Slide Cottage · Park Gazebo · Market & Noren",
            490,
            (curY + 23).toInt(),
        )

        val closeY = curY + 36.0
        val closeW = 620.0
        val closeH = 468.0
        val closeSpecs =
            listOf(
                Triple(
                    HorizonStructureId.CAFE_BAKERY,
                    HorizonSkyPhase.GOLDEN_HOUR,
                    "red_fox_walk_3qr",
                ),
                Triple(HorizonStructureId.HOME, HorizonSkyPhase.DAWN, "capybara_stroll_3ql"),
                Triple(
                    HorizonStructureId.PARK,
                    HorizonSkyPhase.GOLDEN_HOUR,
                    "red_panda_wave_front",
                ),
                Triple(
                    HorizonStructureId.MARKET_BAZAAR,
                    HorizonSkyPhase.TWILIGHT,
                    "barn_owl_read_front",
                ),
            )
        closeSpecs.forEachIndexed { idx, (structId, phase, spKey) ->
            val cx = 68.0 + idx * (closeW + 28.0)
            renderCloseupPanel(g, cx, closeY, closeW, closeH, structId, phase, sprites[spKey]!!)
        }

        g.dispose()
        ImageIO.write(img, "PNG", out)
        assertTrue(out.isFile && out.length() > 100_000L)
    }

    private fun renderStreetPanel(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        phase: HorizonSkyPhase,
        cast: List<StreetCast>,
        sprites: Map<String, BufferedImage>,
        zoom: Double,
    ) {
        val pal = HorizonV3ScenePainter.paletteFor(phase)
        val prevClip = g.clip
        val shape = RoundRectangle2D.Double(x, y, w, h, 22.0, 22.0)
        g.color = HorizonV3ScenePainter.alpha(Color(0xFF28191B.toInt()), 0.14f)
        g.fill(RoundRectangle2D.Double(x + 2, y + 6, w, h, 22.0, 22.0))
        g.clip(shape)

        val groundY = y + h * 0.72
        HorizonV3ScenePainter.drawSkyPlane(g, x, y, w, h, pal, 1.0f)
        HorizonV3ScenePainter.drawDistantSkylinePlane(g, x, y, w, h, groundY, pal, 1.0f)
        HorizonV3ScenePainter.drawMidgroundStreetInfill(g, x, w, groundY, pal, 1.0f)

        val streetLine =
            listOf(
                Triple(HorizonStructureId.CAFE_BAKERY, 0.12, 1.00),
                Triple(HorizonStructureId.HOME, 0.31, 0.96),
                Triple(HorizonStructureId.PARK, 0.50, 0.98),
                Triple(HorizonStructureId.LIBRARY, 0.69, 1.04),
                Triple(HorizonStructureId.MARKET_BAZAAR, 0.88, 0.98),
            )
        val bW = 290.0 * zoom
        val bH = 240.0 * zoom
        val glowFracs = streetLine.map { it.second }
        for ((id, frac, mul) in streetLine) {
            HorizonV3StructuresPainter.drawStructure(
                g,
                id,
                x + w * frac,
                groundY,
                bW * mul,
                bH * mul,
                pal,
            )
        }
        val lampFracs = listOf(0.05, 0.22, 0.41, 0.60, 0.78, 0.95)
        HorizonV3ScenePainter.drawStreetLampsAndFestoonLights(
            g,
            x,
            w,
            groundY,
            pal,
            1.0f,
            lampFracs,
        )
        HorizonV3ScenePainter.drawCobblestonePromenade(
            g,
            x,
            y,
            w,
            h,
            groundY,
            pal,
            1.0f,
            lampFracs,
            glowFracs,
        )

        val baseCharH = 158.0 * zoom
        for (member in cast) {
            val sp = sprites[member.spriteName] ?: continue
            drawCompositedCharacter(
                g,
                sp,
                x + w * member.fracX,
                groundY + 46.0 + member.yOffsetPx,
                baseCharH * member.scaleMul,
                phase,
                member.nearGlow,
            )
        }

        HorizonV3ScenePainter.drawPaperGrain(g, x, y, w, h, pal.ink, 0.022f)
        g.clip = prevClip
        g.color = HorizonV3ScenePainter.alpha(Color(0xFF3E2735.toInt()), 0.14f)
        g.stroke = BasicStroke(1.5f)
        g.draw(shape)
    }

    private fun renderCloseupPanel(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        structId: HorizonStructureId,
        phase: HorizonSkyPhase,
        sprite: BufferedImage,
    ) {
        val pal = HorizonV3ScenePainter.paletteFor(phase)
        val prevClip = g.clip
        val shape = RoundRectangle2D.Double(x, y, w, h, 20.0, 20.0)
        g.clip(shape)

        val groundY = y + h * 0.73
        HorizonV3ScenePainter.drawSkyPlane(g, x, y, w, h, pal, 1.0f)
        HorizonV3ScenePainter.drawDistantSkylinePlane(g, x, y, w, h, groundY, pal, 1.0f)
        HorizonV3StructuresPainter.drawStructure(
            g,
            structId,
            x + w * 0.56,
            groundY,
            390.0,
            320.0,
            pal,
        )
        HorizonV3ScenePainter.drawCobblestonePromenade(
            g,
            x,
            y,
            w,
            h,
            groundY,
            pal,
            1.0f,
            listOf(0.14, 0.88),
            listOf(0.56),
        )
        drawCompositedCharacter(
            g,
            sprite,
            x + w * 0.34,
            groundY + 78.0,
            246.0,
            phase,
            nearGlow = phase == HorizonSkyPhase.TWILIGHT || phase == HorizonSkyPhase.GOLDEN_HOUR,
        )
        HorizonV3ScenePainter.drawPaperGrain(g, x, y, w, h, pal.ink, 0.022f)
        g.clip = prevClip
        g.color = HorizonV3ScenePainter.alpha(Color(0xFF3E2735.toInt()), 0.16f)
        g.stroke = BasicStroke(1.5f)
        g.draw(shape)
    }

    private fun drawCompositedCharacter(
        g: Graphics2D,
        sprite: BufferedImage,
        footX: Double,
        footY: Double,
        targetH: Double,
        phase: HorizonSkyPhase,
        nearGlow: Boolean,
    ) {
        val ratio = sprite.width.toDouble() / sprite.height.toDouble()
        val dw = targetH * ratio
        val dh = targetH
        val dx = footX - dw * 0.5
        val dy = footY - dh * (318.0 / 340.0)

        // Grounded directional elliptical contact shadow on the cobblestones!
        val shColor =
            if (phase == HorizonSkyPhase.TWILIGHT) Color(0xFF141126.toInt())
            else Color(0xFF3D2732.toInt())
        g.paint =
            RadialGradientPaint(
                footX.toFloat(),
                footY.toFloat(),
                (dw * 0.34).toFloat(),
                floatArrayOf(0f, 0.65f, 1f),
                arrayOf(
                    HorizonV3ScenePainter.alpha(shColor, 0.34f),
                    HorizonV3ScenePainter.alpha(shColor, 0.14f),
                    HorizonV3ScenePainter.alpha(shColor, 0f),
                ),
            )
        g.fill(Ellipse2D.Double(footX - dw * 0.34, footY - dh * 0.032, dw * 0.68, dh * 0.068))

        // Ambient time-of-day harmonized sprite copy (preserving exact alpha silhouette!)
        val tinted = BufferedImage(sprite.width, sprite.height, BufferedImage.TYPE_INT_ARGB)
        val tg = tinted.createGraphics()
        tg.drawImage(sprite, 0, 0, null)
        tg.composite = AlphaComposite.SrcAtop
        when (phase) {
            HorizonSkyPhase.DAWN -> {
                tg.color = Color(242, 206, 204, 34)
                tg.fillRect(0, 0, sprite.width, sprite.height)
            }
            HorizonSkyPhase.GOLDEN_HOUR -> {
                tg.color = Color(248, 198, 128, 38)
                tg.fillRect(0, 0, sprite.width, sprite.height)
            }
            HorizonSkyPhase.TWILIGHT -> {
                tg.color = Color(34, 38, 78, 92)
                tg.fillRect(0, 0, sprite.width, sprite.height)
            }
            else -> Unit
        }
        tg.dispose()

        // Warm café / streetlamp halo behind character during Golden Hour & Starry Night!
        if (
            nearGlow && (phase == HorizonSkyPhase.TWILIGHT || phase == HorizonSkyPhase.GOLDEN_HOUR)
        ) {
            val r = (dw * 0.72).toFloat()
            val haloAlpha = if (phase == HorizonSkyPhase.TWILIGHT) 0.24f else 0.14f
            g.paint =
                RadialGradientPaint(
                    (footX + dw * 0.12).toFloat(),
                    (dy + dh * 0.48).toFloat(),
                    r,
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        HorizonV3ScenePainter.alpha(Color(0xFFFFCF75.toInt()), haloAlpha),
                        HorizonV3ScenePainter.alpha(Color(0xFFFFCF75.toInt()), 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(footX - r, dy + dh * 0.48 - r, r * 2.0, r * 2.0))
        }

        g.drawImage(tinted, dx.toInt(), dy.toInt(), dw.toInt(), dh.toInt(), null)
    }

    private fun loadSprites(): Map<String, BufferedImage> {
        val names =
            listOf(
                "red_fox_walk_3qr",
                "capybara_stroll_3ql",
                "red_panda_wave_front",
                "barn_owl_read_front",
                "tuxedo_cat_prof",
            )
        val out = LinkedHashMap<String, BufferedImage>()
        for (n in names) {
            val f = File(spriteDir, "$n.png")
            if (f.isFile) out[n] = ImageIO.read(f)
        }
        return out
    }
}
