package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CreatorRepository
import com.example.data.GeminiAiRepository
import com.example.data.MetaGraphClient
import com.example.data.NetworkMonitor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AutoPilotRuntimeState(
    val isRunning: Boolean = false,
    val isOnline: Boolean = true,
    val statusText: String = "Auto-Pilot Idle",
    val lastSyncMillis: Long = 0L
)

class AutoPilotForegroundService : Service() {

    companion object {
        private const val TAG = "AutoPilotService"
        private const val CHANNEL_ID = "replyflow_autopilot_channel"
        private const val NOTIFICATION_ID = 2026
        private const val POLL_INTERVAL_MS = 60_000L

        const val ACTION_START = "com.example.action.START_AUTOPILOT"
        const val ACTION_STOP = "com.example.action.STOP_AUTOPILOT"

        private val _runtimeState = MutableStateFlow(AutoPilotRuntimeState())
        val runtimeState: StateFlow<AutoPilotRuntimeState> = _runtimeState.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, AutoPilotForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AutoPilotForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAutoPilot()
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        startForeground(
            NOTIFICATION_ID,
            buildNotification("ReplyFlow AI • 24/7 Auto-Pilot Active")
        )
        startLoopIfNeeded()
        return START_STICKY
    }

    private fun startLoopIfNeeded() {
        if (loopJob?.isActive == true) return
        _runtimeState.value = _runtimeState.value.copy(
            isRunning = true,
            statusText = "Starting 24/7 Auto-Pilot..."
        )

        loopJob = serviceScope.launch {
            val dbId = applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            val repo = CreatorRepository(db)
            val engine = AutoPilotEngine(
                context = applicationContext,
                repository = repo,
                aiRepository = GeminiAiRepository(),
                metaClient = MetaGraphClient()
            )

            while (isActive) {
                val uid = Firebase.auth.currentUser?.uid
                val online = NetworkMonitor.isOnline(applicationContext)

                if (uid.isNullOrBlank()) {
                    val msg = "Waiting for Google Sign-In..."
                    updateNotification(msg)
                    _runtimeState.value = AutoPilotRuntimeState(
                        isRunning = true,
                        isOnline = online,
                        statusText = msg,
                        lastSyncMillis = System.currentTimeMillis()
                    )
                } else if (!online) {
                    val msg = "Offline • Waiting for internet connection..."
                    updateNotification(msg)
                    _runtimeState.value = AutoPilotRuntimeState(
                        isRunning = true,
                        isOnline = false,
                        statusText = msg,
                        lastSyncMillis = System.currentTimeMillis()
                    )
                } else {
                    try {
                        val summary = engine.runFullCycle(userId = uid)
                        updateNotification(summary.message)
                        _runtimeState.value = AutoPilotRuntimeState(
                            isRunning = true,
                            isOnline = summary.online,
                            statusText = summary.message,
                            lastSyncMillis = System.currentTimeMillis()
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Cycle failed", e)
                        val errMsg = e.localizedMessage ?: "Sync error, retrying..."
                        updateNotification(errMsg)
                        _runtimeState.value = AutoPilotRuntimeState(
                            isRunning = true,
                            isOnline = online,
                            statusText = errMsg,
                            lastSyncMillis = System.currentTimeMillis()
                        )
                    }
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopAutoPilot() {
        loopJob?.cancel()
        loopJob = null
        _runtimeState.value = AutoPilotRuntimeState(
            isRunning = false,
            isOnline = NetworkMonitor.isOnline(applicationContext),
            statusText = "Auto-Pilot Stopped by user"
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ReplyFlow 24/7 Auto-Pilot",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps comment auto-reply and daily scheduled video posting active."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AutoPilotForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ReplyFlow AI • 24/7 Auto-Pilot")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
