package com.newcut.editor.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Standard canvas aspect ratio presets for Newcut projects.
 */
enum class CanvasAspectRatio(val label: String, val width: Int, val height: Int) {
    LANDSCAPE_16_9("16:9", 1920, 1080),
    PORTRAIT_9_16("9:16", 1080, 1920),
    SQUARE_1_1("1:1", 1080, 1080),
    PORTRAIT_4_5("4:5", 1080, 1350);

    companion object {
        fun fromDimensions(width: Int, height: Int): CanvasAspectRatio? =
            entries.firstOrNull { it.width == width && it.height == height }
    }
}

/**
 * Root project document representing an editable Newcut video timeline.
 * Shared as the single source of truth between the Compose UI and the MCP server.
 */
@Serializable
data class NewcutProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled Project",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val width: Int = 1920,
    val height: Int = 1080,
    val fps: Int = 30,
    val videoClips: List<VideoClip> = emptyList(),
    val audioClips: List<AudioClip> = emptyList(),
    val subtitles: List<SubtitleItem> = emptyList()
) {
    val totalVideoDurationMs: Long
        get() = videoClips.sumOf { it.effectiveDurationMs }

    val totalDurationMs: Long
        get() {
            val videoEnd = totalVideoDurationMs
            val audioEnd = audioClips.maxOfOrNull { it.startAtMs + it.effectiveDurationMs } ?: 0L
            val subEnd = subtitles.maxOfOrNull { it.endMs } ?: 0L
            return maxOf(videoEnd, audioEnd, subEnd)
        }
}

/**
 * Sequential video or image segment placed on the primary video track.
 */
@Serializable
data class VideoClip(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val displayName: String,
    val sourceDurationMs: Long,
    val isImage: Boolean = false,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val speed: Float = 1.0f,
    val rotationDegrees: Int = 0,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f
) {
    val trimmedSourceDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(100L)

    val effectiveDurationMs: Long
        get() {
            if (isImage) return trimmedSourceDurationMs
            val safeSpeed = speed.coerceIn(0.25f, 4.0f)
            return (trimmedSourceDurationMs / safeSpeed).toLong().coerceAtLeast(100L)
        }

    val hasVisualEffects: Boolean
        get() = rotationDegrees != 0 || brightness != 0f || contrast != 0f || saturation != 0f
}

/**
 * Audio clip placed at an explicit timeline offset (e.g., BGM or voiceover).
 */
@Serializable
data class AudioClip(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val displayName: String,
    val startAtMs: Long = 0L,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false
) {
    val effectiveDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(100L)
}

/**
 * Timed text overlay / subtitle item rendered over the preview and burned into exports.
 */
@Serializable
data class SubtitleItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val positionYPercent: Float = 0.84f,
    val fontSizeSp: Float = 20f,
    val colorHex: String = "#FFFFFF",
    val hasBackground: Boolean = true
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(100L)
}

/**
 * Lightweight summary used when listing saved projects.
 */
@Serializable
data class ProjectSummary(
    val id: String,
    val name: String,
    val updatedAtMs: Long,
    val clipCount: Int,
    val totalDurationMs: Long,
    val width: Int = 1920,
    val height: Int = 1080
)

/**
 * Maps a global timeline timestamp to a specific video clip and local source offset.
 */
data class TimelineClipLocation(
    val clipIndex: Int,
    val clip: VideoClip,
    val clipTimelineStartMs: Long,
    val localOffsetMs: Long
)

/**
 * Current state of an export job.
 */
sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progressPercent: Int, val outputPath: String) : ExportState
    data class Completed(
        val outputPath: String,
        val durationMs: Long,
        val fileSizeBytes: Long
    ) : ExportState
    data class Failed(val message: String) : ExportState
}
