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
import androidx.compose.material3.Icon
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
import com.lamsa.agent.app.ParsedSlashCommand
import com.lamsa.agent.skills.SlashCommandEntry
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu

/**
 * Distinctly colored interactive Command Chip / Pill displayed both inside the chat composer
 * (when a `/` slash skill is active) and inside sent user chat bubbles.
 */
@Composable
fun SlashCommandBadgePill(
    command: String,
    skillName: String? = null,
    badgeColorHex: Long = 0xFF6D28D9L,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val accent = Color(badgeColorHex)
    val bg = accent.copy(alpha = 0.14f)
    val border = accent.copy(alpha = 0.45f)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Text(
            text = command,
            color = accent,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
        if (!skillName.isNullOrBlank()) {
            Text(
                text = skillName,
                color = pu.text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.22f))
                    .clickable(role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = PuIcons.Close,
                    contentDescription = "Remove command",
                    tint = accent,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@Composable
fun SlashCommandBadgePill(
    parsed: ParsedSlashCommand,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    SlashCommandBadgePill(
        command = parsed.command,
        skillName = parsed.skillName,
        badgeColorHex = parsed.badgeColorHex,
        onRemove = onRemove,
        modifier = modifier,
    )
}

/**
 * Live `/` slash command & skill autocomplete dropdown rendered directly above the composer.
 */
@Composable
fun SlashCommandAutocompletePopup(
    suggestions: List<SlashCommandEntry>,
    onSelect: (SlashCommandEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (suggestions.isEmpty()) return
    val c = pu
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("slash_autocomplete_popup")
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(16.dp))
            .padding(vertical = 6.dp),
    ) {
        LazyColumn(
            modifier = Modifier.heightIn(max = 220.dp),
        ) {
            items(suggestions, key = { it.command }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("slash_item_${entry.command.removePrefix("/")}")
                        .clickable(role = Role.Button) { onSelect(entry) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SlashCommandBadgePill(
                        command = entry.command,
                        badgeColorHex = entry.badgeColorHex,
                    )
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
                            color = c.textSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (entry.isInstalledSkill) {
                        Text(
                            text = "SKILL",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(entry.badgeColorHex),
                        )
                    }
                }
            }
        }
    }
}
