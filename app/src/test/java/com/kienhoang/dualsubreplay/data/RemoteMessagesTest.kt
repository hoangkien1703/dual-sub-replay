package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate
import java.util.Base64
import java.util.Locale

/** Signed messages for the mailbox (owner pick 2026-12-08). */
class RemoteMessagesTest {
    @Test
    fun playReviewsExactButtonDestinationsEvenForOldMessages() {
        val releases = "https://github.com/$UPDATE_REPOSITORY/releases"
        assertEquals(releases, messageDestination(releases, false))
        assertEquals(COMMUNITY_INVITE, messageDestination("${PROJECT_SITE_URL}discord/", true))
        assertEquals(COMMUNITY_INVITE, messageDestination("https://linamiapp.com/discord/", true))
        val reviewed =
            listOf(
                PLAY_STORE_PAGE_URL,
                PLAY_SOURCE_URL,
                PLAY_PRIVACY_URL,
                PLAY_PRIVACY_DOMAIN_URL,
                PLAY_TEST_DISCUSSION_URL,
                COMMUNITY_INVITE,
            )
        for (url in reviewed) {
            assertTrue(isAllowedMessageLink(url))
            assertEquals(url, messageDestination(url, true))
        }
        for (url in listOf(releases, PROJECT_SITE_URL, "$PLAY_SOURCE_URL/../..", "$PLAY_STORE_PAGE_URL.other", "$COMMUNITY_INVITE?x")) {
            assertNull(messageDestination(url, true))
        }
        assertFalse(isAllowedMessageLink("$PLAY_TEST_JOIN_URL.other"))
    }

    private val keys = newKeys()

