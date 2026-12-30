package co.fallsoft.vipi.app

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.GuestAttestation
import co.fallsoft.vipi.auth.GuestClaimOutcome
import co.fallsoft.vipi.auth.GuestOrigin
import co.fallsoft.vipi.auth.GuestSessionRecord
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.auth.GuestStartOutcome
import co.fallsoft.vipi.auth.GuestStartRequestKind
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.SignInProvider
import co.fallsoft.vipi.auth.resolveGuestStartRequest
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.transport.CellRoutingStore
import co.fallsoft.vipi.transport.DeliverySessions
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiErrorContext
import co.fallsoft.vipi.transport.VipiErrorCopy
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Result of attempting to resolve a `409 account_already_exists` collision. */
internal data class CollisionFollowUpLaunch(
    val provider: SignInProvider,
    val forceFreshPrompt: Boolean,
    val loginHint: String?,
)

/**
 * Guarantees `"Use another email"` enforces `max_age=0` AND cleared `login_hint` (`KB-AND-A15b.1`).
 */
internal fun collisionUseAnotherEmailLaunch(): CollisionFollowUpLaunch =
    CollisionFollowUpLaunch(
        provider = SignInProvider.EMAIL,
        forceFreshPrompt = true,
        loginHint = null,
    )

internal fun wireGuestClaimHandler(model: VipiModel) {
    model.authentication.guestClaimHandler = { workOsResult, workOsUser, authority ->
        handleWorkOsSessionForGuestClaim(model, workOsResult, workOsUser, authority)
    }
}

internal suspend fun startGuestSessionFlow(
    model: VipiModel,
    forceOrganic: Boolean = false,
): GuestStartOutcome {
    if (model.guestStarting || model.deletion.active) {
        return GuestStartOutcome.Failed("busy", 0)
    }
    val requestKind =
        if (forceOrganic) GuestStartRequestKind.Organic
        else resolveGuestStartRequest(model.pendingInvitation, model.invitationUsername)
    if (requestKind is GuestStartRequestKind.GroupInviteRequiresSignIn) {
        model.guestNotice =
            model
                .getApplication<android.app.Application>()
                .getString(R.string.guest_group_invite_sign_in_notice)
        model.showGuestClaimSheet = true
        return GuestStartOutcome.GroupRequiresFullSignIn
    }
    model.guestStarting = true
    model.guestNotice = null
    model.guestInviteUnavailableCode = null
    model.guestAwaitingInviter = false
    return try {
        val app = model.getApplication<android.app.Application>().applicationContext
        val device = GuestSessionStore.generateDeviceCredential()
        val api = model.authentication.guestSessionApi
        val attestation =
            GuestAttestation.fetch(
                context = app,
                deviceId = device.id,
                baseUrl = api.activeBaseUrl(),
                http = api.httpClient,
            )
        val outcome =
            api.createSession(
                requestKind = requestKind,
                device = device,
                attestationToken = attestation?.token,
                attestationProvider = attestation?.provider,
                attestationChallengeId = attestation?.challengeId,
            )
        when (outcome) {
            is GuestStartOutcome.Started -> {
                withContext(Dispatchers.IO) {
                    seedGuestVaultAndProfileCache(
                        context = app,
                        records = model.authentication.records,
                        record = outcome.record,
                        peerProfileJson = outcome.peerProfileJson,
                    )
                }
                model.pendingGuestInitialPeer = outcome.record.allowedPeerId
                if (outcome.record.origin == GuestOrigin.INVITE) {
                    model.persistPendingInvitation(null)
                    model.clearInvitationUsername()
                }
                model.promptAddDeveloperAfterClaim = false
                model.authentication.activateGuestSession(outcome.record)
            }
            GuestStartOutcome.AwaitingInviter -> {
                model.guestAwaitingInviter = true
            }
            is GuestStartOutcome.InviteUnavailable -> {
                model.guestInviteUnavailableCode = outcome.code
            }
            GuestStartOutcome.GroupRequiresFullSignIn -> {
                model.showGuestClaimSheet = true
            }
            is GuestStartOutcome.Failed -> {
                val app = model.getApplication<android.app.Application>().applicationContext
                model.guestNotice =
                    VipiErrorCopy.message(
                        app,
                        ServiceFailure(outcome.status, outcome.code),
                        VipiErrorContext.AUTH,
                    ) ?: app.getString(R.string.guest_error_unavailable)
            }
        }
        outcome
    } catch (cancelled: CancellationException) {
        throw cancelled
    } finally {
        model.guestStarting = false
    }
}

