# PPOCR for Android

[简体中文](README_zh.md)

I wrote this offline [OCR library](ocr) for [Futon](https://github.com/iFleey/Futon). It runs on `arm64-v8a` devices with Android 13 or later.

The app uses PP-OCRv6 by default. You can download [PP-OCRv5 recognizers](https://github.com/iFleey/PPOCR-Android/releases/tag/models-1) for Korean, Thai, and Arabic.

> [!NOTE]
> I wrote about the first version in [Deploying PP-OCRv5 on Android](https://blog.fleey.me/posts/mobile/ppocrv5-android).
>
> In 2024, I moved from the mobile infrastructure team to the programming systems research group at my company.
> I may only update this repository occasionally.

Screenshots from [v1.0.0](https://github.com/iFleey/PPOCR-Android/releases/tag/v1.0.0)

| Camera | Gallery |
| --- | --- |
| ![Camera with detected text](images/Screenshot_1.jpg) | ![Text recognition in the gallery](images/Screenshot_2.jpg) |

## Build

Install Android SDK Platform 37.2 and NDK 30.0.16248370, then set `ANDROID_HOME` to the SDK directory.
See [mise.toml](mise.toml) for the other tools.

```sh
mise exec -- ./gradlew prepareAarSample
mise exec -- ./gradlew -p build/aar-sample installDebug
```

Gradle downloads the two PP-OCRv6 models on the first build.
Use `:app:assembleDebug` for the [camera and gallery app](app).

## Using the AAR

Copy `libs/ocr-release.aar` and `src/main/assets/packs/` from `build/aar-sample` into the same paths in your app module.

```kotlin
android { androidResources.noCompress += "tflite" }

dependencies {
  implementation(files("libs/ocr-release.aar"))
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
  implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
}
```

Use a software `ARGB_8888` bitmap for [still images](samples/aar/src/main/kotlin/me/fleey/ppocr/sample/MainActivity.kt).
For [camera frames](app/src/main/kotlin/me/fleey/ppocr/ui/camera/CameraSession.kt), keep the `ImageProxy` open until `recognize` returns.

## License

Copyright (C) 2025-2026 Fleey. Licensed under the [Apache License 2.0](LICENSE).

## Acknowledgments

Thanks to the [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) team for the [models](tools/models/sources.json).
I used [Zig](https://ziglang.org/) for the [native engine](ocr/native/src) and [LiteRT](https://ai.google.dev/edge/litert)
for inference. The [model tools](tools/models) use [onnx2tf](https://github.com/PINTO0309/onnx2tf) for conversion
and [ONNX Runtime](https://onnxruntime.ai/) for verification.
