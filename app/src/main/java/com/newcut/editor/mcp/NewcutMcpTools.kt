package com.newcut.editor.mcp

import com.newcut.editor.core.engine.TimelineEngine
import com.newcut.editor.core.model.ExportState
import com.newcut.editor.core.storage.ProjectRepository
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

interface McpPlaybackExportBridge {
    fun seekPreview(timelineMs: Long)
    fun setPlaying(play: Boolean)
    fun startExport(targetShortSide: Int)
    fun getExportState(): ExportState
}

/**
 * Implements MCP JSON-RPC tool, resource, and prompt handlers wired directly to [TimelineEngine].
 */
class NewcutMcpTools(
    private val engine: TimelineEngine,
    private val repository: ProjectRepository? = null,
    private val bridge: McpPlaybackExportBridge? = null,
    private val onClientActivity: (String) -> Unit = {}
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val tools: List<McpToolSpec> = listOf(
        tool("newcut_get_project", "Get the current Newcut project timeline JSON (clips, audio, subtitles, total duration).") { },
        tool("newcut_list_projects", "List all saved Newcut projects.") { },
        tool("newcut_create_project", "Create and switch to a new Newcut project.") {
            prop("name", "string", "Project title")
            prop("width", "integer", "Canvas width in pixels (default 1920)")
            prop("height", "integer", "Canvas height in pixels (default 1080)")
            prop("fps", "integer", "Frames per second (default 30)")
        },
        tool("newcut_open_project", "Load an existing saved project by ID.") {
            prop("projectId", "string", "Project ID", required = true)
        },
        tool("newcut_delete_project", "Delete a saved project by ID.") {
            prop("projectId", "string", "Project ID", required = true)
        },
        tool("newcut_set_project_settings", "Update active project title, canvas aspect/dimensions, or frame rate.") {
            prop("name", "string", "Updated project title")
            prop("width", "integer", "Canvas width (e.g. 1920 for 16:9, 1080 for 9:16)")
            prop("height", "integer", "Canvas height (e.g. 1080 for 16:9, 1920 for 9:16)")
            prop("fps", "integer", "Frame rate (15..60)")
        },
        tool("newcut_add_video_clip", "Append or insert a video or photo clip onto the primary video track.") {
            prop("uri", "string", "Android content:// or file:// URI", required = true)
            prop("displayName", "string", "Human-readable clip name")
            prop("sourceDurationMs", "integer", "Duration in milliseconds", required = true)
            prop("insertIndex", "integer", "Optional 0-based index")
            prop("isImage", "boolean", "True if this clip is a still image/photo")
        },
        tool("newcut_duplicate_video_clip", "Duplicate an existing video/photo clip right after itself.") {
            prop("clipId", "string", "Clip ID", required = true)
        },
        tool("newcut_trim_video_clip", "Trim an existing video clip's in/out points.") {
            prop("clipId", "string", "Video clip ID", required = true)
            prop("trimStartMs", "integer", "Trim start in source milliseconds", required = true)
            prop("trimEndMs", "integer", "Trim end in source milliseconds", required = true)
        },
        tool("newcut_set_video_clip_properties", "Adjust clip speed, volume, mute, rotation, brightness, contrast, or saturation.") {
            prop("clipId", "string", "Video clip ID", required = true)
            prop("speed", "number", "Playback speed 0.25..4.0")
            prop("volume", "number", "Volume gain 0.0..2.0")
            prop("isMuted", "boolean", "Mute clip audio")
            prop("rotationDegrees", "integer", "Clockwise rotation degrees (0, 90, 180, 270)")
            prop("brightness", "number", "Brightness -0.8..0.8")
            prop("contrast", "number", "Contrast -0.8..0.8")
            prop("saturation", "number", "Saturation -100..100")
        },
        tool("newcut_split_video_clip", "Split a video/photo clip at a timeline timestamp in milliseconds.") {
            prop("timelineMs", "integer", "Global timeline split timestamp in milliseconds", required = true)
        },
        tool("newcut_move_video_clip", "Reorder a video clip to a different 0-based index.") {
            prop("clipId", "string", "Video clip ID", required = true)
            prop("toIndex", "integer", "Destination index", required = true)
        },
        tool("newcut_remove_video_clip", "Remove a video/photo clip from the timeline.") {
            prop("clipId", "string", "Video clip ID", required = true)
        },
        tool("newcut_add_audio_clip", "Add a music or voiceover audio clip at a timeline offset.") {
            prop("uri", "string", "Android content:// or file:// URI of the audio", required = true)
            prop("displayName", "string", "Audio track label")
            prop("startAtMs", "integer", "Timeline start offset in milliseconds", required = true)
            prop("sourceDurationMs", "integer", "Audio duration in milliseconds", required = true)
        },
        tool("newcut_update_audio_clip", "Update audio clip timeline offset, trim range, volume, or mute state.") {
            prop("clipId", "string", "Audio clip ID", required = true)
            prop("startAtMs", "integer", "Timeline start offset in milliseconds")
            prop("trimStartMs", "integer", "Trim start in source milliseconds")
            prop("trimEndMs", "integer", "Trim end in source milliseconds")
            prop("volume", "number", "Audio volume 0.0..2.0")
            prop("isMuted", "boolean", "Mute audio track")
        },
        tool("newcut_remove_audio_clip", "Remove an audio clip from the timeline.") {
            prop("clipId", "string", "Audio clip ID", required = true)
        },
        tool("newcut_add_subtitle", "Add a timed subtitle overlay to the timeline.") {
            prop("text", "string", "Subtitle text", required = true)
            prop("startMs", "integer", "Start timestamp in milliseconds", required = true)
            prop("endMs", "integer", "End timestamp in milliseconds", required = true)
            prop("positionYPercent", "number", "Vertical position 0.05..0.95 (default 0.84)")
            prop("fontSizeSp", "number", "Font size in sp (default 20)")
            prop("colorHex", "string", "Hex text color (default #FFFFFF)")
            prop("hasBackground", "boolean", "Whether to draw a translucent dark pill behind text")
        },
        tool("newcut_update_subtitle", "Edit an existing subtitle cue's text, timing, or style.") {
            prop("subtitleId", "string", "Subtitle ID", required = true)
            prop("text", "string", "Subtitle text")
            prop("startMs", "integer", "Start timestamp in milliseconds")
            prop("endMs", "integer", "End timestamp in milliseconds")
            prop("positionYPercent", "number", "Vertical position 0.05..0.95")
            prop("fontSizeSp", "number", "Font size in sp")
            prop("colorHex", "string", "Hex text color")
            prop("hasBackground", "boolean", "Background pill toggle")
        },
        tool("newcut_import_srt", "Parse and import an SRT subtitle string into the project.") {
            prop("srtContent", "string", "Full .srt text", required = true)
            prop("replaceExisting", "boolean", "Replace existing subtitles if true")
        },
        tool("newcut_export_srt", "Export all project subtitles in standard .srt format.") { },
        tool("newcut_remove_subtitle", "Remove a subtitle by ID.") {
            prop("subtitleId", "string", "Subtitle ID", required = true)
        },
        tool("newcut_undo", "Undo the last timeline edit.") { },
        tool("newcut_redo", "Redo the previously undone timeline edit.") { },
        tool("newcut_seek_preview", "Move the preview player playhead to a timeline position.") {
            prop("timelineMs", "integer", "Target position in milliseconds", required = true)
        },
        tool("newcut_toggle_playback", "Start or pause preview playback on the device.") {
            prop("play", "boolean", "True to play, false to pause", required = true)
        },
        tool("newcut_export_video", "Start exporting the current timeline to an MP4 file.") {
            prop("targetHeight", "integer", "Short-side output resolution, e.g. 720 or 1080 (default 1080)")
        },
        tool("newcut_get_export_status", "Check current MP4 export progress or completed file path.") { }
    )

    fun handleRequest(request: JsonRpcRequest): JsonRpcResponse {
        return when (request.method) {
            "initialize" -> {
                onClientActivity("AI client initialized")
                JsonRpcResponse(
                    id = request.id,
                    result = buildJsonObject {
                        put("protocolVersion", "2024-11-05")
                        putJsonObject("capabilities") {
                            putJsonObject("tools") { put("listChanged", false) }
                            putJsonObject("resources") { put("listChanged", false) }
                            putJsonObject("prompts") { put("listChanged", false) }
                        }
                        putJsonObject("serverInfo") {
                            put("name", "newcut-mcp")
                            put("version", "0.2.0")
                        }
                    }
                )
            }

            "notifications/initialized", "ping" -> JsonRpcResponse(
                id = request.id,
                result = buildJsonObject { }
            )

            "tools/list" -> JsonRpcResponse(
                id = request.id,
                result = buildJsonObject {
                    put("tools", buildJsonArray {
                        tools.forEach { spec ->
                            add(buildJsonObject {
                                put("name", spec.name)
                                put("description", spec.description)
                                put("inputSchema", spec.inputSchema)
                            })
                        }
                    })
                }
            )

            "tools/call" -> handleToolCall(request)

            "resources/list" -> JsonRpcResponse(
                id = request.id,
                result = buildJsonObject {
                    put("resources", buildJsonArray {
                        add(buildJsonObject {
                            put("uri", "newcut://project/current")
                            put("name", "Current Newcut Project")
                            put("mimeType", "application/json")
                        })
                        add(buildJsonObject {
                            put("uri", "newcut://project/subtitles.srt")
                            put("name", "Current Subtitles (SRT)")
                            put("mimeType", "text/plain")
                        })
                    })
                }
            )

            "resources/read" -> {
                val uri = request.params?.get("uri")?.jsonPrimitive?.content ?: ""
                when (uri) {
                    "newcut://project/current" -> JsonRpcResponse(
                        id = request.id,
                        result = buildJsonObject {
                            put("contents", buildJsonArray {
                                add(buildJsonObject {
                                    put("uri", uri)
                                    put("mimeType", "application/json")
                                    put("text", json.encodeToString(engine.currentProject()))
                                })
                            })
                        }
                    )
                    "newcut://project/subtitles.srt" -> JsonRpcResponse(
                        id = request.id,
                        result = buildJsonObject {
                            put("contents", buildJsonArray {
                                add(buildJsonObject {
                                    put("uri", uri)
                                    put("mimeType", "text/plain")
                                    put("text", engine.exportSrt())
                                })
                            })
                        }
                    )
                    else -> JsonRpcResponse(
                        id = request.id,
                        error = JsonRpcError(-32602, "Unknown resource URI: $uri")
                    )
                }
            }

            "prompts/list" -> JsonRpcResponse(
                id = request.id,
                result = buildJsonObject {
                    put("prompts", buildJsonArray {
                        add(buildJsonObject {
                            put("name", "format_for_reels_9_16")
                            put("description", "Configure current Newcut project for vertical 9:16 Reels/Shorts and styled captions.")
                        })
                        add(buildJsonObject {
                            put("name", "polish_rough_cut")
                            put("description", "Inspect the current timeline and suggest trims, pacing speedups, and subtitles.")
                        })
                    })
                }
            )

            "prompts/get" -> {
                val promptName = request.params?.get("name")?.jsonPrimitive?.content ?: ""
                val promptText = when (promptName) {
                    "format_for_reels_9_16" ->
                        "Call newcut_get_project first, then call newcut_set_project_settings with width=1080, height=1920, fps=30. Place subtitles at positionYPercent=0.78, fontSizeSp=24, colorHex=#FACC15."
                    "polish_rough_cut" ->
                        "Call newcut_get_project to inspect all videoClips, audioClips, and subtitles. Check for overly long clips or missing captions, then propose or apply trims, splits, and subtitles."
                    else -> return JsonRpcResponse(
                        id = request.id,
                        error = JsonRpcError(-32602, "Unknown prompt: $promptName")
                    )
                }
                JsonRpcResponse(
                    id = request.id,
                    result = buildJsonObject {
                        put("messages", buildJsonArray {
                            add(buildJsonObject {
                                put("role", "user")
                                putJsonObject("content") {
                                    put("type", "text")
                                    put("text", promptText)
                                }
                            })
                        })
                    }
                )
            }

            else -> JsonRpcResponse(
                id = request.id,
                error = JsonRpcError(-32601, "Method not found: ${request.method}")
            )
        }
    }

    private fun handleToolCall(request: JsonRpcRequest): JsonRpcResponse {
        val params = request.params ?: return JsonRpcResponse(
            id = request.id,
            error = JsonRpcError(-32602, "Missing params for tools/call")
        )
        val name = params["name"]?.jsonPrimitive?.content ?: return JsonRpcResponse(
            id = request.id,
            error = JsonRpcError(-32602, "Missing tool name")
        )
        val args = params["arguments"]?.jsonObject ?: buildJsonObject { }
        onClientActivity("Tool: $name")

        return try {
            val outputText = executeTool(name, args)
            JsonRpcResponse(
                id = request.id,
                result = toolResult(outputText, isError = false)
            )
        } catch (t: Throwable) {
            JsonRpcResponse(
                id = request.id,
                result = toolResult(t.message ?: "Tool execution error", isError = true)
            )
        }
    }

    private fun executeTool(name: String, args: JsonObject): String {
        return when (name) {
            "newcut_get_project" -> json.encodeToString(engine.currentProject())

            "newcut_list_projects" -> json.encodeToString(repository?.listProjects().orEmpty())

            "newcut_create_project" -> {
                val created = engine.newProject(
                    name = args.str("name") ?: "Untitled Project",
                    width = args.int("width") ?: 1920,
                    height = args.int("height") ?: 1080,
                    fps = args.int("fps") ?: 30
                )
                repository?.saveProject(created)
                json.encodeToString(created)
            }

            "newcut_open_project" -> {
                val id = args.reqStr("projectId")
                val loaded = repository?.loadProject(id) ?: error("Project not found: $id")
                engine.loadProject(loaded)
                json.encodeToString(loaded)
            }

            "newcut_delete_project" -> {
                val id = args.reqStr("projectId")
                val ok = repository?.deleteProject(id) ?: false
                """{"deleted":$ok}"""
            }

            "newcut_set_project_settings" -> {
                val updated = engine.setProjectSettings(
                    name = args.str("name"),
                    width = args.int("width"),
                    height = args.int("height"),
                    fps = args.int("fps")
                )
                repository?.saveProject(updated)
                json.encodeToString(updated)
            }

            "newcut_add_video_clip" -> {
                val clip = engine.addVideoClip(
                    uriString = args.reqStr("uri"),
                    displayName = args.str("displayName") ?: "Video Clip",
                    sourceDurationMs = args.reqLong("sourceDurationMs"),
                    insertIndex = args.int("insertIndex"),
                    isImage = args.bool("isImage") ?: false
                )
                repository?.saveProject(engine.currentProject())
                json.encodeToString(clip)
            }

            "newcut_duplicate_video_clip" -> {
                val copy = engine.duplicateVideoClip(args.reqStr("clipId"))
                repository?.saveProject(engine.currentProject())
                json.encodeToString(copy)
            }

            "newcut_trim_video_clip" -> {
                val clip = engine.trimVideoClip(
                    clipId = args.reqStr("clipId"),
                    trimStartMs = args.reqLong("trimStartMs"),
                    trimEndMs = args.reqLong("trimEndMs")
                )
                repository?.saveProject(engine.currentProject())
                json.encodeToString(clip)
            }

            "newcut_set_video_clip_properties" -> {
                val clipId = args.reqStr("clipId")
                args.float("speed")?.let { engine.setVideoClipSpeed(clipId, it) }
                val vol = args.float("volume")
                val muted = args.bool("isMuted")
                if (vol != null || muted != null) {
                    val current = engine.currentProject().videoClips.firstOrNull { it.id == clipId }
                        ?: error("Video clip not found: $clipId")
                    engine.setVideoClipAudio(clipId, vol ?: current.volume, muted ?: current.isMuted)
                }
                val rot = args.int("rotationDegrees")
                val br = args.float("brightness")
                val co = args.float("contrast")
                val sa = args.float("saturation")
                if (rot != null || br != null || co != null || sa != null) {
                    engine.setVideoClipAdjustments(clipId, rot, br, co, sa)
                }
                val updated = engine.currentProject().videoClips.first { it.id == clipId }
                repository?.saveProject(engine.currentProject())
                json.encodeToString(updated)
            }

            "newcut_split_video_clip" -> {
                val timelineMs = args.reqLong("timelineMs")
                val split = engine.splitVideoClipAtTimeline(timelineMs)
                    ?: error("Cannot split at ${timelineMs}ms (no clip or too close to clip boundary)")
                repository?.saveProject(engine.currentProject())
                json.encodeToString(listOf(split.first, split.second))
            }

            "newcut_move_video_clip" -> {
                val updated = engine.moveVideoClip(args.reqStr("clipId"), args.reqInt("toIndex"))
                repository?.saveProject(updated)
                json.encodeToString(updated.videoClips)
            }

            "newcut_remove_video_clip" -> {
                val updated = engine.removeVideoClip(args.reqStr("clipId"))
                repository?.saveProject(updated)
                json.encodeToString(updated.videoClips)
            }

            "newcut_add_audio_clip" -> {
                val audio = engine.addAudioClip(
                    uriString = args.reqStr("uri"),
                    displayName = args.str("displayName") ?: "Audio Track",
                    startAtMs = args.reqLong("startAtMs"),
                    sourceDurationMs = args.reqLong("sourceDurationMs")
                )
                repository?.saveProject(engine.currentProject())
                json.encodeToString(audio)
            }

            "newcut_update_audio_clip" -> {
                val audio = engine.updateAudioClip(
                    clipId = args.reqStr("clipId"),
                    startAtMs = args.long("startAtMs"),
                    trimStartMs = args.long("trimStartMs"),
                    trimEndMs = args.long("trimEndMs"),
                    volume = args.float("volume"),
                    isMuted = args.bool("isMuted")
                )
                repository?.saveProject(engine.currentProject())
                json.encodeToString(audio)
            }

            "newcut_remove_audio_clip" -> {
                val updated = engine.removeAudioClip(args.reqStr("clipId"))
                repository?.saveProject(updated)
                json.encodeToString(updated.audioClips)
            }

            "newcut_add_subtitle" -> {
                val sub = engine.addSubtitle(
                    text = args.reqStr("text"),
                    startMs = args.reqLong("startMs"),
                    endMs = args.reqLong("endMs"),
                    positionYPercent = args.float("positionYPercent") ?: 0.84f,
                    fontSizeSp = args.float("fontSizeSp") ?: 20f,
                    colorHex = args.str("colorHex") ?: "#FFFFFF",
                    hasBackground = args.bool("hasBackground") ?: true
                )
                repository?.saveProject(engine.currentProject())
                json.encodeToString(sub)
            }

            "newcut_update_subtitle" -> {
                val id = args.reqStr("subtitleId")
                val existing = engine.currentProject().subtitles.firstOrNull { it.id == id }
                    ?: error("Subtitle not found: $id")
                val updated = engine.updateSubtitle(
                    existing.copy(
                        text = args.str("text") ?: existing.text,
                        startMs = args.long("startMs") ?: existing.startMs,
                        endMs = args.long("endMs") ?: existing.endMs,
                        positionYPercent = args.float("positionYPercent") ?: existing.positionYPercent,
                        fontSizeSp = args.float("fontSizeSp") ?: existing.fontSizeSp,
                        colorHex = args.str("colorHex") ?: existing.colorHex,
                        hasBackground = args.bool("hasBackground") ?: existing.hasBackground
                    )
                )
                repository?.saveProject(engine.currentProject())
                json.encodeToString(updated)
            }

            "newcut_import_srt" -> {
                val imported = engine.importSrt(
                    srtContent = args.reqStr("srtContent"),
                    replaceExisting = args.bool("replaceExisting") ?: false
                )
                repository?.saveProject(engine.currentProject())
                json.encodeToString(imported)
            }

            "newcut_export_srt" -> engine.exportSrt()

            "newcut_remove_subtitle" -> {
                val updated = engine.removeSubtitle(args.reqStr("subtitleId"))
                repository?.saveProject(updated)
                json.encodeToString(updated.subtitles)
            }

            "newcut_undo" -> {
                val ok = engine.undo()
                if (ok) repository?.saveProject(engine.currentProject())
                """{"undone":$ok}"""
            }

            "newcut_redo" -> {
                val ok = engine.redo()
                if (ok) repository?.saveProject(engine.currentProject())
                """{"redone":$ok}"""
            }

            "newcut_seek_preview" -> {
                val ms = args.reqLong("timelineMs")
                bridge?.seekPreview(ms)
                """{"seekToMs":$ms}"""
            }

            "newcut_toggle_playback" -> {
                val play = args.bool("play") ?: error("Missing required boolean: play")
                bridge?.setPlaying(play)
                """{"playing":$play}"""
            }

            "newcut_export_video" -> {
                val targetHeight = args.int("targetHeight") ?: 1080
                val b = bridge ?: error("Export bridge unavailable in headless mode")
                b.startExport(targetHeight)
                """{"started":true,"targetHeight":$targetHeight}"""
            }

            "newcut_get_export_status" -> {
                when (val st = bridge?.getExportState() ?: ExportState.Idle) {
                    is ExportState.Idle -> """{"status":"idle"}"""
                    is ExportState.Running -> """{"status":"running","progressPercent":${st.progressPercent},"outputPath":${json.encodeToString(st.outputPath)}}"""
                    is ExportState.Completed -> """{"status":"completed","outputPath":${json.encodeToString(st.outputPath)},"durationMs":${st.durationMs},"fileSizeBytes":${st.fileSizeBytes}}"""
                    is ExportState.Failed -> """{"status":"failed","message":${json.encodeToString(st.message)}}"""
                }
            }

            else -> error("Unknown tool: $name")
        }
    }

    private fun toolResult(text: String, isError: Boolean): JsonObject = buildJsonObject {
        put("content", buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", text)
            })
        })
        put("isError", isError)
    }

    private class SchemaBuilder {
        val properties = mutableMapOf<String, JsonElement>()
        val required = mutableListOf<String>()

        fun prop(name: String, type: String, description: String, required: Boolean = false) {
            properties[name] = buildJsonObject {
                put("type", type)
                put("description", description)
            }
            if (required) this.required += name
        }
    }

    private fun tool(name: String, description: String, block: SchemaBuilder.() -> Unit): McpToolSpec {
        val builder = SchemaBuilder().apply(block)
        val schema = buildJsonObject {
            put("type", "object")
            put("properties", JsonObject(builder.properties))
            if (builder.required.isNotEmpty()) {
                put("required", JsonArray(builder.required.map { JsonPrimitive(it) }))
            }
        }
        return McpToolSpec(name, description, schema)
    }

    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.content
    private fun JsonObject.reqStr(key: String): String = str(key) ?: error("Missing required argument: $key")
    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
    private fun JsonObject.reqInt(key: String): Int = int(key) ?: error("Missing required integer: $key")
    private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
    private fun JsonObject.reqLong(key: String): Long = long(key) ?: error("Missing required integer: $key")
    private fun JsonObject.float(key: String): Float? = this[key]?.jsonPrimitive?.floatOrNull
    private fun JsonObject.bool(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull
}
