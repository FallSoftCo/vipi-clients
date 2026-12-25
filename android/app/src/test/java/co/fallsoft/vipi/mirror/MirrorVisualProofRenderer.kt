package co.fallsoft.vipi.mirror

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.MultipleGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Programmatic Java2D vector proof renderer executing the REAL Kotlin `:core` + `:app` `Mirror v2`
 * engine (multi-stop linear/radial gradients, soft inter-layer contact shadows, cotton-paper grain,
 * warm rim light, borderless `+0.5` Horizon walk mode, and 12 living animation clips) to render
 * `2880×1920` editorial proof sheets.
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

    private data class ActivityPoseSpec(
        val clipId: String,
        val label: String,
        val subtitle: String,
        val speciesId: String,
        val parts: Map<String, String>,
        val tints: Map<String, String> = emptyMap(),
        val timeMs: Long,
        val facingLeft: Boolean = false,
        val borderless: Boolean = false,
    )

    private data class LayerSliceSpec(
        val title: String,
        val slots: Set<String>,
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
        val contactFile = File(outputDir, "mirror_v2_species_contact_sheet.png")
        val stripFile = File(outputDir, "mirror_v2_activities_and_layers_strip.png")
        renderSpeciesContactSheet(contactFile)
        renderActivitiesAndLayersStrip(stripFile)
        return GeneratedProofFiles(contactFile, stripFile)
    }

    fun renderSpeciesContactSheet(outFile: File) {
        val img = BufferedImage(WIDTH_PX, HEIGHT_PX, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        configureHighQualityHints(g)

        g.color = awtColor("#FAF6EF")
        g.fillRect(0, 0, WIDTH_PX, HEIGHT_PX)

        g.color = awtColor("#8A455A", 0.12)
        g.fillRoundRect(96, 58, 360, 44, 22, 22)
        g.color = awtColor("#8A455A")
        g.font = Font("SansSerif", Font.BOLD, 22)
        g.drawString("MIRROR v2 · STORYBOOK RISOGRAPH", 118, 88)

        g.color = awtColor("#2E1D24")
        g.font = Font("SansSerif", Font.BOLD, 50)
        g.drawString("Six Sculpted Species · Multi-Stop Shading & Soft Shadows", 96, 158)

        g.color = awtColor("#6B5860")
        g.font = Font("SansSerif", Font.PLAIN, 26)
        g.drawString(
            "Real MirrorStarterAnimalPack + MirrorLayerGraph.compileScene() · Cotton-paper grain, warm plum ink & circle-crop previews (260dp / 72dp / 32dp)",
            96,
            204,
        )

        val catalog = MirrorStarterAnimalPack.CATALOG
        val cards =
            listOf(
                SpeciesCardSpec(
                    speciesId = "red_fox",
                    subtitle = "Autumn Beret · Wire Glasses · Knit Sweater · Matcha",
                    parts =
                        mapOf(
                            "headwear" to "beret",
                            "glasses" to "glasses_round_wire",
                            "outfit_base" to "sweater",
                            "prop_hand" to "matcha_cup",
                            "aura_back" to "aura_morning_halo",
                        ),
                ),
                SpeciesCardSpec(
                    speciesId = "moon_bear",
                    subtitle = "Wool Coat & Scarf · Draped Hijab · Glowing Lantern",
                    parts =
                        mapOf(
                            "headwear" to "hijab",
                            "outfit_base" to "scarf_coat",
                            "prop_hand" to "lantern",
                            "aura_back" to "aura_morning_halo",
                        ),
                    tints = mapOf("accent_primary" to "#873852"),
                ),
                SpeciesCardSpec(
                    speciesId = "calico_cat",
                    subtitle = "Studio Headphones · Cozy Sweater · Vinyl Notes",
                    parts =
                        mapOf(
                            "prop_hand" to "headphones",
                            "outfit_base" to "sweater",
                            "fx_overlay" to "fx_music_notes",
                        ),
                ),
                SpeciesCardSpec(
                    speciesId = "barn_owl",
                    subtitle = "Heart Facial Disc · Kimono Collar · Wire Glasses · Book",
                    parts =
                        mapOf(
                            "outfit_base" to "kimono_collar",
                            "glasses" to "glasses_round_wire",
                            "prop_hand" to "open_book",
                            "aura_back" to "aura_morning_halo",
                        ),
                ),
                SpeciesCardSpec(
                    speciesId = "lop_rabbit",
                    subtitle = "Knit Pom Beanie · Sweater · Sleepy Crescent Moon",
                    parts =
                        mapOf(
                            "headwear" to "beanie",
                            "outfit_base" to "sweater",
                            "prop_hand" to "crescent_moon",
                        ),
                    tints = mapOf("accent_primary" to "#C96A6B"),
                ),
                SpeciesCardSpec(
                    speciesId = "shiba_inu",
                    subtitle = "Woven Sunhat · Guava Shades · Hoodie · Ramen",
                    parts =
                        mapOf(
                            "headwear" to "sunhat",
                            "outfit_base" to "hoodie",
                            "glasses" to "glasses_sun_shades",
                            "prop_hand" to "ramen_bowl",
                        ),
                ),
            )

        val cardW = 840
        val cardH = 760
        val gapX = 84
        val gapY = 56
        val startX = 96
        val startY = 248

        for ((index, card) in cards.withIndex()) {
            val col = index % 3
            val row = index / 3
            val cx = startX + col * (cardW + gapX)
            val cy = startY + row * (cardH + gapY)

            g.color = awtColor("#2E1D24", 0.05)
            g.fillRoundRect(cx + 4, cy + 8, cardW, cardH, 44, 44)
            g.color = awtColor("#FFFDF9")
            g.fillRoundRect(cx, cy, cardW, cardH, 44, 44)
            g.color = awtColor("#E8DDD1")
            g.stroke = BasicStroke(2.5f)
            g.drawRoundRect(cx, cy, cardW, cardH, 44, 44)

            val identity =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    mode = MirrorIdentityMode.HYBRID,
                    speciesId = card.speciesId,
                    parts = card.parts,
                    tints = card.tints,
                    phaseSeed = "v2-${card.speciesId}",
                )
            val scene =
                MirrorLayerGraph.compileScene(
                    identity = identity,
                    catalog = catalog,
                    appearance = MirrorAppearance.LIGHT,
                )

            drawCompiledScene(g, scene, cx + 100.0, cy + 28.0, 496.0)
            drawCompiledScene(g, scene, cx + 656.0, cy + 168.0, 144.0)
            drawCompiledScene(g, scene, cx + 696.0, cy + 356.0, 64.0)

            g.color = awtColor("#8D7A80")
            g.font = Font("Monospaced", Font.PLAIN, 18)
            g.drawString("72dp", cx + 706, cy + 336)
            g.drawString("32dp", cx + 706, cy + 446)

            val title = catalog.species[card.speciesId]?.displayName ?: card.speciesId
            g.color = awtColor("#2E1D24")
            g.font = Font("SansSerif", Font.BOLD, 38)
            g.drawString(title, cx + 44, cy + 592)

            val idTag = "${card.speciesId} · ${scene.layers.size} layers"
            g.font = Font("Monospaced", Font.BOLD, 20)
            val pillW = g.fontMetrics.stringWidth(idTag) + 32
            g.color = awtColor("#8A455A", 0.11)
            g.fillRoundRect(cx + cardW - pillW - 44, cy + 558, pillW, 42, 21, 21)
            g.color = awtColor("#8A455A")
            g.drawString(idTag, cx + cardW - pillW - 28, cy + 586)

            g.color = awtColor("#625058")
            g.font = Font("SansSerif", Font.PLAIN, 23)
            g.drawString(card.subtitle, cx + 44, cy + 640)

            val gzKb =
                String.format(
                    java.util.Locale.US,
                    "%.1f KB gz",
                    MirrorStarterAnimalPack.gzippedByteSize() / 1024.0,
                )
            val maxR = MirrorVectorGraphics.computeSceneEndpointMaxRadius(scene)
            g.color = awtColor("#8A455A")
            g.font = Font("Monospaced", Font.PLAIN, 19)
            g.drawString(
                String.format(java.util.Locale.US, "safe r=%.1f≤104 · pack %s", maxR, gzKb),
                cx + 44,
                cy + 692,
            )
        }

        g.dispose()
        outFile.parentFile?.mkdirs()
        ImageIO.write(img, "PNG", outFile)
    }

    fun renderActivitiesAndLayersStrip(outFile: File) {
        val img = BufferedImage(WIDTH_PX, HEIGHT_PX, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        configureHighQualityHints(g)

        g.color = awtColor("#FAF6EF")
        g.fillRect(0, 0, WIDTH_PX, HEIGHT_PX)

        g.color = awtColor("#8A455A", 0.12)
        g.fillRoundRect(88, 44, 420, 42, 21, 21)
        g.color = awtColor("#8A455A")
        g.font = Font("SansSerif", Font.BOLD, 21)
        g.drawString("MODULAR LAYERS & 12 LIVING CLIPS", 112, 72)

        g.color = awtColor("#2E1D24")
        g.font = Font("SansSerif", Font.BOLD, 46)
        g.drawString("Mirror v2 — Exploded Anatomy, Activities & Horizon Walk", 88, 134)

        val catalog = MirrorStarterAnimalPack.CATALOG

        // Row 1: Exploded modular layer breakdown (Red Fox hero)
        g.color = awtColor("#4A363E")
        g.font = Font("SansSerif", Font.BOLD, 26)
        g.drawString(
            "1 · Exploded Open Z-Band Layer Stack (Red Fox · Beret + Wire Glasses + Sweater + Matcha)",
            88,
            190,
        )

        val heroIdentity =
            MirrorIdentityDescriptor(
                revision = 1L,
                mode = MirrorIdentityMode.AVATAR,
                speciesId = "red_fox",
                parts =
                    mapOf(
                        "headwear" to "beret",
                        "glasses" to "glasses_round_wire",
                        "outfit_base" to "sweater",
                        "prop_hand" to "matcha_cup",
                        "aura_back" to "aura_morning_halo",
                        "fx_overlay" to "fx_sparkles_joy",
                    ),
            )
        val fullHeroScene =
            MirrorLayerGraph.compileScene(heroIdentity, catalog, MirrorAppearance.LIGHT)

        val slices =
            listOf(
                LayerSliceSpec("Backdrop + Aura", setOf("bg_shape", "aura_back")),
                LayerSliceSpec("Tail + Torso", setOf("tail", "torso")),
                LayerSliceSpec("Outfit (Knit)", setOf("outfit_base")),
                LayerSliceSpec("Head + Ears", setOf("head", "ears_front", "hair_front")),
                LayerSliceSpec(
                    "Markings + Face",
                    setOf("markings", "eyes", "eyebrows", "nose_muzzle", "mouth"),
                ),
                LayerSliceSpec("Glasses + Beret", setOf("glasses", "headwear")),
                LayerSliceSpec("Prop + FX", setOf("prop_hand", "fx_overlay")),
                LayerSliceSpec("Final Composite", fullHeroScene.layers.map { it.slot }.toSet()),
            )
        val sliceW = 316
        val sliceH = 328
        val sliceGap = 24
        for ((i, slice) in slices.withIndex()) {
            val sx = 88 + i * (sliceW + sliceGap)
            val sy = 212
            g.color = awtColor("#FFFDF9")
            g.fillRoundRect(sx, sy, sliceW, sliceH, 28, 28)
            g.color = if (i == slices.lastIndex) awtColor("#8A455A", 0.72) else awtColor("#E8DDD1")
            g.stroke = BasicStroke(if (i == slices.lastIndex) 3f else 2f)
            g.drawRoundRect(sx, sy, sliceW, sliceH, 28, 28)

            val filtered =
                fullHeroScene.copy(layers = fullHeroScene.layers.filter { it.slot in slice.slots })
            drawCompiledScene(
                g,
                filtered,
                sx + 38.0,
                sy + 14.0,
                240.0,
                borderless = i != slices.lastIndex,
            )

            g.color = awtColor("#2E1D24")
            g.font = Font("SansSerif", Font.BOLD, 20)
            g.drawString(slice.title, sx + 22, sy + 294)
        }

        // Rows 2–3: 10 Living Activity, Emotion & Horizon Walk poses!
        g.color = awtColor("#4A363E")
        g.font = Font("SansSerif", Font.BOLD, 26)
        g.drawString(
            "2 · Living Activity & Emotion Library (incl. Borderless +0.5 Horizon Street Walk!)",
            88,
            600,
        )

        val poses =
            listOf(
                ActivityPoseSpec(
                    "morning_coffee",
                    "Morning Coffee",
                    "happy_arc · matcha_cup",
                    "red_fox",
                    mapOf("headwear" to "beret", "glasses" to "glasses_round_wire"),
                    timeMs = 800L,
                ),
                ActivityPoseSpec(
                    "listening_vinyl",
                    "Listening Vinyl",
                    "head groove · headphones",
                    "calico_cat",
                    mapOf("fx_overlay" to "fx_music_notes"),
                    timeMs = 600L,
                ),
                ActivityPoseSpec(
                    "alone_time_sleepy",
                    "Alone Time",
                    "sleepy · crescent · Zzz",
                    "lop_rabbit",
                    mapOf("headwear" to "beanie", "fx_overlay" to "fx_sleepy_zzz"),
                    tints = mapOf("accent_primary" to "#C96A6B"),
                    timeMs = 1200L,
                ),
                ActivityPoseSpec(
                    "laughing_joy",
                    "Laughing Joy",
                    "open laugh · sparkles",
                    "shiba_inu",
                    mapOf("outfit_base" to "sweater"),
                    timeMs = 300L,
                ),
                ActivityPoseSpec(
                    "rainy_umbrella",
                    "Rainy Walk",
                    "umbrella · rain drops",
                    "moon_bear",
                    mapOf("outfit_base" to "scarf_coat"),
                    timeMs = 900L,
                ),
                ActivityPoseSpec(
                    "reading_book",
                    "Reading Book",
                    "open_book · calm focus",
                    "barn_owl",
                    mapOf("glasses" to "glasses_round_wire"),
                    timeMs = 1000L,
                ),
                ActivityPoseSpec(
                    "cooking_ramen",
                    "Hot Ramen",
                    "ramen_bowl · steam",
                    "red_fox",
                    mapOf("outfit_base" to "kimono_collar"),
                    timeMs = 700L,
                ),
                ActivityPoseSpec(
                    "celebrate_sparkle",
                    "Celebrate!",
                    "sparkle_joy · spring hop",
                    "calico_cat",
                    mapOf("headwear" to "beret"),
                    timeMs = 450L,
                ),
                ActivityPoseSpec(
                    "walking_stroll",
                    "Horizon Walk →",
                    "borderless · facing right",
                    "red_fox",
                    mapOf(
                        "bg_shape" to "none",
                        "headwear" to "beret",
                        "outfit_base" to "scarf_coat",
                    ),
                    timeMs = 275L,
                    facingLeft = false,
                    borderless = true,
                ),
                ActivityPoseSpec(
                    "walking_stroll",
                    "← Horizon Walk",
                    "borderless · facingLeft",
                    "shiba_inu",
                    mapOf("bg_shape" to "none", "headwear" to "beanie", "outfit_base" to "sweater"),
                    tints = mapOf("accent_primary" to "#5A725E"),
                    timeMs = 550L,
                    facingLeft = true,
                    borderless = true,
                ),
            )

        val poseW = 516
        val poseH = 580
        val poseGapX = 30
        val poseGapY = 38
        for ((idx, pose) in poses.withIndex()) {
            val col = idx % 5
            val row = idx / 5
            val px = 88 + col * (poseW + poseGapX)
            val py = 626 + row * (poseH + poseGapY)

            g.color = awtColor("#2E1D24", 0.04)
            g.fillRoundRect(px + 3, py + 6, poseW, poseH, 34, 34)
            g.color = if (pose.borderless) awtColor("#F5EDE2") else awtColor("#FFFDF9")
            g.fillRoundRect(px, py, poseW, poseH, 34, 34)
            g.color = if (pose.borderless) awtColor("#C8AE98") else awtColor("#E8DDD1")
            g.stroke = BasicStroke(2.5f)
            g.drawRoundRect(px, py, poseW, poseH, 34, 34)

            if (pose.borderless) {
                g.color = awtColor("#C9B7A2", 0.55)
                g.fillRoundRect(px + 54, py + 392, poseW - 108, 36, 18, 18)
                g.color = awtColor("#8F7B68", 0.28)
                g.fillOval(px + 136, py + 398, 244, 24)
            }

            val id =
                MirrorIdentityDescriptor(
                    revision = 1L,
                    mode = MirrorIdentityMode.AVATAR,
                    speciesId = pose.speciesId,
                    parts = pose.parts,
                    tints = pose.tints,
                )
            val scene =
                MirrorLayerGraph.compileScene(
                    identity = id,
                    catalog = catalog,
                    appearance = MirrorAppearance.LIGHT,
                    activeClips = listOf(MirrorActiveClipInstance(pose.clipId)),
                    timeMs = pose.timeMs,
                )
            drawCompiledScene(
                g,
                scene,
                px + (poseW - 392.0) / 2.0,
                py + 30.0,
                392.0,
                facingLeft = pose.facingLeft,
                borderless = pose.borderless,
            )

            g.color = awtColor("#2E1D24")
            g.font = Font("SansSerif", Font.BOLD, 28)
            g.drawString(pose.label, px + 32, py + 480)

            g.color = awtColor("#6B5860")
            g.font = Font("SansSerif", Font.PLAIN, 22)
            g.drawString(pose.subtitle, px + 32, py + 518)

            g.color = awtColor("#8A455A")
            g.font = Font("Monospaced", Font.PLAIN, 19)
            g.drawString("${pose.clipId} · t=${pose.timeMs}ms", px + 32, py + 552)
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
        facingLeft: Boolean = false,
        borderless: Boolean = false,
    ) {
        val g = parent.create() as Graphics2D
        g.translate(x, y)
        val scale = size / MirrorPolicy.VIEWBOX_SIZE
        g.scale(scale, scale)

        val r = MirrorPolicy.OUTER_MASK_RADIUS
        if (!borderless) {
            g.clip(
                Ellipse2D.Double(
                    MirrorPolicy.OPTICAL_CENTER_X - r,
                    MirrorPolicy.OPTICAL_CENTER_Y - r,
                    r * 2.0,
                    r * 2.0,
                )
            )
        }
        if (facingLeft) {
            g.translate(MirrorPolicy.VIEWBOX_SIZE, 0.0)
            g.scale(-1.0, 1.0)
        }

        val hasMedallion = scene.layers.any { it.slot == "bg_shape" } && !borderless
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
                prim.shadow?.let { sh -> drawSoftShadow(lg, path, sh) }
                val grad = prim.fillGradient
                if (grad != null) {
                    val paint = toAwtGradient(grad, prim.opacity)
                    if (paint != null) {
                        lg.paint = paint
                        lg.fill(path)
                    }
                } else {
                    val fillHex = prim.fillHex
                    if (fillHex != null) {
                        lg.color = awtColor(fillHex, prim.opacity)
                        lg.fill(path)
                    }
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
        if (hasMedallion) {
            drawPaperGrainAndRim(g)
        }
        g.dispose()
    }

    private fun drawSoftShadow(g: Graphics2D, path: Path2D.Double, sh: MirrorResolvedShadow) {
        val taps = 4
        for (i in 0 until taps) {
            val factor = 0.45 + i * 0.34
            val alpha = (sh.opacity * 0.42 / taps) * (1.35 - i * 0.25)
            val sg = g.create() as Graphics2D
            sg.translate(sh.dx * factor, sh.dy * factor)
            sg.color = awtColor(sh.hex, alpha.coerceIn(0.0, 1.0))
            sg.fill(path)
            if (sh.blur > 0.5) {
                sg.color = awtColor(sh.hex, (alpha * 0.55).coerceIn(0.0, 1.0))
                sg.stroke =
                    BasicStroke(
                        (sh.blur * 0.52 * factor).toFloat(),
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND,
                    )
                sg.draw(path)
            }
            sg.dispose()
        }
    }

    private fun drawPaperGrainAndRim(g: Graphics2D) {
        val warmSpeck = awtColor("#FFF8EE", 0.105)
        val inkSpeck = awtColor("#3A242D", 0.052)
        for (speck in MirrorVectorGraphics.PAPER_GRAIN_SPECKS) {
            g.color = if (speck.warm) warmSpeck else inkSpeck
            g.fill(Ellipse2D.Float(speck.x, speck.y, speck.r * 1.9f, speck.r * 1.9f))
        }
        g.stroke = BasicStroke(0.95f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.color = awtColor("#3A242D", 0.032)
        for (i in MirrorVectorGraphics.PAPER_GRAIN_SPECKS.indices step 4) {
            val sp = MirrorVectorGraphics.PAPER_GRAIN_SPECKS[i]
            g.drawLine(sp.x.toInt(), sp.y.toInt(), (sp.x + 6.0f).toInt(), (sp.y + 1.9f).toInt())
        }
        g.paint =
            RadialGradientPaint(
                Point2D.Float(96f, 84f),
                175f,
                floatArrayOf(0f, 0.55f, 1f),
                arrayOf(
                    awtColor("#FFF8EC", 0.12),
                    awtColor("#FFF8EC", 0.0),
                    awtColor("#3A232B", 0.04),
                ),
                MultipleGradientPaint.CycleMethod.NO_CYCLE,
            )
        g.fill(Ellipse2D.Double(28.0, 28.0, 200.0, 200.0))

        g.color = awtColor("#FFFDF8", 0.88)
        g.stroke = BasicStroke(3.6f)
        g.draw(Ellipse2D.Double(26.8, 26.8, 202.4, 202.4))
    }

    private fun toAwtGradient(
        grad: MirrorResolvedGradient,
        primOpacity: Double,
    ): java.awt.Paint? {
        val sorted = grad.stops.sortedBy { it.offset }
        if (sorted.size < 2) return null
        val fractions = FloatArray(sorted.size)
        val colors = Array(sorted.size) { Color.BLACK }
        var last = -0.001f
        for (i in sorted.indices) {
            var f = sorted[i].offset.toFloat().coerceIn(0f, 1f)
            if (f <= last) f = (last + 0.001f).coerceAtMost(1f)
            fractions[i] = f
            last = f
            colors[i] =
                awtColor(sorted[i].hex, (sorted[i].opacity * primOpacity).coerceIn(0.0, 1.0))
        }
        return when (grad.kind) {
            MirrorGradientKind.LINEAR -> {
                val dx = grad.x1 - grad.x0
                val dy = grad.y1 - grad.y0
                val ex = if (dx == 0.0 && dy == 0.0) grad.x0 + 1.0 else grad.x1
                val ey = if (dx == 0.0 && dy == 0.0) grad.y0 + 1.0 else grad.y1
                LinearGradientPaint(
                    Point2D.Double(grad.x0, grad.y0),
                    Point2D.Double(ex, ey),
                    fractions,
                    colors,
                    MultipleGradientPaint.CycleMethod.NO_CYCLE,
                )
            }
            MirrorGradientKind.RADIAL ->
                RadialGradientPaint(
                    Point2D.Double(grad.x0, grad.y0),
                    grad.radius.toFloat().coerceAtLeast(0.5f),
                    fractions,
                    colors,
                    MultipleGradientPaint.CycleMethod.NO_CYCLE,
                )
        }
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
