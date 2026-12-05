package com.lamsa.agent.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.core.AgentExecutionMode
import com.lamsa.agent.ui.theme.StitchMotion
import kotlinx.coroutines.launch

enum class StitchDrawerDestination(val labelEn: String, val labelAr: String) {
    CHAT("Chat", "المحادثة"),
    PROJECTS("Projects", "المشاريع"),
    MCP_HUB("MCP Hub", "مركز MCP"),
    SETTINGS("Settings", "الإعدادات"),
}

/**
 * Minimalist Google Stitch-inspired chat-centric layout:
 * - Side drawer (Projects, MCP Hub, Settings) via top-left minimal menu button
 * - Flow / Ask mode toggle pill
 * - Floating glassmorphism bottom input bar (+, Mic, Send) with haptic feedback
 */
@Composable
fun StitchChatScaffold(
    mode: AgentExecutionMode,
    onToggleMode: (AgentExecutionMode) -> Unit,
    onSendPrompt: (String) -> Unit,
    onAttachClick: () -> Unit = {},
    onVoiceClick: () -> Unit = {},
    onSelectDestination: (StitchDrawerDestination) -> Unit = {},
    isArabic: Boolean = false,
    content: @Composable () -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var inputText by remember { mutableStateOf("") }
    var selectedDest by remember { mutableStateOf(StitchDrawerDestination.CHAT) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
            ) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = if (isArabic) "لمسة · Lamsa" else "Lamsa · Pocket OS",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                StitchDrawerDestination.entries.forEach { dest ->
                    NavigationDrawerItem(
                        label = { Text(if (isArabic) dest.labelAr else dest.labelEn) },
                        selected = selectedDest == dest,
                        onClick = {
                            selectedDest = dest
                            onSelectDestination(dest)
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            // Minimal Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { scope.launch { drawerState.open() } },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("☰", fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Lamsa",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                // Flow / Ask Mode Pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.clickable {
                        val next = if (mode == AgentExecutionMode.FLOW) AgentExecutionMode.ASK else AgentExecutionMode.FLOW
                        onToggleMode(next)
                    },
                ) {
                    Text(
                        text = if (mode == AgentExecutionMode.FLOW) "● Flow" else "○ Ask",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Central Chat Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                content()
            }

            // Floating Glassmorphism Input Bar (+, Mic, Send)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onAttachClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = if (isArabic) "اطلب مهمة من لمسة..." else "Ask Lamsa to build or research...",
                                fontSize = 14.sp,
                            )
                        },
                        singleLine = false,
                        maxLines = 4,
                        modifier = Modifier.weight(1f),
                    )

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onVoiceClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("🎙", fontSize = 16.sp)
                    }

                    Spacer(Modifier.width(4.dp))

                    AnimatedVisibility(
                        visible = inputText.isNotBlank(),
                        enter = fadeIn(tween(StitchMotion.FAST_MS)),
                        exit = fadeOut(tween(StitchMotion.FAST_MS)),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable {
                                    val prompt = inputText.trim()
                                    if (prompt.isNotEmpty()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSendPrompt(prompt)
                                        inputText = ""
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("↑", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }
    }
}
