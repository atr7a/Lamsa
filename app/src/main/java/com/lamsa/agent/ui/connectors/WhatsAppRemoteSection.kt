package com.lamsa.agent.ui.connectors

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.remote.WhatsAppRemote
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay

/** Set up and switch off the "talk to Lamsa from WhatsApp" remote. */
@Composable
fun WhatsAppRemoteSection() {
    val c = pu
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(WhatsAppRemote.enabled(context)) }
    var contact by remember { mutableStateOf(WhatsAppRemote.contact(context)) }
    LaunchedEffect(enabled) {
        while (enabled && contact.isEmpty()) {
            delay(2000)
            contact = WhatsAppRemote.contact(context)
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Talk to Lamsa from WhatsApp", "كلّم لمسة من واتساب"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text)
            Text(
                tr(
                    "Uses a second number saved in this phone's contacts. Lamsa answers that chat through the message notification, so keep notification access on and that chat closed.",
                    "يحتاج رقماً ثانياً محفوظاً في جهات اتصال هذا الهاتف. ترد لمسة على محادثته من إشعار الرسالة، فأبقِ إذن الإشعارات مفعلاً وتلك المحادثة مغلقة.",
                ),
                fontSize = 12.sp, lineHeight = 18.sp, color = c.textSub,
            )
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }) { Text(tr("Notification access", "إذن قراءة الإشعارات")) }
            if (!enabled) {
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    WhatsAppRemote.turnOn(context)
                    contact = ""
                    enabled = true
                }) { Text(tr("Turn on", "تفعيل")) }
            } else {
                if (contact.isEmpty()) {
                    Text(tr("From the second number, send:", "من الرقم الثاني أرسل:"), fontSize = 12.sp, color = c.textSub)
                    SelectionContainer {
                        Text("/pair ${WhatsAppRemote.pairingCode(context)}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.accentText)
                    }
                } else {
                    Text(tr("Paired with $contact", "مربوط مع $contact"), fontSize = 13.sp, color = c.success)
                }
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                    WhatsAppRemote.turnOff(context)
                    contact = ""
                    enabled = false
                }) { Text(tr("Turn off", "إيقاف")) }
            }
        }
    }
}
