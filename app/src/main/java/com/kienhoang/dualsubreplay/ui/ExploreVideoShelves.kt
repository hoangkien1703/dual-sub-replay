package com.kienhoang.dualsubreplay.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ExploreVideo
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.VideoBand
import com.kienhoang.dualsubreplay.data.VideoFilter
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.VideoLength
import com.kienhoang.dualsubreplay.data.VideoPace
import com.kienhoang.dualsubreplay.data.VideoShelf
import com.kienhoang.dualsubreplay.data.VideoTopic
import com.kienhoang.dualsubreplay.data.dailyPicks
import com.kienhoang.dualsubreplay.data.newestFirst
import com.kienhoang.dualsubreplay.data.projectShareUrl
import com.kienhoang.dualsubreplay.data.shelfOrder
import com.kienhoang.dualsubreplay.data.startVideoLanguage
import com.kienhoang.dualsubreplay.data.videoChannels
import com.kienhoang.dualsubreplay.data.videoLanguageOf
import com.kienhoang.dualsubreplay.data.videoLanguages
import com.kienhoang.dualsubreplay.data.videoLevelLabel
import com.kienhoang.dualsubreplay.data.videoShelves
import com.kienhoang.dualsubreplay.data.videoSteps
import com.kienhoang.dualsubreplay.data.whileItFinds
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.pressScaled
import com.kienhoang.dualsubreplay.ui.theme.rememberPressScale
import com.kienhoang.dualsubreplay.update.ExploreVideoList
import kotlinx.coroutines.flow.first
import java.text.Collator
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
 * Explore's home: YouTube videos sorted by level and topic on one tab, the phone's files and the web on the other
 * (docs/specs/2026-12-24-explore-video-shelves.md). The Play build has no [files], so it shows the videos alone. A
 * tapped video opens in the app's normal YouTube page, where subtitles and study tools work.
 */
@Composable
internal fun ExploreHomeTabs(
    sourcePreference: String,
    targetLanguage: String,
    onOpenVideo: (String) -> Unit,
    header: @Composable () -> Unit,
    files: (@Composable () -> Unit)?,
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
    files: (@Composable () -> Unit)?,
) {
    // Videos YouTube has taken down leave Explore as soon as their picture is gone.
    val gone = remember { mutableStateListOf<String>() }
    val available = videos.filter { it.id !in gone }
    if (available.isEmpty()) {
        header()
        if (files != null) files() else NoVideos()
        return
    }
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val filesTab by rememberStoredSetting(EXPLORE_FILES_TAB_PREFERENCE) { it.getBoolean(EXPLORE_FILES_TAB_PREFERENCE, false) }
    val picked by rememberStoredSetting(EXPLORE_VIDEO_LANGUAGE_PREFERENCE) { it.getString(EXPLORE_VIDEO_LANGUAGE_PREFERENCE, null) }
    val learning =
        videoLanguageOf(sourcePreference)
            ?: videoLanguageOf(storedLearningLanguage(preferences.getString(LEARNING_LANGUAGE_PREFERENCE, null), null))
    val languages = remember(available, learning) { videoLanguages(available, learning) }
    val language = startVideoLanguage(languages, picked, learning, videoLanguageOf(targetLanguage).orEmpty())
    val shown = available.filter { it.language == language }
    val onGone: (String) -> Unit = { if (it !in gone) gone += it }
    val shelvesState = rememberLazyListState()
    // A language without videos left gives way to another one, on its shelves.
    var all by remember(language) { mutableStateOf<VideoFilter?>(null) }
    val filter = all?.whileItFinds(shown)
    if (filter != null) {
        AllVideos(language.orEmpty(), shown, filter, { all = it }, onOpenVideo, onGone, onBack = { all = null })
        return
    }
    header()
    if (files != null) ExploreTabRow(filesTab) { preferences.edit { putBoolean(EXPLORE_FILES_TAB_PREFERENCE, it) } }
    if (files != null && filesTab) {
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
                DailyPractice(shown, onOpenVideo)
            },
            onAll = { all = it },
            onOpenVideo = onOpenVideo,
            onGone = onGone,
        )
    }
}

