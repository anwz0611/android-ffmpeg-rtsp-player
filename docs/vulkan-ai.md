# Vulkan 视频与 AI 识别

示例应用提供两个入口：

- **Vulkan 视频播放**：播放视频、调整播放配置、截图、录制和画面变换。切回前台后继续播放。
- **Vulkan AI 实时识别**：播放视频并显示检测框、类别和置信度。离开页面停止识别，返回后可重新开始。

Vulkan 功能要求 Android 8.0 或更高版本及兼容设备。AI 分析输入需要 SDK 分析功能授权。

## SDK 依赖

`app/libs/ffmpegrtsp-lib.aar` 提供播放器和通用 GPU 图像接口；`ffmpegrtsp-ai-vulkan-ncnn.aar` 提供可选 NCNN GPU 推理。AAR 已包含所需的混淆规则。

仅使用播放器时，无需依赖推理插件或打包模型。已有其他推理框架的应用，可使用 `player.openGpuFrameSource()` 或 RGB/YUV 转换器接入自己的模型。

## 运行内置识别示例

从首页进入“Vulkan AI 实时识别”，输入视频地址，点击“开始识别”。默认使用 YOLOv8n、320×320 输入、80 类、0.25 置信度阈值，每秒最多识别 2 次。可调整识别频率和置信度阈值，设置在下次开始识别时生效。

模型文件位于 `app/src/main/assets/models/vulkan-yolov8n/`。YOLOv8n 模型来自 nihui/ncnn-assets，标签来自 Ultralytics；模型适用 AGPL-3.0，见 [来源和许可](../licenses/YOLOv8n/README.md)。模型许可独立于播放器 SDK 授权，发布自己的应用时可替换成符合自身需求的模型。

## 替换检测模型

本页的检测后处理适用于 YOLOv8 raw DFL 输出：单输入、单输出、DFL bins 为 16，strides 为 8、16、32。使用该格式时，可在“模型 JSON 路径”填写应用可读取的配置文件路径，并设置相应类别数。自有模型不使用内置类别名称，检测框显示类别编号。

JSON 示例：

```json
{
  "schemaVersion": 1,
  "param": "detector.param",
  "weights": "detector.bin",
  "input": "in0",
  "output": "out0",
  "width": 320,
  "height": 320,
  "outputElements": 302400,
  "channelOrder": "RGB",
  "mean": [0, 0, 0],
  "scale": [1, 1, 1],
  "resize": "LETTERBOX",
  "paddingRgb": "727272"
}
```

模型路径相对于 JSON 文件所在目录解析，也可使用绝对路径。输入输出名、尺寸、通道和归一化参数应与模型一致。上面的 `outputElements` 对应 320×320、80 类的示例模型；更换类别数或输入尺寸时需同步修改。

JSON、param 和 bin 均应存放在应用可读取的目录。可将文件放到应用专属目录后填写完整路径；Android 受限存储下，仅有共享存储路径不代表应用有读取权限。

## 接入其他模型或算法

NCNN 插件支持静态三通道 FP32、单输入/单输出模型，算子需支持 GPU。使用分类、OCR 或其他检测输出时，通过 `NcnnGpuProvider<R>` 实现对应后处理；本页的 YOLOv8 解码器属于应用示例，不限制 SDK 的算法类型。

关键接口和启动、停止代码见 [Android API 参考](../Android-API-Reference.md#十vulkan-播放与第三方实时-ai)。示例实现：

- [Vulkan AI 页面](../app/src/main/java/com/jxj/ffmpegrtspplayer/VulkanAiActivity.kt)
- [YOLOv8 后处理](../app/src/main/java/com/jxj/ffmpegrtspplayer/vulkan/YoloV8.java)

停止分析时，先关闭会话，在工作线程等待 `awaitStopped()` 成功后再释放图像 Source 和播放器。使用应用自行持有的模型时，还需释放模型。
