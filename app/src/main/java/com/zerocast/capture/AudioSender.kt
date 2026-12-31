package com.zerocast.capture

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer

/** Sends the phone's playback audio as raw PCM (48 kHz, stereo, s16le) in 5 ms datagrams. */
class AudioSender(
    private val projection: MediaProjection,
    private val host: String,
    private val port: Int,
) : Thread("zerocast-audio") {
    @Volatile private var running = true

    /** Volume heard on the computer, 0 to 100. */
    @Volatile var volume = 100

    fun shutdown() {
        running = false
    }

    // MainActivity asks for RECORD_AUDIO; without it this thread just logs and ends.
    @SuppressLint("MissingPermission")
    override fun run() {
        var record: AudioRecord? = null
        try {
            val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48_000)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build()
            val minimum = AudioRecord.getMinBufferSize(
                48_000, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT,
            )
            val recorder = AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(capture)
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(minimum, CHUNK * 4))
                .build()
            record = recorder
            recorder.startRecording()
            DatagramSocket().use { socket ->
                socket.trafficClass = 0xC0 // Wi-Fi voice priority
                val address = InetAddress.getByName(host)
                val pcm = ByteArray(CHUNK)
                val packet = ByteArray(HEADER_SIZE + CHUNK)
                var sequence = 0
                while (running) {
                    val read = recorder.read(pcm, 0, CHUNK)
                    if (read < 0) error("AudioRecord.read devolvió $read")
                    if (read == 0) continue
                    applyVolume(pcm, read, volume)
                    ByteBuffer.wrap(packet)
                        .put("ZCST".toByteArray(Charsets.US_ASCII))
                        .put(1.toByte()) // version
                        .put(2.toByte()) // channel: audio
                        .putShort(1) // flags: PCM s16le
                        .putInt(sequence++)
                        .putShort(0)
                        .putShort(1)
                        .put(pcm, 0, read)
                    runCatching {
                        socket.send(DatagramPacket(packet, HEADER_SIZE + read, address, port))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("ZeroCast", "audio failed", e)
        } finally {
            record?.release()
        }
    }

    private fun applyVolume(pcm: ByteArray, length: Int, percent: Int) {
        if (percent >= 100) return
        for (i in 0 until length - 1 step 2) {
            val sample = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
            val scaled = sample * percent / 100
            pcm[i] = scaled.toByte()
            pcm[i + 1] = (scaled shr 8).toByte()
        }
    }

    private companion object {
        const val HEADER_SIZE = 16
        const val CHUNK = 960 // 5 ms
    }
}
