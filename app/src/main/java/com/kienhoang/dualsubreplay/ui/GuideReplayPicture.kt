package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.brandBackground
import com.kienhoang.dualsubreplay.ui.theme.brandColors
import com.kienhoang.dualsubreplay.ui.theme.brandTint

/**
 * The guide's "Dual subtitles while you watch" picture: the café as the video, with the customer's line in the app's
 * subtitle box over it (owner, 2026-12-23: nobody real and no logo in the guide). The next page,
 * [GuideReplayPicture], lists the same talk line by line.
 */
@Composable
internal fun GuideSubtitlesPicture(
    learning: String?,
    native: String?,
    modifier: Modifier = Modifier,
) {
    val (original, translation) = cafeLanguages(learning, native)
    GuidePicture(R.string.onboarding_guide_dual_subtitles_image, "guide_subtitles_picture", modifier) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            CafeScene(Modifier.fillMaxSize())
            // The box and its colours are the ones LearningSubtitleOverlay starts with; it stays dark on every theme.
            Column(
                Modifier
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .background(subtitleBoxBackgroundColor(DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY), RoundedCornerShape(9.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    CAFE_LINES.getValue(original)[PLAYING_LINE],
                    color = subtitleColor(DEFAULT_ORIGINAL_COLOR_KEY),
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    CAFE_LINES.getValue(translation)[PLAYING_LINE],
                    color = subtitleColor(DEFAULT_TRANSLATED_COLOR_KEY),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * The guide's "Replay any line instantly" picture: a café drawn for the app, with the caption panel under it and the
 * play button of the line being spoken lit up (owner, 2026-12-23: nobody real and no other app in it).
 */
@Composable
internal fun GuideReplayPicture(
    learning: String?,
    native: String?,
    modifier: Modifier = Modifier,
) {
    val languages = cafeLanguages(learning, native)
    GuidePicture(R.string.onboarding_guide_replay_image, "guide_replay_picture", modifier) {
        Column(Modifier.fillMaxSize()) {
            CafeScene(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            CafePanelHeader(languages)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                val original = CAFE_LINES.getValue(languages.first)
                val translation = CAFE_LINES.getValue(languages.second)
                original.indices.forEach { CafeLine(original[it], translation[it], playing = it == PLAYING_LINE) }
            }
        }
    }
}

/**
 * A guide picture with lines in the languages just chosen. It is laid out at one fixed size and scaled to its frame
 * like a photo, so the phone's text size does not break it; TalkBack reads it as one picture.
 */
@Composable
private fun GuidePicture(
    @StringRes descriptionRes: Int,
    tag: String,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val description = stringResource(descriptionRes)
    BoxWithConstraints(
        modifier.background(MaterialTheme.colorScheme.background).clearAndSetSemantics {
            contentDescription = description
            role = Role.Image
            testTag = tag
        },
    ) {
        val density = Density(constraints.maxWidth / PICTURE_WIDTH, fontScale = 1f)
        CompositionLocalProvider(LocalDensity provides density, content = content)
    }
}

@Composable
private fun CafeScene(modifier: Modifier) =
    Image(
        painterResource(R.drawable.guide_cafe_scene),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )

@Composable
private fun CafePanelHeader(languages: Pair<String, String>) {
    val locale = currentInterfaceLocale()
    Column(Modifier.padding(top = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(width = 28.dp, height = 3.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
        Row(
            Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = Modifier.brandTint(brandColors())
            Icon(Icons.Default.ClosedCaption, null, tint.size(16.dp), MaterialTheme.colorScheme.primary)
            Text(
                "${languageDisplayName(languages.first, locale)} → ${languageDisplayName(languages.second, locale)}",
                Modifier.weight(1f).padding(horizontal = 7.dp),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PanelIcon(Icons.Default.Settings)
            Spacer(Modifier.width(14.dp))
            PanelIcon(Icons.Default.Close)
        }
    }
}

@Composable
private fun PanelIcon(icon: ImageVector) = Icon(icon, contentDescription = null, Modifier.size(17.dp), MaterialTheme.colorScheme.onSurface)

/** One line as the caption panel shows it ([CompactSubtitleCard]), smaller; the [playing] one has the glow. */
@Composable
private fun CafeLine(
    original: String,
    translation: String,
    playing: Boolean,
) {
    val light = appThemeIsLight()
    Row(
        Modifier
            .fillMaxWidth()
            .subtitleLineSurface(playing, boxed = true, SUBTITLE_LINE_CORNER)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CafePlayButton(playing)
        Column(Modifier.padding(start = 10.dp)) {
            Text(
                original,
                color = subtitleColor(DEFAULT_ORIGINAL_COLOR_KEY, light),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                translation,
                color = subtitleColor(DEFAULT_TRANSLATED_COLOR_KEY, light),
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
            )
        }
    }
}

@Composable
private fun CafePlayButton(playing: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        if (playing) {
            Canvas(Modifier.fillMaxSize()) {
                val reach = size.minDimension * GLOW_REACH
                val glow = listOf(colors.primary.copy(alpha = .75f), colors.primary.copy(alpha = .28f), Color.Transparent)
                drawCircle(Brush.radialGradient(glow, radius = reach), reach)
            }
        }
        val circle = Modifier.fillMaxSize()
        Box(if (playing) circle.brandBackground(brandColors(), CircleShape) else circle.background(colors.surfaceVariant, CircleShape))
        Icon(
            Icons.Default.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = if (playing) colors.onPrimary else colors.onSurface,
        )
    }
}

/**
 * The languages the picture shows: the chosen ones when the café lines exist in them (English otherwise), and never
 * the same one twice, so the second line always looks like a translation.
 */
internal fun cafeLanguages(
    learning: String?,
    native: String?,
): Pair<String, String> {
    val translation = cafeLanguage(native)
    val original = cafeLanguage(learning).takeUnless { it == translation } ?: if (translation == "en") "es" else "en"
    return original to translation
}

private fun cafeLanguage(code: String?): String {
    val key = code?.lowercase().orEmpty()
    return key.takeIf(CAFE_LINES::containsKey) ?: key.substringBefore('-').takeIf(CAFE_LINES::containsKey) ?: "en"
}

/** The pictures are laid out as if they were this many dp wide. */
private const val PICTURE_WIDTH = 300f
private const val GLOW_REACH = 0.8f

/** Which of the lines is being spoken: the customer's. */
private const val PLAYING_LINE = 1

/** What the barista, the customer and the barista say, in the languages of [welcomeGreeting]. */
internal val CAFE_LINES =
    mapOf(
        "en" to listOf("Hi, what can I get you?", "Could I have a coffee, please?", "Of course. For here or to go?"),
        "vi" to listOf("Chào bạn, bạn dùng gì ạ?", "Cho tôi xin một ly cà phê nhé.", "Dạ. Bạn uống ở đây hay mang đi ạ?"),
        "ja" to listOf("いらっしゃいませ。ご注文は？", "コーヒーを一つお願いできますか？", "はい。店内ですか、お持ち帰りですか？"),
        "ko" to listOf("안녕하세요, 뭐 드릴까요?", "커피 한 잔 주시겠어요?", "네. 드시고 가세요, 가져가세요?"),
        "zh" to listOf("您好，请问要点什么？", "可以给我一杯咖啡吗？", "当然。在这儿喝还是带走？"),
        "zh-tw" to listOf("您好，請問要點什麼？", "可以給我一杯咖啡嗎？", "當然。內用還是外帶？"),
        "es" to listOf("Hola, ¿qué le sirvo?", "¿Me da un café, por favor?", "Claro. ¿Para aquí o para llevar?"),
        "pt" to listOf("Olá, o que vai querer?", "Pode me trazer um café, por favor?", "Claro. Para tomar aqui ou para levar?"),
        "fr" to listOf("Bonjour, vous désirez ?", "Je voudrais un café, s'il vous plaît.", "Bien sûr. Sur place ou à emporter ?"),
        "de" to listOf("Hallo, was darf es sein?", "Könnte ich bitte einen Kaffee haben?", "Gern. Für hier oder zum Mitnehmen?"),
        "it" to listOf("Salve, cosa le porto?", "Potrei avere un caffè, per favore?", "Certo. Da bere qui o da portare via?"),
        "ru" to listOf("Здравствуйте, что желаете?", "Можно мне кофе, пожалуйста?", "Конечно. Здесь или с собой?"),
        "id" to listOf("Halo, mau pesan apa?", "Boleh saya pesan kopi?", "Tentu. Minum di sini atau dibawa pulang?"),
        "az" to listOf("Salam, nə istərdiniz?", "Bir qəhvə ala bilərəm?", "Əlbəttə. Burada içəcəksiniz, yoxsa aparacaqsınız?"),
        "th" to listOf("สวัสดีค่ะ รับอะไรดีคะ", "ขอกาแฟหนึ่งแก้วได้ไหม", "ได้ค่ะ ทานที่นี่หรือกลับบ้านคะ"),
        "hi" to listOf("नमस्ते, आप क्या लेंगे?", "क्या मुझे एक कॉफ़ी मिल सकती है?", "ज़रूर। यहीं पिएँगे या साथ ले जाएँगे?"),
        "tr" to listOf("Merhaba, ne alırdınız?", "Bir kahve alabilir miyim, lütfen?", "Tabii. Burada mı, paket mi?"),
    )