@Composable
private fun NoVideos() {
    Text(
        stringResource(R.string.explore_no_videos),
        Modifier.padding(16.dp).testTag("explore_no_videos"),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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

/**
 * Every video of a language, narrowed by level, topic, length and channel, easiest or newest first
 * (docs/specs/2026-12-27-explore-video-filters.md); it opens with the tapped shelf's own choice.
 */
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
    var newest by remember { mutableStateOf(false) }
    val ordered = remember(videos, newest) { if (newest) newestFirst(videos) else shelfOrder(videos) }
    // A choice that would show nothing is grey, so the list below is never empty.
    val finds: (VideoFilter) -> Boolean = { ordered.any(it::matches) }
    LevelChips(videos, filter, finds, onFilter)
    ChipRow {
        SortMenu(newest) { newest = it }
        TopicMenu(filter, finds, onFilter)
        LengthMenu(filter, finds, onFilter)
        ChannelMenu(videos, filter, finds, onFilter)
    }
    val state = rememberLazyListState()
    LaunchedEffect(filter, newest) { state.scrollToItem(0) }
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

/** The three shelf levels, then the steps this language's videos have on their own scale; one choice at a time. */
@Composable
private fun LevelChips(
    videos: List<ExploreVideo>,
    filter: VideoFilter,
    finds: (VideoFilter) -> Boolean,
    onFilter: (VideoFilter) -> Unit,
) {
    val steps = remember(videos) { videoSteps(videos) }
    ChipRow {
        VideoBand.entries.forEach { band ->
            val next = filter.copy(band = band.takeIf { filter.band != it }, step = null)
            FilterChip(
                selected = filter.band == band,
                onClick = { onFilter(next) },
                label = { Text(stringResource(band.labelRes)) },
                enabled = finds(next),
                modifier = Modifier.testTag("explore_level_${band.key}"),
            )
        }
        steps.forEach { step ->
            val next = filter.copy(band = null, step = step.takeIf { filter.step != it })
            FilterChip(
                selected = filter.step == step,
                onClick = { onFilter(next) },
                label = { Text(videoLevelLabel(step)) },
                enabled = finds(next),
                modifier = Modifier.testTag("explore_step_$step"),
            )
        }
    }
}

@Composable
private fun SortMenu(
    newest: Boolean,
    onNewest: (Boolean) -> Unit,
) {
    val easiestLabel = stringResource(R.string.explore_sort_easiest)
    val newestLabel = stringResource(R.string.explore_sort_newest)
    MenuChip(
        tag = "explore_sort",
        label = if (newest) newestLabel else easiestLabel,
        selected = newest,
        choices =
            listOf(
                MenuChoice("easiest", easiestLabel, !newest) { onNewest(false) },
                MenuChoice("newest", newestLabel, newest) { onNewest(true) },
            ),
    )
}

@Composable
private fun TopicMenu(
    filter: VideoFilter,
    finds: (VideoFilter) -> Boolean,
    onFilter: (VideoFilter) -> Unit,
) {
    val all = filter.copy(topic = null)
    MenuChip(
        tag = "explore_topic",
        label = stringResource(filter.topic?.labelRes ?: R.string.explore_filter_topic),
        selected = filter.topic != null,
        choices =
            listOf(MenuChoice("all", stringResource(R.string.explore_all), filter.topic == null) { onFilter(all) }) +
                VideoTopic.entries.map { topic ->
                    val next = filter.copy(topic = topic)
                    MenuChoice(topic.key, stringResource(topic.labelRes), filter.topic == topic, finds(next)) { onFilter(next) }
                },
    )
}

@Composable
private fun LengthMenu(
    filter: VideoFilter,
    finds: (VideoFilter) -> Boolean,
    onFilter: (VideoFilter) -> Unit,
) {
    val all = filter.copy(length = null)
    MenuChip(
        tag = "explore_length",
        label = filter.length?.let { lengthLabel(it) } ?: stringResource(R.string.explore_filter_length),
        selected = filter.length != null,
        choices =
            listOf(MenuChoice("all", stringResource(R.string.explore_all), filter.length == null) { onFilter(all) }) +
                VideoLength.entries.map { length ->
                    val next = filter.copy(length = length)
                    MenuChoice(length.key, lengthLabel(length), filter.length == length, finds(next)) { onFilter(next) }
                },
    )
}

/** Not there for a language whose videos all come from one channel. */
@Composable
private fun ChannelMenu(
    videos: List<ExploreVideo>,
    filter: VideoFilter,
    finds: (VideoFilter) -> Boolean,
    onFilter: (VideoFilter) -> Unit,
) {
    val channels = remember(videos) { videoChannels(videos) }
    if (channels.size < 2) return
    val all = filter.copy(channel = null)
    MenuChip(
        tag = "explore_channel",
        label = filter.channel ?: stringResource(R.string.explore_filter_channel),
        selected = filter.channel != null,
        choices =
            listOf(MenuChoice("all", stringResource(R.string.explore_all), filter.channel == null) { onFilter(all) }) +
                channels.mapIndexed { index, channel ->
                    val next = filter.copy(channel = channel)
                    MenuChoice("$index", channel, filter.channel == channel, finds(next)) { onFilter(next) }
                },
    )
}

@Composable
private fun lengthLabel(length: VideoLength): String {
    val end = length.toMinutes
    return when {
        end == null -> stringResource(R.string.explore_length_over, length.fromMinutes)
        length.fromMinutes == 0 -> stringResource(R.string.explore_length_under, end)
        else -> stringResource(R.string.explore_length_between, length.fromMinutes, end)
    }
}

private class MenuChoice(
    val key: String,
    val label: String,
    val selected: Boolean,
    val enabled: Boolean = true,
    val onPick: () -> Unit,
)

/** A chip that shows what is picked and opens the other [choices]. A pick that makes it wider scrolls it into view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MenuChip(
    tag: String,
    label: String,
    selected: Boolean,
    choices: List<MenuChoice>,
) {
    var open by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val view = remember { BringIntoViewRequester() }
    val margin = with(LocalDensity.current) { 16.dp.toPx() }
    LaunchedEffect(label, size) {
        if (selected && size.width > 0) view.bringIntoView(Rect(-margin, 0f, size.width + margin, size.height.toFloat()))
    }
    Box(Modifier.bringIntoViewRequester(view).onSizeChanged { size = it }) {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label, Modifier.widthIn(max = 200.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.testTag(tag),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        open = false
                        choice.onPick()
                    },
                    trailingIcon = { if (choice.selected) Icon(Icons.Default.Check, contentDescription = null) },
                    enabled = choice.enabled || choice.selected,
                    modifier = Modifier.testTag("${tag}_${choice.key}").semantics { this.selected = choice.selected },
                )
            }
        }
    }
}

/** The languages that have videos, and at the right edge a search that stays put while the row scrolls (owner, 2026-12-29). */
@Composable
private fun VideoLanguageChips(
    languages: List<String>,
    selected: String?,
    onPick: (String) -> Unit,
) {
    if (languages.size < 2) return
    val locale = currentInterfaceLocale()
    var searching by remember { mutableStateOf(false) }
    val row = rememberLazyListState()
    LaunchedEffect(selected) { row.showWhole(languages.indexOf(selected)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            Modifier.weight(1f).fadeWhereMoreFollows(row).testTag("explore_languages"),
            state = row,
            // As wide as the fade, so a picked button that scrolls into view stops clear of it.
            contentPadding = PaddingValues(start = 16.dp, end = LANGUAGE_ROW_FADE),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(languages, key = { it }) { code ->
                FilterChip(
                    selected = code == selected,
                    onClick = { onPick(code) },
                    label = { Text(videoLanguageName(code, locale)) },
                    modifier = Modifier.testTag("explore_language_$code"),
                )
            }
        }
        LanguageSearchButton(onClick = { searching = true })
    }
    if (searching) {
        VideoLanguageSearch(languages, selected, onPick = {
            searching = false
            onPick(it)
        }, onDismiss = { searching = false })
    }
}

/** The search in the shape, height and outline of the language buttons beside it, its edge in line with the videos below. */
@Composable
private fun LanguageSearchButton(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier =
            Modifier
                // The touch area is 4 dp wider than the button on each side, which leaves 16 dp in all.
                .padding(end = 12.dp)
                .testTag("explore_language_search")
                .semantics { role = Role.Button }
                .pressScaled(rememberPressScale(source)),
        shape = FilterChipDefaults.shape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = false),
        interactionSource = source,
    ) {
        Box(Modifier.size(width = 40.dp, height = FilterChipDefaults.Height), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Search, stringResource(R.string.player_search_languages), Modifier.size(20.dp))
        }
    }
}

