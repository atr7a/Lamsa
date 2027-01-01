package com.lamsa.agent.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.app.ModelProviders
import com.lamsa.agent.app.SettingsStore
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.BrandIconBadge
import androidx.compose.foundation.selection.selectable
import com.lamsa.agent.ui.theme.ButtonKind
import com.lamsa.agent.ui.theme.PlexSans
import com.lamsa.agent.ui.theme.PuButton
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

@Composable
internal fun AccountCard(
    settings: SettingsStore,
    http: OkHttpClient,
    account: AccountInfo,
    scope: CoroutineScope,
    onAccountChanged: () -> Unit,
    onOpenUsage: () -> Unit,
) {
    val c = pu
    val context = LocalContext.current
    var loginJob by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var keyText by rememberSaveable { mutableStateOf("") }
    var keySaved by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    var planWelcome by rememberSaveable { mutableStateOf(false) }
    val planStore = remember(settings) { com.lamsa.agent.auth.SettingsPlanStore(settings) }
    val savedAccounts by produceState(emptyList<com.lamsa.agent.auth.PlanRegistration>(), account, loginJob) {
        // Off the main thread: reading them decrypts with the Keystore.
        value = runCatching { withContext(Dispatchers.Default) { planStore.registrations() } }.getOrDefault(value)
    }
    LaunchedEffect(account.mode) {
        keyText = settings.providerKey(account.mode).first()
        keySaved = false
    }
    val openUsage = {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(com.lamsa.agent.auth.PlanConfig.MANAGE_USAGE_URL))) }
        Unit
    }
    // [chosen] null registers a new account; [consent] asks the signed-in account for the plan permission again.
    val startSignIn: (com.lamsa.agent.auth.PlanRegistration?, Boolean) -> Unit = { chosen, consent ->
        error = null
        loginJob = scope.launch {
            try {
                val current = if (consent) planStore.load() else null
                val selected = current?.let { com.lamsa.agent.auth.PlanRegistration(it.clientId, it.subject, it.email) } ?: chosen
                val signed = com.lamsa.agent.auth.PlanLogin(http, planStore).login(selected, consent, current?.idToken) { url ->
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (e: ActivityNotFoundException) {
                        // Ends the sign-in now; otherwise it waits for a callback that can't come until the loopback times out.
                        throw com.lamsa.agent.auth.AuthException(tr("Couldn't open the browser", "تعذر فتح المتصفح"))
                    }
                }
                // A run that started while the browser was up (a routine) doesn't go on under the new sign-in.
                if (account.chatGptSignedIn) com.lamsa.agent.app.AppGraph.runner.stop()
                onAccountChanged()
                if (signed.canUsePlan && settings.claimPlanWelcome()) planWelcome = true
                Toast.makeText(context, tr("Signed in", "تم تسجيل الدخول"), Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.lamsa.agent.auth.AuthException) {
                error = e.message ?: tr("Couldn't sign in. Please try again.", "تعذر تسجيل الدخول. يرجى المحاولة مرة أخرى.")
            } catch (e: Exception) {
                error = tr("Couldn't sign in. Please try again.", "تعذر تسجيل الدخول. يرجى المحاولة مرة أخرى.")
            } finally {
                loginJob = null
            }
        }
    }

    if (planWelcome) {
        AlertDialog(
            onDismissRequest = { planWelcome = false },
            containerColor = c.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text(tr("You're using your ChatGPT plan", "أنت تستخدم خطة ChatGPT"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
            text = {
                Text(
                    tr("Eligible AI requests in this app use your ChatGPT plan. You can manage usage in ChatGPT settings. ", "تستخدم طلبات الذكاء الاصطناعي المؤهلة خطة ChatGPT الخاصة بك. يمكنك إدارة الاستخدام في إعدادات ChatGPT. ") + backgroundUseNote(),
                    fontSize = 14.sp, lineHeight = 20.sp, color = c.text2,
                )
            },
            confirmButton = { TextButton(onClick = { planWelcome = false }) { Text(tr("Got it", "حسناً"), color = c.text, fontSize = 15.sp) } },
            dismissButton = { TextButton(onClick = openUsage) { Text(tr("Manage usage", "إدارة الاستخدام"), color = c.textSub, fontSize = 15.sp) } },
        )
    }

    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val choose: (AuthMode) -> Unit = { mode ->
            scope.launch {
                settings.setAuthMode(mode)
                onAccountChanged()
            }
        }
        ProviderCards(account.mode, choose)
        when (account.mode) {
            AuthMode.CHATGPT -> {
                if (loginJob != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = c.text, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(tr("Finish signing in in your browser", "أكمل تسجيل الدخول في المتصفح"), Modifier.weight(1f), fontSize = 14.sp, color = c.text2)
                        PuButton(tr("Cancel", "إلغاء"), { loginJob?.cancel() }, kind = ButtonKind.OUTLINE, height = 40.dp, radius = 12.dp, fontSize = 14)
                    }
                } else if (account.chatGptSignedIn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("ChatGPT account", "حساب ChatGPT"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                            Text(account.email ?: tr("Signed in", "مسجل الدخول"), fontSize = 12.5.sp, color = c.textSub)
                            if (account.planEnabled) {
                                Text(
                                    tr("Using ChatGPT plan · Manage usage", "استخدام خطة ChatGPT · إدارة الاستخدام"),
                                    Modifier.clickable { openUsage() },
                                    fontSize = 12.5.sp, color = c.textSub, textDecoration = TextDecoration.Underline,
                                )
                            }
                            Text(
                                tr("Use a different account", "استخدام حساب آخر"),
                                Modifier
                                    .clickable(enabled = !signingOut, role = Role.Button) {
                                        com.lamsa.agent.app.AppGraph.runner.stop()
                                        startSignIn(null, false)
                                    }
                                    .padding(vertical = 6.dp),
                                fontSize = 12.5.sp, color = c.textSub, textDecoration = TextDecoration.Underline,
                            )
                        }
                        PuButton(tr("Sign out", "تسجيل الخروج"), {
                            signingOut = true
                            scope.launch(NonCancellable) {
                                com.lamsa.agent.app.AppGraph.runner.stop()
                                val confirmed = com.lamsa.agent.auth.PlanAuth(planStore, com.lamsa.agent.auth.PlanTokenClient(http)).signOut()
                                signingOut = false
                                onAccountChanged()
                                if (!confirmed) {
                                    val notice = tr(
                                        "Signed out on this phone, but OpenAI didn't confirm it ended the session. You can disconnect the app in ChatGPT Settings.",
                                        "تم تسجيل الخروج من هذا الهاتف، لكن لم تؤكد OpenAI إنهاء الجلسة. يمكنك فصل التطبيق من إعدادات ChatGPT.",
                                    )
                                    error = notice
                                    Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
                                }
                            }
                        }, kind = ButtonKind.OUTLINE, height = 40.dp, radius = 12.dp, enabled = !signingOut, loading = signingOut, fontSize = 14)
                    }
                    if (!account.planEnabled) {
                        Text(
                            tr("ChatGPT plan use isn't allowed for this sign-in. Allow it, or choose an API key above.", "استخدام خطة ChatGPT غير مسموح لهذا الحساب. اسمح به أو اختر مفتاح API من الأعلى."),
                            fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub,
                        )
                        PuButton(tr("Allow ChatGPT plan use", "السماح باستخدام خطة ChatGPT"), { startSignIn(null, true) }, Modifier.fillMaxWidth(), enabled = !signingOut)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tr("ChatGPT account", "حساب ChatGPT"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                        Text(
                            tr("Use your ChatGPT plan: the AI requests of this app use the usage included in your ChatGPT plan, managed in ChatGPT settings. You sign in in the browser.", "استخدم خطة ChatGPT الخاصة بك عبر تسجيل الدخول في المتصفح.") + " " + backgroundUseNote(),
                            fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub,
                        )
                    }
                    for (saved in savedAccounts) {
                        PuButton(tr("Continue with ChatGPT", "المتابعة باستخدام ChatGPT") + " · " + saved.label(savedAccounts), { startSignIn(saved, false) }, Modifier.fillMaxWidth())
                    }
                    if (savedAccounts.isEmpty()) {
                        PuButton(tr("Continue with ChatGPT", "المتابعة باستخدام ChatGPT"), { startSignIn(null, false) }, Modifier.fillMaxWidth())
                    } else {
                        PuButton(tr("Use a different ChatGPT account", "استخدام حساب ChatGPT آخر"), { startSignIn(null, false) }, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE)
                    }
                    Text(
                        tr("This app registers itself with OpenAI the first time you sign in, so OpenAI's consent page may say it hasn't verified this app. Continue only if you trust it.", "يسجّل التطبيق نفسه لدى OpenAI عند أول تسجيل دخول، لذا قد تظهر رسالة أن التطبيق غير موثق. تابع فقط إذا كنت تثق به."),
                        fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub,
                    )
                }
                error?.let { Text(it, fontSize = 12.5.sp, color = c.danger) }
            }
            AuthMode.COMPATIBLE -> CompatibleServerFields(settings, account, scope, onAccountChanged)
            AuthMode.API_KEY, AuthMode.CLAUDE, AuthMode.GROK, AuthMode.GEMINI -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val title = if (account.mode == AuthMode.API_KEY) tr("OpenAI API key", "مفتاح OpenAI API") else ModelProviders.label(account.mode) + tr(" API key", " · مفتاح API")
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Text(tr("The key is stored encrypted on this device.", "يُحفظ المفتاح مشفراً بشكل مستقل على هذا الجهاز."), fontSize = 12.5.sp, color = c.textSub)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val fieldShape = RoundedCornerShape(14.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(fieldShape)
                            .border(1.dp, c.inputBorder, fieldShape)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (keyText.isEmpty()) Text(ModelProviders.keyHint(account.mode), fontSize = 15.sp, color = c.textSub)
                        BasicTextField(
                            keyText,
                            { keyText = it; keySaved = false },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                            textStyle = TextStyle(fontFamily = PlexSans, fontSize = 15.sp, color = c.text),
                            cursorBrush = SolidColor(c.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    PuButton(if (keySaved) tr("Saved", "تم الحفظ") else tr("Save", "حفظ"), {
                        scope.launch {
                            settings.setProviderKey(account.mode, keyText)
                            keySaved = true
                            onAccountChanged()
                        }
                    }, height = 44.dp, radius = 12.dp, fontSize = 14)
                }
                if (account.mode == AuthMode.GEMINI) {
                    BestModelCard(settings, keyText, http, scope)
                }
            }
        }
        UsageSummary(onOpenUsage)
    }
}

/**
 * The sky-blue stage-9 card by the Google key: with a Google key, Lamsa picks the best model the
 * account's own catalog offers — no model name is hard-coded. "Check now" asks
 * [BestModelResolver], keeps the picked model as the followed default and shows the outcome (or the
 * failure reason) right on the card.
 */
@Composable
private fun BestModelCard(settings: com.lamsa.agent.app.SettingsStore, apiKey: String, http: okhttp3.OkHttpClient, scope: kotlinx.coroutines.CoroutineScope) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val bg = if (dark) android.graphics.Color.parseColor("#0B2A3A") else android.graphics.Color.parseColor("#E1F5FE")
    val fg = if (dark) android.graphics.Color.parseColor("#B3E5FC") else android.graphics.Color.parseColor("#01579B")
    val line = if (dark) android.graphics.Color.parseColor("#1F5675") else android.graphics.Color.parseColor("#81D4FA")
    val skyBg = androidx.compose.ui.graphics.Color(bg)
    val skyFg = androidx.compose.ui.graphics.Color(fg)
    val skyLine = androidx.compose.ui.graphics.Color(line)
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skyBg)
            .border(1.dp, skyLine, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            tr("With a Google key, Lamsa automatically picks the best model available to your account.", "عند استعمال مفتاح Google، تختار لمسة تلقائيًا أفضل نموذج متاح لحسابك."),
            fontSize = 13.sp, lineHeight = 18.sp, color = skyFg,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PuButton(
                if (checking) tr("Checking…", "جارٍ التحقق…") else tr("Check now", "تحقق الآن"),
                {
                    if (!checking && apiKey.isNotBlank()) {
                        checking = true
                        status = null
                        scope.launch {
                            val resolver = com.lamsa.agent.models.BestModelResolver(fetch = { url ->
                                withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    http.newCall(okhttp3.Request.Builder().url(url).header("x-goog-api-key", apiKey).build())
                                        .execute().use { resp ->
                                            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
                                            resp.body?.string().orEmpty()
                                        }
                                }
                            })
                            val outcome = resolver.best(apiKey, com.lamsa.agent.models.BestModelPurpose.TEXT)
                            status = outcome.model
                                ?: (tr("Couldn't pick a model: ", "تعذّر اختيار نموذج: ") + (outcome.reason ?: ""))
                            outcome.model?.let { settings.rememberListedModels(AuthMode.GEMINI, listOf(it)) }
                            checking = false
                        }
                    }
                },
                height = 36.dp, radius = 10.dp, fontSize = 13,
            )
            status?.let {
                Text(it, Modifier.weight(1f), fontSize = 12.5.sp, color = skyFg, maxLines = 2)
            }
        }
    }
}