internal suspend fun claimGuestWithFreshToken(
    authentication: Authentication,
    guestRecord: GuestSessionRecord,
    workOsAccessToken: String,
    workOsResult: JSONObject,
    workOsUserId: String,
    authority: IdentityAuthority,
    displayName: String? = null,
    username: String? = null,
): GuestClaimOutcome {
    val freshToken =
        try {
            authentication.accessToken(guestRecord.subject)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Authentication.GuestExpired) {
            return GuestClaimOutcome.Expired
        } catch (_: Authentication.SignInRequired) {
            return GuestClaimOutcome.Expired
        } catch (failure: Authentication.ExchangeFailure) {
            return GuestClaimOutcome.Failed("service_unavailable", failure.status)
        }
    val activeRecord =
        (GuestSessionStore.load(authentication.records) ?: guestRecord).copy(
            accessToken = freshToken
        )
    val firstOutcome =
        authentication.guestSessionApi.claimAccount(
            record = activeRecord,
            workOsAccessToken = workOsAccessToken,
            workOsResult = workOsResult,
            workOsUserId = workOsUserId,
            authority = authority,
            displayName = displayName,
            username = username,
        )
    if (
        firstOutcome !is GuestClaimOutcome.Failed ||
            firstOutcome.status != 401 ||
            firstOutcome.code != "sign_in_required"
    ) {
        return firstOutcome
    }
    val retriedToken =
        try {
            authentication.accessToken(guestRecord.subject, rejected = activeRecord.accessToken)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Authentication.GuestExpired) {
            return GuestClaimOutcome.Expired
        } catch (_: Authentication.SignInRequired) {
            return GuestClaimOutcome.Expired
        } catch (failure: Authentication.ExchangeFailure) {
            return GuestClaimOutcome.Failed("service_unavailable", failure.status)
        }
    val retriedRecord =
        (GuestSessionStore.load(authentication.records) ?: activeRecord).copy(
            accessToken = retriedToken
        )
    return authentication.guestSessionApi.claimAccount(
        record = retriedRecord,
        workOsAccessToken = workOsAccessToken,
        workOsResult = workOsResult,
        workOsUserId = workOsUserId,
        authority = authority,
        displayName = displayName,
        username = username,
    )
}

internal fun detachAndCloseChatForGuestTransition(model: VipiModel) {
    model.chat?.let { active ->
        active.onPushRegistrationRetired = null
        active.onVaultOpened = null
        active.onGuestExpired = null
        active.onGuestCapReached = null
        active.onGuestClaimRequested = null
        DeliverySessions.delete(active)
    }
    model.setChatForGuestTransition(null)
}

internal fun applyGuestClaimAlreadyExistsState(
    setCollision: (co.fallsoft.vipi.auth.GuestClaimCollision) -> Unit,
    setInitialStep: (MagicAuthStep) -> Unit,
    setShowSheet: (Boolean) -> Unit,
    collision: co.fallsoft.vipi.auth.GuestClaimCollision,
) {
    setCollision(collision)
    setInitialStep(MagicAuthStep.EMAIL)
    setShowSheet(true)
}

internal fun applyGuestClaimAlreadyExistsState(
    model: VipiModel,
    collision: co.fallsoft.vipi.auth.GuestClaimCollision,
) {
    applyGuestClaimAlreadyExistsState(
        setCollision = { model.pendingClaimCollision = it },
        setInitialStep = { model.guestClaimInitialStep = it },
        setShowSheet = { model.showGuestClaimSheet = it },
        collision = collision,
    )
}

