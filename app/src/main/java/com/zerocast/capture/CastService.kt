package com.zerocast.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Surface
import android.widget.Toast
import com.zerocast.Quality
import com.zerocast.Settings
import kotlin.math.max
import kotlin.math.roundToInt

/** Captures the screen, encodes it as H.264 and streams it over UDP. */
class CastService : Service() {
    companion object {
        const val ACTION_START = "com.zerocast.action.START"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_HOST = "host"
        const val EXTRA_PORT = "port"
        private const val CHANNEL_ID = "zerocast_capture"

        /** Read by the screen to show whether a transmission is active. */
        @Volatile var running = false
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var sender: VideoSender? = null
    private var audio: AudioSender? = null
    private var target: Pair<String, Int>? = null
    private var currentConfig: Pair<Pair<Int, Int>, Quality>? = null

    private val preferences by lazy { getSharedPreferences(Settings.FILE, MODE_PRIVATE) }
    private val quality get() = Quality.from(preferences.getString(Settings.QUALITY, null))
    /** Slider value, optionally scaled by the phone's media volume. */
    private val volume: Int
        get() {
            val slider = preferences.getInt(Settings.VOLUME, 100)
            if (!preferences.getBoolean(Settings.PHONE_BUTTONS, false)) return slider
            val manager = getSystemService(AudioManager::class.java)
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            return slider * manager.getStreamVolume(AudioManager.STREAM_MUSIC) / max
        }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            audio?.volume = volume
        }
    }

    // Kept in a field: SharedPreferences only holds a weak reference to its listeners.
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Settings.VOLUME || key == Settings.PHONE_BUTTONS) audio?.volume = volume
        if (key == Settings.QUALITY) resizeIfNeeded()
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) resizeIfNeeded()
        }
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "ZeroCast capture", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(
            41,
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("ZeroCast")
                .setContentText("Transmitiendo la pantalla")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setOngoing(true)
                .build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
        release()
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        else intent.getParcelableExtra(EXTRA_RESULT_DATA)
        val host = intent.getStringExtra(EXTRA_HOST)
        if (data == null || host.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startCast(code, data, host, intent.getIntExtra(EXTRA_PORT, 5000))
        } catch (e: Exception) {
            fail(e.message ?: e.javaClass.simpleName, e)
        }
        return START_NOT_STICKY
    }

    private fun startCast(code: Int, data: Intent, host: String, port: Int) {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val activeProjection = manager.getMediaProjection(code, data)
            ?: error("Android no entregó el permiso de captura")
        projection = activeProjection
        // Required on Android 14+ before creating the virtual display.
        activeProjection.registerCallback(projectionCallback, main)

        target = host to port
        val selected = quality
        val size = captureSize(selected)
        val input = startEncoder(size.first, size.second, selected)
        display = activeProjection.createVirtualDisplay(
            "ZeroCast", size.first, size.second, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, input, null, null,
        )
        currentConfig = size to selected
        startVideoSender()
        audio = AudioSender(activeProjection, host, port).also {
            it.volume = volume
            it.start()
        }
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        // Sent by Android whenever a volume button or slider changes the level.
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volumeReceiver, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(volumeReceiver, filter)
        running = true
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, main)
    }

    /** Current screen size in its present orientation, limited to MAX_SIDE. */
    @Suppress("DEPRECATION")
    private fun captureSize(selected: Quality): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            .getRealMetrics(metrics)
        val scale = minOf(1f, selected.maxSide.toFloat() / max(metrics.widthPixels, metrics.heightPixels))
        val width = (metrics.widthPixels * scale / 16).roundToInt() * 16
        val height = (metrics.heightPixels * scale / 16).roundToInt() * 16
        return width to height
    }

    private fun startEncoder(width: Int, height: Int, selected: Quality): Surface {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, selected.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, selected.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            // 90/120 Hz screens would otherwise feed the encoder faster than selected.
            setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, selected.fps.toFloat())
            // Low-latency hints; encoders ignore the ones they do not support.
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setInteger(MediaFormat.KEY_OPERATING_RATE, selected.fps)
            setInteger(MediaFormat.KEY_LATENCY, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec = encoder
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val input = encoder.createInputSurface()
        surface = input
        encoder.start()
        return input
    }

    private fun startVideoSender() {
        val (host, port) = target ?: return
        val encoder = codec ?: return
        sender = VideoSender(encoder, host, port) { message ->
            main.post { fail(message, null) }
        }.also { it.start() }
    }

    /** Rotation or quality change: restart the encoder, keeping the same capture. */
    private fun resizeIfNeeded() {
        val virtualDisplay = display ?: return
        val selected = quality
        val size = captureSize(selected)
        if (size to selected == currentConfig) return
        try {
            virtualDisplay.surface = null
            stopVideo()
            val input = startEncoder(size.first, size.second, selected)
            virtualDisplay.resize(size.first, size.second, resources.displayMetrics.densityDpi)
            virtualDisplay.surface = input
            currentConfig = size to selected
            startVideoSender()
        } catch (e: Exception) {
            fail(e.message ?: e.javaClass.simpleName, e)
        }
    }

    private fun stopVideo() {
        sender?.let {
            it.shutdown()
            it.join(1000)
        }
        sender = null
        codec?.let {
            runCatching { it.stop() }
            it.release()
        }
        codec = null
        surface?.release()
        surface = null
    }

    private fun fail(message: String, error: Throwable?) {
        Log.e("ZeroCast", message, error)
        Toast.makeText(this, "ZeroCast: $message", Toast.LENGTH_LONG).show()
        stopSelf()
    }

    private fun release() {
        running = false
        runCatching { unregisterReceiver(volumeReceiver) } // not registered before the first start
        preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        audio?.let {
            it.shutdown()
            it.join(1000)
        }
        audio = null
        display?.release()
        display = null
        projection?.let {
            it.unregisterCallback(projectionCallback)
            it.stop()
        }
        projection = null
        stopVideo()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