/** Settings for [AuthMode.COMPATIBLE]: each provider preset stores its own independent encrypted API key. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompatibleServerFields(
    settings: SettingsStore,
    account: AccountInfo,
    scope: CoroutineScope,
    onAccountChanged: () -> Unit,
) {
    val c = pu
    val context = LocalContext.current
    var urlText by rememberSaveable { mutableStateOf(account.compatibleBaseUrl) }
    var keyText by rememberSaveable { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<String?>(null) }
    var probeStatus by remember { mutableStateOf<String?>(null) }
    var probeFailed by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var probing by remember { mutableStateOf(false) }
    var revealKey by rememberSaveable { mutableStateOf(false) }
    val savedProviders by settings.compatibleProviders.collectAsState(emptyList())

    fun openExternal(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, tr("Couldn't open the browser"), Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(context, tr("Couldn't open the browser"), Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        val savedUrl = settings.compatibleBaseUrl.first()
        urlText = savedUrl
        keyText = settings.compatibleKeyForUrl(savedUrl)
    }

    val preset = com.lamsa.agent.app.CompatibleEndpoints.PRESETS.firstOrNull { it.baseUrl == urlText.trim() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr("OpenAI-compatible API", "واجهة OpenAI المتوافقة"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
        Text(
            tr(
                "Each provider (OpenRouter, Groq, NVIDIA NIM, DeepSeek, Ollama…) keeps its own independent encrypted API key. Pick a provider, paste its key, and tap Save.",
                "يحفظ كل مزوّد (OpenRouter، Groq، NVIDIA NIM، DeepSeek، Ollama…) مفتاح API مشفراً ومستقلاً خاصاً به. اختر المزوّد ثم أدخل مفتاحه واضغط حفظ.",
            ),
            fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub,
        )
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (p in com.lamsa.agent.app.CompatibleEndpoints.PRESETS) {
            val on = p == preset
            val chipShape = RoundedCornerShape(10.dp)
            Text(
                p.name,
                Modifier
                    .clip(chipShape)
                    .background(if (on) c.accentSoft else Color.Transparent)
                    .border(1.dp, if (on) c.accentBorder else c.inputBorder, chipShape)
                    .clickable(role = Role.Button) {
                        urlText = p.baseUrl
                        saved = false
                        urlError = null
                        fetchedModels = emptyList()
                        probeStatus = null
                        scope.launch { keyText = settings.compatibleKeyForUrl(p.baseUrl) }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                fontSize = 13.5.sp, color = if (on) c.accentText else c.text2,
            )
        }
        for (savedUrl in savedProviders.filter { savedEndpoint ->
            com.lamsa.agent.app.CompatibleEndpoints.PRESETS.none { it.baseUrl == savedEndpoint }
        }) {
            val on = urlText.trim() == savedUrl
            val chipShape = RoundedCornerShape(10.dp)
            Text(
                com.lamsa.agent.app.CompatibleEndpoints.displayHost(savedUrl),
                Modifier
                    .clip(chipShape)
                    .background(if (on) c.accentSoft else Color.Transparent)
                    .border(1.dp, if (on) c.accentBorder else c.inputBorder, chipShape)
                    .clickable(role = Role.Button) {
                        urlText = savedUrl
                        saved = false
                        urlError = null
                        fetchedModels = emptyList()
                        probeStatus = null
                        scope.launch { keyText = settings.compatibleKeyForUrl(savedUrl) }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                fontSize = 13.sp, color = if (on) c.accentText else c.text2,
            )
        }
    }
    Text(
        tr(
            "FreeLLMAPI is self-hosted, not a hosted inference API. Use the official live catalog for current provider names, URLs, and availability; counts can change.",
            "FreeLLMAPI موجّه تستضيفه بنفسك وليس واجهة استدلال مستضافة. استخدم الفهرس الرسمي المباشر لأسماء المزوّدين وروابطهم وإتاحتهم الحالية؛ الأعداد قد تتغير.",
        ),
        Modifier
            .fillMaxWidth()
            .clickable { openExternal(com.lamsa.agent.app.CompatibleEndpoints.FREELLMAPI_CATALOG_URL) }
            .padding(vertical = 6.dp),
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = c.accentText,
        textDecoration = TextDecoration.Underline,
    )
    Text(
        tr("Provider API definitions · source", "تعريفات واجهات المزوّدين · المصدر"),
        Modifier
            .fillMaxWidth()
            .clickable { openExternal(com.lamsa.agent.app.CompatibleEndpoints.FREELLMAPI_PROVIDER_SOURCE_URL) }
            .padding(vertical = 6.dp),
        fontSize = 12.sp,
        color = c.accentText,
        textDecoration = TextDecoration.Underline,
    )

    CompatibleField(urlText, { urlText = it; saved = false; urlError = null }, "https://…/v1", secret = false)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            CompatibleField(
                keyText,
                { keyText = it; saved = false },
                if (preset?.needsKey == false) {
                    tr("API key (leave empty for a local server)", "مفتاح API (اتركه فارغاً للخادم المحلي)")
                } else {
                    preset?.let { tr("${it.name} API key", "مفتاح ${it.name} API") } ?: tr("API key", "مفتاح API")
                },
                secret = true,
                reveal = revealKey,
            )
        }
        Text(
            if (revealKey) "◉" else "◉̸",
            Modifier.clickable(role = Role.Button) { revealKey = !revealKey }.padding(10.dp),
            fontSize = 19.sp,
            color = c.textSub,
        )
    }

    val ollamaNumCtx by settings.ollamaNumCtx.collectAsState(8192)
    val ollamaKeepAlive by settings.ollamaKeepAlive.collectAsState("10m")
    val infTemp by settings.inferenceTemperature.collectAsState(0.2f)
    val infMaxTokens by settings.inferenceMaxTokens.collectAsState(0)
    var numCtxText by rememberSaveable(ollamaNumCtx) { mutableStateOf(ollamaNumCtx.toString()) }
    var keepAliveText by rememberSaveable(ollamaKeepAlive) { mutableStateOf(ollamaKeepAlive) }
    var tempText by rememberSaveable(infTemp) { mutableStateOf(infTemp.toString()) }
    var maxTokensText by rememberSaveable(infMaxTokens) { mutableStateOf(infMaxTokens.toString()) }
    val apiEngine = remember { com.lamsa.agent.model.UnifiedMultiApiEngine() }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr("Temperature (0.0 - 2.0)", "درجة الإبداع (Temperature)"), fontSize = 11.sp, color = c.textSub)
            CompatibleField(tempText, { tempText = it; saved = false }, "0.2", secret = false)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr("Max Tokens (0 = provider default)", "الحد الأقصى للتوكنز (0 = الافتراضي للمزوّد)"), fontSize = 11.sp, color = c.textSub)
            CompatibleField(maxTokensText, { maxTokensText = it; saved = false }, "0 = auto", secret = false)
        }
    }

    urlError?.let { Text(it, fontSize = 12.5.sp, color = c.danger) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PuButton(
            if (saved) tr("Saved", "تم الحفظ") else tr("Save", "حفظ"),
            {
                when (val parsed = com.lamsa.agent.app.CompatibleEndpoints.parse(urlText)) {
                    is com.lamsa.agent.app.CompatibleEndpoints.Parsed.Ok -> scope.launch {
                        settings.setCompatibleBaseUrl(parsed.baseUrl)
                        settings.setCompatibleKeyForUrl(parsed.baseUrl, keyText)
                        numCtxText.toIntOrNull()?.let { settings.setOllamaNumCtx(it) }
                        if (keepAliveText.isNotBlank()) settings.setOllamaKeepAlive(keepAliveText)
                        tempText.toFloatOrNull()?.let { settings.setInferenceTemperature(it) }
                        maxTokensText.toIntOrNull()?.let { settings.setInferenceMaxTokens(it) }
                        urlText = parsed.baseUrl
                        saved = true
                        onAccountChanged()
                    }
                    com.lamsa.agent.app.CompatibleEndpoints.Parsed.NeedsHttps -> urlError = tr(
                        "Plain http works for localhost and private LAN IPs (Ollama / LM Studio). Use https for public servers.",
                        "يعمل http مع الخادم المحلي والشبكة المحلية LAN فقط. استخدم https للخوادم العامة.",
                    )
                    com.lamsa.agent.app.CompatibleEndpoints.Parsed.Invalid -> urlError =
                        tr("Enter the server address, e.g. https://integrate.api.nvidia.com/v1", "أدخل عنوان الخادم مثل https://integrate.api.nvidia.com/v1")
                }
            },
            Modifier.weight(1f),
            height = 44.dp,
            radius = 12.dp,
            fontSize = 14,
        )
        PuButton(
            if (probing) tr("Fetching…", "جارٍ الجلب…") else tr("Fetch Models", "جلب النماذج"),
            {
                if (!probing && urlText.isNotBlank()) {
                    probing = true
                    probeStatus = null
                    probeFailed = false
                    scope.launch {
                        val isOllama = urlText.contains("11434") || urlText.contains("ollama", ignoreCase = true)
                        val proto = if (isOllama) {
                            com.lamsa.agent.model.ProviderProtocol.OLLAMA_NDJSON
                        } else {
                            com.lamsa.agent.model.ProviderProtocol.OPENAI_SSE
                        }
                        apiEngine.fetchModels(urlText.trim(), keyText.trim(), proto).fold(
                            onSuccess = { list ->
                                fetchedModels = list
                                probeFailed = false
                                probeStatus = if (list.isEmpty()) {
                                    tr("No models returned from endpoint.", "لم يُعثر على نماذج من هذا الخادم.")
                                } else {
                                    tr(
                                        "Fetched ${list.size} model(s). Tap a model below to select it.",
                                        "تم جلب ${list.size} نموذجاً. اضغط على أي نموذج لاختياره.",
                                    )
                                }
                            },
                            onFailure = { err ->
                                fetchedModels = emptyList()
                                probeFailed = true
                                probeStatus = tr("Fetch failed: ${err.message}", "فشل الجلب: ${err.message}")
                            },
                        )
                        probing = false
                    }
                }
            },
            Modifier.weight(1f),
            kind = ButtonKind.OUTLINE,
            height = 44.dp,
            radius = 12.dp,
            fontSize = 14,
        )
    }

    if (fetchedModels.isNotEmpty()) {
        val selectedModel by settings.model.collectAsState("")
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (modelId in fetchedModels.take(18)) {
                val active = selectedModel == modelId
                val chipShape = RoundedCornerShape(10.dp)
                Text(
                    modelId,
                    Modifier
                        .clip(chipShape)
                        .background(if (active) c.accentSoft else Color.Transparent)
                        .border(1.dp, if (active) c.accentBorder else c.inputBorder, chipShape)
                        .clickable(role = Role.Button) {
                            scope.launch {
                                val parsed = com.lamsa.agent.app.CompatibleEndpoints.parse(urlText)
                                if (parsed is com.lamsa.agent.app.CompatibleEndpoints.Parsed.Ok) {
                                    settings.setCompatibleBaseUrl(parsed.baseUrl)
                                    settings.setCompatibleKeyForUrl(parsed.baseUrl, keyText)
                                    urlText = parsed.baseUrl
                                    saved = true
                                }
                                settings.setModel(modelId)
                                probeStatus = tr("Active model: $modelId", "النموذج النشط: $modelId")
                                onAccountChanged()
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    fontSize = 12.sp,
                    color = if (active) c.accentText else c.text2,
                )
            }
        }
    }

    if (urlText.contains("11434") || urlText.contains("ollama", ignoreCase = true) || urlText.contains("1234")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                CompatibleField(numCtxText, { numCtxText = it; saved = false }, "Ollama num_ctx (8192)", secret = false)
            }
            Box(Modifier.weight(1f)) {
                CompatibleField(keepAliveText, { keepAliveText = it; saved = false }, "keep_alive (10m)", secret = false)
            }
        }
    }

    probeStatus?.let {
        Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = if (probeFailed) c.danger else c.textSub)
    }
    if (account.compatibleBaseUrl.isNotBlank() && !account.hasModel) {
        Text(
            tr("Next, choose a model from the list above or the model menu on the chat screen.", "الآن اختر نموذجاً من القائمة أعلاه أو من قائمة النماذج في شاشة المحادثة."),
            fontSize = 12.5.sp, lineHeight = 18.sp, color = c.textSub,
        )
    }
}

@Composable
internal fun CompatibleField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean,
    reveal: Boolean = false,
) {
    val c = pu
    val fieldShape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(fieldShape)
            .border(1.dp, c.inputBorder, fieldShape)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, fontSize = 15.sp, color = c.textSub, maxLines = 1)
        BasicTextField(
            value,
            onChange,
            singleLine = true,
            visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri, autoCorrectEnabled = false),
            textStyle = TextStyle(fontFamily = PlexSans, fontSize = 15.sp, color = c.text),
            cursorBrush = SolidColor(c.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun UsageSummary(onOpenUsage: () -> Unit) {
    val c = pu
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = tr("View usage", "عرض الاستخدام"), onClick = onOpenUsage)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tr("Usage", "الاستخدام"), Modifier.weight(1f), fontSize = 14.sp, color = c.text)
        Text("›", fontSize = 13.5.sp, color = c.textSub)
    }
}

/** One card per provider, three to a row, the active one outlined. */
@Composable
private fun ProviderCards(selected: AuthMode, onChoose: (AuthMode) -> Unit) {
    val c = pu
    val providers = listOf(
        Triple(AuthMode.CHATGPT, "openai", "ChatGPT" to tr("Subscription", "اشتراك")),
        Triple(AuthMode.API_KEY, "openai", "OpenAI" to tr("API key", "مفتاح API")),
        Triple(AuthMode.CLAUDE, "claude", "Claude" to "Anthropic"),
        Triple(AuthMode.GEMINI, "gemini", "Gemini" to "Google"),
        Triple(AuthMode.GROK, "grok", "Grok" to "xAI"),
        Triple(AuthMode.COMPATIBLE, "compatible", tr("Other", "أخرى") to tr("Your server", "خادمك")),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        providers.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (mode, brand, names) ->
                    val on = mode == selected
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (on) c.accentSoft else c.bg)
                            .border(if (on) 1.5.dp else 1.dp, if (on) c.accent else c.line, shape)
                            .selectable(selected = on, role = Role.RadioButton) { onChoose(mode) }
                            .padding(vertical = 12.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BrandIconBadge(brand, names.first.take(1), size = 38.dp)
                        Text(names.first, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
                        Text(names.second, fontSize = 10.5.sp, color = c.textSub, maxLines = 1)
                    }
                }
            }
        }
    }
}
