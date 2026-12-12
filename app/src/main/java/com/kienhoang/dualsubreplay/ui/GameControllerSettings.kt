package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.view.InputDevice
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R

// Settings → Game controller (lion737, Discussion #81, 2026-12-10; spec
// 2026-12-12-controller-guide-and-dictionary-links.md): what each button does. Few people use a
// controller, so the section shows only once one has been used or is connected (owner, 2026-12-12).

/** Set the first time a game controller button reaches the app; never leaves the phone. */
internal const val GAME_CONTROLLER_SEEN_PREFERENCE = "game_controller_seen"

/** One line of the button guide: the buttons, what they do, and the [actions] they stand for. */
internal data class ControllerGuideRow(
    @StringRes val buttons: Int,
    @StringRes val action: Int,
    val actions: Set<ControllerAction>,
)

/** The guide; `GameControllerSettingsTest` checks it names every [ControllerAction] once. */
internal val CONTROLLER_GUIDE: List<ControllerGuideRow> =
    listOf(
        ControllerGuideRow(R.string.controller_buttons_play, R.string.controller_action_play, setOf(ControllerAction.TOGGLE_PLAY)),
        ControllerGuideRow(R.string.controller_buttons_replay, R.string.controller_action_replay, setOf(ControllerAction.REPLAY_LINE)),
        ControllerGuideRow(
            R.string.controller_buttons_lines,
            R.string.controller_action_lines,
            setOf(ControllerAction.PREVIOUS_LINE, ControllerAction.NEXT_LINE),
        ),
        ControllerGuideRow(
            R.string.controller_buttons_translation,
            R.string.controller_action_translation,
            setOf(ControllerAction.TOGGLE_TRANSLATION),
        ),
        ControllerGuideRow(
            R.string.controller_buttons_words,
            R.string.controller_action_words,
            setOf(ControllerAction.PREVIOUS_WORD, ControllerAction.NEXT_WORD),
        ),
        ControllerGuideRow(R.string.controller_buttons_save, R.string.controller_action_save, setOf(ControllerAction.SAVE_WORD)),
        ControllerGuideRow(R.string.controller_buttons_anki, R.string.controller_action_anki, setOf(ControllerAction.SEND_WORD_TO_ANKI)),
        ControllerGuideRow(R.string.controller_buttons_ignore, R.string.controller_action_ignore, setOf(ControllerAction.IGNORE_WORD)),
        ControllerGuideRow(R.string.controller_buttons_known, R.string.controller_action_known, setOf(ControllerAction.MARK_WORD_KNOWN)),
    )

/** Whether Settings lists Game controller: one was used or is connected, and the TV layout (its own remote keys) is off. */
internal fun gameControllerSectionShown(
    seen: Boolean,
    connected: Boolean,
    tvLayout: Boolean,
): Boolean = !tvLayout && (seen || connected)

/** Whether a game controller is connected now. */
internal fun gameControllerConnected(): Boolean =
    InputDevice.getDeviceIds().any { id -> InputDevice.getDevice(id)?.let { isGameControllerSource(it.sources) } == true }

/** Remembers that a controller was used, once; called from the first controller button the app sees. */
internal fun markGameControllerSeen(context: Context) {
    val preferences = context.getSharedPreferences("dual_sub_preferences", 0)
    if (!preferences.getBoolean(GAME_CONTROLLER_SEEN_PREFERENCE, false)) {
        preferences.edit().putBoolean(GAME_CONTROLLER_SEEN_PREFERENCE, true).apply()
    }
}

/** [gameControllerSectionShown] for this phone, read when Settings opens. */
@Composable
internal fun rememberGameControllerSectionShown(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val preferences = context.getSharedPreferences("dual_sub_preferences", 0)
        gameControllerSectionShown(
            seen = preferences.getBoolean(GAME_CONTROLLER_SEEN_PREFERENCE, false),
            connected = gameControllerConnected(),
            tvLayout = preferences.getBoolean(TV_LAYOUT_PREFERENCE, false),
        )
    }
}

/** The button guide: buttons on the left, what they do on the right. */
@Composable
internal fun ColumnScope.GameControllerSettingsSection() {
    CONTROLLER_GUIDE.forEachIndexed { index, row ->
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("controller_guide_$index"),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(row.buttons),
                modifier = Modifier.widthIn(min = 88.dp),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(row.action), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
