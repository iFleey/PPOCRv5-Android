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

package me.fleey.ppocr.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

internal val Project.libs: VersionCatalog
  get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.version(alias: String): String = findVersion(alias).get().requiredVersion

internal const val ABI = "arm64-v8a"

internal fun Project.configureAndroid(android: CommonExtension) {
  dependencies.constraints.add("androidLintTool", libs.findLibrary("bcpkix").get())
  dependencies.constraints.add("androidLintTool", libs.findLibrary("commons-lang3").get())

  val java = JavaVersion.toVersion(libs.version("jvm"))
  android.compileSdk = libs.version("compileSdk").toInt()
  android.compileSdkMinor = libs.version("compileSdkMinor").toInt()
  android.ndkVersion = libs.version("ndk")
  android.defaultConfig.minSdk = libs.version("minSdk").toInt()
  android.defaultConfig.ndk.abiFilters += ABI
  android.compileOptions.sourceCompatibility = java
  android.compileOptions.targetCompatibility = java
}
