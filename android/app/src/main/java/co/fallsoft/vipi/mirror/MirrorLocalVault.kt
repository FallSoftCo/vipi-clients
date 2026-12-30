package co.fallsoft.vipi.mirror

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONException
import org.json.JSONObject

/** Result of exporting a SHA-256 content-addressed `.vipiavatarpack` gift envelope. */
data class ExportedMirrorGiftPack(
    val envelope: MirrorAvatarPackEnvelope,
    val canonicalJson: String,
    val packFile: File,
)

/**
 * App-private, no-backup local `Mirror` avatar vault (`Floor -1`).
 *
 * Persists the user's active [MirrorIdentityDescriptor], SHA-256-verified `.vipiavatarpack` gift /
 * community packs, gift sender provenance, and peer avatar revision cache exclusively under
 * `Context.noBackupFilesDir/mirror_vault_v1`, wired into [co.fallsoft.vipi.auth.AccountDeletion]
 * and account-switch erasure so zero files or preferences survive account deletion or sign-out.
 */
class MirrorLocalVault
internal constructor(
    internal val vaultRootDir: File,
    internal val giftExportCacheDir: File,
    private val speciesPicker: (List<String>) -> String = { roster -> pickRandomSpeciesId(roster) },
) {
    private val lock = Any()
    private val activeIdentityFile = File(vaultRootDir, ACTIVE_IDENTITY_FILE)
    private val peerIdentitiesFile = File(vaultRootDir, PEER_IDENTITIES_FILE)
    private val giftReceiptsFile = File(vaultRootDir, GIFT_RECEIPTS_FILE)
    private val packsDir = File(vaultRootDir, PACKS_SUBDIR)

    private val installedEnvelopes = LinkedHashMap<String, MirrorAvatarPackEnvelope>()
    private val _stateFlow = MutableStateFlow(MirrorLocalVaultState())
    val stateFlow: StateFlow<MirrorLocalVaultState> = _stateFlow.asStateFlow()

    init {
        reloadFromDisk()
    }

    val currentState: MirrorLocalVaultState
        get() = _stateFlow.value

    /**
     * Returns the SHA-256-verified unified `36 × 38` zero-stroke
     * [MirrorV3CatalogCodec.CORE_PACK_V3] catalog merged with all verified installed
     * `.vipiavatarpack` gift packs.
     */
    fun currentCatalog(): MirrorCatalog =
        synchronized(lock) {
            var merged = MirrorV3CatalogCodec.CORE_PACK_V3
            for (pack in installedEnvelopes.values) {
                merged = merged.mergingPack(pack)
            }
            merged
        }

    /**
     * Returns the user's saved [MirrorIdentityDescriptor], or picks a random character from the
     * full roster and persists it immediately so it stays consistent across launches.
     */
    fun loadOrDefaultIdentity(): MirrorIdentityDescriptor =
        _stateFlow.value.activeIdentity
            ?: synchronized(lock) {
                _stateFlow.value.activeIdentity
                    ?: run {
                        val roster = fullCharacterRoster()
                        val pickedSpecies =
                            speciesPicker(roster).takeIf { it in roster }
                                ?: pickRandomSpeciesId(roster)
                        val assigned = defaultStarterIdentity(speciesId = pickedSpecies)
                        val encoded = MirrorPackCodec.encodeIdentityJson(assigned)
                        val roundTrip = MirrorPackCodec.decodeIdentityJson(encoded)
                        val verified =
                            requireNotNull(roundTrip.identity) {
                                "Invalid starter MirrorIdentityDescriptor: ${roundTrip.errorReason}"
                            }
                        writeTextAtomically(activeIdentityFile, encoded)
                        _stateFlow.value = _stateFlow.value.copy(activeIdentity = verified)
                        verified
                    }
            }

    /**
     * Atomically validates and saves [identity] into `noBackupFilesDir/mirror_vault_v1`, ensuring
     * revisions advance monotonically.
     */
    fun saveActiveIdentity(identity: MirrorIdentityDescriptor): MirrorIdentityDescriptor =
        synchronized(lock) {
            val prevRev = _stateFlow.value.activeIdentity?.revision ?: 0L
            val nextRev = maxOf(prevRev + 1L, identity.revision, 1L)
            val normalized =
                identity.copy(
                    version = MirrorPolicy.SCHEMA_VERSION,
                    revision = nextRev,
                )
            val encoded = MirrorPackCodec.encodeIdentityJson(normalized)
            val roundTrip = MirrorPackCodec.decodeIdentityJson(encoded)
            val verified =
                requireNotNull(roundTrip.identity) {
                    "Invalid MirrorIdentityDescriptor: ${roundTrip.errorReason}"
                }
            writeTextAtomically(activeIdentityFile, encoded)
            _stateFlow.value = _stateFlow.value.copy(activeIdentity = verified)
            verified
        }

    /**
     * Verifies [rawPackJson] against `MirrorPackCodec.validateAndDecodePackJson` (including SHA-256
     * `vpack1:` pack hash, `vp1:` part hashes, path sandbox, and bone cycle/depth limits) before
     * atomically persisting it in the local vault.
     */
    fun installAvatarPack(
        rawPackJson: String,
        senderPeerId: String? = null,
        isTrustedSender: Boolean = true,
    ): MirrorPackValidationResult =
        synchronized(lock) {
            val validation =
                MirrorPackCodec.validateAndDecodePackJson(
                    rawJson = rawPackJson,
                    isTrustedSender = isTrustedSender,
                )
            val envelope = validation.envelope
            if (!validation.valid || envelope == null) {
                return validation
            }
            val canonical = MirrorPackCodec.encodePackJson(envelope)
            val packFileName = packIdToSafeFileName(envelope.packId)
            writeTextAtomically(File(packsDir, packFileName), canonical)

            installedEnvelopes[envelope.packId] = envelope
            val nextCustomParts = LinkedHashMap(_stateFlow.value.customPartsById)
            for (part in envelope.parts) {
                nextCustomParts[part.partId] = part
            }
            val nextInstalledIds = LinkedHashSet(_stateFlow.value.installedPackIds)
            nextInstalledIds.add(envelope.packId)

            val nextGiftSenders = LinkedHashMap(_stateFlow.value.giftSenderByPackId)
            val cleanSender = senderPeerId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanSender != null) {
                nextGiftSenders[envelope.packId] = cleanSender
                persistStringMapAtomically(giftReceiptsFile, nextGiftSenders)
            }

            _stateFlow.value =
                _stateFlow.value.copy(
                    customPartsById = nextCustomParts,
                    installedPackIds = nextInstalledIds,
                    giftSenderByPackId = nextGiftSenders,
                )
            return validation
        }

    /** Installs a verified gift pack AND equips its [MirrorAvatarPackEnvelope.giftedIdentity]. */
    fun wearAvatarGiftPack(
        rawPackJson: String,
        senderPeerId: String? = null,
        isTrustedSender: Boolean = true,
    ): MirrorPackValidationResult =
        synchronized(lock) {
            val res = installAvatarPack(rawPackJson, senderPeerId, isTrustedSender)
            val env = res.envelope
            if (!res.valid || env == null) return res
            val targetIdentity =
                when {
                    env.giftedIdentity != null -> env.giftedIdentity
                    env.parts.size == 1 -> {
                        val part = env.parts.first()
                        val base = loadOrDefaultIdentity()
                        base.copy(parts = base.parts + (part.slot to part.partId))
                    }
                    else -> null
                }
            if (targetIdentity != null) {
                saveActiveIdentity(targetIdentity)
            }
            res
        }

    /**
     * Packages [identity] (plus any equipped custom `vp1:` parts in this vault) into a SHA-256
     * content-addressed `.vipiavatarpack` (`vipi-avatar-pack-v1`) ready for 1-tap E2EE friend
     * gifting or `Try On`.
     */
    fun exportFullAvatarGiftPack(
        identity: MirrorIdentityDescriptor,
        title: String,
        authorLabel: String? = null,
        previewClipId: String = "wave_hi",
        createdAtMs: Long = System.currentTimeMillis(),
    ): ExportedMirrorGiftPack =
        synchronized(lock) {
            val customById = _stateFlow.value.customPartsById
            val bundledParts =
                identity.parts.values
                    .distinct()
                    .mapNotNull { partId -> customById[partId] }
                    .map { part ->
                        if (part.partId.startsWith("vp1:")) {
                            part
                        } else {
                            part.copy(partId = MirrorPackCodec.computeContentAddressedPartId(part))
                        }
                    }

            val cleanTitle = title.trim().ifEmpty { "Mirror Character Gift" }.take(80)
            val cleanAuthor = authorLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(64)
            val giftIdentity =
                identity.copy(
                    version = MirrorPolicy.SCHEMA_VERSION,
                    revision = maxOf(identity.revision, 1L),
                )
            val unsigned =
                MirrorAvatarPackEnvelope(
                    format = MirrorPolicy.PACK_FORMAT_ID,
                    schemaVersion = MirrorPolicy.SCHEMA_VERSION,
                    packId = "vpack1:pending",
                    kind = MirrorPackKind.FULL_AVATAR_GIFT,
                    title = cleanTitle,
                    authorLabel = cleanAuthor,
                    createdAtMs = createdAtMs.coerceAtLeast(0L),
                    parts = bundledParts,
                    giftedIdentity = giftIdentity,
                    previewClipId = previewClipId,
                )
            val computedPackId = MirrorPackCodec.computeContentAddressedPackId(unsigned)
            val signed = unsigned.copy(packId = computedPackId)
            val canonicalJson = MirrorPackCodec.encodePackJson(signed)
            val verify = MirrorPackCodec.validateAndDecodePackJson(canonicalJson)
            val verifiedEnv = verify.envelope
            check(verify.valid && verifiedEnv != null) {
                "Exported gift pack failed self-verification: ${verify.errorReason}"
            }

            if (!giftExportCacheDir.exists()) giftExportCacheDir.mkdirs()
            val shortHash = computedPackId.removePrefix("vpack1:").take(16)
            val outFile =
                File(
                    giftExportCacheDir,
                    "mirror-gift-$shortHash${MirrorPolicy.PACK_FILE_EXTENSION}",
                )
            writeTextAtomically(outFile, canonicalJson)
            ExportedMirrorGiftPack(
                envelope = verifiedEnv,
                canonicalJson = canonicalJson,
                packFile = outFile,
            )
        }

    /**
     * Caches a peer's incoming compact [MirrorIdentityDescriptor] if and only if its revision is
     * strictly newer than any cached revision (`MirrorPackCodec.shouldAcceptIdentityUpdate`).
     */
    fun cachePeerIdentity(
        peerId: String,
        rawIdentityJson: String,
    ): MirrorIdentityUpdateDecision =
        synchronized(lock) {
            val cleanPeer = peerId.trim()
            if (cleanPeer.isEmpty()) {
                return MirrorIdentityUpdateDecision(false, "empty_peer_id")
            }
            val decoded = MirrorPackCodec.decodeIdentityJson(rawIdentityJson)
            val incoming =
                decoded.identity
                    ?: return MirrorIdentityUpdateDecision(
                        false,
                        decoded.errorReason ?: "malformed_json",
                    )
            val current = _stateFlow.value.peerIdentities[cleanPeer]
            val decision = MirrorPackCodec.shouldAcceptIdentityUpdate(current, incoming)
            if (!decision.accepted) return decision

            val nextPeers = LinkedHashMap(_stateFlow.value.peerIdentities)
            nextPeers[cleanPeer] = incoming
            persistPeerIdentitiesAtomically(nextPeers)
            _stateFlow.value = _stateFlow.value.copy(peerIdentities = nextPeers)
            return decision
        }

    /**
     * Reloads vault files from disk, strictly re-verifying every `.vipiavatarpack` SHA-256 digest
     * and quarantining/deleting any tampered or corrupt file so unverified geometry never loads.
     */
    fun reloadFromDisk() =
        synchronized(lock) {
            installedEnvelopes.clear()
            val active = readActiveIdentityFromDisk()
            val peers = readPeerIdentitiesFromDisk()
            val rawReceipts = readStringMapFromDisk(giftReceiptsFile)

            val customParts = LinkedHashMap<String, MirrorPartDefinition>()
            val installedIds = LinkedHashSet<String>()
            if (packsDir.isDirectory) {
                val files =
                    packsDir
                        .listFiles()
                        ?.filter { it.isFile && it.name.endsWith(MirrorPolicy.PACK_FILE_EXTENSION) }
                        ?.sortedBy { it.name }
                        .orEmpty()
                for (file in files) {
                    val raw = runCatchingReadText(file) ?: continue
                    val res = MirrorPackCodec.validateAndDecodePackJson(raw, isTrustedSender = true)
                    val env = res.envelope
                    val expectedName = env?.let { packIdToSafeFileName(it.packId) }
                    if (!res.valid || env == null || file.name != expectedName) {
                        // Tampered or filename-spoofed pack on disk — quarantine immediately.
                        file.delete()
                        continue
                    }
                    installedEnvelopes[env.packId] = env
                    installedIds.add(env.packId)
                    for (p in env.parts) {
                        customParts[p.partId] = p
                    }
                }
            }
            val validReceipts =
                LinkedHashMap<String, String>().apply {
                    for ((packId, sender) in rawReceipts) {
                        if (packId in installedIds && sender.isNotBlank()) {
                            put(packId, sender)
                        }
                    }
                }
            _stateFlow.value =
                MirrorLocalVaultState(
                    activeIdentity = active,
                    peerIdentities = peers,
                    customPartsById = customParts,
                    installedPackIds = installedIds,
                    giftSenderByPackId = validReceipts,
                )
        }

    /**
     * Executes deterministic local erasure for [trigger] (`ACCOUNT_DELETION`, `SIGN_OUT`,
     * `DEVICE_REPLACEMENT`, or selective `PEER_BLOCKED_OR_REMOVED`).
     */
    fun eraseForTrigger(
        trigger: MirrorErasureTrigger,
        peerId: String? = null,
    ): MirrorErasureResult =
        synchronized(lock) {
            val result =
                MirrorPackCodec.eraseLocalMirrorState(
                    state = _stateFlow.value,
                    trigger = trigger,
                    peerId = peerId,
                )
            when (trigger) {
                MirrorErasureTrigger.ACCOUNT_DELETION,
                MirrorErasureTrigger.SIGN_OUT,
                MirrorErasureTrigger.DEVICE_REPLACEMENT -> {
                    installedEnvelopes.clear()
                    if (vaultRootDir.exists()) vaultRootDir.deleteRecursively()
                    if (giftExportCacheDir.exists()) giftExportCacheDir.deleteRecursively()
                    _stateFlow.value = MirrorLocalVaultState()
                }
                MirrorErasureTrigger.PEER_BLOCKED_OR_REMOVED -> {
                    val removedPackIds =
                        _stateFlow.value.installedPackIds - result.remainingState.installedPackIds
                    for (packId in removedPackIds) {
                        installedEnvelopes.remove(packId)
                        File(packsDir, packIdToSafeFileName(packId)).delete()
                    }
                    val remainingParts = LinkedHashMap<String, MirrorPartDefinition>()
                    for (env in installedEnvelopes.values) {
                        for (part in env.parts) remainingParts[part.partId] = part
                    }
                    persistPeerIdentitiesAtomically(result.remainingState.peerIdentities)
                    persistStringMapAtomically(
                        giftReceiptsFile,
                        result.remainingState.giftSenderByPackId,
                    )
                    _stateFlow.value = result.remainingState.copy(customPartsById = remainingParts)
                }
            }
            result
        }

    private fun readActiveIdentityFromDisk(): MirrorIdentityDescriptor? {
        val raw = runCatchingReadText(activeIdentityFile) ?: return null
        val decoded = MirrorPackCodec.decodeIdentityJson(raw)
        if (decoded.identity == null) {
            activeIdentityFile.delete()
        }
        return decoded.identity
    }

    private fun readPeerIdentitiesFromDisk(): Map<String, MirrorIdentityDescriptor> {
        val rawMap = readStringMapFromDisk(peerIdentitiesFile)
        val out = LinkedHashMap<String, MirrorIdentityDescriptor>()
        for ((peerId, encoded) in rawMap) {
            val decoded = MirrorPackCodec.decodeIdentityJson(encoded).identity ?: continue
            if (peerId.isNotBlank()) out[peerId] = decoded
        }
        return out
    }

    private fun persistPeerIdentitiesAtomically(peers: Map<String, MirrorIdentityDescriptor>) {
        if (peers.isEmpty()) {
            peerIdentitiesFile.delete()
            return
        }
        val map = LinkedHashMap<String, String>()
        for ((peerId, descriptor) in peers) {
            map[peerId] = MirrorPackCodec.encodeIdentityJson(descriptor)
        }
        persistStringMapAtomically(peerIdentitiesFile, map)
    }

    private fun readStringMapFromDisk(file: File): Map<String, String> {
        val raw = runCatchingReadText(file) ?: return emptyMap()
        val json =
            try {
                JSONObject(raw)
            } catch (_: JSONException) {
                return emptyMap()
            }
        val out = LinkedHashMap<String, String>()
        val keys = ArrayList<String>()
        val iter = json.keys()
        while (iter.hasNext()) keys.add(iter.next())
        for (k in keys.sorted()) {
            if (!json.isNull(k)) {
                out[k] = json.optString(k, "")
            }
        }
        return out
    }

    private fun persistStringMapAtomically(file: File, values: Map<String, String>) {
        if (values.isEmpty()) {
            file.delete()
            return
        }
        val json = JSONObject()
        for (k in values.keys.sorted()) {
            json.put(k, values[k])
        }
        writeTextAtomically(file, json.toString())
    }

    private fun packIdToSafeFileName(packId: String): String {
        val hex = packId.removePrefix("vpack1:").lowercase()
        val safeHex = hex.filter { it in '0'..'9' || it in 'a'..'f' }
        require(safeHex.length == 64) { "Invalid SHA-256 packId: $packId" }
        return "$safeHex${MirrorPolicy.PACK_FILE_EXTENSION}"
    }

    private fun runCatchingReadText(file: File): String? {
        if (!file.isFile) return null
        return try {
            file.readText(Charsets.UTF_8)
        } catch (_: IOException) {
            null
        }
    }

    private fun writeTextAtomically(target: File, utf8Content: String) {
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Unable to create Mirror vault directory: ${parent.path}")
        }
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeText(utf8Content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        const val VAULT_DIR_NAME = "mirror_vault_v1"
        const val GIFT_EXPORT_CACHE_DIR_NAME = "mirror_gifts"
        internal const val ACTIVE_IDENTITY_FILE = "mirror-active-identity-v1.json"
        internal const val PEER_IDENTITIES_FILE = "mirror-peer-avatar-cache-v1.json"
        internal const val GIFT_RECEIPTS_FILE = "mirror-gift-receipts-v1.json"
        internal const val PACKS_SUBDIR = "packs"

        @Volatile private var sharedInstance: MirrorLocalVault? = null

        fun fullCharacterRoster(): List<String> =
            MirrorV3CatalogCodec.CORE_PACK_V3.species.keys.sorted().ifEmpty {
                MirrorStarterAnimalPack.CATALOG.species.keys.sorted()
            }

        fun pickRandomSpeciesId(
            roster: List<String> = fullCharacterRoster(),
            random: kotlin.random.Random = kotlin.random.Random.Default,
        ): String {
            if (roster.isEmpty()) return "red_fox"
            return roster[random.nextInt(roster.size)]
        }

        fun defaultStarterIdentity(
            speciesId: String = pickRandomSpeciesId()
        ): MirrorIdentityDescriptor =
            MirrorIdentityDescriptor(
                version = MirrorPolicy.SCHEMA_VERSION,
                revision = 1L,
                mode = MirrorIdentityMode.HYBRID,
                speciesId = speciesId,
            )

        fun createForDirectory(
            vaultRootDir: File,
            giftExportCacheDir: File,
            speciesPicker: (List<String>) -> String = { roster -> pickRandomSpeciesId(roster) },
        ): MirrorLocalVault =
            MirrorLocalVault(
                vaultRootDir = vaultRootDir,
                giftExportCacheDir = giftExportCacheDir,
                speciesPicker = speciesPicker,
            )

        fun instance(context: Context): MirrorLocalVault =
            sharedInstance
                ?: synchronized(this) {
                    sharedInstance
                        ?: run {
                            val app = context.applicationContext
                            MirrorLocalVault(
                                    vaultRootDir = File(app.noBackupFilesDir, VAULT_DIR_NAME),
                                    giftExportCacheDir =
                                        File(app.cacheDir, GIFT_EXPORT_CACHE_DIR_NAME),
                                )
                                .also { sharedInstance = it }
                        }
                }

        /** Wipes all Mirror local files and memory state on `AccountDeletion.eraseLocal`. */
        fun clearForAccountDeletion(context: Context): MirrorErasureResult =
            wipeSingletonAndDisk(context, MirrorErasureTrigger.ACCOUNT_DELETION)

        /** Wipes all Mirror local files and memory state on sign-out or account switch. */
        fun clearForAccountSwitch(context: Context): MirrorErasureResult =
            wipeSingletonAndDisk(context, MirrorErasureTrigger.SIGN_OUT)

        private fun wipeSingletonAndDisk(
            context: Context,
            trigger: MirrorErasureTrigger,
        ): MirrorErasureResult {
            val app = context.applicationContext
            val active = synchronized(this) { sharedInstance }
            val result =
                if (active != null) {
                    active.eraseForTrigger(trigger)
                } else {
                    File(app.noBackupFilesDir, VAULT_DIR_NAME).deleteRecursively()
                    File(app.cacheDir, GIFT_EXPORT_CACHE_DIR_NAME).deleteRecursively()
                    MirrorPackCodec.eraseLocalMirrorState(MirrorLocalVaultState(), trigger)
                }
            synchronized(this) { sharedInstance = null }
            return result
        }
    }
}
