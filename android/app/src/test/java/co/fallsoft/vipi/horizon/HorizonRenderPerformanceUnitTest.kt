package co.fallsoft.vipi.horizon

import androidx.compose.ui.graphics.Color
import co.fallsoft.vipi.ui.ConversationWaterAnimationPolicy
import co.fallsoft.vipi.ui.StaticWaterLayerInput
import co.fallsoft.vipi.ui.StaticWaterLayerKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonRenderPerformanceUnitTest {
    @Test
    fun hexColorAndGradientStopCachesReuseParsedEntries() {
        HorizonPackRenderCache.clearForTests()
        val c1 = parsePackHex("#C4553F", 1f)
        val c2 = parsePackHex("#C4553F", 0.5f)
        assertNotNull(c1)
        assertNotNull(c2)
        assertEquals(1, HorizonPackRenderCache.cachedRgbCount())
        assertEquals(c1!!.red, c2!!.red, 0.005f)
        assertEquals(Color(0xFFC4553FL).green, c1.green, 0.005f)
        // Compose packs Color channels to 8-bit sRGB (128/255 ≈ 0.50196f).
        assertEquals(0.5f, c2.alpha, 0.005f)

        val grad =
            HorizonPackGradient(
                isRadial = false,
                x0 = 0f,
                y0 = 0f,
                x1 = 0f,
                y1 = 100f,
                radius = 0f,
                stops =
                    listOf(
                        HorizonPackGradStop(1f, "#1A1A2E", 1f),
                        HorizonPackGradStop(0f, "#FFF6E4", 0.8f),
                    ),
            )
        val s1 = HorizonPackRenderCache.getOrParseGradientStops(grad)
        val s2 = HorizonPackRenderCache.getOrParseGradientStops(grad)
        assertNotNull(s1)
        assertSame(s1, s2)
        assertEquals(0f, s1!!.stops[0].offset, 0.0001f)
        assertEquals(1f, s1.stops[1].offset, 0.0001f)
        assertEquals(1, HorizonPackRenderCache.cachedGradientCount())
    }

    @Test
    fun backdropCacheKeyIgnoresSmallSubMinuteTicksAndInvalidatesOnVisualChanges() {
        val baseInput =
            HorizonBackdropCacheInput(
                widthPx = 1080f,
                heightPx = 420f,
                localMinuteOfDay = 540,
                placeIds = listOf("us/nyc/brooklyn/williamsburg"),
                selfBuildingId = "brownstone_home",
                peerBuildingIds = mapOf("p1" to "cafe_corner"),
                foregroundBuildingIds = listOf("brownstone_home", "cafe_corner"),
                expandFraction = 0.0f,
                darkTheme = false,
                aloneTimeActive = false,
                panOffsetPx = 0f,
                activeStudioScene = true,
                activeRitualWindow = false,
                hasTimezoneStops = false,
            )
        val base = HorizonBackdropCacheKey.from(baseInput)
        val sameBucket = HorizonBackdropCacheKey.from(baseInput.copy(localMinuteOfDay = 549))
        assertEquals(base, sameBucket)
        val nextBucket = HorizonBackdropCacheKey.from(baseInput.copy(localMinuteOfDay = 550))
        assertNotEquals(base, nextBucket)

        val differentTheme = sameBucket.copy(darkTheme = true)
        val differentPan = sameBucket.copy(panBucketPx = 12)
        val differentAlone = sameBucket.copy(aloneTimeActive = true)
        val differentMinuteBucket = sameBucket.copy(minuteBucket = base.minuteBucket + 1)
        assertNotEquals(base, differentTheme)
        assertNotEquals(base, differentPan)
        assertNotEquals(base, differentAlone)
        assertNotEquals(base, differentMinuteBucket)
    }

    @Test
    fun backdropCacheKeySanitizesNaNAndInfinity() {
        val key =
            HorizonBackdropCacheKey.from(
                HorizonBackdropCacheInput(
                    widthPx = Float.NaN,
                    heightPx = Float.POSITIVE_INFINITY,
                    localMinuteOfDay = -30,
                    placeIds = emptyList(),
                    selfBuildingId = null,
                    peerBuildingIds = emptyMap(),
                    foregroundBuildingIds = emptyList(),
                    expandFraction = Float.NaN,
                    darkTheme = false,
                    aloneTimeActive = false,
                    panOffsetPx = Float.NEGATIVE_INFINITY,
                    activeStudioScene = false,
                    activeRitualWindow = false,
                    hasTimezoneStops = false,
                )
            )
        assertEquals(1, key.widthPx)
        assertEquals(1, key.heightPx)
        assertEquals(0, key.expandBucket)
        assertEquals(0, key.panBucketPx)
        assertTrue(key.minuteBucket in 0 until 144)
    }

    @Test
    fun mirrorSceneCacheReusesCompiledScenes() {
        co.fallsoft.vipi.mirror.MirrorRenderCache.clearForTests()
        val ensemble = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(0)
        val identity =
            co.fallsoft.vipi.mirror.MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = ensemble.speciesId,
                parts = ensemble.parts,
            )
        val clips = listOf(co.fallsoft.vipi.mirror.MirrorActiveClipInstance(clipId = "idle_alive"))
        val s1 =
            co.fallsoft.vipi.mirror.MirrorRenderCache.getOrCompileScene(
                identity = identity,
                appearance = co.fallsoft.vipi.mirror.MirrorAppearance.LIGHT,
                activeClips = clips,
                quantizedMs = 0L,
                reduceMotion = false,
            )
        val s2 =
            co.fallsoft.vipi.mirror.MirrorRenderCache.getOrCompileScene(
                identity = identity,
                appearance = co.fallsoft.vipi.mirror.MirrorAppearance.LIGHT,
                activeClips = clips,
                quantizedMs = 0L,
                reduceMotion = false,
            )
        assertSame(s1, s2)
        assertEquals(1L, co.fallsoft.vipi.mirror.MirrorRenderCache.sceneCacheMisses)
        assertEquals(1L, co.fallsoft.vipi.mirror.MirrorRenderCache.sceneCacheHits)
        assertEquals(1, co.fallsoft.vipi.mirror.MirrorRenderCache.cachedSceneCount())
    }

    @Test
    fun buildingSpriteCacheRejectsNonFiniteAndNonPositiveWidths() {
        HorizonPackRenderCache.clearForTests()
        val building = HorizonBuildingPackCodec.BUILDINGS_PACK_V1.buildings.first()
        val density = androidx.compose.ui.unit.Density(2f)
        for (badWidth in
            listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, -12f)) {
            val sprite =
                HorizonPackRenderCache.getOrRenderBuildingSprite(
                    building = building,
                    targetWidthPx = badWidth,
                    nightGlow = 0.5f,
                    opacity = 1f,
                    density = density,
                )
            assertEquals(null, sprite)
        }
        assertEquals(0, HorizonPackRenderCache.cachedBuildingSpriteCount())
    }

    @Test
    fun animationPolicyPausesAfterSettleWhenIdleAndWakesOnInteractionOrSettle() {
        assertTrue(LivingHorizonAnimationPolicy.SETTLE_WINDOW_MS in 2_500L..3_000L)
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = false,
                reduceMotion = false,
                isInteracting = true,
                inSettleWindow = true,
            )
        )
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = true,
                isInteracting = true,
                inSettleWindow = true,
            )
        )
        // Resting idle after settle window MUST pause cleanly to 0 FPS on ALL floors.
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = false,
                inSettleWindow = false,
            )
        )
        // Active drag/pan interaction MUST animate smoothly.
        assertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = true,
                inSettleWindow = false,
            )
        )
        // Post-gesture / entry settle window MUST animate smoothly.
        assertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = false,
                inSettleWindow = true,
            )
        )
    }

    @Test
    fun multiCityPanoramicStripHitsCacheWithZeroMissesAcrossTenPanOffsets() {
        val cache = HorizonBackdropStripCache()
        val places = listOf("us/nyc/brooklyn/williamsburg", "uk/london/soho", "jp/tokyo/shibuya")
        val panOffsets = (0 until 10).map { it * 42f }

        panOffsets.forEachIndexed { idx, panPx ->
            val key =
                HorizonBackdropCacheKey.from(
                    HorizonBackdropCacheInput(
                        widthPx = 1080f,
                        heightPx = 800f,
                        localMinuteOfDay = 600,
                        placeIds = places,
                        selfBuildingId = "brownstone_home",
                        peerBuildingIds = mapOf("p1" to "cafe_corner", "p2" to "tea_house"),
                        foregroundBuildingIds =
                            listOf("brownstone_home", "cafe_corner", "tea_house"),
                        expandFraction = 0.85f,
                        darkTheme = false,
                        aloneTimeActive = false,
                        panOffsetPx = panPx,
                        activeStudioScene = true,
                        activeRitualWindow = false,
                        hasTimezoneStops = true,
                        worldCircumferencePx = 2_400f,
                    )
                )
            assertTrue("Expected panoramic strip for 3-city world", key.isPanoramicStrip)
            assertEquals(
                "panBucketPx must be excluded from panoramic strip key",
                0,
                key.panBucketPx,
            )
            assertTrue(key.stripWidthPx in 1..HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX)
            assertEquals(emptyList<String>(), key.buildingIds)
            val hit = cache.resolve(key)
            if (idx == 0) assertFalse(hit) else assertTrue("Offset $panPx must hit cache", hit)
        }
        assertEquals(1L, cache.misses)
        assertEquals(9L, cache.hits)

        // Changing minute bucket, dark theme, aloneTime, or places MUST invalidate cleanly.
        val base =
            HorizonBackdropCacheKey.from(
                HorizonBackdropCacheInput(
                    widthPx = 1080f,
                    heightPx = 800f,
                    localMinuteOfDay = 600,
                    placeIds = places,
                    selfBuildingId = "brownstone_home",
                    peerBuildingIds = emptyMap(),
                    foregroundBuildingIds = emptyList(),
                    expandFraction = 0.85f,
                    darkTheme = false,
                    aloneTimeActive = false,
                    panOffsetPx = 0f,
                    activeStudioScene = true,
                    activeRitualWindow = false,
                    hasTimezoneStops = true,
                    worldCircumferencePx = 2_400f,
                )
            )
        assertNotEquals(base, base.copy(minuteBucket = base.minuteBucket + 1))
        assertNotEquals(base, base.copy(darkTheme = true))
        assertNotEquals(base, base.copy(aloneTimeActive = true))
        assertNotEquals(base, base.copy(placeIds = places.reversed()))

        // Oversized (> 4x MAX_PANORAMA_STRIP_PX = 16,384px) or non-finite circumference falls back
        // safely.
        val fallback =
            HorizonBackdropCacheKey.from(
                HorizonBackdropCacheInput(
                    widthPx = 1080f,
                    heightPx = 800f,
                    localMinuteOfDay = 600,
                    placeIds = places,
                    selfBuildingId = null,
                    peerBuildingIds = emptyMap(),
                    foregroundBuildingIds = emptyList(),
                    expandFraction = 0.85f,
                    darkTheme = false,
                    aloneTimeActive = false,
                    panOffsetPx = 135f,
                    activeStudioScene = true,
                    activeRitualWindow = false,
                    hasTimezoneStops = true,
                    worldCircumferencePx = 20_000f,
                )
            )
        assertFalse(fallback.isPanoramicStrip)
        assertEquals(135, fallback.panBucketPx)
        assertFalse(HorizonBackdropCacheKey.canCachePanoramaStrip(Float.NaN, 800f))
        assertFalse(HorizonBackdropCacheKey.canCachePanoramaStrip(2_400f, 5_000f))

        // 4096..16384px downsamples cleanly to MAX_PANORAMA_STRIP_PX (4096px cap).
        val capped = HorizonBackdropCacheKey.resolvePanoramaStripWidthPx(6_000f, 800f)
        assertEquals(HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX, capped)
        val cappedFourX = HorizonBackdropCacheKey.resolvePanoramaStripWidthPx(14_000f, 800f)
        assertEquals(HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX, cappedFourX)
    }

    @Test
    fun cyclicSliceFeatherAlpha_matchesAcrossPanoramaWrapSeam() {
        val segW = 400f
        val feather = 48f
        val circ = 1200f
        // Slice 0 starts at x = 0 and wraps again at x = circ.
        val alphaAtStart = HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(0f, 0f, feather)
        val alphaAtWrap =
            HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(circ, circ, feather)
        assertEquals(0.5f, alphaAtStart, 0.0001f)
        assertEquals(0.5f, alphaAtWrap, 0.0001f)
        assertEquals(
            0f,
            HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(
                circ - feather,
                circ,
                feather,
            ),
            0.0001f,
        )
        assertEquals(
            1f,
            HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(feather, 0f, feather),
            0.0001f,
        )
        // Mid-slice stays completely opaque.
        assertEquals(
            1f,
            HorizonForegroundBuildingPainter.cyclicSliceFeatherAlpha(segW * 0.5f, 0f, feather),
            0.0001f,
        )
    }

    @Test
    fun panoramaScaleX_invertsToUniformAspectRatioWhenDownsampled() {
        val circPx = 6_000f
        val stripW = HorizonBackdropCacheKey.resolvePanoramaStripWidthPx(circPx, 780f)
        assertEquals(4096, stripW)
        val recordScaleX = HorizonBackdropCacheKey.panoramaScaleX(circPx, stripW)
        val drawScaleX = circPx / stripW.toFloat()
        assertEquals(1f, recordScaleX * drawScaleX, 0.0001f)
        assertTrue(recordScaleX in 0.25f..1f)
        assertEquals(1f, HorizonBackdropCacheKey.panoramaScaleX(Float.NaN, stripW), 0.0001f)
        val fourXScale = HorizonBackdropCacheKey.panoramaScaleX(16_384f, 4096)
        assertEquals(0.25f, fourXScale, 0.0001f)
    }

    @Test
    fun backdropCacheKey_invalidatesWhenTimezoneStopOffsetsChange() {
        val places = listOf("us/nyc/brooklyn/williamsburg", "uk/london/soho")
        val sigA =
            HorizonBackdropCacheKey.timezoneSignature(
                listOf(
                    HorizonTimezoneStop(0f, -300, "NYC"),
                    HorizonTimezoneStop(0.5f, 0, "London"),
                )
            )
        val sigB =
            HorizonBackdropCacheKey.timezoneSignature(
                listOf(
                    HorizonTimezoneStop(0f, -240, "NYC-DST"),
                    HorizonTimezoneStop(0.5f, 60, "London-BST"),
                )
            )
        val keyA =
            HorizonBackdropCacheKey.from(
                HorizonBackdropCacheInput(
                    widthPx = 1080f,
                    heightPx = 800f,
                    localMinuteOfDay = 600,
                    placeIds = places,
                    selfBuildingId = null,
                    peerBuildingIds = emptyMap(),
                    foregroundBuildingIds = emptyList(),
                    expandFraction = 0.85f,
                    darkTheme = false,
                    aloneTimeActive = false,
                    panOffsetPx = 0f,
                    activeStudioScene = true,
                    activeRitualWindow = false,
                    hasTimezoneStops = true,
                    worldCircumferencePx = 2_400f,
                    timezoneStopsSignature = sigA,
                )
            )
        val keyB =
            HorizonBackdropCacheKey.from(
                HorizonBackdropCacheInput(
                    widthPx = 1080f,
                    heightPx = 800f,
                    localMinuteOfDay = 600,
                    placeIds = places,
                    selfBuildingId = null,
                    peerBuildingIds = emptyMap(),
                    foregroundBuildingIds = emptyList(),
                    expandFraction = 0.85f,
                    darkTheme = false,
                    aloneTimeActive = false,
                    panOffsetPx = 0f,
                    activeStudioScene = true,
                    activeRitualWindow = false,
                    hasTimezoneStops = true,
                    worldCircumferencePx = 2_400f,
                    timezoneStopsSignature = sigB,
                )
            )
        assertNotEquals(keyA, keyB)
        assertEquals("", HorizonBackdropCacheKey.timezoneSignature(emptyList()))
    }

    @Test
    fun friendNamePillClampsInsideLandscapeSafeArea() {
        // Pixel 6 landscape (299dp canvas) with no extra nav inset: pill must stay >= 8dp from
        // bottom.
        val hitH = 84f
        val topLandscape =
            HorizonOverlayBounds.clampedFriendHitTopYPt(
                groundYPt = 306f,
                bobYPt = 0f,
                charHeightPt = 64f,
                hitHeightPt = hitH,
                canvasHeightPt = 299f,
                bottomSafeInsetPt = 0f,
            )
        assertTrue(topLandscape >= 0f)
        assertTrue(
            topLandscape + hitH <= 299f - HorizonOverlayBounds.FRIEND_PILL_BOTTOM_MARGIN_PT + 0.001f
        )

        // Edge-to-edge with 24dp bottom nav inset: pill clears both inset and 8dp margin.
        val topWithInset =
            HorizonOverlayBounds.clampedFriendHitTopYPt(
                groundYPt = 290f,
                bobYPt = 0f,
                charHeightPt = 64f,
                hitHeightPt = hitH,
                canvasHeightPt = 299f,
                bottomSafeInsetPt = 24f,
            )
        assertTrue(topWithInset >= 0f)
        assertTrue(
            topWithInset + hitH <=
                299f - 24f - HorizonOverlayBounds.FRIEND_PILL_BOTTOM_MARGIN_PT + 0.001f
        )
    }

    @Test
    fun conversationWaterScenePausesOnListSurfaceCalmWatermarkAndRestingChats() {
        // Resting Floor 0 inbox / Archived Chats (listSurface = true) MUST pause at 0 FPS.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = true,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        // Onboarding calm watermark MUST pause at 0 FPS.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = true,
                animateMotion = true,
            )
        )
        // Default resting 1:1/group chat (animateMotion = false) MUST pause at 0 FPS.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = false,
            )
        )
        // Background, disabled pref, reduced motion, or high contrast MUST pause.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = false,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = false,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = false,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = true,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        // Explicit opt-in on active non-list, non-watermark surface animates.
        assertTrue(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
    }

    @Test
    fun staticWaterLayerKeySanitizesBoundsAndIncludesDensityAndCycle() {
        val template =
            StaticWaterLayerInput(
                widthPx = 1080f,
                heightPx = 2400f,
                density = 2.625f,
                canvasArgb = 0xFFFFF8EF.toInt(),
                inkArgb = 0xFF352233.toInt(),
                dark = false,
                listSurface = true,
                calmWatermark = false,
                plainBackground = false,
                depth = 0f,
                seed = 42,
                seconds = 7f,
            )
        assertNull(StaticWaterLayerKey.from(template.copy(widthPx = Float.NaN)))
        assertNull(StaticWaterLayerKey.from(template.copy(heightPx = Float.POSITIVE_INFINITY)))
        assertNull(StaticWaterLayerKey.from(template.copy(widthPx = 0f)))
        val base = StaticWaterLayerKey.from(template.copy(seconds = Float.NaN))!!
        assertEquals(70, base.secondsDeci)
        assertEquals(0, base.cycle)
        assertEquals(2625, base.densityMilli)
        // Oversized dimensions clamp to MAX_STATIC_LAYER_PX.
        val oversized =
            StaticWaterLayerKey.from(template.copy(widthPx = 20_000f, heightPx = 20_000f))!!
        assertEquals(StaticWaterLayerKey.MAX_STATIC_LAYER_PX, oversized.widthPx)
        assertEquals(StaticWaterLayerKey.MAX_STATIC_LAYER_PX, oversized.heightPx)
        // Different density with identical pixel dimensions MUST invalidate cache.
        val diffDensity = StaticWaterLayerKey.from(template.copy(density = 3.0f))!!
        assertNotEquals(base, diffDensity)
        // Cycle boundary (91.96s vs 92.0s) shares secondsDeci=920 but MUST NOT collide.
        val endCycle0 = StaticWaterLayerKey.from(template.copy(seconds = 91.96f))!!
        val startCycle1 = StaticWaterLayerKey.from(template.copy(seconds = 92.0f))!!
        assertEquals(endCycle0.secondsDeci, startCycle1.secondsDeci)
        assertNotEquals(endCycle0, startCycle1)
    }

    @Test
    fun expandBucketQuantizesToFourCoarseStepsAcross100Frames() {
        val cache = HorizonBackdropStripCache(maxEntries = 10)
        val places = listOf("us/nyc/brooklyn/williamsburg", "uk/london/soho", "jp/tokyo/shibuya")
        val buckets = mutableSetOf<Int>()
        for (i in 0 until 100) {
            val expand = i / 99f
            val key =
                HorizonBackdropCacheKey.from(
                    HorizonBackdropCacheInput(
                        widthPx = 1080f,
                        heightPx = 800f,
                        localMinuteOfDay = 600,
                        placeIds = places,
                        selfBuildingId = "brownstone_home",
                        peerBuildingIds = mapOf("p1" to "cafe_corner"),
                        foregroundBuildingIds = listOf("brownstone_home", "cafe_corner"),
                        expandFraction = expand,
                        darkTheme = false,
                        aloneTimeActive = false,
                        panOffsetPx = 0f,
                        activeStudioScene = true,
                        activeRitualWindow = false,
                        hasTimezoneStops = true,
                        worldCircumferencePx = 3_600f,
                    )
                )
            assertTrue("expandBucket must be in 0..4", key.expandBucket in 0..4)
            buckets.add(key.expandBucket)
            cache.resolve(key)
        }
        assertEquals(setOf(0, 1, 2, 3, 4), buckets)
        assertTrue(
            "Expected <= 5 misses across 100 expand frames, got ${cache.misses}",
            cache.misses <= 5L,
        )
        assertTrue(cache.hits >= 95L)
    }

    @Test
    fun largeFourCityWorldAt35xDpiStaysPanoramicWithZeroPanMisses() {
        val cache = HorizonBackdropStripCache()
        val cities =
            listOf(
                "us/nyc/brooklyn/williamsburg",
                "uk/london/soho",
                "jp/tokyo/shibuya",
                "fr/paris/marais",
            )
        // 21 lots × ~172pt stride ≈ 3612pt -> 12,642px at 3.5× DPI (fits inside 4 × 4096 =
        // 16,384px).
        val dpi = 3.5f
        val lots = 21
        val circPt = lots * 172f
        val circPx = circPt * dpi
        val peerBuildings = (1..20).associate { "p$it" to "cafe_corner" }
        val expectedScaleX =
            HorizonBackdropCacheKey.panoramaScaleX(
                circPx,
                HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX,
            )
        assertTrue("Expected scaleX >= 0.25f, got $expectedScaleX", expectedScaleX >= 0.25f)
        assertEquals(
            1f,
            expectedScaleX * (circPx / HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX.toFloat()),
            0.0001f,
        )

        for (step in 0 until 10) {
            val key =
                HorizonBackdropCacheKey.from(
                    HorizonBackdropCacheInput(
                        widthPx = 412f * dpi,
                        heightPx = 300f * dpi,
                        localMinuteOfDay = 600,
                        placeIds = cities,
                        selfBuildingId = "brownstone_home",
                        peerBuildingIds = peerBuildings,
                        foregroundBuildingIds = listOf("brownstone_home", "cafe_corner"),
                        expandFraction = 1f,
                        darkTheme = false,
                        aloneTimeActive = false,
                        panOffsetPx = step * 180f,
                        activeStudioScene = true,
                        activeRitualWindow = false,
                        hasTimezoneStops = true,
                        worldCircumferencePx = circPx,
                    )
                )
            assertTrue("21 lots × 4 cities at 3.5× DPI must stay panoramic", key.isPanoramicStrip)
            assertEquals(HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX, key.stripWidthPx)
            assertEquals(0, key.panBucketPx)
            cache.resolve(key)
        }
        assertEquals(1L, cache.misses)
        assertEquals(9L, cache.hits)
    }

    @Test
    fun settleWindowPausesWhenForcePausedAndWakesOnResume() {
        assertFalse(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = true,
            )
        )
        assertTrue(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
            )
        )
        assertFalse(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                isResumed = false,
                reduceMotion = false,
                forcePauseAmbient = false,
            )
        )
        assertFalse(
            LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                isResumed = true,
                reduceMotion = true,
                forcePauseAmbient = false,
            )
        )
    }

    @Test
    fun settleTriggerKeyIgnoresMinuteTicksAndPresenceChurnAndWakesOnRealTriggers() {
        val baseState =
            LivingHorizonUiState(
                localMinuteOfDay = 540,
                placeId = "us/nyc/brooklyn/williamsburg",
                peerPlaceIds = listOf("uk/london/soho"),
                peers = emptyList(),
                aloneTimeActive = false,
            )
        val baseKey =
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
                isInteracting = false,
                wakeSeq = 0,
                state = baseState,
                smoothExpand = 0f,
            )
        // Periodic clock ticks (even across 10-minute / 60-minute boundaries) must NOT wake settle.
        for (minute in listOf(541, 542, 550, 600, 1200)) {
            assertEquals(
                baseKey,
                LivingHorizonAnimationPolicy.settleTriggerKey(
                    isResumed = true,
                    reduceMotion = false,
                    forcePauseAmbient = false,
                    isInteracting = false,
                    wakeSeq = 0,
                    state = baseState.copy(localMinuteOfDay = minute),
                    smoothExpand = 0f,
                ),
            )
        }
        // Passive peer presence churn & peerPlaceIds churn must NOT wake settle.
        val peerPresenceChurn =
            baseState.copy(
                peerPlaceIds = listOf("jp/tokyo/shibuya", "fr/paris/marais"),
                peers =
                    listOf(
                        HorizonPeerPresence(
                            peerId = "peer-1",
                            displayName = "Mina",
                            zone = HorizonPresenceZone.entries.first(),
                            localMinuteOfDay = 900,
                        )
                    ),
            )
        assertEquals(
            baseKey,
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
                isInteracting = false,
                wakeSeq = 0,
                state = peerPresenceChurn,
                smoothExpand = 0f,
            ),
        )
        // Real user interaction, expand bucket, floor/motion/scene/sanctuary changes MUST wake.
        assertNotEquals(
            baseKey,
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
                isInteracting = false,
                wakeSeq = 1,
                state = baseState,
                smoothExpand = 0f,
            ),
        )
        assertNotEquals(
            baseKey,
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
                isInteracting = true,
                wakeSeq = 0,
                state = baseState,
                smoothExpand = 0f,
            ),
        )
        assertNotEquals(
            baseKey,
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
                isInteracting = false,
                wakeSeq = 0,
                state = baseState,
                smoothExpand = 0.5f,
            ),
        )
        assertNotEquals(
            baseKey,
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
                isInteracting = false,
                wakeSeq = 0,
                state = baseState.copy(placeId = "jp/tokyo/shibuya"),
                smoothExpand = 0f,
            ),
        )
        assertNotEquals(
            baseKey,
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = false,
                isInteracting = false,
                wakeSeq = 0,
                state = baseState.copy(aloneTimeActive = true),
                smoothExpand = 0f,
            ),
        )
        assertNotEquals(
            baseKey,
            LivingHorizonAnimationPolicy.settleTriggerKey(
                isResumed = true,
                reduceMotion = false,
                forcePauseAmbient = true,
                isInteracting = false,
                wakeSeq = 0,
                state = baseState,
                smoothExpand = 0f,
            ),
        )
    }

    @Test
    fun buildingSpriteCacheHasRaisedCapacityAndCoarsenedBuckets() {
        assertTrue(HorizonPackRenderCache.MAX_BUILDING_SPRITE_ENTRIES >= 48)
        assertEquals(64, HorizonPackRenderCache.MAX_BUILDING_SPRITE_ENTRIES)
        assertEquals(24L * 1024L * 1024L, HorizonPackRenderCache.MAX_BUILDING_SPRITE_BYTES)
        assertEquals(4, HorizonPackRenderCache.WIDTH_BUCKET_STEP_PX)
        assertEquals(10, HorizonPackRenderCache.GLOW_BUCKET_STEPS)
    }

    @Test
    fun contextAwareFacingFacesEachOtherInChatHeaderAndCenterWhenSolo() {
        val canvasW = 390f
        // 1:1 Chat Horizon header (LTR): self on left, peer on right -> face each other!
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_RIGHT,
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt = 84f,
                visiblePeerXsPt = listOf(292f),
                canvasWidthPt = canvasW,
            ),
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt = 292f,
                selfXPt = 84f,
                otherPeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
                expandFraction = 0f,
                reduceMotion = false,
                walkFacingRight = true,
                ambientMotionActive = true,
            ),
        )

        // 1:1 Chat Horizon header (RTL): self on right, peer on left -> still face each other!
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt = 304f,
                visiblePeerXsPt = listOf(96f),
                canvasWidthPt = canvasW,
            ),
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_RIGHT,
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt = 96f,
                selfXPt = 304f,
                otherPeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
                expandFraction = 0f,
                reduceMotion = false,
                walkFacingRight = false,
                ambientMotionActive = true,
            ),
        )

        // Solo self faces toward canvas center (<= 52% -> right, > 52% -> left).
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_RIGHT,
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt = 160f,
                visiblePeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
            ),
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                selfXPt = 240f,
                visiblePeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
            ),
        )

        // Expanded Living Horizon: actively strolling peer follows walk direction;
        // settled or reduce-motion peer faces toward self (or co-occupant / center if off-screen).
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_RIGHT,
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt = 292f,
                selfXPt = 84f,
                otherPeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
                expandFraction = 0.75f,
                reduceMotion = false,
                walkFacingRight = true,
                ambientMotionActive = true,
            ),
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt = 292f,
                selfXPt = 84f,
                otherPeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
                expandFraction = 0.75f,
                reduceMotion = false,
                walkFacingRight = true,
                ambientMotionActive = false,
            ),
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt = 292f,
                selfXPt = 84f,
                otherPeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
                expandFraction = 0.85f,
                reduceMotion = true,
                walkFacingRight = true,
                ambientMotionActive = true,
            ),
        )
        // Self off-screen -> peer faces nearest co-occupant, or canvas center when alone.
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_RIGHT,
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt = 120f,
                selfXPt = -120f,
                otherPeerXsPt = listOf(260f),
                canvasWidthPt = canvasW,
                expandFraction = 0f,
                reduceMotion = false,
                walkFacingRight = false,
                ambientMotionActive = false,
            ),
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            HorizonForegroundBuildingPlanner.resolvePeerFacingAngle(
                peerXPt = 280f,
                selfXPt = null,
                otherPeerXsPt = emptyList(),
                canvasWidthPt = canvasW,
                expandFraction = 0f,
                reduceMotion = false,
                walkFacingRight = true,
                ambientMotionActive = false,
            ),
        )
    }

    @Test
    fun studioTurnaroundRingIsSymmetricSixStop360AndHeaderCharacterPresenceIsRaised() {
        assertEquals(
            listOf(
                co.fallsoft.vipi.mirror.MirrorViewAngle.FRONT,
                co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_RIGHT,
                co.fallsoft.vipi.mirror.MirrorViewAngle.PROFILE_RIGHT,
                co.fallsoft.vipi.mirror.MirrorViewAngle.BACK,
                co.fallsoft.vipi.mirror.MirrorViewAngle.PROFILE_LEFT,
                co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            ),
            co.fallsoft.vipi.mirror.MirrorStudioCatalog.TURNAROUND_RING,
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.PROFILE_LEFT,
            co.fallsoft.vipi.mirror.MirrorStudioCatalog.stepTurnaroundAngle(
                co.fallsoft.vipi.mirror.MirrorViewAngle.BACK,
                +1,
            ),
        )
        assertEquals(
            co.fallsoft.vipi.mirror.MirrorViewAngle.THREE_QUARTER_LEFT,
            co.fallsoft.vipi.mirror.MirrorStudioCatalog.stepTurnaroundAngle(
                co.fallsoft.vipi.mirror.MirrorViewAngle.FRONT,
                -1,
            ),
        )
        val vpCompact = HorizonFlattenedWorldPainter.computePlaceSceneViewport(390f, 92f, 0f)
        val vpExpanded = HorizonFlattenedWorldPainter.computePlaceSceneViewport(390f, 540f, 1f)
        assertEquals(40f, vpCompact.characterHeightPt, 0.01f)
        assertEquals(68f, vpExpanded.characterHeightPt, 0.01f)
    }

    @Test
    fun cyclicTimezoneSkyColumnsWrapSeamlesslyAcrossZeroAndOneAndSkipFullWidthSkyHaze() {
        val places = listOf("us/nyc/brooklyn/williamsburg", "de/berlin/mitte", "sg/singapore")
        val stops =
            HorizonForegroundBuildingPainter.centeredCyclicTimezoneStops(
                explicitStops = emptyList(),
                distinctPlaces = places,
            )
        assertEquals(3, stops.size)
        assertEquals(1f / 6f, stops[0].xFrac, 0.0005f)
        assertEquals(3f / 6f, stops[1].xFrac, 0.0005f)
        assertEquals(5f / 6f, stops[2].xFrac, 0.0005f)

        fun maxChannelDiff(a: Long, b: Long): Int =
            listOf(16, 8, 0).maxOf { shift ->
                kotlin.math.abs(((a ushr shift) and 0xFFL) - ((b ushr shift) and 0xFFL)).toInt()
            }

        // Across golden dusk (NYC ~19:00) -> night (Berlin ~01:00) -> dawn/morning (SG ~08:00),
        // t = 0.0 and t = 1.0 MUST be identical and 0.999 -> 0.001 MUST blend smoothly.
        for (utc in listOf(0, 360, 720, 1080, 1380)) {
            val s0 = HorizonTimezonePanorama.sampleCyclicSkyColumn(0f, utc, stops)
            val s1 = HorizonTimezonePanorama.sampleCyclicSkyColumn(1f, utc, stops)
            assertEquals("zenith mismatch at utc=$utc", s0.zenithArgb, s1.zenithArgb)
            assertEquals("mid mismatch at utc=$utc", s0.midArgb, s1.midArgb)
            assertEquals("horizon mismatch at utc=$utc", s0.horizonArgb, s1.horizonArgb)

            val beforeWrap = HorizonTimezonePanorama.sampleCyclicSkyColumn(0.999f, utc, stops)
            val afterWrap = HorizonTimezonePanorama.sampleCyclicSkyColumn(0.001f, utc, stops)
            assertTrue(
                "zenith discontinuity across wrap at utc=$utc",
                maxChannelDiff(beforeWrap.zenithArgb, afterWrap.zenithArgb) <= 3,
            )
            assertTrue(
                "mid discontinuity across wrap at utc=$utc",
                maxChannelDiff(beforeWrap.midArgb, afterWrap.midArgb) <= 3,
            )
            assertTrue(
                "horizon discontinuity across wrap at utc=$utc",
                maxChannelDiff(beforeWrap.horizonArgb, afterWrap.horizonArgb) <= 3,
            )

            // Every city slice center must show that city's exact local sky.
            stops.forEachIndexed { idx, stop ->
                val atCenter =
                    HorizonTimezonePanorama.sampleCyclicSkyColumn(
                        (idx + 0.5f) / stops.size,
                        utc,
                        stops,
                    )
                val expectedLocal =
                    HorizonTimezonePanorama.localMinuteOfDay(utc, stop.utcOffsetMinutes)
                assertEquals(expectedLocal, atCenter.localMinuteOfDay)
            }
        }

        // Full-width sky_haze backdrop rects are skipped in multi-city cyclic panoramas, while
        // clouds/sunbeams/narrow accents and other layers remain rendered.
        val fullBackdrop =
            HorizonPackPrimitive.Rect(
                x = 0f,
                y = 0f,
                w = 960f,
                h = 190f,
                rx = 0f,
                fillHex = "#5E5486",
                gradient = null,
                alpha = 1f,
            )
        val narrowCloudRect =
            HorizonPackPrimitive.Rect(
                x = 120f,
                y = 20f,
                w = 180f,
                h = 16f,
                rx = 8f,
                fillHex = "#FDE4C8",
                gradient = null,
                alpha = 0.3f,
            )
        assertTrue(
            HorizonFlattenedWorldPainter.isFullWidthSkyHazeBackdrop("sky_haze", fullBackdrop, 960f)
        )
        assertFalse(
            HorizonFlattenedWorldPainter.isFullWidthSkyHazeBackdrop(
                "sky_haze",
                narrowCloudRect,
                960f,
            )
        )
        assertFalse(
            HorizonFlattenedWorldPainter.isFullWidthSkyHazeBackdrop(
                "ground_surface",
                fullBackdrop,
                960f,
            )
        )
    }
}
