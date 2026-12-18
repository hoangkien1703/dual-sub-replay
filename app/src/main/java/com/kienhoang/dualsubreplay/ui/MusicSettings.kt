package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD

/**
 * Settings → Music → Suggest synced lyrics (owner request 2026-12-18): a song with auto-made captions
 * offers free synced lyrics from LRCLIB ("Get real lyrics"). On by default, as it always was; off
 * hides the offer, while "Song lyrics (LRCLIB)" stays in the Original language list.
 */
internal const val SUGGEST_LYRICS_PREFERENCE = "suggest_song_lyrics"
internal const val DEFAULT_SUGGEST_LYRICS = true

/**
 * Settings → Music → My transcripts (owner request 2026-12-18): the gear popup gets My transcript,
 * where the learner pastes or picks lyrics or a transcript for the open video. Off by default.
 */
internal const val MY_TRANSCRIPTS_PREFERENCE = "my_transcripts"
internal const val DEFAULT_MY_TRANSCRIPTS = false

/** Reset by Reset all settings. */
internal val MUSIC_SETTING_KEYS = listOf(SUGGEST_LYRICS_PREFERENCE, MY_TRANSCRIPTS_PREFERENCE)

@Composable
internal fun rememberSuggestLyrics(): State<Boolean> =
    rememberStoredSetting(SUGGEST_LYRICS_PREFERENCE) { it.getBoolean(SUGGEST_LYRICS_PREFERENCE, DEFAULT_SUGGEST_LYRICS) }

@Composable
internal fun rememberMyTranscriptsEnabled(): State<Boolean> =
    rememberStoredSetting(MY_TRANSCRIPTS_PREFERENCE) { it.getBoolean(MY_TRANSCRIPTS_PREFERENCE, DEFAULT_MY_TRANSCRIPTS) }

/** Settings → Music: the song lyrics offer, and the learner's own transcripts in the gear popup. */
@Composable
internal fun MusicSettingsSection() {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val suggestLyrics by rememberSuggestLyrics()
    val myTranscripts by rememberMyTranscriptsEnabled()
    if (!IS_PLAY_BUILD) {
        SettingsSwitchRow(
            title = stringResource(R.string.music_suggest_lyrics_title),
            description = stringResource(R.string.music_suggest_lyrics_description),
            checked = suggestLyrics,
            onCheckedChange = { preferences.edit().putBoolean(SUGGEST_LYRICS_PREFERENCE, it).apply() },
            testTag = "suggest_lyrics_switch",
        )
    }
    SettingsSwitchRow(
        title = stringResource(R.string.my_transcripts_title),
        description = stringResource(R.string.my_transcripts_setting_description),
        checked = myTranscripts,
        onCheckedChange = { preferences.edit().putBoolean(MY_TRANSCRIPTS_PREFERENCE, it).apply() },
        testTag = "my_transcripts_switch",
    )
}
