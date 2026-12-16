# Contributing to PPOCR for Android

Please [open an issue](https://github.com/iFleey/PPOCRv5-Android/issues) before sending a pull request to `dev` and
follow the [code of conduct](CODE_OF_CONDUCT.md).

For an OCR bug, include the mode, expected text and actual output. Keep spaces and punctuation intact. A small image
that reproduces the error helps, especially for rotated text or lines that cross tile boundaries. Remove private details
before posting it.

For camera problems, include the phone model, Android version, lens, target resolution and whether **Small text** was
on. Note what happened after switching tabs or resuming the app.

## Checks

[Build the bundled packs](README.md#build) once, then run the checks from the project root. The Zig tests also run
without the Android SDK or models.

```sh
mise exec -- actionlint
mise exec -- ruff check tools/models
mise exec -- ruff format --check tools/models
(
  cd ocr/native
  mise exec -- zig fmt --check build.zig build.zig.zon src
  mise exec -- zig build test
  mise exec -- zig build test -Doptimize=ReleaseFast
)
mise exec -- ./gradlew -Pppocr.packs=build/local-packs \
  :app:assembleDebug :app:assembleDebugAndroidTest \
  :app:assembleRelease :ocr:assembleRelease :app:lintDebug :ocr:lintDebug
```

Run the image tests on an arm64 device with Android 13 or later and the default model packs.

```sh
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w \
  me.fleey.ppocr.test/androidx.test.runner.AndroidJUnitRunner
```

For performance changes, compare the same images, packs and build type on one phone. Report the detector backend,
warm-up and sample counts, and any text or box changes. Engine timings exclude Kotlin parsing and drawing.

## Model packs

[tools/models/sources.json](tools/models/sources.json) pins the upstream files. Under `distribution`, `bundled` selects
the packs in the APK and `downloadable` lists the other languages.

Run [Model packs](.github/workflows/models.yml) with a fresh tag such as `models-1`. Leave **publish** off to inspect
the ZIPs and catalog first. The workflow compares tensors with ONNX Runtime. Check the decoded text on images in each
language as well.

To publish, run the workflow on the default branch with **publish** enabled. Commit the
published [catalog.json](models/catalog.json) before tagging the app. Keep old releases available to installed apps.

## Library and app releases

The [Android workflow](.github/workflows/build.yml) builds the AAR and sample APK on pushes and pull requests to `dev`
and `main`. Merge `dev` into `main` before tagging a release.

For a new signing identity, use an RSA-4096 key in a PKCS12 keystore and keep an offline backup. Set `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` in the `release`
environment. [apksigner](https://developer.android.com/tools/apksigner) selects the signature scheme from the APK's
minimum SDK.

Push a tag matching [versionName](app/build.gradle.kts), such as `v2.0.0-rc.1` for a prerelease or `v2.0.0` for a stable
release. Gradle fetches every published pack before the signing job runs. The release includes the AAR, signed APK and
SHA-256 checksums.

The AAR contains the native libraries. Consumers supply the model packs and the coroutine and serialization dependencies
listed in [ocr/build.gradle.kts](ocr/build.gradle.kts).

## Formatting and attribution

Follow [.editorconfig](.editorconfig) for Kotlin and XML. Use `zig fmt` for Zig and
the [Ruff configuration](tools/models/ruff.toml) for the Python scripts. Keep unrelated formatting changes out of your
pull request.

Contributions are licensed under the [Apache License 2.0](LICENSE).

- Keep the original copyright year for minor edits. Use a range for substantial changes in a later year. Avoid
  repository-wide year updates.
- For original source files, use the [license header](app/LICENSE_HEADER_APACHE2.txt) with the current year and your
  name.
- When updating a project header, list up to three authors. For longer lists, keep the first two names and add "and
  contributors".
- Preserve third-party copyright and license notices. Do not add yourself to the original copyright line. A separate
  modification note is fine.
- Git records authorship for documentation, configuration and typo fixes. These edits need no new header.
