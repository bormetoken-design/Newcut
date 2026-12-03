package com.newcut.editor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.newcut.editor.R
import com.newcut.editor.core.model.AudioClip
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.SubtitleItem
import com.newcut.editor.core.model.VideoClip
import com.newcut.editor.mcp.McpServerUiState
import com.newcut.editor.ui.components.MultiTrackTimeline
import com.newcut.editor.ui.theme.NewcutColors
import java.util.Locale

@Composable
fun EditorScreen(
    project: NewcutProject,
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    playheadMs: Long,
    activeSubtitles: List<SubtitleItem>,
    canUndo: Boolean,
    canRedo: Boolean,
    selectedVideoClipId: String?,
    selectedAudioClipId: String?,
    selectedSubtitleId: String?,
    mcpState: McpServerUiState,
    snackbarHostState: SnackbarHostState,
    onOpenProjects: () -> Unit,
    onOpenMcpSettings: () -> Unit,
    onOpenExport: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onPickVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit,
    onAddSubtitleClick: () -> Unit,
    onSplitAtPlayhead: () -> Unit,
    onSelectVideoClip: (String) -> Unit,
    onSelectAudioClip: (String) -> Unit,
    onSelectSubtitle: (String) -> Unit,
    onTrimVideoClip: (clipId: String, trimStartMs: Long, trimEndMs: Long) -> Unit,
    onSetImageDuration: (clipId: String, durationMs: Long) -> Unit,
    onSetVideoSpeed: (clipId: String, speed: Float) -> Unit,
    onSetVideoVolume: (clipId: String, volume: Float, isMuted: Boolean) -> Unit,
    onSetVideoAdjustments: (clipId: String, rotationDegrees: Int?, brightness: Float?, contrast: Float?, saturation: Float?) -> Unit,
    onDuplicateVideoClip: (String) -> Unit,
    onMoveVideoClip: (clipId: String, delta: Int) -> Unit,
    onDeleteVideoClip: (String) -> Unit,
    onUpdateAudioClip: (clipId: String, startAtMs: Long?, trimStartMs: Long?, trimEndMs: Long?, volume: Float?, isMuted: Boolean?) -> Unit,
    onDeleteAudioClip: (String) -> Unit,
    onEditSubtitle: (SubtitleItem) -> Unit,
    onDeleteSubtitle: (String) -> Unit
) {
    val selectedVideo = project.videoClips.firstOrNull { it.id == selectedVideoClipId }
    val selectedAudio = project.audioClips.firstOrNull { it.id == selectedAudioClipId }
    val selectedSubtitle = project.subtitles.firstOrNull { it.id == selectedSubtitleId }

    val canvasRatio = (project.width.toFloat() / project.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.4f, 2.4f)

    Scaffold(
        containerColor = NewcutColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            EditorTopBar(
                projectName = project.name,
                canUndo = canUndo,
                canRedo = canRedo,
                mcpRunning = mcpState.isRunning,
                onOpenProjects = onOpenProjects,
                onUndo = onUndo,
                onRedo = onRedo,
                onOpenMcp = onOpenMcpSettings,
                onExport = onOpenExport
            )
        },
        bottomBar = {
            EditorActionDock(
                hasVideoClips = project.videoClips.isNotEmpty(),
                onPickVideo = onPickVideo,
                onPickPhoto = onPickPhoto,
                onPickAudio = onPickAudio,
                onAddSubtitle = onAddSubtitleClick,
                onSplit = onSplitAtPlayhead
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            // Preview Stage with canvas aspect ratio frame + live Subtitle overlay
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .height(220.dp),
                contentAlignment = Alignment.Center
            ) {
                val boxModifier = if (canvasRatio >= 1f) {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(canvasRatio)
                } else {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(canvasRatio)
                }

                Box(
                    modifier = boxModifier
                        .background(Color(0xFF07090C))
                        .border(1.dp, NewcutColors.Border),
                    contentAlignment = Alignment.Center
                ) {
                    if (project.videoClips.isNotEmpty()) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    useController = false
                                    player = exoPlayer
                                }
                            },
                            update = { view ->
                                if (view.player !== exoPlayer) {
                                    view.player = exoPlayer
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(
                                painter = painterResource(id = R.drawable.newcut_logo),
                                contentDescription = "Newcut Logo",
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "NEWCUT",
                                color = NewcutColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Tap + Video or + Photo to start",
                                color = NewcutColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    activeSubtitles.forEach { sub ->
                        val topWeight = sub.positionYPercent.coerceIn(0.08f, 0.92f)
                        val subColor = remember(sub.colorHex) {
                            runCatching { Color(android.graphics.Color.parseColor(sub.colorHex)) }
                                .getOrDefault(Color.White)
                        }
                        Column(modifier = Modifier.fillMaxSize()) {
                            Spacer(Modifier.weight(topWeight))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = sub.text,
                                    color = subColor,
                                    fontSize = (sub.fontSizeSp * 0.85f).sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (sub.hasBackground) Color.Black.copy(alpha = 0.68f)
                                            else Color.Transparent
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(Modifier.weight((1f - topWeight).coerceAtLeast(0.05f)))
                        }
                    }
                }
            }

            // Transport Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NewcutColors.SurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${formatTimeMs(playheadMs)} / ${formatTimeMs(project.totalDurationMs)}",
                    color = NewcutColors.TextSecondary,
                    fontSize = 12.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onSeekBy(-2000L) }) {
                        Icon(Icons.Default.FastRewind, contentDescription = "-2s", tint = NewcutColors.TextPrimary)
                    }
                    Surface(
                        shape = CircleShape,
                        color = NewcutColors.Primary,
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(onClick = onTogglePlayPause)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(onClick = { onSeekBy(2000L) }) {
                        Icon(Icons.Default.FastForward, contentDescription = "+2s", tint = NewcutColors.TextPrimary)
                    }
                }
                Text(
                    text = "${project.width}x${project.height}",
                    color = NewcutColors.TextSecondary,
                    fontSize = 11.sp
                )
            }

            // Multi-Track Timeline
            MultiTrackTimeline(
                project = project,
                playheadMs = playheadMs,
                selectedVideoClipId = selectedVideoClipId,
                selectedAudioClipId = selectedAudioClipId,
                selectedSubtitleId = selectedSubtitleId,
                onSeekMs = onSeekMs,
                onSelectVideoClip = onSelectVideoClip,
                onSelectAudioClip = onSelectAudioClip,
                onSelectSubtitle = onSelectSubtitle
            )

            // Context Inspector
            Spacer(Modifier.height(6.dp))
            when {
                selectedVideo != null -> {
                    val clipIndex = project.videoClips.indexOfFirst { it.id == selectedVideo.id }
                    VideoClipInspector(
                        clip = selectedVideo,
                        canMoveLeft = clipIndex > 0,
                        canMoveRight = clipIndex in 0 until project.videoClips.lastIndex,
                        onTrimChange = { start, end -> onTrimVideoClip(selectedVideo.id, start, end) },
                        onImageDurationChange = { dur -> onSetImageDuration(selectedVideo.id, dur) },
                        onSpeedChange = { spd -> onSetVideoSpeed(selectedVideo.id, spd) },
                        onVolumeChange = { vol, muted -> onSetVideoVolume(selectedVideo.id, vol, muted) },
                        onRotate90 = {
                            onSetVideoAdjustments(
                                selectedVideo.id,
                                (selectedVideo.rotationDegrees + 90) % 360,
                                null,
                                null,
                                null
                            )
                        },
                        onColorChange = { b, c, s ->
                            onSetVideoAdjustments(selectedVideo.id, null, b, c, s)
                        },
                        onDuplicate = { onDuplicateVideoClip(selectedVideo.id) },
                        onMoveLeft = { onMoveVideoClip(selectedVideo.id, -1) },
                        onMoveRight = { onMoveVideoClip(selectedVideo.id, 1) },
                        onDelete = { onDeleteVideoClip(selectedVideo.id) }
                    )
                }
                selectedAudio != null -> {
                    AudioClipInspector(
                        clip = selectedAudio,
                        onUpdate = { startAt, trimS, trimE, vol, muted ->
                            onUpdateAudioClip(selectedAudio.id, startAt, trimS, trimE, vol, muted)
                        },
                        onDelete = { onDeleteAudioClip(selectedAudio.id) }
                    )
                }
                selectedSubtitle != null -> {
                    SubtitleInspector(
                        subtitle = selectedSubtitle,
                        onEdit = { onEditSubtitle(selectedSubtitle) },
                        onDelete = { onDeleteSubtitle(selectedSubtitle.id) }
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun EditorTopBar(
    projectName: String,
    canUndo: Boolean,
    canRedo: Boolean,
    mcpRunning: Boolean,
    onOpenProjects: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenMcp: () -> Unit,
    onExport: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NewcutColors.Surface)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onOpenProjects) {
            Image(
                painter = painterResource(id = R.drawable.newcut_logo),
                contentDescription = "Newcut Projects",
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
        }
        Text(
            text = projectName,
            color = NewcutColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenProjects)
        )
        IconButton(onClick = onUndo, enabled = canUndo) {
            Icon(
                Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                tint = if (canUndo) NewcutColors.TextPrimary else NewcutColors.Border
            )
        }
        IconButton(onClick = onRedo, enabled = canRedo) {
            Icon(
                Icons.AutoMirrored.Filled.Redo,
                contentDescription = "Redo",
                tint = if (canRedo) NewcutColors.TextPrimary else NewcutColors.Border
            )
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (mcpRunning) NewcutColors.AudioTrack.copy(alpha = 0.2f) else NewcutColors.SurfaceElevated)
                .border(
                    1.dp,
                    if (mcpRunning) NewcutColors.AudioTrack else NewcutColors.Border,
                    RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onOpenMcp)
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Hub,
                contentDescription = "MCP",
                tint = if (mcpRunning) NewcutColors.AudioTrack else NewcutColors.TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (mcpRunning) "MCP ON" else "MCP",
                color = if (mcpRunning) NewcutColors.AudioTrack else NewcutColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(6.dp))
        Button(
            onClick = onExport,
            colors = ButtonDefaults.buttonColors(containerColor = NewcutColors.Primary),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Export", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun EditorActionDock(
    hasVideoClips: Boolean,
    onPickVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickAudio: () -> Unit,
    onAddSubtitle: () -> Unit,
    onSplit: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NewcutColors.Surface)
            .border(1.dp, NewcutColors.Border)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        DockButton(Icons.Default.VideoCall, "+ Video", onClick = onPickVideo)
        DockButton(Icons.Default.AddPhotoAlternate, "+ Photo", onClick = onPickPhoto)
        DockButton(Icons.Default.Audiotrack, "+ Audio", onClick = onPickAudio)
        DockButton(Icons.Default.Subtitles, "+ Sub", onClick = onAddSubtitle)
        DockButton(Icons.Default.ContentCut, "Split", enabled = hasVideoClips, onClick = onSplit)
    }
}

