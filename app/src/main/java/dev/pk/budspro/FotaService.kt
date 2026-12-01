package dev.pk.budspro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Temporary silent connected-device foreground service that protects an active FOTA firmware
 * flash from OS background suspension while progress is displayed inside the app.
 */
class FotaService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var updates: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Buds.init(this)
        val initialFota = Buds.fotaState.value

        // startForeground is mandatory after startForegroundService, even if we stop right away.
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } catch (e: Exception) {
            Log.w(TAG, "startForeground failed: $e")
            stopSelf()
            return START_NOT_STICKY
        }

        if (initialFota !is FotaState.Transferring) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (updates == null) {
            updates = scope.launch {
                Buds.fotaState.collect { fota ->
                    if (fota !is FotaState.Transferring) stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        updates?.cancel()
        updates = null
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_touch_lock)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(getString(R.string.notif_fota_title))
            .setContentText(getString(R.string.notif_fota_text))
            .build()
    }

    companion object {
        private const val TAG = "FotaService"
        private const val CHANNEL_ID = "fota"
        private const val NOTIFICATION_ID = 1

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_fota),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) }
            nm.createNotificationChannel(channel)
        }

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, FotaService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "start failed: $e")
            }
        }
    }
}
