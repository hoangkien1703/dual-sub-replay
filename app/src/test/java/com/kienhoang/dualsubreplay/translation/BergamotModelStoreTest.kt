package com.kienhoang.dualsubreplay.translation

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class BergamotModelStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pair = BergamotPair("en", "az")
    private val requests = mutableListOf<String>()
    private var online = true
    private var catalogReply = catalogJson("1.0")
    private lateinit var directory: File

    @Before
    fun createDirectory() {
        directory = tempFolder.newFolder("translation-models")
    }

    @Test
    fun aDamagedFileOfTheRightSizeIsDownloadedAgainBeforeTheEngineSeesIt() =
        runBlocking {
            newStore().prepare(pair)
            val model = File(directory, "en-az/1.0/$MODEL_NAME")
            model.writeBytes(ByteArray(model.length().toInt()))

            newStore().prepare(pair)

            assertArrayEquals(content("1.0", MODEL_NAME), model.readBytes())
        }

    @Test
    fun aDownloadedModelKeepsWorkingOfflineAfterMozillaListsANewerOne() =
        runBlocking {
            val config = newStore().prepare(pair)
            catalogReply = catalogJson("2.0")
            File(directory, "catalog.json").writeText(catalogReply)
            requests.clear()
            online = false

            val store = newStore()

            assertTrue(store.isDownloadedLocally(pair))
            assertEquals(config, store.prepare(pair))
            assertEquals(emptyList<String>(), requests)
        }

    @Test
    fun removingAndDownloadingAgainGetsTheNewerModel() =
        runBlocking {
            newStore().prepare(pair)
            catalogReply = catalogJson("2.0")
            File(directory, "catalog.json").delete()
            val store = newStore()

            store.remove(pair)
            assertFalse(store.isDownloadedLocally(pair))
            store.prepare(pair)

            assertArrayEquals(content("2.0", MODEL_NAME), File(directory, "en-az/2.0/$MODEL_NAME").readBytes())
        }

    @Test
    fun anUnreadableModelListIsNotKept() =
        runBlocking {
            catalogReply = "<html>Sign in to this Wi-Fi</html>"
            val failure = runCatching { newStore().prepare(pair) }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertFalse(File(directory, "catalog.json").exists())

            catalogReply = catalogJson("1.0")
            newStore().prepare(pair)
            assertTrue(newStore().isDownloadedLocally(pair))
        }

    @Test
    fun aDamagedSavedModelListIsLoadedAgain() =
        runBlocking {
            File(directory, "catalog.json").writeText("{\"data\":[")

            newStore().prepare(pair)

            assertTrue(newStore().isDownloadedLocally(pair))
        }

    /** A new store is what the app has after a restart. */
    private fun newStore() =
        BergamotModelStore(
            directory = directory,
            client =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        val url = chain.request().url.toString()
                        requests += url
                        if (!online) throw IOException("offline")
                        val body =
                            if (url == CATALOG_URL) {
                                catalogReply.toByteArray()
                            } else {
                                val (version, name) = url.removePrefix(FILES_URL).split('/')
                                content(version, name)
                            }
                        Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(body.toResponseBody())
                            .build()
                    }.build(),
            catalogUrl = CATALOG_URL,
            attachmentBaseUrl = FILES_URL,
        )

    private fun catalogJson(version: String): String {
        val records =
            listOf("model" to MODEL_NAME, "lex" to "lex.enaz.bin", "vocab" to "vocab.enaz.spm").joinToString(",") { (type, name) ->
                val bytes = content(version, name)
                val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                """{"fromLang":"en","toLang":"az","version":"$version","fileType":"$type",""" +
                    """"attachment":{"filename":"$name","location":"$version/$name","hash":"$sha","size":${bytes.size}}}"""
            }
        return """{"data":[$records]}"""
    }

    private fun content(
        version: String,
        name: String,
    ): ByteArray = "made-up $name $version".toByteArray()

    private companion object {
        const val MODEL_NAME = "model.enaz.bin"
        const val CATALOG_URL = "https://models.example/records"
        const val FILES_URL = "https://files.example/"
    }
}
