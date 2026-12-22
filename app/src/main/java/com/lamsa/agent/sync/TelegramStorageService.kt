package com.lamsa.agent.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.lamsa.agent.app.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface TelegramStorageAuth {
    data object NotConfigured : TelegramStorageAuth
    data object Initializing : TelegramStorageAuth
    data object WaitingForPhone : TelegramStorageAuth
    data class WaitingForCode(val phoneNumber: String) : TelegramStorageAuth
    data class WaitingForPassword(val hint: String?) : TelegramStorageAuth
    data object WaitingForEmailAddress : TelegramStorageAuth
    data class WaitingForEmailCode(val hint: String?) : TelegramStorageAuth
    data class WaitingForQrScan(val link: String) : TelegramStorageAuth
    data object Ready : TelegramStorageAuth
    data class Failed(val message: String) : TelegramStorageAuth
    data object Closed : TelegramStorageAuth
}

data class TelegramStorageAccount(
    val id: Long,
    val displayName: String,
    val phoneNumber: String,
    val premium: Boolean,
)

data class TelegramStorageChannel(
    val chatId: Long,
    val title: String,
    val description: String,
    val isPrivate: Boolean,
    val isOwner: Boolean,
)

data class TelegramStorageFile(
    val chatId: Long,
    val messageId: Long,
    val tdlibFileId: Int,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateSeconds: Int,
    val caption: String,
)

data class TelegramStorageReceipt(
    val chatId: Long,
    val messageId: Long,
    val fileName: String,
    val sizeBytes: Long,
    val dateSeconds: Int,
)

/**
 * Direct account storage built on TDLib, not Telegram Bot API.
 *
 * The app creates or uses a private channel owned by the signed-in account. Documents are uploaded
 * as ordinary Telegram cloud files. User files are encrypted before upload by the agent module;
 * Lamsa app snapshots already use the portable AES-256-GCM backup envelope.
 *
 * TDLib keeps its encrypted local session database in app-private storage. Its database key and
 * Telegram API hash are stored only in SettingsStore's encrypted secret vault.
 */
