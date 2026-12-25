package co.fallsoft.vipi.mirror

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO

/**
 * Programmatic Java2D vector proof renderer executing the REAL Kotlin `:core` + `:app` `Mirror`
 * engine (`MirrorStarterAnimalPack.CATALOG`, `MirrorLayerGraph.compileScene`,
 * `MirrorAnimationRig.evaluateRig`, `MirrorVectorGraphics.parseHexArgb`) to generate `1440×960` @
 * 2x (`2880×1920`) Guava & Ink contact sheet and animation rig proof PNGs.
 */
object MirrorVisualProofRenderer {
    const val WIDTH_PX: Int = 2880
    const val HEIGHT_PX: Int = 1920

    data class GeneratedProofFiles(
        val speciesContactSheet: File,
        val animationRigStrip: File,
    )

    private data class SpeciesCardSpec(
        val speciesId: String,
        val subtitle: String,
        val parts: Map<String, String>,
        val tints: Map<String, String> = emptyMap(),
    )

    private data class AnimationFrameSpec(
        val label: String,
        val sublabel: String,
        val clips: List<MirrorActiveClipInstance>,
        val timeMs: Long,
        val reduceMotion: Boolean,
        val extraParts: Map<String, String> = emptyMap(),
    )

    fun resolveOutputDir(fallbackBuildDir: File): File {
        val custom =
            System.getenv("VIPI_MIRROR_VISUAL_PROOF_OUT_DIR")?.trim()?.takeIf { it.isNotEmpty() }
                ?: System.getProperty("vipi.mirror.visualProofOutDir")?.trim()?.takeIf {
                    it.isNotEmpty()
                }
        return if (custom != null) File(custom) else fallbackBuildDir
    }

    fun generateBothProofPngs(outputDir: File): GeneratedProofFiles {
        if (!outputDir.exists()) outputDir.mkdirs()
        val contactFile = File(outputDir, "mirror_live_species_contact_sheet.png")
        val stripFile = File(outputDir, "mirror_live_animation_rig_strip.png")
        renderSpeciesContactSheet(contactFile)
        renderAnimationRigStrip(stripFile)
        return GeneratedProofFiles(contactFile, stripFile)
    }

