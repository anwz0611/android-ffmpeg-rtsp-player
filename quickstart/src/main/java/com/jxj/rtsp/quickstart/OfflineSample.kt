package com.jxj.rtsp.quickstart

import android.content.res.AssetManager
import android.os.SystemClock
import com.jxj.ffmpegrtsp.lib.api.RtpPushConfig
import com.jxj.ffmpegrtsp.lib.api.RtpPushSource
import com.jxj.ffmpegrtsp.lib.api.StreamPlayer
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import kotlin.concurrent.thread

/** Replays a silent H.264 stream over loopback. No camera or network service required. */
internal class OfflineSample : Closeable {
    private val source = RtpPushSource.open(
        // Copy the sample's SPS and PPS into SDP so the decoder can start at the first IDR.
        RtpPushConfig.h264().payloadType(96)
            .formatParameters("packetization-mode=1;sprop-parameter-sets=Z01AH9kA8BF+4QAAAwABAAADADwPGDJI,aOvB8sg=")
            .build()
    )
    val inputUrl: String get() = source.inputUrl
    private var sender: Thread? = null

    fun play(assets: AssetManager, player: StreamPlayer, done: (Boolean) -> Unit) {
        sender = thread(name = "sample-rtp") {
            try {
                if (!source.awaitReceiverReady(player, 5000)) {
                    if (!source.isClosed) done(false)
                    return@thread
                }
                // Each record is a big-endian uint16 length and a complete RTP packet.
                // The sample has one marker per frame at 30 fps. A zero length ends it.
                DataInputStream(assets.open("preview.rtp").buffered()).use { input ->
                    val packet = ByteArray(1500)
                    val start = SystemClock.elapsedRealtime()
                    var frames = 0
                    while (!source.isClosed) {
                        val size = input.readUnsignedShort()
                        if (size == 0) break
                        if (size !in 12..packet.size) throw IOException("Invalid sample packet")
                        input.readFully(packet, 0, size)
                        source.pushPacket(packet, 0, size)
                        if (packet[1].toInt() and 0x80 != 0) {
                            frames++
                            val wait = start + frames * 1000L / 30 - SystemClock.elapsedRealtime()
                            if (wait > 0) Thread.sleep(wait)
                        }
                    }
                }
                if (!source.isClosed) done(true)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e: IOException) {
                if (!source.isClosed) done(false)
            }
        }
    }

    override fun close() {
        sender?.interrupt()
        source.close()
    }
}
