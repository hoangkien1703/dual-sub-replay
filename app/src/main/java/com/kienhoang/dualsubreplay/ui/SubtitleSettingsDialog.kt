package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AI_SUBTITLE_TRACK_ID
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.MY_TRANSCRIPT_TRACK_ID
import com.kienhoang.dualsubreplay.data.SONG_LYRICS_TRACK_ID
import com.kienhoang.dualsubreplay.data.pageTokensInBuild
import com.kienhoang.dualsubreplay.translation.SubtitleTranslator
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The named groups the settings page lists its sections under (owner request 2026-11-11: the lone
 * "More settings" heading above every section said nothing), from daily use to rare.
 */
internal enum class SettingsGroup(
    @StringRes val titleRes: Int,
) {
    SUBTITLES(R.string.settings_group_subtitles),
    STUDY(R.string.settings_group_study),
    VIDEO(R.string.settings_group_video),

    /** Explore's own settings, with "(beta)" by its name; more Explore features will add sections here (owner, 2026-12-20). */
    EXPLORE(R.string.explore_title),
    APP(R.string.settings_group_app),
}

/**
 * The sections of the settings page, in the order the page lists them; each opens when tapped.
 * The line under a closed section's name is its current value ([settingsSectionSummary]).
 */
internal enum class MoreSettingsSection(
    val key: String,
    val group: SettingsGroup,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    /** Was an always-open card at the top; closed until tapped like the others (owner request 2026-11-06). */
    LANGUAGES("languages", SettingsGroup.SUBTITLES, R.string.settings_group_languages, Icons.Default.Language),
    TRANSLATION(
        "translation",
        SettingsGroup.SUBTITLES,
        R.string.settings_section_translation_title,
        Icons.Default.Translate,
    ),

    /** "Subtitle text": what the words look like (size, when they show, their order and format; owner pick 2026-11-11). */
    READING(
        "reading",
        SettingsGroup.SUBTITLES,
        R.string.settings_section_reading_title,
        Icons.Default.TextFields,
    ),

    /** "Screen layout": where things sit (the panel's place, the default view, the playing line, split view). */
    LAYOUT(
        "layout",
        SettingsGroup.SUBTITLES,
        R.string.settings_section_layout_title,
        Icons.Default.ViewDay,
    ),

    /** Song lyrics and the learner's own transcripts (owner request 2026-12-18). */
    MUSIC("music", SettingsGroup.SUBTITLES, R.string.settings_section_music_title, Icons.Default.MusicNote),
    WORD_LEARNING(
        "word_learning",
        SettingsGroup.STUDY,
        R.string.settings_section_word_learning_title,
        Icons.Default.School,
    ),

    /** Part-of-speech colors, out of Word learning (owner pick 2026-12-07, spec 2026-12-07-better-word-colors). */
    WORD_COLORS(
        "word_colors",
        SettingsGroup.STUDY,
        R.string.settings_summary_word_colors,
        Icons.Default.ColorLens,
    ),
    STUDY(
        "study",
        SettingsGroup.STUDY,
        R.string.settings_section_study_title,
        Icons.Default.AutoStories,
    ),

    /** Send to and card audio, out of Study tools (owner pick 2026-11-09). */
    FLASHCARDS(
        "flashcards",
        SettingsGroup.STUDY,
        R.string.settings_section_flashcards_title,
        Icons.Default.Style,
    ),
    OVERLAY(
        "overlay",
        SettingsGroup.VIDEO,
        R.string.settings_section_overlay_title,
        Icons.Default.Fullscreen,
    ),
    ADS("ads", SettingsGroup.VIDEO, R.string.settings_section_ads_title, Icons.Default.FastForward),
    TABS("tabs", SettingsGroup.VIDEO, R.string.settings_section_tabs_title, Icons.Default.Tab),

    /** The Sleep timer, out of the gear popup unless the learner puts it back (owner pick 2026-11-16). */
    PLAYBACK("playback", SettingsGroup.VIDEO, R.string.settings_section_playback_title, Icons.Default.OndemandVideo),

    /** What each controller button does; listed only once a controller was used or is connected (owner pick 2026-12-12). */
    GAME_CONTROLLER("game_controller", SettingsGroup.VIDEO, R.string.settings_section_controller_title, Icons.Default.SportsEsports),

    /** Automatic PiP for Explore's phone videos (never YouTube). */
    EXPLORE_PIP(
        "explore_pip",
        SettingsGroup.EXPLORE,
        R.string.settings_section_explore_pip_title,
        Icons.Default.PictureInPicture,
    ),

    /** Which lines the floating window shows, where, and how big. */
    EXPLORE_PIP_SUBTITLES("explore_pip_subtitles", SettingsGroup.EXPLORE, R.string.pip_captions, Icons.Default.Subtitles),

    /** Explore's Mods (beta): what mods may do, off by default, and the Mods page (owner pick 2026-12-21). */
    EXPLORE_MODS("explore_mods", SettingsGroup.EXPLORE, R.string.mods_title, Icons.Default.Extension),
    COLORS(
        "colors",
        SettingsGroup.APP,
        R.string.settings_section_colors_title,
        Icons.Default.Palette,
    ),

    /** Only in builds with the assistant ([LocalAiAssistant] is set). */
    AI_ASSISTANT(
        "ai_assistant",
        SettingsGroup.APP,
        R.string.settings_section_ai_title,
        Icons.Default.AutoAwesome,
    ),
    UPDATES(
        "updates",
        SettingsGroup.APP,
        R.string.settings_section_updates_title,
        Icons.Default.SystemUpdate,
    ),

    /** Bilibili, Bilibili International and the TV layout (owner picks 2026-11-17): off until turned on. */
    BETA("beta", SettingsGroup.APP, R.string.settings_section_beta_title, Icons.Default.Science),

    /**
     * The interface language, out of the side menu: rarely changed but easy to find here, near the end of App
     * (owner pick 2026-12-16). Its line shows the language in use.
     */
    APP_LANGUAGE("app_language", SettingsGroup.APP, R.string.navigation_app_language, Icons.Default.Public),

    /** Privacy policy and open-source licences, out of the side menu (owner pick 2026-12-16). */
    ABOUT("about", SettingsGroup.APP, R.string.settings_section_about_title, Icons.Default.Info),

    /** Back up, restore, and share a setup by link (owner pick 2026-11-10); last, just above Reset. */
    BACKUP(
        "backup",
        SettingsGroup.APP,
        R.string.backup_section_title,
        Icons.Default.SettingsBackupRestore,
    ),
}

/**
 * The sections the Google Play build leaves out ([IS_PLAY_BUILD]): it never skips ads, so Ads & sponsors
 * would only hold switches that do nothing. Updates & messages stays for Messages from us (Play updates the app).
 */
private val SECTIONS_NOT_IN_PLAY_BUILD =
    setOf(
        MoreSettingsSection.ADS,
        MoreSettingsSection.EXPLORE_PIP,
        MoreSettingsSection.EXPLORE_PIP_SUBTITLES,
        MoreSettingsSection.EXPLORE_MODS,
        MoreSettingsSection.AI_ASSISTANT,
    )

/** Explore's sections: the TV layout has no Explore video to float, so it lists none of them. */
private val EXPLORE_SECTIONS =
    setOf(MoreSettingsSection.EXPLORE_PIP, MoreSettingsSection.EXPLORE_PIP_SUBTITLES, MoreSettingsSection.EXPLORE_MODS)

/** Whether Search settings lists the setting: only in builds with its section. The TV layout has no font file picker either. */
private fun SearchableSetting.inSearch(
    withAiAssistant: Boolean,
    withExplore: Boolean,
): Boolean =
    (withAiAssistant || section != MoreSettingsSection.AI_ASSISTANT) &&
        (withExplore || (section !in EXPLORE_SECTIONS && this != SearchableSetting.SUBTITLE_FONT)) &&
        inBuild()

/** Whether this build shows the section. */
internal fun MoreSettingsSection.inBuild(playStore: Boolean = IS_PLAY_BUILD): Boolean = !playStore || this !in SECTIONS_NOT_IN_PLAY_BUILD

/**
 * What the settings page lists, top to bottom: each group that has a section to show, with its
 * sections in [MoreSettingsSection] order. The AI assistant section exists only in builds with it.
 */
internal fun settingsGroupsOnPage(
    withAiAssistant: Boolean,
    playStore: Boolean = IS_PLAY_BUILD,
    withGameController: Boolean = true,
    withExplore: Boolean = true,
): List<Pair<SettingsGroup, List<MoreSettingsSection>>> =
    SettingsGroup.entries
        .map { group ->
            group to
                MoreSettingsSection.entries.filter { section ->
                    section.group == group &&
                        (withAiAssistant || section != MoreSettingsSection.AI_ASSISTANT) &&
                        (withGameController || section != MoreSettingsSection.GAME_CONTROLLER) &&
                        (withExplore || section !in EXPLORE_SECTIONS) &&
                        section.inBuild(playStore)
                }
        }.filter { it.second.isNotEmpty() }

