package com.kienhoang.dualsubreplay.data

import org.json.JSONObject

/**
 * The Google identity behind a cloud account, which stays the same after the account is deleted and
 * created again, while the account's own user ID changes.
 */
internal fun cloudGoogleIdentity(user: JSONObject): String? {
    val identities = user.optJSONArray("identities")
    if (identities != null) {
        for (index in 0 until identities.length()) {
            val identity = identities.optJSONObject(index) ?: continue
            if (identity.optString("provider") != "google") continue
            val id = identity.optString("id").ifBlank { identity.optJSONObject("identity_data")?.optString("sub").orEmpty() }
            if (id.isNotBlank()) return id
        }
    }
    return user
        .optJSONObject("user_metadata")
        ?.optString("sub")
        ?.takeIf { it.isNotBlank() }
}

/**
 * Whether this device's library may sync with [user]. A library belongs to one Google account. Installs
 * from before the Google identity was saved compare the account's user ID instead.
 */
internal fun cloudOwnerAllowed(
    savedUser: String?,
    savedGoogle: String?,
    user: String,
    google: String?,
): Boolean =
    when {
        savedGoogle != null && google != null -> savedGoogle == google
        savedUser != null -> savedUser == user
        else -> true
    }

/**
 * Whether a failed request means the saved session can never work again (refresh token used or revoked,
 * account deleted on another device), as opposed to a network or server problem worth retrying. A sync
 * call answers 400 for a full library or a rejected entry, so only a refresh treats 400 as the end.
 */
internal fun cloudSessionEnded(
    code: Int,
    refreshing: Boolean,
): Boolean = code == 401 || code == 403 || (refreshing && code == 400)
