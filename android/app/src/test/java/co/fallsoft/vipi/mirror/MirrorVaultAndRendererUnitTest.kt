package co.fallsoft.vipi.mirror

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Real JVM unit & visual-proof tests for `:app` [MirrorAvatarCanvas], [MirrorVectorGraphics],
 * [MirrorMotionPolicy], [MirrorStudioSheet] helpers, and [MirrorLocalVault] persistence, SHA-256
 * tamper rejection, peer-block selective erasure, and `AccountDeletion` zero-residue wipe.
 */
class MirrorVaultAndRendererUnitTest {
    private lateinit var tempRoot: File
    private lateinit var vaultDir: File
    private lateinit var giftCacheDir: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("vipi-mirror-vault-test-").toFile()
        vaultDir = File(tempRoot, "no_backup/mirror_vault_v1")
        giftCacheDir = File(tempRoot, "cache/mirror_gifts")
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    private fun buildContentAddressedCustomCrownPart(): MirrorPartDefinition {
        val draftPart =
            MirrorPartDefinition(
                partId = "vp1:pending",
                name = "Autumn Maple Crown",
                slot = "headwear",
                boneId = "headwear",
                anchorPoint = MirrorPoint(128.0, 66.0),
                clipMaskIds = listOf("crop_top_hair"),
                paths =
                    listOf(
                        MirrorVectorPrimitive(
                            d = "M 88 76 L 98 52 L 114 66 L 128 48 L 142 66 L 158 52 L 168 76 Z",
                            fillRole = "accent_secondary",
                            strokeRole = "line_ink",
                            strokeWidth = 2.6,
                        )
                    ),
            )
        return draftPart.copy(partId = MirrorPackCodec.computeContentAddressedPartId(draftPart))
    }

    private fun buildSignedSinglePartPack(
        part: MirrorPartDefinition,
        title: String,
    ): MirrorAvatarPackEnvelope {
        val unsigned =
            MirrorAvatarPackEnvelope(
                packId = "vpack1:pending",
                kind = MirrorPackKind.SINGLE_PART_GIFT,
                title = title,
                authorLabel = "Maya",
                createdAtMs = 1_766_000_000_000L,
                parts = listOf(part),
            )
        return unsigned.copy(packId = MirrorPackCodec.computeContentAddressedPackId(unsigned))
    }

    @Test
    fun vaultPersistsActiveIdentityBumpsRevisionMonotonicallyAndSurvivesRestart() {
        val vault1 = MirrorLocalVault.createForDirectory(vaultDir, giftCacheDir)
        assertNull(vault1.currentState.activeIdentity)
        val assigned = vault1.loadOrDefaultIdentity()
        assertTrue(assigned.speciesId in MirrorLocalVault.fullCharacterRoster())
        assertEquals(assigned, vault1.currentState.activeIdentity)
        assertEquals(assigned.speciesId, vault1.loadOrDefaultIdentity().speciesId)

        val saved1 =
            vault1.saveActiveIdentity(
                MirrorIdentityDescriptor(
                    revision = 1L,
                    mode = MirrorIdentityMode.AVATAR,
                    speciesId = "calico_cat",
                    parts = mapOf("headwear" to "beret", "prop_hand" to "headphones"),
                    tints = mapOf("accent_primary" to "#D95B5B"),
                    phaseSeed = "local-me",
                )
            )
        assertEquals(2L, saved1.revision)
        assertEquals("calico_cat", saved1.speciesId)
        assertEquals(MirrorIdentityMode.AVATAR, saved1.mode)

        // Saving again with stale revision=1 must still advance monotonically to revision=3!
        val saved2 = vault1.saveActiveIdentity(saved1.copy(speciesId = "barn_owl", revision = 1L))
        assertEquals(3L, saved2.revision)
        assertEquals("barn_owl", saved2.speciesId)

        // Reload in a brand-new MirrorLocalVault instance pointing at the same directory.
        val vault2 = MirrorLocalVault.createForDirectory(vaultDir, giftCacheDir)
        val reloaded = requireNotNull(vault2.currentState.activeIdentity)
        assertEquals(3L, reloaded.revision)
        assertEquals("barn_owl", reloaded.speciesId)
        assertEquals(MirrorIdentityMode.AVATAR, reloaded.mode)
        assertEquals("beret", reloaded.parts["headwear"])
        assertEquals("#D95B5B", reloaded.tints["accent_primary"])
    }