    fun renderSpeciesContactSheet(outFile: File) {
        val img = BufferedImage(WIDTH_PX, HEIGHT_PX, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        configureHighQualityHints(g)

        g.color = awtColor("#FAF7F2")
        g.fillRect(0, 0, WIDTH_PX, HEIGHT_PX)

        g.color = awtColor("#D95B5B", 0.12)
        g.fillRoundRect(96, 68, 250, 48, 24, 24)
        g.color = awtColor("#D95B5B")
        g.font = Font("SansSerif", Font.BOLD, 24)
        g.drawString("FLOOR -1 · MIRROR", 118, 100)

        g.color = awtColor("#1C1917")
        g.font = Font("SansSerif", Font.BOLD, 52)
        g.drawString("Mirror — Starter Humanoid Animals & Layered Wardrobe", 96, 172)

        g.color = awtColor("#57534E")
        g.font = Font("SansSerif", Font.PLAIN, 28)
        g.drawString(
            "Rendered directly from MirrorStarterAnimalPack + MirrorLayerGraph.compileScene() · 256×256 viewbox (r ≤ 104 safe circle)",
            96,
            218,
        )

        val catalog = MirrorStarterAnimalPack.CATALOG
        val cards =
            listOf(
                SpeciesCardSpec(
                    speciesId = "red_fox",
                    subtitle = "Beret · Wire Glasses · Sweater · Matcha",
                    parts =
                        mapOf(
                            "headwear" to "beret",
                            "glasses" to "glasses_round_wire",
                            "outfit_base" to "sweater",
                            "prop_hand" to "matcha_cup",
                        ),
                ),
                SpeciesCardSpec(
                    speciesId = "moon_bear",
                    subtitle = "Draped Hijab · Kimono Collar · Lantern",
                    parts =
                        mapOf(
                            "headwear" to "hijab",
                            "outfit_base" to "kimono_collar",
                            "prop_hand" to "lantern",
                            "aura_back" to "aura_morning_halo",
                        ),
                    tints = mapOf("accent_primary" to "#873852"),
                ),
                SpeciesCardSpec(
                    speciesId = "calico_cat",
                    subtitle = "Studio Headphones · Cozy Sweater",
                    parts = mapOf("prop_hand" to "headphones", "outfit_base" to "sweater"),
                ),
                SpeciesCardSpec(
                    speciesId = "barn_owl",
                    subtitle = "Folded Wings · Kimono Collar · Matcha",
                    parts =
                        mapOf(
                            "outfit_base" to "kimono_collar",
                            "glasses" to "glasses_round_wire",
                            "prop_hand" to "matcha_cup",
                            "aura_back" to "aura_morning_halo",
                        ),
                ),
                SpeciesCardSpec(
                    speciesId = "lop_rabbit",
                    subtitle = "Knit Beanie · Sweater · Crescent Moon",
                    parts =
                        mapOf(
                            "headwear" to "beanie",
                            "outfit_base" to "sweater",
                            "prop_hand" to "crescent_moon",
                        ),
                    tints = mapOf("accent_primary" to "#D95B5B"),
                ),
                SpeciesCardSpec(
                    speciesId = "shiba_inu",
                    subtitle = "Woven Sunhat · Hoodie · Paper Lantern",
                    parts =
                        mapOf(
                            "headwear" to "sunhat",
                            "outfit_base" to "hoodie",
                            "glasses" to "glasses_sun_shades",
                            "prop_hand" to "lantern",
                        ),
                ),
            )

        val cardW = 840
        val cardH = 740
        val gapX = 84
        val gapY = 64
        val startX = 96
        val startY = 272

        for ((index, card) in cards.withIndex()) {
            val col = index % 3
            val row = index / 3
            val cx = startX + col * (cardW + gapX)
            val cy = startY + row * (cardH + gapY)

            g.color = awtColor("#1C1917", 0.05)
            g.fillRoundRect(cx + 4, cy + 8, cardW, cardH, 44, 44)
            g.color = awtColor("#FFFDF9")
            g.fillRoundRect(cx, cy, cardW, cardH, 44, 44)
            g.color = awtColor("#E6DDD2")
            g.stroke = BasicStroke(3f)
            g.drawRoundRect(cx, cy, cardW, cardH, 44, 44)

            val identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    mode = MirrorIdentityMode.HYBRID,
                    speciesId = card.speciesId,
                    parts = card.parts,
                    tints = card.tints,
                    phaseSeed = "contact-${card.speciesId}",
                )
            val scene =
                MirrorLayerGraph.compileScene(
                    identity = identity,
                    catalog = catalog,
                    appearance = MirrorAppearance.LIGHT,
                )
            val avatarSize = 480.0
            drawCompiledScene(g, scene, cx + (cardW - avatarSize) / 2.0, cy + 36.0, avatarSize)

            val title = catalog.species[card.speciesId]?.displayName ?: card.speciesId
            g.color = awtColor("#1C1917")
            g.font = Font("SansSerif", Font.BOLD, 38)
            g.drawString(title, cx + 44, cy + 586)

            val idTag = "${card.speciesId} · ${scene.layers.size} Z-layers"
            g.font = Font("Monospaced", Font.BOLD, 22)
            val pillW = g.fontMetrics.stringWidth(idTag) + 36
            g.color = awtColor("#D95B5B", 0.14)
            g.fillRoundRect(cx + cardW - pillW - 44, cy + 550, pillW, 46, 23, 23)
            g.color = awtColor("#D95B5B")
            g.drawString(idTag, cx + cardW - pillW - 26, cy + 580)

            g.color = awtColor("#57534E")
            g.font = Font("SansSerif", Font.PLAIN, 25)
            g.drawString(card.subtitle, cx + 44, cy + 634)

            val maskText =
                if (scene.activeClipMaskIds.isEmpty()) "Clip masks: none"
                else "Clip masks: ${scene.activeClipMaskIds.joinToString(", ")}"
            g.color = awtColor("#873852")
            g.font = Font("Monospaced", Font.PLAIN, 21)
            g.drawString(maskText, cx + 44, cy + 684)
        }

        g.dispose()
        outFile.parentFile?.mkdirs()
        ImageIO.write(img, "PNG", outFile)
    }

