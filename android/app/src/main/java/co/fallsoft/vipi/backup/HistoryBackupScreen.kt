package co.fallsoft.vipi.backup

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.*

/**
 * Private encrypted transfer copies belong to the stable Vipi account UUID. Legacy unscoped copies
 * have no trustworthy owner tag and are preserved.
 */
internal object HistoryTransferFiles {
    private fun directory(context: Context, account: UUID): File {
        val root = File(context.noBackupFilesDir.canonicalFile, "history-transfer")
        val owned = File(root, account.toString())
        check(root.canonicalFile == root && owned.canonicalFile == owned) {
            "Invalid private transfer directory"
        }
        return owned
    }

    fun temporary(context: Context, account: UUID): File {
        val directory = directory(context, account)
        check(directory.isDirectory || directory.mkdirs()) {
            "Private transfer directory unavailable"
        }
        return File(directory, "${UUID.randomUUID()}.vipihistory")
    }

    fun erase(context: Context, account: UUID) {
        fun remove(file: File) {
            // Never follow a link into another account or a user-selected file.
            if (!Files.isSymbolicLink(file.toPath()) && file.isDirectory) {
                val children =
                    checkNotNull(file.listFiles()) { "Private transfer cleanup incomplete" }
                children.forEach(::remove)
            }
            check(!file.exists() && !Files.isSymbolicLink(file.toPath()) || file.delete()) {
                "Private transfer cleanup incomplete"
            }
        }
        remove(directory(context, account))
    }

    /**
     * Removes any stranded temporary backup staging files left behind by process kills or crashes.
     */
    fun sweepStranded(context: Context, keepFiles: Set<File> = emptySet()) {
        runCatching {
            val root = File(context.noBackupFilesDir.canonicalFile, "history-transfer")
            if (!root.exists() || Files.isSymbolicLink(root.toPath()) || !root.isDirectory) return
            val keepCanonical =
                keepFiles.mapNotNullTo(HashSet()) { runCatching { it.canonicalFile }.getOrNull() }
            fun prune(dir: File) {
                val children = dir.listFiles() ?: return
                for (child in children) {
                    if (Files.isSymbolicLink(child.toPath())) continue
                    val canonical = runCatching { child.canonicalFile }.getOrNull() ?: continue
                    if (canonical in keepCanonical) continue
                    if (child.isDirectory) {
                        prune(child)
                        if (child.listFiles()?.isEmpty() == true) child.delete()
                    } else if (
                        child.name.endsWith(".vipihistory") ||
                            (child.name.startsWith(".vipibackup-") &&
                                child.name.endsWith(".partial"))
                    ) {
                        child.delete()
                    }
                }
            }
            prune(root)
        }
    }
}

/** In-memory only across rotation; secrets never enter saved-state bundles. */
internal class HistoryBackupModel : ViewModel() {
    var password by mutableStateOf("")
    var confirmation by mutableStateOf("")
    var restoring by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var summary by mutableStateOf<HistoryBackupCodec.Inspection?>(null)
    var staged by mutableStateOf<File?>(null)
    var preselectedImportFile by mutableStateOf<File?>(null)
    var exported by mutableStateOf<File?>(null)
    var job: Job? = null
    var invalidPassword by mutableStateOf(false)
    var mismatchedConfirmation by mutableStateOf(false)

    suspend fun prepareExport(file: File, write: suspend (File) -> Unit) {
        var retained = false
        try {
            write(file)
            currentCoroutineContext().ensureActive()
            exported = file
            retained = true
        } finally {
            // IO can finish after clear() cancels the job. Its owned copy must
            // still be removed before the cancelled export completes.
            if (!retained) file.delete()
        }
    }

    fun clearImport(keepPreselected: Boolean = false) {
        if (staged != null && staged != preselectedImportFile) {
            staged?.delete()
        }
        staged = null
        summary = null
        if (!keepPreselected) {
            preselectedImportFile?.delete()
            preselectedImportFile = null
        }
    }

    fun applyPreselectedImport(file: File) {
        clearImport(keepPreselected = false)
        restoring = true
        preselectedImportFile = file
        message = null
    }

    fun inspectPreselected(chat: ChatSession, context: Context, file: File) {
        busy = true
        message = null
        job = viewModelScope.launch {
            try {
                summary = chat.inspectHistory(file, password)
                staged = file
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                message = resolveBackupFailureMessage(context, error)
            } finally {
                busy = false
            }
        }
    }