class TelegramStorageService(
    context: Context,
    private val settings: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val requestMutex = Mutex()
    private val clientMutex = Mutex()
    private val generation = AtomicLong(0L)
    private val updatesBus = MutableSharedFlow<TdApi.Object>(
        replay = 64,
        extraBufferCapacity = 512,
    )

    @Volatile private var client: Client? = null
    @Volatile private var activeApiId: Int = 0
    @Volatile private var parametersReady: Boolean = false

    private val _authState = MutableStateFlow<TelegramStorageAuth>(TelegramStorageAuth.NotConfigured)
    val authState: StateFlow<TelegramStorageAuth> = _authState.asStateFlow()
    val updates: SharedFlow<TdApi.Object> = updatesBus.asSharedFlow()

    suspend fun startSavedCredentials() {
        val apiId = settings.telegramApiId.first()
        val apiHash = settings.telegramApiHash()
        if (apiId <= 0 || apiHash.isNullOrBlank()) {
            _authState.value = TelegramStorageAuth.NotConfigured
            return
        }
        startClient(apiId, apiHash)
    }

    suspend fun configure(apiId: Int, apiHash: String) {
        require(apiId > 0) { "Telegram API ID must be a positive number." }
        val normalizedHash = apiHash.trim()
        require(normalizedHash.matches(Regex("(?i)^[a-f0-9]{32}$"))) {
            "Telegram API hash must contain 32 hexadecimal characters."
        }
        if (client != null && activeApiId != apiId) {
            throw IllegalStateException("Disconnect the existing Telegram session before changing its API ID.")
        }
        settings.setTelegramApiId(apiId)
        settings.setTelegramApiHash(normalizedHash)
        startClient(apiId, normalizedHash)
    }

    private suspend fun startClient(apiId: Int, apiHash: String) {
        clientMutex.withLock {
            if (client != null) {
                if (activeApiId != apiId) throw IllegalStateException("A Telegram session is already active.")
                return
            }
            activeApiId = apiId
            parametersReady = false
            _authState.value = TelegramStorageAuth.Initializing
            val dbKey = ensureDatabaseKey()
            runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
            val instance = generation.incrementAndGet()
            client = Client.create(
                { update ->
                    updatesBus.tryEmit(update)
                    if (update is TdApi.UpdateAuthorizationState && instance == generation.get()) {
                        handleAuthorizationState(update.authorizationState, dbKey, apiHash)
                    }
                },
                { error -> Log.w(TAG, "TDLib update handler error", error) },
                { error -> Log.w(TAG, "TDLib callback error", error) },
            )
            Log.i(TAG, "TDLib client initialized for API ID $apiId")
        }
    }

    private suspend fun ensureDatabaseKey(): ByteArray {
        val saved = settings.telegramDatabaseKey()
        if (!saved.isNullOrBlank()) {
            val bytes = runCatching { Base64.getDecoder().decode(saved) }.getOrNull()
            if (bytes != null && bytes.size == DATABASE_KEY_BYTES) return bytes
        }
        val generated = ByteArray(DATABASE_KEY_BYTES).also(SecureRandom()::nextBytes)
        settings.setTelegramDatabaseKey(Base64.getEncoder().encodeToString(generated))
        return generated
    }

    private fun handleAuthorizationState(state: TdApi.AuthorizationState, dbKey: ByteArray, apiHash: String) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                val apiId = activeApiId
                if (apiId <= 0 || apiHash.isNullOrBlank()) {
                    dbKey.fill(0)
                    _authState.value = TelegramStorageAuth.Failed("Telegram API credentials are missing.")
                    return
                }
                val parameters = TdApi.SetTdlibParameters().apply {
                    useTestDc = false
                    databaseDirectory = File(appContext.filesDir, "telegram/tdlib-db").absolutePath
                    filesDirectory = File(appContext.filesDir, "telegram/tdlib-files").absolutePath
                    databaseEncryptionKey = dbKey
                    useFileDatabase = true
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = false
                    this.apiId = apiId
                    this.apiHash = apiHash
                    systemLanguageCode = Locale.getDefault().toLanguageTag()
                    deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
                    systemVersion = "Android ${Build.VERSION.RELEASE}"
                    applicationVersion = com.lamsa.agent.BuildConfig.VERSION_NAME
                }
                val active = client ?: run { dbKey.fill(0); return }
                active.send(parameters) { result ->
                    if (result is TdApi.Error) {
                        dbKey.fill(0)
                        Log.w(TAG, "TDLib parameters rejected: ${result.code}")
                        _authState.value = TelegramStorageAuth.Failed(result.message)
                    } else {
                        parametersReady = true
                    }
                }
            }
            is TdApi.AuthorizationStateWaitEncryptionKey -> {
                val active = client ?: run { dbKey.fill(0); return }
                active.send(TdApi.CheckDatabaseEncryptionKey(dbKey)) { result ->
                    try {
                        if (result is TdApi.Error) _authState.value = TelegramStorageAuth.Failed(result.message)
                        else parametersReady = true
                    } finally {
                        dbKey.fill(0)
                    }
                }
            }
            is TdApi.AuthorizationStateWaitPhoneNumber ->
                _authState.value = TelegramStorageAuth.WaitingForPhone
            is TdApi.AuthorizationStateWaitCode ->
                _authState.value = TelegramStorageAuth.WaitingForCode(state.codeInfo.phoneNumber)
            is TdApi.AuthorizationStateWaitPassword ->
                _authState.value = TelegramStorageAuth.WaitingForPassword(state.passwordHint?.takeIf { it.isNotBlank() })
            is TdApi.AuthorizationStateWaitEmailAddress ->
                _authState.value = TelegramStorageAuth.WaitingForEmailAddress
            is TdApi.AuthorizationStateWaitEmailCode ->
                _authState.value = TelegramStorageAuth.WaitingForEmailCode(state.codeInfo.emailAddressPattern?.takeIf { it.isNotBlank() })
            is TdApi.AuthorizationStateWaitOtherDeviceConfirmation ->
                _authState.value = TelegramStorageAuth.WaitingForQrScan(state.link)
            is TdApi.AuthorizationStateReady -> {
                dbKey.fill(0)
                _authState.value = TelegramStorageAuth.Ready
            }
            is TdApi.AuthorizationStateLoggingOut,
            is TdApi.AuthorizationStateClosing -> _authState.value = TelegramStorageAuth.Initializing
            is TdApi.AuthorizationStateClosed -> {
                dbKey.fill(0)
                parametersReady = false
                client = null
                _authState.value = TelegramStorageAuth.Closed
            }
            else -> Log.d(TAG, "TDLib auth state: ${state::class.java.simpleName}")
        }
    }

    suspend fun submitPhoneNumber(phoneNumber: String) {
        val clean = phoneNumber.trim()
        require(clean.matches(Regex("^\\+[1-9][0-9]{6,14}$"))) {
            "Use the international phone format, for example +213…"
        }
        request(TdApi.SetAuthenticationPhoneNumber(clean, TdApi.PhoneNumberAuthenticationSettings()))
    }

    suspend fun submitCode(code: String) {
        val clean = code.trim().replace(" ", "")
        require(clean.matches(Regex("^[0-9]{4,10}$"))) { "Telegram verification code format is invalid." }
        request(TdApi.CheckAuthenticationCode(clean))
    }

    suspend fun submitPassword(password: String) {
        require(password.isNotBlank()) { "Telegram two-step password is empty." }
        request(TdApi.CheckAuthenticationPassword(password))
    }

    suspend fun submitEmailAddress(email: String) {
        require(email.contains('@')) { "Email address is invalid." }
        request(TdApi.SetAuthenticationEmailAddress(email.trim()))
    }

    suspend fun submitEmailCode(code: String) {
        require(code.isNotBlank()) { "Email verification code is empty." }
        request(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(code.trim())))
    }

    suspend fun requestQrLogin() {
        request(TdApi.RequestQrCodeAuthentication(LongArray(0)))
    }

    suspend fun resendCode() {
        request(TdApi.ResendAuthenticationCode(null))
    }

    suspend fun currentAccount(): TelegramStorageAccount {
        awaitAuthorized()
        val user = request<TdApi.User>(TdApi.GetMe())
        return TelegramStorageAccount(
            id = user.id,
            displayName = listOf(user.firstName, user.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Telegram user" },
            phoneNumber = user.phoneNumber,
            premium = user.isPremium,
        )
    }

    /**
     * Lists private channels that this account owns. It deliberately excludes public channels,
     * groups and channels where the account is only an ordinary subscriber.
     */
    suspend fun listOwnedPrivateChannels(limit: Int = 150): List<TelegramStorageChannel> {
        awaitAuthorized()
        val candidates = linkedSetOf<Long>()
        val main = TdApi.ChatListMain()
        val archive = TdApi.ChatListArchive()
        for (chatList in listOf(main, archive)) {
            repeat(3) {
                runCatching { request<TdApi.Ok>(TdApi.LoadChats(chatList, 100)) }
                delay(120)
            }
            runCatching { request<TdApi.Chats>(TdApi.GetChats(chatList, limit)) }
                .getOrNull()?.chatIds?.forEach(candidates::add)
        }
        runCatching { request<TdApi.Chats>(TdApi.SearchChats("", limit)) }
            .getOrNull()?.chatIds?.forEach(candidates::add)

        return withContext(Dispatchers.IO) {
            candidates.take(limit).mapNotNull { id ->
                runCatching {
                    val chat = request<TdApi.Chat>(TdApi.GetChat(id))
                    val type = chat.type as? TdApi.ChatTypeSupergroup ?: return@runCatching null
                    if (!type.isChannel) return@runCatching null
                    val supergroup = request<TdApi.Supergroup>(TdApi.GetSupergroup(type.supergroupId))
                    val owner = supergroup.status is TdApi.ChatMemberStatusCreator
                    val privateChannel = supergroup.usernames?.activeUsernames.isNullOrEmpty()
                    if (!owner || !privateChannel) return@runCatching null
                    TelegramStorageChannel(id, chat.title, "", true, true)
                }.getOrNull()
            }.filterNotNull().sortedBy { it.title.lowercase() }
        }
    }

    /** Creates the user's own private channel and selects it for Lamsa Vault use. */
    suspend fun createPrivateVaultChannel(title: String = DEFAULT_CHANNEL_TITLE): TelegramStorageChannel {
        awaitAuthorized()
        val cleanTitle = title.trim().take(80).ifBlank { DEFAULT_CHANNEL_TITLE }
        val marker = "$CHANNEL_MARKER ${java.util.UUID.randomUUID()}"
        val created = request<TdApi.Chat>(
            TdApi.CreateNewSupergroupChat(cleanTitle, false, true, marker, null, 0, false),
        )
        val type = created.type as? TdApi.ChatTypeSupergroup
            ?: throw IllegalStateException("Telegram did not create a channel.")
        settings.setTelegramStorageChatId(created.id)
        return TelegramStorageChannel(created.id, created.title, marker, true, true)
    }

    suspend fun selectStorageChannel(chatId: Long) {
        val channel = ownedPrivateChannel(chatId)
            ?: throw IllegalArgumentException("Choose a private channel owned by your Telegram account.")
        settings.setTelegramStorageChatId(channel.chatId)
    }

    suspend fun selectedStorageChannel(): TelegramStorageChannel? {
        val id = settings.telegramStorageChatId.first()
        if (id <= 0L) return null
        return ownedPrivateChannel(id)
    }

    private suspend fun ownedPrivateChannel(chatId: Long): TelegramStorageChannel? {
        awaitAuthorized()
        return try {
            val chat = request<TdApi.Chat>(TdApi.GetChat(chatId))
            val type = chat.type as? TdApi.ChatTypeSupergroup ?: return null
            if (!type.isChannel) return null
            val supergroup = request<TdApi.Supergroup>(TdApi.GetSupergroup(type.supergroupId))
            val owner = supergroup.status is TdApi.ChatMemberStatusCreator
            val privateChannel = supergroup.usernames?.activeUsernames.isNullOrEmpty()
            if (!owner || !privateChannel) return null
            TelegramStorageChannel(chatId, chat.title, "", true, true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun listFiles(query: String? = null, limit: Int = 50): List<TelegramStorageFile> {
        val channel = selectedStorageChannel()
            ?: throw IllegalStateException("Select or create a private Lamsa Vault channel in Settings first.")
        val q = query?.trim().orEmpty()
        val results = request<TdApi.Messages>(
            TdApi.SearchChatMessages(
                channel.chatId,
                null,
                q,
                null,
                0,
                0,
                limit.coerceIn(1, 100),
                TdApi.SearchMessagesFilterDocument(),
            ),
        )
        return results.messages.mapNotNull(::fileEntry).sortedByDescending { it.dateSeconds }
    }

    suspend fun fileByMessageId(messageId: Long): TelegramStorageFile? {
        val channel = selectedStorageChannel()
            ?: throw IllegalStateException("Select a private Telegram Vault channel first.")
        val message = request<TdApi.Message>(TdApi.GetMessage(channel.chatId, messageId))
        return fileEntry(message)
    }

    private fun fileEntry(message: TdApi.Message): TelegramStorageFile? {
        val body = message.content as? TdApi.MessageDocument ?: return null
        val document = body.document
        val file = document.document
        return TelegramStorageFile(
            chatId = message.chatId,
            messageId = message.id,
            tdlibFileId = file.id,
            fileName = document.fileName,
            mimeType = document.mimeType,
            sizeBytes = file.size,
            dateSeconds = message.date,
            caption = body.caption?.text.orEmpty(),
        )
    }

    suspend fun uploadFile(
        source: File,
        remoteName: String,
        mimeType: String,
        caption: String,
    ): TelegramStorageReceipt {
        awaitAuthorized()
        require(source.isFile && source.canRead()) { "The selected local file is not readable." }
        val channel = selectedStorageChannel()
            ?: throw IllegalStateException("Select or create a private Lamsa Vault channel in Settings first.")
        val content = TdApi.InputMessageDocument(
            TdApi.InputFileLocal(source.absolutePath),
            null,
            true,
            TdApi.FormattedText(caption.take(MAX_CAPTION_CHARS), emptyArray()),
        )
        val pending = request<TdApi.Message>(
            TdApi.SendMessage(channel.chatId, null, null, null, null, content),
        )
        val final = try {
            awaitSendCompletion(pending.id)
        } catch (cancelled: CancellationException) {
            // Do not leave an abandoned half-uploaded document in the user's private channel.
            withContext(NonCancellable) {
                runCatching {
                    request<TdApi.Ok>(TdApi.DeleteMessages(channel.chatId, longArrayOf(pending.id), true))
                }
            }
            throw cancelled
        }
        val entry = fileEntry(final) ?: throw IllegalStateException("Telegram confirmed the upload, but the sent message did not contain a document.")
        return TelegramStorageReceipt(channel.chatId, final.id, remoteName, entry.sizeBytes, final.date)
    }

    /** Creates a new file or replaces the same named vault object; used by idempotent app attachment backups. */
    suspend fun upsertFile(
        source: File,
        remoteName: String,
        mimeType: String,
        caption: String,
    ): TelegramStorageReceipt {
        awaitAuthorized()
        require(source.isFile && source.canRead()) { "The selected local file is not readable." }
        val channel = selectedStorageChannel()
            ?: throw IllegalStateException("Select or create a private Lamsa Vault channel in Settings first.")
        val existing = listFiles(remoteName, 100).firstOrNull { it.fileName == remoteName }
        if (existing == null) return uploadFile(source, remoteName, mimeType, caption)
        val edited = request<TdApi.Message>(
            TdApi.EditMessageMedia(
                channel.chatId,
                existing.messageId,
                null,
                TdApi.InputMessageDocument(
                    TdApi.InputFileLocal(source.absolutePath),
                    null,
                    true,
                    TdApi.FormattedText(caption.take(MAX_CAPTION_CHARS), emptyArray()),
                ),
            ),
        )
        val entry = fileEntry(edited)
            ?: throw IllegalStateException("Telegram did not return the updated document.")
        return TelegramStorageReceipt(channel.chatId, edited.id, remoteName, entry.sizeBytes, edited.date)
    }

    /**
     * Uploads a new immutable backup manifest. Older manifest messages remain untouched until the
     * user explicitly prunes them, so a failed upload cannot corrupt the last good backup.
     */
    suspend fun saveEncryptedAppBackup(payload: ByteArray, backupId: String): TelegramStorageReceipt = withContext(Dispatchers.IO) {
        require(backupId.matches(Regex("^[a-f0-9-]{32,36}$", RegexOption.IGNORE_CASE))) {
            "Invalid backup generation ID."
        }
        val remoteName = APP_BACKUP_FILE_PREFIX + backupId + ".enc"
        val temp = File(appContext.cacheDir, "lamsa-app-backup-$backupId.enc")
        try {
            temp.writeBytes(payload)
            uploadFile(temp, remoteName, "application/octet-stream", "$APP_BACKUP_CAPTION · $backupId")
        } finally {
            temp.delete()
        }
    }

    /** Finds the latest versioned manifest, with fallback to the original pre-generation filename. */
    suspend fun latestEncryptedAppBackup(): TelegramStorageFile? =
        listFiles(APP_BACKUP_SEARCH_PREFIX, 100)
            .filter {
                it.fileName == LEGACY_APP_BACKUP_FILE_NAME ||
                    (it.fileName.startsWith(APP_BACKUP_FILE_PREFIX) && it.fileName.endsWith(".enc"))
            }
            .maxByOrNull { it.dateSeconds }

    /** Deletes one selected-channel document after the caller's explicit user confirmation. */
    suspend fun deleteFile(file: TelegramStorageFile) {
        awaitAuthorized()
        val channel = selectedStorageChannel()
            ?: throw IllegalStateException("Select a private Telegram Vault channel first.")
        require(file.chatId == channel.chatId) {
            "The requested message is not in the selected Telegram Vault channel."
        }
        val current = request<TdApi.Message>(TdApi.GetMessage(file.chatId, file.messageId))
        require(current.content is TdApi.MessageDocument) {
            "The requested Telegram message is not a document."
        }
        request<TdApi.Ok>(TdApi.DeleteMessages(channel.chatId, longArrayOf(file.messageId), true))
    }

    suspend fun downloadTo(file: TelegramStorageFile, destination: File): File = withContext(Dispatchers.IO) {
        awaitAuthorized()
        val message = request<TdApi.Message>(TdApi.GetMessage(file.chatId, file.messageId))
        val body = message.content as? TdApi.MessageDocument
            ?: throw IllegalArgumentException("The Telegram message is no longer a document.")
        val remoteFile = body.document.document
        val started = request<TdApi.File>(TdApi.DownloadFile(remoteFile.id, DOWNLOAD_PRIORITY, 0, 0, false))
        var current = started
        val deadline = System.currentTimeMillis() + DOWNLOAD_TIMEOUT_MS
        while (current.local?.isDownloadingCompleted != true) {
            if (System.currentTimeMillis() > deadline) throw IllegalStateException("Telegram file download timed out.")
            if (current.local?.isDownloadingActive == false && current.local?.canBeDownloaded == false) {
                throw IllegalStateException("Telegram cannot download this file in the current session.")
            }
            delay(DOWNLOAD_POLL_MS)
            current = request<TdApi.File>(TdApi.GetFile(remoteFile.id))
        }
        val sourcePath = current.local?.path?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Telegram marked the file complete but returned no local path.")
        val source = File(sourcePath)
        if (!source.isFile) throw IllegalStateException("Telegram's downloaded file is missing.")
        val parent = destination.parentFile ?: throw IllegalArgumentException("Destination has no parent directory.")
        if (!parent.isDirectory && !parent.mkdirs()) throw IllegalStateException("Could not create destination directory.")
        source.copyTo(destination, overwrite = false)
        destination
    }

    suspend fun logout(clearCredentials: Boolean = false) {
        clientMutex.withLock {
            val active = client
            if (active != null) {
                runCatching { request<TdApi.Ok>(TdApi.LogOut()) }
                runCatching { request<TdApi.Ok>(TdApi.Close()) }
                kotlinx.coroutines.withTimeoutOrNull(CLOSE_WAIT_MS) {
                    authState.first { it == TelegramStorageAuth.Closed }
                }
            }
            client = null
            activeApiId = 0
            parametersReady = false
            _authState.value = TelegramStorageAuth.Closed
            if (clearCredentials) {
                settings.setTelegramApiId(0)
                settings.setTelegramApiHash(null)
                settings.setTelegramDatabaseKey(null)
                settings.setTelegramStorageChatId(0L)
                // TDLib has closed; remove its encrypted session/cache files as part of disconnect.
                File(appContext.filesDir, "telegram").deleteRecursively()
            }
        }
    }

    suspend fun awaitAuthorized(timeoutMs: Long = AUTH_TIMEOUT_MS) {
        when (val initial = _authState.value) {
            TelegramStorageAuth.Ready -> return
            TelegramStorageAuth.NotConfigured ->
                throw IllegalStateException("Configure Telegram API ID and API hash first.")
            TelegramStorageAuth.Closed -> startSavedCredentials()
            else -> Unit
        }

        val state = try {
            withTimeout(timeoutMs) {
                authState.first { it == TelegramStorageAuth.Ready || it != TelegramStorageAuth.Initializing }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw IllegalStateException("Telegram is still initializing. Retry after the connection state changes.", e)
        }

        when (state) {
            TelegramStorageAuth.Ready -> Unit
            TelegramStorageAuth.NotConfigured ->
                throw IllegalStateException("Configure Telegram API ID and API hash first.")
            TelegramStorageAuth.WaitingForPhone ->
                throw IllegalStateException("Telegram needs a phone number. Finish sign-in in Connectors › Telegram Vault.")
            is TelegramStorageAuth.WaitingForCode ->
                throw IllegalStateException("Telegram is waiting for the login code sent to ${state.phoneNumber}. Finish sign-in in Connectors.")
            is TelegramStorageAuth.WaitingForPassword ->
                throw IllegalStateException("Telegram is waiting for the two-step verification password. Finish sign-in in Connectors.")
            TelegramStorageAuth.WaitingForEmailAddress ->
                throw IllegalStateException("Telegram is waiting for the recovery email address. Finish sign-in in Connectors.")
            is TelegramStorageAuth.WaitingForEmailCode ->
                throw IllegalStateException("Telegram is waiting for the recovery email code. Finish sign-in in Connectors.")
            is TelegramStorageAuth.WaitingForQrScan ->
                throw IllegalStateException("Telegram is waiting for QR login confirmation. Finish sign-in in Connectors.")
            is TelegramStorageAuth.Failed ->
                throw IllegalStateException("Telegram connection failed: ${state.message}")
            TelegramStorageAuth.Closed ->
                throw IllegalStateException("Telegram session is closed. Reconnect it in Connectors.")
            TelegramStorageAuth.Initializing ->
                throw IllegalStateException("Telegram is still initializing.")
        }
    }

    private suspend fun awaitSendCompletion(pendingMessageId: Long): TdApi.Message {
        return try {
            withTimeout(UPLOAD_TIMEOUT_MS) {
                val event = updatesBus.first { update ->
                    when (update) {
                        is TdApi.UpdateMessageSendSucceeded -> update.oldMessageId == pendingMessageId
                        is TdApi.UpdateMessageSendFailed -> update.oldMessageId == pendingMessageId
                        else -> false
                    }
                }
                when (event) {
                    is TdApi.UpdateMessageSendSucceeded -> event.message
                    is TdApi.UpdateMessageSendFailed -> throw IllegalStateException(
                        "Telegram upload failed: ${event.error.message} (code ${event.error.code})",
                    )
                    else -> error("Unexpected TDLib update.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        }
    }

    private suspend fun <T : TdApi.Object> request(function: TdApi.Function<T>): T {
        val active = client ?: throw IllegalStateException("Telegram client is not running.")
        return withTimeout(REQUEST_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                active.send(function) { result ->
                    if (continuation.isActive) {
                    if (result is TdApi.Error) {
                        continuation.resumeWithException(
                            IllegalStateException("Telegram request failed (${result.code}): ${result.message}"),
                        )
                    } else {
                        @Suppress("UNCHECKED_CAST")
                        continuation.resume(result as T)
                    }
                    }
                }
            }
        }
    }

    companion object {
        const val DEFAULT_CHANNEL_TITLE = "Lamsa Vault"
        const val LEGACY_APP_BACKUP_FILE_NAME = "lamsa-app-backup.enc"
        const val APP_BACKUP_FILE_PREFIX = "lamsa-app-backup-"
        const val APP_BACKUP_SEARCH_PREFIX = "LAMSA_APP_BACKUP_V1"
        const val APP_BACKUP_CAPTION = "LAMSA_APP_BACKUP_V1 · encrypted AES-256-GCM"
        private const val TAG = "TelegramStorage"
        private const val CHANNEL_MARKER = "#lamsa-vault"
        private const val DATABASE_KEY_BYTES = 32
        private const val MAX_CAPTION_CHARS = 1_024
        private const val REQUEST_TIMEOUT_MS = 45_000L
        private const val AUTH_TIMEOUT_MS = 90_000L
        private const val UPLOAD_TIMEOUT_MS = 30L * 60L * 1_000L
        private const val DOWNLOAD_TIMEOUT_MS = 30L * 60L * 1_000L
        private const val DOWNLOAD_POLL_MS = 700L
        private const val DOWNLOAD_PRIORITY = 32
        private const val CLOSE_WAIT_MS = 5_000L
    }
}
