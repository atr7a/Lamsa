package com.lamsa.agent.ui.chat

import com.lamsa.agent.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.time.Instant
import com.lamsa.agent.chat.Conversation
import com.lamsa.agent.proactive.NudgeAction
import com.lamsa.agent.proactive.NudgeLog
import com.lamsa.agent.proactive.SentNudge
import com.lamsa.agent.today.TodayTile
import com.lamsa.agent.ui.home.NudgeCards
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay
import java.time.ZoneId

/** A home quick action: tapping it puts [prompt] into the input. */
data class QuickAction(
    val label: String,
    val prompt: String,
    val icon: () -> ImageVector,
    val accent: Boolean = false,
    /** Board UnfoldedHome's one-row label. */
    val short: String = label,
)

val QUICK_ACTIONS get() = listOf(
    QuickAction(tr("Research something", "ابحث وحلّل"), tr("Search the web, open the best sources and give me a clear summary about: ", "ابحث في الويب وافتح أفضل المصادر ولخّص لي بوضوح عن: "), { PuIcons.Search }, accent = true, short = tr("Research", "بحث")),
    QuickAction(tr("Plan a task", "خطّط لمهمة"), tr("Make a step-by-step plan first, then wait for me: ", "ضع خطة بالخطوات أولاً ثم انتظرني: "), { PuIcons.Route }, short = tr("Plan", "خطة")),
    QuickAction(tr("Use my phone", "نفّذ في هاتفي"), tr("Open the app and do this for me: ", "افتح التطبيق ونفّذ هذا عني: "), { PuIcons.Phone }, short = tr("Phone", "الهاتف")),
    QuickAction(tr("Sum up alerts", "لخّص إشعاراتي"), tr("Summarize my unread notifications", "لخّص إشعاراتي غير المقروءة"), { PuIcons.Lines }, short = tr("Alerts", "التنبيهات")),
    QuickAction(tr("Add an appointment", "أضف موعداً"), tr("Add an appointment to my calendar: ", "أضف موعداً إلى تقويمي: "), { PuIcons.Calendar }, short = tr("Events", "المواعيد")),
    QuickAction(tr("Tidy my files", "رتّب ملفاتي"), tr("Tidy up my Downloads folder", "رتّب مجلد التنزيلات"), { PuIcons.Folder }, short = tr("Files", "الملفات")),
)

/** From this width the home takes board UnfoldedHome's layout (the unfolded two-pane chat column). */
private val WIDE_HOME = 520.dp

/**
 * the latest conversation. Without nudges and tiles it is the plain home.
 */
@Composable
fun HomeContent(
    latest: Conversation?,
    onQuickAction: (QuickAction) -> Unit,
    onContinue: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** TodaySummary's tiles; empty draws none. */
    tiles: List<TodayTile> = emptyList(),
    tileActions: TodayTileActions = TodayTileActions(),

    nudgeLog: List<SentNudge> = emptyList(),
    onNudgeAction: (SentNudge, NudgeAction) -> Unit = { _, _ -> },
    onNudgeClose: (SentNudge) -> Unit = {},
) {
    val c = pu
    val zone = remember { ZoneId.systemDefault() }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000L - value % 60_000L)
        }
    }
    BoxWithConstraints(modifier) {
        val wide = maxWidth >= WIDE_HOME
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (wide) 18.dp else 22.dp),
        ) {
            HomeHero(now, zone)

            latest?.let { conversation ->
                ContinueConversationCard(
                    conversation = conversation,
                    now = now,
                    zone = zone,
                    onClick = { onContinue(conversation.id) },
                )
            }

            val nudges = remember(nudgeLog, now) { NudgeLog.active(nudgeLog, now) }
            if (nudges.isNotEmpty()) NudgeCards(nudges, now, onNudgeAction, onNudgeClose)

            if (tiles.isNotEmpty()) {
                Text(tr("From your phone", "من هاتفك"), Modifier.padding(horizontal = 4.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                if (wide) TodayTilesWide(tiles, tileActions) else TodayTiles(tiles, tileActions)
            }

            if (wide) {
                Text(tr("Quick actions", "إجراءات سريعة"), Modifier.padding(horizontal = 4.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (qa in QUICK_ACTIONS) QuickTile(qa, Modifier.weight(1f).fillMaxHeight(), label = qa.short) { onQuickAction(qa) }
                }
            } else {
                SuggestionList(onQuickAction)
            }

        }
    }
}

/** The greeting over a soft glow of the brand accent. */
@Composable
private fun HomeHero(now: Long, zone: ZoneId) {
    val c = pu
    val hour = remember(now, zone) { Instant.ofEpochMilli(now).atZone(zone).hour }
    val greeting = when (hour) {
        in 5..11 -> tr("Good morning", "صباح الخير")
        in 12..17 -> tr("Good afternoon", "مساء الخير")
        else -> tr("Good evening", "مساء النور")
    }
    val pulse = rememberInfiniteTransition(label = "orb")
    val breath by pulse.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(2600), RepeatMode.Reverse),
        label = "breath",
    )
    Column(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(84.dp)
                    .graphicsLayer { scaleX = breath; scaleY = breath }
                    .background(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.35f), Color.Transparent)), CircleShape),
            )
            Box(Modifier.size(46.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
                Icon(PuIcons.Sparkle, contentDescription = null, tint = c.accent, modifier = Modifier.size(24.dp))
            }
        }
        Text(greeting, fontSize = 27.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = c.text)
        Text(tr("What should I do for you?", "ماذا أنجز لك؟"), fontSize = 15.sp, color = c.textSub)
        Text(homeDateLine(now, zone), style = MonoStyle, fontSize = 11.sp, color = c.textSub)
    }
}

