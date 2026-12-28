# 本机 RTSP 测试图采样 · Quickstart v2.0.1

[查看测试图动图](../screenshot/rtsp-clock-zh.gif) · [English](#english) · [完整采样表](rtsp-clock.csv) · [下载同款 APK](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/rtsp-quickstart.apk)

这组数据来自本机生成的测试图，首页的桌面录屏采用了另一条 RTSP 流和软解配置。

测试图动图第一帧中，视频源显示 **11.329 秒**，Android 播放画面显示 **11.262 秒**，相差 **67 毫秒**。下图是此次采样的完整模拟器截图。对照圆盘里的帧号，源端是 596，播放端是 592。

![第 1 次采样的 Quickstart 原始画面，右侧时间 11.262 秒，帧号 0592](../screenshot/rtsp-clock-quickstart.png)

| 约 10 秒内的 200 次采样 | 中位数 | P95 | 最大值 |
| --- | ---: | ---: | ---: |
| 画面时钟差 | 67 ms | 114 ms | 240 ms |
| 帧号差 | 4 帧 | 5 帧 | 5 帧 |

**如何读图**　左侧是截取模拟器画面时，电脑上最近开始生成的源帧。右侧是从 Quickstart 播放窗口截取的画面。源端在编码前写入单调时钟读数、帧号和对应的二进制色块。两侧用同一台电脑的时基，无需对齐 Android 系统时钟。

**如何复核**　[采样表](rtsp-clock.csv)中，`source_ms − android_ms` 得到时钟差，`source_frame − android_frame` 得到帧差。推流帧间隔会波动，所以直接相减时间戳。第 188 次采样升至 240 ms，整段动图保留了这次波动。P95 取 200 个数从小到大排序后的第 190 个。

**运行条件**　2026-12-28，同一台 Windows 电脑上用 FFmpeg / libx264 生成 1280×720 H.264 测试图，目标 60 fps，采样期间约 58.2 fps。`ultrafast`、`zerolatency`、GOP 60、无 B 帧。MediaMTX 1.17.0 经 RTSP/TCP 和 ADB 端口反向转发传给 MuMu 里的 Android 12 x86_64。使用 v2.0.1 发布版 Quickstart 默认网络播放配置，播放稳定后每约 50 ms 截取一次模拟器画面。

**适用范围**　这里测的是采样时两幅画面相差多久。结果包含本机编码、传输和模拟器播放的影响。测试没有经过真实摄像头采集、无线网络或实体屏幕，不能据此推算真机端到端延迟。要验证自己的设备，可以让摄像头对准毫秒计时器，再用另一台设备把计时器与播放屏幕拍进同一画面。

## English

[View the test pattern](../screenshot/rtsp-clock-en.gif) · [Full Quickstart screenshot](../screenshot/rtsp-clock-quickstart.png) · [All 200 samples](rtsp-clock.csv) · [Download the APK](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/rtsp-quickstart.apk)

These measurements use a locally generated test pattern. The desktop recording on the project homepage uses a separate RTSP stream and software decoding.

In the first sample, the source shows **11.329 s** at frame **596**. Quickstart shows **11.262 s** at frame **592**. The clocks differ by **67 ms**.

| 200 samples over about 10 seconds | Median | P95 | Maximum |
| --- | ---: | ---: | ---: |
| Clock gap | 67 ms | 114 ms | 240 ms |
| Frame gap | 4 frames | 5 frames | 5 frames |

**Reading the animation.** The left panel shows the latest source frame whose generation had started when capture began. The right panel is a crop of the Android emulator display. The source stamps each frame with the host’s monotonic time, a frame number and matching binary blocks before encoding. Both panels use the same time base.

**Checking the numbers.** Subtract `android_ms` from `source_ms` and `android_frame` from `source_frame` in the [CSV](rtsp-clock.csv). Frame intervals vary, so the clock gap comes directly from the timestamps. The animation includes the spike to 240 ms at sample 188. P95 is the 190th value in ascending order.

**Setup.** On December 28, 2026, one Windows PC generated a 1280×720 H.264 test pattern with FFmpeg and libx264 at a target of 60 fps, averaging about 58.2 fps during capture. Encoder settings were `ultrafast`, `zerolatency`, GOP 60 and no B-frames. MediaMTX 1.17.0 served RTSP over TCP via ADB reverse forwarding to MuMu running Android 12 x86_64. The v2.0.1 Quickstart release used its default URL playback settings. Capture started after warm-up and sampled the emulator roughly every 50 ms.

**Scope.** This comparison includes local encoding, transport and emulator playback. It excludes camera capture, wireless networking and physical display latency. For a glass-to-glass measurement, point your camera at a millisecond timer and film the timer and your phone’s playback screen together.
