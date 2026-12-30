package com.lamsa.agent.ui.connectors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.remote.TelegramRemoteService
import com.lamsa.agent.remote.TelegramRemoteStore
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.SecureRandom

/** Set up and switch off the "talk to Lamsa from Telegram" remote. */
@Composable
fun TelegramRemoteSection() {
    val c = pu
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(TelegramRemoteStore.enabled(context)) }
    var owner by remember { mutableStateOf(TelegramRemoteStore.ownerChat(context)) }
    var code by remember { mutableStateOf(TelegramRemoteStore.pairingCode(context)) }

    // The service records the pairing; poll so the card updates while it is open.
    LaunchedEffect(enabled) {
        while (enabled && owner == 0L) {
            delay(2000)
            owner = TelegramRemoteStore.ownerChat(context)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Control Lamsa from Telegram", "تحكم في لمسة من تيليغرام"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text)
            Text(
                tr(
                    "Create a bot with @BotFather, paste its token, then send the pairing code to your bot. Only your chat is answered. Messages pass through Telegram's servers.",
                    "أنشئ بوت من @BotFather والصق الـ Token، ثم أرسل رمز الربط إلى البوت. يرد على محادثتك فقط. الرسائل تمر عبر خوادم تيليغرام.",
                ),
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = c.textSub,
            )
            if (!enabled) {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it.trim().take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr("Bot token", "رمز البوت")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Button(
                    enabled = token.contains(':') && token.length > 20,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            AppGraph.settings.writeSecret(TelegramRemoteStore.TOKEN_KEY, token)
                            code = (100000 + SecureRandom().nextInt(900000)).toString()
                            TelegramRemoteStore.setOwnerChat(context, 0L)
                            TelegramRemoteStore.setPairingCode(context, code)
                            TelegramRemoteStore.setEnabled(context, true)
                            owner = 0L
                            token = ""
                            enabled = true
                            TelegramRemoteService.start(context)
                        }
                    },
                ) { Text(tr("Turn on", "تفعيل")) }
            } else {
                if (owner == 0L) {
                    Text(tr("Send this to your bot:", "أرسل هذا إلى البوت:"), fontSize = 12.sp, color = c.textSub)
                    SelectionContainer { Text("/pair $code", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.accentText) }
                } else {
                    Text(tr("Connected. Send your tasks to the bot.", "متصل. أرسل مهامك إلى البوت."), fontSize = 13.sp, color = c.success)
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        TelegramRemoteStore.setEnabled(context, false)
                        TelegramRemoteStore.setOwnerChat(context, 0L)
                        TelegramRemoteService.stop(context)
                        scope.launch { AppGraph.settings.writeSecret(TelegramRemoteStore.TOKEN_KEY, null) }
                        owner = 0L
                        enabled = false
                    },
                ) { Text(tr("Turn off and forget the bot", "إيقاف ونسيان البوت")) }
            }
        }
    }
}
