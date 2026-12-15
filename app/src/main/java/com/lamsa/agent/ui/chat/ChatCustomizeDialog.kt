package com.lamsa.agent.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.lamsa.agent.chat.Conversation
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.PuSwitch
import com.lamsa.agent.ui.theme.pu
import com.lamsa.agent.workspace.SidebarProject

val CHAT_COLOR_SWATCHES: List<Pair<String, Long>> = listOf(
    "Sky" to 0xFF0284C7L,
    "Cyan" to 0xFF0EA5E9L,
    "Emerald" to 0xFF059669L,
    "Amber" to 0xFFD97706L,
    "Rose" to 0xFFE11D48L,
    "Indigo" to 0xFF4F46E5L,
    "Slate" to 0xFF475569L,
)

@Composable
fun ChatCustomizeDialog(
    conversation: Conversation,
    projects: List<SidebarProject>,
    onRename: (String) -> Unit,
    onSetPinned: (Boolean) -> Unit,
    onSetColors: (cardColorHex: Long?, badgeColorHex: Long?) -> Unit,
    onSetProject: (String?) -> Unit,
    onDeleteRequest: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = pu
    var titleDraft by remember(conversation.id) { mutableStateOf(conversation.title) }
    var pinnedDraft by remember(conversation.id) { mutableStateOf(conversation.isPinned) }
    var cardColorDraft by remember(conversation.id) { mutableStateOf(conversation.cardColorHex) }
    var badgeColorDraft by remember(conversation.id) { mutableStateOf(conversation.badgeColorHex) }
    var projectDraft by remember(conversation.id) { mutableStateOf(conversation.projectId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                tr("Customize chat", "تخصيص المحادثة"),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = c.text,
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text(tr("Chat name", "اسم المحادثة"), fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.sunken)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(PuIcons.BookmarkPin, null, tint = c.primary, modifier = Modifier.size(18.dp))
                    Text(
                        tr("Pin chat to top", "تثبيت المحادثة في الأعلى"),
                        Modifier.weight(1f).padding(horizontal = 10.dp),
                        fontSize = 14.sp,
                        color = c.text,
                    )
                    PuSwitch(pinnedDraft, { pinnedDraft = it }, tr("Pin chat", "تثبيت المحادثة"))
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Row tint color", "لون خلفية المحادثة"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                    SwatchRow(selectedHex = cardColorDraft, onSelect = { cardColorDraft = it })
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Badge / logo color", "لون شعار المحادثة"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                    SwatchRow(selectedHex = badgeColorDraft, onSelect = { badgeColorDraft = it })
                }

                if (projects.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Assign to project", "إضافة إلى مشروع"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ProjectChip(
                                label = tr("None", "بدون مشروع"),
                                colorHex = null,
                                selected = projectDraft == null,
                                onClick = { projectDraft = null },
                            )
                            projects.forEach { proj ->
                                ProjectChip(
                                    label = proj.name,
                                    colorHex = proj.colorHex,
                                    selected = projectDraft == proj.id,
                                    onClick = { projectDraft = proj.id },
                                )
                            }
                        }
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.dangerSoft)
                        .clickable(role = Role.Button, onClick = onDeleteRequest)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(PuIcons.Trash, null, tint = c.danger, modifier = Modifier.size(16.dp))
                    Text(tr("Delete chat", "حذف المحادثة"), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.danger)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (titleDraft.trim().isNotEmpty() && titleDraft.trim() != conversation.title) {
                    onRename(titleDraft.trim())
                }
                if (pinnedDraft != conversation.isPinned) {
                    onSetPinned(pinnedDraft)
                }
                if (cardColorDraft != conversation.cardColorHex || badgeColorDraft != conversation.badgeColorHex) {
                    onSetColors(cardColorDraft, badgeColorDraft)
                }
                if (projectDraft != conversation.projectId) {
                    onSetProject(projectDraft)
                }
                onDismiss()
            }) {
                Text(tr("Save", "حفظ"), color = c.primary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp)
            }
        },
    )
}

@Composable
fun SwatchRow(selectedHex: Long?, onSelect: (Long?) -> Unit) {
    val c = pu
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(c.sunken)
                .border(if (selectedHex == null) 2.dp else 1.dp, if (selectedHex == null) c.primary else c.line, CircleShape)
                .clickable(role = Role.Button) { onSelect(null) },
            contentAlignment = Alignment.Center,
        ) {
            Text("×", fontSize = 13.sp, color = c.textSub)
        }
        CHAT_COLOR_SWATCHES.forEach { (_, hex) ->
            val selected = selectedHex == hex
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(hex))
                    .border(if (selected) 2.5.dp else 1.dp, if (selected) c.text else Color.Transparent, CircleShape)
                    .clickable(role = Role.Button) { onSelect(hex) },
            )
        }
    }
}

@Composable
private fun ProjectChip(label: String, colorHex: Long?, selected: Boolean, onClick: () -> Unit) {
    val c = pu
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) c.accentSoft else c.sunken)
            .border(1.dp, if (selected) c.accentBorder else c.line, RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (colorHex != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(colorHex)))
        }
        Text(label, fontSize = 12.5.sp, color = if (selected) c.accentText else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
