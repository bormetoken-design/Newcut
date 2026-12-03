package com.newcut.editor.mcp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.newcut.editor.NewcutApplication
import com.newcut.editor.R

/**
 * Keeps Newcut's local MCP HTTP server alive in the background so external AI agents
 * can edit timelines while the user switches apps.
 */
class McpForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val app = application as NewcutApplication
        val notification = buildNotification(app.container.mcpState.value)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        app.container.ensureMcpServerStarted()
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val app = application as NewcutApplication
        app.container.stopMcpServerInternal()
        stopSelf()
    }

    override fun onDestroy() {
        val app = application as NewcutApplication
        app.container.stopMcpServerInternal()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.mcp_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.mcp_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(state: McpServerUiState): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Newcut MCP Server Active")
            .setContentText("Listening on ${state.endpointUrl}")
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "newcut_mcp_server"
        private const val NOTIFICATION_ID = 4011
        private const val ACTION_STOP = "com.newcut.editor.mcp.STOP"

        fun start(context: Context) {
            val intent = Intent(context, McpForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, McpForegroundService::class.java))
        }
    }
}