    fun renderAnimationRigStrip(outFile: File) {
        val img = BufferedImage(WIDTH_PX, HEIGHT_PX, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        configureHighQualityHints(g)

        g.color = awtColor("#FAF7F2")
        g.fillRect(0, 0, WIDTH_PX, HEIGHT_PX)

        g.color = awtColor("#D95B5B", 0.12)
        g.fillRoundRect(88, 60, 320, 48, 24, 24)
        g.color = awtColor("#D95B5B")
        g.font = Font("SansSerif", Font.BOLD, 24)
        g.drawString("HIERARCHICAL RIG PROOF", 112, 92)

        g.color = awtColor("#1C1917")
        g.font = Font("SansSerif", Font.BOLD, 50)
        g.drawString("Mirror — Live Animation Rig & Reduce-Motion Hero Strip", 88, 162)

        g.color = awtColor("#57534E")
        g.font = Font("SansSerif", Font.PLAIN, 27)
        g.drawString(
            "Real MirrorAnimationRig.evaluateRig() forward kinematics, slot expression overrides, additive Walkie blend & Reduce Motion fallback",
            88,
            206,
        )

        val catalog = MirrorStarterAnimalPack.CATALOG
        val frames =
            listOf(
                AnimationFrameSpec(
                    label = "idle_alive",
                    sublabel = "t=1550ms · ear twitch",
                    clips = listOf(MirrorActiveClipInstance("idle_alive")),
                    timeMs = 1550L,
                    reduceMotion = false,
                    extraParts = mapOf("headwear" to "beret"),
                ),
                AnimationFrameSpec(
                    label = "wave_hello",
                    sublabel = "t=400ms · head + arm",
                    clips = listOf(MirrorActiveClipInstance("wave_hello")),
                    timeMs = 400L,
                    reduceMotion = false,
                    extraParts = mapOf("prop_hand" to "lantern"),
                ),
                AnimationFrameSpec(
                    label = "morning_coffee",
                    sublabel = "t=1200ms · sip + cup",
                    clips = listOf(MirrorActiveClipInstance("morning_coffee")),
                    timeMs = 1200L,
                    reduceMotion = false,
                    extraParts = mapOf("headwear" to "beret"),
                ),
                AnimationFrameSpec(
                    label = "listening_vinyl",
                    sublabel = "t=900ms · groove",
                    clips = listOf(MirrorActiveClipInstance("listening_vinyl")),
                    timeMs = 900L,
                    reduceMotion = false,
                ),
                AnimationFrameSpec(
                    label = "alone_time_sleepy",
                    sublabel = "t=2400ms · rest",
                    clips = listOf(MirrorActiveClipInstance("alone_time_sleepy")),
                    timeMs = 2400L,
                    reduceMotion = false,
                ),
                AnimationFrameSpec(
                    label = "walkie_talk",
                    sublabel = "t=300ms · L0+L2 blend",
                    clips =
                        listOf(
                            MirrorActiveClipInstance("idle_alive"),
                            MirrorActiveClipInstance("walkie_talk"),
                        ),
                    timeMs = 300L,
                    reduceMotion = false,
                    extraParts = mapOf("glasses" to "glasses_round_wire"),
                ),
                AnimationFrameSpec(
                    label = "reduceMotion",
                    sublabel = "hero=800ms · bounce off",
                    clips =
                        listOf(
                            MirrorActiveClipInstance("morning_coffee"),
                            MirrorActiveClipInstance("tickle_bounce"),
                        ),
                    timeMs = 160L,
                    reduceMotion = true,
                    extraParts = mapOf("headwear" to "beret"),
                ),
            )

        val rowSpecies = listOf("red_fox", "calico_cat")
        val rowTitles =
            listOf(
                "Row A · Red Fox (red_fox · phaseSeed=\"peer-maya\" · Guava Beret & Sweater)",
                "Row B · Calico Cat (calico_cat · phaseSeed=\"peer-sam\" · Kimono Collar & Patches)",
            )
        val cellW = 364
        val cellH = 680
        val gapX = 26
        val startX = 88

        for (r in 0..1) {
            val rowTop = 258 + r * 820
            g.color = awtColor("#1C1917")
            g.font = Font("SansSerif", Font.BOLD, 32)
            g.drawString(rowTitles[r], startX, rowTop + 34)

            for ((c, fs) in frames.withIndex()) {
                val cx = startX + c * (cellW + gapX)
                val cy = rowTop + 58

                g.color = awtColor("#1C1917", 0.04)
                g.fillRoundRect(cx + 3, cy + 6, cellW, cellH, 34, 34)
                g.color = awtColor("#FFFDF9")
                g.fillRoundRect(cx, cy, cellW, cellH, 34, 34)
                g.color = if (fs.reduceMotion) awtColor("#D95B5B", 0.85) else awtColor("#E6DDD2")
                g.stroke = BasicStroke(if (fs.reduceMotion) 3.5f else 2.5f)
                g.drawRoundRect(cx, cy, cellW, cellH, 34, 34)

                val baseParts = LinkedHashMap<String, String>()
                if (r == 1) baseParts["outfit_base"] = "kimono_collar"
                baseParts.putAll(fs.extraParts)
                val tints = if (r == 1) mapOf("accent_primary" to "#D95B5B") else emptyMap()
                val seed = if (c == 0) null else if (r == 0) "peer-maya" else "peer-sam"

                val identity =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        mode = MirrorIdentityMode.AVATAR,
                        speciesId = rowSpecies[r],
                        parts = baseParts,
                        tints = tints,
                        phaseSeed = seed,
                    )
                val scene =
                    MirrorLayerGraph.compileScene(
                        identity = identity,
                        catalog = catalog,
                        appearance = MirrorAppearance.LIGHT,
                        activeClips = fs.clips,
                        timeMs = fs.timeMs,
                        reduceMotion = fs.reduceMotion,
                    )

                val avSize = 312.0
                drawCompiledScene(g, scene, cx + (cellW - avSize) / 2.0, cy + 28.0, avSize)

                g.color = if (fs.reduceMotion) awtColor("#D95B5B") else awtColor("#1C1917")
                g.font = Font("Monospaced", Font.BOLD, 24)
                g.drawString(fs.label, cx + 24, cy + 392)

                g.color = awtColor("#57534E")
                g.font = Font("SansSerif", Font.PLAIN, 22)
                g.drawString(fs.sublabel, cx + 24, cy + 430)

                val head = scene.rig.bones["head"]
                val torso = scene.rig.bones["torso"]
                val earL = scene.rig.bones["ear_left"]
                g.color = awtColor("#873852")
                g.font = Font("Monospaced", Font.PLAIN, 19)
                g.drawString(
                    String.format(
                        Locale.US,
                        "head rot:%+.1f° ty:%+.1f",
                        head?.localRotationDeg ?: 0.0,
                        head?.localTy ?: 0.0,
                    ),
                    cx + 24,
                    cy + 482,
                )
                g.drawString(
                    String.format(
                        Locale.US,
                        "torso ty:%+.1f ear:%+.1f°",
                        torso?.localTy ?: 0.0,
                        earL?.localRotationDeg ?: 0.0,
                    ),
                    cx + 24,
                    cy + 514,
                )

                val ov = scene.rig.slotPartOverrides
                val eyeOv = (ov["eyes"] ?: "default").removePrefix("eyes_")
                val mouthOv = (ov["mouth"] ?: "default").removePrefix("mouth_")
                val propOv = ov["prop_hand"] ?: "equipped"
                g.color = awtColor("#44403C")
                g.font = Font("Monospaced", Font.PLAIN, 17)
                g.drawString("eye: $eyeOv", cx + 24, cy + 566)
                g.drawString("mth: $mouthOv", cx + 24, cy + 596)
                g.drawString("prp: $propOv", cx + 24, cy + 626)
            }
        }

        g.dispose()
        outFile.parentFile?.mkdirs()
        ImageIO.write(img, "PNG", outFile)
    }

