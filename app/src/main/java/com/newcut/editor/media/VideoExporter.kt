package com.newcut.editor.media

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import com.newcut.editor.core.model.AudioClip
import com.newcut.editor.core.model.ExportState
import com.newcut.editor.core.model.NewcutProject
import com.newcut.editor.core.model.SubtitleItem
import com.newcut.editor.core.model.VideoClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports a [NewcutProject] timeline into an H.264/AAC MP4 file using Media3 Transformer.
 * Supports video + image clips, clip speed, rotation, color adjustments, multi-track timed audio,
 * project aspect ratio scaling, and burned-in timed subtitles.
 */
class VideoExporter(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTransformer: Transformer? = null

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    @OptIn(UnstableApi::class)
    fun startExport(project: NewcutProject, targetShortSide: Int = 1080) {
        if (project.videoClips.isEmpty()) {
            _exportState.value = ExportState.Failed("Add at least one video or photo clip before exporting.")
            return
        }

        mainHandler.post {
            runExportOnMainThread(project, targetShortSide)
        }
    }

    fun cancelExport() {
        mainHandler.post {
            activeTransformer?.cancel()
            activeTransformer = null
            if (_exportState.value is ExportState.Running) {
                _exportState.value = ExportState.Failed("Export cancelled")
            }
        }
    }

    fun resetState() {
        if (_exportState.value !is ExportState.Running) {
            _exportState.value = ExportState.Idle
        }
    }

    @OptIn(UnstableApi::class)
    private fun runExportOnMainThread(project: NewcutProject, targetShortSide: Int) {
        activeTransformer?.cancel()

        val exportsDir = File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "exports"
        ).apply { mkdirs() }

        val safeName = project.name
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .ifBlank { "newcut" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outputFile = File(exportsDir, "${safeName}_$stamp.mp4")

        val videoItems = project.videoClips.map { clip -> buildEditedVideoItem(clip, project.fps) }
        val videoSequence = EditedMediaItemSequence.Builder()
            .addItems(videoItems)
            .build()
        val sequences = mutableListOf(videoSequence)

        val activeAudios = project.audioClips
            .filter { !it.isMuted && it.volume > 0.01f }
            .sortedBy { it.startAtMs }

        if (activeAudios.isNotEmpty()) {
            sequences += buildAudioSequences(activeAudios)
        }

        val (outWidth, outHeight) = computeExportDimensions(
            project.width,
            project.height,
            targetShortSide.coerceIn(360, 2160)
        )

        val globalVideoEffects = buildList<Effect> {
            add(
                Presentation.createForWidthAndHeight(
                    outWidth,
                    outHeight,
                    Presentation.LAYOUT_SCALE_TO_FIT
                )
            )
            if (project.subtitles.isNotEmpty()) {
                val overlays: ImmutableList<TextureOverlay> = ImmutableList.copyOf(
                    project.subtitles.map { createTimedSubtitleOverlay(it) }
                )
                add(OverlayEffect(overlays))
            }
        }

        val composition = Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), globalVideoEffects))
            .build()

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    activeTransformer = null
                    val fileSize = if (outputFile.exists()) outputFile.length() else exportResult.fileSizeBytes
                    _exportState.value = ExportState.Completed(
                        outputPath = outputFile.absolutePath,
                        durationMs = exportResult.durationMs,
                        fileSizeBytes = fileSize
                    )
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    activeTransformer = null
                    _exportState.value = ExportState.Failed(
                        exportException.localizedMessage ?: "Export failed (${exportException.errorCodeName})"
                    )
                }
            })
            .build()

        activeTransformer = transformer
        _exportState.value = ExportState.Running(0, outputFile.absolutePath)

        try {
            transformer.start(composition, outputFile.absolutePath)
            pollProgress(transformer, outputFile.absolutePath)
        } catch (t: Throwable) {
            activeTransformer = null
            _exportState.value = ExportState.Failed(t.localizedMessage ?: "Failed to start export")
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildEditedVideoItem(clip: VideoClip, fps: Int): EditedMediaItem {
        val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(clip.uriString))
        if (clip.isImage) {
            mediaItemBuilder.setImageDurationMs(clip.effectiveDurationMs)
        } else {
            mediaItemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartMs)
                    .setEndPositionMs(clip.trimEndMs)
                    .build()
            )
        }
        val mediaItem = mediaItemBuilder.build()

        val audioProcessors = mutableListOf<AudioProcessor>()
        val videoEffects = mutableListOf<Effect>()

        // Speed effect must be first when combined with other effects
        if (!clip.isImage && kotlin.math.abs(clip.speed - 1.0f) > 0.01f) {
            val speed = clip.speed.coerceIn(0.25f, 4.0f)
            val speedProvider = object : SpeedProvider {
                override fun getSpeed(presentationTimeUs: Long): Float = speed
                override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
            }
            val speedPair = Effects.createExperimentalSpeedChangingEffect(speedProvider)
            audioProcessors += speedPair.first
            videoEffects += speedPair.second
        }

        if (!clip.isImage && !clip.isMuted && kotlin.math.abs(clip.volume - 1.0f) > 0.01f) {
            audioProcessors += VolumeAudioProcessor(clip.volume)
        }

        if (clip.rotationDegrees != 0) {
            videoEffects += ScaleAndRotateTransformation.Builder()
                .setRotationDegrees(-clip.rotationDegrees.toFloat())
                .build()
        }
        if (kotlin.math.abs(clip.brightness) > 0.01f) {
            videoEffects += Brightness(clip.brightness.coerceIn(-0.8f, 0.8f))
        }
        if (kotlin.math.abs(clip.contrast) > 0.01f) {
            videoEffects += Contrast(clip.contrast.coerceIn(-0.8f, 0.8f))
        }
        if (kotlin.math.abs(clip.saturation) > 0.5f) {
            videoEffects += HslAdjustment.Builder()
                .adjustSaturation(clip.saturation.coerceIn(-100f, 100f))
                .build()
        }

        val itemBuilder = EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(clip.isImage || clip.isMuted || clip.volume <= 0.01f)
            .setEffects(Effects(audioProcessors, videoEffects))

        if (clip.isImage) {
            itemBuilder.setFrameRate(fps.coerceIn(15, 60))
            itemBuilder.setDurationUs(clip.effectiveDurationMs * 1000L)
        }

        return itemBuilder.build()
    }

    /**
     * Packs sorted audio clips into non-overlapping [EditedMediaItemSequence] lanes with gaps
     * so startAtMs offsets are respected accurately.
     */
    @OptIn(UnstableApi::class)
    private fun buildAudioSequences(sortedAudios: List<AudioClip>): List<EditedMediaItemSequence> {
        val lanes = mutableListOf<MutableList<AudioClip>>()
        val laneEnds = mutableListOf<Long>()

        for (audio in sortedAudios) {
            val placedIdx = laneEnds.indexOfFirst { endMs -> endMs <= audio.startAtMs }
            if (placedIdx >= 0) {
                lanes[placedIdx].add(audio)
                laneEnds[placedIdx] = audio.startAtMs + audio.effectiveDurationMs
            } else {
                lanes.add(mutableListOf(audio))
                laneEnds.add(audio.startAtMs + audio.effectiveDurationMs)
            }
        }

        return lanes.map { laneClips ->
            val seqBuilder = EditedMediaItemSequence.Builder()
            var cursorMs = 0L
            for (audio in laneClips) {
                val gapMs = (audio.startAtMs - cursorMs).coerceAtLeast(0L)
                if (gapMs > 0L) {
                    seqBuilder.addGap(gapMs * 1000L)
                }
                val mediaItem = MediaItem.Builder()
                    .setUri(Uri.parse(audio.uriString))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(audio.trimStartMs)
                            .setEndPositionMs(audio.trimEndMs)
                            .build()
                    )
                    .build()

                val audioProcessors = if (kotlin.math.abs(audio.volume - 1.0f) > 0.01f) {
                    listOf<AudioProcessor>(VolumeAudioProcessor(audio.volume))
                } else {
                    emptyList()
                }

                val editedAudio = EditedMediaItem.Builder(mediaItem)
                    .setRemoveVideo(true)
                    .setEffects(Effects(audioProcessors, emptyList()))
                    .build()
                seqBuilder.addItem(editedAudio)
                cursorMs = audio.startAtMs + audio.effectiveDurationMs
            }
            seqBuilder.build()
        }
    }

    private fun computeExportDimensions(srcW: Int, srcH: Int, shortSide: Int): Pair<Int, Int> {
        val safeW = srcW.coerceAtLeast(360)
        val safeH = srcH.coerceAtLeast(360)
        return if (safeW >= safeH) {
            val h = (shortSide / 2) * 2
            val w = (((h.toFloat() * safeW / safeH).toInt()) / 2) * 2
            w.coerceAtLeast(360) to h.coerceAtLeast(360)
        } else {
            val w = (shortSide / 2) * 2
            val h = (((w.toFloat() * safeH / safeW).toInt()) / 2) * 2
            w.coerceAtLeast(360) to h.coerceAtLeast(360)
        }
    }

    @OptIn(UnstableApi::class)
    private fun pollProgress(transformer: Transformer, outputPath: String) {
        val progressHolder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                if (activeTransformer !== transformer) return
                when (transformer.getProgress(progressHolder)) {
                    Transformer.PROGRESS_STATE_AVAILABLE -> {
                        _exportState.value = ExportState.Running(
                            progressPercent = progressHolder.progress.coerceIn(0, 100),
                            outputPath = outputPath
                        )
                        mainHandler.postDelayed(this, 300L)
                    }
                    Transformer.PROGRESS_STATE_WAITING_FOR_AVAILABILITY -> {
                        mainHandler.postDelayed(this, 300L)
                    }
                    Transformer.PROGRESS_STATE_UNAVAILABLE,
                    Transformer.PROGRESS_STATE_NOT_STARTED -> Unit
                }
            }
        }
        mainHandler.postDelayed(runnable, 300L)
    }

    @OptIn(UnstableApi::class)
    private fun createTimedSubtitleOverlay(sub: SubtitleItem): TextOverlay {
        // Convert [0..1] top-to-bottom Y percentage to Media3 NDC [-1..1] where +1 is top, -1 is bottom.
        val ndcY = (1f - (sub.positionYPercent * 2f)).coerceIn(-0.9f, 0.9f)
        val visibleSettings = StaticOverlaySettings.Builder()
            .setOverlayFrameAnchor(0f, 0f)
            .setBackgroundFrameAnchor(0f, ndcY)
            .setAlphaScale(1f)
            .build()
        val hiddenSettings = StaticOverlaySettings.Builder()
            .setAlphaScale(0f)
            .build()

        val startUs = sub.startMs * 1000L
        val endUs = sub.endMs * 1000L
        val textColor = runCatching { Color.parseColor(sub.colorHex) }.getOrDefault(Color.WHITE)

        val styledText = SpannableString(sub.text).apply {
            setSpan(ForegroundColorSpan(textColor), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(RelativeSizeSpan((sub.fontSizeSp / 18f).coerceIn(0.6f, 2.5f)), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (sub.hasBackground) {
                setSpan(BackgroundColorSpan(Color.argb(175, 0, 0, 0)), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        return object : TextOverlay() {
            override fun getText(presentationTimeUs: Long): SpannableString {
                return if (presentationTimeUs in startUs..endUs) styledText else SpannableString("")
            }

            override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                return if (presentationTimeUs in startUs..endUs) visibleSettings else hiddenSettings
            }
        }
    }
}
