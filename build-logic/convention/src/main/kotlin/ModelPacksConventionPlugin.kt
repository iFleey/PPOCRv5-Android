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

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import me.fleey.ppocr.buildlogic.BundleModelPacks
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register

class ModelPacksConventionPlugin : Plugin<Project> {
  override fun apply(target: Project) = with(target) {
    val root = rootProject.layout.projectDirectory
    val bundle = tasks.register<BundleModelPacks>("bundleModelPacks") {
      catalog.set(root.file("models/catalog.json"))
      localDirectory.set(providers.gradleProperty("ppocr.packs").map(root::dir))
      outputDirectory.set(layout.buildDirectory.dir("generated/modelPacks"))
    }
    extensions.configure<ApplicationExtension> {
      // AssetManager.openFd needs an uncompressed model to map it directly from the APK.
      androidResources.noCompress += "tflite"
    }
    extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant ->
      variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleModelPacks::outputDirectory)
    }
  }
}
