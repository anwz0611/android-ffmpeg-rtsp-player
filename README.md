# Android FFmpeg RTSP Player

**中文** · [English](README.en.md) · [产品官网](https://anwz0611.github.io/android-ffmpeg-rtsp-player/) · [API 文档](Android-API-Reference.md) · [版本记录](CHANGELOG.md) · [反馈问题](https://github.com/anwz0611/android-ffmpeg-rtsp-player/issues/new/choose)

**Android 低延迟 RTSP 播放。** 看红色的三位毫秒数。上方是电脑浏览器里的时钟，下方是 MuMu 安卓模拟器里的 Quickstart，正在通过 RTSP 播放同一个桌面。

[![桌面时钟与 Android RTSP 播放画面的同屏录制，上下均完整显示三位毫秒](screenshot/desktop-rtsp.gif)][recording]

**[用自己的摄像头试播 · 下载 APK][quick]** · **[接入 Android · 下载 AAR][aar]** · [完整 AI Demo][full] · [下载 MP4 暂停对照][recording]

录屏使用 v2.0.1 SDK、1080p H.264 桌面流和 [FFmpeg 软解 + OpenGL 渲染](https://anwz0611.github.io/android-ffmpeg-rtsp-player/?protocol=RTSP&decoder=software#start)。[网页时钟](https://time.syiban.com/haomiao.php)按间隔刷新，两处读数的差值仅供直观参考。

个人和企业可免费商用，限同时播放一路。Android 7.0+ · FFmpeg 8.1.4 · arm64-v8a / armeabi-v7a / x86_64

## 先看画面，再接设备

[观看演示录像](https://anwz0611.github.io/android-ffmpeg-rtsp-player/) · [手机扫码安装](https://anwz0611.github.io/android-ffmpeg-rtsp-player/#downloads) · [下载分享海报](https://anwz0611.github.io/android-ffmpeg-rtsp-player/assets/poster-zh.png)

| v2.0.1 下载 | 适合谁 | 包含内容 |
| --- | --- | --- |
| [Quickstart APK][quick] · 20.2 MiB | 想马上试播 | 离线样片、地址播放、中英文界面 |
| [播放器 AAR][aar] · 15.4 MiB | 已有 Android 项目 | 播放核心，无需 AI 插件和模型 |
| [完整 Demo APK][full] · 174.1 MiB | 要评估多路或 AI | 多路预览、截图录像、YUV 取帧、Vulkan 识别和示例模型 |

安装 Quickstart 后点击 **播放离线样片**，观察计时器和帧号。样片通过本机回环送入 H.264 RTP 包，走 FFmpeg 软解和 OpenGL 渲染。它可以验证本地播放流程，画面上的计时器仅显示样片进度。

粘贴自己的 RTSP、RTMP、SRT 或 HTTP(S) 地址，点击 **播放地址** 即可切换到网络播放，默认使用硬解。若样片正常但摄像头打不开，先确认手机能访问摄像头所在网络，再检查端口、路径和账号权限。

<p align="center"><img src="screenshot/quickstart.png" width="680" alt="Quickstart 实测画面，包含样片计时器、帧号和视频地址输入框"></p>

[全部发布文件](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/tag/v2.0.1) · [SHA-256 校验值][checks] · [Quickstart 源码](quickstart/src/main/java/com/jxj/rtsp/quickstart/MainActivity.kt)

## 接入自己的应用

**[在线生成 Kotlin 或 Java 代码](https://anwz0611.github.io/android-ffmpeg-rtsp-player/#start)**。选好协议、解码方式和音频开关，依次复制 Gradle、Manifest 和 Activity 代码。点击「分享这套配置」即可把选项发给同事，无需提供摄像头地址。

[RTSP 走 UDP · Kotlin](https://anwz0611.github.io/android-ffmpeg-rtsp-player/?protocol=RTSP&transport=UDP&language=kt#start) · [SRT 开启音频 · Java](https://anwz0611.github.io/android-ffmpeg-rtsp-player/?protocol=SRT&audio=on&language=java#start) · [HLS 软解](https://anwz0611.github.io/android-ffmpeg-rtsp-player/?protocol=HLS&decoder=software#start)

将 [ffmpegrtsp-lib.aar][aar] 放进 `app/libs/`，设置 `minSdk` 至少为 24。在 `app/build.gradle.kts` 中加入依赖，已有的 AndroidX 和 Material 依赖可复用。AAR 内置 R8 规则。

```kotlin
dependencies {
    implementation(files("libs/ffmpegrtsp-lib.aar"))
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-common:2.8.7")
}
```

在 `AndroidManifest.xml` 的 `<manifest>` 下声明网络权限。

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

下面的 Activity 用 `SurfaceView` 显示视频。将示例地址替换为自己的流地址。

```kotlin
import android.os.Bundle
import android.view.SurfaceView
import androidx.appcompat.app.AppCompatActivity
import com.jxj.ffmpegrtsp.lib.api.StreamPlayer

class PlayerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = SurfaceView(this)
        setContentView(video)
        StreamPlayer.play(this, video, "rtsp://camera.example/live")
    }
}
```

<details>
<summary>Java</summary>

```java
import android.os.Bundle;
import android.view.SurfaceView;
import androidx.appcompat.app.AppCompatActivity;
import com.jxj.ffmpegrtsp.lib.api.StreamPlayer;

public class PlayerActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SurfaceView video = new SurfaceView(this);
        setContentView(video);
        StreamPlayer.play(this, video, "rtsp://camera.example/live");
    }
}
```

</details>

传入 `AppCompatActivity` 作为 `LifecycleOwner` 可自动管理前后台暂停、恢复和销毁。需要提前停止时调用返回对象的 `release()`。默认 RTSP 走 TCP，使用 MediaCodec 硬解，音频关闭。音频、传输模式和断流恢复可通过 [StreamConfig](Android-API-Reference.md#五streamconfig-配置项) 配置。

## 按场景找代码

| 开发场景 | 从这里开始 |
| --- | --- |
| IPC / NVR、无人机图传、机器人回传 | [单路预览、截图、录像和画面变换](app/src/main/java/com/jxj/ffmpegrtspplayer/SinglePlayerActivity.kt) |
| 厂商 SDK、串口或 WebSocket 返回完整 RTP 包 | [将 RTP 包交给 RtpPushSource](quickstart/src/main/java/com/jxj/rtsp/quickstart/OfflineSample.kt) |
| 视频墙、园区多摄像头预览 | [多路播放](app/src/main/java/com/jxj/ffmpegrtspplayer/MultiPlayerActivity.kt) |
| OpenCV 或自研视觉算法 | [YUV 主动取帧](app/src/main/java/com/jxj/ffmpegrtspplayer/YUVTestActivity.kt) · [RGB/BGR 预处理](Android-API-Reference.md#九rgb-预处理模型输入) |
| 边播放边检测 | [OpenGL + YOLOX](app/src/main/java/com/jxj/ffmpegrtspplayer/AiDemoActivity.kt) · [Vulkan + YOLOv8n](app/src/main/java/com/jxj/ffmpegrtspplayer/VulkanAiActivity.kt) · [替换模型](docs/vulkan-ai.md) |

<p align="center"><img src="screenshot/ai.gif" width="400" alt="实时目标检测示例，视频叠加检测框"></p>

- **输入** 支持 RTSP、RTMP、SRT（MPEG-TS）、HTTP(S) 下的 HLS、FLV、MP4 和 RTP 包注入。
- **解码与显示** 支持 H.264/H.265、MediaCodec 硬解、FFmpeg 软解、OpenGL ES 和 Vulkan。Vulkan 要求 Android 8.0+ 及兼容设备，4K 能力取决于硬件和码流。
- **延迟与恢复** 支持自动重连、RTP 损坏检测和 RTCP 反馈。评估端到端延迟时，建议用同一镜头同时拍下源端时钟和播放画面，记录网络、GOP、分辨率、解码模式和设备型号。[独立测试图采样记录](docs/rtsp-clock.md) · [早期时钟录像](screenshot/testv.gif) · [播放统计](Android-API-Reference.md#十二状态与统计)

## 从源码运行示例

使用 JDK 17 和 Android SDK 35。下面的 Git Bash 命令跳过完整 Demo 的大模型，直接编译轻量示例。

```bash
GIT_LFS_SKIP_SMUDGE=1 git clone --depth 1 https://github.com/anwz0611/android-ffmpeg-rtsp-player.git
cd android-ffmpeg-rtsp-player
bash gradlew :quickstart:assembleDebug
```

Windows 也可在仓库根目录运行 `gradlew.bat :quickstart:assembleDebug`。要编译完整 Demo，先安装 Git LFS，执行 `git lfs pull` 拉取 YOLOX-L 权重，再运行 `bash gradlew :app:assembleDebug`。Android Studio 中可直接选择 `quickstart` 或 `app` 运行。

## 授权与联系

- **免费商用** 允许个人和企业同时播放一路，应用、设备和最终用户数量不限。支持软硬解、截图、录像、自动重连及 OpenGL ES / Vulkan 播放。
- **商业授权** 多路并发、YUV 导出、RGB/BGR 模型预处理、GPU 图像获取和 AI 分析输入需单独授权。完整 Demo 的展示授权绑定示例包名与签名。请为自己的应用使用独立签名。
- **代码与组件** 仓库提供示例源码，播放器 SDK 以闭源 AAR 提供，自有代码由作者保留版权。独立的 `libffmpeg.so` 使用 [FFmpeg 8.1.4](licenses/FFmpeg/LICENSE.md)，本构建适用 [LGPL v3 或更高版本](licenses/FFmpeg/COPYING.LGPLv3)。[对应源码、补丁及构建脚本][source] · [OpenSSL](licenses/OpenSSL/LICENSE.txt) · [SRT](licenses/SRT/LICENSE) · [YOLOv8n 示例模型独立许可 AGPL-3.0](licenses/YOLOv8n/README.md)

使用中遇到问题，欢迎[提交 Issue](https://github.com/anwz0611/android-ffmpeg-rtsp-player/issues/new/choose)，请隐藏账号、密码和私有地址。交流与商业授权可加入 **QQ 群 647718711**。如果项目帮你接通了第一路视频，欢迎点一个 Star。

[recording]: https://raw.githubusercontent.com/anwz0611/android-ffmpeg-rtsp-player/main/screenshot/desktop-rtsp.mp4
[quick]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/rtsp-quickstart.apk
[aar]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/ffmpegrtsp-lib.aar
[full]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/app-release.apk
[checks]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/SHA256SUMS.txt
[source]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/ffmpeg-8.1.4-android-source.tar