    @Test
    fun vaultInstallsExportsWearsVerifiedPacksAndQuarantinesTamperedOrSpoofedDiskPacks() {
        val vault = MirrorLocalVault.createForDirectory(vaultDir, giftCacheDir)
        val crownPart = buildContentAddressedCustomCrownPart()
        val singlePartPack = buildSignedSinglePartPack(crownPart, "Maple Crown Gift")
        val rawSinglePackJson = MirrorPackCodec.encodePackJson(singlePartPack)

        // Untrusted sender must be rejected before touching disk.
        val untrusted =
            vault.installAvatarPack(
                rawSinglePackJson,
                senderPeerId = "stranger",
                isTrustedSender = false,
            )
        assertFalse(untrusted.valid)
        assertEquals("untrusted_sender", untrusted.errorReason)
        assertTrue(vault.currentState.installedPackIds.isEmpty())

        // 1-byte tampered SHA-256 pack must be rejected.
        val tamperedJson = rawSinglePackJson.replace("Maple Crown Gift", "Maple Crown Hack")
        val tamperedRes = vault.installAvatarPack(tamperedJson, senderPeerId = "peer-maya")
        assertFalse(tamperedRes.valid)
        assertEquals("pack_sha256_mismatch", tamperedRes.errorReason)
        assertTrue(vault.currentState.installedPackIds.isEmpty())

        // Valid single-part gift installs, merges into catalog, and equips via wearAvatarGiftPack!
        val wornRes = vault.wearAvatarGiftPack(rawSinglePackJson, senderPeerId = "peer-maya")
        assertTrue(wornRes.valid)
        assertTrue(singlePartPack.packId in vault.currentState.installedPackIds)
        assertTrue(crownPart.partId in vault.currentCatalog().parts)
        assertEquals(crownPart.partId, vault.loadOrDefaultIdentity().parts["headwear"])

        // Export full avatar gift pack including the custom vp1: crown part!
        val exported =
            vault.exportFullAvatarGiftPack(
                identity = vault.loadOrDefaultIdentity(),
                title = "Fox With Maple Crown",
                authorLabel = "Arjun",
                previewClipId = "wave_hello",
                createdAtMs = 1_766_000_123_000L,
            )
        assertTrue(exported.packFile.isFile)
        assertEquals(1, exported.envelope.parts.size)
        assertEquals(crownPart.partId, exported.envelope.parts.first().partId)
        val redecoded = MirrorPackCodec.validateAndDecodePackJson(exported.canonicalJson)
        assertTrue(redecoded.valid)
        assertEquals(exported.envelope.packId, redecoded.computedPackId)

        // Now tamper the persisted pack file directly on disk and write a filename-spoofed pack!
        val packsSubdir = File(vaultDir, "packs")
        val persistedFiles = packsSubdir.listFiles()?.filter { it.isFile }.orEmpty()
        assertEquals(1, persistedFiles.size)
        val onDiskPackFile = persistedFiles.first()

        // Case A: Filename-spoofed valid JSON under a different 64-hex filename must be deleted.
        val spoofedFile = File(packsSubdir, "0".repeat(64) + MirrorPolicy.PACK_FILE_EXTENSION)
        spoofedFile.writeText(rawSinglePackJson, Charsets.UTF_8)

        // Case B: Corrupt 1 character in the legitimate pack file on disk.
        onDiskPackFile.writeText(tamperedJson, Charsets.UTF_8)

        vault.reloadFromDisk()
        assertFalse("Tampered pack file must be deleted on reload", onDiskPackFile.exists())
        assertFalse("Spoofed pack filename must be deleted on reload", spoofedFile.exists())
        assertTrue(vault.currentState.installedPackIds.isEmpty())
        assertFalse(crownPart.partId in vault.currentCatalog().parts)
    }

