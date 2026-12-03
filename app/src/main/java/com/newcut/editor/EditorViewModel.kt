package com.newcut.editor

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import com.newcut.editor.core.model.CanvasAspectRatio
import com.newcut.editor.core.model.ExportState
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.ProjectSummary
import com.newcut.editor.core.model.SubtitleItem
import com.newcut.editor.core.storage.ExportedVideoFile
import com.newcut.editor.mcp.McpServerUiState
import com.newcut.editor.media.MediaMetadataHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EditorSelection(
    val videoClipId: String? = null,
    val audioClipId: String? = null,
    val subtitleId: String? = null
)

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as NewcutApplication).container
    private val engine = container.engine
    private val repository = container.repository
    val playerController = container.playerController
    private val exporter = container.exporter

    val project: StateFlow<NewcutProject> = engine.project
    val canUndo: StateFlow<Boolean> = engine.canUndo
    val canRedo: StateFlow<Boolean> = engine.canRedo
    val isPlaying: StateFlow<Boolean> = playerController.isPlaying
    val playheadMs: StateFlow<Long> = playerController.playheadMs
    val exportState: StateFlow<ExportState> = exporter.exportState
    val mcpState: StateFlow<McpServerUiState> = container.mcpState
    val mcpLogs: StateFlow<List<String>> = container.mcpLogs

    private val _selection = MutableStateFlow(EditorSelection())
    val selection: StateFlow<EditorSelection> = _selection.asStateFlow()

    private val _projects = MutableStateFlow(repository.listProjects())
    val projects: StateFlow<List<ProjectSummary>> = _projects.asStateFlow()

    private val _recentExports = MutableStateFlow(repository.listExportedVideos())
    val recentExports: StateFlow<List<ExportedVideoFile>> = _recentExports.asStateFlow()

    fun refreshProjects() {
        _projects.value = repository.listProjects()
    }

    fun refreshRecentExports() {
        _recentExports.value = repository.listExportedVideos()
    }

    fun deleteExportedVideo(path: String) {
        repository.deleteExportedVideo(path)
        refreshRecentExports()
    }

    fun createProject(name: String, ratio: CanvasAspectRatio) {
        val created = engine.newProject(name = name, width = ratio.width, height = ratio.height)
        repository.saveProject(created)
        _selection.value = EditorSelection()
        refreshProjects()
    }

    fun updateProjectSettings(name: String, width: Int, height: Int, fps: Int) {
        engine.setProjectSettings(name = name, width = width, height = height, fps = fps)
        refreshProjects()
    }

    fun openProject(projectId: String) {
        repository.loadProject(projectId)?.let { loaded ->
            engine.loadProject(loaded)
            _selection.value = EditorSelection()
        }
    }

    fun deleteProject(projectId: String) {
        val currentId = engine.currentProject().id
        repository.deleteProject(projectId)
        val remaining = repository.listProjects()
        if (projectId == currentId) {
            val fallback = remaining.firstOrNull()?.let { repository.loadProject(it.id) }
                ?: NewcutProject(name = "My First Cut").also { repository.saveProject(it) }
            engine.loadProject(fallback)
            _selection.value = EditorSelection()
        }
        refreshProjects()
    }

    fun exportProjectJson(): String = repository.exportProjectJson(project.value)

    fun importProjectJson(rawJson: String): NewcutProject {
        val imported = repository.importProjectJson(rawJson)
        engine.loadProject(imported)
        _selection.value = EditorSelection()
        refreshProjects()
        return imported
    }

    fun addVideoFromUri(uri: Uri) {
        val probe = MediaMetadataHelper.probe(getApplication(), uri, "Video Clip", forceImage = false)
        val added = engine.addVideoClip(
            uriString = uri.toString(),
            displayName = probe.displayName,
            sourceDurationMs = probe.durationMs,
            isImage = probe.isImage
        )
        _selection.value = EditorSelection(videoClipId = added.id)
    }

    fun addPhotoFromUri(uri: Uri) {
        val probe = MediaMetadataHelper.probe(getApplication(), uri, "Photo", forceImage = true)
        val added = engine.addVideoClip(
            uriString = uri.toString(),
            displayName = probe.displayName,
            sourceDurationMs = probe.durationMs,
            isImage = true
        )
        _selection.value = EditorSelection(videoClipId = added.id)
    }

    fun addAudioFromUri(uri: Uri) {
        val probe = MediaMetadataHelper.probe(getApplication(), uri, "Audio Track")
        val added = engine.addAudioClip(
            uriString = uri.toString(),
            displayName = probe.displayName,
            startAtMs = playheadMs.value,
            sourceDurationMs = probe.durationMs
        )
        _selection.value = EditorSelection(audioClipId = added.id)
    }

    fun selectVideoClip(id: String) {
        _selection.value = EditorSelection(videoClipId = id)
    }

    fun selectAudioClip(id: String) {
        _selection.value = EditorSelection(audioClipId = id)
    }

    fun selectSubtitle(id: String) {
        _selection.value = EditorSelection(subtitleId = id)
    }

    fun trimVideoClip(clipId: String, startMs: Long, endMs: Long) {
        engine.trimVideoClip(clipId, startMs, endMs)
    }

    fun setImageDuration(clipId: String, durationMs: Long) {
        engine.setImageClipDuration(clipId, durationMs)
    }

    fun setVideoSpeed(clipId: String, speed: Float) {
        engine.setVideoClipSpeed(clipId, speed)
    }

    fun setVideoVolume(clipId: String, volume: Float, isMuted: Boolean) {
        engine.setVideoClipAudio(clipId, volume, isMuted)
    }

    fun setVideoAdjustments(
        clipId: String,
        rotationDegrees: Int?,
        brightness: Float?,
        contrast: Float?,
        saturation: Float?
    ) {
        engine.setVideoClipAdjustments(clipId, rotationDegrees, brightness, contrast, saturation)
    }

    fun duplicateVideoClip(clipId: String) {
        val copy = engine.duplicateVideoClip(clipId)
        _selection.value = EditorSelection(videoClipId = copy.id)
    }

    fun splitAtPlayhead(): Boolean {
        val pair = engine.splitVideoClipAtTimeline(playheadMs.value) ?: return false
        _selection.value = EditorSelection(videoClipId = pair.second.id)
        return true
    }

    fun moveVideoClip(clipId: String, delta: Int) {
        val list = project.value.videoClips
        val idx = list.indexOfFirst { it.id == clipId }
        if (idx < 0) return
        engine.moveVideoClip(clipId, (idx + delta).coerceIn(0, list.lastIndex))
    }

    fun deleteVideoClip(clipId: String) {
        engine.removeVideoClip(clipId)
        _selection.value = EditorSelection()
    }

    fun updateAudioClip(
        clipId: String,
        startAtMs: Long?,
        trimStartMs: Long?,
        trimEndMs: Long?,
        volume: Float?,
        isMuted: Boolean?
    ) {
        engine.updateAudioClip(clipId, startAtMs, trimStartMs, trimEndMs, volume, isMuted)
    }

    fun deleteAudioClip(clipId: String) {
        engine.removeAudioClip(clipId)
        _selection.value = EditorSelection()
    }

    fun addOrUpdateSubtitle(
        editingId: String?,
        text: String,
        startMs: Long,
        endMs: Long,
        yPercent: Float,
        fontSizeSp: Float,
        colorHex: String,
        hasBackground: Boolean
    ) {
        if (editingId == null) {
            val added = engine.addSubtitle(
                text = text,
                startMs = startMs,
                endMs = endMs,
                positionYPercent = yPercent,
                fontSizeSp = fontSizeSp,
                colorHex = colorHex,
                hasBackground = hasBackground
            )
            _selection.value = EditorSelection(subtitleId = added.id)
        } else {
            val existing = project.value.subtitles.firstOrNull { it.id == editingId } ?: return
            engine.updateSubtitle(
                existing.copy(
                    text = text,
                    startMs = startMs,
                    endMs = endMs,
                    positionYPercent = yPercent,
                    fontSizeSp = fontSizeSp,
                    colorHex = colorHex,
                    hasBackground = hasBackground
                )
            )
        }
    }

    fun importSrt(srtText: String, replaceExisting: Boolean): Int =
        engine.importSrt(srtText, replaceExisting).size

    fun exportSrt(): String = engine.exportSrt()

    fun deleteSubtitle(id: String) {
        engine.removeSubtitle(id)
        _selection.value = EditorSelection()
    }

    fun activeSubtitlesAt(ms: Long): List<SubtitleItem> =
        engine.activeSubtitlesAt(project.value, ms)

    fun undo() {
        engine.undo()
    }

    fun redo() {
        engine.redo()
    }

    fun startExport(targetShortSide: Int) {
        playerController.pause()
        exporter.startExport(project.value, targetShortSide)
    }

    fun cancelExport() {
        exporter.cancelExport()
    }

    fun resetExportState() {
        exporter.resetState()
    }

    fun toggleMcpServer(enable: Boolean) {
        if (enable) container.startMcpService() else container.stopMcpService()
    }

    fun setMcpAllowLan(allowLan: Boolean) {
        container.setAllowLan(allowLan)
    }

    fun regenerateMcpToken() {
        container.regenerateToken()
    }
}
