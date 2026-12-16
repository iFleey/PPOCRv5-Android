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

package me.fleey.ppocr.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import me.fleey.ppocr.R
import me.fleey.ppocr.data.CameraDetail
import me.fleey.ppocr.data.OverlayStyle
import me.fleey.ppocr.ocr.Accelerator
import me.fleey.ppocr.ui.component.ConnectedChoice
import me.fleey.ppocr.ui.component.ItemGroup
import me.fleey.ppocr.ui.component.LinkRow
import me.fleey.ppocr.ui.component.Section
import me.fleey.ppocr.ui.component.SliderRow
import me.fleey.ppocr.ui.component.SwitchRow
import me.fleey.ppocr.ui.icon.AppIcons
import kotlin.math.roundToInt

@Composable
fun RecognitionSections(ui: SettingsUiState, onOpenLanguages: () -> Unit, onAccelerator: (Accelerator) -> Unit) {
  Section(stringResource(R.string.settings_section_recognition)) {
    ItemGroup {
      item {
        LinkRow(
          it,
          stringResource(R.string.settings_language),
          onOpenLanguages,
          summary = ui.recognizer?.name,
          icon = AppIcons.Language,
        )
      }
    }
  }
  val selected = ui.settings.detectorAccelerator
  val runsOn = ui.detectorRunsOn
  Section(
    stringResource(R.string.settings_detector_hardware),
    supporting = stringResource(
      if (runsOn != null && runsOn != selected) R.string.settings_detector_fallback else R.string.settings_detector_hardware_summary,
    ),
  ) {
    ConnectedChoice(
      listOf(Accelerator.Gpu, Accelerator.Cpu),
      selected,
      onAccelerator,
      { acceleratorLabel(it) },
      icon = { AppIcons.Chip },
    )
  }
}

@Composable
fun acceleratorLabel(accelerator: Accelerator): String =
  stringResource(if (accelerator == Accelerator.Gpu) R.string.accelerator_gpu else R.string.accelerator_cpu)

@Composable
fun CameraSections(
  detail: CameraDetail,
  readsSmallText: Boolean,
  showPerformance: Boolean,
  onDetail: (CameraDetail) -> Unit,
  onReadsSmallText: (Boolean) -> Unit,
  onShowPerformance: (Boolean) -> Unit,
) {
  Section(
    stringResource(R.string.settings_camera_detail),
    supporting = stringResource(R.string.settings_camera_detail_summary, detail.width, detail.height),
  ) {
    ConnectedChoice(
      CameraDetail.entries,
      detail,
      onDetail,
      label = {
        stringResource(
          when (it) {
            CameraDetail.Fast -> R.string.camera_detail_fast
            CameraDetail.Balanced -> R.string.camera_detail_balanced
            CameraDetail.Detailed -> R.string.camera_detail_detailed
          },
        )
      },
    )
  }
  Section(stringResource(R.string.settings_section_camera)) {
    ItemGroup {
      item {
        SwitchRow(
          it,
          stringResource(R.string.settings_small_text),
          readsSmallText,
          onReadsSmallText,
          summary = stringResource(R.string.settings_small_text_summary),
          icon = AppIcons.Focus,
        )
      }
      item {
        SwitchRow(
          it,
          stringResource(R.string.settings_performance),
          showPerformance,
          onShowPerformance,
          summary = stringResource(R.string.settings_performance_summary),
          icon = AppIcons.Speed,
        )
      }
    }
  }
}

@Composable
fun OverlaySections(style: OverlayStyle, onChange: (OverlayStyle) -> Unit) {
  Section(stringResource(R.string.settings_section_overlay)) {
    ItemGroup {
      item {
        SwitchRow(
          it,
          stringResource(R.string.settings_overlay_text),
          style.showText,
          { v -> onChange(style.copy(showText = v)) },
          icon = AppIcons.TextFields,
        )
      }
      item {
        SwitchRow(
          it,
          stringResource(R.string.settings_overlay_confidence),
          style.showConfidence,
          { v -> onChange(style.copy(showConfidence = v)) },
          icon = AppIcons.Visibility,
        )
      }
      item {
        SliderRow(
          it,
          title = stringResource(R.string.settings_min_confidence),
          summary = stringResource(R.string.settings_min_confidence_summary),
          value = style.minConfidence,
          format = { v -> stringResource(R.string.result_confidence, (v * 100).roundToInt()) },
          onValueChange = { v -> onChange(style.copy(minConfidence = (v * 10).roundToInt() / 10f)) },
          range = 0f..0.9f,
          steps = 8,
        )
      }
    }
  }
}