    @Test
    fun accountDeletionSignOutAndPeerBlockErasureEnforceZeroResidualLeakage() {
        val vault = MirrorLocalVault.createForDirectory(vaultDir, giftCacheDir)
        vault.saveActiveIdentity(MirrorIdentityDescriptor(revision = 4L, speciesId = "shiba_inu"))

        val mayaIdJson =
            MirrorPackCodec.encodeIdentityJson(
                MirrorIdentityDescriptor(revision = 2L, speciesId = "calico_cat")
            )
        val samIdJson =
            MirrorPackCodec.encodeIdentityJson(
                MirrorIdentityDescriptor(revision = 3L, speciesId = "moon_bear")
            )
        assertTrue(vault.cachePeerIdentity("peer-maya", mayaIdJson).accepted)
        assertFalse(
            "Duplicate peer revision must be rejected",
            vault.cachePeerIdentity("peer-maya", mayaIdJson).accepted,
        )
        assertFalse(
            "Stale peer revision must be rejected",
            vault
                .cachePeerIdentity(
                    "peer-maya",
                    MirrorPackCodec.encodeIdentityJson(
                        MirrorIdentityDescriptor(revision = 1L, speciesId = "calico_cat")
                    ),
                )
                .accepted,
        )
        assertTrue(vault.cachePeerIdentity("peer-sam", samIdJson).accepted)

        val crownPart = buildContentAddressedCustomCrownPart()
        val mayaPack = buildSignedSinglePartPack(crownPart, "Maya Crown")
        assertTrue(
            vault.installAvatarPack(MirrorPackCodec.encodePackJson(mayaPack), "peer-maya").valid
        )
        val exported =
            vault.exportFullAvatarGiftPack(
                identity = vault.loadOrDefaultIdentity(),
                title = "Shiba Gift",
            )
        assertTrue(exported.packFile.exists())

        // 1. Blocking peer-maya wipes ONLY Maya's cached avatar and Maya's gifted pack!
        val peerErase =
            vault.eraseForTrigger(
                trigger = MirrorErasureTrigger.PEER_BLOCKED_OR_REMOVED,
                peerId = "peer-maya",
            )
        assertNotNull(peerErase.remainingState.activeIdentity)
        assertEquals(setOf("peer-sam"), vault.currentState.peerIdentities.keys)
        assertFalse(mayaPack.packId in vault.currentState.installedPackIds)

        // 2. Full ACCOUNT_DELETION wipes active identity, all peers, all packs, and export cache!
        val delErase = vault.eraseForTrigger(MirrorErasureTrigger.ACCOUNT_DELETION)
        assertNull(delErase.remainingState.activeIdentity)
        assertEquals(MirrorLocalVaultState(), vault.currentState)
        assertFalse("Vault directory must be completely deleted", vaultDir.exists())
        assertFalse("Gift export cache directory must be completely deleted", giftCacheDir.exists())
    }

