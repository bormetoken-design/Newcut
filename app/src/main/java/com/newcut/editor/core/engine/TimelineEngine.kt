package com.newcut.editor.core.engine

import com.newcut.editor.core.model.AudioClip
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.SubtitleItem
import com.newcut.editor.core.model.TimelineClipLocation
import com.newcut.editor.core.model.VideoClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Thread-safe timeline state engine with undo/redo history.
 * Both the human editor UI and external MCP tool calls mutate projects through this class.
 */
class TimelineEngine(initialProject: NewcutProject = NewcutProject()) {

    private val lock = Any()
    private val undoStack = ArrayDeque<NewcutProject>()
    private val redoStack = ArrayDeque<NewcutProject>()

    private val _project = MutableStateFlow(initialProject)
    val project: StateFlow<NewcutProject> = _project.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    companion object {
        private const val MAX_HISTORY = 50
        private const val MIN_CLIP_DURATION_MS = 100L
    }

    fun currentProject(): NewcutProject = _project.value

    fun newProject(
        name: String = "Untitled Project",
        width: Int = 1920,
        height: Int = 1080,
        fps: Int = 30
    ): NewcutProject = synchronized(lock) {
        undoStack.clear()
        redoStack.clear()
        val created = NewcutProject(
            name = name.ifBlank { "Untitled Project" },
            width = width.coerceIn(360, 3840),
            height = height.coerceIn(360, 3840),
            fps = fps.coerceIn(15, 60)
        )
        _project.value = created
        syncHistoryFlags()
        created
    }

    fun loadProject(project: NewcutProject): NewcutProject = synchronized(lock) {
        undoStack.clear()
        redoStack.clear()
        _project.value = project
        syncHistoryFlags()
        project
    }

    fun renameProject(newName: String): NewcutProject {
        val trimmed = newName.trim()
        require(trimmed.isNotEmpty()) { "Project name cannot be blank" }
        return mutate { it.copy(name = trimmed) }
    }

    fun setProjectSettings(
        name: String? = null,
        width: Int? = null,
        height: Int? = null,
        fps: Int? = null
    ): NewcutProject = mutate { current ->
        val nextName = name?.trim()?.takeIf { it.isNotEmpty() } ?: current.name
        current.copy(
            name = nextName,
            width = (width ?: current.width).coerceIn(360, 3840),
            height = (height ?: current.height).coerceIn(360, 3840),
            fps = (fps ?: current.fps).coerceIn(15, 60)
        )
    }

    fun addVideoClip(
        uriString: String,
        displayName: String,
        sourceDurationMs: Long,
        insertIndex: Int? = null,
        isImage: Boolean = false
    ): VideoClip {
        val safeDuration = sourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
        val clip = VideoClip(
            id = UUID.randomUUID().toString(),
            uriString = uriString,
            displayName = displayName.ifBlank { if (isImage) "Photo" else "Video Clip" },
            sourceDurationMs = safeDuration,
            isImage = isImage,
            trimStartMs = 0L,
            trimEndMs = safeDuration
        )
        mutate { current ->
            val list = current.videoClips.toMutableList()
            val idx = insertIndex?.coerceIn(0, list.size) ?: list.size
            list.add(idx, clip)
            current.copy(videoClips = list)
        }
        return clip
    }

    fun duplicateVideoClip(clipId: String): VideoClip {
        var copy: VideoClip? = null
        mutate { current ->
            val idx = current.videoClips.indexOfFirst { it.id == clipId }
            require(idx >= 0) { "Video clip not found: $clipId" }
            val original = current.videoClips[idx]
            val cloned = original.copy(
                id = UUID.randomUUID().toString(),
                displayName = "${original.displayName} (Copy)"
            )
            copy = cloned
            val list = current.videoClips.toMutableList()
            list.add(idx + 1, cloned)
            current.copy(videoClips = list)
        }
        return requireNotNull(copy)
    }

