# 更新记录

## [2.0.2](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/tag/v2.0.2) · 2026-12-29

- 新增 `StreamConfig.Builder.preRecordEnabled(false)`。轻量版只做预览，关闭了预录缓存。需要随时开始录像时可保留 SDK 默认设置。
- RTSP 首次打开收到 404 时报告找不到流。已播放的流中断后，重连期间遇到 404 会按恢复策略继续重试。
- 视频首帧确认后再通知播放开始。改进前后台切换、切源、释放及硬解故障恢复期间的回调顺序。
- 录制写入或收尾失败时返回 `RECORD_ERROR`，完整 Demo 跳过失败文件的相册导入。截图失败可按[具体错误码](Android-API-Reference.md#六截图功能)处理。
- 同步更新核心 AAR、轻量版和完整 Demo。更新时请使用本次发布的 [SHA256SUMS.txt](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/download/v2.0.2/SHA256SUMS.txt) 校验下载文件。

## [2.0.1](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases/tag/v2.0.1) · 2026-12-25

### Quickstart 修复 · 2026-12-28

- 修复部分设备播放离线样片时开头黑屏、数秒后才出画面的问题。增大本机 RTP 接收缓冲，避免关键帧分包集中到达时溢出。
- 样片播放期间禁用重复点击，停止或播放结束后可再次试播。
- v2.0.1 更新了 `rtsp-quickstart.apk` 和 `SHA256SUMS.txt`，下载地址不变。SDK、完整 Demo 和 FFmpeg 源码包保持不变。

### 试用与接入

- 新增 [Quickstart](quickstart/src/main/java/com/jxj/rtsp/quickstart/MainActivity.kt) 中英文轻量应用。没有摄像头时可播放 12 秒 H.264 离线样片，也可粘贴 RTSP、RTMP、SRT 和 HTTP(S) 地址。
- 提供 [RTP 包注入示例](quickstart/src/main/java/com/jxj/rtsp/quickstart/OfflineSample.kt)，展示如何等待接收端就绪、按帧率送包及停止播放。
- 发布页单独提供核心 AAR、轻量 APK、完整 Demo APK、FFmpeg 对应源码和 SHA-256 校验文件。新增[英文指南](README.en.md)和[版本化 API 文档](Android-API-Reference.md)。

### 播放核心

- 更新 FFmpeg 至 8.1.4，arm64-v8a、armeabi-v7a、x86_64 的 libffmpeg.so 均采用 16 KB ELF 段对齐。
- 改进 RTSP 建连、超时取消、断流恢复与 TCP 统计。加入 H.264/H.265 RTP 损坏检测，在服务端协商支持时提供 RTCP 关键帧反馈。
- 改进低延迟音画同步及 Surface 释放处理。可通过[状态与统计](Android-API-Reference.md#十二状态与统计)排查卡顿。

### 升级

替换应用的核心 AAR，保留已有包名与自己的签名。使用原生库拆分打包时请同时更新每个目标架构的播放器和 FFmpeg 库。使用可选 AI 插件时，请核对 [Demo 的依赖](app/libs) 和[模型配置](docs/vulkan-ai.md)。单路免费商用及多路、分析输入的授权范围见[首页](README.md)。

[此前发布的版本](https://github.com/anwz0611/android-ffmpeg-rtsp-player/releases)