internal suspend fun handleWorkOsSessionForGuestClaim(
    model: VipiModel,
    workOsResult: JSONObject,
    workOsUser: String,
    authority: IdentityAuthority,
): Boolean {
    val guestRecord =
        GuestSessionStore.load(model.authentication.records)
            ?: run {
                model.authentication.guestExpired = true
                model.authentication.error =
                    model
                        .getApplication<android.app.Application>()
                        .getString(R.string.guest_error_expired)
                return false
            }
    val workOsAccessToken = workOsResult.optString("access_token", "")
    if (workOsAccessToken.isBlank()) {
        model.authentication.error =
            model.getApplication<android.app.Application>().getString(R.string.auth_verify_failed)
        return false
    }
    val suggestedName =
        model.authentication.suggestedDisplayName
            ?: Authentication.extractSuggestedDisplayName(workOsResult)
    val outcome =
        claimGuestWithFreshToken(
            authentication = model.authentication,
            guestRecord = guestRecord,
            workOsAccessToken = workOsAccessToken,
            workOsResult = workOsResult,
            workOsUserId = workOsUser,
            authority = authority,
            displayName = suggestedName,
        )
    return when (outcome) {
        is GuestClaimOutcome.Claimed -> {
            val nextRecord = model.authentication.sessionRecord(workOsResult, workOsUser, authority)
            val app = model.getApplication<android.app.Application>().applicationContext
            withContext(Dispatchers.IO) {
                val nextProfileHash = sha256HexGuest(workOsUser)
                PrivateRecords(app).write("profile-$nextProfileHash", outcome.profileJson)
            }
            val preservePeer =
                if (model.screen == Screen.CONVERSATION) {
                    model.selectedPeer ?: guestRecord.allowedPeerId
                } else {
                    guestRecord.allowedPeerId
                }
            model.pendingClaimPreservePeer = preservePeer
            model.promptAddDeveloperAfterClaim = outcome.result.promptAddDeveloper
            model.pendingClaimCollision = null
            model.showGuestClaimSheet = false
            // Close the guest ChatSession and its MessageVault handle before committing the
            // claimed WorkOS session so activateChats() reopens the same vault cleanly.
            detachAndCloseChatForGuestTransition(model)
            model.authentication.commitClaimedGuestSession(
                workOsUser = workOsUser,
                nextRecord = nextRecord,
                guestSubject = guestRecord.subject,
            )
            true
        }
        is GuestClaimOutcome.AlreadyExists -> {
            applyGuestClaimAlreadyExistsState(model, outcome.collision)
            false
        }
        GuestClaimOutcome.Expired -> {
            model.authentication.guestExpired = true
            model.showGuestClaimSheet = false
            model.authentication.error =
                model
                    .getApplication<android.app.Application>()
                    .getString(R.string.guest_error_expired)
            false
        }
        is GuestClaimOutcome.Failed -> {
            val app = model.getApplication<android.app.Application>().applicationContext
            model.authentication.error =
                VipiErrorCopy.message(
                    app,
                    ServiceFailure(outcome.status, outcome.code),
                    VipiErrorContext.AUTH,
                ) ?: app.getString(R.string.auth_verify_failed)
            false
        }
    }
}

internal suspend fun resolveGuestCollisionUseExisting(model: VipiModel) {
    val collision = model.pendingClaimCollision ?: return
    val guestRecord = GuestSessionStore.load(model.authentication.records)
    val guestSubject = guestRecord?.subject ?: model.authentication.userID.orEmpty()
    model.pendingClaimCollision = null
    model.promptAddDeveloperAfterClaim = false
    model.pendingClaimPreservePeer = null
    model.pendingGuestInitialPeer = null
    model.chat?.immersionQuota?.wipeForErasure(co.fallsoft.vipi.quota.QuotaErasureTrigger.SIGN_OUT)
    detachAndCloseChatForGuestTransition(model)
    model.clearAccountUiState(guestSubject)
    val app = model.getApplication<android.app.Application>().applicationContext
    if (guestRecord != null) {
        withContext(Dispatchers.IO) {
            eraseLocalGuestVault(app, guestRecord.userId, guestRecord.subject)
        }
    }
    val nextRecord =
        model.authentication.sessionRecord(
            collision.workOsResult,
            collision.workOsUserId,
            collision.authority,
        )
    model.authentication.commitExistingAccountOverGuest(
        workOsUser = collision.workOsUserId,
        nextRecord = nextRecord,
        guestSubject = guestSubject,
    )
    collision.homePublicUrl?.let { validated ->
        CellRoutingStore.save(model.authentication.records, validated)
    }
    model.navigate(Screen.HOME)
}

internal fun applyGuestCollisionUseAnotherEmailState(
    authentication: Authentication,
    clearCollision: () -> Unit,
    openNativeEmailClaimSheet: () -> Unit,
) {
    clearCollision()
    authentication.clearPendingClaimAuthState()
    openNativeEmailClaimSheet()
}

internal fun resolveGuestCollisionUseAnotherEmail(model: VipiModel) {
    applyGuestCollisionUseAnotherEmailState(
        authentication = model.authentication,
        clearCollision = { model.pendingClaimCollision = null },
        openNativeEmailClaimSheet = {
            model.guestClaimInitialStep = MagicAuthStep.EMAIL
            model.showGuestClaimSheet = true
        },
    )
}

internal suspend fun startFreshAfterGuestExpired(model: VipiModel, openSignIn: Boolean = false) {
    val guestRecord = GuestSessionStore.load(model.authentication.records)
    val guestSubject = guestRecord?.subject ?: model.authentication.userID
    model.chat?.let { active ->
        active.onPushRegistrationRetired = null
        active.onVaultOpened = null
        active.onGuestExpired = null
        active.onGuestCapReached = null
        active.onGuestClaimRequested = null
        active.immersionQuota.wipeForErasure(co.fallsoft.vipi.quota.QuotaErasureTrigger.SIGN_OUT)
        DeliverySessions.delete(active)
    }
    model.setChatForGuestTransition(null)
    model.clearAccountUiState(guestSubject)
    val app = model.getApplication<android.app.Application>().applicationContext
    if (guestRecord != null) {
        withContext(Dispatchers.IO) {
            eraseLocalGuestVault(app, guestRecord.userId, guestRecord.subject)
        }
    }
    model.authentication.signOutLocally()
    model.navigate(Screen.WELCOME)
    if (openSignIn) {
        model.showGuestClaimSheet = true
    }
}

