package com.kienhoang.dualsubreplay.mods

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** A page-script mod may name at most this many sites, each of which the learner allows on its own. */
internal const val MAX_MOD_HOSTS = 10
internal const val SITE_ADAPTER_FILE = "site-adapter.json"
internal const val SCRIPT_FOLDER = "script"
internal const val DEFAULT_USERSCRIPT = "$SCRIPT_FOLDER/main.js"
internal const val MAX_USERSCRIPT_BYTES = 512L * 1024
internal const val MAX_MOD_CSS = 8_000
internal const val MAX_MOD_SELECTOR = 200
internal const val MAX_URL_PATTERNS = 10
internal const val MAX_URL_PATTERN = 120

private val HOST_LABEL = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

/**
 * A plain public host such as `example.org`: lower case, two labels or more, no port, no wildcard, and a top-level
 * label with a letter so an IP address never passes. `localhost` has one label, so it never passes either.
 */
internal fun isModHost(host: String): Boolean {
    if (host.length !in 4..253 || host != host.lowercase(Locale.ROOT)) return false
    val labels = host.split('.')
    return labels.size >= 2 && labels.all { HOST_LABEL.matches(it) } && labels.last().any { it.isLetter() }
}

/** Sites and their subdomains that no mod may ever run on: YouTube, Google, sign-in providers and payments. */
private val BLOCKED_MOD_DOMAINS =
    setOf(
        "youtube.com",
        "youtu.be",
        "youtube-nocookie.com",
        "youtubekids.com",
        "googlevideo.com",
        "gmail.com",
        "googleapis.com",
        "gstatic.com",
        "googleusercontent.com",
        "withgoogle.com",
        "goo.gl",
        "g.co",
        "paypal.com",
        "stripe.com",
        "microsoftonline.com",
        "live.com",
        "apple.com",
        "icloud.com",
        "facebook.com",
        "okta.com",
        "auth0.com",
        "onelogin.com",
        "github.com",
        "claude.ai",
        "anthropic.com",
        "momo.vn",
        "zalopay.vn",
        "vnpay.vn",
        "acb.com.vn",
        "bidv.com.vn",
    )

/** A host label that marks a sign-in page, wherever it stands, such as `accounts.example.com`. */
private val BLOCKED_MOD_LABELS =
    setOf("accounts", "account", "login", "signin", "sign-in", "auth", "oauth", "sso", "id", "identity", "passport", "secure")

private val BLOCKED_MOD_SUFFIXES = listOf(".local", ".localhost", ".internal", ".home.arpa", ".onion")

/**
 * True for a host that page scripts must never touch, whatever a mod asks: every Google and YouTube host (any
 * `google.*`), sign-in providers and sign-in subdomains, payment services, anything with `bank` in a label, and
 * local network names. No list can name every bank, which is why the learner also allows each site by hand.
 */
internal fun isBlockedModHost(host: String): Boolean {
    val name = host.lowercase(Locale.ROOT).trimEnd('.')
    if (!isModHost(name)) return true
    val labels = name.split('.')
    return BLOCKED_MOD_DOMAINS.any { name == it || name.endsWith(".$it") } ||
        BLOCKED_MOD_SUFFIXES.any { name.endsWith(it) } ||
        labels.any { it == "google" || it in BLOCKED_MOD_LABELS || "bank" in it }
}

/**
 * The manifest's `hosts`: one to [MAX_MOD_HOSTS] plain hosts, no repeats. Null when the field is missing or bad;
 * [isBlockedModHost] is checked by the caller so it can say why.
 */
internal fun modHostsOf(value: Any?): List<String>? {
    val hosts = (value as? JSONArray)?.strings() ?: return null
    if (hosts.isEmpty() || hosts.size > MAX_MOD_HOSTS || hosts.toSet().size != hosts.size) return null
    return hosts.takeIf { list -> list.all(::isModHost) }
}

/** A page script inside the mod's `script/` folder, named with plain parts only and ending in `.js`. */
internal fun isUserscriptPath(path: String): Boolean {
    val parts = path.split('/')
    return parts.size >= 2 &&
        parts.first() == SCRIPT_FOLDER &&
        path.length <= 200 &&
        path.endsWith(".js") &&
        parts.all { it.isNotEmpty() && it != "." && it != ".." && !it.startsWith('.') && SCRIPT_PART.matches(it) }
}

private val SCRIPT_PART = Regex("^[A-Za-z0-9._-]+$")

