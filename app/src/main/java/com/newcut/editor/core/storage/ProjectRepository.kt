package com.newcut.editor.core.storage

import android.content.Context
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.ProjectSummary
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

data class ExportedVideoFile(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

/**
 * Local JSON persistence for Newcut projects and exported MP4 gallery management.
 */
class ProjectRepository(private val context: Context) {

    private val projectsDir = File(context.filesDir, "projects").apply { mkdirs() }
    private val exportsDir = File(
        context.getExternalFilesDir(null) ?: context.filesDir,
        "exports"
    ).apply { mkdirs() }
    private val prefs = context.getSharedPreferences("newcut_prefs", Context.MODE_PRIVATE)

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun saveProject(project: NewcutProject) {
        val file = projectFile(project.id)
        file.writeText(json.encodeToString(project))
        prefs.edit().putString(KEY_LAST_PROJECT_ID, project.id).apply()
    }

    fun loadProject(projectId: String): NewcutProject? {
        val file = projectFile(projectId)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<NewcutProject>(file.readText())
        }.getOrNull()
    }

    fun loadLastOrCreateDefault(): NewcutProject {
        val lastId = prefs.getString(KEY_LAST_PROJECT_ID, null)
        if (lastId != null) {
            loadProject(lastId)?.let { return it }
        }
        val firstSaved = listProjects().firstOrNull()?.let { loadProject(it.id) }
        if (firstSaved != null) return firstSaved

        val fresh = NewcutProject(name = "My First Cut")
        saveProject(fresh)
        return fresh
    }

    fun listProjects(): List<ProjectSummary> {
        val files = projectsDir.listFiles { file -> file.extension == "json" } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                val p = json.decodeFromString<NewcutProject>(file.readText())
                ProjectSummary(
                    id = p.id,
                    name = p.name,
                    updatedAtMs = p.updatedAtMs,
                    clipCount = p.videoClips.size,
                    totalDurationMs = p.totalDurationMs,
                    width = p.width,
                    height = p.height
                )
            }.getOrNull()
        }.sortedByDescending { it.updatedAtMs }
    }

    fun deleteProject(projectId: String): Boolean {
        val deleted = projectFile(projectId).delete()
        if (prefs.getString(KEY_LAST_PROJECT_ID, null) == projectId) {
            prefs.edit().remove(KEY_LAST_PROJECT_ID).apply()
        }
        return deleted
    }

    fun exportProjectJson(project: NewcutProject): String = json.encodeToString(project)

    fun importProjectJson(rawJson: String): NewcutProject {
        val decoded = json.decodeFromString<NewcutProject>(rawJson)
        val imported = decoded.copy(
            id = UUID.randomUUID().toString(),
            name = "${decoded.name} (Imported)",
            updatedAtMs = System.currentTimeMillis()
        )
        saveProject(imported)
        return imported
    }

    fun getExportsDir(): File = exportsDir.apply { mkdirs() }

    fun listExportedVideos(): List<ExportedVideoFile> {
        val files = exportsDir.listFiles { file -> file.extension.equals("mp4", ignoreCase = true) }
            ?: return emptyList()
        return files.map { file ->
            ExportedVideoFile(
                name = file.name,
                path = file.absolutePath,
                sizeBytes = file.length(),
                lastModifiedMs = file.lastModified()
            )
        }.sortedByDescending { it.lastModifiedMs }
    }

    fun deleteExportedVideo(path: String): Boolean {
        val file = File(path)
        return if (file.exists() && file.parentFile?.canonicalPath == exportsDir.canonicalPath) {
            file.delete()
        } else {
            false
        }
    }

    private fun projectFile(projectId: String): File {
        val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(projectsDir, "$safeId.json")
    }

    companion object {
        private const val KEY_LAST_PROJECT_ID = "last_project_id"
    }
}