/** A group reads as one card: only its first and last section have rounded outer corners. */
internal fun settingsSectionShape(
    index: Int,
    count: Int,
): RoundedCornerShape {
    val top = if (index == 0) SETTINGS_CARD_CORNER else 0.dp
    val bottom = if (index == count - 1) SETTINGS_CARD_CORNER else 0.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

private val SETTINGS_CARD_CORNER = 16.dp

/** The space between Search settings, its results and the groups. */
private val SETTINGS_PAGE_GAP = 12.dp

/** How long the slide between Settings home and a section sub-page takes. */
private const val SETTINGS_SUBPAGE_SLIDE_MILLIS = 220

/** A jump to a setting waits this long for its sub-page transition to settle before scrolling. */
private const val SETTINGS_JUMP_SETTLE_MILLIS = 300L

/** At most this many frames (about a second) a jump waits for its setting to be laid out. */
private const val SETTINGS_JUMP_MAX_WAIT_FRAMES = 60

/** The extra wait while a card inside the AI assistant sub-page opens too. */
private const val SETTINGS_NESTED_SETTLE_MILLIS = 350L

/** A setting a jump lands on sits this far below the top of the page. */
private val SETTINGS_JUMP_MARGIN = 12.dp

/**
 * Carries out a jump from Search settings or Often changed: opens the setting's sub-page, scrolls
 * it to the top of the page, and lets it glow a moment.
 */
@Composable
private fun SettingsJumpEffect(
    jump: SettingsSearchEntry?,
    scrollStateFor: (MoreSettingsSection) -> ScrollState,
    anchors: SettingsAnchors,
    viewportTop: FloatArray,
    onOpenSection: (MoreSettingsSection) -> Unit,
    onDone: () -> Unit,
) {
    val density = LocalDensity.current
    LaunchedEffect(jump) {
        val target = jump ?: return@LaunchedEffect
        val section = target.section
        if (section != null) onOpenSection(section)
        val aiSection = target.setting?.aiSection
        anchors.aiSectionToOpen = aiSection
        // Lets the sub-page enter before measuring; a card inside the AI assistant sub-page opens
        // after its page enters.
        delay(if (aiSection == null) SETTINGS_JUMP_SETTLE_MILLIS else SETTINGS_JUMP_SETTLE_MILLIS + SETTINGS_NESTED_SETTLE_MILLIS)
        val anchor = target.setting?.anchor
        // A slow phone may not have laid the sub-page out yet: wait a few frames for the setting's place.
        var waitedFrames = 0
        while (anchor != null && anchors.tops[anchor] == null && waitedFrames < SETTINGS_JUMP_MAX_WAIT_FRAMES) {
            withFrameNanos {}
            waitedFrames++
        }
        val anchorTop = anchor?.let { anchors.tops[it] }
        if (section != null && anchorTop != null) {
            val scrollState = scrollStateFor(section)
            val offset =
                scrollState.value +
                    (anchorTop - viewportTop[0] - with(density) { SETTINGS_JUMP_MARGIN.toPx() }).roundToInt()
            scrollState.animateScrollTo(offset.coerceIn(0, scrollState.maxValue))
            anchors.flashing = anchor
            delay(SETTINGS_FLASH_MILLIS)
            anchors.flashing = null
        }
        onDone()
    }
}

/** Every setting and section Search settings can find, named in the app's language. */
@Composable
private fun settingsSearchEntries(withAiAssistant: Boolean): List<SettingsSearchEntry> {
    val groupTitles = SettingsGroup.entries.associateWith { stringResource(it.titleRes) }
    val sectionTitles = MoreSettingsSection.entries.associateWith { stringResource(it.titleRes) }
    val withExplore = !LocalTvLayout.current
    val settings =
        SearchableSetting.entries.filter { it.inSearch(withAiAssistant, withExplore) }.map { setting ->
            SettingsSearchEntry(
                stringResource(setting.titleRes),
                sectionTitles.getValue(setting.section),
                setting,
                choices = setting.alsoFinds.map { stringResource(it) },
            )
        }
    val sections =
        settingsGroupsOnPage(
            withAiAssistant,
            withGameController = rememberGameControllerSectionShown(),
            withExplore = withExplore,
        ).flatMap { (group, groupSections) ->
            groupSections.map { SettingsSearchEntry(sectionTitles.getValue(it), groupTitles.getValue(group), section = it) }
        }
    return settings + sections
}

internal enum class LanguagePickerMode { SOURCE, TARGET, THIRD }

/** Which language list is open, shared by the full settings page and the quick languages popup. */
internal class LanguagePickerState {
    var mode by mutableStateOf<LanguagePickerMode?>(null)
        private set
    var query by mutableStateOf("")

    fun open(mode: LanguagePickerMode) {
        this.mode = mode
        query = ""
    }

    fun close() {
        mode = null
        query = ""
    }
}

/**
 * [autoLabel] names the "auto" choice; then every caption track of the video, named as YouTube
 * names it, each its own choice ([trackChoiceCode]); then [screenTextLabel]'s text read from the
 * picture, when a YouTube video is open; then [liveAiChoices], a live stream's AI captions (GitHub
 * build); then [myTranscriptLabel]'s own transcript the learner saved for the video; then
 * [songLyricsLabel]'s free song lyrics, when a song is open; last [aiTranscriptLabel]'s
 * AI transcript, when a video is open in a build with the AI assistant.
 */
internal fun sourceLanguageChoices(
    availableSourceLanguages: List<CaptionLanguage>,
    autoLabel: String,
    aiTranscriptLabel: String? = null,
    songLyricsLabel: String? = null,
    screenTextLabel: String? = null,
    liveAiChoices: List<LanguageChoice> = emptyList(),
    myTranscriptLabel: String? = null,
): List<LanguageChoice> =
    listOf(LanguageChoice("auto", autoLabel)) +
        availableSourceLanguages
            .filter { it.trackId != AI_SUBTITLE_TRACK_ID && it.trackId != SONG_LYRICS_TRACK_ID && it.trackId != MY_TRANSCRIPT_TRACK_ID }
            .map { LanguageChoice(trackChoiceCode(it), it.name) } +
        listOfNotNull(
            screenTextLabel?.let { LanguageChoice(SCREEN_TEXT_CHOICE, it) },
        ) + liveAiChoices +
        listOfNotNull(
            myTranscriptLabel?.let { LanguageChoice(MY_TRANSCRIPT_CHOICE, it) },
            songLyricsLabel?.let { LanguageChoice(SONG_LYRICS_CHOICE, it) },
            aiTranscriptLabel?.let { LanguageChoice(AI_TRANSCRIPT_CHOICE, it) },
        )

/** [sourcePreference] is "auto", a track choice or a language code (see [sourceChoiceSelection]). */
internal fun sourceLanguageLabel(
    sourcePreference: String,
    sourceChoices: List<LanguageChoice>,
    autoLabel: String,
    interfaceLocale: Locale,
): String =
    if (sourcePreference == "auto") {
        autoLabel
    } else if (sourcePreference.startsWith(TRACK_CHOICE_PREFIX)) {
        sourceChoices.firstOrNull { it.code == sourcePreference }?.label ?: autoLabel
    } else {
        sourceChoices
            .firstOrNull {
                TranslationLanguages.normalize(it.code) == TranslationLanguages.normalize(sourcePreference)
            }?.let { choice ->
                // A track named exactly like the catalog language is shown in the interface language.
                if (choice.label == TranslationLanguages.find(choice.code)?.name) {
                    languageDisplayName(choice.code, interfaceLocale)
                } else {
                    choice.label
                }
            } ?: languageDisplayName(sourcePreference, interfaceLocale)
    }

/**
 * Shows the language list while one is open and returns true, so the caller can hide its own
 * dialog until a language is picked.
 */
@Composable
private fun showLanguagePickerIfOpen(
    picker: LanguagePickerState,
    sourcePreference: String,
    targetLanguage: String,
    recentTargetLanguages: List<String>,
    sourceChoices: List<LanguageChoice>,
    onSourceChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    thirdLine: ThirdLineChoice,
    onThirdLineChange: (ThirdLineChoice) -> Unit,
): Boolean {
    val mode = picker.mode ?: return false
    val interfaceLocale = currentInterfaceLocale()
    val translationChoices = TranslationLanguages.choices().map { LanguageChoice(it.code, languageDisplayName(it.code, interfaceLocale)) }
    LanguagePickerDialog(
        title =
            stringResource(
                when (mode) {
                    LanguagePickerMode.SOURCE -> R.string.settings_original_caption_language
                    LanguagePickerMode.TARGET -> R.string.settings_translate_to
                    LanguagePickerMode.THIRD -> R.string.settings_third_line
                },
            ),
        choices =
            when (mode) {
                LanguagePickerMode.SOURCE -> sourceChoices
                LanguagePickerMode.TARGET -> translationChoices
                LanguagePickerMode.THIRD ->
                    listOf(LanguageChoice(THIRD_LINE_OFF, stringResource(R.string.settings_third_line_off))) +
                        translationChoices
            },
        selectedCode =
            when (mode) {
                LanguagePickerMode.SOURCE -> sourcePreference
                LanguagePickerMode.TARGET -> targetLanguage
                LanguagePickerMode.THIRD -> thirdLine.shownLanguage ?: THIRD_LINE_OFF
            },
        searchQuery = picker.query,
        onSearchQueryChange = { picker.query = it },
        onChoice = { choice ->
            when (mode) {
                LanguagePickerMode.SOURCE -> onSourceChange(choice.code)
                LanguagePickerMode.TARGET -> onTargetChange(choice.code)
                LanguagePickerMode.THIRD ->
                    onThirdLineChange(
                        if (choice.code == THIRD_LINE_OFF) thirdLine.copy(enabled = false) else ThirdLineChoice(true, choice.code),
                    )
            }
            picker.close()
        },
        onDismiss = picker::close,
        testTagPrefix = mode.name.lowercase(),
        recentCodes = if (mode == LanguagePickerMode.TARGET) recentLanguagesToShow(recentTargetLanguages, targetLanguage) else emptyList(),
    )
    return true
}

@Composable
private fun dialogSourceChoices(
    availableSourceLanguages: List<CaptionLanguage>,
    autoLabel: String,
    webVideo: Boolean,
): List<LanguageChoice> {
    if (webVideo) {
        val locale = currentInterfaceLocale()
        return listOf(LanguageChoice("auto", autoLabel)) +
            TranslationLanguages.choices().map { LanguageChoice(it.code, languageDisplayName(it.code, locale)) }
    }
    return sourceLanguageChoices(
        availableSourceLanguages,
        autoLabel,
        aiTranscriptChoiceLabel(),
        songLyricsChoiceLabel(),
        screenTextLabel = screenTextChoiceLabel(),
        liveAiChoices = liveAiCaptionChoices(),
        myTranscriptLabel = myTranscriptChoiceLabel(),
    )
}

/** The third line's "Off" entry in its language list. */
private const val THIRD_LINE_OFF = "off"

/** The third line's button text: its language, or "Choose a language" while none is picked. */
@Composable
private fun thirdLineLabel(thirdLanguage: String?): String =
    thirdLanguage?.let { languageDisplayName(it, currentInterfaceLocale()) } ?: stringResource(R.string.settings_third_line_choose)

/**
 * Settings → Subtitle text → Third subtitle line (owner request 2026-11-02: off by default, and its
 * language row shows here and in the language popup only while it is on). Turning it on with no
 * language picked yet opens the language list.
 */
@Composable
private fun ThirdLineSettings(
    thirdLine: ThirdLineChoice,
    onThirdLineChange: (ThirdLineChoice) -> Unit,
    onPick: (LanguagePickerMode) -> Unit,
) {
    SettingsSwitchRow(
        title = stringResource(R.string.settings_third_line_title),
        description = stringResource(R.string.settings_third_line_hint),
        checked = thirdLine.enabled,
        onCheckedChange = { on ->
            onThirdLineChange(thirdLine.copy(enabled = on))
            if (on && thirdLine.language == null) onPick(LanguagePickerMode.THIRD)
        },
        testTag = "third_line_switch",
    )
    if (thirdLine.enabled) {
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = { onPick(LanguagePickerMode.THIRD) },
            modifier = Modifier.fillMaxWidth().testTag("third_language_picker"),
        ) {
            Text(thirdLineLabel(thirdLine.language))
        }
    }
}

