package com.storystream.v2.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.storystream.v2.R
import com.storystream.v2.data.settings.AppSettings
import com.storystream.v2.player.PlaybackState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val SpeedPresets = listOf(0.85f, 1.0f, 1.25f, 1.5f, 2.0f)

/** Formats a speed or pitch such as 1.0× or 1.25×. */
internal fun multiplier(value: Float): String =
    String.format(Locale.getDefault(), "%.2f", value).removeSuffix("0") + "×"

/** Rounds a slider position to the nearest 0.05. */
private fun snap(value: Float): Float = (value * 20).roundToInt() / 20f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaybackSettingsSheet(
    state: PlaybackState,
    viewModel: PlayerViewModel,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.player_settings_title), style = MaterialTheme.typography.titleLarge)
            MultiplierSetting(
                label = stringResource(R.string.player_speed),
                value = state.userSpeed,
                range = AppSettings.PLAYBACK_SPEED_RANGE,
                presets = SpeedPresets,
                onChange = viewModel::setSpeed,
                onChangeFinished = viewModel::saveSpeed,
            )
            FontSizeSetting(viewModel)
            TextButton(onClick = viewModel::resetDefaults, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.player_reset_defaults))
            }
        }
    }
}

@Composable
private fun SettingHeader(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun MultiplierSetting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    presets: List<Float>,
    onChange: (Float) -> Unit,
    onChangeFinished: () -> Unit,
) {
    // Keep slider drags local so ExoPlayer/AudioTrack isn't hammered 60 times/sec mid-drag.
    var draggingValue by remember(value) { mutableStateOf<Float?>(null) }
    val displayValue = draggingValue ?: value

    Column {
        SettingHeader(label, multiplier(displayValue))
        Slider(
            value = displayValue,
            onValueChange = { draggingValue = snap(it) },
            onValueChangeFinished = {
                val committed = draggingValue
                draggingValue = null
                if (committed != null) {
                    onChange(committed)
                    onChangeFinished()
                }
            },
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = label },
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { preset ->
                FilterChip(
                    selected = abs(displayValue - preset) < 0.001f,
                    onClick = {
                        draggingValue = null
                        onChange(preset)
                        onChangeFinished()
                    },
                    label = { Text(multiplier(preset)) },
                )
            }
        }
    }
}

@Composable
private fun FontSizeSetting(viewModel: PlayerViewModel) {
    val size = viewModel.fontSizeSp
    val label = stringResource(R.string.player_font_size_label)
    val step = { delta: Int ->
        viewModel.setFontSize(size + delta)
        viewModel.saveFontSize()
    }
    Column {
        SettingHeader(label, stringResource(R.string.player_font_size, size.roundToInt()))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { step(-1) },
                enabled = size > AppSettings.READER_FONT_SIZE_RANGE.start,
            ) {
                Text(stringResource(R.string.player_font_smaller))
            }
            Slider(
                value = size,
                onValueChange = { viewModel.setFontSize(it.roundToInt().toFloat()) },
                onValueChangeFinished = viewModel::saveFontSize,
                valueRange = AppSettings.READER_FONT_SIZE_RANGE,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = label },
            )
            OutlinedButton(
                onClick = { step(1) },
                enabled = size < AppSettings.READER_FONT_SIZE_RANGE.endInclusive,
            ) {
                Text(stringResource(R.string.player_font_larger))
            }
        }
        Text(
            text = stringResource(R.string.player_font_preview),
            style = MaterialTheme.typography.bodyLarge,
            fontSize = size.sp,
            lineHeight = (size * 1.55f).sp,
        )
    }
}