    fun drawCompiledScene(
        parent: Graphics2D,
        scene: MirrorCompiledScene,
        x: Double,
        y: Double,
        size: Double,
    ) {
        val g = parent.create() as Graphics2D
        g.translate(x, y)
        val scale = size / MirrorPolicy.VIEWBOX_SIZE
        g.scale(scale, scale)

        val r = MirrorPolicy.OUTER_MASK_RADIUS
        g.clip(
            Ellipse2D.Double(
                MirrorPolicy.OPTICAL_CENTER_X - r,
                MirrorPolicy.OPTICAL_CENTER_Y - r,
                r * 2.0,
                r * 2.0,
            )
        )

        for (layer in scene.layers) {
            val lg = g.create() as Graphics2D
            val wt = layer.worldTransform
            lg.transform(AffineTransform(wt.a, wt.b, wt.c, wt.d, wt.tx, wt.ty))
            for (mask in layer.appliedClipMasks) {
                lg.clip(toPath2D(mask.commands, MirrorFillRule.NONZERO))
            }
            for (prim in layer.primitives) {
                if (prim.opacity <= 0.0) continue
                val path = toPath2D(prim.commands, prim.fillRule)
                val fillHex = prim.fillHex
                if (fillHex != null) {
                    lg.color = awtColor(fillHex, prim.opacity)
                    lg.fill(path)
                }
                val strokeHex = prim.strokeHex
                if (strokeHex != null && prim.strokeWidth > 0.0) {
                    lg.color = awtColor(strokeHex, prim.opacity)
                    lg.stroke =
                        BasicStroke(
                            prim.strokeWidth.toFloat(),
                            mapAwtCap(prim.lineCap),
                            BasicStroke.JOIN_ROUND,
                        )
                    lg.draw(path)
                }
            }
            lg.dispose()
        }
        g.dispose()
    }

