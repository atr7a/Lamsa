package com.phoneuse.ui.coding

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
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.app.AppGraph
import com.phoneuse.coding.CodingTask
import com.phoneuse.coding.TaskStatus
import com.phoneuse.i18n.tr
import com.phoneuse.ui.theme.pu

@Composable
fun TaskQueueScreen(onBack: () -> Unit) {
    val c = pu
    val queue = AppGraph.coding.taskQueue
    var tasks by remember { mutableStateOf(queue.list()) }
    var newTitle by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Task Queue", "Task Queue"), color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text(tr("Back", "Back")) }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newTitle,
                onValueChange = { newTitle = it },
                modifier = Modifier.weight(1f),
                label = { Text(tr("New coding task", "New coding task")) },
                singleLine = true,
            )
            Button(
                enabled = newTitle.isNotBlank(),
                onClick = {
                    queue.enqueue(newTitle.trim())
                    newTitle = ""
                    tasks = queue.list()
                },
            ) { Text(tr("Add", "Add")) }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tasks, key = { it.id }) { task: CodingTask ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.surface)
                        .padding(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(task.title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(task.status.name, color = c.accent, fontSize = 12.sp)
                    }
                    if (task.progressNote.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(task.progressNote, color = c.textSub, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (task.status == TaskStatus.PAUSED || task.status == TaskStatus.QUEUED) {
                            TextButton(onClick = {
                                queue.updateStatus(task.id, TaskStatus.RUNNING, tr("Resumed", "Resumed"))
                                tasks = queue.list()
                            }) { Text(tr("Resume", "Resume")) }
                        }
                        if (task.status != TaskStatus.COMPLETED) {
                            TextButton(onClick = {
                                queue.updateStatus(task.id, TaskStatus.COMPLETED, tr("Done", "Done"))
                                tasks = queue.list()
                            }) { Text(tr("Complete", "Complete")) }
                        }
                        TextButton(onClick = {
                            queue.remove(task.id)
                            tasks = queue.list()
                        }) { Text(tr("Remove", "Remove")) }
                    }
                }
            }
        }
    }
}
