/*
 * Copyright (C) 2025-2026 Fleey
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
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.kotlin.android) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.kotlin.serialization) apply false
}

tasks.register<Sync>("prepareAarSample") {
  dependsOn(":ocr:assembleRelease", ":app:bundleModelPacks")
  into(layout.buildDirectory.dir("aar-sample"))
  from("samples/aar") { include("*.gradle.kts", "src/**") }
  from("gradlew", "gradlew.bat", "LICENSE")
  from("gradle") {
    include("libs.versions.toml", "gradle-daemon-jvm.properties", "wrapper/gradle-wrapper.*")
    into("gradle")
  }
  from("ocr/build/outputs/aar/ocr-release.aar") { into("libs") }
  from("app/src/main/res") {
    include("drawable/ic_launcher_*.xml", "mipmap-anydpi/ic_launcher.xml")
    into("src/main/res")
  }
  into("src/main/assets") {
    from("app/build/generated/modelPacks", "app/src/androidTest/assets/page.png")
  }
}