    fun trimVideoClip(clipId: String, trimStartMs: Long, trimEndMs: Long): VideoClip {
        return updateVideoClip(clipId) { clip ->
            if (clip.isImage) {
                val dur = (trimEndMs - trimStartMs).coerceIn(MIN_CLIP_DURATION_MS, 60_000L)
                clip.copy(sourceDurationMs = dur, trimStartMs = 0L, trimEndMs = dur)
            } else {
                val safeStart = trimStartMs.coerceIn(
                    0L,
                    (clip.sourceDurationMs - MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
                )
                val safeEnd = trimEndMs.coerceIn(
                    safeStart + MIN_CLIP_DURATION_MS,
                    clip.sourceDurationMs.coerceAtLeast(safeStart + MIN_CLIP_DURATION_MS)
                )
                clip.copy(trimStartMs = safeStart, trimEndMs = safeEnd)
            }
        }
    }

    fun setImageClipDuration(clipId: String, durationMs: Long): VideoClip {
        val clamped = durationMs.coerceIn(500L, 60_000L)
        return updateVideoClip(clipId) { clip ->
            require(clip.isImage) { "Clip $clipId is not an image clip" }
            clip.copy(
                sourceDurationMs = clamped,
                trimStartMs = 0L,
                trimEndMs = clamped
            )
        }
    }

    /**
     * Splits a video or image clip at [timelineMs] (global timeline position).
     * Returns the pair of resulting clips (left, right), or null if the split point is too close to an edge.
     */
    fun splitVideoClipAtTimeline(timelineMs: Long): Pair<VideoClip, VideoClip>? {
        val loc = locateClipAtTimelineMs(_project.value, timelineMs) ?: return null
        val clip = loc.clip

        val (left, right) = if (clip.isImage) {
            val leftDur = loc.localOffsetMs
            val rightDur = clip.effectiveDurationMs - leftDur
            if (leftDur < MIN_CLIP_DURATION_MS || rightDur < MIN_CLIP_DURATION_MS) return null
            clip.copy(sourceDurationMs = leftDur, trimStartMs = 0L, trimEndMs = leftDur) to
                clip.copy(
                    id = UUID.randomUUID().toString(),
                    sourceDurationMs = rightDur,
                    trimStartMs = 0L,
                    trimEndMs = rightDur
                )
        } else {
            val splitSourceOffset = (loc.localOffsetMs * clip.speed).toLong()
            val splitSourceMs = clip.trimStartMs + splitSourceOffset
            if (splitSourceMs - clip.trimStartMs < MIN_CLIP_DURATION_MS ||
                clip.trimEndMs - splitSourceMs < MIN_CLIP_DURATION_MS
            ) {
                return null
            }
            clip.copy(trimEndMs = splitSourceMs) to
                clip.copy(
                    id = UUID.randomUUID().toString(),
                    trimStartMs = splitSourceMs
                )
        }

        mutate { current ->
            val list = current.videoClips.toMutableList()
            val index = list.indexOfFirst { it.id == clip.id }
            require(index >= 0) { "Clip vanished during split: ${clip.id}" }
            list[index] = left
            list.add(index + 1, right)
            current.copy(videoClips = list)
        }
        return left to right
    }

    fun splitVideoClipById(clipId: String, offsetWithinClipMs: Long): Pair<VideoClip, VideoClip>? {
        val current = _project.value
        val clipStart = clipTimelineStartMs(current, clipId) ?: return null
        return splitVideoClipAtTimeline(clipStart + offsetWithinClipMs)
    }

    fun moveVideoClip(clipId: String, toIndex: Int): NewcutProject = mutate { current ->
        val list = current.videoClips.toMutableList()
        val fromIndex = list.indexOfFirst { it.id == clipId }
        require(fromIndex >= 0) { "Video clip not found: $clipId" }
        val targetIndex = toIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        if (fromIndex != targetIndex) {
            val item = list.removeAt(fromIndex)
            list.add(targetIndex, item)
        }
        current.copy(videoClips = list)
    }

    fun removeVideoClip(clipId: String): NewcutProject = mutate { current ->
        val next = current.videoClips.filterNot { it.id == clipId }
        require(next.size != current.videoClips.size) { "Video clip not found: $clipId" }
        current.copy(videoClips = next)
    }

    fun setVideoClipAudio(clipId: String, volume: Float, isMuted: Boolean): VideoClip {
        return updateVideoClip(clipId) { clip ->
            clip.copy(volume = volume.coerceIn(0f, 2f), isMuted = isMuted)
        }
    }

    fun setVideoClipSpeed(clipId: String, speed: Float): VideoClip {
        return updateVideoClip(clipId) { clip ->
            if (clip.isImage) clip else clip.copy(speed = speed.coerceIn(0.25f, 4.0f))
        }
    }

    fun setVideoClipAdjustments(
        clipId: String,
        rotationDegrees: Int? = null,
        brightness: Float? = null,
        contrast: Float? = null,
        saturation: Float? = null
    ): VideoClip {
        return updateVideoClip(clipId) { clip ->
            val nextRot = rotationDegrees?.let { (((it % 360) + 360) % 360) } ?: clip.rotationDegrees
            clip.copy(
                rotationDegrees = nextRot,
                brightness = (brightness ?: clip.brightness).coerceIn(-0.8f, 0.8f),
                contrast = (contrast ?: clip.contrast).coerceIn(-0.8f, 0.8f),
                saturation = (saturation ?: clip.saturation).coerceIn(-100f, 100f)
            )
        }
    }

    fun addAudioClip(
        uriString: String,
        displayName: String,
        startAtMs: Long,
        sourceDurationMs: Long
    ): AudioClip {
        val safeDuration = sourceDurationMs.coerceAtLeast(MIN_CLIP_DURATION_MS)
        val audio = AudioClip(
            id = UUID.randomUUID().toString(),
            uriString = uriString,
            displayName = displayName.ifBlank { "Audio Track" },
            startAtMs = startAtMs.coerceAtLeast(0L),
            sourceDurationMs = safeDuration,
            trimStartMs = 0L,
            trimEndMs = safeDuration
        )
        mutate { current ->
            current.copy(audioClips = current.audioClips + audio)
        }
        return audio
    }

    fun updateAudioClip(
        clipId: String,
        startAtMs: Long? = null,
        trimStartMs: Long? = null,
        trimEndMs: Long? = null,
        volume: Float? = null,
        isMuted: Boolean? = null
    ): AudioClip {
        var updated: AudioClip? = null
        mutate { current ->
            val list = current.audioClips.map { clip ->
                if (clip.id == clipId) {
                    val safeTrimStart = (trimStartMs ?: clip.trimStartMs).coerceIn(
                        0L,
                        (clip.sourceDurationMs - MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
                    )
                    val safeTrimEnd = (trimEndMs ?: clip.trimEndMs).coerceIn(
                        safeTrimStart + MIN_CLIP_DURATION_MS,
                        clip.sourceDurationMs.coerceAtLeast(safeTrimStart + MIN_CLIP_DURATION_MS)
                    )
                    val next = clip.copy(
                        startAtMs = (startAtMs ?: clip.startAtMs).coerceAtLeast(0L),
                        trimStartMs = safeTrimStart,
                        trimEndMs = safeTrimEnd,
                        volume = (volume ?: clip.volume).coerceIn(0f, 2f),
                        isMuted = isMuted ?: clip.isMuted
                    )
                    updated = next
                    next
                } else {
                    clip
                }
            }
            requireNotNull(updated) { "Audio clip not found: $clipId" }
            current.copy(audioClips = list)
        }
        return requireNotNull(updated)
    }

    fun removeAudioClip(clipId: String): NewcutProject = mutate { current ->
        val next = current.audioClips.filterNot { it.id == clipId }
        require(next.size != current.audioClips.size) { "Audio clip not found: $clipId" }
        current.copy(audioClips = next)
    }

    fun addSubtitle(
        text: String,
        startMs: Long,
        endMs: Long,
        positionYPercent: Float = 0.84f,
        fontSizeSp: Float = 20f,
        colorHex: String = "#FFFFFF",
        hasBackground: Boolean = true
    ): SubtitleItem {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Subtitle text cannot be empty" }
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart + MIN_CLIP_DURATION_MS)
        val item = SubtitleItem(
            id = UUID.randomUUID().toString(),
            text = trimmed,
            startMs = safeStart,
            endMs = safeEnd,
            positionYPercent = positionYPercent.coerceIn(0.05f, 0.95f),
            fontSizeSp = fontSizeSp.coerceIn(10f, 64f),
            colorHex = normalizeHexColor(colorHex),
            hasBackground = hasBackground
        )
        mutate { current ->
            val sorted = (current.subtitles + item).sortedBy { it.startMs }
            current.copy(subtitles = sorted)
        }
        return item
    }

    fun updateSubtitle(item: SubtitleItem): SubtitleItem {
        val trimmed = item.text.trim()
        require(trimmed.isNotEmpty()) { "Subtitle text cannot be empty" }
        val safeStart = item.startMs.coerceAtLeast(0L)
        val normalized = item.copy(
            text = trimmed,
            startMs = safeStart,
            endMs = item.endMs.coerceAtLeast(safeStart + MIN_CLIP_DURATION_MS),
            positionYPercent = item.positionYPercent.coerceIn(0.05f, 0.95f),
            fontSizeSp = item.fontSizeSp.coerceIn(10f, 64f),
            colorHex = normalizeHexColor(item.colorHex)
        )
        mutate { current ->
            val found = current.subtitles.any { it.id == normalized.id }
            require(found) { "Subtitle not found: ${normalized.id}" }
            val next = current.subtitles.map { if (it.id == normalized.id) normalized else it }
                .sortedBy { it.startMs }
            current.copy(subtitles = next)
        }
        return normalized
    }

    fun removeSubtitle(subtitleId: String): NewcutProject = mutate { current ->
        val next = current.subtitles.filterNot { it.id == subtitleId }
        require(next.size != current.subtitles.size) { "Subtitle not found: $subtitleId" }
        current.copy(subtitles = next)
    }

    /**
     * Parses SubRip (.srt) text and appends (or replaces) valid cue entries on the subtitle track.
     */
    fun importSrt(srtContent: String, replaceExisting: Boolean = false): List<SubtitleItem> {
        val parsed = parseSrt(srtContent)
        require(parsed.isNotEmpty()) { "No valid SRT subtitle entries found" }
        mutate { current ->
            val merged = if (replaceExisting) parsed else (current.subtitles + parsed).sortedBy { it.startMs }
            current.copy(subtitles = merged)
        }
        return parsed
    }

    /**
     * Formats all subtitles in the active project as standard SubRip (.srt) text.
     */
    fun exportSrt(): String {
        val subs = _project.value.subtitles.sortedBy { it.startMs }
        if (subs.isEmpty()) return ""
        return subs.mapIndexed { index, sub ->
            "${index + 1}\n${formatSrtTimestamp(sub.startMs)} --> ${formatSrtTimestamp(sub.endMs)}\n${sub.text}"
        }.joinToString("\n\n")
    }

    fun undo(): Boolean = synchronized(lock) {
        val prev = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(_project.value)
        _project.value = prev
        syncHistoryFlags()
        true
    }

    fun redo(): Boolean = synchronized(lock) {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(_project.value)
        _project.value = next
        syncHistoryFlags()
        true
    }

    fun clipTimelineStartMs(project: NewcutProject, clipId: String): Long? {
        var cursor = 0L
        for (clip in project.videoClips) {
            if (clip.id == clipId) return cursor
            cursor += clip.effectiveDurationMs
        }
        return null
    }

    fun locateClipAtTimelineMs(project: NewcutProject, timelineMs: Long): TimelineClipLocation? {
        if (project.videoClips.isEmpty()) return null
        val targetMs = timelineMs.coerceAtLeast(0L)
        var cursor = 0L
        project.videoClips.forEachIndexed { index, clip ->
            val end = cursor + clip.effectiveDurationMs
            if (targetMs < end || index == project.videoClips.lastIndex) {
                val offset = (targetMs - cursor).coerceIn(0L, clip.effectiveDurationMs)
                return TimelineClipLocation(
                    clipIndex = index,
                    clip = clip,
                    clipTimelineStartMs = cursor,
                    localOffsetMs = offset
                )
            }
            cursor = end
        }
        return null
    }

    fun activeSubtitlesAt(project: NewcutProject, timelineMs: Long): List<SubtitleItem> =
        project.subtitles.filter { timelineMs in it.startMs until it.endMs }

    private fun updateVideoClip(clipId: String, transform: (VideoClip) -> VideoClip): VideoClip {
        var updated: VideoClip? = null
        mutate { current ->
            val list = current.videoClips.map { clip ->
                if (clip.id == clipId) {
                    val next = transform(clip)
                    updated = next
                    next
                } else {
                    clip
                }
            }
            requireNotNull(updated) { "Video clip not found: $clipId" }
            current.copy(videoClips = list)
        }
        return requireNotNull(updated)
    }

    private fun mutate(transform: (NewcutProject) -> NewcutProject): NewcutProject = synchronized(lock) {
        val before = _project.value
        val after = transform(before).copy(updatedAtMs = System.currentTimeMillis())
        if (after != before) {
            undoStack.addLast(before)
            if (undoStack.size > MAX_HISTORY) {
                undoStack.removeFirst()
            }
            redoStack.clear()
            _project.value = after
            syncHistoryFlags()
        }
        after
    }

    private fun syncHistoryFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun normalizeHexColor(hex: String): String {
        val cleaned = hex.trim()
        return if (Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$").matches(cleaned)) {
            cleaned.uppercase(Locale.US)
        } else {
            "#FFFFFF"
        }
    }

    private fun formatSrtTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    private fun parseSrt(srt: String): List<SubtitleItem> {
        val blocks = srt.replace("\r\n", "\n").trim().split(Regex("\n{2,}"))
        val timeRegex = Regex("""(\d{2}):(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{2}):(\d{2}):(\d{2})[,.](\d{3})""")
        val results = mutableListOf<SubtitleItem>()

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size < 2) continue
            val timeLineIndex = lines.indexOfFirst { timeRegex.containsMatchIn(it) }
            if (timeLineIndex < 0 || timeLineIndex >= lines.lastIndex) continue
            val match = timeRegex.find(lines[timeLineIndex]) ?: continue
            val startMs = toMillis(
                match.groupValues[1].toLong(),
                match.groupValues[2].toLong(),
                match.groupValues[3].toLong(),
                match.groupValues[4].toLong()
            )
            val endMs = toMillis(
                match.groupValues[5].toLong(),
                match.groupValues[6].toLong(),
                match.groupValues[7].toLong(),
                match.groupValues[8].toLong()
            )
            val text = lines.drop(timeLineIndex + 1).joinToString("\n").trim()
            if (text.isNotEmpty() && endMs > startMs) {
                results += SubtitleItem(
                    text = text,
                    startMs = startMs,
                    endMs = endMs.coerceAtLeast(startMs + MIN_CLIP_DURATION_MS)
                )
            }
        }
        return results
    }

    private fun toMillis(h: Long, m: Long, s: Long, ms: Long): Long =
        ((h * 3600L) + (m * 60L) + s) * 1000L + ms
}