internal fun seedGuestVaultAndProfileCache(
    context: Context,
    records: PrivateRecords,
    record: GuestSessionRecord,
    peerProfileJson: JSONObject,
) {
    val ownProfileJson = record.ownProfileJson()
    records.write("profile-${sha256HexGuest(record.subject)}", ownProfileJson)
    val vault = MessageVault(context, record.userId)
    try {
        val peer = ChatProfile.parse(peerProfileJson)
        val peerIdText = peer.id.toString()
        vault.transaction {
            vault.put(
                "local",
                "service-device",
                JSONObject()
                    .put("id", record.deviceId.toString())
                    .put("secret", record.deviceSecret)
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "local",
                "registered-device",
                record.deviceId.toString().toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "contact",
                peerIdText,
                peer.json().toString().toByteArray(Charsets.UTF_8),
            )
            MessageRequests.markAcceptedInTransaction(vault, peer.id)
            if (vault.get("thread", peerIdText) == null) {
                vault.put("invited-thread", peerIdText, byteArrayOf(1))
            }
        }
    } finally {
        vault.close()
    }
}

internal fun eraseLocalGuestVault(context: Context, accountId: UUID, guestSubject: String) {
    runCatching {
        AccountDeletion.deleteLocalMediaDirectories(
            context.noBackupFilesDir,
            context.cacheDir,
            accountId,
        )
    }
    runCatching {
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
            deleteEntry("co.fallsoft.vipi.messages.$accountId")
        }
    }
    val folder = File(context.noBackupFilesDir, "messages/$accountId")
    runCatching { if (folder.exists()) folder.deleteRecursively() }
    val records = PrivateRecords(context)
    runCatching { records.remove("profile-${sha256HexGuest(guestSubject)}") }
    GuestSessionStore.remove(records)
}

private fun sha256HexGuest(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(
        ""
    ) {
        "%02x".format(it)
    }

@Composable
internal fun VipiGuestDialogs(model: VipiModel) {
    val scope = rememberCoroutineScope()
    val isGuest = model.authentication.isGuest
    LaunchedEffect(isGuest) {
        if (!isGuest && model.showGuestClaimSheet && model.authentication.userID != null) {
            model.showGuestClaimSheet = false
        }
    }
    if (model.showGuestClaimSheet) {
        MamboAccountSheet(
            model = model,
            signIn = !isGuest,
            saveGuestAccount = isGuest,
            initialStep = model.guestClaimInitialStep,
            onDismiss = {
                model.showGuestClaimSheet = false
                model.guestClaimInitialStep = MagicAuthStep.CHOOSER
                model.guestNotice = null
                if (model.pendingClaimCollision != null) {
                    model.pendingClaimCollision = null
                    model.authentication.clearPendingClaimAuthState()
                }
            },
            onContinueWithoutAccount = {
                model.showGuestClaimSheet = false
                model.guestClaimInitialStep = MagicAuthStep.CHOOSER
                model.guestNotice = null
                if (model.pendingClaimCollision != null) {
                    model.pendingClaimCollision = null
                    model.authentication.clearPendingClaimAuthState()
                }
            },
        )
    }
    model.guestInviteUnavailableCode?.let {
        AlertDialog(
            onDismissRequest = { model.guestInviteUnavailableCode = null },
            title = { Text(stringResource(R.string.guest_invite_unavailable_title)) },
            text = {
                co.fallsoft.vipi.ui.VipiBrandText(
                    stringResource(R.string.guest_invite_unavailable_body)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        model.guestInviteUnavailableCode = null
                        model.persistPendingInvitation(null)
                        model.clearInvitationUsername()
                        scope.launch { startGuestSessionFlow(model, forceOrganic = true) }
                    },
                    modifier = Modifier.testTag("guest-invite-unavailable-developer"),
                ) {
                    Text(stringResource(R.string.guest_try_with_developer))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        model.guestInviteUnavailableCode = null
                        model.persistPendingInvitation(null)
                        model.clearInvitationUsername()
                        model.showGuestClaimSheet = true
                    },
                    modifier = Modifier.testTag("guest-invite-unavailable-sign-in"),
                ) {
                    Text(
                        stringResource(R.string.inbox_sign_in),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}
