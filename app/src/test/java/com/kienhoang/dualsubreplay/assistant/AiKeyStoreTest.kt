package com.kienhoang.dualsubreplay.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.ProviderException
import javax.crypto.AEADBadTagException

/** Stands in for the Keystore: reversible, but the stored bytes never contain the key. */
internal class FakeCipher : SecretCipher {
    var broken = false

    /** As on the phone in issue #616: the Keystore refuses to lock or unlock anything. */
    var refuses = false

    override fun encrypt(plain: ByteArray): ByteArray {
        if (refuses) throw KeystoreRefusedException(InvalidKeyException())
        return plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray().reversedArray()
    }

    override fun decrypt(sealed: ByteArray): ByteArray {
        if (refuses) throw KeystoreRefusedException(InvalidKeyException())
        if (broken) throw GeneralSecurityException("Keystore key is gone")
        return sealed.reversedArray().map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }
}

/** One of two Keystore keys: it opens only what it locked itself. */
private class MarkedCipher(
    private val mark: Byte,
) : SecretCipher {
    var refuses = false
    var gone = false
    var locked = 0

    override fun encrypt(plain: ByteArray): ByteArray {
        if (refuses) throw KeystoreRefusedException(InvalidKeyException())
        locked++
        return byteArrayOf(mark) + plain.reversedArray()
    }

    override fun decrypt(sealed: ByteArray): ByteArray {
        if (refuses) throw KeystoreRefusedException(InvalidKeyException())
        if (gone || sealed.first() != mark) throw AEADBadTagException()
        return sealed.drop(1).toByteArray().reversedArray()
    }
}

internal class MapStorage : SecretStorage {
    val values = mutableMapOf<String, String>()

    override fun get(name: String) = values[name]

    override fun put(values: Map<String, String>) {
        this.values += values
    }

    override fun remove(names: List<String>) {
        names.forEach(values::remove)
    }
}

class AiKeyStoreTest {
    private val key = "AIza-FAKE-test-key-for-unit-tests-rstu"
    private val secondKey = "AIza-FAKE-second-key-for-unit-tests-wxyz"

    private fun AiKeyStore.addId(
        provider: AiProvider,
        apiKey: String,
    ): String = (add(provider, apiKey) as AiKeyAdded.Saved).id

    @Test
    fun aSavedKeyIsStoredEncryptedAndReadBack() {
        val storage = MapStorage()
        val store = AiKeyStore(storage, FakeCipher())
        val id = store.addId(AiProvider.GEMINI, "  $key\n")
        assertFalse(storage.values.values.any { key in it })
        assertEquals(StoredAiKey.Found(key), store.load(AiProvider.GEMINI, id))
        assertEquals(listOf(AiSavedKey(id, "rstu")), store.keys(AiProvider.GEMINI))
        assertEquals(StoredAiKey.Missing, store.load(AiProvider.OPENAI, id))
        assertTrue(store.keys(AiProvider.OPENAI).isEmpty())
    }

    @Test
    fun theKeyInUseIsRememberedUntilItIsRemoved() {
        var next = 0
        val store = AiKeyStore(MapStorage(), FakeCipher()) { "id${++next}" }
        val first = store.addId(AiProvider.GEMINI, key)
        val second = store.addId(AiProvider.GEMINI, secondKey)
        assertNull(store.inUse(AiProvider.GEMINI))
        store.setInUse(AiProvider.GEMINI, second)
        assertEquals(second, store.inUse(AiProvider.GEMINI))
        assertNull(store.inUse(AiProvider.OPENAI))
        // A key that is not saved is never chosen.
        store.setInUse(AiProvider.GEMINI, "gone")
        assertEquals(second, store.inUse(AiProvider.GEMINI))
        store.remove(AiProvider.GEMINI, first)
        assertEquals(second, store.inUse(AiProvider.GEMINI))
        store.remove(AiProvider.GEMINI, second)
        assertNull(store.inUse(AiProvider.GEMINI))
    }

