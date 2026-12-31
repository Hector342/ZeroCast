package com.zerocast.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.Service
import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder

/** Lifecycle scaffold. MediaCodec, VirtualDisplay, audio and UDP are the next milestone. */
class CastService : Service() {
    companion object {
        const val ACTION_START = "com.zerocast.action.START"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_HOST = "host"
        const val EXTRA_PORT = "port"
        private const val CHANNEL_ID = "zerocast_capture"
    }
    private var projection: MediaProjection? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "ZeroCast capture", android.app.NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) { stopSelf(); return START_NOT_STICKY }
        startForeground(41, Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("ZeroCast")
            .setContentText("Servicio de captura preparado")
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setOngoing(true).build())
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val data = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        else intent.getParcelableExtra(EXTRA_RESULT_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(code, data)
        // TODO: callback + VirtualDisplay + MediaCodec surface + UDP sender.
        return START_NOT_STICKY
    }

    override fun onDestroy() { projection?.stop(); projection = null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}
