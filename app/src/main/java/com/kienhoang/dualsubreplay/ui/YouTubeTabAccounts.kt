package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.FilterChip

// Settings → YouTube tabs → Use different Google accounts (owner decision 2026-10-27, off by default).
// Each account is an Android WebView profile with its own cookies and site data, so it keeps its own
// Google sign-in. Account 1 is WebView's default profile: the sign-in the app always had.

internal const val DIFFERENT_TAB_ACCOUNTS_PREFERENCE = "different_tab_accounts"

/** Whether the menu's Tabs list is unfolded; the list's ▾/▸ choice is kept. */
internal const val DRAWER_TABS_OPEN_PREFERENCE = "drawer_tabs_open"

/** What tapping "+ New tab" opens in the GitHub build (owner decision 2026-12-31). */
internal const val NEW_TAB_DEFAULT_PREFERENCE = "new_tab_default"

internal enum class NewTabDefault(
    val storageValue: String,
    @StringRes val labelRes: Int,
) {
    START_PAGE("start_page", R.string.tabs_new_tab_start_page),
    YOUTUBE("youtube", R.string.tabs_site_youtube),
    WEB_BROWSER("web_browser", R.string.explore_browse_web),
}

internal fun storedNewTabDefault(
    stored: String?,
    webBrowserBuilt: Boolean = WEB_BROWSER_BUILT,
): NewTabDefault {
    if (!webBrowserBuilt) return NewTabDefault.YOUTUBE
    return NewTabDefault.entries.firstOrNull { it.storageValue == stored } ?: NewTabDefault.START_PAGE
}

/** Reset by Reset all settings. */
internal val YOUTUBE_TABS_SETTING_KEYS =
    listOf(DIFFERENT_TAB_ACCOUNTS_PREFERENCE, DRAWER_TABS_OPEN_PREFERENCE, NEW_TAB_DEFAULT_PREFERENCE)

/** WebView profiles need a recent Android System WebView. */
internal fun tabAccountsSupported(): Boolean =
    runCatching {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }.getOrDefault(false)

internal fun tabProfileName(account: Int): String =
    if (normalizeTabAccount(account) ==
        MAIN_TAB_ACCOUNT
    ) {
        Profile.DEFAULT_PROFILE_NAME
    } else {
        "youtube-account-${normalizeTabAccount(account)}"
    }

/** Must run right after the WebView is made, before it loads anything. */
internal fun WebView.useTabAccount(account: Int) {
    if (normalizeTabAccount(account) == MAIN_TAB_ACCOUNT) return
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
    ProfileStore.getInstance().getOrCreateProfile(tabProfileName(account))
    WebViewCompat.setProfile(this, tabProfileName(account))
}

/** The cookies (and so the Google sign-in) of [account]. */
internal fun tabCookieManager(account: Int): CookieManager {
    if (normalizeTabAccount(account) == MAIN_TAB_ACCOUNT) return CookieManager.getInstance()
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return CookieManager.getInstance()
    return ProfileStore.getInstance().getOrCreateProfile(tabProfileName(account)).cookieManager
}

/** True while tabs may use accounts 2 and 3: the setting is on and this phone's WebView can do it. */
@Composable
internal fun rememberDifferentTabAccounts(): State<Boolean> {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val supported = remember { tabAccountsSupported() }
    val on = remember(preferences) { mutableStateOf(supported && preferences.getBoolean(DIFFERENT_TAB_ACCOUNTS_PREFERENCE, false)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == DIFFERENT_TAB_ACCOUNTS_PREFERENCE) {
                    on.value = supported && preferences.getBoolean(DIFFERENT_TAB_ACCOUNTS_PREFERENCE, false)
                }
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return on
}

@Composable
internal fun rememberNewTabDefault(): State<NewTabDefault> {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val choice =
        remember(preferences) {
            mutableStateOf(storedNewTabDefault(preferences.getString(NEW_TAB_DEFAULT_PREFERENCE, null)))
        }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == NEW_TAB_DEFAULT_PREFERENCE) {
                    choice.value = storedNewTabDefault(preferences.getString(NEW_TAB_DEFAULT_PREFERENCE, null))
                }
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return choice
}

/** Settings → YouTube tabs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun YouTubeTabsSettingsSection() {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val supported = remember { tabAccountsSupported() }
    val on by rememberDifferentTabAccounts()
    val newTabDefault by rememberNewTabDefault()
    SettingsHint(stringResource(R.string.tabs_settings_note))
    if (WEB_BROWSER_BUILT) {
        Column(Modifier.fillMaxWidth().settingAnchor("new_tab_default_setting").padding(vertical = 6.dp)) {
            Text(stringResource(R.string.tabs_new_tab_default_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.tabs_new_tab_default_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NewTabDefault.entries.forEach { option ->
                    FilterChip(
                        selected = newTabDefault == option,
                        onClick = { preferences.edit().putString(NEW_TAB_DEFAULT_PREFERENCE, option.storageValue).apply() },
                        label = { Text(stringResource(option.labelRes)) },
                        modifier = Modifier.testTag("new_tab_default_${option.storageValue}"),
                    )
                }
            }
        }
    }
    if (supported) {
        SettingsSwitchRow(
            title = stringResource(R.string.tabs_different_accounts_title),
            description = stringResource(R.string.tabs_different_accounts_description),
            checked = on,
            onCheckedChange = { preferences.edit().putBoolean(DIFFERENT_TAB_ACCOUNTS_PREFERENCE, it).apply() },
            testTag = "different_tab_accounts_switch",
        )
    } else {
        SettingsHint(stringResource(R.string.tabs_different_accounts_unsupported))
    }
}
