package com.jxj.ffmpegrtspplayer

import android.os.Bundle
import android.util.Log
import android.view.SurfaceView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.jxj.ffmpegrtsp.lib.api.StreamConfig
import com.jxj.ffmpegrtsp.lib.api.StreamPlayer
import com.jxj.ffmpegrtsp.lib.api.VideoOptions
import com.jxj.ffmpegrtsp.lib.yuv.LatestYuvFrameSource
import com.jxj.ffmpegrtsp.lib.yuv.YUVPixelFormat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class YUVTestActivity : BaseInsetsActivity() {
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val saveNext = AtomicBoolean()
    private var player: StreamPlayer? = null

    @Volatile
    private var source: LatestYuvFrameSource? = null

    private var polling: ScheduledFuture<*>? = null
    private lateinit var status: TextView
    private lateinit var surface: SurfaceView
    private lateinit var url: EditText
    private lateinit var fps: EditText
    private lateinit var width: EditText
    private lateinit var height: EditText
    private lateinit var format: Spinner
    private var count = 0L
    private var lastUiNs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(content)
        setContentView(scroll)
        applyEdgeToEdge(scroll, top = true, bottom = true)

        val title = TextView(this).apply {
            text = "YUV 主动取帧：硬解 OpenGL\n后台获取只读 lease，处理/保存完成后释放。停止取帧后需求自动过期。配置在开始时生效。"
        }
        content.addView(title)
        url = field(content, "RTSP 地址", "")
        format = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@YUVTestActivity,
                android.R.layout.simple_spinner_dropdown_item,
                arrayOf("NV21", "NV12", "YUV420P")
            )
        }
        content.addView(format)
        fps = field(content, "最大 FPS，0 不限", "10")
        width = field(content, "输出宽，0 原尺寸", "1920")
        height = field(content, "输出高，0 原尺寸", "1080")
        surface = SurfaceView(this)
        content.addView(surface, LinearLayout.LayoutParams(-1, 600))
        button(content, "开始播放并取帧", ::start)
        button(content, "保存下一帧") {
            if (source != null) saveNext.set(true)
        }
        button(content, "停止", ::stop)
        status = TextView(this).apply {
            setTextIsSelectable(true)
        }
        content.addView(status)
    }

    private fun field(parent: LinearLayout, hint: String, value: String): EditText {
        val field = EditText(this).apply {
            this.hint = hint
            setText(value)
        }
        parent.addView(field)
        return field
    }

    private fun button(parent: LinearLayout, title: String, action: () -> Unit) {
        val button = Button(this).apply {
            text = title
            setOnClickListener { action() }
        }
        parent.addView(button)
    }

    private fun start() {
        stop()
        try {
            val address = url.text.toString().trim()
            require(address.isNotEmpty()) { "请输入 RTSP 地址" }
            val maxFps = fps.text.toString().toInt()
            val w = width.text.toString().toInt()
            val h = height.text.toString().toInt()
            val config = StreamConfig.Builder(address)
                .video(VideoOptions.hardware(StreamConfig.HardwareRenderMode.OPENGL_TEXTURE))
                .latencyMode(StreamConfig.LatencyMode.ULTRA_LOW_LATENCY)
                .build()
            val startedPlayer = StreamPlayer.playWithConfig(this, surface, config)
            player = startedPlayer
            val opened = startedPlayer.openLatestYuvSource()
                ?: throw IllegalStateException("YUV Source 打开失败")
            source = opened
            opened.setOutputFormat(YUVPixelFormat.valueOf(format.selectedItem as String))
            opened.setOutputSize(w, h)
            opened.setMaxFps(maxFps)
            count = 0
            lastUiNs = 0
            polling = worker.scheduleWithFixedDelay({ poll(opened) }, 0, 25, TimeUnit.MILLISECONDS)
            status.text = "等待首帧…"
        } catch (e: Exception) {
            stop()
            status.text = "启动失败：${e.message}"
        }
    }

    private fun poll(opened: LatestYuvFrameSource) {
        if (source !== opened) return
        try {
            val frame = opened.acquireLatest() ?: return
            frame.use {
                if (source !== opened) return
                count++
                if (saveNext.getAndSet(false)) {
                    val dir = getExternalFilesDir("yuv")
                    if (dir == null || (!dir.isDirectory && !dir.mkdirs())) {
                        throw IOException("无法创建保存目录")
                    }
                    val file = File(
                        dir,
                        "pull-${System.currentTimeMillis()}-${frame.width}x${frame.height}-${frame.format}.yuv"
                    )
                    FileOutputStream(file).use { out ->
                        for (plane in arrayOf(frame.yBuffer, frame.uBuffer, frame.vBuffer)) {
                            if (plane == null) continue
                            val bytes = plane.duplicate()
                            while (bytes.hasRemaining()) out.channel.write(bytes)
                        }
                    }
                    Log.i("YUVTestActivity", "保存成功：${file.absolutePath} bytes=${file.length()}")
                    runOnUiThread {
                        Toast.makeText(this, file.absolutePath, Toast.LENGTH_LONG).show()
                    }
                }
                val now = System.nanoTime()
                if (now - lastUiNs >= 500_000_000L) {
                    lastUiNs = now
                    val message = "已取得 $count 帧，${frame.width}×${frame.height} ${frame.format}" +
                        "\nstride=${frame.yStride}/${frame.uvStride} frameIndex=${frame.frameIndex}"
                    runOnUiThread {
                        if (source === opened) status.text = message
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("YUVTestActivity", "取帧/保存失败", e)
            runOnUiThread {
                if (source === opened) status.text = e.toString()
            }
        }
    }

    private fun stop() {
        polling?.cancel(false)
        polling = null
        val old = source
        source = null
        old?.close()
        saveNext.set(false)
        player?.release()
        player = null
    }

    override fun onDestroy() {
        stop()
        worker.shutdown()
        super.onDestroy()
    }
}
