# Android API 参考文档

[返回首页](README.md) · [轻量示例](quickstart/src/main/java/com/jxj/rtsp/quickstart/MainActivity.kt) · [下载 v2.0.2](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/tag/v2.0.2)

本文档介绍 FFmpegStreamPlayer SDK 的 Android 接入方式，以及播放配置、事件回调、截图、录制、画面变换和实时 AI 视频处理接口。

---

## 目录

- [一、接入方式](#一接入方式)
- [二、快速开始](#二快速开始)
- [三、StreamPlayer 核心 API](#三streamplayer-核心-api)
- [四、事件回调](#四事件回调)
- [五、StreamConfig 配置项](#五streamconfig-配置项)
- [六、截图功能](#六截图功能)
- [七、录制功能](#七录制功能)
- [八、YUV 数据处理](#八yuv-数据处理)
- [九、RGB 预处理（模型输入）](#九rgb-预处理模型输入)
- [十、Vulkan 播放与第三方实时 AI](#十vulkan-播放与第三方实时-ai)
- [十一、画面变换](#十一画面变换)
- [十二、状态与统计](#十二状态与统计)
- [十三、数据模型](#十三数据模型)

---

## 一、接入方式

常规播放场景使用 `StreamPlayer`：

- 最短接入：`StreamPlayer.play(surfaceView, url)`
- 需要页面销毁时自动释放：`StreamPlayer.play(owner, surfaceView, url)`
- 需要先创建、稍后手动开始：`StreamPlayer.prepare(...)`
- 需要调参：`StreamPlayer.playWithConfig(...)`

默认播放策略为：超低延迟、硬解 `SURFACE_DIRECT`、关闭音频、RTSP TCP、开启 KeepAlive 和断流恢复。

### 1.1 生命周期

- 传入 `LifecycleOwner` 时，SDK 自动处理前后台暂停与恢复，并在 `onDestroy` 释放播放器
- 不传入 `LifecycleOwner` 时，应用需要在不再播放时调用 `release()`
- 需要返回前台后继续播放时，保留播放器实例，不要在 `onStop()` 中调用 `release()`；系统结束进程后需要重新创建
- AI 分析会话由应用单独管理，停止与释放方式见第十章

---

## 二、快速开始

### 2.1 引入依赖

将核心 AAR 放入应用的 `libs` 目录，在 `app/build.gradle.kts` 中添加依赖。SDK 最低支持 Android API 24；Vulkan 功能要求 API 26+。

```kotlin
dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-common:2.8.7")
}
```

应用已有相应 AndroidX/Material 依赖时，统一使用应用兼容的版本。

### 2.2 Release 混淆接入

AAR 已包含所需混淆规则，应用开启 R8 时自动生效，无需为 SDK 添加额外的 keep 规则。

```kotlin
android {
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}
```

可选 NCNN Vulkan 插件也已包含所需规则。应用自行使用反射或序列化的业务类型，按对应框架要求配置混淆规则。

### 2.3 添加权限

在 `AndroidManifest.xml` 中添加：

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

播放网络流只需要 `INTERNET`。截图、录制如果写入应用专属目录，不需要
`WRITE_EXTERNAL_STORAGE`；如果要写入系统相册或公共媒体目录，应使用 MediaStore。
仅面向 Android 9（API 28）及以下并直接写公共外部存储时，才需要按旧版存储规则申请写权限。

### 2.4 最短播放示例

```java
StreamPlayer player = StreamPlayer.play(surfaceView, "rtsp://your-server/stream")
        .setOnPlaybackStarted(videoInfo ->
                Log.i(TAG, "播放成功: " + videoInfo))
        .setOnError((errorCode, errorMessage) ->
                Log.e(TAG, "播放失败: " + errorCode + ", " + errorMessage));
```

### 2.5 绑定 LifecycleOwner

如果页面希望在生命周期结束时自动释放播放器，可以直接传入 `LifecycleOwner`：

```java
StreamPlayer player = StreamPlayer.play(this, surfaceView, "rtsp://your-server/stream");
```

#### 播放 SRT

将 SRT 地址传给同一个播放入口。流媒体服务应提供 SRT 上承载的 MPEG-TS 流。

```java
StreamPlayer player = StreamPlayer.play(
        this, surfaceView, "srt://192.168.1.100:9000?mode=caller&latency=120000");
```

`latency=120000` 对应 120 毫秒，由两端协商实际接收延迟。服务要求流标识或加密时，
按服务端配置附加 `streamid`、`passphrase` 和 `pbkeylen`。拼接地址时可对 `streamid`
和 `passphrase` 的值使用百分号编码，例如用 `%26` 表示 `&`、用 `%20` 表示空格。
`NetworkOptions` 的连接超时和读取超时继续适用。请在业务日志中避免打印包含口令的完整地址。

#### 播放 HTTPS

将 HTTPS 的 HLS（`.m3u8`）、FLV 或 MP4 地址传给同一个播放入口。

```java
StreamPlayer player = StreamPlayer.play(this, surfaceView, "https://your-server/live/index.m3u8");
```

播放器使用 Android 系统 CA 校验服务端证书链，以及证书是否匹配 URL 中的域名或 IP 地址。
HLS 子播放列表、分片和密钥通过 HTTPS 请求时，也执行这些校验。

### 2.6 需要调参时再使用 `StreamConfig`

```java
StreamConfig config = new StreamConfig.Builder("rtsp://your-server/stream")
        .video(VideoOptions.software(StreamConfig.SoftwareRenderMode.OPENGL))
        .audio(AudioOptions.enabled())
        .build();

StreamPlayer player = StreamPlayer.playWithConfig(this, surfaceView, config);
```

### 2.7 先创建，稍后再开始播放

适合多宫格、批量预创建、先绑定回调再统一开始的场景：

```java
StreamConfig config = new StreamConfig.Builder("rtsp://your-server/stream")
        .audio(AudioOptions.enabled())
        .build();

StreamPlayer player = StreamPlayer.prepare(this, surfaceView, config)
        .setOnPlaybackStarted(videoInfo ->
                Log.i(TAG, "播放成功: " + videoInfo))
        .setOnError((errorCode, errorMessage) ->
                Log.e(TAG, "播放失败: " + errorCode + ", " + errorMessage));

player.play();
```

### 2.8 RTP 网络流与 RTP 字节注入

静态 RTP Payload Type（例如 RTP/MPEG-TS 的 PT=33）可以直接作为普通地址播放：

```java
StreamPlayer player = StreamPlayer.play(surfaceView, "rtp://0.0.0.0:5004");
```

H.264/H.265 通常使用动态 Payload Type（例如 PT=96），必须由 SDP 描述编码格式。
本地 `.sdp` 文件和内嵌 SDP 均由播放器支持。

如果 RTP 包来自串口、WebSocket 或厂商 SDK，可以使用 `RtpPushSource` 直接提交完整 RTP
datagram（包含 RTP 头，不是单独的 NAL payload）：

```java
// 建议作为页面字段持有，并在播放器释放后 close。
RtpPushSource rtpSource = RtpPushSource.open(
        RtpPushConfig.h264()
                .payloadType(96)
                // 可选；也可以由 RTP 码流周期性携带 SPS/PPS。
                .formatParameters("packetization-mode=1")
                .build());

StreamConfig config = rtpSource.newStreamConfigBuilder()
        .latencyMode(StreamConfig.LatencyMode.ULTRA_LOW_LATENCY)
        .audio(AudioOptions.disabled())
        .build();

StreamPlayer player = StreamPlayer.playWithConfig(this, surfaceView, config);

// 在工作线程等待；就绪后再启动上游回调。
rtpExecutor.execute(() -> {
    try {
        if (rtpSource.awaitReceiverReady(player, 3_000)) {
            startVendorRtpCallbacks();
        } else {
            Log.e(TAG, "RTP 接收端启动超时");
        }
    } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
    }
});

// 每次回调提交一个完整 UDP/RTP 包。
void onRtpPacket(byte[] packet) {
    try {
        rtpSource.pushPacket(packet);
    } catch (IOException error) {
        Log.e(TAG, "提交 RTP 包失败", error);
    }
}

// 页面销毁时：
player.release();
rtpSource.close();
```

也可以提交 `ByteBuffer`；调用不会改变原 buffer 的 `position`：

```java
rtpSource.pushPacket(rtpByteBuffer);
```

`StreamPlayer.isInputReady()` 可用于非阻塞查询；
`RtpPushSource.awaitReceiverReady(player, timeoutMs)` 则适合在工作线程协调启动。
发送端应周期性发送参数集和关键帧。网络存在明显乱序时，可选择 `LOW_LATENCY` 或 `SMOOTH` 模式提高容错能力。

---

## 三、StreamPlayer 核心 API

### 3.1 创建并开始播放

#### 最短入口

```java
StreamPlayer player = StreamPlayer.play(surfaceView, url);
```

`StreamPlayer.play(String url)` 也有对应重载，但默认配置仍要求 Surface；无 Surface 分析或
后台播放应使用 `StreamConfig` 显式配置 `allowStartWithoutSurface(true)`，再调用
`playWithConfig(config)`。

#### 带生命周期绑定

```java
StreamPlayer player = StreamPlayer.play(owner, surfaceView, url);
```

#### 使用自定义配置

```java
StreamPlayer player = StreamPlayer.playWithConfig(surfaceView, config);
```

或：

```java
StreamPlayer player = StreamPlayer.playWithConfig(owner, surfaceView, config);
```

如果当前场景不需要立即显示画面，也可以只传配置：

```java
StreamPlayer player = StreamPlayer.playWithConfig(owner, config);
```

### 3.2 仅创建，不立即开始播放

```java
StreamPlayer player = StreamPlayer.prepare(surfaceView, config);
```

无 Surface 创建：

```java
StreamPlayer player = StreamPlayer.prepare(config);
```

或：

```java
StreamPlayer player = StreamPlayer.prepare(owner, surfaceView, config);
```

如果配置已经通过 `allowStartWithoutSurface(true)` 明确允许无 Surface 启动，也可以只传配置：

```java
StreamPlayer player = StreamPlayer.prepare(owner, config);
```

说明：

- `prepare(...)` 只创建播放器和播放会话，不会自动开始播放
- 适合先绑定回调、批量创建实例，再由应用统一调用 `play()`
- 传入 `LifecycleOwner` 时，实例仍会在生命周期结束时自动释放

### 3.3 开始播放

```java
player.play();
```

说明：

- 如果播放器已经开始播放，不会重复发起播放操作
- 新播放器绑定尚未进入或已经离开 `RESUMED` 的 `LifecycleOwner` 时，依赖 Surface 的首次播放会等待该 owner 恢复。其他页面回到前台不会触发这次播放。`stop()` 和 `release()` 可以取消等待
- 播放器因应用进入后台而处于 `PAUSED` 时，重复调用 `play()` 会保留原会话，回到前台后自动恢复
- 需要 Surface 的已有会话在后台请求重播，或重播排队后应用又退到后台时，SDK 会等到前台再连接。`stop()` 和 `release()` 会取消等待。显式允许无 Surface 启动的播放器仍可在后台请求播放
- 停播或停播状态下切源尚未完成时，`play()` 会等操作完成后再启动。其他播放操作进行中时不会重复启动

### 3.4 停止播放

```java
player.stop();
```

说明：

- `stop()` 会停止播放
- 如果当前同时在录制，录制也会一并停止
- 在后台暂停时也可以调用 `stop()`。主动停止会取消等待前台恢复的切源任务，回到前台不会自动重新拉流

### 3.5 切换播放源

```java
player.switchSource("rtsp://your-server/backup-stream");
```

说明：

- 新 URL 不能为空
- 如果传入的 URL 与当前 URL 相同，会直接忽略
- 播放中切源时，底层开始连接新源后，`getState().getCurrentUrl()` 就会返回新地址。连接失败或首帧前停止后，`play()` 会重试该地址。要返回原源，可调用 `switchSource(原地址)`
- 播放中切换成功后才会触发 `setOnSourceChanged(...)`。已停止时切换地址，配置成功即可收到通知
- 在后台暂停时切源会关闭旧连接和旧录制文件。新连接等到回到前台再建立，连续切源只连接最后一个目标。此时 `getState().getCurrentUrl()` 在新连接启动时更新。若回到前台后切源任务仍在排队，应用又进入后台，任务会继续等到下一次回前台

### 3.6 释放播放器

```java
player.release();
```

说明：

- 调用后播放器不可继续使用
- 可重复调用
- `release()` 会解绑 `SurfaceView`，并异步销毁原生流。返回时底层清理可能仍在进行，但该流已释放授权名额，可以立即创建新播放器。仅调用 `stop()` 或进入 `ERROR` 的播放器仍占用名额。
- 对绑定了 `LifecycleOwner` 的播放器，手动释放也会移除该实例的生命周期观察者。从工作线程释放时，观察者由主线程移除。同一页面的其他播放器仍受各自的生命周期绑定管理。

### 3.7 设置音量

默认配置关闭音频。需要声音时，应在创建播放器时启用音频：

```java
StreamConfig config = new StreamConfig.Builder(url)
        .audio(AudioOptions.enabled())
        .build();

StreamPlayer player = StreamPlayer.playWithConfig(this, surfaceView, config);
player.setVolume(0.5f);
```

说明：

- `setVolume()` 只调整已经启用的音频输出，不会启用音频
- 音量范围为 `0.0f ~ 1.0f`
- `0.0f` 表示静音，`1.0f` 表示原始音量
- 超出范围或传入 `NaN` 会抛出 `IllegalArgumentException`
- 已有音频输出时，设置失败会抛出 `IllegalStateException`，`getVolume()` 保留上次成功的值
- 音频渲染器尚未就绪时会先缓存设置值
- 切流、断流恢复、音频组件重建后，会继续沿用最近一次设置的音量

### 3.8 获取当前音量

```java
float volume = player.getVolume();
```

说明：

- 返回当前 `StreamPlayer` 实例维护的音量值
- 默认值为 `1.0f`
- 返回值不表示音频是否启用；是否启用应读取 `config.getAudioOptions().isEnabled()`

### 3.9 动态挂载预览 Surface

```java
player.attachSurface(surfaceView);
```

说明：

- 适合先无预览播放、后续再显示画面的场景
- 配置 `allowStartWithoutSurface(true)`，并选择软件解码或硬解 `CPU_FRAME_OPENGL` / `VULKAN` 后，启动时不要求提供 `Surface`
- 挂载后复用当前流，不需要重新拉流
- 重新绑定预览会保留 `RECOVERING`、`ERROR` 和已有播放错误。处于 `ERROR` 时可调用 `play()` 重试

### 3.10 动态移除预览 Surface

```java
player.detachSurface();
```

说明：

- 适合从预览切换为无预览播放
- 仅移除预览，不会自动停止流

### 3.11 YUV 主动取帧

`player.openLatestYuvSource()` 返回 `LatestYuvFrameSource`，支持硬解 `OPENGL_TEXTURE`。设置格式、尺寸和最大 FPS 后，在工作线程调用 `acquireLatest()`，处理完成后关闭帧租约。使用方法见第八章。

### 3.12 RGB 主动取帧

`player.openLatestRgbSource(config)` 打开 RGB/BGR 模型输入 Source；`player.getRgbPerformanceStats()` 查询当前 RGB Source 的累计统计。只支持硬解 `OPENGL_TEXTURE`，与同流内置 AI 互斥。示例见 [RGB 预处理](#九rgb-预处理模型输入)。

### 3.13 Vulkan 共享图像

`player.openGpuFrameSource()` 返回 `GpuFrameSource`，用于获取 Vulkan 视频帧并接入自有图像处理或 AI 推理。使用方法见[第十章](#十vulkan-播放与第三方实时-ai)。

---

## 四、事件回调

`StreamPlayer` 为各类事件提供独立的回调设置方法，应用只需注册所关注的事件。

### 4.1 状态变化

```java
player.setOnStateChanged(state -> {
    Log.i(TAG, "状态: " + state.getStreamStateCode());
});
```

### 4.2 播放开始

```java
player.setOnPlaybackStarted(videoInfo -> {
    if (videoInfo != null) {
        Log.i(TAG, "播放成功: " + videoInfo.width + "x" + videoInfo.height);
    } else {
        Log.i(TAG, "播放成功（当前源没有视频轨）");
    }
});
```

视频源会等到底层确认首帧后再通知播放开始。仅获取到媒体参数时，可通过媒体信息回调读取分辨率等信息。

当媒体源不包含视频轨时，`videoInfo` 可能为 `null`。需要同时判断视频轨和音频轨时，使用媒体信息回调：

```java
player.setOnMediaInfoReady(mediaInfo -> {
    Log.i(TAG, "hasVideo=" + mediaInfo.hasVideo +
            ", hasAudio=" + mediaInfo.hasAudio);
});
```

### 4.3 播放停止

```java
player.setOnPlaybackStopped(() -> {
    Log.i(TAG, "播放已停止");
});
```

### 4.4 录制开始

```java
player.setOnRecordingStarted(outputPath -> {
    Log.i(TAG, "录制开始: " + outputPath);
});
```

### 4.5 录制停止

```java
player.setOnRecordingStopped(() -> {
    Log.i(TAG, "录制已停止");
});
```

### 4.6 切流完成

```java
player.setOnSourceChanged((url, videoInfo) -> {
    Log.i(TAG, "切流成功: " + url);
});
```

### 4.7 错误回调

```java
player.setOnError((errorCode, errorMessage) -> {
    Log.e(TAG, "播放器错误: " + errorCode + ", " + errorMessage);
});
```

### 4.8 回调补充说明

- 事件回调不保证在主线程触发；更新 Android View 前，应切换到主线程
- 注册 `setOnStateChanged(...)` 后会补发当前状态。连续相同的状态快照会合并，在状态回调中重复设置相同音量不会再触发状态回调
- 每个播放器使用独立的串行事件队列。网络握手期间也能收到 `CONNECTING`。状态回调内可以读取 `getStreamStats()`，请避免在回调中阻塞等待同一路的下一条事件
- 进入 `ERROR` 时可从同一份状态快照读取错误原因。对已创建的播放器调用 `play()` 重试时，状态进入 `CONNECTING` 并清除旧错误
- 停播时切源成功后，即使在状态回调中立即调用 `play()`，仍会收到本次 `onSourceChanged`
- 停止或切源后，上一轮尚未派发的播放开始和切源成功通知会失效
- 如果播放器已经开始播放、正在录制、已经取得媒体信息或已有错误，注册对应回调后会补发最近一次结果。事件队列空闲时同步补发，已有回调在执行时按顺序排队
- `release()` 会取消尚未执行的旧事件，正在执行的监听器可以正常返回。最终释放状态与其他状态回调串行派发，可能晚于 `release()` 返回
- 所有 `setOnXxx(...)` 方法都返回 `StreamPlayer`，支持链式调用

---

## 五、StreamConfig 配置项

`StreamConfig` 只在需要调参时使用。最简单场景优先用：

```java
StreamPlayer.play(surfaceView, url);
```

### 5.1 基本示例

```java
StreamConfig config = new StreamConfig.Builder(url)
        .latencyMode(StreamConfig.LatencyMode.LOW_LATENCY)
        .video(VideoOptions.software(
                StreamConfig.SoftwareRenderMode.OPENGL,
                4))
        .audio(AudioOptions.builder()
                .enabled(true)
                .initialBufferMs(80)
                .build())
        .network(NetworkOptions.builder()
                .rtspTransport(StreamConfig.TransportProtocol.TCP)
                .connectTimeoutMs(3000)
                .readTimeoutMs(5000)
                .socketBufferBytes(32768)
                .keepAliveEnabled(true)
                .keepAliveIntervalMs(30000)
                .build())
        .recovery(RecoveryOptions.builder()
                .maxAttempts(3)
                .retryIntervalMs(300)
                .noPacketTimeoutMs(1500)
                .connectTimeoutMs(3000)
                .build())
        .build();
```

### 5.2 常用配置项说明

- `latencyMode(LatencyMode)`：整套播放策略的首选入口。
  - `ULTRA_LOW_LATENCY`：优先降低播放延迟，适合实时预览；默认值
  - `LOW_LATENCY`：兼顾低延迟和网络抖动
  - `SMOOTH`：优先保持播放流畅，适合网络波动较大的场景
- `video(VideoOptions)`：以一个配置项同时选择解码方式与对应渲染模式，避免产生无效搭配。
  - `VideoOptions.hardware(SURFACE_DIRECT)`：硬件解码并直接输出到 Surface；默认模式，处理开销最低
  - `VideoOptions.hardware(OPENGL_TEXTURE)`：硬件解码并使用 OpenGL 渲染；支持 RGB/YUV 主动取帧
  - `VideoOptions.hardware(CPU_FRAME_OPENGL)`：硬件解码并通过 CPU 帧进行 OpenGL 渲染；支持无 Surface 启动
  - `VideoOptions.hardware(VULKAN)`：硬件解码并使用 Vulkan 渲染；支持 GPU 取帧和无 Surface 启动，需要 API 26+ 及兼容设备
  - `VideoOptions.software(OPENGL)`：软解 + OpenGL
  - `VideoOptions.software(SURFACE)`：软解 + Surface
  - `VideoOptions.software(renderMode, decodeThreads)`：显式指定软解线程；`0` 表示 SDK 自动选择
- `audio(AudioOptions)`：音频开关、初始化缓冲与主时钟策略。默认 `AudioOptions.disabled()`。
  - `AudioOptions.enabled()` 启用音频，默认初始化缓冲为 100 ms。
  - `AudioOptions.disabled()`：关闭音频，也是 `StreamConfig` 默认值
  - `AudioOptions.builder()` 默认启用音频，使用 `clockPolicy=AUTO` 和 `initialBufferMs=100`。
  - `AudioOptions.builder().clockPolicy(...)`：可选 `AUTO / AUDIO_MASTER / VIDEO_MASTER`
  - `initialBufferMs` 有效范围为 `20..1000`
  - `adaptiveTrackBuffer(true)` 在低延迟模式下尝试缩小 AudioTrack 缓冲，欠载时再调大。默认关闭。
  - `catchUpAfterStall(true)` 启用停顿保护和变速追赶。默认关闭，`SMOOTH` 和 `AUDIO_MASTER` 下不生效。可独立于自适应缓冲使用。
    - 若同时开启 `adaptiveTrackBuffer` 且音轨成功缩小写入上限、仍允许调整并能读取缓冲状态，播放头首次推进前优先写入真实 PCM。未写入 PCM 时不补静音。距最近读取 PCM 或完成待写块达到 40 ms 且连续空读至少两次时，可分块补静音至当前音轨上限，帮助单包输入达到启动阈值。这部分静音计入统计，单独不会触发停顿追赶。调参时建议同时观察首秒补静音时长和音画差。
    - 播放头开始推进后，每次空读先等待真实 PCM 最多 5 ms。连续空读至少两次且距上次读到 PCM 达到 24 ms 后，按音轨未播放的帧数估算缺口。通常先以 20 ms 为目标，持续空读达到 120 ms 后使用观察到的最大播放头步长（限制在 20～40 ms）。
    - 若同时开启 `adaptiveTrackBuffer` 且当前音轨成功缩小过写入上限，允许在短停顿期间分两次补入。播放头最近一次推进至少 40 ms、与上次推进相隔 30～50 ms 时，先保留 20 ms 目标。本次推进后再经过 18～28 ms（取上次间隔减 12 ms 与 28 ms 中的较小值）仍缺 PCM，可提前把目标提高到 40 ms。超过本次推进后 50 ms 则不再使用这次预测。每次只写缺口加约 2 ms 余量，按完整采样帧计算。补静音可能增加短抖动后的排队量。
    - 在上述自适应音轨仍允许调整、欠载计数有效时，连续空读且距上次读到 PCM 达 50 ms、未满 120 ms，可临时把原生入队上限增加 20 ms。要求播放头在上次读取后有推进且最近 50 ms 内仍在推进，音轨至少有 20 ms 空位，原生队列仍为空。每次缺口最多申请一次，按接下来 140 ms 的 PCM 输入计量。短时额度本身不调整读取量、音轨容量或倍速，保留更多音频可能延长排队。
    - 自适应音轨检测到上述短缺口，且单次连续补静音达到 16 ms、未满 80 ms 时，真实 PCM 恢复后最多观察 1 秒。每约 40 ms 采样一次，按每六次一组计算超出目标的平均排队时长，每次超额最多计入 60 ms。平均超额至少 30 ms 且组末仍超出至少 20 ms 时，可请求 1.02 倍速，持续约 1 秒以内。两次短时加速启动至少间隔 5 秒。观察和加速期间，音轨余量不足 60 ms、总排队降至目标加 10 ms 以内、欠载计数变化或不可读、再次补静音时均结束本次尝试。设备拒绝此档速度后，本会话不再尝试此档。短时加速不会额外限制读取量。
    - 连续补静音达到 80 ms 后，为接下来 1.6 秒的输入音频预留 60 ms 原生 PCM 空间，替换短时额度。若播放头已推进，且停顿后取得有效的音轨容量和欠载计数，原生队列还可借用最多 120 ms 的音轨空位。计算空位时，取 AudioTrack 有效容量和 160 ms 中的较小值，减去音轨未播放和 Java 待写的时长，最低按零计算。原生入队上限始终不超过 1 秒。
    - 例如基础上限为 100 ms，音轨容量为 162 ms，已排队 42 ms 且没有待写数据时，原生上限为 278 ms。PCM 移到 Java 后立即扣回相应空位，音轨写满时原生上限回到 160 ms。保留更多补发音频可能增加瞬时排队和追赶时间。
    - 若同时开启 `adaptiveTrackBuffer` 且之前成功缩小过 AudioTrack，则在原容量内尝试临时放宽写入上限。真实 PCM 恢复 2.5 秒后尝试收回，期间发生欠载则保留较大容量。
    - 恢复期间，根据播放头和已写入帧数估算 AudioTrack 可写空间。每次最多读取可写空间加约 40 ms 的完整采样帧，仍受 4096 字节上限约束。待写 PCM 会先写完。设备实际可写空间可能随时变化。
    - 追赶目标为 `initialBufferMs` 与 100 ms 中的较大值。参考原生 PCM、Java 待写和 AudioTrack 未播放时长之和，持续积压时请求保持音调，以 1.04 倍速追赶最多 3 秒，大幅积压时以 1.08 倍速追赶最多 4 秒。
    - 启动追赶前，若总排队量超出目标至少 140 ms 且音轨余量至少 80 ms，持续 80 ms 后可从 1.12 倍速开始。若总排队量超出目标至少 180 ms 且音轨余量至少 100 ms，确认时间缩短到 40 ms。
    - 1.12 倍速最多持续 1.4 秒，与 1.08 倍速共用 4 秒时限。超出目标的时长降至 60 ms 以内或音轨余量低于 80 ms 时，下调至 1.08 倍速或结束追赶。唯一例外是总排队量仍超出目标至少 90 ms 且音轨余量在 60 ms 至不足 80 ms 之间，此时允许一次低读数，连续两次则降档。发生欠载、再次补静音或音轨余量低于 40 ms 时直接结束追赶。设备拒绝 1.12 倍速时回退到 1.08 倍速。变速可能影响语音听感。
  - `compensateClockDrift(true)` 使用连续 RTCP 发送报告估算长期时钟偏差，最多补偿 ±500 ppm。默认关闭，`AUDIO_MASTER` 下不生效。
- `network(NetworkOptions)`：RTSP 传输、连接/读取超时、socket 缓冲、KeepAlive 和 HTTP(S) 代理。
  - RTSP 公开传输协议为 `TCP / UDP / MULTICAST`，默认 `TCP`
  - 配置 HTTP(S) 代理后，RTSP 自动使用 HTTP(S) 隧道
  - `connectTimeoutMs / readTimeoutMs` 默认均为 3000ms，有效范围为 `500..60000`
  - `socketBufferBytes` 在 UDP 和 MULTICAST 下默认请求 2097152 字节（2 MiB），TCP 下默认请求 8192 字节。显式配置范围为 `512..4194304`，实际大小由操作系统决定。
  - `keepAliveIntervalMs` 默认 30000ms，有效范围为 `1000..300000`
  - `proxy(url, username, password)`：设置 HTTP(S) 代理；不需要身份认证时，用户名和密码均传 `null`。用户名和密码必须同时存在或同时为空
  - 代理只接受 `http://`、`https://` 或不带协议的 `host:port`；账号和密码必须同时提供
- `recovery(RecoveryOptions)`：断流恢复策略、最大尝试次数、重试间隔、无包阈值和单次恢复连接超时；使用 `RecoveryOptions.disabled()`、`limited(n)` 或 `infinite()` 明确选择策略。
- `allowStartWithoutSurface(boolean)`：允许无 Surface 启动；支持软解或硬解 `CPU_FRAME_OPENGL` / `VULKAN`，不支持硬解 `SURFACE_DIRECT` / `OPENGL_TEXTURE`。

补充说明：

- 默认配置为：`ULTRA_LOW_LATENCY` + 硬解 `SURFACE_DIRECT` + 关闭音频 + RTSP TCP + KeepAlive + 断流恢复
- 延迟模式会统一调整解码、数据缓冲、帧队列、晚帧处理和时钟策略，一般不需要逐项调节
- 解码与渲染通过 `VideoOptions.hardware(...)` / `VideoOptions.software(...)` 一次性组合，不能混用硬解和软解的渲染模式
- `VideoOptions.software(renderMode, decodeThreads)` 的线程数范围为 `0..64`；`0` 才表示 SDK 自动选择
- 配置代理时，RTSP 实际传输会切换成 HTTP(S) 隧道，`rtspTransport(...)` 不再决定 UDP/TCP
- 如果软解性能不足或网络抖动导致超低延迟模式下频繁丢帧、画面卡顿，可先切换到 `LOW_LATENCY`；仍不稳定时再切换到 `SMOOTH`。缓冲越多，播放越平稳，但端到端延迟也会相应增加
- 如需“硬解 + OpenGL + 低延迟显示”，推荐：

```java
new StreamConfig.Builder(url)
        .video(VideoOptions.hardware(StreamConfig.HardwareRenderMode.OPENGL_TEXTURE))
        .latencyMode(StreamConfig.LatencyMode.ULTRA_LOW_LATENCY)
        .build();
```


### 5.3 无 Surface 播放

软件解码、硬解 `CPU_FRAME_OPENGL` 和硬解 `VULKAN` 支持设置 `allowStartWithoutSurface(true)`。使用 `StreamPlayer.prepare(config)` 创建播放器，再调用 `play()`；需要显示时调用 `attachSurface(surfaceView)`。

无预览 AI 分析使用 Vulkan 路径，见第十章。

### 5.4 RTSP 首次连接与断流恢复

RTSP 首次播放和切流打开新地址时也使用 `RecoveryOptions`。首次尝试打开输入使用 `NetworkOptions.connectTimeoutMs`，启动重试使用 `RecoveryOptions.connectTimeoutMs`。流信息探测和后续读包使用 `NetworkOptions.readTimeoutMs`。超时由 FFmpeg 在检查中断回调时响应，实际返回时间可能晚于配置值。

本版三个架构的预编译库对直连 RTSP 的 TCP 控制连接分段检查中断，包括媒体走 UDP 的场景。系统 `connect()` 调用未返回时，播放器每 25 ms 检查一次超时和取消。代理隧道、RTSPS、地址解析和 RTSP 响应等待各有自己的中断检查时机。

同一进程最多允许 64 个此类连接工作任务同时执行。总数达到 56 时，启动重试和断流重连暂停申请新任务，最后 8 个名额留给首次打开和切源。已建立的会话在连接工作线程退出后释放任务名额。超时或取消后仍在系统调用中的任务会继续占用名额，直至线程返回。复用已有连接无需再申请名额。

RTSP 打开返回 `EBUSY` 时，`RecoveryStats.lastErrorCode` 为 `RESOURCE_LIMIT_EXCEEDED(22)`，可通过 `StreamErrorCode.fromValue()` 读取。`isNetworkRelated()` 返回 `true`。播放器按已配置的恢复间隔和次数重试，已发起的重试计入 `attemptCount`。关闭恢复或耗尽重试次数时，播放器报告最终错误。

硬解流登记后，实际申请 MediaCodec 实例时才占用硬解名额。正在等待网络连接的流可以先于正常源创建。实际分配受全局实例上限、设备能力和资源组上限约束。

启用恢复且首次退避不超过 1000 ms 时，若首次打开在等待系统 `connect()` 返回时超时，播放器可将尚未发送 RTSP 请求的套接字保留至第一次重试。退避期间每 10 ms 检查一次，工作线程已返回且套接字可写、无待读数据和错误时，提前结束退避。重试仍计入 `attemptCount`，重新核对地址、端口和对端状态。退避结束时系统调用仍在等待，则重试最多用本轮连接预算的三分之二等待结果，超出后用新套接字。取消、切源或放弃重试会释放保留的连接，后台线程在系统调用返回后释放自己的副本。

首次尝试不计入 `attemptCount`。可恢复的网络错误会使播放器进入 `RECOVERING`，按退避间隔重试。默认无限重试，业务需要限制等待时可选 `limited(n)` 或 `disabled()`。启动期间调用 `stop()`、`switchSource(url)` 或 `release()` 会打断旧请求的连接等待和退避。

中断回调触发超时后，打开输入失败按 `NETWORK_TIMEOUT(4)` 处理。FFmpeg 明确返回 400、401 或 403 时按 `CONFIGURATION_ERROR(30)` 结束，503 按可恢复的网络错误处理。RTSP 首次打开和启动重试收到 404 时按 `STREAM_NOT_FOUND(17)` 结束。已建立的 RTSP 会话断流后，重新打开输入收到 404 时按 `NETWORK_ERROR(5)` 退避重试，沿用原流 ID 和恢复策略，推流恢复后无需手动重播。

视频流重连后暂时只有音频时，播放器按 `NO_DATA_AVAILABLE` 继续重试。原本就只有音频且启用了音频的流仍可恢复。首帧等待超时、重连时设置视频流或启动显示管线失败，都沿用本次恢复的重试次数上限。硬解在首帧显示后才计入恢复成功。

启用恢复后，实时视频的硬解后端发生可重试故障时，播放器会重建播放会话。重建后如果在首帧到达前再次失败，会按同一恢复策略退避重试。硬解资源耗尽时报告 `RESOURCE_ALLOCATION_FAILED(16)`，硬解不支持输入编码时报告 `CODEC_NOT_SUPPORTED(6)`，这两类错误直接结束播放。

前台实时视频处于 `PLAYING` 时，如果显示管线意外停止运行并持续 3 秒，播放器会触发恢复。暂停、切换展示目标和普通预览未绑定有效 Surface 期间暂停计时。无界面视频模式无需绑定 Surface。管线仍在运行但画面不再更新时，沿用渲染帧数停滞检测。

最后一次尝试失败时，播放器立即报告错误，`RecoveryStats.lastErrorCode` 保留本次错误码，`nextBackoffMs` 为 0。进入 `ERROR` 后可在原播放器上直接调用 `play()`。SDK 会按需清理旧会话并复用流 ID，业务无需先调用 `stop()` 或 `release()`。

- `RecoveryOptions.disabled()`
  禁用自动恢复。RTSP 首次连接失败或播放中断流后，由业务决定是否重新播放。
- `RecoveryOptions.limited(int maxAttempts)`
  有限恢复策略，`maxAttempts` 表示一次恢复事务中实际执行的最大恢复尝试次数。
- `RecoveryOptions.infinite()`
  无限守护策略。对网络超时、EOF、无包和短暂播放停滞持续恢复，直到 `stop()` 或 `release()`。
- `RecoveryOptions.builder().mode(RecoveryOptions.Mode)`
  可选 `DISABLED`、`LIMITED`、`INFINITE`。使用 `maxAttempts(n)` 时会自动切换为 `LIMITED`，使用 `maxAttempts(-1)` 时切换为 `INFINITE`。
- `maxAttempts(int)`
  `1..20` 表示有限尝试次数；`-1` 表示无限守护。
- `retryIntervalMs(int)`
  退避基础间隔。连续失败时按指数增加，基础值最高 10 秒，再按流 ID 和尝试次数上下浮动最多 10%。
- `noPacketTimeoutMs(int)`
  连续未收到数据多长时间后触发恢复。
- `tcpBacklogCooldownMs(int)`
  两次 TCP 积压恢复触发之间的最短间隔。传入 15000 到 30000 毫秒选择固定冷却，或传入 `RecoveryOptions.ADAPTIVE_TCP_BACKLOG_COOLDOWN`（0）启用自适应冷却。读取配置用 `getTcpBacklogCooldownMs()`。积压恢复仍需通过 `recoverOnTcpBacklog(true)` 显式开启。
- `recoverOnTcpBacklog(boolean)`
  当 RTSP TCP 预览持续积压时，允许通过新连接回到直播位置。默认关闭。适用于再次 PLAY 就能加入当前直播的源。`DISABLED` 模式下关闭此策略。通过 `isRecoverOnTcpBacklog()` 查询。
- `connectTimeoutMs(int)`
  启动重试时打开输入的超时值，播放中断流时为单次重连的等待上限。

默认值：

- `mode=INFINITE`
- `maxAttempts=-1`
- `retryIntervalMs=300`
- `noPacketTimeoutMs=1500`
- `recoverOnTcpBacklog=false`
- `tcpBacklogCooldownMs=30000`
- `connectTimeoutMs=3000`

参数边界：

- `maxAttempts`：`-1` 或 `1..20`
- `retryIntervalMs`：`50..10000`
- `noPacketTimeoutMs`：`200..30000`
- `connectTimeoutMs`：`500..30000`，并且不能小于 `noPacketTimeoutMs`

---

## 六、截图功能

### 6.1 最简单截图

```java
player.captureFrame(result -> {
    Log.i(TAG, "截图成功: " + result.getWidth() + "x" + result.getHeight());
});
```

### 6.2 使用自定义截图请求

```java
FrameCaptureRequest request = new FrameCaptureRequest.Builder()
        .targetWidth(960)
        .quality(90)
        .timeoutMs(2000)
        .imageFormat(FrameCaptureRequest.ImageFormat.JPEG)
        .outputPath(new File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "capture_01.jpg").getAbsolutePath())
        .returnBytes(false)
        .returnBitmap(false)
        .build();

player.captureFrame(request, result -> {
    Log.i(TAG, "截图成功: " + result.getOutputPath());
});
```

应用应处理 `getExternalFilesDir(...)` 返回 `null` 的情况，或改用始终可用的 `context.getFilesDir()`。

### 6.3 同时处理成功和失败

```java
player.captureFrame(
        request,
        result -> Log.i(TAG, "截图成功"),
        (errorCode, errorMessage) ->
                Log.e(TAG, "截图失败: " + errorCode + ", " + errorMessage)
);
```

### 6.4 `FrameCaptureRequest` 常用字段

- `targetWidth(int)`
  目标宽度，传 `0` 表示自动按原视频尺寸计算。
- `targetHeight(int)`
  目标高度，传 `0` 表示自动按原视频尺寸计算。
- `quality(int)`
  编码质量，范围 `1~100`。
- `timeoutMs(int)`
  截图超时时间，有效范围 `100..15000`，默认 1500ms。
- `outputPath(String)`
  输出文件路径。
- `returnBitmap(boolean)`
  是否返回 `Bitmap`。
- `returnBytes(boolean)`
  是否返回图片字节数组。
- `imageFormat(ImageFormat)`
  图片格式，支持 `JPEG / PNG`。

默认值为：`targetWidth=0`、`targetHeight=0`（按源尺寸）、`quality=92`、`timeoutMs=1500ms`、
`imageFormat=JPEG`、`returnBytes=true`、`returnBitmap=false`、`outputPath=null`。
`targetWidth/targetHeight` 必须大于等于 `0`，`quality` 范围为 `1..100`，`timeoutMs` 范围为
`100..15000ms`。`outputPath`、`returnBytes`、`returnBitmap` 至少要提供一个输出目标。

### 6.5 `FrameCaptureResult` 常用字段

- `getWidth() / getHeight()`
  截图尺寸。
- `getTimestampMs()`
  截图编码前的系统时间，单位为 Unix 毫秒。
- `getFramePtsNs()`
  后端提供的原始帧时间戳，单位为纳秒。时间基准取决于后端，不能当作系统时间使用。
- `getOutputPath()`
  输出路径。
- `getImageBytes()`
  图片字节数组。
- `getBitmap()`
  返回的位图。
- `hasBitmap()`
  返回结果是否包含尚未回收的 `Bitmap`。
- `getCaptureBackend()`
  截图后端，可能为 `OPENGL_FBO / SOFTWARE_CPU / PIXEL_COPY / UNKNOWN`。
- `getCaptureMode()`
  截图模式，可能为 `NATIVE_PIPELINE / PIXEL_COPY`。
- `recycleBitmap()`
  主动释放 Bitmap 内存。

### 6.6 截图错误

推荐入口 `StreamPlayer.captureFrame(...)` 的失败回调类型是
`StreamPlayer.OnErrorListener`，收到的是 `StreamErrorCode` 和错误文本：

```java
player.captureFrame(request, result -> {
    // success
}, (errorCode, errorMessage) -> {
    Log.e(TAG, "capture failed: " + errorCode + ", " + errorMessage);
});
```

截图请求关联发起时的播放会话。停播或切源过程中发起截图会收到 `INVALID_STATE`。截图回调送达前发生停播、切源或重播时，SDK 会丢弃旧结果，向本次请求单独传入的失败监听器报告 `OPERATION_CANCELLED`。没有单独传入失败监听器时，取消不会触发播放器全局错误。释放播放器后不再派发截图结果。已经写入的截图文件不会自动删除，建议不同请求使用独立文件名。

截图错误通过 `StreamErrorCode` 返回，播放状态保持不变。可以使用 `getValue()` 读取原始错误码。

| 错误码 | 枚举 | 含义 |
|---|---|---|
| -20001 | `CAPTURE_ERROR_INVALID_ARGUMENT` | 截图参数无效 |
| -20002 | `CAPTURE_ERROR_UNSUPPORTED` | 当前环境不支持截图 |
| -20003 | `CAPTURE_ERROR_SURFACE_NOT_READY` | 预览尚未就绪 |
| -20004 | `CAPTURE_ERROR_CAPTURE_IN_PROGRESS` | 同一路已有截图任务，重建预览窗口不会解除该限制 |
| -20005 | `CAPTURE_ERROR_PIXEL_COPY_FAILED` | PixelCopy 复制失败 |
| -20006 | `CAPTURE_ERROR_IO_FAILED` | 编码或写入失败 |
| -20007 | `CAPTURE_ERROR_TIMEOUT` | 截图超时 |
| -20008 | `CAPTURE_ERROR_INTERNAL` | 截图内部错误 |

### 6.7 使用建议

- 若仅需落盘，建议使用 `returnBytes(false)` 和 `returnBitmap(false)`，降低 Java 堆峰值
- 高分辨率设备建议显式设置 `targetWidth`
- `Bitmap` 如果不再使用，建议调用 `result.recycleBitmap()`

---

## 七、录制功能

### 7.1 开始录制

默认开启预录。只做预览时，可以关闭压缩包预缓存，减少缓存占用。

```java
StreamConfig config = new StreamConfig.Builder(url)
        .preRecordEnabled(false)
        .build();
```

`config.isPreRecordEnabled()` 返回当前配置。关闭预录后仍可调用 `startRecording()`。视频按包录制时会等待下一帧可独立解码的画面，关键帧间隔较长时，文件开头可能晚于点击时刻。

```java
File outputFile = new File(
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
        "record.mp4");
player.startRecording(outputFile.getAbsolutePath());
```

应用同样应处理 `getExternalFilesDir(...)` 返回 `null` 的情况。

可配合事件监听：

```java
player.setOnRecordingStarted(outputPath -> {
    Log.i(TAG, "录制开始: " + outputPath);
});
```

### 7.2 停止录制

```java
player.stopRecording();
```

可配合事件监听：

```java
player.setOnRecordingStopped(() -> {
    Log.i(TAG, "录制停止");
});
```

### 7.3 录制补充说明

- 请在播放状态为 `PLAYING` 且没有待完成的播放或切源操作时开始录制。已创建的播放器在停播、连接、恢复或播放失败时请求录制，`onError` 会返回 `INVALID_STATE`，保留已有播放错误
- 已经处于录制状态时，再次调用 `startRecording()` 不会启动第二个录制任务
- 调用 `stopRecording()` 后可立即调用 `startRecording(新路径)`。停录期间只保留最后一个新路径，旧文件关闭后继续录制。再次停录、停止播放、切源或释放播放器会取消待启动的录制
- `outputPath` 应指向应用有写权限的完整文件路径；写入公共媒体目录应使用 MediaStore，或由应用自行迁移文件
- 开始录制后立即调用 `stopRecording()`，SDK 会在启动成功后执行停录。如果启动失败，会报告启动错误，且不会为未启动的录制发送停录回调。若已排队新的录制路径且仍在播放，会继续启动新录制。旧文件停录失败时会取消故障前已排队的下一段
- 进入后台暂停时，已经启动的录制保留原文件。回到前台不会重新打开或截断已关闭的文件。后台调用 `stopRecording()`、`stop()` 或切源后，需要再次主动调用 `startRecording()` 才能开始新录制
- 调用 `stop()` 或切换播放源会关闭旧录制文件。已成功启动的录制结束时会通知一次 `onRecordingStopped`，重播或切源完成后可以重新录制
- 播放状态允许录制时，路径为空会通过 `onError` 返回 `INVALID_ARGUMENT`，文件创建失败返回 `RECORD_ERROR`（10）。正在播放的会话继续播放
- 录制过程中写包、刷新编码器、写 MP4 文件尾或关闭文件失败时，SDK 会自动结束这一段录制，取消排队的下一段。播放可以继续。SDK 会先通过 `onError(RECORD_ERROR, message)` 报告首次故障，再为已开始的录制发送一次 `onRecordingStopped`。该回调表示录制结束，不能单独作为文件可用的依据
- 开始录制的回调表示录制任务已启动。若停录时仍未写入视频样本，例如关闭预录后在首个关键帧到达前停录，SDK 会报告 `RECORD_ERROR`，随后通知停录。输出路径上可能保留无效文件，应用应跳过上传或回放
- 在 `onError(RECORD_ERROR, ...)` 中可以主动调用 `startRecording(新路径)`。若旧文件正在关闭，SDK 会在停录命令结束且播放仍可录制时启动最后一次主动请求。`stopRecording()`、停播、切源、释放均会取消等待中的重试
- 录制线程退出超时也会报告 `RECORD_ERROR`。SDK 会等待写线程退出后在后台释放剩余资源。清理完成前请勿复用旧文件路径。存储恢复且清理完成后，可在原播放器上主动发起新录制
- 如果调用 `release()`，录制状态也会被清理

---

## 八、YUV 数据处理

### 8.1 支持范围与播放配置

业务 YUV 导出使用 `LatestYuvFrameSource` / `YuvFrameLease`，RGB 模型输入使用下一节的主动 Source。两者仅支持硬解 `OPENGL_TEXTURE`，需显式选择该路径：

```java
StreamConfig config = new StreamConfig.Builder("rtsp://your-server/stream")
        .video(VideoOptions.hardware(StreamConfig.HardwareRenderMode.OPENGL_TEXTURE))
        .build();
StreamPlayer player = StreamPlayer.playWithConfig(this, surfaceView, config);
```

Vulkan 路径的图像获取与转换接口见第十章。

### 8.2 YUV 主动获取

流创建后，在业务后台线程打开 Source 并按需取帧：

```java
try (LatestYuvFrameSource source = player.openLatestYuvSource()) {
    if (source == null) return;
    source.setOutputFormat(YUVPixelFormat.NV21);
    source.setOutputSize(1920, 1080);
    source.setMaxFps(10);
    while (running && !Thread.currentThread().isInterrupted()) {
        try (YuvFrameLease frame = source.acquireLatest()) {
            if (frame != null) {
                analyzeYuv(frame.yBuffer, frame.uBuffer, frame.vBuffer,
                        frame.width, frame.height, frame.yStride, frame.uvStride);
            }
        }
        Thread.sleep(33);
    }
}
```

`running`、`analyzeYuv(...)` 由应用实现。工作线程应处理 `InterruptedException` 并退出循环；关闭页面时取消任务、关闭 Source 并释放所有帧租约。

| 接口 | 行为 |
| --- | --- |
| `player.openLatestYuvSource()` | 每流唯一 Source；流未就绪、路径/授权/独占条件不满足时返回 `null` |
| `setOutputFormat(format)` | 支持 `NV21`、`NV12`、`YUV420P` |
| `setOutputSize(width, height)` | `(0,0)` 恢复源尺寸；正尺寸在 GPU 下采样，不放大，以 lease 实际尺寸为准 |
| `setMaxFps(fps)` | `0..240`，`0` 不限频；设置的是提交上限，不保证达到该帧率 |
| `acquireLatest()` | 非阻塞；首次、没有新发布帧或已持有两个 lease 等情况可返回 `null` |
| `getStats()` | Source 生命周期计数和当前帧池快照，见 13.12 |
| `isClosed()` / `close()` | 查询/关闭 Source；关闭可重复调用 |

### 8.3 帧寿命、格式与最新帧语义

- 调用 `acquireLatest()` 按需获取最新可用帧；没有新帧时返回 `null`。对时效敏感的业务应结合 `frameIndex`、`pts` 判断重复或过期帧。
- 每个 Source 最多同时持有两个帧租约。慢处理会跳过部分帧，适合实时分析；需要处理每一帧的场景应使用其他输入方案。
- Buffer 是只读 `DirectByteBuffer`。在 lease 关闭前读取，`slice()` / `duplicate()` 不延长寿命，读取与关闭必须同步。Source 或播放器关闭不使已领取的 lease 失效；旧 lease 全部释放后才能重开 Source。
- NV12 是 Y + UV，NV21 是 Y + VU；交错色度均位于 `uBuffer`，`vBuffer` 为 `null`。YUV420P 为 Y/U/V 三平面。按实际 stride 读取，色度宽高为 `(width + 1) / 2`、`(height + 1) / 2`。
- 业务支持 ByteBuffer 时无需再次复制。需要独立寿命或下游仅接受 `byte[]` 时，才在关闭 lease 前复制；`YUVConverter.convert(frame, targetFormat)` 返回独立的 `YUVConvertedFrame`。
- 格式/尺寸切换、恢复重连、Source 关闭重开会使在途旧任务失效，已领取 lease 的内容保持不变。
- 按模型需要设置输出尺寸和取帧频率，减少图像处理对播放性能的影响。

### 8.4 统计

`source.getStats()` 提供帧发布、获取、跳帧和内存使用统计，可用于调整取帧频率与输出尺寸。

## 九、RGB 预处理（模型输入）

### 9.1 RGB 配置与获取

使用前述硬解 OpenGL 播放配置。创建流后，在工作线程打开 Source：

```java
RgbPreprocessConfig rgbConfig = RgbPreprocessConfig.builder()
        .size(640, 640)
        .maxFps(10)
        .resizeMode(RgbPreprocessConfig.ResizeMode.LETTERBOX)
        .paddingMode(RgbPreprocessConfig.PaddingMode.CENTER)
        .padding(114, 114, 114)
        .outputFormat(RgbPreprocessConfig.PixelFormat.RGB888)
        .build();

try (LatestRgbFrameSource source = player.openLatestRgbSource(rgbConfig)) {
    while (running && !Thread.currentThread().isInterrupted()) {
        try (RgbFrameLease frame = source.acquireLatest()) {
            if (frame != null) {
                analyzeRgb(frame.data, frame.width, frame.height, frame.stride);
            }
        }
        Thread.sleep(33);
    }
    RgbPerformanceStats stats = player.getRgbPerformanceStats();
    Log.i(TAG, "RGB published=" + stats.completed + ", failed=" + stats.failed);
}
```

`analyzeRgb(...)` 为应用的同步模型处理函数；异步模型任务必须在完成数据读取后才关闭帧租约。线程中断处理与 YUV 示例相同。流未就绪、渲染模式或授权不满足，或同流已有 RGB Source、内置 AI 会话或未释放的帧租约时，打开操作抛出 `IllegalStateException`。

| 配置 | 默认值与范围 |
| --- | --- |
| `size(width, height)` | `640×640`；各边 `1..4096`，总像素数不超过 `4096×2160` |
| `maxFps(fps)` | `10`；`0..240`，`0` 不限频 |
| `resizeMode(mode)` | `LETTERBOX` 等比缩放并填充；`STRETCH` 拉伸 |
| `paddingMode(mode)` | `CENTER` 居中；`TOP_LEFT` 左上对齐 |
| `padding(r, g, b)` | `(114,114,114)`；各分量 `0..255` |
| `outputFormat(format)` | `RGB888`；也支持 `BGR888` |

RGB 配置在 Source 生命周期内不可变；修改时先关闭 Source、释放帧租约，再用新配置打开。每个流只能打开一个 RGB Source，且不能与同流的内置 AI 会话同时使用。帧租约的读取和释放规则与 YUV 一致。

### 9.2 RGB 内存与坐标

`frame.data` 为只读 DirectByteBuffer，左上为原点，行紧凑排列，`stride = width × 3`。输入为 RGB/BGR 字节；张量布局、浮点归一化、量化等转换由模型适配层负责。

lease 提供 `sourceWidth/sourceHeight`、`resizedWidth/resizedHeight`、`padLeft/padTop`、`scaleX/scaleY`。模型坐标反算源图坐标：

```text
sourceX = (modelX - padLeft) / scaleX
sourceY = (modelY - padTop) / scaleY
```

应先处理落在 padding 区域的检测框，再裁剪到源尺寸。叠加到预览时还需应用预览的缩放、留边、旋转/镜像变换。`pts` 单位为微秒，`frameIndex` 用于识别帧；模型推理完成时预览可能已前进，应按业务需求丢弃过期检测结果。

### 9.3 RGB 统计

在关闭 Source 前调用 `player.getRgbPerformanceStats()`，查询帧处理数量、失败次数、处理耗时和内存使用情况。`completed` 表示成功发布的帧数，`outstandingLeases` 表示尚未关闭的帧租约数量。累计耗时使用微秒，`*MaxUs` 为本次 Source 的单次最大耗时。

---

## 十、Vulkan 播放与第三方实时 AI

Vulkan 路径支持在播放视频的同时运行图像处理或 AI 识别。根据模型输入和推理框架选择接入方式：

| 需求 | 使用接口 |
|---|---|
| 已有 GPU 图像处理或推理引擎 | `GpuFrameSource` 获取共享图像，交给自己的适配器 |
| 模型或算法接受 RGB/BGR/YUV 像素 | `GpuFrameConverter` / `GpuYuvConverter` 转换输入 |
| 希望 SDK 管理取帧、限频和结果回调 | `GpuAnalysisSession` 或 `GpuProviderSession` |
| 使用 NCNN 模型进行 GPU 推理 | 可选 `ffmpegrtsp-ai-vulkan-ncnn` 插件，见 10.6 |

通用图像和分析接口位于 `com.jxj.ffmpegrtsp.lib.gpu`，模型、标签与识别结果由应用配置。

### 10.1 播放配置与运行要求

```java
StreamConfig config = new StreamConfig.Builder(url)
        .video(VideoOptions.hardware(StreamConfig.HardwareRenderMode.VULKAN))
        .latencyMode(StreamConfig.LatencyMode.ULTRA_LOW_LATENCY)
        .build();
StreamPlayer player = StreamPlayer.prepare(this, surfaceView, config);
player.setOnError((code, message) -> Log.e(TAG, code + ": " + message));
player.play();
```

仅分析、不显示视频时，设置 `allowStartWithoutSurface(true)`，通过 `StreamPlayer.prepare(config)` 或 `prepare(owner, config)` 创建。需要预览时调用 `player.attachSurface(surfaceView)`；不需要预览时调用 `detachSurface()`。

要求 Android API 26+ 和支持 Vulkan 视频处理的设备。在工作线程调用 `GpuFrameSource.queryVulkanDeviceSupport()` 查询设备支持情况；视频格式是否可播放，以播放器的播放状态与错误回调为准。设备不支持时，可由应用选择其他渲染模式。

打开 GPU 图像 Source 需要 SDK 分析功能授权。播放与分析分别启动，仅播放时无需配置模型。

### 10.2 共享帧、能力查询与资源寿命

```java
// 工作线程；播放器在整个消费期间保持有效。
try (GpuFrameSource source = player.openGpuFrameSource()) {
    GpuFrameCapabilities capabilities = source.getCapabilities();
    Log.i(TAG, "GPU source: " + capabilities.sourceState);
    try (GpuFrameLease frame = source.acquireLatest(200)) {
        if (frame != null) {
            android.hardware.HardwareBuffer image = frame.getHardwareBuffer();
            // 在此调用自有适配器处理 image，并等待本次 GPU 操作完成。
            // 离开 try 块后，frame 自动关闭，不能再使用 image。
        }
    }
}
```

| 接口 | 说明 |
|---|---|
| `GpuFrameSource.acquireLatest()` | 非阻塞取最新未交付帧；没有新帧、图像忙或租约预算满时返回 `null` |
| `acquireLatest(timeoutMs)` | 超时范围 `0..60000`；非零超时在工作线程调用，关闭 Source 可唤醒等待 |
| `getCapabilities()` | 查询 Source 状态、支持的图像处理能力和可用帧租约数量 |
| `getStats()` / `isClosed()` / `close()` | 诊断、关闭查询及释放 Source |
| `GpuFrameLease.width/height`、`cropLeft/Top/Right/Bottom` | 图像大小与有效视频区域；处理时按 crop 读取有效区域 |
| `frameId`、`sourceTimestampNs`、`acquiredMonotonicNs`、`dataSpace` | 帧标识、源时间戳、本地发布时间及颜色空间信息；未知 dataSpace 为 `-1` |
| `getHardwareBuffer()` | 借用的包装对象，不能单独关闭；由 lease 负责关闭 |
| `getNativeLeaseHandle()` | 供公开 `gpu_frame_api.h` 使用的不透明 ID，不是 C++ 指针 |

同一 Source 不重复返回同一帧。每流最多同时持有 3 个外部帧租约，使用完及时关闭；多个消费者竞争同一帧时可能返回 `null`。关闭 Source 后，已获取的帧租约仍需逐个关闭。

在关闭帧租约前，必须完成对该图像的全部 GPU 操作。C/C++ 适配器可使用 AAR 中的 `assets/ffmpegrtsp/include/gpu_frame_api.h` 和 `getNativeLeaseHandle()`；应用应通过 `getCapabilities()` 判断可用能力。

### 10.3 按需 CPU RGB/BGR/YUV 导出

算法需要 CPU 像素输入时，使用以下转换器指定尺寸、格式和缩放方式：

```java
GpuRgbConfig rgbConfig = GpuRgbConfig.builder(320, 320)
        .pixelFormat(GpuRgbConfig.PixelFormat.RGB888)
        .resizeMode(GpuRgbConfig.ResizeMode.LETTERBOX)
        .padding(114, 114, 114)
        .build();
java.nio.ByteBuffer storage = java.nio.ByteBuffer.allocateDirect(rgbConfig.requiredBytes());
// 工作线程；循环复用 converter 和 storage，按算法需要的频率获取帧。
try (GpuFrameSource source = player.openGpuFrameSource();
     GpuFrameConverter converter = new GpuFrameConverter(rgbConfig)) {
    try (GpuFrameLease frame = source.acquireLatest(200)) {
        if (frame != null) {
            GpuRgbFrame rgb = converter.convert(frame, storage);
            // 使用 rgb.pixels、rgb.width、rgb.height、rgb.rowStrideBytes 运行算法。
            // 下次转换会覆盖 storage；需要保留图像时请先复制。
        }
    }
}
```

`GpuFrameConverter` 输出紧密排列的 8 位 RGB888/BGR888，支持绝对 ROI、STRETCH/LETTERBOX、居中/左上补边和 nearest 采样；归一化、量化由模型适配器完成。`GpuYuvConverter` 配合 `GpuYuvConfig` 输出 I420/NV12/NV21，支持奇数尺寸，使用 `requiredBytes()` 分配目标空间。

目标 buffer 必须为可写 direct buffer；转换从索引 0 写入，保留原 position/limit，指定偏移时传入 slice。创建、转换和关闭转换器均在工作线程执行，循环处理时复用转换器与 buffer。输入取自原视频，不应用播放器的显示旋转、镜像和放大。输出包含缩放与补边信息，可通过 `sourceX()` / `sourceY()` 将模型坐标转换回源图坐标。

### 10.4 自定义分析算法与 Provider

| 类型 | 用途 |
|---|---|
| `GpuAnalysisSession<I, R>` | 可选单工作线程调度，串行执行取帧、算法和结果交付；慢算法跳过旧输入，不积压逐帧任务 |
| `GpuAnalysisInputs.rgb(player, config)` / `.yuv(player, config)` | 提供按需 CPU 图像输入工厂；输入 buffer 在下一次取帧时复用 |
| `GpuAnalysisSession.Algorithm<I, R>` | 应用实现 `process(input, cancellation)`，返回自己的结果类型；返回 `null` 时不触发结果回调 |
| `GpuAnalysisSession.Listener<R>` | 工作线程同步接收结果或失败；更新 View 需切主线程，不能阻塞等待 UI |
| `GpuAnalysisProvider<C, I, R>`、`GpuProviderContract` | 第三方描述并协商输入路线、自有配置及处理结果，不要求固定模型框架 |
| `GpuProviderSession.start(...)` | 完成路线协商并托管运行，可通过 `getDecision()`、`getStats()` 查询选择与运行情况 |

通过 `GpuAnalysisSession.Config.builder()` 设置分析参数：

| 参数 | 说明 | 默认值 |
|---|---|---|
| `maxFps(double)` | 分析频率上限，`0` 表示不限频 | `0` |
| `maxInputAgeMs(long)` | 跳过本地等待时间超过指定毫秒数的输入，`0` 表示不检查 | `0` |
| `resultTtlMs(long)` | 从本地帧获取时间起计算结果有效期，过期结果不交付；`0` 表示不检查 | `0` |
| `modelId(String)` | 随结果返回的应用自定义模型标识 | 空字符串 |

结果应使用独立存储，避免引用下一帧会覆盖的像素。结果进入 `onResult` 后，由应用负责使用与释放；被取消或过期而未交付的结果，可在 `onDiscard` 中清理。

调用 `close()` 请求停止，在工作线程调用 `awaitStopped(timeout, TimeUnit)`，返回 `true` 后再释放相关 Source、播放器和模型。超时返回 `false` 时，会话可能仍在处理图像。应用应在离开页面或不再识别时停止分析会话，并单独管理自有模型的释放。

### 10.5 结果叠加

将 `GpuResultOverlay<R>` 放在视频 SurfaceView 上层，并保持相同尺寸。通过 `setRenderer(...)` 绘制检测框、类别、置信度或其他结果。SurfaceView 保持默认层级，不设置 `setZOrderOnTop(true)`。

开始识别时调用 `beginSession(streamId, generation)`，通过 `submit(GpuOverlayFrame<R>)` 更新结果；停止识别时调用 `endSession()` 清除结果。`generation` 可使用分析会话的 session ID，`GpuOverlayFrame` 设置与之对应的流、帧和源图尺寸。`maxAgeMs` 用于自动清除过期结果。

修改视频旋转、水平镜像或缩放时，同步调用叠加层 `setDisplayTransform(scaleMode, clockwiseDegrees, mirrorX)`。支持 FIT_CENTER/CENTER_CROP/STRETCH、0/90/180/270 度和旋转后的水平镜像。视频使用垂直翻转或电子放大时，应用需自行处理对应的结果坐标。

### 10.6 NCNN 模型 GPU 推理

使用 NCNN 模型时，添加核心 SDK 和 `ffmpegrtsp-ai-vulkan-ncnn` 两个 AAR。插件包名为 `com.jxj.ffmpegrtsp.ai.vulkan.ncnn`，模型文件由应用提供。

| 插件 API | 用途 |
|---|---|
| `NcnnGpuProvider.Options`、`ModelSource.assets(...) / files(...)` | 指定自有 NCNN 模型、输入输出名、尺寸、输出元素数和预处理 |
| `NcnnModelConfig.read(File)` | 从 JSON 读取模型配置，相对模型路径按配置所在目录解析 |
| `NcnnLoadedModel.load(...)` | 在工作线程显式加载并保留模型，供顺序运行的 Provider 会话复用 |
| `NcnnModelValidator` | 在播放前检查模型是否可加载、输入输出名称及 GPU 算子支持情况 |
| `NcnnGpuProvider<R>` | 将 NCNN Vulkan 推理与应用自定义后处理接入 `GpuProviderSession` |
| `NcnnException.codeOf(...)` | 从推理失败信息中提取插件错误代码 |

插件支持静态三通道 FP32、单输入/单输出的 NCNN 模型，模型算子需支持 GPU。模型的输入输出名称、尺寸、输出元素数、通道顺序和归一化参数应与训练及导出配置一致。

```java
import com.jxj.ffmpegrtsp.ai.vulkan.ncnn.NcnnGpuProvider;
import com.jxj.ffmpegrtsp.lib.gpu.*;

// player 已使用 Vulkan 配置开始播放。
// paramFile、weightsFile 和以下模型参数由应用提供。
NcnnGpuProvider.Options options = new NcnnGpuProvider.Options(
        NcnnGpuProvider.ModelSource.files(paramFile, weightsFile),
        inputName, outputName, inputWidth, inputHeight, outputElements,
        false, new float[]{0, 0, 0}, new float[]{1, 1, 1},
        NcnnGpuProvider.Preprocessing.letterbox(0x727272));

NcnnGpuProvider<NcnnGpuProvider.Output> provider = new NcnnGpuProvider<>(
        player, context.getAssets(), NcnnGpuProvider.rawOutput());
GpuFrameSource source = player.openGpuFrameSource();

GpuProviderSession<NcnnGpuProvider.Options, Long, NcnnGpuProvider.Output> session =
        GpuProviderSession.start(
                player.getStreamId(),
                GpuAnalysisSession.Config.builder().maxFps(5).build(),
                source::getCapabilities,
                provider,
                new GpuProviderContract.Request<>(options,
                        java.util.Collections.singletonList(NcnnGpuProvider.ROUTE_ID)),
                new GpuAnalysisSession.Listener<NcnnGpuProvider.Output>() {
                    @Override public void onResult(
                            GpuAnalysisSession.Result<NcnnGpuProvider.Output> result) {
                        float[] values = result.payload.values;
                        // 按模型输出格式解析为检测框、类别、置信度等业务结果。
                        Log.d(TAG, "frame=" + result.frameId + ", outputs=" + values.length);
                    }

                    @Override public void onError(GpuAnalysisSession.Failure failure) {
                        Log.e(TAG, "识别失败: " + failure.code, failure.cause);
                    }
                });
```

示例使用 RGB、等比例补边和归一化公式 `(channel / 255 - mean) * scale`。请按模型要求调整参数；输出为模型原始结果，检测框解码、置信度筛选和 NMS 由后处理完成，也可通过 `NcnnGpuProvider<R>` 返回自定义结果。

将 `session` 与 `source` 作为页面或业务对象的字段保存。停止识别时先调用 `session.close()`，再在工作线程中等待结束：

```java
if (session.awaitStopped(30, java.util.concurrent.TimeUnit.SECONDS)) {
    source.close();
    // 如不再播放，可继续调用 player.release()。
}
```

等待时处理 `InterruptedException`；超时后保留依赖资源，待会话结束再释放。模型复用、JSON 配置和后处理示例见 [NCNN 插件接入文档](docs/vulkan-ai.md) 与 [完整示例应用](app/src/main/java/com/jxj/ffmpegrtspplayer/VulkanAiActivity.kt)。插件版本为 `0.1.0-preview.5`，升级时请核对对应版本的 API。

Vulkan AI 使用本节的 Provider 接口；`attachAiSession()` 适用于硬解 OpenGL 路径。

---

## 十一、画面变换

以下画面变换支持软件解码和硬解 `VULKAN`，设置后在播放过程中生效。Vulkan 的显示变换不改变 AI 输入图像。`VideoTransformManager` 的 OSD 接口仅支持软件解码。

画面变换通过 `VideoTransformManager` 设置，并使用 `player.getStreamId()` 指定目标播放器：

### 11.1 旋转

```java
VideoTransformManager.setRotation(
        player.getStreamId(),
        VideoTransformManager.Rotation.ROTATION_90
);
```

或：

```java
VideoTransformManager.setRotationDegrees(player.getStreamId(), 180);
```

### 11.2 镜像与翻转

```java
VideoTransformManager.setMirrorHorizontal(player.getStreamId(), true);
VideoTransformManager.setFlipVertical(player.getStreamId(), true);
```

### 11.3 缩放模式

```java
VideoTransformManager.setScaleType(
        player.getStreamId(),
        VideoTransformManager.ScaleType.CENTER_CROP
);
```

### 11.4 电子放大

```java
VideoTransformManager.setZoom(player.getStreamId(), 2.0f, 0.5f, 0.5f);
```

### 11.5 重置变换

```java
VideoTransformManager.resetTransform(player.getStreamId());
```

### 11.6 便捷切换

```java
VideoTransformManager.Rotation rotation =
        VideoTransformManager.rotateNext(player.getStreamId());
boolean mirrored = VideoTransformManager.toggleMirror(player.getStreamId());
boolean flipped = VideoTransformManager.toggleFlip(player.getStreamId());
```

`setZoom(...)` 会将放大倍数限制在 `0.5..8.0`，中心点限制在 `0.0..1.0`；旋转角度通过
`setRotationDegrees(...)` 按区间映射到 `0/90/180/270`，不是任意角度旋转。

Vulkan 的具体行为：

- `FIT_CENTER` 保持比例居中，`FIT_XY` 拉伸填满，`CENTER_CROP` 保持比例裁剪填满，`CENTER_INSIDE` 与 `FIT_CENTER` 一致
- 先旋转，再按旋转后的坐标电子放大，之后执行水平镜像/垂直翻转；小于 1 倍按 1 倍显示
- 放大中心 `0/1` 表示裁剪窗口在可移动范围内的起点/终点，`0.5` 为居中
- 与 AI 结果叠加配合时，需要同步叠加层的显示变换，见 10.5

---

## 十二、状态与统计

### 12.1 获取状态快照

```java
PlayerStateSnapshot state = player.getState();
```

常用方法：

- `getStreamId()`
- `isCreated()`
- `isReleased()`
- `hasSurface()`
- `isPlaying()`
- `isRecording()`
- `isOperationPending()`
- `getStreamStateCode()`
- `getLastErrorCode()`
- `getLastErrorMessage()`
- `getCurrentUrl()`
- `getLastMediaInfo()`
- `getLastVideoInfo()`
- `getVolume()`

### 12.2 常用快捷查询

```java
boolean created = player.isCreated();
boolean playing = player.isPlaying();
boolean recording = player.isRecording();
boolean released = player.isReleased();
int streamId = player.getStreamId();
```

#### 预览停滞时间

```java
long idleMs = player.getPreviewIdleTimeMs();
boolean stalled = idleMs >= 600;
boolean delayed = idleMs >= 0 && !stalled && player.hasSustainedTcpBacklog();
```

`getPreviewIdleTimeMs()` 使用单调时钟，返回当前 Surface 距上次成功提交新视频帧的毫秒数。支持 OpenGL 预览和软件渲染。没有有效 Surface、尚未提交首帧、切流中、停播、释放或渲染路径不支持时返回 `-1`。自动重连期间保留原画面的计时，直到新帧提交。读取缓存截图不会刷新计时。

这个值衡量提交间隔，无法反映端到端延迟或确认系统合成器已经显示该帧。单路示例对一般实时视频使用 600 毫秒阈值。低帧率或按事件更新的业务应根据预期帧间隔选择阈值。

`hasSustainedTcpBacklog()` 在当前前台 RTSP TCP 预览已出画、处于播放状态且达到持续积压条件时返回 `true`。查询直接读取播放器的积压状态，适合界面定期检查。默认观测、关闭自动恢复和恢复冷却期间均可使用。切流、分离 Surface、停播和释放后返回 `false`。

单路示例优先提示画面停滞。画面仍在更新且持续积压时显示“画面持续延迟”，积压解除后撤下。积压的计算方法和阈值见下文“RTSP TCP 持续积压”。

### 12.3 获取播放统计

```java
String stats = player.getStreamStats();
```

播放器尚未创建完成或已经释放时，返回值可能为 `null`。

完整统计中的顶层 `lifecycle` 对象可用于排查前后台切换时的 `SURFACE_PENDING`。旧版或精简快照可能缺少该对象，调用方可用 `optJSONObject("lifecycle")` 读取。

- `app_state` 是读包循环检查的应用状态。0 为 UNKNOWN，1 为 CREATED，2 为 STARTED，3 为 RESUMED，4 为 PAUSED，5 为 STOPPED，6 为 DESTROYED。后面三种状态会暂停读包。
- `generation` 随应用状态变化递增。同一次播放可跨越多次应用状态变化，播放代次见 `video_timing.generation`。
- `surface_attached` 表示当前流已绑定 Surface，`presentation_in_flight` 表示显示目标变更还在处理中。前台等待 Surface 时，可对比两次 `video_timing.udp_read.count` 和 `video_timing.demux.count` 判断 UDP 流是否还在推进。

#### 音频排队和丢弃统计

完整统计的 `audio.buffers` 可能缺失，未采样或采样超过 500 ms 时为 `null`。各时长单位为微秒。

| 字段 | 含义 |
| --- | --- |
| `pcm_us`、`pending_us`、`track_us` | 原生队列、待写入 PCM 和 AudioTrack 中尚未播放的时长。三者之和估算本机音频排队量，未计入网络和扬声器延迟。 |
| `pcm_limit_us`、`track_limit_us` | 当前原生 PCM 入队上限和 AudioTrack 有效容量。单个新解码块本身大于上限时，原生队列仍完整保留该块，允许暂时超出。 |
| `pcm_overflows`、`pcm_dropped_us` | 本次原生队列会话内触发淘汰的入队次数和累计丢弃时长。显式清队列也计入丢弃时长。比较同一会话内的两次读数可得到区间增量。 |
| `underruns`、`silence_us`、`catching_up` | AudioTrack 欠载次数（不可用时为 `null`）、主动补静音时长和采样时是否正在变速追赶。 |

原生队列超限时，从最早的未读 PCM 开始淘汰，按完整采样帧保留能放下的尾部。一次只丢少量采样也会计为一次溢出，评估损失时应结合 `pcm_dropped_us` 的增量和同期排队量。保留更多 PCM 可能延长停顿后的追赶时间。

播放器解码输出为交错 S16 时，如果有上一段的尾样本，淘汰后会在约 1 ms 内逐声道过渡到新样本。中间补过静音时从零过渡。此处理不增加采样帧，也不改变播放时间戳。

#### 视频各阶段的停顿统计

`getStreamStats()` 的 JSON 在支持时包含 `video_timing`。常规构建默认采集，无需开启逐包日志。以下示例在已处理 `JSONException` 的代码中读取最近的 GL 提交间隔。

```java
String raw = player.getStreamStats();
JSONObject timing = raw == null ? null : new JSONObject(raw).optJSONObject("video_timing");
if (timing != null) {
    JSONObject swaps = timing.getJSONObject("gl_swap");
    JSONArray gaps = swaps.getJSONArray("recent");
    if (gaps.length() > 0) {
        JSONObject gap = gaps.getJSONObject(gaps.length() - 1);
        Log.i(TAG, "GL 提交间隔 " + gap.getLong("gap_us") / 1000.0 + " ms");
    }
}
```

每次成功打开输入并完成探测后，`generation` 加一并重置统计。跨代次不能直接计算差值。统计只针对当前选中的视频轨，采样时刻 `sample_us` 和间隔结束时刻 `end_us` 使用设备单调时钟，时间字段以微秒计。排查卡顿时请按 generation 分组，分别比较各阶段的统计。

| 阶段 | 记录时机 | 标签或附加字段 |
| --- | --- | --- |
| `kernel` | 从 UDP 内核时间戳估算到达时间 | RTP 序号 |
| `udp_read` | 从 RTSP 的 RTP socket 读取并通过源地址过滤 | RTP 序号，`kernel_age_us` 为后包从内核到读取的时间，不可用时为 −1 |
| `rtp_out` | 从重排队列取出或直接送至 RTP 解析器 | RTP 序号，`queue_wait_us` 为后包的重排等待时间 |
| `demux` | `av_read_frame` 返回视频包 | PTS，缺失时用 DTS，`read_call_us` 只含本次调用 |
| `codec_in` / `codec_out` | 硬解 GL 成功送入压缩数据 / 请求把有效解码输出释放到 Surface | PTS |
| `gl_latch` / `gl_swap` | 获取新纹理 / 完成新画面的 EGL 交换 | 纹理时间戳换算成微秒 |

各阶段的 `count` 为累计次数，`idle_us` 为距最近有效记录的时间，无记录时为 −1。`max_gap_us`、`over_100ms`、`over_250ms` 统计已结束的间隔。`recent` 按时间顺序保留最近六次超过 100 ms 的间隔，其中 `before`、`after` 是相邻事件的标签。只保留标签与计时，不保存包内容。标签可能重复、回绕或因探测而偏移，比较不同阶段时还要核对时间区间。主动暂停、后台和 Surface 分离也可能形成长间隔。

- `rtp_observed`、`udp_observed`、`kernel_enabled` 分别表示 RTP 解析、UDP 读取、内核时间戳能力。本版 arm64-v8a、armeabi-v7a 和 x86_64 的 FFmpeg 均包含 RTSP 观测接口。TCP 没有 UDP 时间戳。旧库可继续使用解复用及下游统计。非硬解 GL 路径没有上述硬解和 GL 阶段记录。
- `timestamp_misses` 统计缺失或被丢弃的内核时间戳。系统时间突变时中断相邻样本比较。`max_kernel_age_us` 为最大读取时的包龄。`queued`、`late`、`max_queue_depth` 和 `max_queue_wait_us` 分别表示重排入队总数、判迟丢弃总数、最大队列深度和已出队包最大等待时间。判迟次数不能作为网络丢包总数。
- `udp_socket.overflow_enabled` 表示该视频 RTP socket 已成功启用 `SO_RXQ_OVFL`。`sampled` 表示已读到带完整控制区的 RTP 包，`rcvbuf_bytes` 为实际 `SO_RCVBUF`，未知时为 −1。`control_truncated` 统计控制区截断的次数，截断的包不更新丢包计数。只有启用且已采样时才能解读 `drops`，TCP、旧 FFmpeg 库及未开始读包的连接可能显示零。
- `udp_socket.drops` 是最近读取到的本 socket 累计丢包数，按 32 位回绕扩展。首个观测值可能包含探测期间的丢包。后续丢包需要等新包携带计数才可见，连接关闭前的末次快照可能少计。`count` 统计计数增加的次数，`recent` 保留最近六次，含观察时间 `at_us`、前后读取的序号 `before`、`after`、增量 `delta` 及累计值 `total`。首包前序号为 −1。
- `udp_socket.max_packets_10ms` 是单个 10 ms 窗口内观察到的最大到包数。窗口从首个有效内核时间戳起算，遇到窗口外的包时重新开始，时间戳缺失或回退时中断。`age_over_50ms` 是读取时内核包龄超过 50 ms 的包数。两项均依赖有效的内核时间戳。
- `decoder_submit` 记录硬解 GL 在播放数据线程提交压缩包的耗时，`codec_start` 记录后台配置和启动 MediaCodec 到重新取得解码器状态锁的耗时。两者均有调用次数、最大耗时 `max_us`、超过 50 ms 的次数 `over_50ms`、最近一次慢调用结束时间和持续时间 `last_slow_end_us`、`last_slow_duration_us`。两项可并发，不可相加。切流等操作取消的配置不计入完成次数。
- `last_codec_start` 记录最近一次未取消的配置尝试，包括失败的尝试。`scheduled_us` 是提交配置任务的设备单调时间，`elapsed_us` 从提交任务算起，包含后台线程调度时间。`submit_us` 是触发此次配置的那次 `decoder_submit` 耗时。`buffered_packets` 是配置返回时暂存的视频包数，含起始 IDR，不能据此判断已出图。
- `last_codec_start.udp_reads` 是从安排启动到任务完成时观察到的 UDP 读取次数。`before` 和 `first` 分别为安排前最后一次和窗口内第一次读取的 RTP 序号。`first_gap_us` 为两次读取的间隔，`first_kernel_age_us` 为窗口内首包在内核等待的时间，`max_kernel_age_us` 为该窗口的最大等待时间。缺失的序号、间隔、内核等待时间或提交耗时用 −1 表示。TCP、源端断流或启动很快时可能没有并发 UDP 读取。

#### RTSP TCP 持续积压

前台出画的 RTSP TCP 直播可在 `getStreamStats()` 的 `video_timing.tcp_backlog` 查看。每次打开输入重新计数。应用生命周期或展示代次变化、缺失或损坏的时间戳、明显跳变会使当前估算重新起算。积压估算优先使用 DTS，缺失时使用 PTS。每次有新媒体时间时，累加设备单调时钟增量与媒体增量之差，扣除约千分之一的时钟漂移余量，最低为零。开始采样前已经存在的固定延迟无法由此推算。

| 字段 | 含义 |
| --- | --- |
| `enabled`、`recovery_enabled` | 当前输入启用积压测量、策略允许积压恢复 |
| `cooldown_ms` | 配置的冷却毫秒数。0 表示自适应，实际触发间隔至少 15 秒 |
| `samples`、`resets` | 有效时间戳采样次数、当前输入清除已有基线的次数 |
| `lag_ms`、`peak_ms` | 当前相对积压、该输入历史峰值 |
| `over_ms`、`sustained` | 当前超限观察时长、达到持续积压条件 |
| `video_kbps` | 最近一个至少 1 秒的采样窗口内，解复用返回的压缩视频负载速率，首个窗口完成前为 −1 |
| `pending_bytes`、`max_pending_bytes` | 视频读包返回后采到的本机 TCP 内核待读字节数和该输入最大值，未取得时为 −1。仅直连 TCP 且 FFmpeg 提供查询扩展时可用 |

相对积压达到 2 秒时开始观察。持续至少 2 秒且媒体时间前进至少 1 秒时判为持续积压。若到包极慢，观察至少 3 秒且当前积压至少 4 秒、期间有至少 4 次媒体时间前进，也判为持续积压。从窗口内峰值回落超过 250 ms 或积压降至 2 秒以下时，结束本次观察。以上为当前实现的工程阈值。

`RecoveryOptions.builder().recoverOnTcpBacklog(true).build()` 开启主动恢复。只有进入播放状态、前台 Surface 稳定且已有新出画、未在录像时才允许积压触发重连。沿用原有恢复事务和重试上限。数据处理循环内，默认两次积压恢复的触发时刻至少间隔 30 秒。重连后的新输入重新建立时间基线，可通过 `generation`、`RecoveryStats` 与实际画面帧号核对是否回到直播位置。内核待读字节数为零时仍可能存在上游积压。

选择自适应冷却时，首次持续积压仍可直接触发。后续按上次积压触发到新输入首次 GL 画面提交的耗时，以及当前超限窗口内的积压增长速度判断。增长速度为设备经过时间与媒体前进时间之差占设备经过时间的比例。例如每 64 ms 收到 40 ms 视频时，增长速度约为 37.5%。

| 当前条件 | 最短触发间隔 |
| --- | ---: |
| 上次恢复失败、缺少可靠首帧记录、关键帧反馈超时或首帧耗时超过 2 秒 | 30 秒 |
| 持续积压低于 3.5 秒、从窗口峰值回落超过 100 ms 或增长速度低于 10% | 30 秒 |
| 通过以上检查，首帧耗时至多 1.5 秒，增长速度连续至少 500 ms 保持在 25% 及以上 | 15 秒 |
| 通过以上检查的其他情况 | 20 秒 |

每次收到有效视频包时重新判断。间隔到期仍需满足持续积压和播放条件。固定间隔模式仅按所配间隔限制触发。连接失败后的重试由 `maxAttempts` 和 `retryIntervalMs` 控制。

```java
RecoveryOptions recovery = RecoveryOptions.builder()
        .recoverOnTcpBacklog(true)
        .tcpBacklogCooldownMs(RecoveryOptions.ADAPTIVE_TCP_BACKLOG_COOLDOWN)
        .build();
```

#### 硬解 GL 参考链与首帧诊断

以下字段属于 `video_timing`。按当前输入代次累计，`recent` 和 `codec_starts` 各保留最近六条，按时间从早到晚排列。设备时间使用单调时钟，媒体 PTS 仅作关联标签。

- `udp_skips` 与 `rtp_skips` 分别统计 UDP 读取及重排后 RTP 解析入口的相邻序号向前跳跃次数。按 16 位计算差值，记录 2 到 32767，支持回绕。`recent` 给出 `at_us`、`before`、`after` 和当时已观察到的累计 `socket_drops`。UDP 跳号可能被重排修复，切换 SSRC 也可能引起跳号。重排期间可能读入后续包，逐段归因时应核对 `udp_socket.recent` 中同一对序号的增量与源端记录。
- `codec_starts` 中每条记录与 `last_codec_start` 同结构，`clean_pts_us` 对应触发配置的同步包，`result` 为配置或启动返回值，0 表示成功。异步启动期间若旧参考链失效，实际送入的同步包可能更晚。
- `decoder_recovery` 的 `count` 包括初始等待和后续中断。每条记录包含 `reason`、开始时间 `since_us`、触发包或队首的 `trigger_pts_us`，以及清队列前的 `queue_packets`、`queue_bytes` 和队首年龄 `oldest_ms`。无队首时年龄为 −1。媒体时间缺失时可见 FFmpeg 的 `AV_NOPTS_VALUE`，硬解实际送入时可能已生成替代时间戳。
- `dropped` 为触发中断时丢弃的包数，`waiting_drops` 为随后等待同步时跳过的包数，其中 `missing_params` 为等待参数集的包数。`wait_us` 从事件开始算到门控放行同步包、下一次中断或采样时刻。前一次尝试可能因再次中断而没有出图。
- `clean_us`、`input_us`、`output_us`、`swap_us` 分别记录放行同步包、首次成功送入硬解、首次有效输出和首次与输出时间戳匹配的 EGL 交换，0 表示尚未记录。相应的 `*_pts_us` 为媒体时间，阶段未发生时为 −1。SurfaceTexture 可能合并多个输出。

| 常见 reason | 含义 |
| --- | --- |
| `initial`、`resync`、`parameter_change` | 初次门控、重新等待同步、参数集变化 |
| `startup_corrupt`、`input_corrupt` | 启动暂存或硬解输入遇到 FFmpeg 标记损坏的包 |
| `startup_packets`、`startup_bytes`、`startup_expired` | 暂存包数、字节数或时间超限 |
| `input_packets`、`input_bytes`、`input_expired` | MediaCodec 压缩输入队列包数、字节数或时间超限 |
| `output_format`、`input_not_clean`、`startup_invalid` | 输出格式变化、后端拒绝起始包、暂存参考链或负载无效 |
| `configure_failed`、`start_failed`、`codec_resources` | 配置失败、启动失败、硬解资源不足。运行期失败按具体阶段记录，例如 `input-buffer`、`queue-input`、`async-error` |

#### RTSP 单播 UDP 和直连 TCP 主动请求同步帧

硬解 GL 和软解显示管线通过 `video_timing.keyframe_feedback` 提供当前输入的统计。本版三个架构的预编译库支持这条路径。视频 SDP 需声明 `RTP/AVPF`，且 `a=rtcp-fb` 指定本轨负载类型或 `*`。SETUP 应确认 AVPF。UDP 需要相邻的 RTP、RTCP 服务端端口，直连 TCP 需要相邻且在 0 至 255 范围内的交织通道。播放器使用 SETUP 响应中分配的第二个通道写出复合 RTCP。服务端返回 461 时播放器在同一连接上改用 AVP 再次 SETUP。组播、隧道、SRTP、旧版 FFmpeg 和缺少上述协商的输入采用原有同步帧等待路径。

- `pli_enabled` 对应 `nack pli`。实时播放中，硬解启动门控、暂存或输入队列以及软解显示管线检测到损坏包时，由网络线程在下一次读包前尝试发送 PLI。首个 IDR 损坏也适用。前台显示、Surface 已绑定且管线运行时才允许发送。软解成功入队完整同步帧后取消重试。
- `fir_enabled` 对应 `ccm fir`。硬解首次中途加入视频轨时，门控已开始跳过输入，持续 800 ms 仍在等待首个同步帧才请求 FIR。重发沿用同一命令序号。TCP 仅协商到 PLI 时，加入后缺失参考链也在等待 800 ms 后请求 PLI。若等待期间确认丢包且已协商 PLI，尚在延迟中的加入请求会切换为即时 PLI。仅支持 FIR 的源在播放中丢包时等待自然同步帧。
- 单路请求间隔至少 400 ms，每次等待最多尝试两次。发送窗口从首次允许发送时起算 800 ms，门控接收完整同步包即取消。超时后继续等待自然同步帧，长时间无包或无出图由原有播放恢复策略处理。窗口在读包循环中按单调时钟检查，阻塞期间不补发过期请求。
- `backfill_attempts` 统计低延迟硬解 GL 出画后，为追平 RTSP TCP 集中补包而尝试发送的次数。播放器用已输出帧数估算队列排空时间，超过剩余追平预算时优先请求 PLI，仅有 FIR 时请求 FIR。每次补包最多尝试一次，与丢包和首帧请求共用 400 ms 间隔。成功写出计入 `pli_sent` 或 `fir_sent`，失败计入 `errors`。请求期间继续解码，`pending_fmt` 和 `timeouts` 只统计等待同步帧的恢复窗口。
- `pending_fmt` 为 0、1、4 时分别表示空闲、等待 PLI 恢复、等待 FIR 恢复。`pli_sent`、`fir_sent` 统计本地写出成功次数，`errors`、`last_error` 记录发送失败次数与最近一次返回值，`timeouts` 统计到期的等待窗口，`last_attempt_us` 为最近一次尝试的设备单调时间。硬解可通过 `decoder_recovery` 中的 `wait_us`、`swap_us` 判断实际恢复速度，软解可在逐帧日志中核对 `software_in` 和 `software_swap`。源端日志可核对请求是否到达。

硬解重连后，若首帧常规延期次数已用完、视频包持续到达，且解码器仍因等待初始同步帧而跳过输入，播放器每次最多再等 700 ms。同步帧放行后，异步硬解启动最多可用放行时起的 700 ms。两者共用从恢复后首个视频包算起的 8.5 秒额外等待截止点。该规则仅用于延长常规时限，缺少参数集、发生解码中断或已提交画面时退出。成功恢复以新画面回调为准。

#### 恢复统计

JSON 中的 `recovery` 对象包含恢复运行时信息：

```json
{
  "recovery": {
    "attempt_count": 2,
    "success_count": 4,
    "last_error_code": 5,
    "next_backoff_ms": 1200
  }
}
```

推荐使用强类型接口读取恢复统计：

```java
RecoveryStats recovery = player.getRecoveryStats();
if (recovery != null) {
    Log.d(TAG, "恢复次数=" + recovery.attemptCount
            + ", 成功次数=" + recovery.successCount
            + ", 最近错误=" + recovery.lastErrorCode
            + ", 下次退避=" + recovery.nextBackoffMs + "ms");
}
```

`RecoveryStats` 字段说明：

- `attemptCount`：当前恢复事务已执行的实际尝试次数。
- `successCount`：当前播放会话累计恢复成功次数。
- `lastErrorCode`：最近一次恢复的错误码。
- `nextBackoffMs`：下一次恢复前的等待时间；不在退避等待时为 `0`。

明确不可恢复的错误不会进入无限重试，包括鉴权失败（HTTP 401/403）、参数错误、流不存在、格式/编码不支持和资源分配失败。

### 12.4 进程级运行时方法

```java
StreamPlayerRuntime.setLogLevel(level);
StreamPlayerRuntime.enableLogging(true);
StreamPlayerRuntime.onAppBackground();
StreamPlayerRuntime.onAppForeground();
```

日志和应用前后台通知对进程内的全部播放器生效，应通过 `StreamPlayerRuntime` 设置。

使用带 `LifecycleOwner` 的入口时，SDK 自动处理前后台通知，无需重复调用。未绑定 owner 时，应用按实际前后台状态调用这些方法，并管理播放器与 AI 会话的释放。

---

## 十三、数据模型

### 13.1 `VideoInfo`

说明：播放成功后返回的视频基础信息。

```java
int width = videoInfo.width;
int height = videoInfo.height;
int fps = videoInfo.fps;
String codec = videoInfo.codec;
```

### 13.2 `MediaInfo` 与 `AudioInfo`

`MediaInfo` 表示当前源实际包含的轨道，不等同于 `AudioOptions` 中“是否请求启用音频”的配置：

```java
player.setOnMediaInfoReady(mediaInfo -> {
    if (mediaInfo.hasVideo && mediaInfo.videoInfo != null) {
        VideoInfo video = mediaInfo.videoInfo;
    }
    if (mediaInfo.hasAudio && mediaInfo.audioInfo != null) {
        AudioInfo audio = mediaInfo.audioInfo;
    }
});
```

常用字段：

- `MediaInfo.hasVideo / hasAudio`
- `MediaInfo.videoInfo / audioInfo`，对应轨道不存在时为 `null`
- `MediaInfo.isVideoOnly() / isAudioOnly() / isAudioVideo()`
- `AudioInfo.sampleRate / channels / codec`

### 13.3 `PlayerStateSnapshot`

说明：播放器当前状态快照，适合页面层直接驱动 UI。

常用字段含义：

- `getStreamId()`
  当前流 ID。
- `isCreated()`
  播放会话是否已创建。
- `isReleased()`
  播放器是否已释放。
- `hasSurface()`
  当前是否已绑定有效显示面。
- `isPlaying()`
  当前是否处于播放中。
- `isRecording()`
  当前是否处于录制中。
- `isOperationPending()`
  当前是否有异步操作正在执行。
- `getStreamStateCode()`
  当前播放状态。
- `getLastErrorCode()`
  最近一次错误码。
- `getLastErrorMessage()`
  最近一次错误信息。
- `getCurrentUrl()`
  当前播放源 URL。
- `getLastMediaInfo()`
  最近一次完整媒体轨道信息，尚未收到时为 `null`。
- `getLastVideoInfo()`
  最近一次拿到的视频信息。
- `getVolume()`
  当前播放器实例缓存的音量值，范围 `0.0f ~ 1.0f`；不代表音频已经启用。

### 13.4 `StreamConfig`

说明：播放配置对象，只有在需要调参时才需要显式构造。

核心字段：

- `getUrl()`
  播放地址。
- `getLatencyMode()`
  延迟模式。
- `getVideoOptions()`
  解码与渲染配置；可进一步读取 `getDecodeMode()`、对应渲染模式和软件解码线程数。
- `getAudioOptions()`
  音频开关、主时钟与初始化缓冲。
- `getNetworkOptions()`
  RTSP 传输、连接/读取超时、socket 缓冲、KeepAlive 与代理。
- `getRecoveryOptions()`
  断流恢复模式、最大连续尝试次数、间隔、无包阈值与恢复连接超时。
- `isStartWithoutSurfaceAllowed()`
  是否允许在没有预览 Surface 时开始播放。

### 13.4.1 `RecoveryStats`

说明：当前播放会话的自动恢复运行时快照。通过 `StreamPlayer.getRecoveryStats()` 获取；播放器尚未创建或已经释放时返回 `null`。

字段：

- `attemptCount`：当前恢复事务实际执行的尝试次数。
- `successCount`：恢复成功累计次数。
- `lastErrorCode`：最近恢复错误码。
- `nextBackoffMs`：下一次恢复等待时间。

### 13.5 `StreamStateCode`

说明：播放器状态枚举，可用于更新界面状态或记录播放流程。

常见状态包括：

- `IDLE`
- `READY`
- `CONNECTING`
- `CONNECTED`
- `PLAYING`
- `PAUSED`
- `RECOVERING`
- `STOPPING`
- `ERROR`
- `DISCONNECTED`
- `INITIALIZING`
- `CONFIGURING`
- `CONFIGURED`
- `SURFACE_PENDING`
- `UNKNOWN`

### 13.6 `StreamErrorCode`

说明：播放器错误枚举，可用于分类处理播放失败原因。

常见错误枚举包括：

- `OK`
- `INVALID_ARGUMENT`、`INVALID_PARAMETER`、`INVALID_STATE`
- `NETWORK_TIMEOUT`、`NETWORK_ERROR`、`CONNECTION_FAILED`、`RECONNECTION_FAILED`
- `STREAM_NOT_FOUND`、`STREAM_INFO_FAILED`、`NO_DATA_AVAILABLE`、`BUFFER_TIMEOUT`
- `CODEC_NOT_SUPPORTED`、`DECODE_ERROR`、`DECODE_FAILED`、`RENDER_ERROR`
- `RECORD_ERROR`、[截图错误码](#六截图功能)
- `RESOURCE_LIMIT_EXCEEDED`、`RESOURCE_ALLOCATION_FAILED`、`MEMORY_ALLOCATION_FAILED`
- `INITIALIZATION_ERROR`、`CONFIGURATION_FAILED`、`OPERATION_CANCELLED`、`OPERATION_FAILED`
- `CLEANUP_ERROR`、`CLEANUP_FAILED`、`NOT_INITIALIZED`
- `LICENSE_FILE_MISSING`、`LICENSE_INVALID`、`LICENSE_EXPIRED`、`LICENSE_APP_MISMATCH`
- `LICENSE_STREAM_LIMIT`、`LICENSE_YUV_NOT_ALLOWED`（YUV 导出和 RGB 预处理共用）、`LICENSE_CHECK_FAILED`
- `UNKNOWN_ERROR`、`UNKNOWN`

可用 `getValue()` 获取错误码数值，`fromValue(int)` 将未知数值映射为 `UNKNOWN`；网络类、
终态类和许可证类错误还可分别通过 `isNetworkRelated()`、`isTerminalLike()`、
`isLicenseRelated()` 判断。

### 13.7 `FrameCaptureRequest`

说明：截图请求参数。

常用字段：

- `getTargetWidth()`
  目标宽度。
- `getTargetHeight()`
  目标高度。
- `getQuality()`
  编码质量。
- `getTimeoutMs()`
  超时时间。
- `getOutputPath()`
  输出路径。
- `isReturnBitmap()`
  是否返回 Bitmap。
- `isReturnBytes()`
  是否返回图片字节数组。
- `getImageFormat()`
  图片格式。

### 13.8 `FrameCaptureResult`

说明：截图结果对象。

常用字段：

- `getStreamId()`
  所属流 ID。
- `getWidth() / getHeight()`
  截图尺寸。
- `getTimestampMs()`
  截图编码前的系统时间，单位为 Unix 毫秒。
- `getFramePtsNs()`
  帧时间戳。
- `getOutputPath()`
  输出路径。
- `getImageBytes()`
  图片字节数组。
- `getBitmap()`
  返回位图。
- `getCaptureBackend()`
  截图后端。
- `getCaptureMode()`
  截图模式。

### 13.9 `YuvFrameLease` 与 `LatestYuvFrameSource`

帧字段：`streamId`、`width/height`、`yStride/uvStride`、`pts`（微秒）、`frameIndex`、`format`、只读 `yBuffer/uBuffer/vBuffer`。NV12/NV21 的交错 UV/VU 存放在 uBuffer，vBuffer 为空。必须在 close 前读取，duplicate 不延长生命周期。

Source 每流唯一、最多同时持有两个帧租约。关闭 Source 或播放器后，已获取的帧租约仍需由应用关闭。使用方法见第八章。

### 13.10 `YUVConvertedFrame`

说明：通过 `YUVConverter.convert(YuvFrameLease, YUVPixelFormat)` 得到的独立副本，可在 lease 关闭后持有。

常用字段：

- `width / height`
  分辨率。
- `yStride / uvStride`
  紧凑布局步长。
- `format`
  输出像素格式。
- `yData / uData / vData`
  独立复制后的平面数据。

常用方法：

- `isPlanar() / isSemiPlanar()`
- `getYSize() / getUSize() / getVSize()`
- `toPackedData()`

### 13.11 `YUVPixelFormat`

说明：YUV 像素格式枚举。

常见值：

- `YUV420P`
- `NV12`
- `NV21`
- `UNKNOWN`

### 13.12 `YuvSourceStats`

通过 `LatestYuvFrameSource.getStats()` 查询帧发布、获取、跳帧数量、当前配置和内存使用情况。

### 13.13 `RgbPreprocessConfig`、`LatestRgbFrameSource` 与 `RgbFrameLease`

`RgbPreprocessConfig.builder()` 配置 GPU 缩放、padding 和 RGB/BGR 排列。`LatestRgbFrameSource` 提供 `acquireLatest()`、`isClosed()`、`close()`。

`RgbFrameLease` 提供 `streamId`、`width/height/stride/dataSize`、`sourceWidth/sourceHeight`、`resizedWidth/resizedHeight`、`padLeft/padTop`、`scaleX/scaleY`、`pts`（微秒）、`frameIndex`、`format`、只读 `data`，以及 `isClosed()` / `close()`。缓冲仅在 lease 关闭前有效，详见 [RGB 预处理](#九rgb-预处理模型输入)。

### 13.14 `RgbPerformanceStats`

由 `player.getRgbPerformanceStats()` 获取，包含当前 RGB Source 的累计发布/失败/耗时统计与瞬时持帧数。该对象不是 Source，也不拥有帧内存。字段含义见 RGB 统计一节。

### 13.15 `RtpPushConfig` 与 `RtpPushSource`

`RtpPushConfig.h264()` / `h265()` 创建 RTP 视频输入配置。默认值为：
`payloadType=96`、`clockRate=90000`、`formatParameters=""`、`maxPacketBytes=65507`。
`payloadType` 范围为 `0..127`，`clockRate` 范围为 `1..1000000`，`maxPacketBytes` 范围为
`12..65507`。`formatParameters` 必须是单行可打印 ASCII 文本，例如
`packetization-mode=1;sprop-parameter-sets=...`。

`RtpPushSource.open(config)` 创建本机回环 RTP 输入，调用方必须提交完整 RTP datagram（含
RTP 头），不能只提交 NAL payload。常用方法：

- `getInputUrl()`：返回带内嵌 SDP 的输入地址，用于 `new StreamConfig.Builder(...)`
- `newStreamConfigBuilder()`：直接创建可继续配置的 `StreamConfig.Builder`
- `awaitReceiverReady(player, timeoutMs)`：等待 FFmpeg 打开 RTP 输入，超时范围为 `0..30000ms`
- `pushPacket(byte[])`、`pushPacket(byte[], offset, length)`、`pushPacket(ByteBuffer)`：提交 RTP 包
- `isReceiverReady(player)`、`isClosed()`、`getLocalRtpPort()`、`getConfig()`、`close()`

`pushPacket(ByteBuffer)` 使用 `position..limit` 范围，且不会改变调用方 buffer 的 position。
`awaitReceiverReady(...)` 应在工作线程调用，并可能抛出 `InterruptedException`；`close()` 可重复调用，
播放器释放后应关闭 `RtpPushSource`。

### 13.16 `AudioInfo`、`VideoOptions` 与 `RecoveryOptions`

`AudioInfo` 字段为 `sampleRate`、`channels`、`codec`。`VideoOptions` 可通过
`getDecodeMode()`、`getHardwareRenderMode()`、`getSoftwareRenderMode()` 和
`getSoftwareDecodeThreads()` 查询实际配置。

`RecoveryOptions` 的 `Mode` 为 `DISABLED`、`LIMITED`、`INFINITE`；`maxAttempts(-1)` 表示
无限恢复，`1..20` 表示有限恢复。`builder()` 默认使用 `INFINITE`。

### 13.17 公开枚举的数值转换

`StreamErrorCode` 按本版原生 `ffmpeg::ErrorCode` 对齐。旧版 Java 枚举中 `CLEANUP_ERROR` 为 58，现为 60。`NO_DATA_AVAILABLE` 至 `UNKNOWN_ERROR` 原为 64 至 73，现为 65 至 74。例如 `RecoveryStats.lastErrorCode` 为 66 表示 `CLEANUP_FAILED`。跨版本读取已保存的 Java 枚举数字时需要同时参考生成它的版本。

`StreamConfig.TransportProtocol`、`DecodeMode`、`HardwareRenderMode`、`SoftwareRenderMode`、
`LatencyMode`、`ClockPolicy`、`YUVPixelFormat`、`StreamStateCode` 和 `StreamErrorCode` 均提供
`getValue()`；这些类型均提供 `fromValue(int)`。未知数值会回退到各自定义的安全默认值（状态/错误为
`UNKNOWN`）。

---

## 使用建议

常规播放场景可直接使用：

```java
StreamPlayer player = StreamPlayer.play(this, surfaceView, url);
```

按需使用以下扩展能力：

- 需要调参时，使用 `StreamConfig.Builder`
- 需要监听事件时，使用对应的 `setOnXxx(...)` 方法
- 需要截图、录制、YUV、变换时，再调用对应扩展方法

播放器创建、控制和状态查询均通过 `StreamPlayer` 完成。
