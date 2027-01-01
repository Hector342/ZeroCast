package com.zerocast.capture

import android.media.MediaCodec
import android.os.Process
import android.util.Log
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import kotlin.math.min

/** Drains the H.264 encoder and sends each access unit as ZeroCast v1 datagrams. */
class VideoSender(
    private val codec: MediaCodec,
    private val host: String,
    private val port: Int,
    private val onError: (String) -> Unit,
) : Thread("zerocast-sender") {
    @Volatile private var running = true
    private val packet = ByteArray(HEADER_SIZE + MAX_PAYLOAD)
    private var frameId = 0
    private var config = ByteArray(0)

    fun shutdown() {
        running = false
    }

    override fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
        try {
            DatagramSocket().use { socket ->
                socket.trafficClass = 0xA0 // Wi-Fi video priority
                val address = InetAddress.getByName(host)
                val info = MediaCodec.BufferInfo()
                while (running) {
                    val index = codec.dequeueOutputBuffer(info, 10_000)
                    if (index < 0) continue
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val data = ByteArray(info.size)
                        buffer.get(data)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            config = data
                        } else {
                            val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                            // SPS/PPS go with every key frame so the receiver can join late.
                            send(socket, address, if (key && !startsWithSps(data)) config + data else data)
                        }
                    }
                    codec.releaseOutputBuffer(index, false)
                }
            }
        } catch (e: Exception) {
            if (running) {
                Log.e(TAG, "sender failed", e)
                onError(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun send(socket: DatagramSocket, address: InetAddress, frame: ByteArray) {
        val count = (frame.size + MAX_PAYLOAD - 1) / MAX_PAYLOAD
        if (count > 0xFFFF) return
        for (i in 0 until count) {
            // Spread large key frames a little so Wi-Fi buffers do not overflow.
            if (i > 0 && i % 16 == 0) sleep(1)
            val offset = i * MAX_PAYLOAD
            val length = min(MAX_PAYLOAD, frame.size - offset)
            ByteBuffer.wrap(packet)
                .put(MAGIC)
                .put(1.toByte()) // version
                .put(1.toByte()) // channel: video
                .putShort(0)
                .putInt(frameId)
                .putShort(i.toShort())
                .putShort(count.toShort())
                .put(frame, offset, length)
            try {
                socket.send(DatagramPacket(packet, HEADER_SIZE + length, address, port))
            } catch (e: IOException) {
                Log.w(TAG, "frame dropped: ${e.message}")
                break
            }
        }
        frameId++
    }

    private fun startsWithSps(data: ByteArray): Boolean {
        val start = data.indexOfFirst { it != 0.toByte() }
        return start >= 2 && data[start] == 1.toByte() &&
            start + 1 < data.size && data[start + 1].toInt() and 0x1F == 7
    }

    private companion object {
        const val TAG = "ZeroCast"
        const val HEADER_SIZE = 16
        const val MAX_PAYLOAD = 1200
        val MAGIC = "ZCST".toByteArray(Charsets.US_ASCII)
    }
}
