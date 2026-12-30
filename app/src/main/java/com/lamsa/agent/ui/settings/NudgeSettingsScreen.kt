package com.lamsa.agent.ui.settings

import com.lamsa.agent.i18n.tr
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.app.QuietHours
import com.lamsa.agent.proactive.Heartbeat
import com.lamsa.agent.proactive.NudgeKind
import kotlinx.coroutines.launch
import com.lamsa.agent.proactive.NudgeLog
import com.lamsa.agent.proactive.NudgeTimes
import com.lamsa.agent.proactive.ProactiveSystem
import com.lamsa.agent.ui.theme.IconBtn
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.PuRadio
import com.lamsa.agent.ui.theme.PuSwitch
import com.lamsa.agent.ui.theme.pu
import java.time.LocalTime

/** Choices of the board's value rows. */
private val BRIEFING_TIMES = listOf(6 to 30, 7 to 0, 7 to 30, 8 to 0, 8 to 30, 9 to 0).map { (h, m) -> LocalTime.of(h, m) }
private val DAILY_MAX = listOf(3, 6, 10)

private enum class NudgeDialog { BRIEFING, QUIET, MAX }

/**
 */
@Composable
fun NudgeSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = pu
    val context = LocalContext.current
    val system = remember { ProactiveSystem.get(context) }
    val settings by system.prefs.settings.collectAsState()
    val quiet by AppGraph.settings.quietHours.collectAsState(QuietHours())
    val scope = rememberCoroutineScope()
    val log by system.log.entries.collectAsState()
    val week = remember(log) { NudgeLog.sentThisWeek(log, System.currentTimeMillis()) }
    var dialog by remember { mutableStateOf<NudgeDialog?>(null) }
    // Leave times and the briefing's weather take a location fix from the background: say so once if it is not allowed.
    var locationHint by remember {
        mutableStateOf(
            !system.prefs.locationHintSeen &&
                context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED,
        )
    }
    fun closeHint() {
        system.prefs.locationHintSeen = true
        locationHint = false
    }

    fun changed(block: () -> Unit) {
        block()
        system.changed()
    }

    Column(modifier.fillMaxSize().background(c.bg).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(start = 6.dp, end = 6.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(PuIcons.Back, tr("Back"), onBack)
            Text(tr("Proactive help"), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text, textAlign = TextAlign.Center)
            Spacer(Modifier.width(44.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                buildAnnotatedString {
                    append(tr("I tell you before you have to ask. This week I looked after "))
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.text)) { append("$week") }
                    append(tr(" things, and I'll cut back on what you keep skipping."))
                },
                Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                fontSize = 13.sp,
                lineHeight = 19.5.sp,
                color = c.textSub,
            )
            if (locationHint && (NudgeKind.LEAVE in settings.enabled || NudgeKind.BRIEFING in settings.enabled)) {
                LocationHint(
                    onOpen = {
                        closeHint()
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                    onClose = { closeHint() },
                )
            }
            HeartbeatCard()
            Group {
                NudgeKind.entries.forEachIndexed { i, kind ->
                    val briefing = kind == NudgeKind.BRIEFING
                    KindRow(
                        kind,
                        sub = if (briefing) "${kind.sub} — " else kind.sub,
                        time = if (briefing) NudgeTimes.format(settings.briefingAt) else null,
                        checked = kind in settings.enabled,
                        first = i == 0,
                        onTime = { dialog = NudgeDialog.BRIEFING },
                    ) { on -> changed { system.prefs.setEnabled(kind, on) } }
                }
            }
            Text(tr("Do not disturb"), Modifier.padding(start = 4.dp, top = 6.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.textSub)
            Group {
                ValueLine(tr("Quiet hours"), quietLabel(quiet), first = true) { dialog = NudgeDialog.QUIET }
                ValueLine(tr("Daily maximum"), tr("${settings.maxPerDay}")) { dialog = NudgeDialog.MAX }
            }
        }
    }

    when (dialog) {
        NudgeDialog.BRIEFING -> Choices(
            tr("Morning briefing time"),
            BRIEFING_TIMES.map { NudgeTimes.format(it) },
            BRIEFING_TIMES.indexOf(settings.briefingAt),
            onDismiss = { dialog = null },
        ) { i -> changed { system.prefs.setBriefingAt(BRIEFING_TIMES[i]) } }
        NudgeDialog.QUIET -> Choices(
            tr("Quiet hours"),
            QUIET_OPTIONS.map { quietLabel(it) },
            QUIET_OPTIONS.indexOf(quiet),
            onDismiss = { dialog = null },
        ) { i ->
            scope.launch {
                AppGraph.settings.setQuietHours(QUIET_OPTIONS[i])
                system.changed()
            }
        }
        NudgeDialog.MAX -> Choices(
            tr("Daily maximum"),
            DAILY_MAX.map { tr("$it") },
            DAILY_MAX.indexOf(settings.maxPerDay),
            onDismiss = { dialog = null },
        ) { i -> changed { system.prefs.setMaxPerDay(DAILY_MAX[i]) } }
        null -> Unit
    }
}


