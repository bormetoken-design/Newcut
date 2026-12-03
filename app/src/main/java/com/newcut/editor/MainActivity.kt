package com.newcut.editor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.newcut.editor.core.model.ExportState
import com.newcut.editor.core.model.SubtitleItem
import com.newcut.editor.ui.EditorScreen
import com.newcut.editor.ui.components.ExportDialog
import com.newcut.editor.ui.components.McpServerDialog
import com.newcut.editor.ui.components.ProjectsDialog
import com.newcut.editor.ui.components.SubtitleEditorDialog
import com.newcut.editor.ui.theme.NewcutTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            NewcutTheme {
                val project by viewModel.project.collectAsState()
                val canUndo by viewModel.canUndo.collectAsState()
                val canRedo by viewModel.canRedo.collectAsState()
                val isPlaying by viewModel.isPlaying.collectAsState()
                val playheadMs by viewModel.playheadMs.collectAsState()
                val selection by viewModel.selection.collectAsState()
                val exportState by viewModel.exportState.collectAsState()
                val mcpState by viewModel.mcpState.collectAsState()
                val mcpLogs by viewModel.mcpLogs.collectAsState()
                val projects by viewModel.projects.collectAsState()
                val recentExports by viewModel.recentExports.collectAsState()

                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()

                var showProjectsDialog by remember { mutableStateOf(false) }
                var showExportDialog by remember { mutableStateOf(false) }
                var showMcpDialog by remember { mutableStateOf(false) }
                var showSubtitleDialog by remember { mutableStateOf(false) }
                var editingSubtitle by remember { mutableStateOf<SubtitleItem?>(null) }

                LaunchedEffect(exportState) {
                    if (exportState is ExportState.Completed) {
                        viewModel.refreshRecentExports()
                    }
                }

                val videoPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        viewModel.addVideoFromUri(uri)
                    }
                }

                val photoPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        viewModel.addPhotoFromUri(uri)
                    }
                }

                val audioPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        viewModel.addAudioFromUri(uri)
                    }
                }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.toggleMcpServer(true)
                }

                EditorScreen(
                    project = project,
                    exoPlayer = viewModel.playerController.player,
                    isPlaying = isPlaying,
                    playheadMs = playheadMs,
                    activeSubtitles = viewModel.activeSubtitlesAt(playheadMs),
                    canUndo = canUndo,
                    canRedo = canRedo,
                    selectedVideoClipId = selection.videoClipId,
                    selectedAudioClipId = selection.audioClipId,
                    selectedSubtitleId = selection.subtitleId,
                    mcpState = mcpState,
                    snackbarHostState = snackbarHostState,
                    onOpenProjects = {
                        viewModel.refreshProjects()
                        showProjectsDialog = true
                    },
                    onOpenMcpSettings = { showMcpDialog = true },
                    onOpenExport = {
                        viewModel.resetExportState()
                        viewModel.refreshRecentExports()
                        showExportDialog = true
                    },
                    onUndo = { viewModel.undo() },
                    onRedo = { viewModel.redo() },
                    onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                    onSeekMs = { viewModel.playerController.seekToTimelineMs(it) },
                    onSeekBy = { viewModel.playerController.seekBy(it) },
                    onPickVideo = { videoPicker.launch(arrayOf("video/*")) },
                    onPickPhoto = { photoPicker.launch(arrayOf("image/*")) },
                    onPickAudio = { audioPicker.launch(arrayOf("audio/*")) },
                    onAddSubtitleClick = {
                        editingSubtitle = null
                        showSubtitleDialog = true
                    },
                    onSplitAtPlayhead = {
                        if (!viewModel.splitAtPlayhead()) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Move playhead inside a clip to split")
                            }
                        }
                    },
                    onSelectVideoClip = { viewModel.selectVideoClip(it) },
                    onSelectAudioClip = { viewModel.selectAudioClip(it) },
                    onSelectSubtitle = { viewModel.selectSubtitle(it) },
                    onTrimVideoClip = { id, s, e -> viewModel.trimVideoClip(id, s, e) },
                    onSetImageDuration = { id, dur -> viewModel.setImageDuration(id, dur) },
                    onSetVideoSpeed = { id, spd -> viewModel.setVideoSpeed(id, spd) },
                    onSetVideoVolume = { id, vol, muted -> viewModel.setVideoVolume(id, vol, muted) },
                    onSetVideoAdjustments = { id, rot, b, c, s ->
                        viewModel.setVideoAdjustments(id, rot, b, c, s)
                    },
                    onDuplicateVideoClip = { viewModel.duplicateVideoClip(it) },
                    onMoveVideoClip = { id, delta -> viewModel.moveVideoClip(id, delta) },
                    onDeleteVideoClip = { viewModel.deleteVideoClip(it) },
                    onUpdateAudioClip = { id, startAt, trimS, trimE, vol, muted ->
                        viewModel.updateAudioClip(id, startAt, trimS, trimE, vol, muted)
                    },
                    onDeleteAudioClip = { viewModel.deleteAudioClip(it) },
                    onEditSubtitle = { sub ->
                        editingSubtitle = sub
                        showSubtitleDialog = true
                    },
                    onDeleteSubtitle = { viewModel.deleteSubtitle(it) }
                )

                if (showSubtitleDialog) {
                    SubtitleEditorDialog(
                        initialPlayheadMs = playheadMs,
                        editingSubtitle = editingSubtitle,
                        exportedSrtPreview = viewModel.exportSrt(),
                        onDismiss = { showSubtitleDialog = false },
                        onSaveSubtitle = { text, start, end, yPct, fontSize, colorHex, hasBg ->
                            viewModel.addOrUpdateSubtitle(
                                editingSubtitle?.id,
                                text,
                                start,
                                end,
                                yPct,
                                fontSize,
                                colorHex,
                                hasBg
                            )
                            showSubtitleDialog = false
                        },
                        onImportSrt = { srt, replace ->
                            runCatching { viewModel.importSrt(srt, replace) }
                                .onSuccess { count ->
                                    showSubtitleDialog = false
                                    scope.launch { snackbarHostState.showSnackbar("Imported $count subtitles") }
                                }
                                .onFailure { err ->
                                    scope.launch { snackbarHostState.showSnackbar(err.message ?: "Invalid SRT") }
                                }
                        }
                    )
                }

                if (showExportDialog) {
                    ExportDialog(
                        project = project,
                        exportState = exportState,
                        recentExports = recentExports,
                        onStartExport = { shortSide -> viewModel.startExport(shortSide) },
                        onCancelExport = { viewModel.cancelExport() },
                        onShareFile = { path -> shareExportedVideo(path) },
                        onDeleteExport = { path -> viewModel.deleteExportedVideo(path) },
                        onDismiss = { showExportDialog = false }
                    )
                }

                if (showProjectsDialog) {
                    ProjectsDialog(
                        activeProject = project,
                        projects = projects,
                        exportedProjectJson = viewModel.exportProjectJson(),
                        onUpdateSettings = { name, w, h, fps ->
                            viewModel.updateProjectSettings(name, w, h, fps)
                            scope.launch { snackbarHostState.showSnackbar("Project settings updated") }
                        },
                        onCreateNew = { name, ratio ->
                            viewModel.createProject(name, ratio)
                            showProjectsDialog = false
                        },
                        onSelectProject = { id ->
                            viewModel.openProject(id)
                            showProjectsDialog = false
                        },
                        onDeleteProject = { id -> viewModel.deleteProject(id) },
                        onImportJson = { raw ->
                            runCatching { viewModel.importProjectJson(raw) }
                                .onSuccess {
                                    showProjectsDialog = false
                                    scope.launch { snackbarHostState.showSnackbar("Imported project: ${it.name}") }
                                }
                                .onFailure { err ->
                                    scope.launch { snackbarHostState.showSnackbar("Import failed: ${err.message}") }
                                }
                        },
                        onDismiss = { showProjectsDialog = false }
                    )
                }

                if (showMcpDialog) {
                    McpServerDialog(
                        mcpState = mcpState,
                        mcpLogs = mcpLogs,
                        onToggleServer = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val granted = ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.toggleMcpServer(true)
                                } else {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                viewModel.toggleMcpServer(enable)
                            }
                        },
                        onToggleLan = { viewModel.setMcpAllowLan(it) },
                        onRegenerateToken = { viewModel.regenerateMcpToken() },
                        onDismiss = { showMcpDialog = false }
                    )
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.playerController.pause()
    }

    private fun shareExportedVideo(path: String) {
        val file = File(path)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Share Exported Video"))
    }
}
