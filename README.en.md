# Android FFmpeg RTSP Player

[中文](README.md) · **English** · [Product site](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/) · [API reference in Chinese](Android-API-Reference.md) · [Release notes](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/tag/v2.0.1) · [Report a problem](https://github.com/anwz0611/android-ffmpeg-rtsp-player/issues/new/choose)

**Low-latency RTSP playback on Android.** Watch the red digits. The top clock runs in a desktop browser. Below it, Quickstart plays that same desktop over RTSP in the MuMu Android emulator.

[![Desktop clock and Android RTSP playback in one screen recording, both showing three millisecond digits](screenshot/desktop-rtsp.gif)][recording]

**[Try your camera · APK][quick]** · **[Get the Android AAR][aar]** · [Full AI demo][full] · [Pause the recording · MP4][recording]

We recorded a 1080p H.264 stream with the v2.0.1 SDK and [FFmpeg software decoding with OpenGL](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/?protocol=RTSP&decoder=software#start). The [web clock](https://time.syiban.com/haomiao.php) updates in steps, so the visible gap is approximate.

Free commercial use for one stream at a time. Android 7.0+ · FFmpeg 8.1.4 · arm64-v8a / armeabi-v7a / x86_64

## Pick a download

[Watch both demos](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/) · [Scan a QR code to install on Android](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/#downloads) · [Download the share poster](https://anwz0611.github.io/android-ffmpeg-rtsp-player/assets/poster-en.png)

| v2.0.1 | Best for | What you get |
| --- | --- | --- |
| [Quickstart APK][quick] · 20.2 MiB | Trying playback | Offline sample and URL player in English and Chinese |
| [Core AAR][aar] · 15.4 MiB | Integrating the SDK | Player without AI plugins or model weights |
| [Full demo APK][full] · 174.2 MiB | Evaluating advanced features | Multi-camera preview, recording, YUV frames and Vulkan detection with bundled models |

Install Quickstart and tap **Play offline sample**. The frame number and timer track playback of a silent H.264 stream. The app sends RTP packets over loopback and uses FFmpeg software decoding with OpenGL. The timer shows clip position only.

Paste an RTSP, RTMP, SRT or HTTP(S) URL and tap **Play URL** for hardware decoding. If the sample plays but the camera fails, check that your phone can reach the camera network, then verify the port, stream path and account permissions.

<p align="center"><img src="screenshot/quickstart.png" width="680" alt="Offline RTP playback with a running frame counter and a field for your own URL"></p>

[All release assets](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/tag/v2.0.1) · [SHA-256 checksums][checks] · [Quickstart source](quickstart/src/main/java/com/jxj/rtsp/quickstart/MainActivity.kt)

## Play a stream in your app

**[Generate Kotlin or Java code](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/#start)** for your stream. Choose the transport, decoder and audio settings, then copy the Gradle, manifest and activity snippets. Share a preset without including a camera address.

[RTSP over UDP · Kotlin](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/?protocol=RTSP&transport=UDP&language=kt#start) · [SRT with audio · Java](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/?protocol=SRT&audio=on&language=java#start) · [HLS with software decoding](https://anwz0611.github.io/android-ffmpeg-rtsp-player/en/?protocol=HLS&decoder=software#start)

Save [ffmpegrtsp-lib.aar][aar] in `app/libs/`, set `minSdk` to 24 or higher and add the following to `app/build.gradle.kts`. Reuse compatible AndroidX and Material dependencies if already present. The AAR includes R8 rules.

```kotlin
dependencies {
    implementation(files("libs/ffmpegrtsp-lib.aar"))
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-common:2.8.7")
}
```

Declare network access under `<manifest>` in `AndroidManifest.xml`.

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

Replace the URL in this activity with your stream address.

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

Passing the activity as a `LifecycleOwner` handles pause, resume and release on destruction. Call `release()` on the returned player to stop earlier. RTSP uses TCP by default, with MediaCodec hardware decoding and audio off. See the [single-stream example](app/src/main/java/com/jxj/ffmpegrtspplayer/SinglePlayerActivity.kt) for audio, transport and recovery settings.

## Explore the examples

| Use case | Source |
| --- | --- |
| IP camera, drone or robot video | [Preview, capture, record and transform video](app/src/main/java/com/jxj/ffmpegrtspplayer/SinglePlayerActivity.kt) |
| Complete RTP packets from a vendor SDK, serial port or WebSocket | [Feed packets into RtpPushSource](quickstart/src/main/java/com/jxj/rtsp/quickstart/OfflineSample.kt) |
| Multi-camera wall | [Play multiple streams](app/src/main/java/com/jxj/ffmpegrtspplayer/MultiPlayerActivity.kt) |
| Computer vision | [Pull YUV frames](app/src/main/java/com/jxj/ffmpegrtspplayer/YUVTestActivity.kt) · [RGB/BGR preprocessing](Android-API-Reference.md#九rgb-预处理模型输入) |
| Object detection | [OpenGL + YOLOX](app/src/main/java/com/jxj/ffmpegrtspplayer/AiDemoActivity.kt) · [Vulkan + YOLOv8n](app/src/main/java/com/jxj/ffmpegrtspplayer/VulkanAiActivity.kt) · [Model configuration](docs/vulkan-ai.md) |

<p align="center"><img src="screenshot/ai.gif" width="400" alt="Object detection overlays on a live video feed"></p>

- **Inputs** include RTSP, RTMP, SRT with MPEG-TS, HLS, FLV and MP4 over HTTP(S), and RTP packet injection.
- **Video** supports H.264/H.265, MediaCodec and FFmpeg decoding, OpenGL ES and Vulkan. Vulkan requires Android 8.0+ and compatible hardware. Check 4K playback on your target device.
- **Live playback** includes reconnection, RTP damage detection and RTCP feedback. To measure end-to-end latency, film a source clock and the playback screen together. Record the device, network, GOP, resolution and decoder mode alongside the result. [Separate test-pattern measurements](docs/rtsp-clock.md#english) · [Earlier clock recording](screenshot/testv.gif)

## Build the examples

Use JDK 17 and Android SDK 35. In Bash, skip the large model download for Quickstart.

```bash
GIT_LFS_SKIP_SMUDGE=1 git clone --depth 1 https://github.com/anwz0611/android-ffmpeg-rtsp-player.git
cd android-ffmpeg-rtsp-player
bash gradlew :quickstart:assembleDebug
```

On Windows, run `gradlew.bat :quickstart:assembleDebug` from the project root. For the full demo, install Git LFS, run `git lfs pull` to fetch YOLOX-L weights, then run `bash gradlew :app:assembleDebug`. You can also select `quickstart` or `app` in Android Studio.

## Licensing and support

- Individuals and businesses may play one stream at a time for free, with no limits on apps, devices or end users. This includes screenshots, recording, reconnection and OpenGL ES / Vulkan playback.
- Concurrent streams, YUV export, RGB/BGR preprocessing, GPU frame access and AI input require a commercial license. The full demo license is tied to its package and signature. Use your own signing key for production.
- This repository contains sample source code and a proprietary player SDK distributed as an AAR. The author retains copyright in the project's own code. The separate [FFmpeg 8.1.4](licenses/FFmpeg/LICENSE.md) library is built under [LGPL v3 or later](licenses/FFmpeg/COPYING.LGPLv3). [Sources, patches and build scripts][source] · [OpenSSL](licenses/OpenSSL/LICENSE.txt) · [SRT](licenses/SRT/LICENSE) · [YOLOv8n model license, AGPL-3.0](licenses/YOLOv8n/README.md)

[Report an issue](https://github.com/anwz0611/android-ffmpeg-rtsp-player/issues/new/choose) with credentials and private URLs removed. For licensing and support, join QQ group **647718711**. If the sample helped you get your first stream running, a Star helps other Android developers find it.

[recording]: https://raw.githubusercontent.com/anwz0611/android-ffmpeg-rtsp-player/main/screenshot/desktop-rtsp.mp4
[quick]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/rtsp-quickstart.apk
[aar]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/ffmpegrtsp-lib.aar
[full]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/app-release.apk
[checks]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/SHA256SUMS.txt
[source]: https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.1/ffmpeg-8.1.4-android-source.tar
