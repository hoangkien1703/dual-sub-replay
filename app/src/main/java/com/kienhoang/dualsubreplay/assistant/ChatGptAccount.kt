package com.kienhoang.dualsubreplay.assistant

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal data class PlanState(
    val signedIn: Boolean = false,
    val models: List<AiModelInfo> = emptyList(),
    val error: AiErrorKind? = null,
    val busy: Boolean = false,
    val generation: Long = 0,
) {
    val ready: Boolean get() = signedIn && models.isNotEmpty() && error == null && !busy
}

/** No credentials, account identifiers or consent in transferable settings. */
internal interface PlanStorage {
    fun hostId(): String

    fun read(): JSONObject?

    fun save(record: JSONObject)

    fun clear()
}

private class PlanVault(
    directory: File,
) : PlanStorage {
    private val file = AtomicFile(File(directory, "plan-session"))
    private val cipher = KeystoreSecretCipher("dualsub_chatgpt_plan")
    private val host = AtomicFile(File(directory, "plan-host"))

    override fun hostId(): String {
        if (!host.baseFile.exists()) host.replace("urn:uuid:${UUID.randomUUID()}".toByteArray())
        return String(host.readFully(), Charsets.UTF_8)
    }

    override fun read(): JSONObject? {
        if (!file.baseFile.exists()) return null
        return JSONObject(String(cipher.decrypt(file.readFully()), Charsets.UTF_8))
    }

    override fun save(record: JSONObject) = file.replace(cipher.encrypt(record.toString().toByteArray()))

    override fun clear() = file.delete()

    private fun AtomicFile.replace(data: ByteArray) {
        val stream = startWrite()
        try {
            stream.write(data)
            finishWrite(stream)
        } catch (error: Exception) {
            failWrite(stream)
            throw error
        }
    }
}

private fun JSONObject.session() = ChatGptSession(getString("client"), getString("subject"), getJSONObject("tokens"))

private fun JSONObject.modelList(): List<AiModelInfo> {
    val catalog = optJSONArray("models") ?: return emptyList()
    return (0 until catalog.length()).map { i ->
        val item = catalog.getJSONObject(i)
        AiModelInfo(item.getString("slug"), displayName = item.getString("label"))
    }
}

private fun Exception.planKind(): AiErrorKind =
    when (this) {
        is AiChatException -> kind
        is ChatGptAuth.AuthorizationDenied -> AiErrorKind.PLAN_AUTH
        is PlanHttpError ->
            when (status) {
                400, 401 -> AiErrorKind.PLAN_AUTH
                403 -> AiErrorKind.PLAN_UNAVAILABLE
                else -> AiErrorKind.SERVER
            }
        is IOException -> aiConnectionFailure(this).kind
        else -> AiErrorKind.BAD_REPLY
    }

