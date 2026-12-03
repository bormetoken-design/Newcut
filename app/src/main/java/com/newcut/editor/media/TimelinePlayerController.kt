package com.newcut.editor.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.exoplayer.ExoPlayer
import com.newcut.editor.core.model.AudioClip
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.VideoClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates real-time ExoPlayer preview across sequential trimmed video/image clips,
 * applies live playback speed/volume/effects, and keeps timeline audio tracks in sync.
 */
class TimelinePlayerController(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()
    private val audioPlayer: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentClips: List<VideoClip> = emptyList()
    private var clipTimelineStarts: List<Long> = emptyList()
    private var lastSyncedSignature: String = ""
    private var lastEffectsSignature: String = ""
    private var loadedAudioClipId: String? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private val _currentClipIndex = MutableStateFlow(0)
    val currentClipIndex: StateFlow<Int> = _currentClipIndex.asStateFlow()

    private var activeProject: NewcutProject = NewcutProject()

    private val pollRunnable = object : Runnable {
        override fun run() {
            updatePlayheadFromPlayer()
            syncAudioPlayerTo(_playheadMs.value, play = player.isPlaying)
            if (player.isPlaying) {
                mainHandler.postDelayed(this, 50L)
            }
        }
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                if (isPlaying) {
                    syncAudioPlayerTo(_playheadMs.value, play = true)
                    mainHandler.removeCallbacks(pollRunnable)
                    mainHandler.post(pollRunnable)
                } else {
                    audioPlayer.pause()
                    mainHandler.removeCallbacks(pollRunnable)
                    updatePlayheadFromPlayer()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    _isPlaying.value = false
                    audioPlayer.pause()
                }
                updatePlayheadFromPlayer()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                applyClipPlaybackParams(player.currentMediaItemIndex)
                updatePlayheadFromPlayer()
            }
        })
    }

    @OptIn(UnstableApi::class)
    fun syncProject(project: NewcutProject) {
        activeProject = project
        val signature = project.videoClips.joinToString("|") {
            "${it.id}:${it.uriString}:${it.isImage}:${it.trimStartMs}:${it.trimEndMs}:${it.volume}:${it.isMuted}:${it.speed}:${it.rotationDegrees}:${it.brightness}:${it.contrast}:${it.saturation}"
        } + "::" + project.audioClips.joinToString("|") {
            "${it.id}:${it.uriString}:${it.startAtMs}:${it.trimStartMs}:${it.trimEndMs}:${it.volume}:${it.isMuted}"
        }

        if (signature == lastSyncedSignature) return
        lastSyncedSignature = signature

        val previousPlayhead = _playheadMs.value
        val wasPlaying = player.isPlaying

        currentClips = project.videoClips
        val starts = mutableListOf<Long>()
        var cursor = 0L
        for (clip in currentClips) {
            starts += cursor
            cursor += clip.effectiveDurationMs
        }
        clipTimelineStarts = starts

        if (currentClips.isEmpty()) {
            player.stop()
            player.clearMediaItems()
            audioPlayer.stop()
            audioPlayer.clearMediaItems()
            loadedAudioClipId = null
            _playheadMs.value = 0L
            _currentClipIndex.value = 0
            return
        }

        val mediaItems = currentClips.map { clip ->
            val builder = MediaItem.Builder()
                .setUri(Uri.parse(clip.uriString))
                .setMediaId(clip.id)
            if (clip.isImage) {
                builder.setImageDurationMs(clip.effectiveDurationMs)
            } else {
                builder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs(clip.trimEndMs)
                        .build()
                )
            }
            builder.build()
        }

        val hasImages = currentClips.any { it.isImage }
        val activeForEffects = currentClips.getOrNull(_currentClipIndex.value.coerceIn(0, currentClips.lastIndex))
        val effectsSig = if (hasImages || activeForEffects == null) {
            ""
        } else {
            "${activeForEffects.rotationDegrees}:${activeForEffects.brightness}:${activeForEffects.contrast}:${activeForEffects.saturation}"
        }

        if (effectsSig != lastEffectsSignature) {
            lastEffectsSignature = effectsSig
            val effects = if (hasImages || activeForEffects == null) {
                emptyList()
            } else {
                buildPreviewEffects(activeForEffects)
            }
            player.setVideoEffects(effects)
        }

        player.setMediaItems(mediaItems, /* resetPosition = */ true)
        player.prepare()
        applyClipPlaybackParams(0)

        loadedAudioClipId = null
        val clamped = previousPlayhead.coerceIn(0L, project.totalVideoDurationMs.coerceAtLeast(0L))
        seekToTimelineMs(clamped)
        if (wasPlaying) {
            player.play()
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildPreviewEffects(clip: VideoClip): List<Effect> {
        val list = mutableListOf<Effect>()
        if (clip.rotationDegrees != 0) {
            list += ScaleAndRotateTransformation.Builder()
                .setRotationDegrees(-clip.rotationDegrees.toFloat())
                .build()
        }
        if (clip.brightness != 0f) {
            list += Brightness(clip.brightness.coerceIn(-0.8f, 0.8f))
        }
        if (clip.contrast != 0f) {
            list += Contrast(clip.contrast.coerceIn(-0.8f, 0.8f))
        }
        if (clip.saturation != 0f) {
            list += HslAdjustment.Builder()
                .adjustSaturation(clip.saturation.coerceIn(-100f, 100f))
                .build()
        }
        return list
    }

    fun togglePlayPause() {
        if (currentClips.isEmpty()) return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                seekToTimelineMs(0L)
            }
            player.play()
        }
    }

    fun pause() {
        if (player.isPlaying) {
            player.pause()
        }
        if (audioPlayer.isPlaying) {
            audioPlayer.pause()
        }
    }

    fun seekToTimelineMs(timelineMs: Long) {
        if (currentClips.isEmpty()) {
            _playheadMs.value = 0L
            return
        }
        val total = currentClips.sumOf { it.effectiveDurationMs }
        val target = timelineMs.coerceIn(0L, total)

        var targetIndex = currentClips.lastIndex
        var localOffset = 0L
        for (i in currentClips.indices) {
            val start = clipTimelineStarts[i]
            val end = start + currentClips[i].effectiveDurationMs
            if (target < end || i == currentClips.lastIndex) {
                targetIndex = i
                val clip = currentClips[i]
                val rawLocal = (target - start).coerceIn(0L, clip.effectiveDurationMs)
                localOffset = if (clip.isImage) rawLocal else (rawLocal * clip.speed).toLong()
                break
            }
        }

        player.seekTo(targetIndex, localOffset)
        applyClipPlaybackParams(targetIndex)
        _currentClipIndex.value = targetIndex
        _playheadMs.value = target
        syncAudioPlayerTo(target, play = player.isPlaying)
    }

    fun seekBy(deltaMs: Long) {
        seekToTimelineMs(_playheadMs.value + deltaMs)
    }

    private fun applyClipPlaybackParams(index: Int) {
        val clip = currentClips.getOrNull(index) ?: return
        player.volume = if (clip.isMuted) 0f else clip.volume.coerceIn(0f, 1f)
        val speed = if (clip.isImage) 1.0f else clip.speed.coerceIn(0.25f, 4.0f)
        player.setPlaybackSpeed(speed)
    }

    private fun syncAudioPlayerTo(timelineMs: Long, play: Boolean) {
        val activeAudio: AudioClip? = activeProject.audioClips.firstOrNull { audio ->
            !audio.isMuted && timelineMs in audio.startAtMs until (audio.startAtMs + audio.effectiveDurationMs)
        }

        if (activeAudio == null) {
            if (audioPlayer.isPlaying) audioPlayer.pause()
            return
        }

        if (loadedAudioClipId != activeAudio.id) {
            loadedAudioClipId = activeAudio.id
            val audioItem = MediaItem.Builder()
                .setUri(Uri.parse(activeAudio.uriString))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(activeAudio.trimStartMs)
                        .setEndPositionMs(activeAudio.trimEndMs)
                        .build()
                )
                .build()
            audioPlayer.setMediaItem(audioItem)
            audioPlayer.prepare()
        }

        audioPlayer.volume = activeAudio.volume.coerceIn(0f, 1f)
        val targetOffset = (timelineMs - activeAudio.startAtMs).coerceIn(0L, activeAudio.effectiveDurationMs)

        if (!play) {
            audioPlayer.seekTo(targetOffset)
            if (audioPlayer.isPlaying) audioPlayer.pause()
        } else {
            val drift = kotlin.math.abs(audioPlayer.currentPosition - targetOffset)
            if (!audioPlayer.isPlaying || drift > 350L) {
                audioPlayer.seekTo(targetOffset)
                audioPlayer.play()
            }
        }
    }

    private fun updatePlayheadFromPlayer() {
        if (currentClips.isEmpty()) {
            _playheadMs.value = 0L
            return
        }
        val idx = player.currentMediaItemIndex.coerceIn(0, currentClips.lastIndex)
        val clip = currentClips[idx]
        val clipStart = clipTimelineStarts.getOrElse(idx) { 0L }
        val sourcePos = player.currentPosition.coerceAtLeast(0L)
        val timelineLocalPos = if (clip.isImage) {
            sourcePos
        } else {
            (sourcePos / clip.speed.coerceIn(0.25f, 4.0f)).toLong()
        }
        _currentClipIndex.value = idx
        _playheadMs.value = (clipStart + timelineLocalPos).coerceAtMost(activeProject.totalVideoDurationMs)
    }

    fun release() {
        mainHandler.removeCallbacks(pollRunnable)
        player.release()
        audioPlayer.release()
    }
}
