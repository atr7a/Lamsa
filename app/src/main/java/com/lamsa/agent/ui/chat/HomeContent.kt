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
    QuickAction(tr("Find nearby", "ابحث عن مكان قريب"), tr("Find a pharmacy that's open nearby", "ابحث عن صيدلية مفتوحة بالقرب مني"), { PuIcons.Pin }, accent = true, short = tr("Nearby", "بالقرب")),
    QuickAction(tr("When to go?", "متى أخرج؟"), tr("I'm meeting at Gangnam Station at 7. When should I leave?", "لدي موعد الساعة السابعة في محطة جانغنام. متى ينبغي أن أخرج؟"), { PuIcons.Route }, short = tr("Directions", "الاتجاهات")),
    QuickAction(tr("Find photos", "ابحث عن صور"), tr("Sort today's photos into folders by date", "رتّب صور اليوم في مجلدات حسب التاريخ"), { PuIcons.Photo }, short = tr("Photos", "الصور")),
    QuickAction(tr("Sum up alerts", "لخّص التنبيهات"), tr("Summarize my unread notifications", "لخّص إشعاراتي غير المقروءة"), { PuIcons.Lines }, short = tr("Alerts", "التنبيهات")),
    QuickAction(tr("Add event", "أضف موعداً"), tr("Add a dentist appointment tomorrow at 3 PM", "أضف موعداً لدى طبيب الأسنان غداً الساعة الثالثة مساءً"), { PuIcons.Calendar }, short = tr("Events", "المواعيد")),
    QuickAction(tr("Tidy files", "رتّب الملفات"), tr("Tidy up my Downloads folder", "رتّب مجلد التنزيلات"), { PuIcons.Folder }, short = tr("Files", "الملفات")),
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
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(homeDateLine(now, zone), style = MonoStyle, fontSize = 12.5.sp, color = c.textSub)
                Text(tr("Today", "اليوم"), fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = c.text)
            }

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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Try it now", "جرّب الآن"), Modifier.padding(horizontal = 4.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                    for (row in QUICK_ACTIONS.chunked(3)) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (qa in row) QuickTile(qa, Modifier.weight(1f).fillMaxHeight()) { onQuickAction(qa) }
                        }
                    }
                }
            }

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
