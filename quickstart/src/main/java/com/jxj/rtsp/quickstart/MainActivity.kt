package com.jxj.rtsp.quickstart

import android.net.Uri
import android.os.Bundle
import android.view.SurfaceView
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.jxj.ffmpegrtsp.lib.api.NetworkOptions
import com.jxj.ffmpegrtsp.lib.api.StreamConfig
import com.jxj.ffmpegrtsp.lib.api.StreamPlayer
import com.jxj.ffmpegrtsp.lib.api.VideoOptions
import java.io.IOException

class MainActivity : AppCompatActivity() {
    private lateinit var video: SurfaceView
    private lateinit var status: TextView
    private lateinit var sampleButton: Button
    private var player: StreamPlayer? = null
    private var sample: OfflineSample? = null
    private var aspect = 16f / 9

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        status = findViewById(R.id.status)
        video = findViewById(R.id.video)
        findViewById<FrameLayout>(R.id.stage).addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            fitVideo()
        }
        val address = findViewById<EditText>(R.id.url)
        val play = findViewById<Button>(R.id.play)
        play.setOnClickListener {
            val url = address.text.toString().trim()
            val uri = Uri.parse(url)
            if (uri.scheme !in listOf("rtsp", "rtmp", "srt", "http", "https") || uri.host.isNullOrBlank()) {
                address.error = getString(R.string.invalid)
            } else {
                startVideo(url)
            }
        }
        address.setOnEditorActionListener { _, action, _ ->
            action == EditorInfo.IME_ACTION_GO && play.performClick()
        }
        findViewById<Button>(R.id.stop).setOnClickListener {
            releasePlayer()
            status.setText(R.string.stopped)
        }
        sampleButton = findViewById(R.id.sample)
        sampleButton.setOnClickListener { startVideo(null) }
    }

    private fun fitVideo() {
        val maxWidth = (video.parent as FrameLayout).width
        if (maxWidth == 0) return
        val maxHeight = resources.displayMetrics.heightPixels * 0.45f
        val width = minOf(maxWidth, (maxHeight * aspect).toInt())
        val height = (width / aspect).toInt()
        if (width != video.width || height != video.height) {
            video.layoutParams = FrameLayout.LayoutParams(width, height, android.view.Gravity.CENTER)
        }
    }

    private fun startVideo(url: String?) {
        releasePlayer()
        status.setText(R.string.loading)
        try {
            val current = if (url != null) {
                val config = StreamConfig.Builder(url).preRecordEnabled(false).build()
                StreamPlayer.playWithConfig(this, video, config)
            } else {
                // Keep the sample running on repeated taps.
                sampleButton.isEnabled = false
                val local = OfflineSample().also { sample = it }
                val config = StreamConfig.Builder(local.inputUrl)
                    .preRecordEnabled(false)
                    // A single IDR arrives as a burst of ~30 UDP packets over loopback.
                    .network(NetworkOptions.builder().socketBufferBytes(256 * 1024).build())
                    .video(VideoOptions.software(StreamConfig.SoftwareRenderMode.OPENGL))
                    .build()
                StreamPlayer.playWithConfig(this, video, config)
            }
            player = current
            // An earlier stream may still have callbacks queued on the UI thread.
            fun show(message: String) = runOnUiThread {
                if (player === current) status.text = message
            }
            current.setOnPlaybackStarted { info ->
                runOnUiThread {
                    if (player === current && info != null && info.width > 0 && info.height > 0) {
                        aspect = info.width.toFloat() / info.height
                        fitVideo()
                    }
                    show(getString(R.string.playing))
                }
            }.setOnPlaybackStopped { show(getString(R.string.stopped)) }
                .setOnError { code, _ ->
                    runOnUiThread {
                        if (player === current) {
                            if (sample != null) releasePlayer()
                            status.text = getString(R.string.failure, code)
                        }
                    }
                }
            sample?.play(assets, current) { finished ->
                runOnUiThread {
                    if (player === current) {
                        releasePlayer()
                        status.text = if (finished) getString(R.string.stopped)
                            else getString(R.string.failure, "RTP")
                    }
                }
            }
        } catch (e: IOException) {
            releasePlayer()
            status.text = getString(R.string.failure, "RTP")
        } catch (e: RuntimeException) {
            releasePlayer()
            status.text = getString(R.string.failure, e.javaClass.simpleName)
        }
    }

    private fun releasePlayer() {
        val previous = player
        player = null
        previous?.release()
        sample?.close()
        sample = null
        sampleButton.isEnabled = true
    }

    override fun onStop() {
        if (sample != null) {
            releasePlayer()
            status.setText(R.string.stopped)
        }
        super.onStop()
    }

    override fun onDestroy() {
        player = null // LifecycleOwner releases network playback.
        super.onDestroy()
    }
}
