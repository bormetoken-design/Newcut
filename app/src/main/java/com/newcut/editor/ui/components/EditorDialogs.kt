package com.newcut.editor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newcut.editor.core.model.CanvasAspectRatio
import com.newcut.editor.core.model.ExportState
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.ProjectSummary
import com.newcut.editor.core.model.SubtitleItem
import com.newcut.editor.core.storage.ExportedVideoFile
import com.newcut.editor.mcp.McpServerUiState
import com.newcut.editor.ui.formatFileSize
import com.newcut.editor.ui.formatTimeMs
import com.newcut.editor.ui.theme.NewcutColors

private val subtitleColors = listOf("#FFFFFF", "#FACC15", "#FF5A36", "#38BDF8", "#4ADE80")

@Composable
fun SubtitleEditorDialog(
    initialPlayheadMs: Long,
    editingSubtitle: SubtitleItem?,
    exportedSrtPreview: String,
    onDismiss: () -> Unit,
    onSaveSubtitle: (
        text: String,
        startMs: Long,
        endMs: Long,
        yPercent: Float,
        fontSizeSp: Float,
        colorHex: String,
        hasBackground: Boolean
    ) -> Unit,
    onImportSrt: (srtText: String, replaceExisting: Boolean) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var modeSrt by remember { mutableStateOf(false) }
    var replaceExisting by remember { mutableStateOf(false) }
    var text by remember(editingSubtitle) { mutableStateOf(editingSubtitle?.text ?: "") }
    var startSec by remember(editingSubtitle, initialPlayheadMs) {
        mutableStateOf(((editingSubtitle?.startMs ?: initialPlayheadMs) / 1000.0).toString())
    }
    var endSec by remember(editingSubtitle, initialPlayheadMs) {
        mutableStateOf(((editingSubtitle?.endMs ?: (initialPlayheadMs + 3000L)) / 1000.0).toString())
    }
    var yPercent by remember(editingSubtitle) { mutableFloatStateOf(editingSubtitle?.positionYPercent ?: 0.84f) }
    var fontSizeSp by remember(editingSubtitle) { mutableFloatStateOf(editingSubtitle?.fontSizeSp ?: 20f) }
    var colorHex by remember(editingSubtitle) { mutableStateOf(editingSubtitle?.colorHex ?: "#FFFFFF") }
    var hasBackground by remember(editingSubtitle) { mutableStateOf(editingSubtitle?.hasBackground ?: true) }
    var srtText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NewcutColors.Surface,
        title = {
            Text(
                text = if (editingSubtitle != null) "Edit Subtitle" else "Add Subtitle",
                color = NewcutColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (editingSubtitle == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !modeSrt,
                            onClick = { modeSrt = false },
                            label = { Text("Single Cue") }
                        )
                        FilterChip(
                            selected = modeSrt,
                            onClick = { modeSrt = true },
                            label = { Text("SRT Import/Export") }
                        )
                    }
                }

                if (!modeSrt) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Subtitle Text") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startSec,
                            onValueChange = { startSec = it },
                            label = { Text("Start (sec)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = endSec,
                            onValueChange = { endSec = it },
                            label = { Text("End (sec)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

                    Text("Text Color", color = NewcutColors.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        subtitleColors.forEach { hex ->
                            val parsed = Color(android.graphics.Color.parseColor(hex))
                            val selected = colorHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(parsed)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) NewcutColors.Primary else NewcutColors.Border,
                                        shape = CircleShape
                                    )
                                    .clickable { colorHex = hex }
                            )
                        }
                    }

                    Text(
                        text = "Font Size: ${fontSizeSp.toInt()}sp",
                        color = NewcutColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Slider(
                        value = fontSizeSp,
                        onValueChange = { fontSizeSp = it },
                        valueRange = 14f..36f
                    )

                    Text(
                        text = "Vertical Position: ${(yPercent * 100).toInt()}%",
                        color = NewcutColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Slider(
                        value = yPercent,
                        onValueChange = { yPercent = it },
                        valueRange = 0.1f..0.92f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Dark Background Pill", color = NewcutColors.TextPrimary, fontSize = 13.sp)
                        Switch(checked = hasBackground, onCheckedChange = { hasBackground = it })
                    }
                } else {
                    OutlinedTextField(
                        value = srtText,
                        onValueChange = { srtText = it },
                        label = { Text("Paste .srt content") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Replace existing subtitles", color = NewcutColors.TextPrimary, fontSize = 12.sp)
                        Switch(checked = replaceExisting, onCheckedChange = { replaceExisting = it })
                    }
                    if (exportedSrtPreview.isNotBlank()) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(exportedSrtPreview)) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Current Subtitles as SRT")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (modeSrt) {
                        if (srtText.isNotBlank()) onImportSrt(srtText, replaceExisting)
                    } else {
                        val s = ((startSec.toDoubleOrNull() ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                        val e = ((endSec.toDoubleOrNull() ?: ((s + 3000L) / 1000.0)) * 1000.0).toLong()
                        if (text.isNotBlank()) {
                            onSaveSubtitle(text, s, e.coerceAtLeast(s + 200L), yPercent, fontSizeSp, colorHex, hasBackground)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NewcutColors.Primary)
            ) {
                Text(if (modeSrt) "Import SRT" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ExportDialog(
    project: NewcutProject,
    exportState: ExportState,
    recentExports: List<ExportedVideoFile>,
    onStartExport: (targetShortSide: Int) -> Unit,
    onCancelExport: () -> Unit,
    onShareFile: (String) -> Unit,
    onDeleteExport: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedShortSide by remember { mutableIntStateOf(1080) }

    val resolutionText = remember(project.width, project.height, selectedShortSide) {
        if (project.width >= project.height) {
            val h = selectedShortSide
            val w = (((h.toFloat() * project.width / project.height).toInt()) / 2) * 2
            "${w}x$h"
        } else {
            val w = selectedShortSide
            val h = (((w.toFloat() * project.height / project.width).toInt()) / 2) * 2
            "${w}x$h"
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (exportState !is ExportState.Running) onDismiss()
        },
        containerColor = NewcutColors.Surface,
        title = { Text("Export Video (MP4)", color = NewcutColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (exportState) {
                    is ExportState.Idle -> {
                        Text("Output Quality ($resolutionText @ ${project.fps}fps):", color = NewcutColors.TextSecondary, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(720, 1080).forEach { res ->
                                FilterChip(
                                    selected = selectedShortSide == res,
                                    onClick = { selectedShortSide = res },
                                    label = { Text("${res}p") }
                                )
                            }
                        }
                        Text(
                            text = "Renders H.264/AAC MP4 with clip speed, color/rotation, multi-track audio timing, and burned-in subtitles.",
                            color = NewcutColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }

                    is ExportState.Running -> {
                        Text(
                            text = "Rendering $resolutionText... ${exportState.progressPercent}%",
                            color = NewcutColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        LinearProgressIndicator(
                            progress = { exportState.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = NewcutColors.Primary
                        )
                    }

                    is ExportState.Completed -> {
                        Text("Export Complete!", color = NewcutColors.AudioTrack, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Duration: ${formatTimeMs(exportState.durationMs)}\nSize: ${formatFileSize(exportState.fileSizeBytes)}\nFile: ${exportState.outputPath.substringAfterLast('/')}",
                            color = NewcutColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    is ExportState.Failed -> {
                        Text("Export Failed", color = NewcutColors.Danger, fontWeight = FontWeight.Bold)
                        Text(exportState.message, color = NewcutColors.TextSecondary, fontSize = 12.sp)
                    }
                }

                if (recentExports.isNotEmpty()) {
                    HorizontalDivider(color = NewcutColors.Border)
                    Text("Recent Exports (${recentExports.size})", color = NewcutColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    recentExports.take(5).forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(NewcutColors.SurfaceElevated)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, color = NewcutColors.TextPrimary, fontSize = 11.sp, maxLines = 1)
                                Text(formatFileSize(file.sizeBytes), color = NewcutColors.TextSecondary, fontSize = 10.sp)
                            }
                            IconButton(onClick = { onShareFile(file.path) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Share, contentDescription = "Share", tint = NewcutColors.Secondary, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onDeleteExport(file.path) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = NewcutColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (exportState) {
                is ExportState.Idle, is ExportState.Failed -> {
                    Button(
                        onClick = { onStartExport(selectedShortSide) },
                        colors = ButtonDefaults.buttonColors(containerColor = NewcutColors.Primary)
                    ) {
                        Text("Start Export")
                    }
                }
                is ExportState.Running -> {
                    OutlinedButton(onClick = onCancelExport) {
                        Text("Cancel")
                    }
                }
                is ExportState.Completed -> {
                    Button(
                        onClick = { onShareFile(exportState.outputPath) },
                        colors = ButtonDefaults.buttonColors(containerColor = NewcutColors.Primary)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Share MP4")
                    }
                }
            }
        },
        dismissButton = {
            if (exportState !is ExportState.Running) {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
fun ProjectsDialog(
    activeProject: NewcutProject,
    projects: List<ProjectSummary>,
    exportedProjectJson: String,
    onUpdateSettings: (name: String, width: Int, height: Int, fps: Int) -> Unit,
    onCreateNew: (name: String, ratio: CanvasAspectRatio) -> Unit,
    onSelectProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onImportJson: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var tabSettings by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newRatio by remember { mutableStateOf(CanvasAspectRatio.LANDSCAPE_16_9) }

    var editName by remember(activeProject.id) { mutableStateOf(activeProject.name) }
    var editRatio by remember(activeProject.id) {
        mutableStateOf(CanvasAspectRatio.fromDimensions(activeProject.width, activeProject.height) ?: CanvasAspectRatio.LANDSCAPE_16_9)
    }
    var editFps by remember(activeProject.id) { mutableIntStateOf(activeProject.fps) }
    var importJsonText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NewcutColors.Surface,
        title = { Text("Projects & Canvas Settings", color = NewcutColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !tabSettings,
                        onClick = { tabSettings = false },
                        label = { Text("All Projects") }
                    )
                    FilterChip(
                        selected = tabSettings,
                        onClick = { tabSettings = true },
                        label = { Text("Current Settings") }
                    )
                }

                if (!tabSettings) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            label = { Text("New Project Name") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        IconButton(onClick = {
                            onCreateNew(newName.ifBlank { "Newcut Project" }, newRatio)
                            newName = ""
                        }) {
                            Icon(Icons.Default.Add, contentDescription = "Create", tint = NewcutColors.Primary)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CanvasAspectRatio.entries.forEach { ratio ->
                            FilterChip(
                                selected = newRatio == ratio,
                                onClick = { newRatio = ratio },
                                label = { Text(ratio.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(projects, key = { it.id }) { summary ->
                            val isActive = summary.id == activeProject.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isActive) NewcutColors.Primary.copy(alpha = 0.2f)
                                        else NewcutColors.SurfaceElevated
                                    )
                                    .clickable { onSelectProject(summary.id) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = summary.name,
                                        color = NewcutColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = "${summary.clipCount} clips • ${formatTimeMs(summary.totalDurationMs)} • ${summary.width}x${summary.height}",
                                        color = NewcutColors.TextSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                                if (projects.size > 1) {
                                    IconButton(onClick = { onDeleteProject(summary.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = NewcutColors.TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = editName,
                            onValueChange = { editName = it },
                            label = { Text("Project Title") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Text("Canvas Aspect Ratio", color = NewcutColors.TextSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CanvasAspectRatio.entries.forEach { ratio ->
                                FilterChip(
                                    selected = editRatio == ratio,
                                    onClick = { editRatio = ratio },
                                    label = { Text(ratio.label, fontSize = 11.sp) }
                                )
                            }
                        }
                        Text("Frame Rate", color = NewcutColors.TextSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(24, 30, 60).forEach { fps ->
                                FilterChip(
                                    selected = editFps == fps,
                                    onClick = { editFps = fps },
                                    label = { Text("${fps}fps") }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                onUpdateSettings(editName, editRatio.width, editRatio.height, editFps)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NewcutColors.Primary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Apply Project Settings")
                        }

                        HorizontalDivider(color = NewcutColors.Border)
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(exportedProjectJson)) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Project JSON")
                        }
                        OutlinedTextField(
                            value = importJsonText,
                            onValueChange = { importJsonText = it },
                            label = { Text("Paste Project JSON to Import") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                        )
                        if (importJsonText.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    onImportJson(importJsonText)
                                    importJsonText = ""
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Import Project JSON")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun McpServerDialog(
    mcpState: McpServerUiState,
    mcpLogs: List<String>,
    onToggleServer: (Boolean) -> Unit,
    onToggleLan: (Boolean) -> Unit,
    onRegenerateToken: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NewcutColors.Surface,
        title = { Text("Newcut MCP Server (AI Bridge)", color = NewcutColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Enable MCP Server", color = NewcutColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (mcpState.isRunning) "Running on port ${mcpState.port}" else "Stopped (Human-only mode)",
                            color = if (mcpState.isRunning) NewcutColors.AudioTrack else NewcutColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = mcpState.isRunning,
                        onCheckedChange = onToggleServer
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow LAN Connections", color = NewcutColors.TextPrimary, fontSize = 13.sp)
                        Text("Bind 0.0.0.0 instead of localhost only", color = NewcutColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = mcpState.allowLan,
                        onCheckedChange = onToggleLan
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(NewcutColors.SurfaceElevated)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Endpoint URL", color = NewcutColors.TextSecondary, fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = mcpState.endpointUrl,
                            color = NewcutColors.Secondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { clipboard.setText(AnnotatedString(mcpState.endpointUrl)) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy URL", tint = NewcutColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    Text("Bearer Token", color = NewcutColors.TextSecondary, fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = mcpState.authToken,
                            color = NewcutColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { clipboard.setText(AnnotatedString(mcpState.authToken)) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy token", tint = NewcutColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = onRegenerateToken, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Rotate token", tint = NewcutColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                Text(
                    text = "Status: ${mcpState.lastClientAction}",
                    color = NewcutColors.TextSecondary,
                    fontSize = 11.sp
                )

                if (mcpLogs.isNotEmpty()) {
                    HorizontalDivider(color = NewcutColors.Border)
                    Text("Recent AI Activity", color = NewcutColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(NewcutColors.Background)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        mcpLogs.takeLast(8).reversed().forEach { log ->
                            Text(
                                text = log,
                                color = NewcutColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