@Composable
private fun LocationHint(onOpen: () -> Unit, onClose: () -> Unit) {
    val c = pu
    Group {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(tr("Location must be set to Allow all the time"), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text)
            Text(
                tr("Leave-time alerts and the briefing's weather use your location when the app isn't open. It isn't allowed right now, so those two stay quiet."),
                Modifier.padding(top = 2.dp),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = c.textSub,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClose) { Text(tr("Close"), color = c.textSub) }
                TextButton(onClick = onOpen) { Text(tr("Permission settings"), color = c.text, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(pu.surface).border(1.dp, pu.line, shape)) { content() }
}

@Composable
private fun Divider(first: Boolean) {
    if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(pu.lineSoft))
}

@Composable
private fun KindRow(
    kind: NudgeKind,
    sub: String,
    time: String?,
    checked: Boolean,
    first: Boolean,
    onTime: () -> Unit,
    onChange: (Boolean) -> Unit,
) {
    val c = pu
    Divider(first)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .then(if (time != null) Modifier.clickable(role = Role.Button, onClickLabel = tr("Change time"), onClick = onTime) else Modifier),
        ) {
            Text(kind.label, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text)
            Text(
                buildAnnotatedString {
                    append(sub)
                    if (time != null) withStyle(MonoStyle.toSpanStyle().copy(color = c.text)) { append(time) }
                },
                Modifier.padding(top = 2.dp),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = c.textSub,
            )
        }
        PuSwitch(checked, onChange, "${kind.label} ${if (checked) tr("on") else tr("off")}")
    }
}

@Composable
private fun ValueLine(title: String, value: String, first: Boolean = false, onClick: () -> Unit) {
    val c = pu
    Divider(first)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text)
        Text(value, style = MonoStyle, fontSize = 14.sp, color = c.text)
    }
}

@Composable
private fun Choices(title: String, options: List<String>, selected: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val c = pu
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text) },
        text = {
            Column {
                options.forEachIndexed { i, label ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(selected = i == selected, role = Role.RadioButton) {
                                onPick(i)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PuRadio(i == selected)
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MonoStyle, fontSize = 15.sp, color = c.text)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close"), color = c.text) } },
    )
}

/** The model-driven watch: Lamsa looks over what is new and writes first when it matters. */
@Composable
private fun HeartbeatCard() {
    val c = pu
    val context = LocalContext.current
    var on by remember { mutableStateOf(Heartbeat.enabled(context)) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().background(c.accentSoft, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Lamsa writes first", "لمسة تراسلك أولاً"), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
            PuSwitch(
                on,
                { value ->
                    on = value
                    Heartbeat.setEnabled(context, value)
                },
                tr("Lamsa writes first", "لمسة تراسلك أولاً"),
            )
        }
        Text(
            tr(
                "Every hour it reviews new notifications and your next day's calendar with your model, and tells you only what needs you: a changed flight or appointment, an important message, something forgotten. Also sent to your Telegram bot if linked. Uses your model's credits.",
                "كل ساعة تراجع الإشعارات الجديدة ومواعيد الغد بنموذجك، وتخبرك فقط بما يحتاجك: رحلة أو موعد تغيّر، رسالة مهمة، أمر نسيته. وترسله إلى بوت تيليغرام إن ربطته. تستهلك من رصيد النموذج.",
            ),
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
            color = c.textSub,
        )
        if (on) {
            Text(
                tr("Check now", "افحص الآن"),
                Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { Heartbeat.checkNow(context) }.padding(vertical = 4.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.accentText,
            )
        }
    }
}