/** One local account per installation. Login, refresh and logout serialize changes to rotating credentials. */
internal class ChatGptAccount(
    private val vault: PlanStorage,
    private val plan: ChatGptPlan,
) {
    private val mutex = Mutex()
    private val current = MutableStateFlow(PlanState())
    val state = current.asStateFlow()
    private val active = ConcurrentHashMap.newKeySet<kotlinx.coroutines.Job>()
    private var loaded = false

    suspend fun restore() =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (loaded) return@withLock
                try {
                    val record = vault.read()
                    if (record != null) {
                        val session = record.session()
                        val error =
                            when {
                                !session.authorized() -> AiErrorKind.PLAN_AUTH
                                record.optBoolean("limited") -> AiErrorKind.PLAN_LIMIT
                                record.optBoolean("restricted") -> AiErrorKind.PLAN_UNAVAILABLE
                                else -> null
                            }
                        val models = if (record.optBoolean("consent")) record.modelList() else emptyList()
                        current.value = PlanState(true, models, error)
                    }
                } catch (_: Exception) {
                    current.value = PlanState(error = AiErrorKind.KEY_UNREADABLE)
                }
                loaded = true
            }
        }

    /** Invoked only by an explicit action. Browser work holds no lock needed by in-flight replies. */
    suspend fun connect(
        returnMessage: String,
        open: suspend (String) -> Unit,
        foreground: suspend () -> Unit,
    ) {
        restore()
        val before = current.value
        if (before.busy || !current.compareAndSet(before, before.copy(busy = true))) return
        try {
            val old = withContext(Dispatchers.IO) { mutex.withLock { vault.read()?.session() } }
            val session =
                if (old != null && old.authorized() && before.error != AiErrorKind.PLAN_AUTH) {
                    withContext(Dispatchers.IO) { mutex.withLock { validSession(requireNotNull(vault.read())) } }
                } else {
                    authorize(old, returnMessage, open, foreground)
                }
            withContext(Dispatchers.IO) { mutex.withLock { enable(session) } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            current.value = current.value.copy(error = failure.planKind())
        } finally {
            current.value = current.value.copy(busy = false)
        }
    }

    private suspend fun authorize(
        old: ChatGptSession?,
        message: String,
        open: suspend (String) -> Unit,
        foreground: suspend () -> Unit,
    ): ChatGptSession {
        val host = withContext(Dispatchers.IO) { vault.hostId() }
        val listener = withContext(Dispatchers.IO) { ChatGptCallback() }
        val auth = ChatGptAuth(listener.port, host, old?.client, old != null && !old.authorized())
        val grant =
            listener.use {
                open(auth.authorization.toString())
                kotlinx.coroutines.runInterruptible(Dispatchers.IO) { it.await(auth, message) }
            }
        foreground()
        return withContext(Dispatchers.IO) { plan.exchange(grant, auth.nonce, old?.subject) }
    }

    private fun enable(session: ChatGptSession) {
        val record = JSONObject().put("client", session.client).put("subject", session.subject).put("tokens", session.tokens)
        vault.save(record)
        current.value = PlanState(signedIn = true, busy = true, generation = current.value.generation)
        if (!session.authorized()) throw AiChatException(AiErrorKind.PLAN_AUTH)
        val models = plan.models(session).distinctBy { it.slug }
        if (models.isEmpty()) throw AiChatException(AiErrorKind.UNKNOWN_MODEL)
        val catalog = JSONArray(models.map { JSONObject().put("slug", it.slug).put("label", it.label) })
        vault.save(record.put("models", catalog).put("consent", true))
        current.value = current.value.copy(models = record.modelList())
    }

    private fun validSession(record: JSONObject): ChatGptSession {
        val session = record.session()
        val expires = session.tokens.optLong("saved_at_seconds") + session.tokens.optLong("expires_in")
        if (expires > System.currentTimeMillis() / 1000 + 90) return session
        val next = plan.refresh(session)
        vault.save(record.put("tokens", next.tokens))
        if (!next.authorized()) throw AiChatException(AiErrorKind.PLAN_AUTH)
        return next
    }

    suspend fun logout(): Boolean {
        restore()
        val before = current.value
        if (before.busy || !current.compareAndSet(before, PlanState(busy = true, generation = before.generation + 1))) return false
        active.forEach { it.cancel() }
        return withContext(NonCancellable + Dispatchers.IO) {
            mutex.withLock {
                try {
                    vault.read()?.session()?.let(plan::revoke)
                    true
                } catch (_: Exception) {
                    false
                } finally {
                    vault.clear()
                    current.value = current.value.copy(busy = false)
                }
            }
        }
    }

    fun transport(): AiChatTransport {
        val generation = current.value.generation
        return object : AiChatTransport {
            override suspend fun complete(request: AiChatRequest) = stream(request) {}

            override suspend fun stream(
                request: AiChatRequest,
                onText: (String) -> Unit,
            ): AiReply =
                coroutineScope {
                    val job =
                        async(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                            send(generation, request, onText)
                        }
                    active.add(job)
                    try {
                        job.await()
                    } finally {
                        active.remove(job)
                    }
                }
        }
    }

    private fun checkAccess(
        generation: Long,
        model: String,
    ) {
        val status = current.value
        if (generation != status.generation) throw AiChatException(AiErrorKind.PLAN_AUTH)
        if (!status.ready) throw AiChatException(status.error ?: AiErrorKind.PLAN_AUTH)
        if (status.models.none { it.id == model }) throw AiChatException(AiErrorKind.UNKNOWN_MODEL)
    }

    private suspend fun send(
        generation: Long,
        request: AiChatRequest,
        onText: (String) -> Unit,
    ): AiReply {
        try {
            val session =
                mutex.withLock {
                    checkAccess(generation, request.model)
                    val record = vault.read() ?: throw AiChatException(AiErrorKind.PLAN_AUTH)
                    validSession(record)
                }
            checkAccess(generation, request.model)
            val result =
                plan.respond(session, request) {
                    checkAccess(generation, request.model)
                    onText(it)
                }
            checkAccess(generation, request.model)
            return result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val kind = failure.planKind()
            if (kind in listOf(AiErrorKind.PLAN_LIMIT, AiErrorKind.PLAN_AUTH, AiErrorKind.PLAN_UNAVAILABLE)) {
                mutex.withLock {
                    if (current.value.generation == generation && !current.value.busy) {
                        current.value = current.value.copy(error = kind)
                        val flag =
                            when (kind) {
                                AiErrorKind.PLAN_LIMIT -> "limited"
                                AiErrorKind.PLAN_UNAVAILABLE -> "restricted"
                                else -> null
                            }
                        if (flag != null) vault.read()?.let { vault.save(it.put(flag, true)) }
                    }
                }
            }
            throw AiChatException(kind)
        }
    }

    companion object {
        @Volatile private var instance: ChatGptAccount? = null

        fun get(context: Context): ChatGptAccount =
            instance ?: synchronized(this) {
                instance ?: ChatGptAccount(PlanVault(context.applicationContext.noBackupFilesDir), ChatGptPlan()).also { instance = it }
            }
    }
}
