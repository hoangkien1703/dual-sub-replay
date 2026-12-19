package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable

@Composable
internal fun SupportSponsorDialog(
    onDismiss: () -> Unit,
    onOpenSponsor: (String) -> Unit,
) = Unit

@Composable
internal fun SponsorReturnThankYouHost(
    pending: Boolean,
    onConsumed: () -> Unit,
) = Unit
