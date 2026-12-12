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

plugins {
  `kotlin-dsl`
}

dependencies {
  compileOnly(libs.android.gradle)
  compileOnly(libs.kotlin.gradle)
  compileOnly(libs.kotlin.compose.gradle)
  compileOnly(libs.kotlin.serialization.gradle)
}

gradlePlugin {
  plugins {
    register("androidApplication") {
      id = "ppocr.android.application"
      implementationClass = "AndroidApplicationConventionPlugin"
    }
    register("androidLibrary") {
      id = "ppocr.android.library"
      implementationClass = "AndroidLibraryConventionPlugin"
    }
    register("zigNative") {
      id = "ppocr.zig.native"
      implementationClass = "ZigNativeConventionPlugin"
    }
    register("modelPacks") {
      id = "ppocr.model.packs"
      implementationClass = "ModelPacksConventionPlugin"
    }
  }
}
