package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.FilterChip

/** The caption format choice in full Settings, with its one-line hint. */
@Composable
internal fun CaptionFormatSettings(
    format: CaptionFormat,
    onChange: (CaptionFormat) -> Unit,
) {
    Text(stringResource(R.string.settings_caption_format_title), style = MaterialTheme.typography.titleSmall)
    CaptionFormat.entries.forEach { option ->
        FilterChip(
            selected = format == option,
            onClick = { onChange(option) },
            label = { Text(stringResource(option.labelRes)) },
            modifier = Modifier.testTag("caption_format_${option.storageValue}"),
        )
    }
    Text(
        stringResource(R.string.settings_caption_format_hint),
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Compact one-tap Short paired phrases / Whole sentence chips for the subtitle panel's gear popup. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickCaptionFormatRow(
    format: CaptionFormat,
    onChange: (CaptionFormat) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().testTag("quick_caption_format"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.settings_caption_format_title), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CaptionFormat.entries.forEach { option ->
                val selected = format == option
                FilterChip(
                    selected = selected,
                    onClick = { onChange(option) },
                    label = { Text(stringResource(option.labelRes)) },
                    leadingIcon =
                        if (selected) {
                            {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            }
                        } else {
                            null
                        },
                    modifier = Modifier.testTag("quick_caption_format_${option.storageValue}"),
                )
            }
        }
    }
}
