package com.lamsa.agent.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.LiveToolBadgeEvent
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.chat.StepLog
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.pu
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stage-3 remainder: domain panes of the live trace — Timeline (real steps + run id), Terminal,
 * Browser & search, Files, MCP, Skills, Android actions — each fed only by the real tool stream.
 * A pane exists only when it has real activity (Timeline always, via the step log).
 */
@Composable
fun LiveDomainsPanel(
    steps: List<StepLog>,
    badges: List<LiveToolBadgeEvent>,
    runStartedAtMs: Long,
    modifier: Modifier = Modifier,
) {
    val panes = remember(steps, badges) { LiveDomains.visiblePanes(steps, badges) }
    if (panes.size <= 1 && steps.isEmpty()) return

    val c = pu
    var selected by rememberSaveable { mutableStateOf(LiveDomain.TIMELINE) }
    // A pane that disappeared (its events ended) falls back to Timeline instead of a dead tab.
    val active = if (selected in panes) selected else LiveDomain.TIMELINE

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (pane in panes) {
                val selectedPane = pane == active
                Box(
                    Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selectedPane) c.accentSoft else c.surface)
                        .border(
                            1.dp,
                            (if (selectedPane) c.accent else c.lineSoft).copy(alpha = 0.5f),
                            RoundedCornerShape(9.dp),
                        )
                        .clickable(role = Role.Button) { selected = pane }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        tr(pane.titleEn),
                        style = MonoStyle,
                        fontSize = 11.sp,
                        color = if (selectedPane) c.accentText else c.textSub,
                        maxLines = 1,
                    )
                }
            }
        }
        when (active) {
            LiveDomain.TIMELINE -> TimelinePane(steps, badges, runStartedAtMs)
            else -> DomainEventsPane(LiveDomains.badgesFor(active, badges))
        }
    }
}

@Composable
private fun TimelinePane(steps: List<StepLog>, badges: List<LiveToolBadgeEvent>, runStartedAtMs: Long) {
    val c = pu
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            // The run's real start wall-clock, LTR-isolated so it never shatters in an RTL line.
            text = "\u2066" + tr("Run started") + " · " +
                SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(runStartedAtMs)) + "\u2069",
            style = MonoStyle,
            fontSize = 11.sp,
            color = c.textSub,
        )
        for (step in steps.takeLast(12)) {
            Text(
                "• ${step.text}",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = c.textSub,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DomainEventsPane(events: List<LiveToolBadgeEvent>) {
    val c = pu
    if (events.isEmpty()) {
        Text(tr("No activity in this session yet"), fontSize = 12.sp, color = c.textSub)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (event in events.asReversed().take(12)) {
            DomainEventRow(event)
        }
    }
}

@Composable
private fun DomainEventRow(event: LiveToolBadgeEvent) {
    val c = pu
    val dotColor = when (event.status) {
        ToolBadgeStatus.RUNNING -> c.accent
        ToolBadgeStatus.SUCCEEDED -> c.success
        ToolBadgeStatus.BLOCKED -> Color(0xFFD97706)
        ToolBadgeStatus.FAILED -> c.danger
        ToolBadgeStatus.CANCELLED -> c.textSub
        ToolBadgeStatus.DECLINED -> Color(0xFFF3B94F)
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                // LTR-isolated tool identity inside an RTL layout.
                text = "\u2066${event.toolName}\u2069",
                style = MonoStyle,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (event.detail.isNotBlank()) {
                Text(
                    event.detail,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = c.textSub,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (event.durationMs > 0L && event.status != ToolBadgeStatus.RUNNING) {
            Text(
                String.format(Locale.US, "%.1fs", event.durationMs / 1000.0),
                style = MonoStyle,
                fontSize = 11.sp,
                color = c.textSub,
            )
        }
    }
}
