package com.lamsa.agent.ui.cards

import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.lamsa.agent.cards.CardAction
import com.lamsa.agent.cards.VideoCard
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay

/**
 * Interactive in-chat Media3/ExoPlayer card.
 * Handles Android content:// gallery URIs, direct progressive HTTP media and HLS (.m3u8).
 * Playback state belongs to one player per card URI and is released when the card leaves composition.
 */
@Composable
fun VideoCardView(
    card: VideoCard,
    @Suppress("UNUSED_PARAMETER") onAction: (CardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pu
    val context = LocalContext.current
    val youtubeEmbedUrl = remember(card.uri, card.sourceUrl) {
        youtubeEmbedUrl(card.sourceUrl ?: card.uri)
    }
    val player = remember(card.uri) { ExoPlayer.Builder(context).build() }
    var isPlaying by remember(card.uri) { mutableStateOf(false) }
    var isLooping by remember(card.uri) { mutableStateOf(false) }
    var isSeeking by remember(card.uri) { mutableStateOf(false) }
    var durationMs by remember(card.uri) { mutableLongStateOf(((card.durationSec ?: 0).coerceAtLeast(0) * 1000L)) }
    var positionMs by remember(card.uri) { mutableLongStateOf(0L) }
    var errorMsg by remember(card.uri) { mutableStateOf<String?>(null) }
    var fullScreen by remember(card.uri) { mutableStateOf(false) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val actualDuration = player.duration
                if (actualDuration != C.TIME_UNSET && actualDuration > 0L) {
                    durationMs = actualDuration
                }
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    positionMs = durationMs
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isPlaying = false
                errorMsg = error.message ?: "Playback failed (${error.errorCodeName})"
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, card.uri) {
        errorMsg = null
        if (youtubeEmbedUrl == null) {
            player.setMediaItem(MediaItem.fromUri(Uri.parse(card.uri)))
            player.prepare()
        }
    }

    LaunchedEffect(isPlaying, isSeeking, player) {
        while (isPlaying) {
            if (!isSeeking) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
                val actualDuration = player.duration
                if (actualDuration != C.TIME_UNSET && actualDuration > 0L) {
                    durationMs = actualDuration
                }
            }
            delay(300L)
        }
    }

    fun seekTo(targetMs: Long) {
        val bounded = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        positionMs = bounded
        player.seekTo(bounded)
    }

    CardBox(modifier = modifier, label = card.title) {
        Text(
            text = card.title,
            color = c.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        card.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
            Text(
                text = sub,
                color = c.textSub,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        Spacer(Modifier.height(8.dp))

        if (youtubeEmbedUrl != null) {
            YoutubeEmbedPlayer(youtubeEmbedUrl)
        } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (fullScreen) {
                // Move the video surface into the dialog; a Media3 player should have one video surface at a time.
                Text(tr("Playing in full screen", "الفيديو في وضع ملء الشاشة"), color = Color.White, fontSize = 12.sp)
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        }
                    },
                    update = { view ->
                        if (view.player !== player) view.player = player
                    },
                    modifier = Modifier.fillMaxWidth().height(210.dp),
                )
            }
            errorMsg?.let { err ->
                Text(
                    text = err,
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .background(Color(0xAA000000), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        val safeDuration = durationMs.coerceAtLeast(1L)
        Slider(
            value = positionMs.coerceIn(0L, safeDuration).toFloat(),
            onValueChange = { value ->
                isSeeking = true
                positionMs = value.toLong()
            },
            onValueChangeFinished = {
                seekTo(positionMs)
                isSeeking = false
            },
            valueRange = 0f..safeDuration.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = c.accent,
                activeTrackColor = c.accent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${formatVideoClock(positionMs)} / ${formatVideoClock(durationMs)}",
                color = c.textSub,
                fontSize = 12.sp,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                VideoChipButton("-10s", c.chip, c.text) {
                    seekTo(positionMs - 10_000L)
                }
                Spacer(Modifier.width(5.dp))
                VideoChipButton(
                    label = if (isPlaying) tr("Pause") else tr("Play"),
                    bg = c.accent,
                    fg = Color.White,
                ) {
                    errorMsg = null
                    if (player.isPlaying) {
                        player.pause()
                    } else {
                        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                        player.play()
                    }
                }
                Spacer(Modifier.width(5.dp))
                VideoChipButton(
                    label = if (isLooping) "🔁 1" else "🔁",
                    bg = if (isLooping) c.accent else c.chip,
                    fg = if (isLooping) Color.White else c.text,
                ) {
                    isLooping = !isLooping
                    player.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                }
                Spacer(Modifier.width(5.dp))
                VideoChipButton("+10s", c.chip, c.text) {
                    seekTo(positionMs + 10_000L)
                }
                Spacer(Modifier.width(5.dp))
                VideoChipButton("⛶", c.chip, c.accentText) {
                    fullScreen = true
                }
                Spacer(Modifier.width(5.dp))
                VideoChipButton(tr("Open"), c.chip, c.accentText) {
                    runCatching {
                        val targetUri = Uri.parse(card.sourceUrl ?: card.uri)
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            if (card.uri.startsWith("content://")) {
                                setDataAndType(Uri.parse(card.uri), "video/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            } else {
                                data = targetUri
                            }
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }.onFailure { errorMsg = it.message ?: tr("Couldn't open the video") }
                }
            }
        }
        }
    }

    if (fullScreen && youtubeEmbedUrl == null) {
        Dialog(
            onDismissRequest = { fullScreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(card.title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        tr("Close", "إغلاق"),
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { fullScreen = false }.padding(8.dp),
                    )
                }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = true
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        }
                    },
                    update = { view ->
                        if (view.player !== player) view.player = player
                    },
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                )
            }
        }
    }
}

@Composable
private fun YoutubeEmbedPlayer(embedUrl: String) {
    val context = LocalContext.current
    val webView = remember(embedUrl) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.safeBrowsingEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host.orEmpty()
                    return host != "youtube-nocookie.com" &&
                        host != "www.youtube-nocookie.com" &&
                        host != "youtube.com" &&
                        !host.endsWith(".youtube.com")
                }
            }
            loadUrl(embedUrl)
        }
    }
    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    }
    AndroidView(
        factory = { webView },
        modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(12.dp)),
    )
}

internal fun youtubeEmbedUrl(raw: String): String? {
    val source = raw.trim()
    if (!source.startsWith("https://", ignoreCase = true)) return null
    val location = source.substring(8).substringBefore('#')
    val authority = location.substringBefore('/').substringBefore('?')
    val host = authority.lowercase().removePrefix("www.").removePrefix("m.")
    val pathAndQuery = location.substring(authority.length)
    val path = pathAndQuery.substringBefore('?').ifBlank { "/" }
    val query = pathAndQuery.substringAfter('?', "").substringBefore('#')
    val id = when {
        host == "youtu.be" -> path.trim('/').takeIf { it.isNotBlank() && "/" !in it }
        host == "youtube.com" && path == "/watch" ->
            query.split('&')
                .map { it.split('=', limit = 2) }
                .firstOrNull { it.firstOrNull() == "v" }
                ?.getOrNull(1)
        else -> null
    }?.takeIf { id ->
        id.length == 11 && id.all { it.isLetterOrDigit() || it == '_' || it == '-' }
    } ?: return null
    return Uri.Builder()
        .scheme("https")
        .authority("www.youtube-nocookie.com")
        .appendPath("embed")
        .appendPath(id)
        .appendQueryParameter("playsinline", "1")
        .build()
        .toString()
}

@Composable
private fun VideoChipButton(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(text = label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun formatVideoClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