@Composable
private fun LanguagePickerButtons(
    sourceLabel: String,
    targetLanguage: String,
    onPick: (LanguagePickerMode) -> Unit,
) {
    Text(stringResource(R.string.settings_original_language))
    Spacer(Modifier.height(6.dp))
    OutlinedButton(
        onClick = { onPick(LanguagePickerMode.SOURCE) },
        modifier = Modifier.fillMaxWidth().settingAnchor("source_language_picker").testTag("source_language_picker"),
    ) {
        Text(sourceLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.settings_translate_to))
    Spacer(Modifier.height(6.dp))
    OutlinedButton(
        onClick = { onPick(LanguagePickerMode.TARGET) },
        modifier = Modifier.fillMaxWidth().settingAnchor("target_language_picker").testTag("target_language_picker"),
    ) {
        Text(languageDisplayName(targetLanguage, currentInterfaceLocale()))
    }
}

/**
 * The quick panel's languages, each label beside its button on one line (owner request 2026-10-30:
 * less empty space). The model-download hint stays on the full settings page.
 */
@Composable
private fun CompactLanguageRows(
    sourceLabel: String,
    targetLanguage: String,
    thirdLine: ThirdLineChoice,
    onPick: (LanguagePickerMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactLanguageRow(stringResource(R.string.settings_original_language), sourceLabel, "source_language_picker") {
            onPick(LanguagePickerMode.SOURCE)
        }
        CompactLanguageRow(
            stringResource(R.string.settings_translate_to),
            languageDisplayName(targetLanguage, currentInterfaceLocale()),
            "target_language_picker",
        ) { onPick(LanguagePickerMode.TARGET) }
        // Only while Subtitle text → Third subtitle line is on; "Off" in its list turns it off again.
        if (thirdLine.enabled) {
            CompactLanguageRow(stringResource(R.string.settings_third_line), thirdLineLabel(thirdLine.language), "third_language_picker") {
                onPick(LanguagePickerMode.THIRD)
            }
        }
    }
}