    @Test
    fun aServiceKeepsSeveralKeysInTheOrderTheyWereAdded() {
        var next = 0
        val store = AiKeyStore(MapStorage(), FakeCipher()) { "id${++next}" }
        val first = store.addId(AiProvider.GEMINI, key)
        val second = store.addId(AiProvider.GEMINI, secondKey)
        val openAi = store.addId(AiProvider.OPENAI, "sk-proj-abcdefghijklmnop1234")
        assertEquals(listOf("rstu", "wxyz"), store.keys(AiProvider.GEMINI).map { it.hint })
        assertEquals(StoredAiKey.Found(secondKey), store.load(AiProvider.GEMINI, second))
        // The same key again keeps its place instead of adding a copy.
        assertEquals(AiKeyAdded.Saved(first, existing = true), store.add(AiProvider.GEMINI, " $key "))
        assertEquals(2, store.keys(AiProvider.GEMINI).size)
        store.remove(AiProvider.GEMINI, first)
        assertEquals(listOf(second), store.keys(AiProvider.GEMINI).map { it.id })
        assertEquals(StoredAiKey.Missing, store.load(AiProvider.GEMINI, first))
        assertEquals(StoredAiKey.Found("sk-proj-abcdefghijklmnop1234"), store.load(AiProvider.OPENAI, openAi))
    }

    @Test
    fun aKeySavedWhenEachServiceHadOneKeyStillLoads() {
        val storage = MapStorage()
        val cipher = FakeCipher()
        // The names version 1.6 and earlier wrote.
        storage.values["key_gemini"] =
            java.util.Base64
                .getEncoder()
                .encodeToString(cipher.encrypt(key.toByteArray()))
        storage.values["hint_gemini"] = "rstu"
        storage.values["checked_gemini"] = "setup"
        val store = AiKeyStore(storage, cipher) { "new" }
        val saved = store.keys(AiProvider.GEMINI).single()
        assertEquals("rstu", saved.hint)
        assertEquals("setup", saved.checkedSetup)
        assertEquals(StoredAiKey.Found(key), store.load(AiProvider.GEMINI, saved.id))
        store.addId(AiProvider.GEMINI, secondKey)
        assertEquals(listOf(saved.id, "new"), store.keys(AiProvider.GEMINI).map { it.id })
    }

    @Test
    fun aKeyIsUncheckedUntilItAnswersAndANewKeyStartsUnchecked() {
        val storage = MapStorage()
        val store = AiKeyStore(storage, FakeCipher())
        val id = store.addId(AiProvider.GEMINI, key)
        assertNull(store.keys(AiProvider.GEMINI).single().checkedSetup)
        store.markChecked(AiProvider.GEMINI, id, "setup")
        assertEquals("setup", store.keys(AiProvider.GEMINI).single().checkedSetup)
        val second = store.addId(AiProvider.GEMINI, secondKey)
        assertNull(store.keys(AiProvider.GEMINI).single { it.id == second }.checkedSetup)
        store.clearChecked(AiProvider.GEMINI, id)
        assertNull(store.keys(AiProvider.GEMINI).first().checkedSetup)
        store.remove(AiProvider.GEMINI, id)
        // A check that ends after its key was removed leaves nothing behind.
        store.markChecked(AiProvider.GEMINI, id, "setup")
        store.remove(AiProvider.GEMINI, second)
        assertTrue(storage.values.isEmpty())
    }

    @Test
    fun aServiceKeepsAtMostTenKeys() {
        var next = 0
        val store = AiKeyStore(MapStorage(), FakeCipher()) { "id${++next}" }
        repeat(MAX_AI_KEYS_PER_SERVICE) { store.addId(AiProvider.OPENROUTER, "sk-or-v1-fake-key-number-$it-abcdefgh") }
        assertEquals(AiKeyAdded.Full, store.add(AiProvider.OPENROUTER, "sk-or-v1-fake-key-number-eleven-abcd"))
        assertEquals(MAX_AI_KEYS_PER_SERVICE, store.keys(AiProvider.OPENROUTER).size)
    }

    @Test
    fun aKeyThePhoneCanNoLongerUnlockIsRemoved() {
        val storage = MapStorage()
        val cipher = FakeCipher()
        val store = AiKeyStore(storage, cipher)
        val id = store.addId(AiProvider.GEMINI, key)
        store.markChecked(AiProvider.GEMINI, id, "setup")
        cipher.broken = true
        assertEquals(StoredAiKey.Unreadable, store.load(AiProvider.GEMINI, id))
        assertTrue(storage.values.isEmpty())
        assertTrue(store.keys(AiProvider.GEMINI).isEmpty())
    }