    @Test
    fun affineMatrixConversionComposeMappingHexArgbAndPathBoundsAreExact() {
        val pivot = MirrorPoint(128.0, 126.0)
        val transform =
            MirrorTransform2D.aroundPivot(
                pivot = pivot,
                dx = 6.5,
                dy = -4.25,
                rotationDeg = 18.0,
                scaleX = 1.12,
                scaleY = 0.94,
            )
        val composeMatrix = MirrorVectorGraphics.toComposeMatrix(transform)
        val rowMajor3x3 = MirrorVectorGraphics.toRowMajor3x3(transform)
        assertEquals(9, rowMajor3x3.size)
        assertEquals(0f, rowMajor3x3[6], 0f)
        assertEquals(0f, rowMajor3x3[7], 0f)
        assertEquals(1f, rowMajor3x3[8], 0f)

        val probes =
            listOf(
                MirrorPoint(128.0, 126.0),
                MirrorPoint(78.0, 96.0),
                MirrorPoint(186.0, 156.0),
                MirrorPoint(64.0, 110.0),
            )
        for (pt in probes) {
            val expected = transform.transformPoint(pt)
            val mappedCompose = composeMatrix.map(Offset(pt.x.toFloat(), pt.y.toFloat()))
            val mapped3x3X = rowMajor3x3[0] * pt.x + rowMajor3x3[1] * pt.y + rowMajor3x3[2]
            val mapped3x3Y = rowMajor3x3[3] * pt.x + rowMajor3x3[4] * pt.y + rowMajor3x3[5]

            assertEquals(expected.x, mappedCompose.x.toDouble(), 1e-3)
            assertEquals(expected.y, mappedCompose.y.toDouble(), 1e-3)
            assertEquals(expected.x, mapped3x3X, 1e-3)
            assertEquals(expected.y, mapped3x3Y, 1e-3)
        }

        // Hex ARGB parsing & stroke cap mapping
        assertEquals(0xFFD95B5BL, MirrorVectorGraphics.parseHexArgb("#d95b5b", 1.0))
        assertEquals(0x00352233L, MirrorVectorGraphics.parseHexArgb("#352233", 0.0))
        assertEquals(0x80873852L, MirrorVectorGraphics.parseHexArgb("#873852", 0.5))
        assertEquals(0x00873852L, MirrorVectorGraphics.parseHexArgb("#873852", Double.NaN))
        assertNull(MirrorVectorGraphics.parseHexArgb("javascript:alert(1)", 1.0))
        assertEquals(StrokeCap.Round, MirrorVectorGraphics.mapStrokeCap(MirrorLineCap.ROUND))
        assertEquals(StrokeCap.Butt, MirrorVectorGraphics.mapStrokeCap(MirrorLineCap.BUTT))
        assertEquals(StrokeCap.Square, MirrorVectorGraphics.mapStrokeCap(MirrorLineCap.SQUARE))

        // Every starter species rests strictly within r <= 104 safe portrait radius!
        val catalog = MirrorStarterAnimalPack.CATALOG
        for (speciesId in catalog.species.keys) {
            val restScene =
                MirrorLayerGraph.compileScene(
                    identity = MirrorIdentityDescriptor(revision = 1L, speciesId = speciesId),
                    catalog = catalog,
                )
            assertTrue(restScene.valid)
            val maxRestRadius = MirrorVectorGraphics.computeSceneEndpointMaxRadius(restScene)
            assertTrue(
                "Species $speciesId rest radius $maxRestRadius must be in 95..104",
                maxRestRadius in 95.0..(MirrorPolicy.SAFE_PORTRAIT_RADIUS + 1e-5),
            )
        }
    }

