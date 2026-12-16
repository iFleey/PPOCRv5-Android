/*
 * Copyright (C) 2026 Fleey
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

buildscript {
  dependencies {
    constraints {
      classpath(libs.bcpkix)
      classpath(libs.commons.lang3)
      classpath(libs.guava)
    }
  }
}

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android) apply false
}

android {
  namespace = "me.fleey.ppocr.sample"
  compileSdk = libs.versions.compileSdk.get().toInt()
  compileSdkMinor = libs.versions.compileSdkMinor.get().toInt()

  defaultConfig {
    minSdk = libs.versions.minSdk.get().toInt()
    targetSdk = compileSdk
  }
  androidResources.noCompress += "tflite"

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
    }
  }
}

dependencies {
  constraints {
    add("androidLintTool", libs.bcpkix)
    add("androidLintTool", libs.commons.lang3)
    add("androidLintTool", libs.guava)
  }
  implementation(files("libs/ocr-release.aar"))
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.serialization.json)
}