    private fun newKeys(): KeyPair =
        KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }

    private fun envelope(
        payload: String,
        signer: KeyPair = keys,
    ): String {
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val signature =
            Signature.getInstance("SHA256withECDSA").run {
                initSign(signer.private)
                update(bytes)
                sign()
            }
        return JSONObject()
            .put("schema", 1)
            .put("payload", Base64.getEncoder().encodeToString(bytes))
            .put("signature", Base64.getEncoder().encodeToString(signature))
            .toString()
    }

    private fun message(extra: JSONObject.() -> Unit = {}): JSONObject =
        JSONObject()
            .put("id", "christmas-2026")
            .put("title", JSONObject().put("en", "Merry Christmas").put("vi", "Giáng sinh vui vẻ").put("pt-BR", "Feliz Natal"))
            .put("body", JSONObject().put("en", "Thank you for learning with us.").put("vi", "Cảm ơn bạn."))
            .apply(extra)

    private fun payload(vararg messages: JSONObject): String =
        JSONObject()
            .put("schema", 1)
            .put("signed_at", 1_800_000_000L)
            .put("messages", JSONArray(messages.toList()))
            .toString()

    @Test
    fun theAppsKeyIsAValidP256Key() {
        assertEquals("EC", messagesPublicKey().algorithm)
    }

    @Test
    fun aFileSignedByTheProjectsKeyIsRead() {
        val signed = verifiedMessages(envelope(payload(message())), keys.public)
        assertNotNull(signed)
        assertEquals(1_800_000_000L, signed!!.signedAtSeconds)
        assertEquals("christmas-2026", signed.messages.single().id)
    }

    @Test
    fun anotherKeyOrAChangedPayloadIsRefused() {
        assertNull(verifiedMessages(envelope(payload(message()), signer = newKeys()), keys.public))
        val tampered =
            JSONObject(envelope(payload(message())))
                .put("payload", Base64.getEncoder().encodeToString(payload(message { put("id", "other") }).toByteArray()))
                .toString()
        assertNull(verifiedMessages(tampered, keys.public))
        assertNull(verifiedMessages("not json", keys.public))
        assertNull(verifiedMessages(JSONObject(envelope(payload(message()))).put("schema", 2).toString(), keys.public))
    }

    @Test
    fun aMessageNeedsEnglishAndPlainLimitsOrItIsDropped() {
        val noEnglish = message { put("title", JSONObject().put("vi", "Chào")) }
        val tooLong = message { put("id", "long").put("body", JSONObject().put("en", "x".repeat(MAX_MESSAGE_BODY + 1))) }
        val badId = message { put("id", "Bad Id") }
        val badDate = message { put("id", "date").put("from", "25 Dec") }
        val badBuild = message { put("id", "build").put("build", "ios") }
        val good = message { put("id", "good") }
        val signed = parseSignedPayload(payload(noEnglish, tooLong, badId, badDate, badBuild, good))
        assertEquals(listOf("good"), signed!!.messages.map { it.id })
    }

    @Test
    fun linksMayOnlyOpenTheProjectsOwnPages() {
        assertTrue(isAllowedMessageLink("https://github.com/hoangkien1703/dual-sub-replay/releases"))
        assertTrue(isAllowedMessageLink("https://hoangkien1703.github.io/dual-sub-replay/"))
        assertTrue(isAllowedMessageLink("https://linamiapp.com/"))
        assertTrue(isAllowedMessageLink("https://linamiapp.com/vi/"))
        assertFalse(isAllowedMessageLink("http://linamiapp.com/"))
        assertFalse(isAllowedMessageLink("https://linamiapp.com.example.com/"))
        assertFalse(isAllowedMessageLink("https://user@linamiapp.com/"))
        assertTrue(isAllowedMessageLink("https://play.google.com/store/apps/details?id=com.kienhoang.dualsubreplay.play"))
        assertTrue(isAllowedMessageLink("https://play.google.com/apps/testing/com.kienhoang.dualsubreplay.play"))
        assertTrue(isAllowedMessageLink("https://groups.google.com/g/dualsub-replay-testers"))
        assertTrue(isAllowedMessageLink("https://discord.gg/qgcYvwvEw6"))
        assertFalse(isAllowedMessageLink("http://github.com/hoangkien1703/dual-sub-replay"))
        assertFalse(isAllowedMessageLink("http://discord.gg/qgcYvwvEw6"))
        assertFalse(isAllowedMessageLink("https://discord.gg/other-invite"))
        assertFalse(isAllowedMessageLink("https://discord.gg/qgcYvwvEw6/extra"))
        assertFalse(isAllowedMessageLink("https://discord.gg/qgcYvwvEw6?foo=bar"))
        assertFalse(isAllowedMessageLink("https://discord.gg/qgcYvwvEw6#frag"))
        assertFalse(isAllowedMessageLink("https://github.com/someone-else/dual-sub-replay"))
        assertFalse(isAllowedMessageLink("https://github.com/hoangkien1703/dual-sub-replay-fake"))
        assertFalse(isAllowedMessageLink("https://user@github.com/hoangkien1703/dual-sub-replay"))
        assertFalse(isAllowedMessageLink("https://github.com:8443/hoangkien1703/dual-sub-replay"))
        assertFalse(isAllowedMessageLink("https://play.google.com/store/apps/details?id=com.other.app"))
        assertFalse(isAllowedMessageLink("https://example.com/"))
        assertFalse(isAllowedMessageLink("javascript:alert(1)"))
        val badLink =
            message {
                put(
                    "links",
                    JSONArray().put(JSONObject().put("label", JSONObject().put("en", "Go")).put("url", "https://example.com")),
                )
            }
        assertEquals(emptyList<RemoteMessage>(), parseSignedPayload(payload(badLink))!!.messages)
    }

    @Test
    fun aSavedLetterReadsBackTheSameAndWithdrawnIdsAreKept() {
        val source = JSONObject(payload(message())).put("withdrawn", JSONArray().put("old-one").put("Bad Id"))
        val signed = parseSignedPayload(source.toString())!!
        val letter = signed.messages.single()
        assertEquals(letter, parseRemoteMessage(JSONObject(letter.json)))
        assertEquals(setOf("old-one"), signed.withdrawn)
    }

    @Test
    fun startAndEndDaysAreBothArrivalDays() {
        val signed = parseSignedPayload(payload(message { put("from", "2026-12-24").put("until", "2027-01-01") }))!!.messages
        assertEquals(emptyList<RemoteMessage>(), availableRemoteMessages(signed, LocalDate.parse("2026-12-23"), 100))
        assertEquals(1, availableRemoteMessages(signed, LocalDate.parse("2026-12-24"), 100).size)
        assertEquals(1, availableRemoteMessages(signed, LocalDate.parse("2027-01-01"), 100).size)
        assertEquals(emptyList<RemoteMessage>(), availableRemoteMessages(signed, LocalDate.parse("2027-01-02"), 100))
    }

    @Test
    fun aLetterCanLeaveTheInboxEarlierThanSixMonths() {
        val letter = parseSignedPayload(payload(message { put("from", "2026-12-23").put("keep_until", "2027-01-31") }))!!.messages.single()
        assertFalse(letter.keptPast(LocalDate.parse("2027-01-31")))
        assertTrue(letter.keptPast(LocalDate.parse("2027-02-01")))
        assertEquals(emptyList<RemoteMessage>(), availableRemoteMessages(listOf(letter), LocalDate.parse("2027-02-01"), 100))
        assertNull(parseSignedPayload(payload(message { put("keep_until", "soon") }))!!.messages.firstOrNull())
    }

    @Test
    fun aQuietMessageIsMarkedAndKeepsItsMarkWhenSaved() {
        val quiet = parseSignedPayload(payload(message { put("quiet", true) }))!!.messages.single()
        assertTrue(quiet.quiet)
        assertTrue(parseRemoteMessage(JSONObject(quiet.json))!!.quiet)
        assertFalse(parseSignedPayload(payload(message()))!!.messages.single().quiet)
    }

    @Test
    fun aMessageCanBeLimitedToOneBuildAndSomeVersions() {
        val signed =
            parseSignedPayload(payload(message { put("build", "play").put("min_version_code", 50).put("max_version_code", 60) }))!!.messages
        val today = LocalDate.parse("2026-12-25")
        assertEquals(1, availableRemoteMessages(signed, today, 55, playBuild = true).size)
        assertEquals(0, availableRemoteMessages(signed, today, 55, playBuild = false).size)
        assertEquals(0, availableRemoteMessages(signed, today, 61, playBuild = true).size)
        assertEquals(0, availableRemoteMessages(signed, today, 49, playBuild = true).size)
    }

    @Test
    fun theTextFollowsTheInterfaceLanguageThenEnglish() {
        val title = parseSignedPayload(payload(message()))!!.messages.single().title
        assertEquals("Giáng sinh vui vẻ", title.forLocale(Locale.forLanguageTag("vi")))
        assertEquals("Feliz Natal", title.forLocale(Locale.forLanguageTag("pt-BR")))
        assertEquals("Merry Christmas", title.forLocale(Locale.forLanguageTag("ja")))
        assertEquals("x", mapOf("en" to "e", "id" to "x").forLocale(Locale("in")))
    }

    @Test
    fun theRepositoryMessagesFileFollowsTheRules() {
        val file = listOf("remote-config/messages.json", "../remote-config/messages.json").map { File(it) }.first { it.exists() }
        val source = JSONObject(file.readText())
        val messages = source.getJSONArray("messages")
        val parsed = parseSignedPayload(source.put("signed_at", 1L).toString())!!.messages
        assertEquals("every message in the file must pass the app's rules", messages.length(), parsed.size)
    }
}