private val LANGUAGE_ROW_FADE = 20.dp

/** Fades the end of a row that scrolls on, instead of cutting a button in half. */
private fun Modifier.fadeWhereMoreFollows(row: LazyListState): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        if (row.canScrollForward) {
            val fade =
                Brush.horizontalGradient(
                    listOf(Color.Black, Color.Transparent),
                    startX = size.width - LANGUAGE_ROW_FADE.toPx(),
                    endX = size.width,
                )
            drawRect(fade, blendMode = BlendMode.DstIn)
        }
    }

@Composable
private fun VideoLanguageSearch(
    languages: List<String>,
    selected: String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = currentInterfaceLocale()
    var query by remember { mutableStateOf("") }
    val choices =
        remember(languages, locale) {
            languages
                .map { LanguageChoice(it, videoLanguageName(it, locale)) }
                .sortedWith(compareBy(Collator.getInstance(locale)) { it.label })
        }
    LanguagePickerDialog(
        title = stringResource(R.string.settings_third_line_choose),
        choices = choices,
        selectedCode = selected.orEmpty(),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        onChoice = { onPick(it.code) },
        onDismiss = onDismiss,
        testTagPrefix = "explore_video",
    )
}

/** Scrolls just enough to show the whole item at [index]; one that is out of sight comes to the start. */
private suspend fun LazyListState.showWhole(index: Int) {
    if (index < 0) return
    val layout = snapshotFlow { layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
    val item = layout.visibleItemsInfo.find { it.index == index }
    if (item == null) {
        scrollToItem(index)
        return
    }
    val pastEnd = item.offset + item.size - (layout.viewportEndOffset - layout.afterContentPadding)
    val overflow = if (item.offset < 0) item.offset else pastEnd.coerceAtLeast(0)
    if (overflow != 0) animateScrollBy(overflow.toFloat())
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
            VideoText(
                video,
                Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
                titleLines = 1,
                factsLines = 2,
                year = video.publishedYear,
            )
        }
    }
}

