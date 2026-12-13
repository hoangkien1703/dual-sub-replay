package com.kienhoang.dualsubreplay.ui

import android.content.res.Resources
import com.kienhoang.dualsubreplay.translation.TranslationLanguages

/*
 * "Your native language" from the phone (owner request 2026-12-13, spec
 * docs/specs/2026-12-13-default-text-size-and-phone-language.md): the first-launch screen starts with the
 * phone's language picked, and English stands in when the phone's language is not one the app translates to.
 */

/** The native language when the phone's language can't be used (it was Vietnamese before 2026-12-13). */
internal const val FALLBACK_NATIVE_LANGUAGE = "en"

/**
 * "Translate to" for people who finished or skipped first launch before 2026-12-13 without saving one:
 * the app then read Vietnamese, so they keep it.
 */
internal const val LEGACY_DEFAULT_TARGET_LANGUAGE = "vi"

/** Phone language codes the translation catalog spells another way. */
private val PHONE_LANGUAGE_ALIASES =
    mapOf(
        "fil" to "tl",
        "in" to "id",
        "iw" to "he",
        "ji" to "yi",
        "nb" to "no",
        "nn" to "no",
    )

/**
 * The first of the phone's languages ([languageTags], BCP 47, in the phone's order) that the app translates to,
 * or English. Traditional Chinese tags (zh-TW, zh-Hant…) give Traditional Chinese.
 */
internal fun phoneNativeLanguage(languageTags: List<String>): String =
    languageTags.firstNotNullOfOrNull(::supportedPhoneLanguage) ?: FALLBACK_NATIVE_LANGUAGE

private fun supportedPhoneLanguage(tag: String): String? {
    val clean = tag.trim().replace('_', '-')
    if (clean.isEmpty()) return null
    val base = clean.substringBefore('-').lowercase()
    val spelled = PHONE_LANGUAGE_ALIASES[base]?.let { alias -> alias + clean.drop(base.length) } ?: clean
    return TranslationLanguages.targetCode(spelled).takeIf(TranslationLanguages::isSupported)
}

/**
 * "Translate to" at startup: a supported saved language wins. Without one, someone past first launch keeps
 * the old Vietnamese default, and a new install starts from [phoneDefault].
 */
internal fun initialTargetLanguage(
    stored: String?,
    onboardingCompleted: Boolean,
    phoneDefault: () -> String,
): String =
    stored?.takeIf(TranslationLanguages::isSupported)
        ?: if (onboardingCompleted) LEGACY_DEFAULT_TARGET_LANGUAGE else phoneDefault()

/**
 * The learning language picked in advance on the first-launch screen (owner request 2026-12-13): English when
 * the native language is set and isn't English, since that is what most such learners study; otherwise none.
 */
internal fun suggestedLearningLanguage(nativeLanguage: String?): String? =
    nativeLanguage?.takeIf { it != FALLBACK_NATIVE_LANGUAGE }?.let { FALLBACK_NATIVE_LANGUAGE }

/** The phone's own languages (not the app's interface language), first first; empty if they can't be read. */
internal fun systemLanguageTags(): List<String> =
    runCatching {
        val locales = Resources.getSystem().configuration.locales
        List(locales.size()) { index -> locales[index].toLanguageTag() }
    }.getOrDefault(emptyList())
