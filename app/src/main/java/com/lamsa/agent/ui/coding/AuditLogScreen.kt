package com.lamsa.agent.ui.coding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.security.AuditEntry
import com.lamsa.agent.ui.theme.MonoStyle
import com.lamsa.agent.ui.theme.pu

@Composable
fun AuditLogScreen(onBack: () -> Unit) {
    val c = pu
    var entries by remember { mutableStateOf(AppGraph.auditLog.recent(150).reversed()) }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Security Audit Log", "سجل التدقيق الأمني"), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    AppGraph.auditLog.clear()
                    entries = emptyList()
                }) { Text(tr("Clear", "مسح")) }
                TextButton(onClick = onBack) { Text(tr("Back", "رجوع")) }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (entries.isEmpty()) {
            Text(
                tr("No audit entries recorded yet.", "لا توجد سجلات تدقيق مسجلة بعد."),
                color = c.textSub,
                fontSize = 14.sp,
            )
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries) { entry: AuditEntry ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surface)
                            .padding(10.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${entry.category.name} · ${entry.action}", color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(entry.outcome, color = c.textSub, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(entry.target, style = MonoStyle.copy(fontSize = 12.sp, color = c.text))
                            if (entry.details.isNotBlank()) {
                                Text(entry.details, style = MonoStyle.copy(fontSize = 11.sp, color = c.textSub))
                            }
                        }
                    }
                }
            }
        }
    }
}
