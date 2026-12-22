package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton

private enum class SetupPickerMode { NATIVE, LEARNING }

/**
 * First-launch languages. "Your native language" starts on [initialNativeLanguage] (the phone's language,
 * owner request 2026-12-13) and can be changed; Skip reports what that field shows. The learning language
 * starts on [suggestedLearningLanguage] until the user picks one.
 */
@Composable
fun LanguageSetupScreen(
    onComplete: (nativeLanguage: String, learningLanguage: String) -> Unit,
    onSkip: (nativeLanguage: String?) -> Unit,
    initialNativeLanguage: String? = null,
    continuedLogo: Modifier? = null,
) {
    var nativeLanguage by remember {
        mutableStateOf(initialNativeLanguage?.let(TranslationLanguages::targetCode)?.takeIf { TranslationLanguages.availableTarget(it) })
    }
    // Until the user picks one, the learning language follows the native one (English for non-English speakers).
    var pickedLearningLanguage by remember { mutableStateOf<String?>(null) }
    val learningLanguage = pickedLearningLanguage ?: suggestedLearningLanguage(nativeLanguage)
    var pickerMode by remember { mutableStateOf<SetupPickerMode?>(null) }
    val interfaceLocale = currentInterfaceLocale()
    val nativeTitle = stringResource(R.string.onboarding_language_native_title)
    val learningTitle = stringResource(R.string.onboarding_language_learning_title)
    // Everything on the page comes in top to bottom after the greeting (owner test 2026-12-15).
    val cascade = rememberWelcomeCascade(continued = continuedLogo != null)

    pickerMode?.let { mode ->
        SetupLanguagePicker(
            mode = mode,
            title = if (mode == SetupPickerMode.NATIVE) nativeTitle else learningTitle,
            selectedCode = if (mode == SetupPickerMode.NATIVE) nativeLanguage else learningLanguage,
            onChoice = { code ->
                if (mode == SetupPickerMode.NATIVE) {
                    nativeLanguage = TranslationLanguages.targetCode(code)
                } else {
                    pickedLearningLanguage = TranslationLanguages.normalize(code)
                }
                pickerMode = null
            },
            onDismiss = { pickerMode = null },
        )
    }

    val insets = if (continuedLogo != null) Modifier.safeDrawingPadding() else Modifier
    Surface(
        modifier = Modifier.fillMaxSize().then(insets).testTag("language_setup_screen"),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WelcomeLogoIntro(
                learningLanguage = learningLanguage,
                nativeLanguage = nativeLanguage,
                title = stringResource(R.string.onboarding_language_welcome),
                intro = stringResource(R.string.onboarding_language_intro),
                cascade = cascade,
                continuedLogo = continuedLogo,
            )
            Spacer(Modifier.height(28.dp))

            SetupLanguageField(
                label = nativeTitle,
                helper = stringResource(R.string.onboarding_language_native_helper),
                selection = nativeLanguage?.let { languageDisplayName(it, interfaceLocale) },
                onClick = { pickerMode = SetupPickerMode.NATIVE },
                testTag = "native_language_picker",
                modifier = Modifier.welcomeDropIn(cascade, WelcomeStep.NATIVE_FIELD),
            )
            Spacer(Modifier.height(18.dp))
            SetupLanguageField(
                label = learningTitle,
                helper = stringResource(R.string.onboarding_language_learning_helper),
                selection = learningLanguage?.let { languageDisplayName(it, interfaceLocale) },
                onClick = { pickerMode = SetupPickerMode.LEARNING },
                testTag = "learning_language_picker",
                modifier = Modifier.welcomeDropIn(cascade, WelcomeStep.LEARNING_FIELD),
            )

            Spacer(Modifier.weight(1f))

            SetupButtons(
                modifier = Modifier.welcomeDropIn(cascade, WelcomeStep.BUTTONS),
                onContinue = {
                    val native = nativeLanguage
                    val learning = learningLanguage
                    if (native != null && learning != null) onComplete(native, learning)
                },
                canContinue = nativeLanguage != null && learningLanguage != null,
                onSkip = { onSkip(nativeLanguage) },
            )
        }
    }
}

/** The language list for one field; its search starts empty each time it opens. */
@Composable
private fun SetupLanguagePicker(
    mode: SetupPickerMode,
    title: String,
    selectedCode: String?,
    onChoice: (code: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    // The picker shows catalog names in the interface language and searches both names.
    val choices = remember { TranslationLanguages.choices().map { LanguageChoice(it.code, it.name) } }
    LanguagePickerDialog(
        title = title,
        choices = choices,
        selectedCode = selectedCode.orEmpty(),
        searchQuery = searchQuery,
        onSearchQueryChange = { searchQuery = it },
        onChoice = { choice -> onChoice(choice.code) },
        onDismiss = onDismiss,
        testTagPrefix = mode.name.lowercase(),
    )
}

/** Continue (needs both languages) and Skip for now. */
@Composable
private fun SetupButtons(
    onContinue: () -> Unit,
    canContinue: Boolean,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Button(
            onClick = onContinue,
            enabled = canContinue,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .tvButtonFocusRing()
                    .testTag("onboarding_continue"),
        ) {
            Text(stringResource(R.string.onboarding_language_continue))
        }
        TextButton(
            onClick = onSkip,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("onboarding_skip"),
        ) {
            Text(
                stringResource(R.string.onboarding_language_skip_for_now),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SetupLanguageField(
    label: String,
    helper: String,
    selection: String?,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().testTag(testTag),
        ) {
            Text(
                text = selection ?: stringResource(R.string.onboarding_language_select),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selection == null) MaterialTheme.colorScheme.primary else Color.Unspecified,
            )
        }
        Text(helper, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
    }
}