    @Test
    fun reduceMotionPolicyStaticHeroFramesThreeWaySurfaceAndStudioHelpersMatchSpec() {
        val catalog = MirrorStarterAnimalPack.CATALOG

        assertFalse(
            MirrorMotionPolicy.shouldReduceMotion(
                explicitReduceMotion = false,
                animatorDurationScale = 1.0f,
                powerSaveActive = false,
            )
        )
        assertTrue(
            "ANIMATOR_DURATION_SCALE == 0f must trigger Reduce Motion",
            MirrorMotionPolicy.shouldReduceMotion(
                explicitReduceMotion = false,
                animatorDurationScale = 0.0f,
                powerSaveActive = false,
            ),
        )
        assertTrue(
            MirrorMotionPolicy.shouldReduceMotion(
                explicitReduceMotion = true,
                animatorDurationScale = 1.0f,
                powerSaveActive = false,
            )
        )
        assertTrue(
            MirrorMotionPolicy.shouldReduceMotion(
                explicitReduceMotion = false,
                animatorDurationScale = 1.0f,
                powerSaveActive = true,
            )
        )

        assertEquals(400L, MirrorMotionPolicy.resolveStaticHeroTimestampMs("wave_hello", catalog))
        assertEquals(
            800L,
            MirrorMotionPolicy.resolveStaticHeroTimestampMs("morning_coffee", catalog),
        )
        assertEquals(
            600L,
            MirrorMotionPolicy.resolveStaticHeroTimestampMs("listening_vinyl", catalog),
        )
        assertEquals(
            1200L,
            MirrorMotionPolicy.resolveStaticHeroTimestampMs("alone_time_sleepy", catalog),
        )

        // One-shot tickle_bounce stops ticking once elapsed >= 400ms!
        val oneShot = listOf(MirrorActiveClipInstance("tickle_bounce", startTimeMs = 0L))
        assertTrue(MirrorMotionPolicy.hasContinuousOrActiveMotion(oneShot, catalog, 160L, false))
        assertFalse(MirrorMotionPolicy.hasContinuousOrActiveMotion(oneShot, catalog, 400L, false))
        assertFalse(MirrorMotionPolicy.hasContinuousOrActiveMotion(oneShot, catalog, 160L, true))

        // Appearance matrix
        assertEquals(MirrorAppearance.LIGHT, MirrorMotionPolicy.resolveAppearance(false, false))
        assertEquals(MirrorAppearance.DARK, MirrorMotionPolicy.resolveAppearance(true, false))
        assertEquals(
            MirrorAppearance.INCREASED_CONTRAST_LIGHT,
            MirrorMotionPolicy.resolveAppearance(false, true),
        )
        assertEquals(
            MirrorAppearance.INCREASED_CONTRAST_DARK,
            MirrorMotionPolicy.resolveAppearance(true, true),
        )

        // Studio draft species switching keeps compatible wardrobe while dropping anatomy overrides
        val styledFox =
            MirrorIdentityDescriptor(
                revision = 1L,
                mode = MirrorIdentityMode.HYBRID,
                speciesId = "red_fox",
                parts =
                    mapOf(
                        "headwear" to "beret",
                        "glasses" to "glasses_round_wire",
                        "eyes" to "eyes_happy_arc",
                    ),
            )
        val switchedToOwl = switchDraftSpecies(styledFox, "barn_owl")
        assertEquals("barn_owl", switchedToOwl.speciesId)
        assertEquals("beret", switchedToOwl.parts["headwear"])
        assertEquals("glasses_round_wire", switchedToOwl.parts["glasses"])
        assertFalse("eyes" in switchedToOwl.parts)

        val hatRemoved = updateDraftSlot(switchedToOwl, "headwear", null)
        assertEquals(MirrorPolicy.REMOVED_PART_SENTINEL, hatRemoved.parts["headwear"])
    }

    @Test
    fun programmaticVisualProofPngsRenderAllSixAnimalsAndSevenRigFramesCleanly() {
        val defaultOut = File("build/reports/mirror-visual-proof")
        val targetDir = MirrorVisualProofRenderer.resolveOutputDir(defaultOut)
        val generated = MirrorVisualProofRenderer.generateBothProofPngs(targetDir)

        assertTrue(generated.speciesContactSheet.isFile)
        assertTrue(generated.animationRigStrip.isFile)
        assertTrue(generated.speciesContactSheet.length() > 50_000L)
        assertTrue(generated.animationRigStrip.length() > 50_000L)

        val contactImg = ImageIO.read(generated.speciesContactSheet)
        assertEquals(2880, contactImg.width)
        assertEquals(1920, contactImg.height)
        // Top-left margin is warm storybook paper #FAF6EF
        assertEquals(0xFFFAF6EF.toInt(), contactImg.getRGB(16, 16))

        // Verify each of the 6 animal portrait stages contains rich multi-color shaded vector
        // artwork!
        val cardW = 840
        val cardH = 760
        val gapX = 84
        val gapY = 56
        for (idx in 0 until 6) {
            val col = idx % 3
            val row = idx / 3
            val centerX = 96 + col * (cardW + gapX) + 348
            val centerY = 248 + row * (cardH + gapY) + 276
            val distinctColors = HashSet<Int>()
            for (dy in -140..140 step 14) {
                for (dx in -140..140 step 14) {
                    distinctColors.add(contactImg.getRGB(centerX + dx, centerY + dy))
                }
            }
            assertTrue(
                "Species card $idx should contain >= 16 distinct shaded vector colors, got ${distinctColors.size}",
                distinctColors.size >= 16,
            )
        }

        val stripImg = ImageIO.read(generated.animationRigStrip)
        assertEquals(2880, stripImg.width)
        assertEquals(1920, stripImg.height)
        assertEquals(0xFFFAF6EF.toInt(), stripImg.getRGB(16, 16))
        println("MIRROR_V2_STARTER_GZIP_BYTES=" + MirrorStarterAnimalPack.gzippedByteSize())
    }
}
