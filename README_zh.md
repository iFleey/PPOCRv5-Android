# PPOCR for Android

[English](README.md)

这个 [OCR 库](ocr)最早是我给 [Futon](https://github.com/iFleey/Futon) 写的。它在手机上离线运行 PP-OCRv6，支持 Android 13 及以上的 `arm64-v8a` 设备。

> [!NOTE]
> 早期实现见[《端侧 OCR 的实践：PP-OCRv5 在 Android 上的原生部署》](https://blog.fleey.me/posts/mobile/ppocrv5-android)。
>
> 2024 年我从公司的移动端基础设施团队转到编程系统部门做研究，可能没法经常更新这个仓库。

[v1.0.0](https://github.com/iFleey/PPOCRv5-Android/releases/tag/v1.0.0) 截图

| 相机 | 图库 |
| --- | --- |
| ![相机实时识别](images/Screenshot_1.jpg) | ![图库文字识别](images/Screenshot_2.jpg) |

## 构建

安装 Android SDK Platform 37.2 和 NDK 30.0.16248370，把 `ANDROID_HOME` 指向 SDK 目录。其余工具见 [mise.toml](mise.toml)。

```sh
mise exec -- uv run tools/models/build.py build/local-packs
mise exec -- ./gradlew -Pppocr.packs=build/local-packs prepareAarSample
mise exec -- ./gradlew -p build/aar-sample installDebug
```

[相机和图库](app)用 `:app:assembleDebug` 构建。

## 接入 AAR

把 `build/aar-sample` 里的 `libs/ocr-release.aar` 和 `src/main/assets/packs/` 原样复制到应用模块。

```kotlin
android { androidResources.noCompress += "tflite" }

dependencies {
  implementation(files("libs/ocr-release.aar"))
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
  implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
}
```

识别[图片](samples/aar/src/main/kotlin/me/fleey/ppocr/sample/MainActivity.kt)时用软件解码的 `ARGB_8888` 位图。
处理[相机帧](app/src/main/kotlin/me/fleey/ppocr/ui/camera/CameraSession.kt)时，等 `recognize` 返回再关闭 `ImageProxy`。

## 许可证

Copyright (C) 2025-2026 Fleey，采用 [Apache License 2.0](LICENSE)。

## 致谢

感谢 [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) 团队开源[检测和识别模型](tools/models/sources.json)。
我用 [Zig](https://ziglang.org/) 写了[原生引擎](ocr/native/src)，用 [LiteRT](https://ai.google.dev/edge/litert) 做推理。
[模型转换和校验](tools/models)用到了 [onnx2tf](https://github.com/PINTO0309/onnx2tf) 和 [ONNX Runtime](https://onnxruntime.ai/)。