@Composable
private fun CompactLanguageRow(
    label: String,
    value: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = onClick,
            // The same width for both, so their edges line up; narrow enough that "Original language" fits
            // on one line beside it even on a small phone.
            modifier = Modifier.width(130.dp).testTag(tag),
            contentPadding = PaddingValues(start = 16.dp, end = 8.dp),
        ) {
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

/**
 * The subtitle panel's gear opens this small popup over the video: the languages and Hide while
 * playing (owner pick 2026-11-10), the Sleep timer when Settings → Playback puts it here, and My
 * transcript when Settings → Music turns it on. "Settings" leads to the full settings page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickLanguageSettingsDialog(
    sourcePreference: String,
    targetLanguage: String,
    availableSourceLanguages: List<CaptionLanguage>,
    onSourceChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onOpenAllSettings: () -> Unit,
    recentTargetLanguages: List<String> = emptyList(),
    thirdLine: ThirdLineChoice = ThirdLineChoice(),
    onThirdLineChange: (ThirdLineChoice) -> Unit = {},
    originalVisibility: CaptionVisibility = CaptionVisibility.ALWAYS,
    translatedVisibility: CaptionVisibility = CaptionVisibility.ALWAYS,
    onCaptionVisibilityChange: (original: Boolean, visibility: CaptionVisibility) -> Unit = { _, _ -> },
    onOpenWholeTranscript: (() -> Unit)? = null,
    onOpenMyTranscript: (() -> Unit)? = null,
    webVideo: Boolean = false,
    webControls: (@Composable () -> Unit)? = null,
    localControls: (@Composable () -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val languagePicker = remember { LanguagePickerState() }
    // A language picked here counts for Often changed too.
    val context = LocalContext.current
    RecordSettingChanges(remember(context) { studyPreferences(context) }, remember(context) { SettingsUsage(context) })
    val autoLabel = stringResource(R.string.settings_source_language_auto)
    val shortAutoLabel = stringResource(R.string.settings_source_language_auto_short)
    val interfaceLocale = currentInterfaceLocale()
    val sourceChoices =
        if (localControls != null) {
            // A subtitle file has no YouTube tracks or automatic language detection.
            TranslationLanguages.choices().map { LanguageChoice(it.code, languageDisplayName(it.code, interfaceLocale)) }
        } else {
            dialogSourceChoices(availableSourceLanguages, autoLabel, webVideo)
        }
    val pickerOpen =
        showLanguagePickerIfOpen(
            picker = languagePicker,
            sourcePreference = sourcePreference,
            targetLanguage = targetLanguage,
            recentTargetLanguages = recentTargetLanguages,
            sourceChoices = sourceChoices,
            onSourceChange = onSourceChange,
            onTargetChange = onTargetChange,
            thirdLine = thirdLine,
            onThirdLineChange = onThirdLineChange,
        )
    if (pickerOpen) return
    // Owner requests 2026-10-30: no icon, the title on the left beside the X, no Done (changes apply at
    // once), and no empty button row, so this is a plain dialog card rather than an AlertDialog.
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp)
                    .testTag("quick_language_settings"),
            ) {
                ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                    DialogTitle(stringResource(R.string.settings_quick_subtitles), onClose = onDismiss)
                }
                Spacer(Modifier.height(12.dp))
                CompactLanguageRows(
                    // "Auto" alone fits beside its label; the picker's list still says "Auto (recommended)".
                    sourceLabel =
                        if (localControls != null && sourcePreference.isBlank()) {
                            stringResource(R.string.explore_spoken_unknown)
                        } else {
                            sourceLanguageLabel(sourcePreference, sourceChoices, shortAutoLabel, interfaceLocale)
                        },
                    targetLanguage = targetLanguage,
                    thirdLine = thirdLine,
                    onPick = languagePicker::open,
                )
                Spacer(Modifier.height(16.dp))
                ShowWhilePlayingRow(originalVisibility, translatedVisibility, onCaptionVisibilityChange)
                webControls?.invoke()
                if (localControls != null) {
                    localControls()
                } else {
                    val sleepTimerHere by rememberSleepTimerInQuickSettings()
                    if (sleepTimerHere) SleepTimerRow()
                }
                QuickPopupFooterLinks(onOpenWholeTranscript, onOpenMyTranscript, onOpenAllSettings)
            }
        }
    }
}

@Composable
private fun QuickPopupFooterLinks(
    onOpenWholeTranscript: (() -> Unit)?,
    onOpenMyTranscript: (() -> Unit)?,
    onOpenAllSettings: () -> Unit,
) {
    HorizontalDivider(
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
    onOpenWholeTranscript?.let { open ->
        QuickPopupLink(
            icon = Icons.AutoMirrored.Filled.Subject,
            label = stringResource(R.string.whole_transcript_title),
            tag = "open_whole_transcript",
            onClick = open,
        )
    }
    onOpenMyTranscript?.let { open ->
        QuickPopupLink(
            icon = Icons.Default.Edit,
            label = stringResource(R.string.my_transcript_title),
            tag = "open_my_transcript",
            onClick = open,
        )
    }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onOpenAllSettings)
                .testTag("open_all_settings")
                .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.navigation_settings),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A row in the gear popup that opens another screen, like its Settings row. */
@Composable
private fun QuickPopupLink(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag(tag)
                .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
@Suppress("LongMethod")
internal fun SubtitleSettingsDialog(
    sourcePreference: String,
    targetLanguage: String,
    availableSourceLanguages: List<CaptionLanguage>,
    fontScale: Float,
    recentTargetLanguages: List<String> = emptyList(),
    portraitPanelOffsetFraction: Float = DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION,
    onPortraitPanelOffsetFractionChange: (Float) -> Unit = {},
    onResetPortraitPanelPosition: () -> Unit = {},
    landscapeSplitEnabled: Boolean,
    playerMode: PlayerExperienceMode = PlayerExperienceMode.TRANSCRIPT_PANEL,
    originalColorKey: String = DEFAULT_ORIGINAL_COLOR_KEY,
    translatedColorKey: String = DEFAULT_TRANSLATED_COLOR_KEY,
    highlightColorKey: String = DEFAULT_HIGHLIGHT_COLOR_KEY,
    wordHighlightEnabled: Boolean = true,
    customColorsEnabled: Boolean = true,
    captionFormat: CaptionFormat = CaptionFormat.SHORT_PHRASES,
    translationPosition: TranslationPosition = TranslationPosition.BELOW,
    onTranslationPositionChange: (TranslationPosition) -> Unit = {},
    transcriptFollow: TranscriptFollow = TranscriptFollow.PAGE,
    onTranscriptFollowChange: (TranscriptFollow) -> Unit = {},
    lockOverlayToVideo: Boolean = false,
    onLockOverlayToVideoChange: (Boolean) -> Unit = {},
    preloadModelsEnabled: Boolean = false,
    onPreloadModelsChange: (Boolean) -> Unit = {},
    naturalSubtitlesEnabled: Boolean = true,
    onNaturalSubtitlesChange: (Boolean) -> Unit = {},
    hideSoundCues: Boolean = DEFAULT_HIDE_SOUND_CUES,
    onHideSoundCuesChange: (Boolean) -> Unit = {},
    aiSentenceBreaks: Boolean = false,
    onAiSentenceBreaksChange: (Boolean) -> Unit = {},
    onlineTranslation: OnlineTranslationSettings = OnlineTranslationSettings(),
    wordLearningEnabled: Boolean = true,
    onWordLearningChange: (Boolean) -> Unit = {},
    wordLearningTarget: String = DEFAULT_WORD_LEARNING_TARGET,
    onWordLearningTargetChange: (String) -> Unit = {},
    wordLearningActiveOnly: Boolean = true,
    onWordLearningActiveOnlyChange: (Boolean) -> Unit = {},
    tapToLearnEnabled: Boolean = true,
    onTapToLearnChange: (Boolean) -> Unit = {},
    onSourceChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    thirdLine: ThirdLineChoice = ThirdLineChoice(),
    onThirdLineChange: (ThirdLineChoice) -> Unit = {},
    onFontScaleChange: (Float) -> Unit,
    onLandscapeSplitChange: (Boolean) -> Unit,
    onPlayerModeChange: (PlayerExperienceMode) -> Unit = {},
    onOriginalColorChange: (String) -> Unit = {},
    onTranslatedColorChange: (String) -> Unit = {},
    onHighlightColorChange: (String) -> Unit = {},
    onWordHighlightChange: (Boolean) -> Unit = {},
    onCustomColorsChange: (Boolean) -> Unit = {},
    onCaptionFormatChange: (CaptionFormat) -> Unit = {},
    onResetSettings: () -> Unit = {},
    autoPronounce: Boolean = true,
    onAutoPronounceChange: (Boolean) -> Unit = {},
    pageMemory: SettingsPageMemory = remember { SettingsPageMemory() },
    jumpToSection: MoreSettingsSection? = null,
    webVideo: Boolean = false,
    onDismiss: () -> Unit,
) {
    val languagePicker = remember { LanguagePickerState() }
    val restoredPlace = remember { pageMemory.placeOnOpen(jumpToSection, SystemClock.elapsedRealtime()) }
    var openSection by remember { mutableStateOf(restoredPlace.openSection) }
    // Hoisted above the language picker's early return so picking a language keeps the active
    // sub-page and both Home and sub-page scroll positions.
    val homeScrollState = rememberScrollState(restoredPlace.initialHomeScrollOffset())
    val subpageScrolls =
        remember {
            mutableMapOf<MoreSettingsSection, ScrollState>().apply {
                restoredPlace.openSection?.let { put(it, ScrollState(restoredPlace.initialSubpageScrollOffset())) }
            }
        }
    val scrollStateFor: (MoreSettingsSection) -> ScrollState = { section ->
        subpageScrolls.getOrPut(section) { ScrollState(0) }
    }
    val homeFocus = remember { SettingsHomeFocus(restoredPlace.openSection) }
    val openSubpage: (MoreSettingsSection) -> Unit = { section ->
        if (openSection != section) {
            subpageScrolls[section] = ScrollState(0)
            openSection = section
            homeFocus.lastSection = section
        }
    }
    val context = LocalContext.current
    // Search settings and Often changed (owner request 2026-11-06).
    val anchors = remember { SettingsAnchors() }
    val usage = remember(context) { SettingsUsage(context) }
    RecordSettingChanges(remember(context) { studyPreferences(context) }, usage)
    var searchQuery by remember { mutableStateOf("") }
    // Often changed shows under Search settings while it is tapped and empty (owner request 2026-11-06),
    // read afresh each time, so the list does not move while the user changes things.
    val showsOftenChanged = homeFocus.showsOftenChanged
    val oftenChanged = remember(usage, showsOftenChanged) { if (showsOftenChanged) usage.oftenChanged() else emptyList() }
    var jump by remember { mutableStateOf<SettingsSearchEntry?>(null) }
    // The scrolling page's top on the screen, where a jumped-to setting lines up.
    val viewportTop = remember { FloatArray(1) }
    SettingsJumpEffect(jump, scrollStateFor, anchors, viewportTop, onOpenSection = openSubpage) { jump = null }
    val pickSetting: (SettingsSearchEntry) -> Unit = { entry ->
        searchQuery = ""
        jump = entry
    }
    DisposableEffect(pageMemory) {
        onDispose {
            val activeSection = openSection
            val activeScroll = activeSection?.let { subpageScrolls[it]?.value } ?: homeScrollState.value
            pageMemory.remember(
                SettingsPagePlace(activeSection, scrollOffset = activeScroll, homeScrollOffset = homeScrollState.value),
                SystemClock.elapsedRealtime(),
            )
        }
    }
    val peek = rememberSettingsPeekState()
    val pageAlpha by animateFloatAsState(peek.pageAlpha, tween(SETTINGS_PEEK_FADE_MILLIS), label = "settings_page_alpha")
    val aiAssistant = LocalAiAssistant.current
    var showResetConfirmation by remember { mutableStateOf(false) }
    val languageDownloads = LocalLanguageDownloads.current
    val translationEngineActions = LocalTranslationEngineActions.current
    var showLanguageDownloads by remember { mutableStateOf(false) }
    val autoLabel = stringResource(R.string.settings_source_language_auto)
    val sourceChoices = dialogSourceChoices(availableSourceLanguages, autoLabel, webVideo)
    val pickerOpen =
        showLanguagePickerIfOpen(
            picker = languagePicker,
            sourcePreference = sourcePreference,
            targetLanguage = targetLanguage,
            recentTargetLanguages = recentTargetLanguages,
            sourceChoices = sourceChoices,
            onSourceChange = onSourceChange,
            onTargetChange = onTargetChange,
            thirdLine = thirdLine,
            onThirdLineChange = onThirdLineChange,
        )
    if (pickerOpen) return
    val sourceLabel =
        sourceLanguageLabel(sourcePreference, sourceChoices, autoLabel, currentInterfaceLocale())
    val searchEntries = settingsSearchEntries(withAiAssistant = aiAssistant != null)
    val interfaceLocale = currentInterfaceLocale()
    // "Auto" alone keeps the Languages line short; the picker's list still says "Auto (recommended)".
    val shortSourceLabel =
        sourceLanguageLabel(sourcePreference, sourceChoices, stringResource(R.string.settings_source_language_auto_short), interfaceLocale)
    val summaries =
        rememberSettingsSummaryState(
            SettingsSummaryState(
                languages = "$shortSourceLabel → ${languageDisplayName(targetLanguage, interfaceLocale)}",
                translator = onlineTranslation.translator,
                fontScale = fontScale,
                translationPosition = translationPosition,
                playerMode = playerMode,
                wordColors = wordLearningEnabled,
                wordColorLines = wordLearningTarget,
                tapForDefinition = tapToLearnEnabled,
            ),
        )

    val pageSettings =
        PageSectionSettings(
            languages = {
                LanguagePickerButtons(sourceLabel, targetLanguage, languagePicker::open)
            },
            translation = {
                if (translationEngineActions != null) {
                    OnlineTranslationSettingsRows(
                        onlineTranslation,
                        translationEngineActions,
                        onOpenAiSettings = aiAssistant?.let { { openSubpage(MoreSettingsSection.AI_ASSISTANT) } },
                    )
                }
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_natural_flow_title),
                    description = stringResource(R.string.settings_natural_flow_description),
                    checked = naturalSubtitlesEnabled,
                    onCheckedChange = onNaturalSubtitlesChange,
                    testTag = "natural_subtitles_switch",
                )
                SentenceBreaksSetting(aiSentenceBreaks, onAiSentenceBreaksChange)
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_hide_sound_cues_title),
                    description = stringResource(R.string.settings_hide_sound_cues_description),
                    checked = hideSoundCues,
                    onCheckedChange = onHideSoundCuesChange,
                    testTag = "hide_sound_cues_switch",
                )
                if (pageTokensInBuild()) PageTokenCaptionSettings()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_preload_models_title),
                    description = stringResource(R.string.settings_preload_models_description),
                    checked = preloadModelsEnabled,
                    onCheckedChange = onPreloadModelsChange,
                    testTag = "preload_models_switch",
                )
                if (languageDownloads != null) {
                    SettingsSectionDivider()
                    Column(Modifier.fillMaxWidth().settingAnchor("language_downloads")) {
                        LanguageDownloadsSettingsRow(onOpen = { showLanguageDownloads = true })
                    }
                }
            },
            reading = {
                val fontScaleLabel = stringResource(R.string.settings_text_size, (fontScale * 100).toInt())
                val fontScaleSteps = fontScaleSteps(LocalTvLayout.current)
                val fontScaleRange = MIN_FONT_SCALE..MAX_FONT_SCALE
                Column(Modifier.fillMaxWidth().settingAnchor("font_scale")) {
                    Text(fontScaleLabel)
                    Slider(
                        value = fontScale,
                        onValueChange = onFontScaleChange,
                        modifier =
                            Modifier
                                .arrowsLeave()
                                .peekWhileHeld(
                                    peek.fontScaleSlider,
                                    fontScaleLabel,
                                    fontScale,
                                    fontScaleRange,
                                    fontScaleSteps,
                                ).testTag("font_scale_slider"),
                        interactionSource = peek.fontScaleSlider.interaction,
                        valueRange = fontScaleRange,
                        steps = fontScaleSteps,
                    )
                }
                FullscreenTextSizeSlider(fontScale, peek)
                SubtitleFontSetting()
                CaptionVisibilitySettings()
                Column(Modifier.fillMaxWidth().settingAnchor("translation_position")) {
                    TranslationPositionSettings(translationPosition, onTranslationPositionChange)
                }
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_highlight_spoken_words_title),
                    description = stringResource(R.string.settings_highlight_spoken_words_description),
                    checked = wordHighlightEnabled,
                    onCheckedChange = onWordHighlightChange,
                    testTag = "word_highlight_switch",
                )
                SubtitleReadingGuidesSetting()
                SettingsSectionDivider()
                Column(Modifier.fillMaxWidth().settingAnchor("caption_format")) {
                    CaptionFormatSettings(captionFormat, onCaptionFormatChange)
                }
                SettingsSectionDivider()
                ThirdLineSettings(thirdLine, onThirdLineChange, languagePicker::open)
            },
            layout = {
                Column(Modifier.fillMaxWidth().settingAnchor("portrait_panel_position")) {
                    PortraitPanelPositionSettings(
                        offsetFraction = portraitPanelOffsetFraction,
                        onOffsetFractionChange = onPortraitPanelOffsetFractionChange,
                        onReset = onResetPortraitPanelPosition,
                        peekSlider = peek.panelPositionSlider,
                    )
                }
                SettingsSectionDivider()
                Column(Modifier.fillMaxWidth().settingAnchor("default_view")) {
                    Text(
                        stringResource(R.string.settings_group_default_view),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    PlayerModeSettingsOption(
                        mode = PlayerExperienceMode.TRANSCRIPT_PANEL,
                        selectedMode = playerMode,
                        title = stringResource(R.string.settings_transcript_panel_title),
                        description = stringResource(R.string.settings_transcript_panel_description),
                        onModeChange = onPlayerModeChange,
                    )
                    HorizontalDivider()
                    PlayerModeSettingsOption(
                        mode = PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY,
                        selectedMode = playerMode,
                        title = stringResource(R.string.settings_scroll_overlay_title),
                        description = stringResource(R.string.settings_scroll_overlay_description),
                        onModeChange = onPlayerModeChange,
                    )
                }
                SettingsSectionDivider()
                Column(Modifier.fillMaxWidth().settingAnchor("transcript_follow")) {
                    TranscriptFollowSettings(transcriptFollow, onTranscriptFollowChange)
                }
                SettingsSectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_landscape_split_title),
                    description = stringResource(R.string.settings_landscape_split_description),
                    checked = landscapeSplitEnabled,
                    onCheckedChange = onLandscapeSplitChange,
                    testTag = "landscape_split_switch",
                )
                SettingsHint(
                    stringResource(R.string.settings_hide_transcript_hint),
                )
            },
            wordLearning = {
                WordLearningSettings(
                    autoPronounce = autoPronounce,
                    onAutoPronounceChange = onAutoPronounceChange,
                    tapToLearnEnabled = tapToLearnEnabled,
                    onTapToLearnChange = onTapToLearnChange,
                )
                KnownWordsAndCharacterSettings()
            },
            wordColors = {
                WordColorSettings(
                    wordLearningEnabled = wordLearningEnabled,
                    onWordLearningChange = onWordLearningChange,
                    wordLearningTarget = wordLearningTarget,
                    onWordLearningTargetChange = onWordLearningTargetChange,
                    wordLearningActiveOnly = wordLearningActiveOnly,
                    onWordLearningActiveOnlyChange = onWordLearningActiveOnlyChange,
                )
            },
            overlay = {
                OverlaySettings(lockOverlayToVideo, onLockOverlayToVideoChange)
            },
            colors = {
                // The app theme comes first: it changes the whole app (owner pick 2026-12-15).
                AppThemeSettings()
                SettingsSectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_custom_colors_title),
                    description = stringResource(R.string.settings_custom_colors_description),
                    checked = customColorsEnabled,
                    onCheckedChange = onCustomColorsChange,
                    testTag = "custom_colors_switch",
                )
                if (customColorsEnabled) {
                    SubtitleColorSwatchRow(
                        title = stringResource(R.string.settings_original_color_title),
                        selectedKey = originalColorKey,
                        enabled = true,
                        onColorChange = onOriginalColorChange,
                        testTagPrefix = "original_color",
                    )
                    SubtitleColorSwatchRow(
                        title = stringResource(R.string.settings_translated_color_title),
                        selectedKey = translatedColorKey,
                        enabled = true,
                        onColorChange = onTranslatedColorChange,
                        testTagPrefix = "translated_color",
                    )
                    SubtitleColorSwatchRow(
                        title = stringResource(R.string.settings_highlight_color_title),
                        selectedKey = highlightColorKey,
                        enabled = wordHighlightEnabled,
                        onColorChange = onHighlightColorChange,
                        testTagPrefix = "highlight_color",
                    )
                }
                SettingsSectionDivider()
                SubtitleBoxSettings(peek.opacitySlider)
                SettingsSectionDivider()
                ResetColorsSetting(
                    subtitleColors = SubtitleColorKeys(originalColorKey, translatedColorKey, highlightColorKey),
                    onSubtitleColorsChange = {
                        onOriginalColorChange(it.original)
                        onTranslatedColorChange(it.translated)
                        onHighlightColorChange(it.highlight)
                    },
                )
            },
        )

    // Keep the section and scroll state while the activity shows the playing video in PiP.
    if (LocalVideoWindow.current?.pinned == true) return
    val backAction = settingsBackAction(peek.locked, homeFocus.onSearch, openSection)
    // Back closes the page (and the page shrinks with the swipe) only from the home page; otherwise it steps back.
    FullScreenPage(
        onDismiss = onDismiss,
        backClosesPage = backAction == SettingsBackAction.CLOSE_DIALOG,
        onBackStep = {
            when (backAction) {
                SettingsBackAction.UNPEEK -> peek.locked = false
                // LeaveSettingsSearchOnBack, inside the page, takes this one.
                SettingsBackAction.CLEAR_SEARCH_FOCUS -> Unit
                SettingsBackAction.BACK_TO_HOME -> openSection = null
                SettingsBackAction.CLOSE_DIALOG -> Unit
            }
        },
    ) { close ->
        SeeThroughDialogWindow()
        LeaveSettingsSearchOnBack(enabled = backAction == SettingsBackAction.CLEAR_SEARCH_FOCUS)
        Surface(
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = pageAlpha },
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                SettingsTopBar(
                    openSection = openSection,
                    onBack = { openSection = null },
                    onDismiss = close,
                    peek = peek,
                )
                CompositionLocalProvider(LocalSettingsAnchors provides anchors) {
                    Box(Modifier.weight(1f).onGloballyPositioned { viewportTop[0] = it.positionInRoot().y }) {
                        AnimatedContent(
                            targetState = openSection,
                            transitionSpec = { settingsSubpageTransition(enteringSubpage = targetState != null) },
                            label = "settings_subpage",
                        ) { section ->
                            if (section == null) {
                                SettingsHomeBody(
                                    scrollState = homeScrollState,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    focus = homeFocus,
                                    searchEntries = searchEntries,
                                    oftenChanged = oftenChanged,
                                    onPickSetting = pickSetting,
                                    withAiAssistant = aiAssistant != null,
                                    summaries = summaries,
                                    onOpenSection = openSubpage,
                                    onRequestReset = { showResetConfirmation = true },
                                )
                            } else {
                                SettingsSubpageBody(
                                    section = section,
                                    scrollState = scrollStateFor(section),
                                    pageSettings = pageSettings,
                                )
                            }
                        }
                    }
                }
            }
        }
        peek.heldSlider?.let { HeldSliderCard(it) }
        if (peek.locked) SettingsPeekBackOverlay(onBack = { peek.locked = false })

        if (showLanguageDownloads && languageDownloads != null) {
            LanguageDownloadsDialog(languageDownloads, onDismiss = { showLanguageDownloads = false })
        }

        if (showResetConfirmation) {
            AlertDialog(
                onDismissRequest = { showResetConfirmation = false },
                title = { Text(stringResource(R.string.settings_reset_all_title)) },
                text = {
                    Text(stringResource(R.string.settings_reset_all_message))
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showResetConfirmation = false
                            usage.clear()
                            onResetSettings()
                        },
                        modifier = Modifier.testTag("confirm_reset_settings"),
                    ) { Text(stringResource(R.string.settings_reset)) }
                },
                dismissButton = {
                    TextButton(onClick = { showResetConfirmation = false }) { Text(stringResource(R.string.settings_cancel)) }
                },
            )
        }
    }
}

