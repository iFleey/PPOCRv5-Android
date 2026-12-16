# PPOCR for Android

[English](README.md)

这套 OCR 最早是给 [Futon](https://github.com/iFleey/Futon) 写的，后来我把它单独整理成了这个项目。[OCR 库](ocr)用 LiteRT 运行
PP-OCRv6，[示例应用](app)用的是 CameraX 和 Compose。

> [!NOTE]
> 早期的实现见[《端侧 OCR 的实践：PP-OCRv5 在 Android 上的原生部署》](https://blog.fleey.me/posts/mobile/ppocrv5-android)。
>
> 2024 年，我从公司内部的移动端基础设施团队转到了研究院的编程系统部门。现在主要研究编程语言和编译器，这个仓库可能不会经常更新。

[v1.0.0](https://github.com/iFleey/PPOCRv5-Android/releases/tag/v1.0.0) 截图

| 相机                                     | 图库                                     |
|------------------------------------------|------------------------------------------|
| ![相机实时识别](images/Screenshot_1.jpg) | ![图库文字识别](images/Screenshot_2.jpg) |

## 构建

支持 Android 13 及以上的 arm64-v8a 设备。安装 Android SDK Platform 37.2 和 NDK
30.0.16248370，其余工具的版本见 [mise.toml](mise.toml)。

```sh
mise exec -- uv run tools/models/build.py build/local-packs
mise exec -- ./gradlew -Pppocr.packs=build/local-packs :app:assembleDebug
```

第一条命令生成内置的检测包和识别包，模型没变就不用重跑。
单独转换其他语言的模型时，在输出目录后加上[模型 ID](tools/models/sources.json)，例如 `ppocr-v5-korean-rec`。

## 调用

在协程里传入软件解码的 `ARGB_8888` 位图。连续识别多张图片时，复用同一个引擎。

```kotlin
val packs = PackStore(context).list()
val detector = packs.first { it.info.kind == PackKind.Detector }
val recognizer = packs.first { it.info.kind == PackKind.Recognizer }

OcrEngine.create(detector, recognizer).use { engine ->
  val result = engine.recognize(OcrImage.Bitmap(bitmap))
  println(result.text)
}
```

相机预览用 `OcrMode.Preview`。传入 YUV 帧时，等 `recognize` 结束再关闭 `ImageProxy`。
参见 [CameraSession.kt](app/src/main/kotlin/me/fleey/ppocr/ui/camera/CameraSession.kt)。

测试和发布步骤见[贡献指南](CONTRIBUTING.md)。

## 许可证

Copyright (C) 2025-2026 Fleey

OCR 库、示例应用和模型转换工具均以 [Apache License 2.0](LICENSE) 发布。

## 致谢

- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) 提供了 PP-OCRv6 模型，以及韩语、泰语和阿拉伯语的
  PP-OCRv5 识别模型。各模型的来源和版本见 [sources.json](tools/models/sources.json)。
- [原生 OCR 引擎](ocr/native/src)用 [Zig](https://ziglang.org/) 编写，负责图像采样、文本框提取和 CTC 解码。
- [LiteRT](https://ai.google.dev/edge/litert) 在 Android 设备上运行检测和识别模型。
- [构建脚本](tools/models)用 [onnx2tf](https://github.com/PINTO0309/onnx2tf) 转换模型，
  再用 [ONNX Runtime](https://onnxruntime.ai/) 运行原模型，比对转换前后的输出。