/** One quiet list instead of a grid of boxes; rows arrive one after the other. */
@Composable
private fun SuggestionList(onQuickAction: (QuickAction) -> Unit) {
    val c = pu
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val actions = QUICK_ACTIONS
    var shown by rememberSaveable { mutableStateOf(false) }
    val entering = remember { !shown }
    LaunchedEffect(Unit) { shown = true }
    Column {
        actions.forEachIndexed { index, qa ->
            val progress = remember { Animatable(if (entering) 0f else 1f) }
            LaunchedEffect(Unit) {
                if (progress.value < 1f) progress.animateTo(1f, tween(durationMillis = 260, delayMillis = index * 45))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress.value
                        translationY = (1f - progress.value) * 18.dp.toPx()
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClickLabel = tr("Put an example in the input", "إدراج مثال في حقل الكتابة")) { onQuickAction(qa) }
                    .padding(horizontal = 6.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Icon(qa.icon(), contentDescription = null, tint = if (qa.accent) c.accent else c.textSub, modifier = Modifier.size(20.dp))
                Text(qa.label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text)
                Icon(PuIcons.ChevronRight, contentDescription = null, tint = c.textSub.copy(alpha = 0.5f), modifier = Modifier.size(14.dp).graphicsLayer { scaleX = if (rtl) -1f else 1f })
            }
            if (index < actions.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 39.dp).height(1.dp).background(c.lineSoft))
        }
    }
}

@Composable
private fun ContinueConversationCard(
    conversation: Conversation,
    now: Long,
    zone: ZoneId,
    onClick: () -> Unit,
) {
    val c = pu
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .clickable(role = Role.Button, onClickLabel = tr("Continue your latest conversation", "متابعة آخر محادثة"), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(PuIcons.Lines, contentDescription = null, tint = c.accentText, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tr("Continue where you left off", "تابع من حيث توقفت"), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.textSub)
            Text(
                conversation.title.ifBlank { tr("New conversation", "محادثة جديدة") },
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(relativeDay(conversation.updatedAt, now, zone), style = MonoStyle, fontSize = 10.5.sp, color = c.textSub)
            Text(tr("Open ›", "فتح ›"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.accentText)
        }
    }
}

/** 78dp tall while its label fits on one line; a label that does not fit wraps and the tile grows, never clips. */
@Composable
private fun QuickTile(qa: QuickAction, modifier: Modifier, label: String = qa.label, onClick: () -> Unit) {
    val c = pu
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .heightIn(min = 78.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .clickable(role = Role.Button, onClickLabel = tr("Put an example in the input", "إدراج مثال في حقل الكتابة"), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(qa.icon(), null, tint = if (qa.accent) c.accent else c.text, modifier = Modifier.size(22.dp))
        Text(label, Modifier.padding(top = 4.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.text)
    }
}