private fun settingsSubpageTransition(enteringSubpage: Boolean): androidx.compose.animation.ContentTransform {
    val duration = SETTINGS_SUBPAGE_SLIDE_MILLIS
    return if (enteringSubpage) {
        (slideInHorizontally(tween(duration)) { it / 3 } + fadeIn(tween(duration))) togetherWith
            (slideOutHorizontally(tween(duration)) { -it / 4 } + fadeOut(tween(duration / 2)))
    } else {
        (slideInHorizontally(tween(duration)) { -it / 4 } + fadeIn(tween(duration))) togetherWith
            (slideOutHorizontally(tween(duration)) { it / 3 } + fadeOut(tween(duration / 2)))
    }
}

@Composable
private fun SettingsTopBar(
    openSection: MoreSettingsSection?,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    peek: SettingsPeekState,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (openSection != null) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back")) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.settings_peek_back),
                )
            }
        }
        Text(
            // Settings home is plain "Settings" (owner pick 2026-11-11); a sub-page shows its section title.
            stringResource(openSection?.titleRes ?: R.string.navigation_settings),
            modifier = Modifier.weight(1f).padding(start = if (openSection == null) 12.dp else 4.dp),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(
            onClick = peek::onButtonClick,
            modifier = Modifier.testTag("settings_peek"),
            interactionSource = peek.buttonInteraction,
        ) {
            Icon(Icons.Default.Visibility, contentDescription = stringResource(R.string.settings_peek))
        }
        // In the top right corner like every dialog's X (owner request 2026-11-11); closes Settings from any page.
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_settings")) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.settings_close_settings))
        }
    }
}

