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

import com.android.build.api.variant.AndroidComponentsExtension
import me.fleey.ppocr.buildlogic.ABI
import me.fleey.ppocr.buildlogic.BuildZigLibrary
import me.fleey.ppocr.buildlogic.ExtractNativeLibraries
import me.fleey.ppocr.buildlogic.libs
import me.fleey.ppocr.buildlogic.version
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register

// Only the native libraries are needed. Skip the AARs' transitive JVM dependencies.
class ZigNativeConventionPlugin : Plugin<Project> {
  override fun apply(target: Project) = with(target) {
    val runtime = listOf("litert", "litert-gpu").map { libs.findLibrary(it).get() }
    val linkLibraries = configurations.register("liteRtLinkLibraries") {
      isCanBeConsumed = false
      isTransitive = false
    }
    runtime.forEach { library ->
      dependencies.addProvider(
        linkLibraries.name,
        library.map { "${it.module}:${it.versionConstraint.requiredVersion}@aar" },
      )
    }
    val extract = tasks.register<ExtractNativeLibraries>("extractLiteRtLibraries") {
      archives.from(linkLibraries)
      outputDirectory.set(layout.buildDirectory.dir("intermediates/litert"))
    }

    val zig = providers.gradleProperty("zig.path").orElse("zig")
    val zigVersion = providers.exec { commandLine(zig.get(), "version") }.standardOutput.asText.map(String::trim)
    val androidComponents = extensions.getByName("androidComponents") as AndroidComponentsExtension<*, *, *>
    androidComponents.onVariants(androidComponents.selector().all()) { variant ->
      val build = tasks.register<BuildZigLibrary>("buildZigLibrary${variant.name.replaceFirstChar(Char::uppercase)}") {
        val native = layout.projectDirectory.dir("native")
        sources.from(native.asFileTree.matching { exclude(".zig-cache/**", "zig-out/**") })
        projectDirectory.set(native)
        linkDirectory.set(extract.flatMap { it.outputDirectory.dir(ABI) })
        ndkDirectory.set(androidComponents.sdkComponents.ndkDirectory)
        ndkVersion.set(libs.version("ndk"))
        this.zig.set(zig)
        this.zigVersion.set(zigVersion)
        optimize.set(if (variant.buildType == "release") "ReleaseFast" else "ReleaseSafe")
        cacheDirectory.set(layout.buildDirectory.dir("zig-cache"))
        outputDirectory.set(layout.buildDirectory.dir("intermediates/zig/${variant.name}"))
      }
      variant.sources.jniLibs?.addGeneratedSourceDirectory(build, BuildZigLibrary::outputDirectory)
      variant.sources.jniLibs?.addGeneratedSourceDirectory(extract, ExtractNativeLibraries::outputDirectory)
    }
  }
}
