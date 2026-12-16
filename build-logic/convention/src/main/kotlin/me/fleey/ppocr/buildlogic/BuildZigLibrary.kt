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

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import javax.inject.Inject

// Cache by Zig and NDK version so local installation paths can differ.
@CacheableTask
abstract class BuildZigLibrary : DefaultTask() {
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val sources: ConfigurableFileCollection

  @get:Internal
  abstract val projectDirectory: DirectoryProperty

  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.NAME_ONLY)
  abstract val linkDirectory: DirectoryProperty

  @get:Internal
  abstract val ndkDirectory: DirectoryProperty

  @get:Input
  abstract val ndkVersion: Property<String>

  @get:Internal
  abstract val zig: Property<String>

  @get:Input
  abstract val zigVersion: Property<String>

  @get:Input
  abstract val optimize: Property<String>

  @get:Internal
  abstract val cacheDirectory: DirectoryProperty

  @get:OutputDirectory
  abstract val outputDirectory: DirectoryProperty

  @get:Inject
  protected abstract val execOperations: ExecOperations

  @TaskAction
  fun build() {
    val output = outputDirectory.get().asFile
    output.deleteRecursively()
    execOperations.exec {
      workingDir = projectDirectory.get().asFile
      commandLine(
        zig.get(), "build",
        "-Doptimize=${optimize.get()}",
        "-Dndk=${ndkDirectory.get().asFile}",
        "-Dlitert-lib=${linkDirectory.get().asFile}",
        "--prefix", output.path,
        "--prefix-lib-dir", ABI,
        "--cache-dir", cacheDirectory.get().asFile.path,
      )
    }
  }
}