@Composable
private fun SettingsHomeBody(
    scrollState: ScrollState,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    focus: SettingsHomeFocus,
    searchEntries: List<SettingsSearchEntry>,
    oftenChanged: List<SearchableSetting>,
    onPickSetting: (SettingsSearchEntry) -> Unit,
    withAiAssistant: Boolean,
    summaries: SettingsSummaryState,
    onOpenSection: (MoreSettingsSection) -> Unit,
    onRequestReset: () -> Unit,
) {
    val inputModes = LocalInputModeManager.current
    val startFocus = rememberKeyStartFocus(keep = { focus.searchTapped })
    DisposableEffect(focus) { onDispose { focus.leaveHome() } }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        SettingsSearchField(
            searchQuery,
            onFocusChange = { focus.searchFocusChanged(it, byTouch = inputModes.inputMode == InputMode.Touch) },
            onQueryChange = onSearchQueryChange,
        )
        CloudAccountButton(searchQuery)
        Spacer(Modifier.height(SETTINGS_PAGE_GAP))
        if (searchQuery.isNotBlank()) {
            SettingsSearchResults(searchSettings(searchEntries, searchQuery), onPickSetting)
        } else {
            if (focus.showsOftenChanged) {
                Box(Modifier.onFocusChanged { focus.onOftenChanged = it.hasFocus }) {
                    OftenChangedSettings(
                        oftenChanged.mapNotNull { setting -> searchEntries.firstOrNull { it.setting == setting } },
                        onPickSetting,
                    )
                }
                Spacer(Modifier.height(SETTINGS_PAGE_GAP))
            }
            val groups =
                settingsGroupsOnPage(
                    withAiAssistant = withAiAssistant,
                    withGameController = rememberGameControllerSectionShown(),
                    withExplore = !LocalTvLayout.current,
                )
            val startRow = remember { startSection(groups.flatMap { it.second }, focus.lastSection) }
            groups.forEach { (group, sections) ->
                SettingsGroupHeading(group)
                sections.forEachIndexed { index, section ->
                    if (index > 0) SettingsSectionSeparator()
                    Box(if (section == startRow) Modifier.focusRequester(startFocus) else Modifier) {
                        SettingsSectionRow(
                            title = stringResource(section.titleRes),
                            summary = settingsSummaryText(settingsSectionSummary(section, summaries)),
                            icon = section.icon,
                            shape = settingsSectionShape(index, sections.size),
                            testTag = "settings_section_${section.key}",
                            onClick = { onOpenSection(section) },
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = onRequestReset,
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp).testTag("reset_all_settings"),
            ) {
                Text(stringResource(R.string.settings_reset_all_button), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SettingsSubpageBody(
    section: MoreSettingsSection,
    scrollState: ScrollState,
    pageSettings: PageSectionSettings,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("settings_subpage_${section.key}"),
    ) {
        // AI assistant lays out its own top-level cards (matching AiAssistantPanel), so it sits directly on background.
        if (section == MoreSettingsSection.AI_ASSISTANT) {
            SectionSettings(section, pageSettings)
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SETTINGS_CARD_CORNER),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    SectionSettings(section, pageSettings)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** A row on Settings home that opens a section's sub-page (owner pick 2026-12-06), or the account in the Play build. */
@Composable
internal fun SettingsSectionRow(
    title: String,
    summary: String,
    icon: ImageVector,
    shape: Shape,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onClick)
                    .testTag(testTag)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The settings an open section shows. */
private typealias SectionSettingsContent = @Composable ColumnScope.() -> Unit

/** The sections whose settings the page itself holds; the other sections keep their own state. */
private class PageSectionSettings(
    val languages: SectionSettingsContent,
    val translation: SectionSettingsContent,
    val reading: SectionSettingsContent,
    val layout: SectionSettingsContent,
    val wordLearning: SectionSettingsContent,
    val wordColors: SectionSettingsContent,
    val overlay: SectionSettingsContent,
    val colors: SectionSettingsContent,
)

/** What [section] shows on its sub-page. A new section does not compile until it has an entry here. */
@Composable
private fun ColumnScope.SectionSettings(
    section: MoreSettingsSection,
    page: PageSectionSettings,
) {
    when (section) {
        MoreSettingsSection.LANGUAGES -> page.languages(this)
        MoreSettingsSection.TRANSLATION -> page.translation(this)
        MoreSettingsSection.READING -> page.reading(this)
        MoreSettingsSection.LAYOUT -> page.layout(this)
        MoreSettingsSection.MUSIC -> MusicSettingsSection()
        MoreSettingsSection.WORD_LEARNING -> page.wordLearning(this)
        MoreSettingsSection.WORD_COLORS -> page.wordColors(this)
        MoreSettingsSection.STUDY -> StudyToolsSettingsSection()
        MoreSettingsSection.FLASHCARDS -> FlashcardSettingsSection()
        MoreSettingsSection.OVERLAY -> page.overlay(this)
        MoreSettingsSection.ADS -> AdSkipSettingsSection()
        MoreSettingsSection.TABS -> YouTubeTabsSettingsSection()
        MoreSettingsSection.PLAYBACK -> PlaybackSettingsSection()
        MoreSettingsSection.EXPLORE_PIP,
        MoreSettingsSection.EXPLORE_PIP_SUBTITLES,
        MoreSettingsSection.EXPLORE_MODS,
        -> ExploreGroupSection(section)
        MoreSettingsSection.GAME_CONTROLLER -> GameControllerSettingsSection()
        MoreSettingsSection.COLORS -> page.colors(this)
        MoreSettingsSection.AI_ASSISTANT -> LocalAiAssistant.current?.let { AiAssistantSettingsSection(it, nested = false) }
        MoreSettingsSection.UPDATES -> AppUpdateSettingsSection()
        MoreSettingsSection.BETA -> BetaSettingsSection()
        MoreSettingsSection.APP_LANGUAGE -> AppLanguageSettingsSection()
        MoreSettingsSection.ABOUT -> AboutSettingsSection()
        MoreSettingsSection.BACKUP -> BackupSharingSettingsSection()
    }
}

/** The Explore group's rows: Mods has its own page; the PiP rows share one. */
@Composable
private fun ExploreGroupSection(section: MoreSettingsSection) {
    if (section == MoreSettingsSection.EXPLORE_MODS) ExploreModsSettingsSection() else ExploreSettingsSection(section)
}

/** A group's name above its sections: Subtitles, Study, Video, Explore (with its "(beta)") or App. */
@Composable
private fun SettingsGroupHeading(group: SettingsGroup) {
    Row(
        // The first group sits right under Search settings; the others keep clear of the group above.
        Modifier.padding(start = 4.dp, top = if (group == SettingsGroup.entries.first()) 8.dp else 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(group.titleRes),
            modifier = Modifier.semantics { heading() }.testTag("settings_group_${group.name.lowercase()}"),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        if (group == SettingsGroup.EXPLORE) ExploreBetaLabel(Modifier.padding(start = 6.dp))
    }
}

/** The thin line between two sections of one group, on the group's card color. */
@Composable
private fun SettingsSectionSeparator() {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * A card that opens to show its settings, as on the settings page: an icon, a title, a
 * one-line summary, and the settings below a divider while [expanded]. Inside another card,
 * [color] sets it apart.
 */
@Composable
internal fun SettingsExpandableCard(
    title: String,
    summary: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape: Shape = RoundedCornerShape(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val expansionState =
        stringResource(if (expanded) R.string.settings_section_expanded else R.string.settings_section_collapsed)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = color,
    ) {
        Column {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onToggle)
                        .semantics { stateDescription = expansionState }
                        .testTag(testTag)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun WordLearningSettings(
    autoPronounce: Boolean,
    onAutoPronounceChange: (Boolean) -> Unit,
    tapToLearnEnabled: Boolean,
    onTapToLearnChange: (Boolean) -> Unit,
) {
    SettingsSwitchRow(
        title = stringResource(R.string.settings_pronounce_tapped_title),
        description = stringResource(R.string.settings_pronounce_tapped_description),
        checked = autoPronounce,
        onCheckedChange = onAutoPronounceChange,
        testTag = "auto_pronounce_switch",
    )
    PronunciationVolumeSetting()
    // The Play build has no online voice, so the phone's own is the only one.
    if (!IS_PLAY_BUILD) PhoneVoiceSetting()
    TapBarReadingSetting()
    TapBarLineSettings()
    LinkedWordsSetting()
    TapBarButtonsSetting()
    MeaningInContextSetting()
    TranslateAgainSetting()
    SettingsSwitchRow(
        title = stringResource(R.string.settings_tap_definition_title),
        description = stringResource(R.string.settings_tap_definition_description),
        checked = tapToLearnEnabled,
        onCheckedChange = onTapToLearnChange,
        testTag = "tap_to_learn_switch",
    )
}

/** How loud words are spoken; saved straight away and read again each time a word is spoken. */
@Composable
private fun PronunciationVolumeSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var volume by remember { mutableStateOf(readPronunciationVolume(context)) }
    DisposableEffect(preferences) {
        // "Reset all settings" removes the key while this section is open.
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == PRONUNCIATION_VOLUME_PREFERENCE || key == null) volume = readPronunciationVolume(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    Column(modifier = Modifier.fillMaxWidth().settingAnchor("pronunciation_volume").padding(vertical = 6.dp)) {
        Text(stringResource(R.string.settings_pronunciation_volume_title, (volume * 100).roundToInt()))
        Text(
            stringResource(R.string.settings_pronunciation_volume_description, (DEFAULT_PRONUNCIATION_VOLUME * 100).roundToInt()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = volume,
            onValueChange = { volume = storedPronunciationVolume(it) },
            onValueChangeFinished = { preferences.edit().putFloat(PRONUNCIATION_VOLUME_PREFERENCE, volume).apply() },
            valueRange = MIN_PRONUNCIATION_VOLUME..MAX_PRONUNCIATION_VOLUME,
            steps = PRONUNCIATION_VOLUME_STEPS,
            modifier = Modifier.arrowsLeave().testTag("pronunciation_volume_slider"),
        )
    }
}

/** Google's online voice or the phone's own voice for spoken words and Anki word audio. */
@Composable
private fun PhoneVoiceSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var phoneVoice by remember { mutableStateOf(readPhoneVoice(context)) }
    DisposableEffect(preferences) {
        // "Reset all settings" and the AI assistant change the key while this section is open.
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == PHONE_VOICE_PREFERENCE || key == null) phoneVoice = readPhoneVoice(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingsSwitchRow(
        title = stringResource(R.string.settings_phone_voice_title),
        description = stringResource(R.string.settings_phone_voice_description),
        checked = phoneVoice,
        onCheckedChange = {
            phoneVoice = it
            preferences.edit().putBoolean(PHONE_VOICE_PREFERENCE, it).apply()
        },
        testTag = "phone_voice_switch",
    )
}

@Composable
@Suppress("LongMethod")
private fun OverlaySettings(
    lockOverlayToVideo: Boolean,
    onLockOverlayToVideoChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var autoOverlayFullscreen by remember {
        mutableStateOf(preferences.getBoolean(AUTO_OVERLAY_FULLSCREEN_PREFERENCE, true))
    }
    var autoOverlayLandscape by remember {
        mutableStateOf(preferences.getBoolean(AUTO_OVERLAY_LANDSCAPE_PREFERENCE, true))
    }
    var autoOverlayShorts by remember {
        mutableStateOf(preferences.getBoolean(AUTO_OVERLAY_SHORTS_PREFERENCE, true))
    }
    var autoAvoidPlayerControls by remember {
        mutableStateOf(preferences.getBoolean(AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE, true))
    }
    var rememberOverlayPosition by remember {
        mutableStateOf(preferences.getBoolean(REMEMBER_OVERLAY_POSITION_PREFERENCE, true))
    }
    var movableSubtitleBox by remember {
        mutableStateOf(preferences.getBoolean(MOVABLE_OVERLAY_PREFERENCE, true))
    }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
                when (key) {
                    AUTO_OVERLAY_FULLSCREEN_PREFERENCE -> autoOverlayFullscreen = sharedPreferences.getBoolean(key, true)
                    AUTO_OVERLAY_LANDSCAPE_PREFERENCE -> autoOverlayLandscape = sharedPreferences.getBoolean(key, true)
                    AUTO_OVERLAY_SHORTS_PREFERENCE -> autoOverlayShorts = sharedPreferences.getBoolean(key, true)
                    AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE -> autoAvoidPlayerControls = sharedPreferences.getBoolean(key, true)
                    REMEMBER_OVERLAY_POSITION_PREFERENCE -> rememberOverlayPosition = sharedPreferences.getBoolean(key, true)
                    MOVABLE_OVERLAY_PREFERENCE -> movableSubtitleBox = sharedPreferences.getBoolean(key, true)
                }
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun setBooleanPreference(
        key: String,
        value: Boolean,
    ) {
        preferences.edit().putBoolean(key, value).apply()
    }

    SettingsSubheading(stringResource(R.string.settings_overlay_fullscreen_heading))
    SettingsSwitchRow(
        title = stringResource(R.string.settings_overlay_fullscreen_title),
        description = stringResource(R.string.settings_overlay_fullscreen_description),
        checked = autoOverlayFullscreen,
        onCheckedChange = {
            autoOverlayFullscreen = it
            setBooleanPreference(AUTO_OVERLAY_FULLSCREEN_PREFERENCE, it)
        },
        testTag = "auto_overlay_fullscreen_switch",
    )
    SettingsSwitchRow(
        title = stringResource(R.string.settings_overlay_landscape_title),
        description = stringResource(R.string.settings_overlay_landscape_description),
        checked = autoOverlayLandscape,
        onCheckedChange = {
            autoOverlayLandscape = it
            setBooleanPreference(AUTO_OVERLAY_LANDSCAPE_PREFERENCE, it)
        },
        testTag = "auto_overlay_landscape_switch",
    )
    SettingsSwitchRow(
        title = stringResource(R.string.settings_overlay_shorts_title),
        description = stringResource(R.string.settings_overlay_shorts_description),
        checked = autoOverlayShorts,
        onCheckedChange = {
            autoOverlayShorts = it
            setBooleanPreference(AUTO_OVERLAY_SHORTS_PREFERENCE, it)
        },
        testTag = "auto_overlay_shorts_switch",
    )

    SettingsSectionDivider()
    SettingsSubheading(stringResource(R.string.settings_overlay_moving_heading))
    SettingsSwitchRow(
        title = stringResource(R.string.settings_movable_controls_title),
        description = stringResource(R.string.settings_movable_controls_description),
        checked = movableSubtitleBox,
        onCheckedChange = {
            movableSubtitleBox = it
            setBooleanPreference(MOVABLE_OVERLAY_PREFERENCE, it)
        },
        testTag = "movable_subtitle_box_switch",
    )
    SettingsSwitchRow(
        title = stringResource(R.string.settings_lock_overlay_title),
        description = stringResource(R.string.settings_lock_overlay_description),
        checked = lockOverlayToVideo,
        onCheckedChange = onLockOverlayToVideoChange,
        testTag = "lock_overlay_to_video_switch",
    )
    SettingsSwitchRow(
        title = stringResource(R.string.settings_avoid_controls_title),
        description = stringResource(R.string.settings_avoid_controls_description),
        checked = autoAvoidPlayerControls,
        onCheckedChange = {
            autoAvoidPlayerControls = it
            setBooleanPreference(AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE, it)
        },
        testTag = "auto_avoid_player_controls_switch",
    )
    SettingsSwitchRow(
        title = stringResource(R.string.settings_remember_position_title),
        description = stringResource(R.string.settings_remember_position_description),
        checked = rememberOverlayPosition,
        onCheckedChange = { enabled ->
            rememberOverlayPosition = enabled
            val editor =
                preferences
                    .edit()
                    .putBoolean(REMEMBER_OVERLAY_POSITION_PREFERENCE, enabled)
            if (!enabled) REMEMBERED_POSITION_PREFERENCES.forEach(editor::remove)
            editor.apply()
        },
        testTag = "remember_overlay_position_switch",
    )
    SettingsHint(stringResource(R.string.settings_drag_overlay_hint))
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = {
            preferences
                .edit()
                .putFloat(OVERLAY_VERTICAL_POSITION_PREFERENCE, DEFAULT_OVERLAY_VERTICAL_POSITION)
                .putFloat(OVERLAY_HORIZONTAL_POSITION_PREFERENCE, DEFAULT_OVERLAY_HORIZONTAL_POSITION)
                .putFloat(COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE, DEFAULT_COLLAPSED_CC_HORIZONTAL_POSITION)
                .putFloat(COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE, DEFAULT_COLLAPSED_CC_VERTICAL_POSITION)
                .remove(FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE)
                .remove(FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE)
                .apply()
        },
        modifier = Modifier.fillMaxWidth().testTag("reset_overlay_position"),
    ) {
        Text(stringResource(R.string.settings_reset_subtitle_positions))
    }
}

@Composable
internal fun SettingsSubheading(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun SettingsHint(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun SettingsSectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SubtitleColorSwatchRow(
    title: String,
    selectedKey: String,
    enabled: Boolean,
    onColorChange: (String) -> Unit,
    testTagPrefix: String,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title)
        Row(
            modifier = Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SubtitleColorOption.entries.forEach { option ->
                val selected = option.key == selectedKey
                Box(
                    modifier =
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(option.argb))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = CircleShape,
                            ).clip(CircleShape)
                            .clickable(enabled = enabled) { onColorChange(option.key) }
                            .testTag("color_option_${testTagPrefix}_${option.key}"),
                )
            }
        }
    }
}

/**
 * Settings → Translation → Translate subtitles with, first in the section so AI is easy to find
 * (owner request 2026-10-28). Only the settings of the chosen translator show below it.
 */
@Composable
private fun OnlineTranslationSettingsRows(
    settings: OnlineTranslationSettings,
    actions: TranslationEngineActions,
    onOpenAiSettings: (() -> Unit)?,
) {
    val translator = settings.translator
    Column(Modifier.fillMaxWidth().settingAnchor("translator")) {
        Text(
            stringResource(R.string.settings_translator_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 6.dp),
        )
        SubtitleTranslator.entries.forEach { option ->
            if (IS_PLAY_BUILD && option != SubtitleTranslator.ON_DEVICE) return@forEach
            TranslatorOptionRow(option, translator, actions.selectTranslator)
        }
    }
    if (translator.usesAi) {
        AiTranslationModelSettings(settings.aiTranslationModel, actions.selectAiTranslationModel)
        AiTranslationThinkingSettings(settings.aiTranslationThinking, actions.selectAiTranslationThinking)
        AiTranslationServiceNote(onOpenAiSettings)
    }
    if (translator == SubtitleTranslator.GOOGLE || translator == SubtitleTranslator.AI_WITH_GOOGLE) {
        GoogleWaitSettings(settings.googleWait, actions.selectGoogleWait)
    }
}

@Composable
private fun TranslatorOptionRow(
    option: SubtitleTranslator,
    selected: SubtitleTranslator,
    onSelect: (SubtitleTranslator) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onSelect(option) }
                .padding(vertical = 4.dp)
                .testTag("translator_${option.storageValue}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected == option, onClick = { onSelect(option) })
        Spacer(Modifier.size(8.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(option.titleRes))
            Text(
                stringResource(option.descriptionRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (option == SubtitleTranslator.ON_DEVICE && selected == option) TranslationCreditNote()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().settingAnchor(testTag).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            enabled = enabled,
        )
    }
}

@Composable
private fun PlayerModeSettingsOption(
    mode: PlayerExperienceMode,
    selectedMode: PlayerExperienceMode,
    title: String,
    description: String,
    onModeChange: (PlayerExperienceMode) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onModeChange(mode) }
                .padding(vertical = 8.dp)
                .testTag("player_mode_${mode.storageValue}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selectedMode == mode,
            onClick = { onModeChange(mode) },
        )
        Spacer(Modifier.size(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SentenceBreaksSetting(
    aiSentenceBreaks: Boolean,
    onAiSentenceBreaksChange: (Boolean) -> Unit,
) {
    if (!IS_PLAY_BUILD) {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_ai_sentence_breaks_title),
            description = stringResource(R.string.settings_ai_sentence_breaks_description),
            checked = aiSentenceBreaks,
            onCheckedChange = onAiSentenceBreaksChange,
            testTag = "ai_sentence_breaks_switch",
        )
    }
}
