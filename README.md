# PPOCR for Android

[简体中文](README_zh.md)

I wrote the original OCR code for [Futon](https://github.com/iFleey/Futon) and later split it out into this repository.
The [library](ocr) runs PP-OCRv6 with LiteRT. The [sample app](app) uses CameraX and Compose.

> [!NOTE]
> I wrote about the first version in [Deploying PP-OCRv5 on Android](https://blog.fleey.me/posts/mobile/ppocrv5-android).
>
> In 2024, I moved from our internal mobile infrastructure team to the programming systems group at our research
> institute. I now study programming languages and compilers, so I may only update this repository occasionally.

Screenshots from [v1.0.0](https://github.com/iFleey/PPOCRv5-Android/releases/tag/v1.0.0)

| Camera                                                | Gallery                                                     |
|-------------------------------------------------------|-------------------------------------------------------------|
| ![Camera with detected text](images/Screenshot_1.jpg) | ![Text recognition in the gallery](images/Screenshot_2.jpg) |

## Build

The app runs on arm64-v8a devices with Android 13 or later. Install Android SDK Platform 37.2 and NDK 30.0.16248370.
See [mise.toml](mise.toml) for the other tools.

```sh
mise exec -- uv run tools/models/build.py build/local-packs
mise exec -- ./gradlew -Pppocr.packs=build/local-packs :app:assembleDebug
```

The first command builds the bundled detector and recognizer. Rerun it when the models change. To convert a single
model, pass its [ID](tools/models/sources.json) after the output directory, for example `ppocr-v5-korean-rec`.

## Kotlin

Call this from a coroutine with a software `ARGB_8888` bitmap. Reuse the engine when reading multiple images.

```kotlin
val packs = PackStore(context).list()
val detector = packs.first { it.info.kind == PackKind.Detector }
val recognizer = packs.first { it.info.kind == PackKind.Recognizer }

OcrEngine.create(detector, recognizer).use { engine ->
  val result = engine.recognize(OcrImage.Bitmap(bitmap))
  println(result.text)
}
```

Use `OcrMode.Preview` for camera frames. Keep the `ImageProxy` open until `recognize` finishes reading its YUV buffers.
See [CameraSession.kt](app/src/main/kotlin/me/fleey/ppocr/ui/camera/CameraSession.kt).

See [CONTRIBUTING.md](CONTRIBUTING.md) for tests and release instructions.

## License

Copyright (C) 2025-2026 Fleey

The OCR library, sample app and model conversion tools are licensed under the
[Apache License, Version 2.0](LICENSE).

## Acknowledgments

- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) provides the PP-OCRv6 models and the PP-OCRv5 recognizers
  for Korean, Thai and Arabic. [sources.json](tools/models/sources.json) lists the exact revisions.
- The [native OCR engine](ocr/native/src) is written in [Zig](https://ziglang.org/). It samples images, extracts
  text boxes and decodes CTC output.
- [LiteRT](https://ai.google.dev/edge/litert) runs the detector and recognizer on Android.
- The [model tools](tools/models) use [onnx2tf](https://github.com/PINTO0309/onnx2tf) for conversion and
  [ONNX Runtime](https://onnxruntime.ai/) to compare the converted models with the originals.
