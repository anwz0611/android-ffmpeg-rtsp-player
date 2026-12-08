package com.jxj.ffmpegrtspplayer

import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.*
import com.google.android.material.button.MaterialButton
import com.jxj.ffmpegrtsp.ai.vulkan.ncnn.NcnnGpuProvider
import com.jxj.ffmpegrtsp.ai.vulkan.ncnn.NcnnModelConfig
import com.jxj.ffmpegrtsp.lib.api.StreamConfig
import com.jxj.ffmpegrtsp.lib.api.StreamPlayer
import com.jxj.ffmpegrtsp.lib.api.VideoOptions
import com.jxj.ffmpegrtsp.lib.gpu.*
import com.jxj.ffmpegrtspplayer.vulkan.YoloV8
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Public SDK example: Vulkan video, NCNN inference and application-owned detection results. */
class VulkanAiActivity : BaseInsetsActivity() {
    private lateinit var preview: SurfaceView
    private lateinit var overlay: GpuResultOverlay<YoloV8.Result>
    private lateinit var status: TextView
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var url: EditText
    private lateinit var modelPath: EditText
    private lateinit var classes: EditText
    private lateinit var confidence: EditText
    private lateinit var fps: EditText
    private val fields = mutableListOf<EditText>()
    @Volatile private var active: Run? = null
    private var foreground = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < 26) {
            Toast.makeText(this, "Vulkan AI 需要 Android 8.0 或更高版本", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        title = "Vulkan AI 实时识别"
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.app_background))
        }
        val video = FrameLayout(this)
        preview = SurfaceView(this)
        video.addView(preview, FrameLayout.LayoutParams(-1, -1))
        overlay = GpuResultOverlay(this)
        configureOverlay()
        video.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        root.addView(video, LinearLayout.LayoutParams(-1, 0, 1f))
        val actions = LinearLayout(this)
        start = MaterialButton(this).apply { text = "开始识别"; setOnClickListener { begin() } }
        stop = MaterialButton(this).apply { text = "停止识别"; isEnabled = false; setOnClickListener { cancel() } }
        actions.addView(start, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(stop, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)
        status = TextView(this).apply { text = "输入视频地址后开始识别，离开页面自动停止。" }
        root.addView(status)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        fun field(label: String, key: String, default: String): EditText {
            form.addView(TextView(this).apply { text = label })
            return EditText(this).apply {
                isSingleLine = true
                tag = key
                setText(savedInstanceState?.getString(key) ?: default)
                form.addView(this)
                fields.add(this)
            }
        }
        url = field("视频地址", "url", intent.getStringExtra("rtsp_url") ?: "rtsp://192.168.1.10:554/live")
        modelPath = field("模型 JSON 路径（留空使用内置 YOLOv8n）", "model", "")
        classes = field("类别数量", "classes", "80")
        confidence = field("置信度阈值（0～1）", "confidence", "0.25")
        fps = field("识别频率上限（0 表示不限）", "fps", "2")
        form.addView(TextView(this).apply {
            text = "自有模型使用 YOLOv8 raw DFL 输出格式。模型文件放在应用可读取的目录，配置方法见随附的 Vulkan 模型接入文档。"
        })
        root.addView(ScrollView(this).apply { addView(form) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        applyEdgeToEdge(root, top = true, bottom = true)
        preview.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = Unit
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) { cancel() }
        })
    }

    private fun configureOverlay() {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        overlay.setRenderer { canvas, frame, _ ->
            val names = active?.labels ?: emptyList()
            val size = maxOf(12f, (frame.cropRight - frame.cropLeft) / 55f)
            paint.textSize = size
            paint.strokeWidth = maxOf(2f, size / 12)
            for (box in frame.payload.detections) {
                paint.style = Paint.Style.STROKE
                paint.color = Color.GREEN
                canvas.drawRect(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), paint)
                val name = names.getOrNull(box.classId) ?: "#${box.classId}"
                val label = String.format(Locale.getDefault(), "%s %.0f%%", name, box.score * 100)
                val x = box.left.toFloat().coerceIn(frame.cropLeft.toFloat(), maxOf(frame.cropLeft.toFloat(), frame.cropRight - paint.measureText(label)))
                val y = maxOf(frame.cropTop + size, box.top.toFloat())
                paint.style = Paint.Style.FILL
                paint.color = 0xB0000000.toInt()
                canvas.drawRect(x, y - size, x + paint.measureText(label), y + 3, paint)
                paint.color = Color.GREEN
                canvas.drawText(label, x, y, paint)
            }
        }
    }

    private fun begin() {
        if (active != null || !foreground) return
        if (!preview.holder.surface.isValid) { status.text = "请等待视频区域就绪"; return }
        try {
            val address = url.text.toString().trim()
            require(address.isNotEmpty()) { "请输入视频地址" }
            val decoder = YoloV8.Config(classes.text.toString().toInt(), 16, intArrayOf(8, 16, 32),
                confidence.text.toString().toFloat(), 0.45f, 1000, 100, false)
            val schedule = GpuAnalysisSession.Config.builder().maxFps(fps.text.toString().toDouble()).resultTtlMs(2000).build()
            val run = Run(address, modelPath.text.toString().trim(), decoder, schedule)
            active = run
            start.isEnabled = false
            stop.isEnabled = true
            fields.forEach { it.isEnabled = false }
            status.text = "正在连接视频、加载模型…"
            run.worker.start()
        } catch (error: Exception) {
            status.text = "配置错误：${error.message}"
        }
    }

    private fun cancel() {
        active?.let {
            stop.isEnabled = false
            status.text = "正在停止识别…"
            it.cancel()
        }
    }

    private inner class Run(
        private val address: String,
        private val configPath: String,
        private val decoderConfig: YoloV8.Config,
        private val schedule: GpuAnalysisSession.Config
    ) {
        private val cancelled = AtomicBoolean()
        private val resultLock = Any()
        private val playbackError = AtomicReference<String?>()
        @Volatile private var session: GpuProviderSession<NcnnGpuProvider.Options, Long, YoloV8.Result>? = null
        @Volatile var labels: List<String> = emptyList()
            private set
        val worker = Thread({ execute() }, "VulkanAi")

        fun cancel() {
            synchronized(resultLock) { cancelled.set(true); overlay.endSession() }
            session?.close()
            worker.interrupt()
        }

        private fun execute() {
            var player: StreamPlayer? = null
            var source: GpuFrameSource? = null
            var errorText: String? = null
            try {
                val model = if (configPath.isEmpty()) {
                    labels = assets.open("models/vulkan-yolov8n/labels.txt").bufferedReader().use { it.readLines() }
                    require(decoderConfig.classes == labels.size) { "内置模型的类别数量为 ${labels.size}" }
                    NcnnGpuProvider.Options(NcnnGpuProvider.ModelSource.assets(
                        "models/vulkan-yolov8n/yolov8n.ncnn.param", "models/vulkan-yolov8n/yolov8n.ncnn.bin"),
                        "in0", "out0", 320, 320, decoderConfig.outputElements(320, 320), false,
                        floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), NcnnGpuProvider.Preprocessing.letterbox(0x727272))
                } else NcnnModelConfig.read(File(configPath))
                require(model.outputs == decoderConfig.outputElements(model.width, model.height)) { "模型输出与 YOLOv8 解码配置不匹配" }
                if (cancelled.get()) return
                val firstFrame = CountDownLatch(1)
                val config = StreamConfig.Builder(address).video(VideoOptions.hardware(StreamConfig.HardwareRenderMode.VULKAN)).build()
                val current = StreamPlayer.prepare(preview, config)
                player = current
                current.setOnPlaybackStarted { firstFrame.countDown() }.setOnError { code, message ->
                    playbackError.compareAndSet(null, "$code / $message")
                    firstFrame.countDown()
                    session?.close()
                }
                current.play()
                check(firstFrame.await(20, TimeUnit.SECONDS)) { "视频连接超时" }
                playbackError.get()?.let { throw IllegalStateException(it) }
                if (cancelled.get()) return
                val observer = current.openGpuFrameSource()
                source = observer
                val provider = NcnnGpuProvider<YoloV8.Result>(current, assets) { _, _ ->
                    val decoder = YoloV8(decoderConfig)
                    NcnnGpuProvider.Postprocessor { output -> decoder.decode(output.values, output.shape(), output.transform) }
                }
                val running = GpuProviderSession.start(current.streamId, schedule, observer::getCapabilities, provider,
                    GpuProviderContract.Request(model, listOf(NcnnGpuProvider.ROUTE_ID)),
                    object : GpuAnalysisSession.Listener<YoloV8.Result> {
                        private var first = true
                        override fun onResult(result: GpuAnalysisSession.Result<YoloV8.Result>) {
                            synchronized(resultLock) {
                                if (cancelled.get()) return
                                if (first) { overlay.beginSession(result.streamId, result.generation); first = false }
                                val t = result.payload.transform
                                overlay.submit(GpuOverlayFrame.builder(result.streamId, result.generation, result.frameId,
                                    t.bufferWidth, t.bufferHeight, result.payload).crop(t.cropLeft, t.cropTop, t.cropRight, t.cropBottom)
                                    .sourceTimestampNs(result.sourceTimestampNs).acquiredMonotonicNs(result.acquiredMonotonicNs).maxAgeMs(2000).build())
                            }
                        }
                        override fun onError(failure: GpuAnalysisSession.Failure) {
                            playbackError.compareAndSet(null, "${failure.code} / ${failure.cause.message}")
                        }
                    })
                session = running
                if (cancelled.get() || playbackError.get() != null) running.close()
                runOnUiThread { if (active === this && !cancelled.get()) status.text = "实时识别中" }
                while (!running.awaitStopped(1, TimeUnit.SECONDS)) {
                    if (cancelled.get() || playbackError.get() != null) running.close()
                }
                errorText = playbackError.get()
            } catch (error: Exception) {
                if (!cancelled.get()) errorText = error.message ?: error.javaClass.simpleName
            } catch (error: LinkageError) {
                errorText = "推理组件无法加载：${error.message}"
            } finally {
                session?.let { running ->
                    running.close()
                    // Native inference must finish before its video input is released.
                    while (true) {
                        try { if (running.awaitStopped(1, TimeUnit.SECONDS)) break }
                        catch (_: InterruptedException) { /* Keep waiting for owned GPU resources. */ }
                    }
                }
                source?.close()
                player?.release()
                synchronized(resultLock) { overlay.endSession() }
                val message = errorText
                runOnUiThread {
                    if (active === this) {
                        active = null
                        if (!isDestroyed) {
                            start.isEnabled = true
                            stop.isEnabled = false
                            fields.forEach { it.isEnabled = true }
                            status.text = message?.let { "识别失败：$it" } ?: "识别已停止"
                        }
                    }
                }
            }
        }
    }

    override fun onStart() { super.onStart(); foreground = true }
    override fun onStop() { foreground = false; active?.cancel(); super.onStop() }
    override fun onDestroy() { active?.cancel(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) {
        fields.forEach { outState.putString(it.tag as String, it.text.toString()) }
        super.onSaveInstanceState(outState)
    }
}
