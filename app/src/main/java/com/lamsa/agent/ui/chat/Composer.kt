package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.i18n.tr
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AgentMode
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.ui.theme.IconBtn
import com.lamsa.agent.ui.theme.PlexSans
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.SendCircle
import com.lamsa.agent.ui.theme.StopCircle
import com.lamsa.agent.ui.theme.pu
import com.lamsa.agent.ui.voice.VoiceBar
import com.lamsa.agent.ui.voice.rememberDraftVoiceInput

/**
 * The pill-shaped input from the boards: the + attach button (× while the attach sheet is open), multi-line
 * text, 🎤, and a 44dp round send button that becomes ■ stop while the agent runs. Typing while it runs steers
 * it (the small arrow sends the text). [hasAttachments] lets a message without text be sent.
 * 🎤 listens in place. The pill turns into [VoiceBar] (waveform, live words, × and ✓) and returns the
 * recognised segment to the editable draft.
 */
@Composable
fun Composer(
    conversationId: Long?,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onAppendSpeech: (String) -> Unit,
    placeholder: String,
    running: Boolean,
    showMic: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    attachOpen: Boolean = false,
    onAttach: (() -> Unit)? = null,
    hasAttachments: Boolean = false,
    /** U3: bumped by the attach sheet's dictation tile to start/stop in-place dictation. */
    dictateTrigger: Int = 0,
) {
    val c = pu
    val voice = key(conversationId) {
        rememberDraftVoiceInput(onAppendSpeech, enabled = showMic)
    }
    val listening = voice.state.active
    // A confirmation hides the mic. Keep the words that were already visible.
    LaunchedEffect(voice, showMic) { if (!showMic) voice.interrupt() }
    LaunchedEffect(dictateTrigger) { if (dictateTrigger > 0) voice.toggle() }
    val hasText = value.text.isNotBlank()
    val shape = RoundedCornerShape(26.dp)
    val border by animateColorAsState(
        when {
            listening -> c.accentBorder
            running -> c.line
            else -> c.inputBorder
        },
        label = "composerBorder",
    )
    Box(
        modifier
            .fillMaxWidth()
            .then(if (running) Modifier.shadow(3.dp, shape, ambientColor = c.text, spotColor = c.text) else Modifier)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, border, shape)
            .padding(5.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            ModeSelector(conversationId, running)
            AnimatedContent(
            targetState = listening,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f)) togetherWith fadeOut(tween(150))
            },
            label = "composerVoice",
        ) { active ->
            if (active) {
                VoiceBar(voice.state, onCancel = voice::cancel, onDone = voice::done, onRetry = voice::toggle)
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (onAttach != null) AttachButton(attachOpen, onAttach)
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .padding(start = if (onAttach != null) 4.dp else 12.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (value.text.isEmpty()) {
                            Text(placeholder, fontSize = 16.sp, lineHeight = 22.sp, color = c.textSub, maxLines = 1)
                        }
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .semantics { contentDescription = placeholder },
                            textStyle = TextStyle(fontFamily = PlexSans, fontSize = 16.sp, lineHeight = 22.sp, color = c.text),
                            cursorBrush = SolidColor(c.accent),
                            maxLines = 6,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        )
                    }
                    if (running && hasText) IconBtn(PuIcons.Send, tr("Send instruction", "إرسال التوجيه"), onSend, tint = c.text, iconSize = 20.dp)
                    if (running) StopCircle(onStop) else SendCircle(onSend, enabled = hasText || hasAttachments)
                }
            }
        }
        }
    }
}

/**
 * Compact PLAN/BUILD selector inside the composer (directive §3): two small chips, no overlay, no card.
 * [AgentMode.PLAN] runs read-only at the executor layer; [AgentMode.BUILD] executes the saved plan.
 */
@Composable
private fun ModeSelector(conversationId: Long?, running: Boolean) {
    val mode by AppGraph.agentMode.collectAsState(AgentMode.BUILD)
    val c = pu
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ModeChip(
            selected = mode == AgentMode.PLAN,
            icon = PuIcons.Route,
            label = tr("Plan", "تخطيط"),
            contentDescription = tr("Plan mode: read-only research and planning", "وضع التخطيط: بحث وتخطيط للقراءة فقط"),
            onClick = { AppGraph.agentMode.value = AgentMode.PLAN },
            selectedColor = c.accent,
            unselectedColor = c.bg,
        )
        ModeChip(
            selected = mode == AgentMode.BUILD,
            icon = PuIcons.Bolt,
            label = tr("Build", "تنفيذ"),
            contentDescription = tr("Build mode: executes with tools", "وضع التنفيذ: ينفذ المهام باستخدام الأدوات"),
            onClick = { AppGraph.agentMode.value = AgentMode.BUILD },
            selectedColor = c.primary,
            unselectedColor = c.bg,
        )
        // A plan was written in this conversation: one tap leaves plan mode and runs it.
        if (mode == AgentMode.PLAN && conversationId != null && !running) {
            Spacer(Modifier.weight(1f))
            val command = tr("Execute the plan above", "نفّذ الخطة أعلاه")
            ModeChip(
                selected = true,
                icon = PuIcons.Check,
                label = tr("Execute plan", "نفّذ الخطة"),
                contentDescription = tr("Execute the plan", "تنفيذ الخطة"),
                onClick = {
                    AppGraph.agentMode.value = AgentMode.BUILD
                    AppGraph.runner.send(conversationId, command, com.lamsa.agent.app.Source.APP)
                },
                selectedColor = c.primary,
                unselectedColor = c.bg,
            )
        }
    }
}

@Composable
private fun ModeChip(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    selectedColor: Color,
    unselectedColor: Color,
) {
    val c = pu
    val chipShape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .clip(chipShape)
            .background(if (selected) selectedColor.copy(alpha = 0.22f) else unselectedColor)
            .border(1.dp, if (selected) selectedColor else c.lineSoft, chipShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) selectedColor else c.textSub,
            modifier = Modifier.size(13.dp),
        )
        Text(
            label,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontFamily = PlexSans,
            color = if (selected) c.text else c.textSub,
        )
    }
}


@Composable
private fun AttachButton(open: Boolean, onClick: () -> Unit) {
    val c = pu
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (open) c.primary else c.bg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (open) tr("Close attachments", "إغلاق المرفقات") else tr("Attach screen, photo or file", "إرفاق الشاشة أو صورة أو ملف") },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (open) PuIcons.Close else PuIcons.Plus,
            contentDescription = null,
            tint = if (open) c.onPrimary else c.text,
            modifier = Modifier.size(if (open) 18.dp else 20.dp),
        )
    }
}


/**
 * Live voice is not tied to one account: a Google key opens the realtime socket, and every other provider
 * (ChatGPT signed in, API key, Claude, Grok, compatible) gets the universal listen-ask-speak loop.
 */
@Composable
internal fun liveVoiceReady(): Boolean {
    val mode by AppGraph.settings.authMode.collectAsState(AuthMode.CHATGPT)
    val key by AppGraph.settings.providerKey(mode).collectAsState("")
    return mode == AuthMode.CHATGPT || key.isNotBlank()
}

