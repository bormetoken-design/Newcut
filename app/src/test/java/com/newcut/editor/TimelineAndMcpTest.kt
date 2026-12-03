package com.newcut.editor

import com.newcut.editor.core.engine.TimelineEngine
import com.newcut.editor.core.model.ExportState
import com.newcut.editor.mcp.JsonRpcRequest
import com.newcut.editor.mcp.McpPlaybackExportBridge
import com.newcut.editor.mcp.NewcutMcpTools
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineAndMcpTest {

    @Test
    fun `timeline add trim split duplicate speed adjustments reorder and undo redo work cleanly`() {
        val engine = TimelineEngine()
        val clip1 = engine.addVideoClip("file:///a.mp4", "Clip A", 10_000L)
        val clip2 = engine.addVideoClip("file:///b.mp4", "Clip B", 8_000L)
        assertEquals(18_000L, engine.currentProject().totalVideoDurationMs)

        engine.trimVideoClip(clip1.id, 1_000L, 6_000L)
        assertEquals(13_000L, engine.currentProject().totalVideoDurationMs)

        engine.setVideoClipSpeed(clip1.id, 2.0f)
        // 5000ms source at 2x speed = 2500ms effective + 8000ms = 10500ms
        assertEquals(10_500L, engine.currentProject().totalVideoDurationMs)

        val split = engine.splitVideoClipAtTimeline(1_250L)
        assertNotNull(split)
        assertEquals(3, engine.currentProject().videoClips.size)
        assertEquals(10_500L, engine.currentProject().totalVideoDurationMs)

        val duplicated = engine.duplicateVideoClip(clip2.id)
        assertEquals(4, engine.currentProject().videoClips.size)

        engine.setVideoClipAdjustments(
            duplicated.id,
            rotationDegrees = 90,
            brightness = 0.25f,
            contrast = -0.1f,
            saturation = 30f
        )
        val updatedDup = engine.currentProject().videoClips.first { it.id == duplicated.id }
        assertEquals(90, updatedDup.rotationDegrees)
        assertTrue(updatedDup.hasVisualEffects)

        engine.moveVideoClip(clip2.id, 0)
        assertEquals(clip2.id, engine.currentProject().videoClips.first().id)

        assertTrue(engine.undo())
        assertTrue(engine.redo())
    }

    @Test
    fun `image clips and audio trim offsets behave accurately`() {
        val engine = TimelineEngine()
        val photo = engine.addVideoClip("file:///photo.jpg", "Slide", 4_000L, isImage = true)
        assertTrue(photo.isImage)
        assertEquals(4_000L, engine.currentProject().totalVideoDurationMs)

        engine.setImageClipDuration(photo.id, 6_000L)
        assertEquals(6_000L, engine.currentProject().totalVideoDurationMs)

        val splitPhoto = engine.splitVideoClipAtTimeline(2_000L)
        assertNotNull(splitPhoto)
        assertEquals(2_000L, splitPhoto!!.first.effectiveDurationMs)
        assertEquals(4_000L, splitPhoto.second.effectiveDurationMs)

        val audio = engine.addAudioClip("file:///bgm.mp3", "BGM", startAtMs = 1_000L, sourceDurationMs = 10_000L)
        engine.updateAudioClip(audio.id, startAtMs = 2_000L, trimStartMs = 1_000L, trimEndMs = 7_000L, volume = 0.6f, isMuted = false)
        assertEquals(8_000L, engine.currentProject().totalDurationMs)
    }

    @Test
    fun `srt import and export roundtrip preserves cues`() {
        val engine = TimelineEngine()
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            สวัสดี Newcut

            2
            00:00:04,000 --> 00:00:06,000
            ตัดต่อวิดีโอพร้อม MCP
        """.trimIndent()

        val imported = engine.importSrt(srt)
        assertEquals(2, imported.size)
        assertEquals(1_000L, imported[0].startMs)
        assertEquals(3_500L, imported[0].endMs)
        assertEquals("สวัสดี Newcut", imported[0].text)
        assertEquals(1, engine.activeSubtitlesAt(engine.currentProject(), 2_000L).size)

        val exported = engine.exportSrt()
        assertTrue(exported.contains("00:00:01,000 --> 00:00:03,500"))
        assertTrue(exported.contains("ตัดต่อวิดีโอพร้อม MCP"))
    }

    @Test
    fun `mcp tools prompts resources and playback bridge work end to end`() {
        val engine = TimelineEngine()
        var lastSeek = -1L
        var lastPlaying = false
        var exportTarget = 0

        val bridge = object : McpPlaybackExportBridge {
            override fun seekPreview(timelineMs: Long) {
                lastSeek = timelineMs
            }

            override fun setPlaying(play: Boolean) {
                lastPlaying = play
            }

            override fun startExport(targetShortSide: Int) {
                exportTarget = targetShortSide
            }

            override fun getExportState(): ExportState = ExportState.Idle
        }

        val mcp = NewcutMcpTools(engine, bridge = bridge)

        val initResp = mcp.handleRequest(JsonRpcRequest(id = JsonPrimitive(1), method = "initialize"))
        assertEquals(
            "newcut-mcp",
            initResp.result!!.jsonObject["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content
        )

        val listResp = mcp.handleRequest(JsonRpcRequest(id = JsonPrimitive(2), method = "tools/list"))
        val toolsArray = listResp.result!!.jsonObject["tools"]!!.jsonArray
        assertTrue(toolsArray.size >= 25)

        val settingsResp = mcp.handleRequest(
            JsonRpcRequest(
                id = JsonPrimitive(3),
                method = "tools/call",
                params = buildJsonObject {
                    put("name", "newcut_set_project_settings")
                    put("arguments", buildJsonObject {
                        put("name", "Reels Cut")
                        put("width", 1080)
                        put("height", 1920)
                        put("fps", 60)
                    })
                }
            )
        )
        assertFalse(settingsResp.result!!.jsonObject["isError"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(1080, engine.currentProject().width)
        assertEquals(1920, engine.currentProject().height)
        assertEquals(60, engine.currentProject().fps)

        val addResp = mcp.handleRequest(
            JsonRpcRequest(
                id = JsonPrimitive(4),
                method = "tools/call",
                params = buildJsonObject {
                    put("name", "newcut_add_video_clip")
                    put("arguments", buildJsonObject {
                        put("uri", "file:///sample.mp4")
                        put("displayName", "Sample")
                        put("sourceDurationMs", 5000L)
                    })
                }
            )
        )
        assertFalse(addResp.result!!.jsonObject["isError"]!!.jsonPrimitive.content.toBoolean())
        val clipId = engine.currentProject().videoClips.first().id

        val propsResp = mcp.handleRequest(
            JsonRpcRequest(
                id = JsonPrimitive(5),
                method = "tools/call",
                params = buildJsonObject {
                    put("name", "newcut_set_video_clip_properties")
                    put("arguments", buildJsonObject {
                        put("clipId", clipId)
                        put("speed", 2.0f)
                        put("rotationDegrees", 180)
                        put("saturation", -50f)
                    })
                }
            )
        )
        assertFalse(propsResp.result!!.jsonObject["isError"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(2500L, engine.currentProject().totalVideoDurationMs)
        assertEquals(180, engine.currentProject().videoClips.first().rotationDegrees)

        mcp.handleRequest(
            JsonRpcRequest(
                id = JsonPrimitive(6),
                method = "tools/call",
                params = buildJsonObject {
                    put("name", "newcut_seek_preview")
                    put("arguments", buildJsonObject { put("timelineMs", 1200L) })
                }
            )
        )
        assertEquals(1200L, lastSeek)

        mcp.handleRequest(
            JsonRpcRequest(
                id = JsonPrimitive(7),
                method = "tools/call",
                params = buildJsonObject {
                    put("name", "newcut_toggle_playback")
                    put("arguments", buildJsonObject { put("play", true) })
                }
            )
        )
        assertTrue(lastPlaying)

        mcp.handleRequest(
            JsonRpcRequest(
                id = JsonPrimitive(8),
                method = "tools/call",
                params = buildJsonObject {
                    put("name", "newcut_export_video")
                    put("arguments", buildJsonObject { put("targetHeight", 720) })
                }
            )
        )
        assertEquals(720, exportTarget)

        val promptsResp = mcp.handleRequest(JsonRpcRequest(id = JsonPrimitive(9), method = "prompts/list"))
        assertTrue(promptsResp.result!!.jsonObject["prompts"]!!.jsonArray.isNotEmpty())
    }
}
