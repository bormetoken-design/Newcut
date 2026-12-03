package com.newcut.editor

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.newcut.editor.core.engine.TimelineEngine
import com.newcut.editor.core.model.ExportState
import com.newcut.editor.core.storage.ProjectRepository
import com.newcut.editor.mcp.McpForegroundService
import com.newcut.editor.mcp.McpHttpServer
import com.newcut.editor.mcp.McpPlaybackExportBridge
import com.newcut.editor.mcp.McpServerUiState
import com.newcut.editor.mcp.NewcutMcpTools
import com.newcut.editor.media.TimelinePlayerController
import com.newcut.editor.media.VideoExporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Application-scoped dependency container shared across the Activity/ViewModel and MCP Service.
 */
class NewcutAppContainer(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = appContext.getSharedPreferences("newcut_mcp_prefs", Context.MODE_PRIVATE)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    val repository = ProjectRepository(appContext)
    val engine = TimelineEngine(repository.loadLastOrCreateDefault())
    val playerController = TimelinePlayerController(appContext)
    val exporter = VideoExporter(appContext)

    private val _mcpState = MutableStateFlow(
        McpServerUiState(
            isRunning = false,
            port = prefs.getInt(KEY_MCP_PORT, McpServerUiState.DEFAULT_PORT),
            allowLan = prefs.getBoolean(KEY_MCP_ALLOW_LAN, false),
            authToken = getOrCreateToken()
        )
    )
    val mcpState: StateFlow<McpServerUiState> = _mcpState.asStateFlow()

    private val _mcpLogs = MutableStateFlow<List<String>>(emptyList())
    val mcpLogs: StateFlow<List<String>> = _mcpLogs.asStateFlow()

    private val mcpBridge = object : McpPlaybackExportBridge {
        override fun seekPreview(timelineMs: Long) {
            mainHandler.post { playerController.seekToTimelineMs(timelineMs) }
        }

        override fun setPlaying(play: Boolean) {
            mainHandler.post {
                if (play) {
                    if (!playerController.isPlaying.value) playerController.togglePlayPause()
                } else {
                    playerController.pause()
                }
            }
        }

        override fun startExport(targetShortSide: Int) {
            mainHandler.post { playerController.pause() }
            exporter.startExport(engine.currentProject(), targetShortSide)
        }

        override fun getExportState(): ExportState = exporter.exportState.value
    }

    val mcpTools = NewcutMcpTools(
        engine = engine,
        repository = repository,
        bridge = mcpBridge,
        onClientActivity = { activity ->
            val stamp = timeFormat.format(Date())
            _mcpState.update { it.copy(lastClientAction = activity) }
            _mcpLogs.update { (it + "[$stamp] $activity").takeLast(30) }
        }
    )

    private val mcpHttpServer = McpHttpServer(mcpTools)

    init {
        scope.launch {
            engine.project.collectLatest { project ->
                repository.saveProject(project)
                mainHandler.post {
                    playerController.syncProject(project)
                }
            }
        }
    }

    fun startMcpService() {
        McpForegroundService.start(appContext)
    }

    fun stopMcpService() {
        McpForegroundService.stop(appContext)
        stopMcpServerInternal()
    }

    fun ensureMcpServerStarted() {
        val current = _mcpState.value
        if (current.isRunning) return
        scope.launch {
            runCatching {
                mcpHttpServer.start(current.port, current.allowLan, current.authToken)
                _mcpState.update {
                    it.copy(
                        isRunning = true,
                        lastClientAction = "Listening on ${current.endpointUrl}"
                    )
                }
            }.onFailure { err ->
                _mcpState.update {
                    it.copy(
                        isRunning = false,
                        lastClientAction = "Failed to start: ${err.message}"
                    )
                }
            }
        }
    }

    fun stopMcpServerInternal() {
        mcpHttpServer.stop()
        _mcpState.update {
            it.copy(isRunning = false, lastClientAction = "Server stopped")
        }
    }

    fun setAllowLan(allowLan: Boolean) {
        prefs.edit().putBoolean(KEY_MCP_ALLOW_LAN, allowLan).apply()
        val wasRunning = _mcpState.value.isRunning
        _mcpState.update { it.copy(allowLan = allowLan) }
        if (wasRunning) {
            stopMcpServerInternal()
            ensureMcpServerStarted()
        }
    }

    fun regenerateToken() {
        val nextToken = generateToken()
        prefs.edit().putString(KEY_MCP_TOKEN, nextToken).apply()
        val wasRunning = _mcpState.value.isRunning
        _mcpState.update { it.copy(authToken = nextToken) }
        if (wasRunning) {
            stopMcpServerInternal()
            ensureMcpServerStarted()
        }
    }

    private fun getOrCreateToken(): String {
        val existing = prefs.getString(KEY_MCP_TOKEN, null)
        if (!existing.isNullOrBlank()) return existing
        val created = generateToken()
        prefs.edit().putString(KEY_MCP_TOKEN, created).apply()
        return created
    }

    private fun generateToken(): String =
        "nc_${UUID.randomUUID().toString().replace("-", "").take(20)}"

    companion object {
        private const val KEY_MCP_PORT = "mcp_port"
        private const val KEY_MCP_ALLOW_LAN = "mcp_allow_lan"
        private const val KEY_MCP_TOKEN = "mcp_token"
    }
}
