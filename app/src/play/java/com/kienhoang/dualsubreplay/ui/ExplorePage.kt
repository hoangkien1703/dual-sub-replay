package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable
import com.kienhoang.dualsubreplay.data.LearningWordSelection

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun ExplorePage(
    state: DualSubUiState,
    onWord: (LearningWordSelection) -> Unit,
    translate: suspend (LiveAudioSentence, String) -> String,
    onDismiss: () -> Unit,
) = Unit