@Composable
private fun DockButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val tint = if (enabled) NewcutColors.TextPrimary else NewcutColors.Border
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun VideoClipInspector(
    clip: VideoClip,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onTrimChange: (Long, Long) -> Unit,
    onImageDurationChange: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onVolumeChange: (Float, Boolean) -> Unit,
    onRotate90: () -> Unit,
    onColorChange: (Float, Float, Float) -> Unit,
    onDuplicate: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDelete: () -> Unit
) {
    var showColorPanel by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NewcutColors.Surface)
            .border(1.dp, NewcutColors.Border, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = clip.displayName,
                    color = NewcutColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (clip.isImage) {
                        "Photo Duration: ${formatTimeMs(clip.effectiveDurationMs)} • Rot ${clip.rotationDegrees}°"
                    } else {
                        "Trim: ${formatTimeMs(clip.trimStartMs)} -> ${formatTimeMs(clip.trimEndMs)} (${formatTimeMs(clip.effectiveDurationMs)})"
                    },
                    color = NewcutColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = onMoveLeft, enabled = canMoveLeft, modifier = Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move left", tint = if (canMoveLeft) NewcutColors.TextPrimary else NewcutColors.Border, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onMoveRight, enabled = canMoveRight, modifier = Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move right", tint = if (canMoveRight) NewcutColors.TextPrimary else NewcutColors.Border, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onRotate90, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90", tint = NewcutColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDuplicate, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate", tint = NewcutColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete clip", tint = NewcutColors.Danger, modifier = Modifier.size(18.dp))
            }
        }

        if (clip.isImage) {
            Text("Display Duration (${formatTimeMs(clip.effectiveDurationMs)})", color = NewcutColors.TextSecondary, fontSize = 11.sp)
            Slider(
                value = clip.effectiveDurationMs.toFloat().coerceIn(500f, 15000f),
                onValueChange = { onImageDurationChange(it.toLong()) },
                valueRange = 500f..15000f
            )
        } else {
            val maxDuration = clip.sourceDurationMs.coerceAtLeast(200L).toFloat()
            val startF = clip.trimStartMs.toFloat().coerceIn(0f, maxDuration - 100f)
            val endF = clip.trimEndMs.toFloat().coerceIn(startF + 100f, maxDuration)
            RangeSlider(
                value = startF..endF,
                onValueChange = { range ->
                    val s = range.start.toLong()
                    val e = range.endInclusive.toLong().coerceAtLeast(s + 100L)
                    onTrimChange(s, e)
                },
                valueRange = 0f..maxDuration
            )

            // Speed & Audio Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Speed:", color = NewcutColors.TextSecondary, fontSize = 11.sp)
                listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { spd ->
                    FilterChip(
                        selected = kotlin.math.abs(clip.speed - spd) < 0.05f,
                        onClick = { onSpeedChange(spd) },
                        label = { Text("${spd}x", fontSize = 11.sp) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onVolumeChange(clip.volume, !clip.isMuted) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        if (clip.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Mute",
                        tint = if (clip.isMuted) NewcutColors.Danger else NewcutColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text("Vol ${(clip.volume * 100).toInt()}%", color = NewcutColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(64.dp))
                Slider(
                    value = clip.volume,
                    onValueChange = { onVolumeChange(it, clip.isMuted) },
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Color / FX toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(NewcutColors.SurfaceElevated)
                .clickable { showColorPanel = !showColorPanel }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = NewcutColors.Secondary, modifier = Modifier.size(16.dp))
                Text(
                    text = if (showColorPanel) "Hide Color & Adjustments" else "Color & Adjustments (Brightness / Contrast / Saturation)",
                    color = NewcutColors.TextPrimary,
                    fontSize = 11.sp
                )
            }
            if (clip.hasVisualEffects) {
                TextButton(
                    onClick = { onColorChange(0f, 0f, 0f) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                ) {
                    Text("Reset", fontSize = 11.sp)
                }
            }
        }

        if (showColorPanel) {
            Text("Brightness (${String.format(Locale.US, "%.2f", clip.brightness)})", color = NewcutColors.TextSecondary, fontSize = 11.sp)
            Slider(
                value = clip.brightness,
                onValueChange = { onColorChange(it, clip.contrast, clip.saturation) },
                valueRange = -0.5f..0.5f
            )
            Text("Contrast (${String.format(Locale.US, "%.2f", clip.contrast)})", color = NewcutColors.TextSecondary, fontSize = 11.sp)
            Slider(
                value = clip.contrast,
                onValueChange = { onColorChange(clip.brightness, it, clip.saturation) },
                valueRange = -0.5f..0.5f
            )
            Text("Saturation (${clip.saturation.toInt()})", color = NewcutColors.TextSecondary, fontSize = 11.sp)
            Slider(
                value = clip.saturation,
                onValueChange = { onColorChange(clip.brightness, clip.contrast, it) },
                valueRange = -100f..100f
            )
        }
    }
}

@Composable
private fun AudioClipInspector(
    clip: AudioClip,
    onUpdate: (startAtMs: Long?, trimStartMs: Long?, trimEndMs: Long?, volume: Float?, isMuted: Boolean?) -> Unit,
    onDelete: () -> Unit
) {
    val maxDur = clip.sourceDurationMs.coerceAtLeast(200L).toFloat()
    val trimStartF = clip.trimStartMs.toFloat().coerceIn(0f, maxDur - 100f)
    val trimEndF = clip.trimEndMs.toFloat().coerceIn(trimStartF + 100f, maxDur)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NewcutColors.Surface)
            .border(1.dp, NewcutColors.Border, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Audio: ${clip.displayName}", color = NewcutColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "Start: ${formatTimeMs(clip.startAtMs)} • Length: ${formatTimeMs(clip.effectiveDurationMs)}",
                    color = NewcutColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = { onUpdate(null, null, null, null, !clip.isMuted) }) {
                Icon(
                    if (clip.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Mute audio",
                    tint = if (clip.isMuted) NewcutColors.Danger else NewcutColors.AudioTrack
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete audio", tint = NewcutColors.Danger)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Offset:", color = NewcutColors.TextSecondary, fontSize = 11.sp)
            FilterChip(
                selected = false,
                onClick = { onUpdate((clip.startAtMs - 500L).coerceAtLeast(0L), null, null, null, null) },
                label = { Text("-0.5s", fontSize = 11.sp) }
            )
            FilterChip(
                selected = false,
                onClick = { onUpdate(clip.startAtMs + 500L, null, null, null, null) },
                label = { Text("+0.5s", fontSize = 11.sp) }
            )
            Text("Vol ${(clip.volume * 100).toInt()}%", color = NewcutColors.TextSecondary, fontSize = 11.sp)
        }

        Slider(
            value = clip.volume,
            onValueChange = { onUpdate(null, null, null, it, clip.isMuted) },
            valueRange = 0f..1.5f
        )

        Text("Trim Audio (${formatTimeMs(clip.trimStartMs)} -> ${formatTimeMs(clip.trimEndMs)})", color = NewcutColors.TextSecondary, fontSize = 11.sp)
        RangeSlider(
            value = trimStartF..trimEndF,
            onValueChange = { range ->
                val s = range.start.toLong()
                val e = range.endInclusive.toLong().coerceAtLeast(s + 100L)
                onUpdate(null, s, e, null, null)
            },
            valueRange = 0f..maxDur
        )
    }
}

@Composable
private fun SubtitleInspector(
    subtitle: SubtitleItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NewcutColors.Surface)
            .border(1.dp, NewcutColors.Border, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(subtitle.text, color = NewcutColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2)
            Text("${formatTimeMs(subtitle.startMs)} -> ${formatTimeMs(subtitle.endMs)} • ${subtitle.fontSizeSp.toInt()}sp", color = NewcutColors.TextSecondary, fontSize = 11.sp)
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Default.Edit, contentDescription = "Edit subtitle", tint = NewcutColors.SubtitleTrack)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "Delete subtitle", tint = NewcutColors.Danger)
        }
    }
}