    @Test
    fun aKeyThePhoneCannotLockIsNotSavedAndTheOthersStay() {
        val storage = MapStorage()
        val cipher = FakeCipher()
        val store = AiKeyStore(storage, cipher)
        val id = store.addId(AiProvider.GEMINI, key)
        val before = storage.values.toMap()
        cipher.refuses = true
        assertEquals(AiKeyAdded.NotSaved, store.add(AiProvider.GEMINI, secondKey))
        assertEquals(AiKeyAdded.NotSaved, store.add(AiProvider.OPENAI, "sk-proj-abcdefghijklmnop1234"))
        assertEquals(before, storage.values)
        cipher.refuses = false
        assertEquals(StoredAiKey.Found(key), store.load(AiProvider.GEMINI, id))
        store.addId(AiProvider.GEMINI, secondKey)
        assertEquals(listOf("rstu", "wxyz"), store.keys(AiProvider.GEMINI).map { it.hint })
    }

    @Test
    fun aKeyThePhoneRefusesToOpenIsKeptForLater() {
        val cipher = FakeCipher()
        val store = AiKeyStore(MapStorage(), cipher)
        val id = store.addId(AiProvider.GEMINI, key)
        cipher.refuses = true
        assertEquals(StoredAiKey.Unreadable, store.load(AiProvider.GEMINI, id))
        cipher.refuses = false
        assertEquals(StoredAiKey.Found(key), store.load(AiProvider.GEMINI, id))
    }

    @Test
    fun pastingAKeyThePhoneRefusesToOpenReplacesItWithoutACopy() {
        var next = 0
        val main = MarkedCipher(1)
        val store = AiKeyStore(MapStorage(), SpareKeyCipher(main, MarkedCipher(2))) { "id${++next}" }
        val locked = store.addId(AiProvider.GEMINI, key)
        val other = store.addId(AiProvider.GEMINI, secondKey)
        store.setInUse(AiProvider.GEMINI, locked)
        main.refuses = true
        val again = store.addId(AiProvider.GEMINI, key)
        assertEquals(listOf(other, again), store.keys(AiProvider.GEMINI).map { it.id })
        assertEquals(StoredAiKey.Found(key), store.load(AiProvider.GEMINI, again))
        assertNull(store.inUse(AiProvider.GEMINI))
        main.refuses = false
        assertEquals(StoredAiKey.Found(secondKey), store.load(AiProvider.GEMINI, other))
        assertEquals(StoredAiKey.Found(key), store.load(AiProvider.GEMINI, again))
    }

    @Test
    fun theSpareKeyIsUsedOnlyWhenThePhoneRefusesTheFirstOne() {
        val main = MarkedCipher(1)
        val spare = MarkedCipher(2)
        val cipher = SpareKeyCipher(main, spare)
        val plain = "secret".toByteArray()
        val first = cipher.encrypt(plain)
        assertEquals(0, spare.locked)
        main.refuses = true
        val second = cipher.encrypt(plain)
        assertEquals(1, spare.locked)
        assertEquals("secret", String(cipher.decrypt(second)))
        // Locked with the first key, which cannot be asked now: not lost, so it must not be deleted.
        assertThrows(KeystoreRefusedException::class.java) { cipher.decrypt(first) }
        main.refuses = false
        assertEquals("secret", String(cipher.decrypt(first)))
        // The first key is gone for good and the spare never locked this: really lost.
        main.gone = true
        val lost = assertThrows(GeneralSecurityException::class.java) { cipher.decrypt(first) }
        assertFalse(lost is KeystoreRefusedException)
        spare.refuses = true
        assertThrows(KeystoreRefusedException::class.java) { cipher.decrypt(second) }
        main.refuses = true
        assertThrows(KeystoreRefusedException::class.java) { cipher.encrypt(plain) }
    }

    @Test
    fun everyKindOfKeystoreFailureBecomesARefusal() {
        val failures = listOf(InvalidKeyException(), ProviderException(), IllegalStateException(), IOException())
        failures.forEach { failure ->
            val refused = assertThrows(KeystoreRefusedException::class.java) { askKeystore<Unit> { throw failure } }
            assertSame(failure, refused.cause)
        }
        val wrongTag = AEADBadTagException()
        assertSame(wrongTag, assertThrows(AEADBadTagException::class.java) { askKeystore<Unit> { throw wrongTag } })
        assertEquals("locked", askKeystore { "locked" })
    }

    @Test
    fun aDamagedEntryIsRemovedToo() {
        val storage = MapStorage()
        storage.values["key_gemini"] = "not base64 !!"
        val store = AiKeyStore(storage, FakeCipher())
        val id = store.keys(AiProvider.GEMINI).single().id
        assertEquals(StoredAiKey.Unreadable, store.load(AiProvider.GEMINI, id))
        assertTrue(storage.values.isEmpty())
    }
}
