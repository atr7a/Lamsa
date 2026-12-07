package com.lamsa.agent.ui.cards

import android.content.Intent
import android.net.Uri
import android.widget.VideoView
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
import androidx.compose.runtime.mutableIntStateOf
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
import com.lamsa.agent.cards.CardAction
import com.lamsa.agent.cards.VideoCard
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.delay

/**
 * Interactive inline video player card rendered directly inside the Lamsa chat stream.
 * Supports local gallery content:// URIs and direct http(s):// .mp4/.m3u8 streams with scrubbing.
 */
@Composable
fun VideoCardView(
    card: VideoCard,
    @Suppress("UNUSED_PARAMETER") onAction: (CardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pu
    val context = LocalContext.current
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf((card.durationSec ?: 0) * 1000) }
    var positionMs by remember { mutableIntStateOf(0) }
    var isSeeking by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isPlaying, videoViewRef) {
        while (isPlaying) {
            val vv = videoViewRef
            if (vv != null && !isSeeking) {
                runCatching {
                    val dur = vv.duration
                    if (dur > 0) durationMs = dur
                    positionMs = vv.currentPosition.coerceAtLeast(0)
                }
            }
            delay(350)
        }
    }

    DisposableEffect(card.uri) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
        }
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(Uri.parse(card.uri))
                        setOnPreparedListener { mp ->
                            errorMsg = null
                            if (mp.duration > 0) durationMs = mp.duration
                            seekTo(1)
                        }
                        setOnCompletionListener {
                            isPlaying = false
                            positionMs = durationMs
                        }
                        setOnErrorListener { _, what, extra ->
                            isPlaying = false
                            errorMsg = "Playback error ($what/$extra)"
                            true
                        }
                        videoViewRef = this
                    }
                },
                modifier = Modifier.fillMaxWidth().height(210.dp),
            )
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

        val maxFloat = durationMs.coerceAtLeast(1).toFloat()
        Slider(
            value = positionMs.coerceIn(0, durationMs.coerceAtLeast(1)).toFloat(),
            onValueChange = { v ->
                isSeeking = true
                positionMs = v.toInt()
            },
            onValueChangeFinished = {
                runCatching { videoViewRef?.seekTo(positionMs) }
                isSeeking = false
            },
            valueRange = 0f..maxFloat,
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
                    val target = (positionMs - 10_000).coerceAtLeast(0)
                    positionMs = target
                    runCatching { videoViewRef?.seekTo(target) }
                }
                Spacer(Modifier.width(6.dp))
                VideoChipButton(
                    label = if (isPlaying) tr("Pause") else tr("Play"),
                    bg = c.accent,
                    fg = Color.White,
                ) {
                    val vv = videoViewRef ?: return@VideoChipButton
                    if (isPlaying) {
                        runCatching { vv.pause() }
                        isPlaying = false
                    } else {
                        errorMsg = null
                        runCatching {
                            vv.start()
                            isPlaying = true
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                VideoChipButton("+10s", c.chip, c.text) {
                    val target = (positionMs + 10_000).coerceAtMost(durationMs.coerceAtLeast(positionMs))
                    positionMs = target
                    runCatching { videoViewRef?.seekTo(target) }
                }
                Spacer(Modifier.width(6.dp))
                VideoChipButton(tr("Open"), c.chip, c.accentText) {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            val targetUri = Uri.parse(card.sourceUrl ?: card.uri)
                            if (card.uri.startsWith("content://")) {
                                setDataAndType(Uri.parse(card.uri), "video/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            } else {
                                data = targetUri
                            }
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                }
            }
        }
    }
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

private fun formatVideoClock(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}
