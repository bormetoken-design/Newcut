package com.newcut.editor.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newcut.editor.core.model.AudioClip
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.SubtitleItem
import com.newcut.editor.core.model.VideoClip
import com.newcut.editor.media.MediaMetadataHelper
import com.newcut.editor.ui.formatTimeMs
import com.newcut.editor.ui.theme.NewcutColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val BASE_DP_PER_SECOND = 36f

@Composable
fun MultiTrackTimeline(
    project: NewcutProject,
    playheadMs: Long,
    selectedVideoClipId: String?,
    selectedAudioClipId: String?,
    selectedSubtitleId: String?,
    onSeekMs: (Long) -> Unit,
    onSelectVideoClip: (String) -> Unit,
    onSelectAudioClip: (String) -> Unit,
    onSelectSubtitle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var zoomFactor by remember { mutableFloatStateOf(1.0f) }
    val dpPerSecond = BASE_DP_PER_SECOND * zoomFactor

    val totalMs = project.totalDurationMs.coerceAtLeast(1000L)
    val timelineScroll = rememberScrollState()
    val totalWidthDp: Dp = ((totalMs / 1000f) * dpPerSecond).dp.coerceAtLeast(320.dp)

    val thumbnailCache = remember { mutableStateMapOf<String, Bitmap?>() }
    LaunchedEffect(project.videoClips) {
        project.videoClips.forEach { clip ->
            if (!thumbnailCache.containsKey(clip.uriString)) {
                val bmp = withContext(Dispatchers.IO) {
                    MediaMetadataHelper.loadThumbnail(context, clip.uriString, clip.isImage)
                }
                thumbnailCache[clip.uriString] = bmp
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(NewcutColors.Surface)
            .padding(vertical = 6.dp)
    ) {
        // Scrubber slider + Zoom controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatTimeMs(playheadMs),
                color = NewcutColors.Primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = playheadMs.toFloat().coerceIn(0f, totalMs.toFloat()),
                onValueChange = { onSeekMs(it.toLong()) },
                valueRange = 0f..totalMs.toFloat(),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp),
                colors = SliderDefaults.colors(
                    thumbColor = NewcutColors.Primary,
                    activeTrackColor = NewcutColors.Primary,
                    inactiveTrackColor = NewcutColors.Border
                )
            )
            IconButton(
                onClick = { zoomFactor = (zoomFactor - 0.5f).coerceAtLeast(0.5f) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = NewcutColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
            Text(
                text = "${zoomFactor}x",
                color = NewcutColors.TextSecondary,
                fontSize = 10.sp
            )
            IconButton(
                onClick = { zoomFactor = (zoomFactor + 0.5f).coerceAtMost(3.0f) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = NewcutColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }

        // Scrollable multi-track area with clickable Time Ruler + Playhead needle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(timelineScroll)
                .padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier.width(totalWidthDp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TimeRulerRow(
                    totalMs = totalMs,
                    dpPerSecond = dpPerSecond,
                    onTapSeekMs = { tapPx ->
                        val tapDp = with(density) { tapPx.toDp().value }
                        val seekMs = ((tapDp / dpPerSecond) * 1000f).toLong().coerceIn(0L, totalMs)
                        onSeekMs(seekMs)
                    }
                )

                TrackLabelRow(
                    icon = { Icon(Icons.Default.Movie, contentDescription = null, tint = NewcutColors.Secondary, modifier = Modifier.size(14.dp)) },
                    title = "VIDEO / PHOTOS (${project.videoClips.size})"
                )
                VideoTrackRow(
                    clips = project.videoClips,
                    dpPerSecond = dpPerSecond,
                    selectedId = selectedVideoClipId,
                    thumbnailCache = thumbnailCache,
                    onSelect = onSelectVideoClip
                )

                TrackLabelRow(
                    icon = { Icon(Icons.Default.Audiotrack, contentDescription = null, tint = NewcutColors.AudioTrack, modifier = Modifier.size(14.dp)) },
                    title = "AUDIO (${project.audioClips.size})"
                )
                AudioTrackRow(
                    clips = project.audioClips,
                    dpPerSecond = dpPerSecond,
                    selectedId = selectedAudioClipId,
                    onSelect = onSelectAudioClip
                )

                TrackLabelRow(
                    icon = { Icon(Icons.Default.Subtitles, contentDescription = null, tint = NewcutColors.SubtitleTrack, modifier = Modifier.size(14.dp)) },
                    title = "SUBTITLES (${project.subtitles.size})"
                )
                SubtitleTrackRow(
                    subtitles = project.subtitles,
                    dpPerSecond = dpPerSecond,
                    selectedId = selectedSubtitleId,
                    onSelect = onSelectSubtitle
                )
            }

            // Playhead vertical line
            val playheadOffsetDp = ((playheadMs.coerceIn(0L, totalMs) / 1000f) * dpPerSecond).dp
            Box(
                modifier = Modifier
                    .offset(x = playheadOffsetDp)
                    .width(2.dp)
                    .height(206.dp)
                    .background(NewcutColors.Primary)
            )
        }
    }
}

@Composable
private fun TimeRulerRow(
    totalMs: Long,
    dpPerSecond: Float,
    onTapSeekMs: (Float) -> Unit
) {
    val totalSeconds = (totalMs / 1000L).toInt().coerceAtLeast(1)
    val stepSeconds = if (dpPerSecond >= 60f) 1 else if (dpPerSecond >= 30f) 2 else 5

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .background(NewcutColors.Background.copy(alpha = 0.7f))
            .pointerInput(totalMs, dpPerSecond) {
                detectTapGestures { offset -> onTapSeekMs(offset.x) }
            }
    ) {
        for (sec in 0..totalSeconds step stepSeconds) {
            val xDp = (sec * dpPerSecond).dp
            Column(modifier = Modifier.offset(x = xDp)) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(6.dp)
                        .background(NewcutColors.TextSecondary.copy(alpha = 0.7f))
                )
                Text(
                    text = "${sec}s",
                    color = NewcutColors.TextSecondary,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun TrackLabelRow(
    icon: @Composable () -> Unit,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        icon()
        Text(
            text = title,
            color = NewcutColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun VideoTrackRow(
    clips: List<VideoClip>,
    dpPerSecond: Float,
    selectedId: String?,
    thumbnailCache: Map<String, Bitmap?>,
    onSelect: (String) -> Unit
) {
    if (clips.isEmpty()) {
        EmptyTrackPlaceholder("Tap + Video or + Photo below to build your timeline")
        return
    }
    Row(
        modifier = Modifier.height(52.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        clips.forEach { clip ->
            val widthDp = ((clip.effectiveDurationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(72.dp)
            val isSelected = clip.id == selectedId
            val thumb = thumbnailCache[clip.uriString]

            Surface(
                modifier = Modifier
                    .width(widthDp)
                    .fillMaxHeight()
                    .clickable { onSelect(clip.id) },
                color = if (isSelected) NewcutColors.Secondary.copy(alpha = 0.35f) else NewcutColors.SurfaceElevated,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) NewcutColors.Primary else NewcutColors.Secondary.copy(alpha = 0.6f)
                )
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.45f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.3f))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (clip.isImage) {
                                Icon(
                                    Icons.Default.Image,
                                    contentDescription = null,
                                    tint = NewcutColors.SubtitleTrack,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = clip.displayName,
                                color = NewcutColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val meta = buildString {
                            append(formatTimeMs(clip.effectiveDurationMs))
                            if (!clip.isImage && clip.speed != 1.0f) append(" • ${clip.speed}x")
                            if (clip.isMuted) append(" • Mute")
                            if (clip.hasVisualEffects) append(" • FX")
                        }
                        Text(
                            text = meta,
                            color = NewcutColors.TextPrimary.copy(alpha = 0.85f),
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioTrackRow(
    clips: List<AudioClip>,
    dpPerSecond: Float,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    if (clips.isEmpty()) {
        EmptyTrackPlaceholder("No audio tracks added")
        return
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        clips.forEach { audio ->
            val startDp = ((audio.startAtMs / 1000f) * dpPerSecond).dp
            val widthDp = ((audio.effectiveDurationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(60.dp)
            val isSelected = audio.id == selectedId
            Box(
                modifier = Modifier
                    .offset(x = startDp)
                    .width(widthDp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(NewcutColors.AudioTrack.copy(alpha = if (isSelected) 0.45f else 0.22f))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) NewcutColors.Primary else NewcutColors.AudioTrack,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .clickable { onSelect(audio.id) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = audio.displayName + if (audio.isMuted) " (Muted)" else "",
                    color = NewcutColors.TextPrimary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SubtitleTrackRow(
    subtitles: List<SubtitleItem>,
    dpPerSecond: Float,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    if (subtitles.isEmpty()) {
        EmptyTrackPlaceholder("No subtitles yet")
        return
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        subtitles.forEach { sub ->
            val startDp = ((sub.startMs / 1000f) * dpPerSecond).dp
            val widthDp = ((sub.durationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(56.dp)
            val isSelected = sub.id == selectedId
            Box(
                modifier = Modifier
                    .offset(x = startDp)
                    .width(widthDp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(NewcutColors.SubtitleTrack.copy(alpha = if (isSelected) 0.45f else 0.24f))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) NewcutColors.Primary else NewcutColors.SubtitleTrack,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .clickable { onSelect(sub.id) }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = sub.text.replace("\n", " "),
                    color = Color.White,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyTrackPlaceholder(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(NewcutColors.Background.copy(alpha = 0.6f))
            .border(1.dp, NewcutColors.Border, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(text = label, color = NewcutColors.TextSecondary, fontSize = 11.sp)
    }
}
