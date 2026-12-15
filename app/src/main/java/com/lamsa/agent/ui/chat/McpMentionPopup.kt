package com.lamsa.agent.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.mcp.McpMentionEntry
import com.lamsa.agent.ui.theme.pu

/**
 * Interactive `@` MCP & Tool Mention autocomplete popup rendered directly above the composer.
 */
@Composable
fun McpMentionAutocompletePopup(
    suggestions: List<McpMentionEntry>,
    onSelect: (McpMentionEntry) -> Unit,
    onConnectClick: ((McpMentionEntry) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (suggestions.isEmpty()) return
    val c = pu
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mcp_mention_popup")
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(16.dp))
            .padding(vertical = 6.dp),
    ) {
        Text(
            text = tr("Tools & MCP Connectors (@)", "الأدوات وموصلات MCP (@)"),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.textSub,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
        LazyColumn(
            modifier = Modifier.heightIn(max = 220.dp),
        ) {
            items(suggestions, key = { it.handle }) { entry ->
                val accent = Color(entry.badgeColorHex)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("mention_item_${entry.handle.removePrefix("@")}")
                        .clickable(role = Role.Button) { onSelect(entry) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (entry.connected) accent else c.textSub),
                        )
                        Text(
                            text = entry.handle,
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.description,
                            fontSize = 11.5.sp,
                            color = if (entry.connected) c.textSub else c.danger,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!entry.connected && onConnectClick != null) {
                        Text(
                            text = tr("Connect", "ربط"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(c.accentSoft)
                                .clickable(role = Role.Button) { onConnectClick(entry) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