@Composable
private fun VideoText(
    video: ExploreVideo,
    modifier: Modifier,
    titleLines: Int,
    factsLines: Int = 1,
    year: String? = null,
) {
    val level = video.level?.let(::videoLevelLabel) ?: stringResource(video.band.labelRes)
    val length = clockTime(video.seconds * 1_000L)
    val facts = listOfNotNull(level, length, stringResource(video.pace.labelRes)).joinToString(" · ")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            video.title,
            style = MaterialTheme.typography.titleSmall,
            minLines = titleLines,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(facts, style = MaterialTheme.typography.bodySmall, maxLines = factsLines, overflow = TextOverflow.Ellipsis)
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Row {
            // A long channel name is cut before the year is.
            Text(
                video.channel,
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodySmall,
                color = quiet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            year?.let { Text(" · $it", style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1) }
        }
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
            if (!TabThumbnails.isMissing(url)) value = TabThumbnails.load(url)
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

@Composable
private fun DailyPractice(
    videos: List<ExploreVideo>,
    open: (String) -> Unit,
) {
    val switches by RemoteSwitchState.switches.collectAsState()
    if (switches.dailyPracticeOff || videos.isEmpty()) return
    var visible by remember { mutableStateOf(false) }
    val title = stringResource(R.string.daily_practice)
    TextButton(onClick = { visible = true }, modifier = Modifier.padding(horizontal = 8.dp).testTag("daily_practice")) { Text(title) }
    if (!visible) return
    val day = rememberPhoneDate().toEpochDay()
    val picks = remember(videos, day) { dailyPicks(videos, day) }
    var band by remember(picks) { mutableStateOf(picks.keys.first()) }
    val video = picks.getValue(band)
    val context = LocalContext.current
    val close = { visible = false }
    val exercise = stringResource(R.string.daily_routine)
    AlertDialog(
        onDismissRequest = close,
        title = { DialogTitle(title, close) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChipRow {
                    picks.keys.forEach { level ->
                        FilterChip(
                            selected = level == band,
                            onClick = { band = level },
                            label = { Text(stringResource(level.labelRes)) },
                            modifier = Modifier.testTag("daily_${level.key}"),
                        )
                    }
                }
                Text(video.title, style = MaterialTheme.typography.titleMedium)
                Text(video.channel, style = MaterialTheme.typography.labelMedium)
                Text(exercise)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                close()
                open(video.id)
            }, modifier = Modifier.testTag("daily_start")) {
                Text(stringResource(R.string.playback_play))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                val task = listOf(title, VideoKeys.watchUrl(video.id), exercise, projectShareUrl()).joinToString("\n\n")
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, task)
                try {
                    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: android.content.ActivityNotFoundException) {
                    // The lesson is still available on devices without a share target.
                }
            }) { Text(stringResource(R.string.milestone_share)) }
        },
    )
}
