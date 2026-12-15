package com.lamsa.agent.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Authentic vector brand marks and tinted glass badges for Accounts, Providers, Built-in Tools, and MCP servers.
 */
object BrandIcons {

    private fun filled(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = SolidColor(Color.Black),
                stroke = null,
            )
        }
        return b.build()
    }

    private fun stroke(name: String, width: Float = 2f, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val GoogleMark by lazy {
        filled(
            "brand_google",
            "M21.35 11.1h-9.17v2.73h6.51c-.33 3.81-3.5 5.44-6.5 5.44C8.36 19.27 5 16.25 5 12c0-4.1 3.2-7.27 7.2-7.27 3.09 0 4.9 1.97 4.9 1.97L19 4.72S16.56 2 12.1 2C6.42 2 2.03 6.8 2.03 12c0 5.05 4.13 10 10.22 10 5.35 0 9.25-3.67 9.25-9.09 0-1.15-.15-1.81-.15-1.81Z",
        )
    }

    val GitHubMark by lazy {
        filled(
            "brand_github",
            "M12 2C6.477 2 2 6.484 2 12.017c0 4.425 2.865 8.18 6.839 9.504.5.092.682-.217.682-.483 0-.237-.008-.868-.013-1.703-2.782.605-3.369-1.343-3.369-1.343-.454-1.158-1.11-1.466-1.11-1.466-.908-.62.069-.608.069-.608 1.003.07 1.53 1.032 1.53 1.032.892 1.53 2.341 1.088 2.91.832.092-.647.35-1.088.636-1.338-2.22-.253-4.555-1.113-4.555-4.951 0-1.093.39-1.988 1.029-2.688-.103-.253-.446-1.272.098-2.65 0 0 .84-.27 2.75 1.026A9.564 9.564 0 0 1 12 6.844a9.59 9.59 0 0 1 2.504.337c1.909-1.296 2.747-1.027 2.747-1.027.546 1.379.202 2.398.1 2.651.64.7 1.028 1.595 1.028 2.688 0 3.848-2.339 4.695-4.566 4.943.359.309.678.92.678 1.855 0 1.338-.012 2.419-.012 2.747 0 .268.18.58.688.482A10.019 10.019 0 0 0 22 12.017C22 6.484 17.522 2 12 2Z",
        )
    }

    val NotionMark by lazy {
        stroke(
            "brand_notion",
            1.9f,
            "M4.5 5.5 16 4l4 2.5v12.5L7.5 20.5 4.5 17.5Z",
            "M4.5 5.5 7.5 8v12.5",
            "M7.5 8 20 6.5",
            "M10.5 16.5v-5.5l4.5 5.5v-5.5",
        )
    }

    val VercelMark by lazy {
        filled("brand_vercel", "M12 4 21 19.5H3Z")
    }

    val SupabaseMark by lazy {
        filled("brand_supabase", "M13.5 3 5.5 13.5h6.5L10.5 21l8.5-10.5h-6.5Z")
    }

    val LinearMark by lazy {
        stroke(
            "brand_linear",
            2.1f,
            "M12 3a9 9 0 1 0 9 9 9 9 0 0 0-9-9Z",
            "M4.5 13.5 10.5 19.5",
            "M5 9.5 14.5 19",
            "M7.5 6.5 17.5 16.5",
        )
    }

    val FigmaMark by lazy {
        stroke(
            "brand_figma",
            1.9f,
            "M9 3h3v6H9a3 3 0 0 1 0-6Z",
            "M12 3h3a3 3 0 0 1 0 6h-3V3Z",
            "M9 9h3v6H9a3 3 0 0 1 0-6Z",
            "M12 12a3 3 0 1 1 6 0 3 3 0 0 1-6 0Z",
            "M9 15h3v3a3 3 0 0 1-3-3Z",
        )
    }

    val CloudflareMark by lazy {
        stroke(
            "brand_cloudflare",
            2f,
            "M6.5 18h11a3.5 3.5 0 0 0 .5-6.96A5.5 5.5 0 0 0 7.2 9.6 4 4 0 0 0 6.5 18Z",
        )
    }

    val SentryMark by lazy {
        stroke(
            "brand_sentry",
            2f,
            "M12 4 4 18h4.5",
            "M12 4l8 14h-4.5",
            "M9 18a4 4 0 0 0-3-3.8",
            "M12.5 18a7 7 0 0 0-4.5-6.5",
        )
    }

    val StripeMark by lazy {
        stroke(
            "brand_stripe",
            2.2f,
            "M16.5 8.2c-.8-.6-2-.9-3.4-.9-2.3 0-3.8 1.1-3.8 2.8 0 3.2 5.4 2.1 5.4 4.8 0 .9-.9 1.6-2.4 1.6-1.4 0-2.8-.4-3.8-1",
            "M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2Z",
        )
    }

    val SlackMark by lazy {
        stroke(
            "brand_slack",
            2f,
            "M8 3v18M16 3v18M3 8h18M3 16h18",
        )
    }

    val DatabaseMark by lazy {
        stroke(
            "brand_db",
            2f,
            "M12 4c4.4 0 8 1.3 8 3s-3.6 3-8 3-8-1.3-8-3 3.6-3 8-3Z",
            "M4 7v5c0 1.7 3.6 3 8 3s8-1.3 8-3V7",
            "M4 12v5c0 1.7 3.6 3 8 3s8-1.3 8-3v-5",
        )
    }

    val DockerMark by lazy {
        stroke(
            "brand_docker",
            1.9f,
            "M4 13h14c0 3.5-2.5 6-7 6s-7-2.5-7-6Z",
            "M6 9h3v4H6ZM9 9h3v4H9ZM12 9h3v4h-3ZM9 5h3v4H9Z",
            "M18 12c1.2-.2 2.2-.8 2.8-1.8",
        )
    }

    val AtlassianMark by lazy {
        stroke(
            "brand_atlassian",
            2f,
            "M12 4 4 20h6l2-5 2 5h6Z",
        )
    }

    val OpenAiMark by lazy {
        stroke(
            "brand_openai",
            1.9f,
            "M12 3 19.8 7.5v9L12 21l-7.8-4.5v-9Z",
            "M12 8.5 15.5 10.5v4L12 16.5l-3.5-2v-4Z",
        )
    }

    val AnthropicMark by lazy {
        stroke(
            "brand_anthropic",
            2.1f,
            "M9 19 14.5 5M14.5 5 20 19M11.5 14h5.5M5 19l4-10",
        )
    }

    val AwsMark by lazy {
        stroke(
            "brand_aws",
            2f,
            "M5 14.5c4 3 10 3 14 0",
            "M17 13.5l2.2 1-.6 2.3",
            "M6 10l2-4 2 4M6.6 8.8h2.8M12 6l1.5 4 1.5-4 1.5 4L18 6",
        )
    }

    val MicrosoftMark by lazy {
        filled(
            "brand_microsoft",
            "M3 3h8.5v8.5H3ZM12.5 3H21v8.5h-8.5ZM3 12.5h8.5V21H3ZM12.5 12.5H21V21h-8.5Z",
        )
    }

    val BookDocsMark by lazy {
        stroke(
            "brand_docs",
            2f,
            "M4 5.5A2.5 2.5 0 0 1 6.5 3H20v17H6.5A2.5 2.5 0 0 1 4 17.5Z",
            "M4 17.5A2.5 2.5 0 0 1 6.5 15H20",
            "M9 7h7M9 11h5",
        )
    }

    val CompassMark by lazy {
        stroke(
            "brand_compass",
            2f,
            "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z",
            "m15.5 8.5-2.2 5.2-5.3 2.3 2.2-5.2Z",
        )
    }

    val FlameMark by lazy {
        stroke(
            "brand_flame",
            2f,
            "M12 3c.5 3.5-3 5.5-3 9a3 3 0 0 0 6 0c0-1.8-.8-3.2-1.5-4.5 2.2 1.2 4.5 3.6 4.5 7A6 6 0 1 1 6 14.5c0-3.8 2.5-6.5 6-11.5Z",
        )
    }

    val DownloadMark by lazy {
        stroke(
            "brand_download",
            2.1f,
            "M12 4v11M7.5 11.5 12 16l4.5-4.5M5 20h14",
        )
    }

    val GlobeMark by lazy {
        stroke(
            "brand_globe",
            1.9f,
            "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z",
            "M3 12h18",
            "M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18",
        )
    }

    val PlayMark by lazy {
        filled("brand_play", "M7 5.5v13l11-6.5Z")
    }

    val BrowserMark by lazy {
        stroke(
            "brand_browser",
            2f,
            "M3 6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z",
            "M3 9h18",
            "M7 6.5h.01M10 6.5h.01",
        )
    }

    data class Spec(val icon: ImageVector, val tint: Color, val bgTint: Color)

    fun resolve(key: String): Spec? {
        val k = key.trim().lowercase()
        return when {
            k == "google" || k.contains("google_drive") || k.contains("gmail") ->
                Spec(GoogleMark, Color(0xFF60A5FA), Color(0xFF4285F4).copy(alpha = 0.16f))
            k == "notion" || k.contains("notion") ->
                Spec(NotionMark, Color(0xFFF3F4F6), Color(0xFFFFFFFF).copy(alpha = 0.10f))
            k == "github" || k.contains("github") || k == "host_git" ->
                Spec(GitHubMark, Color(0xFFF3F4F6), Color(0xFFFFFFFF).copy(alpha = 0.11f))
            k.contains("vercel") ->
                Spec(VercelMark, Color(0xFFFFFFFF), Color(0xFFFFFFFF).copy(alpha = 0.12f))
            k.contains("supabase") ->
                Spec(SupabaseMark, Color(0xFF3ECF8E), Color(0xFF3ECF8E).copy(alpha = 0.16f))
            k.contains("linear") ->
                Spec(LinearMark, Color(0xFF818CF8), Color(0xFF5E6AD2).copy(alpha = 0.18f))
            k.contains("figma") ->
                Spec(FigmaMark, Color(0xFFA259FF), Color(0xFFA259FF).copy(alpha = 0.18f))
            k.contains("sentry") ->
                Spec(SentryMark, Color(0xFFFF6B57), Color(0xFFFB4226).copy(alpha = 0.16f))
            k.contains("stripe") || k.contains("paypal") ->
                Spec(StripeMark, Color(0xFF818CF8), Color(0xFF635BFF).copy(alpha = 0.18f))
            k.contains("cloudflare") ->
                Spec(CloudflareMark, Color(0xFFF59E0B), Color(0xFFF38020).copy(alpha = 0.16f))
            k.contains("slack") ->
                Spec(SlackMark, Color(0xFFF43F5E), Color(0xFFE01E5A).copy(alpha = 0.16f))
            k.contains("docker") ->
                Spec(DockerMark, Color(0xFF38BDF8), Color(0xFF2496ED).copy(alpha = 0.16f))
            k.contains("neon") || k.contains("postgres") || k.contains("prisma") ->
                Spec(DatabaseMark, Color(0xFF34D399), Color(0xFF10B981).copy(alpha = 0.16f))
            k.contains("firebase") || k.contains("firecrawl") ->
                Spec(FlameMark, Color(0xFFFB923C), Color(0xFFF97316).copy(alpha = 0.16f))
            k.contains("atlassian") || k.contains("jira") ->
                Spec(AtlassianMark, Color(0xFF3B82F6), Color(0xFF2684FF).copy(alpha = 0.16f))
            k.contains("openai") ->
                Spec(OpenAiMark, Color(0xFF10B981), Color(0xFF10A37F).copy(alpha = 0.16f))
            k.contains("claude") || k.contains("anthropic") ->
                Spec(AnthropicMark, Color(0xFFE58A68), Color(0xFFD97757).copy(alpha = 0.16f))
            k.contains("aws") ->
                Spec(AwsMark, Color(0xFFFBBF24), Color(0xFFFF9900).copy(alpha = 0.16f))
            k.contains("microsoft") ->
                Spec(MicrosoftMark, Color(0xFF38BDF8), Color(0xFF00A4EF).copy(alpha = 0.16f))
            k.contains("composio") ->
                Spec(PuIcons.Bolt, Color(0xFFC084FC), Color(0xFF8B5CF6).copy(alpha = 0.20f))
            k.contains("context7") || k.contains("svelte") || k.contains("astro") ->
                Spec(BookDocsMark, Color(0xFF60A5FA), Color(0xFF3B82F6).copy(alpha = 0.16f))
            k.contains("deepwiki") ->
                Spec(CompassMark, Color(0xFFFBBF24), Color(0xFFF59E0B).copy(alpha = 0.16f))
            k.contains("tavily") || k.contains("exa") || k.contains("brave") ->
                Spec(PuIcons.Search, Color(0xFF38BDF8), Color(0xFF0EA5E9).copy(alpha = 0.16f))
            k.contains("semgrep") ->
                Spec(PuIcons.Shield, Color(0xFF34D399), Color(0xFF10B981).copy(alpha = 0.16f))
            k.contains("playwright") ->
                Spec(BrowserMark, Color(0xFF4ADE80), Color(0xFF22C55E).copy(alpha = 0.16f))
            k.contains("youtube") || k == "local_videos_player" ->
                Spec(PlayMark, Color(0xFFF87171), Color(0xFFEF4444).copy(alpha = 0.16f))
            k == "local_dev_workbench" ->
                Spec(PuIcons.Terminal, Color(0xFFC084FC), Color(0xFF8B5CF6).copy(alpha = 0.18f))
            k == "local_documents" || k == "host_filesystem" ->
                Spec(PuIcons.File, Color(0xFF60A5FA), Color(0xFF3B82F6).copy(alpha = 0.16f))
            k == "local_media_downloader" ->
                Spec(DownloadMark, Color(0xFF34D399), Color(0xFF10B981).copy(alpha = 0.16f))
            k == "local_web_fetch" || k == "host_fetch" ->
                Spec(GlobeMark, Color(0xFF38BDF8), Color(0xFF0EA5E9).copy(alpha = 0.16f))
            k == "local_open_meteo" ->
                Spec(PuIcons.Sun, Color(0xFFFBBF24), Color(0xFFF59E0B).copy(alpha = 0.16f))
            k.contains("memory") || k.contains("thinking") ->
                Spec(PuIcons.Sparkle, Color(0xFFC084FC), Color(0xFFA855F7).copy(alpha = 0.18f))
            k.contains("time") ->
                Spec(PuIcons.Calendar, Color(0xFF93C5FD), Color(0xFF3B82F6).copy(alpha = 0.16f))
            else -> null
        }
    }
}

@Composable
fun BrandIconBadge(
    brandKey: String,
    fallbackGlyph: String,
    modifier: Modifier = Modifier,
    dim: Boolean = false,
    size: Dp = 40.dp,
) {
    val c = pu
    val spec = BrandIcons.resolve(brandKey)
    val shape = RoundedCornerShape(11.dp)
    val bg = when {
        dim -> c.bg
        spec != null -> spec.bgTint
        else -> c.bg
    }
    val border = if (spec != null && !dim) spec.tint.copy(alpha = 0.25f) else c.lineSoft
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (spec != null) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = if (dim) c.textSub else spec.tint,
                modifier = Modifier.size(size * 0.54f),
            )
        } else {
            Text(
                text = fallbackGlyph,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (dim) c.textSub else c.text,
            )
        }
    }
}