    fun clear() {
        job?.cancel()
        job = null
        staged?.delete()
        staged = null
        preselectedImportFile?.delete()
        preselectedImportFile = null
        exported?.delete()
        exported = null
        password = ""
        confirmation = ""
        summary = null
        message = null
        busy = false
        invalidPassword = false
        mismatchedConfirmation = false
    }

    override fun onCleared() {
        clear()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryBackupScreen(
    chat: ChatSession,
    initialImportFile: File? = null,
    onConsumeInitialImportFile: () -> Unit = {},
    back: () -> Unit,
) {
    val context = LocalContext.current
    val account =
        chat.profile?.id
            ?: run {
                Text(stringResource(R.string.backup_open_failed))
                return
            }
    val transfer: HistoryBackupModel = viewModel(key = "history-transfer-$account")
    val scope = transfer.viewModelScope
    var password by transfer::password
    var confirmation by transfer::confirmation
    var restoring by transfer::restoring
    var busy by transfer::busy
    var message by transfer::message
    var summary by transfer::summary
    var staged by transfer::staged
    var exported by transfer::exported
    var job by transfer::job
    var invalidPassword by transfer::invalidPassword
    var mismatchedConfirmation by transfer::mismatchedConfirmation
    var validationAttempt by remember { mutableIntStateOf(0) }
    val keyboardBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val passwordIntoView = remember { BringIntoViewRequester() }
    val confirmationIntoView = remember { BringIntoViewRequester() }
    val passwordFocus = remember { FocusRequester() }
    val confirmationFocus = remember { FocusRequester() }
    val normalizedPassword =
        remember(password) {
            java.text.Normalizer.normalize(password, java.text.Normalizer.Form.NFC)
        }
    val passwordFeedback =
        when {
            !invalidPassword -> R.string.backup_password_guidance
            normalizedPassword.codePointCount(0, normalizedPassword.length) < 12 ->
                R.string.backup_password_too_short
            normalizedPassword.toByteArray(Charsets.UTF_8).size > 1024 ->
                R.string.backup_password_too_long
            else -> R.string.backup_password_guidance
        }
    fun validate(requireConfirmation: Boolean): Boolean {
        invalidPassword = !HistoryBackupCodec.validPassword(password)
        mismatchedConfirmation = !invalidPassword && requireConfirmation && password != confirmation
        val field =
            when {
                invalidPassword -> passwordFocus
                mismatchedConfirmation -> confirmationFocus
                else -> return true
            }
        field.requestFocus()
        validationAttempt++
        return false
    }
    LaunchedEffect(validationAttempt, keyboardBottom, invalidPassword, mismatchedConfirmation) {
        val field =
            when {
                invalidPassword -> passwordIntoView
                mismatchedConfirmation -> confirmationIntoView
                else -> return@LaunchedEffect
            }
        // Repeat for the actual changing IME viewport: a request fulfilled
        // before the keyboard opens must not leave its explanation underneath.
        withFrameNanos {}
        field.bringIntoView()
    }
    fun temporary() = HistoryTransferFiles.temporary(context, account)
    fun clearImport(keepPreselected: Boolean = false) = transfer.clearImport(keepPreselected)
    fun failure(error: Exception) {
        message = resolveBackupFailureMessage(context, error)
    }
    DisposableEffect(context, account, transfer) {
        onDispose {
            var owner = context
            while (
                owner is android.content.ContextWrapper && owner !is android.app.Activity
            ) owner = owner.baseContext
            if ((owner as? android.app.Activity)?.isChangingConfigurations != true) transfer.clear()
        }
    }
    BackHandler(enabled = job?.isActive == true) {
        job?.cancel()
        back()
    }
    val save =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            val file = exported
            if (uri == null || file == null) {
                file?.delete()
                exported = null
                busy = false
            } else
                job = scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                                .use { output ->
                                    file.inputStream().use { input ->
                                        val buffer = ByteArray(65536)
                                        while (true) {
                                            ensureActive()
                                            val count = input.read(buffer)
                                            if (count == -1) break
                                            output.write(buffer, 0, count)
                                        }
                                    }
                                    output.flush()
                                }
                        }
                        message = context.getString(R.string.backup_saved)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        message = context.getString(R.string.backup_save_failed)
                    } finally {
                        file.delete()
                        exported = null
                        password = ""
                        confirmation = ""
                        busy = false
                    }
                }
        }
    val open =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) busy = false
            else
                job = scope.launch {
                    var file: File? = null
                    try {
                        clearImport()
                        file = temporary()
                        val owned = file
                        withContext(Dispatchers.IO) {
                            requireNotNull(context.contentResolver.openInputStream(uri)).use { input
                                ->
                                FileOutputStream(owned).use { output ->
                                    val buffer = ByteArray(65536)
                                    var total = 0L
                                    while (true) {
                                        ensureActive()
                                        val count = input.read(buffer)
                                        if (count == -1) break
                                        total += count
                                        require(total <= HistoryBackupCodec.MAX_FILE_BYTES)
                                        output.write(buffer, 0, count)
                                    }
                                    output.fd.sync()
                                }
                            }
                            check(owned.setWritable(false, true))
                        }
                        summary = chat.inspectHistory(owned, password)
                        staged = owned
                        file = null
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        failure(error)
                    } finally {
                        file?.delete()
                        busy = false
                    }
                }
        }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            job?.cancel()
                            back()
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            stringResource(R.string.nav_back),
                        )
                    }
                },
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(stringResource(R.string.backup_intent), style = MaterialTheme.typography.bodyLarge)
            listOf(
                    false to stringResource(R.string.backup_save_action),
                    true to stringResource(R.string.backup_restore_action),
                )
                .forEach { (restore, label) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(
                                selected = restoring == restore,
                                enabled = !busy,
                                role = Role.RadioButton,
                                onClick = {
                                    if (restoring != restore) {
                                        clearImport()
                                        confirmation = ""
                                        message = null
                                        invalidPassword = false
                                        mismatchedConfirmation = false
                                        restoring = restore
                                    }
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = restoring == restore,
                            onClick = null,
                            enabled = !busy,
                        )
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            OutlinedTextField(
                password,
                {
                    password = it
                    clearImport(keepPreselected = true)
                    message = null
                    if (HistoryBackupCodec.validPassword(it)) invalidPassword = false
                    if (it == confirmation) mismatchedConfirmation = false
                },
                colors = vipiTextFieldColors(),
                isError = invalidPassword,
                label = {
                    Text(
                        stringResource(
                            if (restoring) R.string.backup_password_label
                            else R.string.backup_new_password
                        )
                    )
                },
                supportingText = {
                    co.fallsoft.vipi.ui.VipiBrandText(
                        stringResource(passwordFeedback),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                singleLine = true,
                enabled = !busy,
                modifier =
                    Modifier.fillMaxWidth()
                        .focusRequester(passwordFocus)
                        .bringIntoViewRequester(passwordIntoView)
                        .testTag("backup-password"),
            )
            if (!restoring)
                OutlinedTextField(
                    confirmation,
                    {
                        confirmation = it
                        if (password == it) mismatchedConfirmation = false
                    },
                    colors = vipiTextFieldColors(),
                    isError = mismatchedConfirmation,
                    supportingText = {
                        if (mismatchedConfirmation)
                            Text(
                                stringResource(R.string.backup_password_mismatch),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                    },
                    label = { Text(stringResource(R.string.backup_confirm_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                    singleLine = true,
                    enabled = !busy,
                    modifier =
                        Modifier.fillMaxWidth()
                            .focusRequester(confirmationFocus)
                            .bringIntoViewRequester(confirmationIntoView)
                            .testTag("backup-confirmation"),
                )
            if (!restoring)
                Button(
                    onClick = {
                        if (!validate(true)) return@Button
                        busy = true
                        message = null
                        clearImport()
                        job = scope.launch {
                            try {
                                val exportPassword = password
                                transfer.prepareExport(temporary()) {
                                    chat.exportHistory(it, exportPassword)
                                }
                                save.launch("Vipi-chat-history.vipihistory")
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                exported?.delete()
                                exported = null
                                message = resolveExportFailureMessage(context, error)
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("backup-create"),
                ) {
                    Text(stringResource(R.string.backup_save_action))
                }
            PreselectedBackupSyncEffect(transfer, initialImportFile, onConsumeInitialImportFile)
            if (restoring) {
                PreselectedBackupImportControls(
                    transfer = transfer,
                    chat = chat,
                    onValidate = { validate(false) },
                    onOpenPicker = {
                        open.launch(arrayOf("application/octet-stream", "application/*"))
                    },
                )
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.backup_local_exclusions_note),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    summary?.let { counts ->
        AlertDialog(
            onDismissRequest = { clearImport() },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.backup_contents,
                        androidx.compose.ui.res.pluralStringResource(
                            R.plurals.backup_messages,
                            counts.summary.messages,
                            java.text.NumberFormat.getIntegerInstance()
                                .format(counts.summary.messages),
                        ),
                        androidx.compose.ui.res.pluralStringResource(
                            R.plurals.backup_conversations,
                            counts.summary.peers,
                            java.text.NumberFormat.getIntegerInstance()
                                .format(counts.summary.peers),
                        ),
                    )
                )
            },
            dismissButton = {
                TextButton(onClick = { clearImport() }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val file = staged ?: return@TextButton
                        summary = null
                        busy = true
                        job = scope.launch {
                            try {
                                val result = chat.importHistory(file, password, counts)
                                message =
                                    context.getString(
                                        R.string.backup_restore_result,
                                        context.resources.getQuantityString(
                                            R.plurals.backup_messages,
                                            result.added,
                                            java.text.NumberFormat.getIntegerInstance()
                                                .format(result.added),
                                        ),
                                        context.resources.getQuantityString(
                                            R.plurals.backup_messages,
                                            result.unchanged,
                                            java.text.NumberFormat.getIntegerInstance()
                                                .format(result.unchanged),
                                        ),
                                    )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                failure(error)
                            } finally {
                                clearImport()
                                password = ""
                                confirmation = ""
                                busy = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.backup_restore_action))
                }
            },
        )
    }
}

@Composable
private fun PreselectedBackupSyncEffect(
    transfer: HistoryBackupModel,
    initialImportFile: File?,
    onConsumeInitialImportFile: () -> Unit,
) {
    LaunchedEffect(initialImportFile) {
        initialImportFile?.let {
            transfer.applyPreselectedImport(it)
            onConsumeInitialImportFile()
        }
    }
}

@Composable
private fun PreselectedBackupImportControls(
    transfer: HistoryBackupModel,
    chat: ChatSession,
    onValidate: () -> Boolean,
    onOpenPicker: () -> Unit,
) {
    val context = LocalContext.current
    transfer.preselectedImportFile?.let { file ->
        Text(
            text = file.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("backup-preselected-file"),
        )
        Button(
            onClick = { if (onValidate()) transfer.inspectPreselected(chat, context, file) },
            enabled = !transfer.busy,
            modifier = Modifier.fillMaxWidth().testTag("backup-inspect-preselected"),
        ) {
            Text(stringResource(R.string.backup_restore_action))
        }
    }
    OutlinedButton(
        onClick = {
            if (onValidate()) {
                transfer.busy = true
                transfer.message = null
                onOpenPicker()
            }
        },
        enabled = !transfer.busy,
        modifier = Modifier.fillMaxWidth().testTag("backup-open"),
    ) {
        Text(stringResource(R.string.backup_choose_file_action))
    }
}

internal fun resolveBackupFailureMessage(context: Context, error: Throwable): String {
    val classified = co.fallsoft.vipi.crypto.VaultSqliteDurability.classifyStorageFailure(error)
    return when {
        co.fallsoft.vipi.crypto.VaultSqliteDurability.hasCause(error) {
            it is HistoryBackupCodec.DifferentAccount
        } -> context.getString(R.string.backup_wrong_account)
        classified is co.fallsoft.vipi.crypto.VaultFullException ->
            context.getString(R.string.vault_storage_full_banner)
        classified is co.fallsoft.vipi.crypto.VaultCorruptException ->
            context.getString(R.string.vault_storage_corrupt_banner)
        co.fallsoft.vipi.crypto.VaultSqliteDurability.hasCause(error) {
            it is javax.crypto.AEADBadTagException
        } -> context.getString(R.string.backup_wrong_password)
        else -> context.getString(R.string.backup_open_failed)
    }
}

internal fun resolveExportFailureMessage(context: Context, error: Throwable): String =
    when (co.fallsoft.vipi.crypto.VaultSqliteDurability.classifyStorageFailure(error)) {
        is co.fallsoft.vipi.crypto.VaultFullException ->
            context.getString(R.string.vault_storage_full_banner)
        is co.fallsoft.vipi.crypto.VaultCorruptException ->
            context.getString(R.string.vault_storage_corrupt_banner)
        else -> context.getString(R.string.backup_save_failed)
    }