/**
 * What a site adapter asks the app's own audited page script to do: where the captions are, which subtitle files to
 * read, and some CSS to tidy the page. It holds no code. [hosts] is the subset of the manifest's hosts it applies to.
 */
internal data class ModSiteAdapter(
    val hosts: List<String>,
    val captionSelector: String? = null,
    val subtitleUrlPatterns: List<String> = emptyList(),
    val customCss: String = "",
)

private val ADAPTER_KEYS = setOf("hosts", "captionSelector", "subtitleUrlPatterns", "customCss")

/** Fields the spec names that this build does not read yet; a mod that uses them needs a newer app. */
private val LATER_ADAPTER_KEYS = setOf("videoSelector", "articleSelector")

/**
 * `site-adapter.json`, checked to fail closed: every value has a type, a size and a character set, the CSS cannot
 * load anything, and the adapter must do something. Its `hosts`, when given, must all be in [manifestHosts].
 */
internal fun parseSiteAdapter(
    text: String,
    manifestHosts: List<String>,
): ModCheck<ModSiteAdapter> {
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return ModCheck.Refused(ModProblem.BAD_ADAPTER)
    val keys = json.keys().asSequence().toList()
    if (keys.any { it in LATER_ADAPTER_KEYS }) return ModCheck.Refused(ModProblem.NEWER_APP)
    if (keys.any { it !in ADAPTER_KEYS }) return ModCheck.Refused(ModProblem.BAD_ADAPTER)
    val hosts =
        when (val value = json.opt("hosts")) {
            null -> manifestHosts
            else -> modHostsOf(value)?.takeIf { manifestHosts.containsAll(it) } ?: return ModCheck.Refused(ModProblem.BAD_ADAPTER)
        }
    val selector =
        when (val value = json.opt("captionSelector")) {
            null -> null
            is String -> value.trim().takeIf(::isSafeModSelector) ?: return ModCheck.Refused(ModProblem.BAD_ADAPTER)
            else -> return ModCheck.Refused(ModProblem.BAD_ADAPTER)
        }
    val patterns =
        when (val value = json.opt("subtitleUrlPatterns")) {
            null -> emptyList()
            is JSONArray ->
                value.strings()?.takeIf { it.size <= MAX_URL_PATTERNS && it.all(::isSafeModUrlPattern) }
                    ?: return ModCheck.Refused(ModProblem.BAD_ADAPTER)
            else -> return ModCheck.Refused(ModProblem.BAD_ADAPTER)
        }
    val css =
        when (val value = json.opt("customCss")) {
            null -> ""
            is String -> value.takeIf(::isSafeModCss) ?: return ModCheck.Refused(ModProblem.BAD_ADAPTER)
            else -> return ModCheck.Refused(ModProblem.BAD_ADAPTER)
        }
    if (selector == null && patterns.isEmpty() && css.isBlank()) return ModCheck.Refused(ModProblem.BAD_ADAPTER)
    return ModCheck.Ok(ModSiteAdapter(hosts, selector, patterns, css))
}

/** A CSS selector with no braces, semicolons, angle brackets, at-rules, escapes or control characters. */
internal fun isSafeModSelector(selector: String): Boolean =
    selector.length in 1..MAX_MOD_SELECTOR &&
        selector.none { it in "{}<>;@\\" || it.isISOControl() }

/** A URL pattern of plain URL characters where `*` stands for anything, with enough fixed text to mean something. */
internal fun isSafeModUrlPattern(pattern: String): Boolean =
    pattern.length in 1..MAX_URL_PATTERN &&
        URL_PATTERN.matches(pattern) &&
        pattern.count { it != '*' } >= 3

private val URL_PATTERN = Regex("^[A-Za-z0-9._~/*?=&%:-]+$")

/** CSS words that could load something, run something or hide what it does. */
private val CSS_BLOCKED =
    listOf("url(", "image-set(", "@import", "@font-face", "@namespace", "expression(", "javascript:", "behavior", "-moz-binding", "src(")

/**
 * Layout and colour CSS only: under [MAX_MOD_CSS] characters, no backslash escapes or angle brackets, and nothing
 * from [CSS_BLOCKED] even with spaces in between, so the page can be tidied but nothing can load from elsewhere.
 */
internal fun isSafeModCss(css: String): Boolean {
    if (css.length > MAX_MOD_CSS || css.any { it == '\\' || it == '<' || (it.isISOControl() && it !in "\n\r\t") }) return false
    val squeezed = css.lowercase(Locale.ROOT).filterNot { it.isWhitespace() }
    return CSS_BLOCKED.none { it in squeezed } && "/*" !in squeezed
}
