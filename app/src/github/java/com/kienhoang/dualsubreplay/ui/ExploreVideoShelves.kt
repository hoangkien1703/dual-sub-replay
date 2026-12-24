package com.kienhoang.dualsubreplay.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ExploreVideo
import com.kienhoang.dualsubreplay.data.VideoBand
import com.kienhoang.dualsubreplay.data.VideoFilter
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.VideoPace
import com.kienhoang.dualsubreplay.data.VideoShelf
import com.kienhoang.dualsubreplay.data.VideoTopic
import com.kienhoang.dualsubreplay.data.shelfOrder
import com.kienhoang.dualsubreplay.data.startVideoLanguage
import com.kienhoang.dualsubreplay.data.videoLanguageOf
import com.kienhoang.dualsubreplay.data.videoLanguages
import com.kienhoang.dualsubreplay.data.videoLevelLabel
import com.kienhoang.dualsubreplay.data.videoShelves
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.pressScaled
import com.kienhoang.dualsubreplay.ui.theme.rememberPressScale
import com.kienhoang.dualsubreplay.update.ExploreVideoList
import java.util.Locale

/** The Explore tab left open last time: files and web instead of videos. */
internal const val EXPLORE_FILES_TAB_PREFERENCE = "explore_files_tab"

/** The video language picked in Explore; without one, Explore follows the language the learner studies. */
internal const val EXPLORE_VIDEO_LANGUAGE_PREFERENCE = "explore_video_language"

/** A shelf shows its first videos; "All" shows the rest. */
private const val SHELF_VIDEOS = 10

@get:StringRes
private val VideoBand.labelRes: Int
    get() =
        when (this) {
            VideoBand.BEGINNER -> R.string.explore_level_beginner
            VideoBand.INTERMEDIATE -> R.string.explore_level_intermediate
            VideoBand.ADVANCED -> R.string.explore_level_advanced
        }

@get:StringRes
private val VideoTopic.labelRes: Int
    get() =
        when (this) {
            VideoTopic.LIFE -> R.string.explore_topic_life
            VideoTopic.FOOD_TRAVEL -> R.string.explore_topic_food_travel
            VideoTopic.SCIENCE -> R.string.explore_topic_science
            VideoTopic.WORK -> R.string.explore_topic_work
            VideoTopic.SOCIETY -> R.string.explore_topic_society
            VideoTopic.CULTURE -> R.string.explore_topic_culture
            VideoTopic.STORIES -> R.string.explore_topic_stories
        }

@get:StringRes
private val VideoPace.labelRes: Int
    get() =
        when (this) {
            VideoPace.SLOW -> R.string.explore_pace_slow
            VideoPace.NORMAL -> R.string.explore_pace_normal
            VideoPace.FAST -> R.string.explore_pace_fast
        }

/**
 * Explore's home in the GitHub build: YouTube videos sorted by level and topic on one tab, the phone's files and the
 * web on the other (docs/specs/2026-12-24-explore-video-shelves.md). A tapped video opens in the app's normal YouTube
 * page, where subtitles and study tools work.
 */
@Composable
internal fun ExploreHomeTabs(
    sourcePreference: String,
    targetLanguage: String,
    onOpenVideo: (String) -> Unit,
    header: @Composable () -> Unit,
    files: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val videos by produceState<List<ExploreVideo>?>(null) { value = ExploreVideoList.load(context) }
    // Nothing shows for the moment the list is read, so the page never jumps from one layout to the other.
    videos?.let { ExploreHomeTabs(it, sourcePreference, targetLanguage, onOpenVideo, header, files) } ?: header()
}