    private fun toPath2D(commands: List<MirrorPathCommand>, rule: MirrorFillRule): Path2D.Double {
        val winding =
            if (rule == MirrorFillRule.EVENODD) Path2D.WIND_EVEN_ODD else Path2D.WIND_NON_ZERO
        val path = Path2D.Double(winding)
        for (cmd in commands) {
            when (cmd) {
                is MirrorPathCommand.MoveTo -> path.moveTo(cmd.x, cmd.y)
                is MirrorPathCommand.LineTo -> path.lineTo(cmd.x, cmd.y)
                is MirrorPathCommand.QuadTo -> path.quadTo(cmd.x1, cmd.y1, cmd.x, cmd.y)
                is MirrorPathCommand.CubicTo ->
                    path.curveTo(cmd.x1, cmd.y1, cmd.x2, cmd.y2, cmd.x, cmd.y)
                MirrorPathCommand.Close -> path.closePath()
            }
        }
        return path
    }

    private fun mapAwtCap(cap: MirrorLineCap): Int =
        when (cap) {
            MirrorLineCap.ROUND -> BasicStroke.CAP_ROUND
            MirrorLineCap.BUTT -> BasicStroke.CAP_BUTT
            MirrorLineCap.SQUARE -> BasicStroke.CAP_SQUARE
        }

    private fun awtColor(hex: String, opacity: Double = 1.0): Color {
        val argb =
            MirrorVectorGraphics.parseHexArgb(hex, opacity)
                ?: error("Invalid Guava & Ink hex token: $hex")
        return Color(argb.toInt(), true)
    }

    private fun configureHighQualityHints(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_ON,
        )
        g.setRenderingHint(
            RenderingHints.KEY_FRACTIONALMETRICS,
            RenderingHints.VALUE_FRACTIONALMETRICS_ON,
        )
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    }
}
