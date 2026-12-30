package com.lamsa.agent.ui.connectors

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.mcp.McpServer
import com.lamsa.agent.ui.theme.BrandIconBadge
import com.lamsa.agent.ui.theme.pu

/** A hosted MCP server that one tap adds; signing in happens in the browser. */
data class McpShortcut(val key: String, val title: String, val url: String, val preset: String? = null)

val MCP_SHORTCUTS = listOf(
    McpShortcut("composio", "Composio", "https://connect.composio.dev/mcp", preset = "composio"),
    McpShortcut("github", "GitHub", "https://api.githubcopilot.com/mcp/"),
    McpShortcut("notion", "Notion", "https://mcp.notion.com/mcp", preset = "notion"),
    McpShortcut("linear", "Linear", "https://mcp.linear.app/mcp"),
    McpShortcut("vercel", "Vercel", "https://mcp.vercel.com"),
    McpShortcut("supabase", "Supabase", "https://mcp.supabase.com/mcp"),
    McpShortcut("stripe", "Stripe", "https://mcp.stripe.com"),
    McpShortcut("paypal", "PayPal", "https://mcp.paypal.com/mcp"),
    McpShortcut("sentry", "Sentry", "https://mcp.sentry.dev/mcp"),
    McpShortcut("atlassian", "Atlassian", "https://mcp.atlassian.com/v2/mcp"),
    McpShortcut("neon", "Neon", "https://mcp.neon.tech/mcp"),
    McpShortcut("cloudflare", "Cloudflare", "https://mcp.cloudflare.com/mcp"),
    McpShortcut("context7", "Context7", "https://mcp.context7.com/mcp"),
    McpShortcut("deepwiki", "DeepWiki", "https://mcp.deepwiki.com/mcp"),
    McpShortcut("exa", "Exa", "https://mcp.exa.ai/mcp"),
    McpShortcut("microsoft", "MS Learn", "https://learn.microsoft.com/api/mcp"),
)

fun McpShortcut.serverIn(servers: List<McpServer>): McpServer? =
    servers.firstOrNull { it.url.trimEnd('/') == url.trimEnd('/') }

/** Four tiles to a row; a dot marks the ones already added. */
@Composable
fun McpGrid(shortcuts: List<McpShortcut>, servers: List<McpServer>, busyKey: String?, onTap: (McpShortcut) -> Unit) {
    val c = pu
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shortcuts.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { shortcut ->
                    val connected = shortcut.serverIn(servers) != null
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, enabled = busyKey == null) { onTap(shortcut) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box {
                            BrandIconBadge(shortcut.key, shortcut.title.take(1), size = 52.dp)
                            if (connected) {
                                Box(
                                    Modifier.align(Alignment.TopEnd).size(13.dp).background(c.bg, CircleShape).padding(2.dp)
                                        .background(c.success, CircleShape),
                                )
                            }
                        }
                        Text(
                            if (busyKey == shortcut.key) "…" else shortcut.title,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (connected) c.text else c.textSub,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
