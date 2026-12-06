package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R

/** Settings → Ads and sponsors (GitHub builds only). */
@Composable
internal fun AdSkipSettingsSection() {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val settings by rememberAdSkipSettings()
    SettingsSwitchRow(
        title = stringResource(R.string.ads_skip_ads_title),
        description = stringResource(R.string.ads_skip_ads_description),
        checked = settings.skipAds,
        onCheckedChange = { preferences.edit().putBoolean(SKIP_ADS_PREFERENCE, it).apply() },
        testTag = "skip_ads_switch",
    )
    SettingsSwitchRow(
        title = stringResource(R.string.ads_skip_sponsors_title),
        description = stringResource(R.string.ads_skip_sponsors_description),
        checked = settings.skipSponsors,
        onCheckedChange = { preferences.edit().putBoolean(SKIP_SPONSORS_PREFERENCE, it).apply() },
        testTag = "skip_sponsors_switch",
    )
    if (settings.skipSponsors) {
        SettingsSwitchRow(
            title = stringResource(R.string.ads_always_skip_sponsors_title),
            description = stringResource(R.string.ads_always_skip_sponsors_description),
            checked = settings.alwaysSkipSponsors,
            onCheckedChange = { preferences.edit().putBoolean(ALWAYS_SKIP_SPONSORS_PREFERENCE, it).apply() },
            testTag = "always_skip_sponsors_switch",
        )
    }
    SettingsHint(stringResource(R.string.ads_note))
    val lastAd by AdSkipReport.lastAd.collectAsState()
    val sponsorParts by AdSkipReport.sponsorParts.collectAsState()
    lastAd?.let { SettingsHint(stringResource(R.string.ads_last_ad_check, it)) }
    sponsorParts?.let { SettingsHint(stringResource(R.string.ads_sponsor_parts_check, it)) }
}
