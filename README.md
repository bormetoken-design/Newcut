<p align="center">
  <img src="assets/newcut_logo.png" width="128" alt="Newcut Logo" />
</p>

# Newcut

**Newcut** is an offline-first Android video editor (Kotlin + Jetpack Compose + Media3 `1.6.1`) built for human editors first, with an embedded **MCP (Model Context Protocol) Server** ready for AI assistants to collaborate on timelines later.

## Features

1. **Human Editor UI (`ui/`)**
   - Dark studio workspace built with Jetpack Compose & Material 3
   - Aspect-ratio-aware preview stage (`16:9`, `9:16`, `1:1`, `4:5`) with `Media3 ExoPlayer` & real-time styled subtitle rendering
   - Zoomable (`0.5x–3.0x`) multi-track timeline with clickable Time Ruler, live video/photo thumbnails, Video/Audio/Subtitle tracks, and playhead scrubber
   - **Video & Photo Clips:** add video or still photos, trim range, split at playhead, reorder, duplicate, speed (`0.5x–2.0x`), rotate `90°`, brightness/contrast/saturation adjustments, volume/mute, 50-step Undo/Redo
   - **Audio Track:** timeline start offset nudging (`-0.5s`/`+0.5s`), trim range slider, volume gain (`0%–150%`), mute
   - **Subtitles:** styled cues (color, font size, vertical position, background pill) + `.srt` import & export
   - **Projects & Export:** multi-project manager, project JSON export/import, 720p/1080p H.264/AAC MP4 export via `Media3 Transformer`, and exported MP4 gallery with Share/Delete

2. **Built-in MCP Server (`mcp/`)**
   - `McpHttpServer` (Ktor CIO) inside `McpForegroundService`
   - Disabled by default; toggle ON anytime in the **MCP** dialog inside the app (with live activity log, localhost or LAN bind, and Bearer Token auth)
   - Exposes **27 MCP tools**, `resources` (`newcut://project/current`, `newcut://project/subtitles.srt`), and `prompts` (`format_for_reels_9_16`, `polish_rough_cut`)
   - Bridge script [`scripts/newcut-mcp-bridge.mjs`](scripts/newcut-mcp-bridge.mjs) connects any `stdio`-based MCP client (Antigravity / Claude Desktop) to Newcut's HTTP endpoint

## Build APK via GitHub Actions

This repository builds strictly on GitHub Actions via [`.github/workflows/build.yml`](.github/workflows/build.yml) (no local Android SDK build needed):

1. Push this directory to GitHub (`main` or `master` branch).
2. Open the **Actions** tab on GitHub (or run **Build Newcut Android APK** manually).
3. Download `app-debug.apk` from the **Newcut-debug-apk** workflow artifact.

## Connecting AI via MCP Later

1. Open Newcut on Android, tap **MCP** in the top bar, and turn **Enable MCP Server** ON.
2. Copy the **Endpoint URL** and **Bearer Token**.
3. Configure your MCP client to run the zero-dependency Node bridge:

```json
{
  "mcpServers": {
    "newcut": {
      "command": "node",
      "args": ["/path/to/Newcut/scripts/newcut-mcp-bridge.mjs"],
      "env": {
        "NEWCUT_URL": "http://127.0.0.1:8765/mcp",
        "NEWCUT_TOKEN": "nc_your_token_here"
      }
    }
  }
}
```