@Composable
internal fun ExploreHomeTabs(
    videos: List<ExploreVideo>,
    sourcePreference: String,
    targetLanguage: String,
    onOpenVideo: (String) -> Unit,
    header: @Composable () -> Unit,
    files: @Composable () -> Unit,
) {
    if (videos.isEmpty()) {
        header()
        files()
        return
    }
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val filesTab by rememberStoredSetting(EXPLORE_FILES_TAB_PREFERENCE) { it.getBoolean(EXPLORE_FILES_TAB_PREFERENCE, false) }
    val picked by rememberStoredSetting(EXPLORE_VIDEO_LANGUAGE_PREFERENCE) { it.getString(EXPLORE_VIDEO_LANGUAGE_PREFERENCE, null) }
    val learning =
        videoLanguageOf(sourcePreference)
            ?: videoLanguageOf(storedLearningLanguage(preferences.getString(LEARNING_LANGUAGE_PREFERENCE, null), null))
    // Videos YouTube has taken down leave the shelves as soon as their picture is gone.
    val gone = remember { mutableStateListOf<String>() }
    val languages = remember(videos, learning) { videoLanguages(videos, learning) }
    val language = startVideoLanguage(languages, picked, learning, videoLanguageOf(targetLanguage).orEmpty())
    val shown = videos.filter { it.language == language && it.id !in gone }
    val onGone: (String) -> Unit = { if (it !in gone) gone += it }
    val shelvesState = rememberLazyListState()
    var all by remember { mutableStateOf<VideoFilter?>(null) }
    val filter = all
    if (filter != null) {
        AllVideos(language.orEmpty(), shown, filter, { all = it }, onOpenVideo, onGone, onBack = { all = null })
        return
    }
    header()
    ExploreTabRow(filesTab) { preferences.edit { putBoolean(EXPLORE_FILES_TAB_PREFERENCE, it) } }
    if (filesTab) {
        files()
    } else {
        VideoShelves(
            shelves = remember(shown) { videoShelves(shown) },
            state = shelvesState,
            languages = {
                VideoLanguageChips(languages, language) { code ->
                    // Going back to the language you study follows it again when it changes.
                    preferences.edit { putString(EXPLORE_VIDEO_LANGUAGE_PREFERENCE, code.takeIf { it != learning }) }
                }
            },
            onAll = { all = it },
            onOpenVideo = onOpenVideo,
            onGone = onGone,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreTabRow(
    filesTab: Boolean,
    onFilesTab: (Boolean) -> Unit,
) {
    PrimaryTabRow(selectedTabIndex = if (filesTab) 1 else 0) {
        Tab(
            selected = !filesTab,
            onClick = { onFilesTab(false) },
            modifier = Modifier.testTag("explore_tab_videos"),
            text = { Text(stringResource(R.string.explore_tab_videos), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Tab(
            selected = filesTab,
            onClick = { onFilesTab(true) },
            modifier = Modifier.testTag("explore_tab_files"),
            text = { Text(stringResource(R.string.explore_tab_files), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VideoShelves(
    shelves: List<VideoShelf>,
    state: LazyListState,
    languages: @Composable () -> Unit,
    onAll: (VideoFilter) -> Unit,
    onOpenVideo: (String) -> Unit,
    onGone: (String) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().testTag("explore_videos"),
        state = state,
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "languages") { languages() }
        items(shelves, key = { shelfTag(it.filter) }) { shelf ->
            Column {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val title = shelfTitle(shelf.filter)
                    Text(
                        title,
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val allOfShelf = stringResource(R.string.explore_all_of, title)
                    TextButton(
                        onClick = { onAll(shelf.filter) },
                        modifier =
                            Modifier.testTag("explore_all_${shelfTag(shelf.filter)}").semantics { contentDescription = allOfShelf },
                    ) { Text(stringResource(R.string.explore_all)) }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(shelf.videos.take(SHELF_VIDEOS), key = { it.id }) { video ->
                        ShelfCard(video, { onOpenVideo(video.id) }, { onGone(video.id) })
                    }
                }
            }
        }
    }
}

/** Every video of a language, narrowed by level and topic; it opens with the tapped shelf's own choice. */
@Composable
private fun AllVideos(
    language: String,
    videos: List<ExploreVideo>,
    filter: VideoFilter,
    onFilter: (VideoFilter) -> Unit,
    onOpenVideo: (String) -> Unit,
    onGone: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("explore_all_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.web_browser_back))
        }
        Text(
            videoLanguageName(language, currentInterfaceLocale()),
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val ordered = remember(videos) { shelfOrder(videos) }
    // A chip that would show nothing is grey, so the list below is never empty.
    ChipRow {
        VideoBand.entries.forEach { band ->
            val next = filter.copy(band = band.takeIf { filter.band != it })
            FilterChip(
                selected = filter.band == band,
                onClick = { onFilter(next) },
                label = { Text(stringResource(band.labelRes)) },
                enabled = ordered.any(next::matches),
                modifier = Modifier.testTag("explore_level_${band.key}"),
            )
        }
    }
    ChipRow {
        VideoTopic.entries.forEach { topic ->
            val next = filter.copy(topic = topic.takeIf { filter.topic != it })
            FilterChip(
                selected = filter.topic == topic,
                onClick = { onFilter(next) },
                label = { Text(stringResource(topic.labelRes)) },
                enabled = ordered.any(next::matches),
                modifier = Modifier.testTag("explore_topic_${topic.key}"),
            )
        }
    }
    val state = rememberLazyListState()
    LaunchedEffect(filter) { state.scrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("explore_all_videos"),
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(ordered.filter(filter::matches), key = { it.id }) { video ->
            VideoRow(video, { onOpenVideo(video.id) }, { onGone(video.id) })
        }
    }
}

@Composable
private fun VideoLanguageChips(
    languages: List<String>,
    selected: String?,
    onPick: (String) -> Unit,
) {
    if (languages.size < 2) return
    val locale = currentInterfaceLocale()
    ChipRow {
        languages.forEach { code ->
            FilterChip(
                selected = code == selected,
                onClick = { onPick(code) },
                label = { Text(videoLanguageName(code, locale)) },
                modifier = Modifier.testTag("explore_language_$code"),
            )
        }
    }
}

@Composable
private fun ChipRow(chips: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { chips() }
}

@Composable
private fun ShelfCard(
    video: ExploreVideo,
    onOpen: () -> Unit,
    onGone: () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Card(
        onClick = onOpen,
        interactionSource = press,
        modifier = Modifier.width(216.dp).pressScaled(rememberPressScale(press)).testTag("explore_video_${video.id}"),
    ) {
        VideoPicture(video, Modifier.fillMaxWidth(), onGone)
        // Two lines for every title, so the cards of a shelf end at the same height.
        VideoText(video, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), titleLines = 2)
    }
}

@Composable
private fun VideoRow(
    video: ExploreVideo,
    onOpen: () -> Unit,
    onGone: () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Card(
        onClick = onOpen,
        interactionSource = press,
        modifier = Modifier.fillMaxWidth().pressScaled(rememberPressScale(press)).testTag("explore_video_${video.id}"),
    ) {
        // Set in from the card's edge, so a text taller than the picture leaves no odd strip above and below it.
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            VideoPicture(video, Modifier.width(136.dp).clip(RoundedCornerShape(8.dp)), onGone)
            VideoText(video, Modifier.weight(1f).padding(start = 12.dp, end = 4.dp), titleLines = 1, factsLines = 2)
        }
    }
}

@Composable
private fun VideoText(
    video: ExploreVideo,
    modifier: Modifier,
    titleLines: Int,
    factsLines: Int = 1,
) {
    val level = video.level?.let(::videoLevelLabel) ?: stringResource(video.band.labelRes)
    val facts = listOf(level, clockTime(video.seconds * 1_000L), stringResource(video.pace.labelRes)).joinToString(" · ")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            video.title,
            style = MaterialTheme.typography.titleSmall,
            minLines = titleLines,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(facts, style = MaterialTheme.typography.bodySmall, maxLines = factsLines, overflow = TextOverflow.Ellipsis)
        Text(
            video.channel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** YouTube's own picture of the video, whole and with nothing drawn over it. */
@Composable
private fun VideoPicture(
    video: ExploreVideo,
    modifier: Modifier,
    onGone: () -> Unit,
) {
    val url = browserTabThumbnailUrl(VideoKeys.watchUrl(video.id))
    val picture by produceState(TabThumbnails.cached(url), url) {
        value = TabThumbnails.cached(url)
        if (value == null && url != null) {
            value = TabThumbnails.load(url)
            if (TabThumbnails.isMissing(url)) onGone()
        }
    }
    Box(
        modifier.aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = picture
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Default.OndemandVideo, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun shelfTitle(filter: VideoFilter): String =
    stringResource(filter.band?.labelRes ?: filter.topic?.labelRes ?: R.string.explore_tab_videos)

private fun shelfTag(filter: VideoFilter): String = filter.band?.key ?: filter.topic?.key ?: "all"

/** "Chinese", not "Chinese (Simplified)": the videos are spoken. */
private fun videoLanguageName(
    code: String,
    locale: Locale,
): String =
    if (code == "zh") {
        Locale.CHINESE.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    } else {
        languageDisplayName(code, locale)
    }
