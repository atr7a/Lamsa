package com.lamsa.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lamsa.agent.core.ExecutedStepRecord

/**
 * Transparent execution trajectory viewer displaying each recorded tool call or screen action,
 * its execution path (Direct vs. Vision), outcome, and latency in milliseconds.
 */
@Composable
fun TrajectoryViewerScreen(
    goal: String,
    steps: List<ExecutedStepRecord>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = goal, style = MaterialTheme.typography.titleMedium)
        if (steps.isEmpty()) {
            Text(text = "No execution steps recorded yet.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(steps, key = { it.stepIndex }) { step ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = "\u2066#${step.stepIndex} ${step.toolName}\u2069", style = MaterialTheme.typography.titleSmall)
                                Text(text = "\u2066${step.durationMs} ms\u2069", style = MaterialTheme.typography.labelSmall)
                            }
                            Text(text = "${step.path} · ${if (step.succeeded) "OK" else "FAILED"}", style = MaterialTheme.typography.labelMedium)
                            Text(text = step.summary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
