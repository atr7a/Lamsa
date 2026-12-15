package com.lamsa.agent.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.pu
import com.lamsa.agent.workspace.ProjectRegistry
import com.lamsa.agent.workspace.SidebarProject

/**
 * Dialog for creating or editing a Project directly from the Drawer or Attach sheet:
 * name, custom instructions, color swatch, and optional POSIX/SAF workspace folder.
 */
@Composable
fun ProjectEditorDialog(
    editing: SidebarProject?,
    initialName: String = editing?.name.orEmpty(),
    initialPath: String = editing?.path.orEmpty(),
    initialInstructions: String = editing?.customInstructions.orEmpty(),
    initialColorHex: Long = editing?.colorHex ?: ProjectRegistry.DEFAULT_COLOR_HEX,
    onPickSafFolder: (draftName: String, draftInstructions: String, draftColor: Long) -> Unit,
    onSave: (name: String, path: String, instructions: String, colorHex: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = pu
    var name by remember(editing?.id) { mutableStateOf(initialName) }
    var path by remember(editing?.id) { mutableStateOf(initialPath) }
    var instructions by remember(editing?.id) { mutableStateOf(initialInstructions) }
    var colorHex by remember(editing?.id) { mutableStateOf(initialColorHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                if (editing == null) tr("New Project", "مشروع جديد") else tr("Edit Project", "تعديل المشروع"),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = c.text,
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Project name", "اسم المشروع"), fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text(tr("Project instructions (optional)", "تعليمات المشروع (اختياري)"), fontSize = 13.sp) },
                    placeholder = {
                        Text(
                            tr("Style rules, stack, context applied to all chats in this project…", "أسلوب الرد، التقنيات، أو قواعد العمل لهذا المشروع…"),
                            fontSize = 12.sp,
                        )
                    },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Project color", "لون المشروع"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSub)
                    SwatchRow(
                        selectedHex = colorHex,
                        onSelect = { chosen -> colorHex = chosen ?: ProjectRegistry.DEFAULT_COLOR_HEX },
                    )
                }
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text(tr("Folder path (optional)", "مسار مجلد العمل (اختياري)"), fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    tr("Or pick a folder from device storage ›", "أو اختر مجلداً من ذاكرة الجهاز ›"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPickSafFolder(name, instructions, colorHex) }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isNotEmpty()) {
                        onSave(cleanName, path.trim(), instructions.trim(), colorHex)
                    }
                },
                enabled = name.trim().isNotEmpty(),
            ) {
                Text(
                    if (editing == null) tr("Create", "إنشاء") else tr("Save", "حفظ"),
                    color = c.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel", "إلغاء"), color = c.text, fontSize = 15.sp)
            }
        },
    )
}
