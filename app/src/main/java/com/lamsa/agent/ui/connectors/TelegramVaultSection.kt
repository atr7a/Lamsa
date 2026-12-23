package com.lamsa.agent.ui.connectors

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.security.PortableBackupCrypto
import com.lamsa.agent.sync.DriveSyncCenter
import com.lamsa.agent.sync.TelegramVaultBackupManager
import com.lamsa.agent.sync.TelegramStorageAuth
import com.lamsa.agent.sync.TelegramStorageChannel
import com.lamsa.agent.sync.TelegramStorageFile
import com.lamsa.agent.sync.TelegramVaultScheduler
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Telegram Vault is a first-party storage destination alongside Drive. It deliberately distinguishes
 * account sign-in, agent access and periodic backup authorization.
 */
@Composable
fun TelegramVaultSection(resumeTick: Int) {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = AppGraph.settings
    val service = AppGraph.telegramStorage

    val auth by service.authState.collectAsState()
    val apiId by settings.telegramApiId.collectAsState(0)
    val selectedChatId by settings.telegramStorageChatId.collectAsState(0L)
    val agentAccess by settings.extendedCapabilityEnabled(ExtendedCapability.TELEGRAM_STORAGE).collectAsState(false)
    val autoSync by settings.telegramAutoSyncEnabled.collectAsState(false)
    val wifiOnly by settings.telegramSyncWifiOnly.collectAsState(false)
    val fileEncryption by settings.telegramFileEncryptionEnabled.collectAsState(true)
    val syncPeriod by settings.telegramSyncPeriodHours.collectAsState(24)
    val lastSyncAt by settings.telegramLastSyncAtMs.collectAsState(0L)
    val lastSyncStatus by settings.telegramLastSyncStatus.collectAsState("Never synced")

    var apiHashConfigured by remember { mutableStateOf(false) }
    var apiIdInput by remember(apiId) { mutableStateOf(apiId.takeIf { it > 0 }?.toString().orEmpty()) }
    var apiHashInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var emailCodeInput by remember { mutableStateOf("") }
    var passphraseInput by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var passphraseConfigured by remember { mutableStateOf(false) }
    var changePassphrase by remember { mutableStateOf(false) }
    var channels by remember { mutableStateOf<List<TelegramStorageChannel>>(emptyList()) }
    var files by remember { mutableStateOf<List<TelegramStorageFile>>(emptyList()) }
    var accountName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var restoreConfirm by remember { mutableStateOf(false) }
    var logoutConfirm by remember { mutableStateOf(false) }
    var channelPickerOpen by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    suspend fun refresh() {
        if (auth == TelegramStorageAuth.Ready) {
            channels = service.listOwnedPrivateChannels()
            files = runCatching { service.listFiles(limit = 50).filterNot { it.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX) }.take(30) }.getOrDefault(emptyList())
            accountName = runCatching { service.currentAccount().displayName }.getOrDefault("")
        }
        apiHashConfigured = !settings.telegramApiHash().isNullOrBlank()
        passphraseConfigured = !settings.telegramVaultPassphrase().isNullOrBlank()
    }

    fun runBusy(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            val message = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "ERROR: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
            toast(message)
            if (message.startsWith("OK:") || message.startsWith("Telegram connected")) {
                refresh()
            }
        }
    }

    LaunchedEffect(Unit) {
        apiHashConfigured = !settings.telegramApiHash().isNullOrBlank()
        passphraseConfigured = !settings.telegramVaultPassphrase().isNullOrBlank()
    }
    LaunchedEffect(auth, resumeTick) {
        if (auth == TelegramStorageAuth.Ready) {
            refresh()
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                        .background(c.accentSoft)
                        .border(1.dp, c.accentBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("TG", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.accentText)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("Telegram Vault", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                    Text(
                        tr("Your private channel as Lamsa cloud storage", "قناتك الخاصة كمساحة تخزين سحابي للمسة"),
                        fontSize = 11.5.sp,
                        color = c.textSub,
                    )
                }
                Text(
                    when (auth) {
                        TelegramStorageAuth.Ready -> tr("Connected", "متصل")
                        TelegramStorageAuth.NotConfigured -> tr("Not set up", "غير مهيأ")
                        is TelegramStorageAuth.Failed -> tr("Needs attention", "يحتاج انتباه")
                        else -> tr("Connecting", "جارٍ الاتصال")
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (auth == TelegramStorageAuth.Ready) c.success else c.textSub,
                )
            }

            Text(
                tr(
                    "Direct Telegram account connection via TDLib. Lamsa stores files in a private channel you own. No bot token or separate Lamsa storage server.",
                    "اتصال مباشر بحساب Telegram عبر TDLib. تحفظ لمسة الملفات في قناة خاصة تملكها. لا نحتاج Bot Token أو خادم تخزين منفصلاً للمسة.",
                ),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = c.textSub,
            )
            Text(
                tr(
                    "Private Telegram channels are cloud chats, not end-to-end Secret Chats. Lamsa encrypts file contents, app snapshots and backed-up attachments before upload. File names, channel names and captions remain visible to Telegram.",
                    "القنوات الخاصة محادثات سحابية وليست Secret Chats مشفّرة من طرف إلى طرف. تشفّر لمسة محتوى الملفات ونسخ التطبيق ومرفقاته قبل الرفع. تبقى أسماء الملفات والقنوات والتعليقات ظاهرة لخوادم Telegram.",
                ),
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = c.textSub,
            )

            HorizontalDivider(color = c.line)

            if (apiId <= 0 || !apiHashConfigured) {
                Text(tr("1. Telegram developer credentials", "1. بيانات مطوّر Telegram"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                Text(
                    tr("Create your own API ID and API hash at my.telegram.org/apps. These are app credentials, not a bot token.", "أنشئ API ID وAPI Hash خاصين بك من my.telegram.org/apps. هذه بيانات تطبيق وليست Bot Token."),
                    fontSize = 11.5.sp,
                    color = c.textSub,
                )
                OutlinedTextField(
                    value = apiIdInput,
                    onValueChange = { apiIdInput = it.filter(Char::isDigit).take(12) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr("API ID", "معرّف API")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = apiHashInput,
                    onValueChange = { apiHashInput = it.trim().take(64) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr("API Hash", "بصمة API")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Button(
                    onClick = {
                        val id = apiIdInput.toIntOrNull()
                        if (id == null || apiHashInput.length != 32) {
                            toast(tr("Enter a valid numeric API ID and 32-character API hash.", "أدخل API ID رقمياً وAPI Hash بطول 32 حرفاً."))
                        } else runBusy {
                            service.configure(id, apiHashInput)
                            apiHashConfigured = true
                            apiHashInput = ""
                            tr("Telegram credentials saved securely. Continue with phone sign-in.", "حُفظت بيانات Telegram بأمان. أكمل تسجيل الدخول برقم الهاتف.")
                        }
                    },
                    enabled = !busy && apiIdInput.isNotBlank() && apiHashInput.length == 32,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Save credentials", "حفظ البيانات")) }
            } else {
                when (val state = auth) {
                    TelegramStorageAuth.NotConfigured, TelegramStorageAuth.Closed -> {
                        Text(tr("Telegram session is disconnected.", "جلسة Telegram غير متصلة."), color = c.textSub, fontSize = 12.sp)
                        OutlinedButton(
                            onClick = { runBusy { service.startSavedCredentials(); tr("Telegram session starting.", "جارٍ تشغيل جلسة Telegram.") } },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                        ) { Text(tr("Connect Telegram", "ربط Telegram")) }
                    }
                    TelegramStorageAuth.Initializing -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(tr("Initializing secure Telegram session…", "جارٍ تهيئة جلسة Telegram الآمنة…"), fontSize = 12.sp, color = c.textSub)
                        }
                    }
                    TelegramStorageAuth.WaitingForPhone -> {
                        Text(tr("2. Sign in to your Telegram account", "2. سجّل الدخول إلى حساب Telegram"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it.filter { ch -> ch.isDigit() || ch == '+' }.take(16) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(tr("Phone number with country code", "رقم الهاتف مع رمز الدولة")) },
                            placeholder = { Text("+213…") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                        )
                        Button(
                            onClick = { runBusy { service.submitPhoneNumber(phoneInput); tr("Telegram sent a login code.", "أرسل Telegram رمز تسجيل الدخول.") } },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy && phoneInput.startsWith("+") && phoneInput.length >= 8,
                        ) { Text(tr("Send login code", "إرسال رمز الدخول")) }
                    }
                    is TelegramStorageAuth.WaitingForCode -> {
                        Text(tr("Enter the login code sent to ${state.phoneNumber}.", "أدخل رمز الدخول المرسل إلى ${state.phoneNumber}."), fontSize = 12.sp, color = c.textSub)
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it.filter(Char::isDigit).take(10) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(tr("Telegram code", "رمز Telegram")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                        )
                        Button(onClick = { runBusy { service.submitCode(codeInput); codeInput = ""; tr("Telegram code submitted.", "تم إرسال رمز Telegram.") } }, enabled = !busy && codeInput.length >= 4, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Verify code", "التحقق من الرمز"))
                        }
                        TextButton(onClick = { runBusy { service.resendCode(); tr("A new code was requested.", "تم طلب رمز جديد.") } }, enabled = !busy) {
                            Text(tr("Resend code", "إعادة إرسال الرمز"))
                        }
                    }
                    is TelegramStorageAuth.WaitingForPassword -> {
                        Text(tr("Two-step verification is enabled. Enter your Telegram password.", "التحقق بخطوتين مفعّل. أدخل كلمة مرور Telegram."), fontSize = 12.sp, color = c.textSub)
                        state.hint?.let { Text(tr("Hint: $it"), fontSize = 11.sp, color = c.textSub) }
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(tr("Telegram two-step password", "كلمة مرور التحقق بخطوتين")) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                        )
                        Button(onClick = { runBusy { service.submitPassword(passwordInput); passwordInput = ""; tr("Password submitted.", "تم إرسال كلمة المرور.") } }, enabled = !busy && passwordInput.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Verify password", "التحقق من كلمة المرور"))
                        }
                    }
                    TelegramStorageAuth.WaitingForEmailAddress -> {
                        OutlinedTextField(value = emailInput, onValueChange = { emailInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Recovery email", "بريد الاسترداد")) }, singleLine = true)
                        Button(onClick = { runBusy { service.submitEmailAddress(emailInput); tr("Recovery email submitted.", "تم إرسال بريد الاسترداد.") } }, enabled = !busy && emailInput.contains('@'), modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Continue", "متابعة"))
                        }
                    }
                    is TelegramStorageAuth.WaitingForEmailCode -> {
                        Text(state.hint?.let { tr("Enter the code sent to $it") } ?: tr("Enter your email verification code", "أدخل رمز التحقق المرسل إلى بريدك"), fontSize = 12.sp, color = c.textSub)
                        OutlinedTextField(value = emailCodeInput, onValueChange = { emailCodeInput = it.filter(Char::isDigit).take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Email code", "رمز البريد")) }, singleLine = true)
                        Button(onClick = { runBusy { service.submitEmailCode(emailCodeInput); emailCodeInput = ""; tr("Email code submitted.", "تم إرسال رمز البريد.") } }, enabled = !busy && emailCodeInput.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Verify email", "التحقق من البريد"))
                        }
                    }
                    is TelegramStorageAuth.WaitingForQrScan -> {
                        Text(tr("Scan this Telegram sign-in link from another logged-in device.", "امسح رابط تسجيل الدخول من جهاز آخر مسجل في Telegram."), fontSize = 12.sp, color = c.textSub)
                        TextButton(onClick = { openExternal(context, state.link) }) { Text(tr("Open Telegram login link", "فتح رابط تسجيل Telegram")) }
                    }
                    is TelegramStorageAuth.Failed -> {
                        Text(state.message, color = c.danger, fontSize = 12.sp)
                        OutlinedButton(onClick = { runBusy { service.startSavedCredentials(); tr("Retrying Telegram connection.", "إعادة محاولة اتصال Telegram.") } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Retry", "إعادة المحاولة"))
                        }
                    }
                    TelegramStorageAuth.Ready -> {
                        Text(
                            tr("Connected as $accountName", "متصل باسم $accountName"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.success,
                        )
                        channelBlock(
                            selectedChatId = selectedChatId,
                            channels = channels,
                            channelPickerOpen = channelPickerOpen,
                            onTogglePicker = { channelPickerOpen = !channelPickerOpen },
                            onRefresh = { runBusy { channels = service.listOwnedPrivateChannels(); tr("Private channels refreshed.", "تم تحديث القنوات الخاصة.") } },
                            onCreate = {
                                runBusy {
                                    val created = service.createPrivateVaultChannel()
                                    channels = service.listOwnedPrivateChannels()
                                    channelPickerOpen = false
                                    tr("Created private channel '${created.title}' and selected it for Lamsa.", "تم إنشاء القناة الخاصة '${created.title}' واختيارها للمسة.")
                                }
                            },
                            onSelect = { channel ->
                                runBusy {
                                    service.selectStorageChannel(channel.chatId)
                                    channelPickerOpen = false
                                    tr("Selected '${channel.title}' as Lamsa Vault.", "تم اختيار '${channel.title}' كخزنة لمسة.")
                                }
                            },
                            busy = busy,
                        )
                        HorizontalDivider(color = c.line)
                        Text(tr("Recovery encryption", "تشفير الاسترداد"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                        Text(
                            tr("Use the same recovery passphrase on another device to restore encrypted backups and files. Lamsa stores it locally in Android Keystore-backed encrypted settings.", "استخدم عبارة الاسترداد نفسها على جهاز آخر لاستعادة النسخ والملفات المشفّرة. تحفظها لمسة محلياً داخل إعدادات مشفّرة بمخزن Android Keystore."),
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = c.textSub,
                        )
                        if (passphraseConfigured && !changePassphrase) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Recovery passphrase configured", "عبارة الاسترداد مهيأة"), Modifier.weight(1f), fontSize = 12.sp, color = c.success)
                                TextButton(onClick = { changePassphrase = true }) { Text(tr("Change", "تغيير")) }
                            }
                        } else {
                            OutlinedTextField(
                                value = passphraseInput,
                                onValueChange = { passphraseInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(tr("Recovery passphrase (8+ characters)", "عبارة الاسترداد (8 أحرف أو أكثر)")) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = confirmPassphrase,
                                onValueChange = { confirmPassphrase = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(tr("Confirm passphrase", "تأكيد عبارة الاسترداد")) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                            )
                            Button(
                                onClick = {
                                    if (passphraseInput.length < 8 || passphraseInput != confirmPassphrase) {
                                        toast(tr("Use at least 8 characters and make both entries match.", "استخدم 8 أحرف على الأقل وتأكد من تطابق العبارتين."))
                                    } else runBusy {
                                        settings.setTelegramVaultPassphrase(passphraseInput)
                                        passphraseConfigured = true
                                        changePassphrase = false
                                        passphraseInput = ""
                                        confirmPassphrase = ""
                                        tr("Recovery passphrase saved.", "تم حفظ عبارة الاسترداد.")
                                    }
                                },
                                enabled = !busy && passphraseInput.length >= 8 && passphraseInput == confirmPassphrase,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(tr("Save recovery passphrase", "حفظ عبارة الاسترداد")) }
                        }
                        HorizontalDivider(color = c.line)
                        Text(tr("Agent access", "وصول الوكيل"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                        settingSwitch(
                            title = tr("Allow Lamsa agent to use Telegram Vault", "السماح لوكيل لمسة باستخدام خزنة Telegram"),
                            subtitle = tr("Makes telegram_list_files, telegram_store_file, telegram_download_file and app backup/restore tools available in chat.", "يفعّل أدوات البحث والرفع والتنزيل والنسخ الاحتياطي والاستعادة من داخل المحادثة."),
                            checked = agentAccess,
                            enabled = !busy,
                            onChange = { scope.launch { settings.setExtendedCapabilityEnabled(ExtendedCapability.TELEGRAM_STORAGE, it) } },
                        )
                        settingSwitch(
                            title = tr("Encrypt uploaded files before cloud storage", "تشفير الملفات قبل التخزين السحابي"),
                            subtitle = tr("Recommended. Files can only be opened with your recovery passphrase.", "موصى به. لا يمكن فتح الملفات إلا بعبارة الاسترداد."),
                            checked = fileEncryption,
                            enabled = !busy,
                            onChange = { scope.launch { settings.setTelegramFileEncryptionEnabled(it) } },
                        )
                        HorizontalDivider(color = c.line)
                        Text(tr("Automatic app backup", "النسخ التلقائي للتطبيق"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                        settingSwitch(
                            title = tr("Automatic encrypted sync", "مزامنة مشفّرة تلقائياً"),
                            subtitle = tr("Creates a fresh Lamsa app snapshot on a schedule. Turn it off to stop future automatic uploads.", "تنشئ نسخة جديدة من بيانات لمسة حسب الجدول. أوقفها لتعطيل الرفع التلقائي مستقبلاً."),
                            checked = autoSync,
                            enabled = !busy && selectedChatId > 0L && passphraseConfigured,
                            onChange = { enabled ->
                                scope.launch {
                                    settings.setTelegramAutoSyncEnabled(enabled)
                                    settings.setExtendedCapabilityEnabled(ExtendedCapability.TELEGRAM_AUTO_SYNC, enabled)
                                    if (!enabled) TelegramVaultScheduler.cancel(context)
                                }
                            },
                        )
                        settingSwitch(
                            title = tr("Wi-Fi only", "Wi-Fi فقط"),
                            subtitle = if (wifiOnly) tr("Uploads wait for Wi-Fi. Mobile data is not used.", "ينتظر الرفع اتصال Wi-Fi ولا يستخدم بيانات الهاتف.") else tr("Any internet connection is allowed, including mobile data.", "يسمح بأي اتصال إنترنت، بما فيه بيانات الهاتف."),
                            checked = wifiOnly,
                            enabled = !busy && autoSync,
                            onChange = { scope.launch { settings.setTelegramSyncWifiOnly(it) } },
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Backup interval", "فترة النسخ"), Modifier.weight(1f), fontSize = 12.sp, color = c.text)
                            listOf(6, 12, 24, 48, 168).forEach { hours ->
                                val selected = syncPeriod == hours
                                Text(
                                    if (hours == 168) "7d" else "${hours}h",
                                    Modifier
                                        .padding(start = 4.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) c.accentSoft else c.bg)
                                        .clickable(enabled = autoSync) { scope.launch { settings.setTelegramSyncPeriodHours(hours) } }
                                        .padding(horizontal = 7.dp, vertical = 7.dp),
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) c.accentText else c.textSub,
                                )
                            }
                        }
                        Text(lastSyncStatus, fontSize = 11.5.sp, color = c.textSub, lineHeight = 16.sp)
                        if (lastSyncAt > 0L) {
                            Text(DateFormat.getDateTimeInstance().format(Date(lastSyncAt)), fontSize = 10.5.sp, color = c.textSub)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    runBusy {
                                        val passphrase = settings.telegramVaultPassphrase()
                                            ?: throw IllegalStateException("Set a recovery passphrase first.")
                                        val center = DriveSyncCenter(context.filesDir, settings.capabilityGateSnapshot())
                                        val receipt = TelegramVaultBackupManager(context, service, center).createBackup(passphrase)
                                        settings.setTelegramLastSyncAtMs(System.currentTimeMillis())
                                        settings.setTelegramLastSyncStatus("Manual Telegram backup complete · message ${receipt.messageId}")
                                        tr("Encrypted app backup saved to Telegram Vault.", "تم حفظ نسخة التطبيق المشفّرة في خزنة Telegram.")
                                    }
                                },
                                enabled = !busy && selectedChatId > 0L && passphraseConfigured,
                                modifier = Modifier.weight(1f),
                            ) { Text(tr("Back up now", "نسخ الآن"), fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { restoreConfirm = true },
                                enabled = !busy && selectedChatId > 0L && passphraseConfigured,
                                modifier = Modifier.weight(1f),
                            ) { Text(tr("Restore app", "استعادة التطبيق"), fontSize = 12.sp) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Recent cloud files", "أحدث الملفات السحابية"), Modifier.weight(1f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                            TextButton(onClick = { runBusy { files = service.listFiles(limit = 50).filterNot { it.fileName.startsWith(TelegramVaultBackupManager.APP_ATTACHMENT_PREFIX) }.take(30); tr("File list refreshed.", "تم تحديث قائمة الملفات.") } }, enabled = !busy) {
                                Text(tr("Refresh", "تحديث"), fontSize = 11.sp)
                            }
                        }
                        if (files.isEmpty()) {
                            Text(tr("No documents found yet. You can ask the agent to upload a local file.", "لا توجد مستندات بعد. يمكنك طلب رفع ملف محلي من الوكيل."), fontSize = 11.5.sp, color = c.textSub)
                        } else {
                            files.take(8).forEach { file ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(file.fileName, fontSize = 11.5.sp, color = c.text, maxLines = 1)
                                        Text("${file.sizeBytes} B · msg ${file.messageId}", fontSize = 10.sp, color = c.textSub)
                                    }
                                }
                            }
                        }
                        TextButton(onClick = { logoutConfirm = true }, enabled = !busy) {
                            Text(tr("Disconnect Telegram account", "فصل حساب Telegram"), color = c.danger, fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }
    }

    if (restoreConfirm) {
        AlertDialog(
            onDismissRequest = { restoreConfirm = false },
            title = { Text(tr("Restore Lamsa from Telegram?", "استعادة لمسة من Telegram؟")) },
            text = {
                Text(
                    tr(
                        "This imports conversations, installed skills and supported provider keys from the latest encrypted snapshot. Existing conversations are preserved where IDs overlap. Continue only if you trust this backup.",
                        "سيستورد المحادثات والمهارات المثبتة ومفاتيح مزودي النماذج المدعومة من أحدث نسخة مشفّرة. تُحفظ المحادثات الحالية عند تداخل المعرّفات. تابع فقط إذا كنت تثق بهذه النسخة.",
                    ),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restoreConfirm = false
                    runBusy {
                        val passphrase = settings.telegramVaultPassphrase()
                            ?: throw IllegalStateException("Recovery passphrase is missing.")
                        val latest = service.latestEncryptedAppBackup()
                            ?: throw IllegalStateException("No Lamsa backup exists in this Telegram channel.")
                        val temp = File(context.cacheDir, "lamsa-ui-restore-${System.currentTimeMillis()}.enc")
                        try {
                            service.downloadTo(latest, temp)
                            val outcome = TelegramVaultBackupManager(
                                context,
                                service,
                                DriveSyncCenter(context.filesDir, settings.capabilityGateSnapshot()),
                            ).restoreBackup(temp.readBytes(), passphrase)
                            settings.setTelegramLastSyncStatus(outcome.message)
                            if (outcome.ok) "OK: ${outcome.message}" else "PARTIAL/FAILED: ${outcome.message}"
                        } finally {
                            temp.delete()
                        }
                    }
                }) { Text(tr("Restore", "استعادة"), color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { restoreConfirm = false }) { Text(tr("Cancel", "إلغاء")) } },
            containerColor = c.surface,
        )
    }

    if (logoutConfirm) {
        AlertDialog(
            onDismissRequest = { logoutConfirm = false },
            title = { Text(tr("Disconnect Telegram?", "فصل Telegram؟")) },
            text = { Text(tr("The local TDLib session and saved API credentials will be removed. Files already uploaded to your private channel stay in Telegram.", "ستُحذف جلسة TDLib المحلية وبيانات API المحفوظة. تبقى الملفات المرفوعة في قناتك الخاصة على Telegram."), fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = {
                    logoutConfirm = false
                    runBusy {
                        service.logout(clearCredentials = true)
                        settings.setTelegramAutoSyncEnabled(false)
                        settings.setExtendedCapabilityEnabled(ExtendedCapability.TELEGRAM_AUTO_SYNC, false)
                        settings.setExtendedCapabilityEnabled(ExtendedCapability.TELEGRAM_STORAGE, false)
                        TelegramVaultScheduler.cancel(context)
                        apiHashConfigured = false
                        channels = emptyList()
                        files = emptyList()
                        accountName = ""
                        tr("Telegram account disconnected.", "تم فصل حساب Telegram.")
                    }
                }) { Text(tr("Disconnect", "فصل"), color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { logoutConfirm = false }) { Text(tr("Cancel", "إلغاء")) } },
            containerColor = c.surface,
        )
    }
}

@Composable
private fun channelBlock(
    selectedChatId: Long,
    channels: List<TelegramStorageChannel>,
    channelPickerOpen: Boolean,
    onTogglePicker: () -> Unit,
    onRefresh: () -> Unit,
    onCreate: () -> Unit,
    onSelect: (TelegramStorageChannel) -> Unit,
    busy: Boolean,
) {
    val c = pu
    Text(tr("3. Choose a private channel", "3. اختر قناة خاصة"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
    val selected = channels.firstOrNull { it.chatId == selectedChatId }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(selected?.title ?: tr("No channel selected", "لم يتم اختيار قناة"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.text)
            Text(
                if (selected != null) "chat_id=${selected.chatId}" else tr("Lamsa must use a private channel you own.", "يجب أن تستخدم لمسة قناة خاصة تملكها."),
                fontSize = 10.5.sp,
                color = c.textSub,
            )
        }
        TextButton(onClick = onTogglePicker, enabled = !busy) { Text(tr("Choose", "اختيار")) }
    }
    if (channelPickerOpen) {
        if (channels.isEmpty()) {
            Text(tr("No owned private channels found. Create one for Lamsa Vault.", "لم يتم العثور على قنوات خاصة تملكها. أنشئ قناة لخزنة لمسة."), fontSize = 11.sp, color = c.textSub)
        }
        channels.forEach { channel ->
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (channel.chatId == selectedChatId) c.accentSoft else c.bg)
                    .clickable(enabled = !busy) { onSelect(channel) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(channel.title, Modifier.weight(1f), fontSize = 12.sp, color = c.text)
                if (channel.chatId == selectedChatId) Text(tr("Selected", "محدد"), fontSize = 10.sp, color = c.accentText)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.weight(1f)) {
            Text(tr("Refresh channels", "تحديث القنوات"), fontSize = 11.sp)
        }
        Button(onClick = onCreate, enabled = !busy, modifier = Modifier.weight(1f)) {
            Text(tr("Create Lamsa Vault", "إنشاء خزنة لمسة"), fontSize = 11.sp)
        }
    }
}

@Composable
private fun settingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val c = pu
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = c.text)
            Text(subtitle, fontSize = 10.5.sp, lineHeight = 15.sp, color = c.textSub)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

private fun openExternal(context: Context, uri: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
