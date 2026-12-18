package com.kienhoang.dualsubreplay.data

import android.content.res.AssetManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * The English and Chinese learner data packaged with the app (`learner-data/` in the APK's assets,
 * extracted from Maven artifacts at build time). Unit tests read the same files from the classpath.
 */
internal object LearnerData {
    @Volatile
    private var assets: AssetManager? = null
    private val assetsGeneration = AtomicInteger(0)

    /** Increments whenever [useAssets] attaches a new [AssetManager], so early failures before setup can retry. */
    val generation: Int get() = assetsGeneration.get()

    fun useAssets(manager: AssetManager) {
        if (assets !== manager) {
            assets = manager
            assetsGeneration.incrementAndGet()
        }
    }

    fun open(name: String): InputStream =
        assets?.open("$DIRECTORY/$name")
            ?: LearnerData::class.java.classLoader?.getResourceAsStream("$DIRECTORY/$name")
            ?: throw FileNotFoundException(name)

    private const val DIRECTORY = "learner-data"
}

/**
 * Single revision counter bumped whenever any morphology analyzer finishes loading or [WordLinkStore]
 * changes, so subtitle cards subscribe to one flow instead of seven.
 */
internal object TokenizerRevisions {
    private val changes = MutableStateFlow(0)
    val revision: StateFlow<Int> = changes

    fun notifyChanged() {
        changes.update { it + 1 }
    }
}

/**
 * Something built once on a background thread the first time it is needed, such as an analyzer.
 * Until it is ready [get] returns null and callers use their heuristic; [revision] changes when it
 * becomes ready, so UI can analyze again. Failures before [LearnerData.useAssets] runs retry once
 * assets are attached; [OutOfMemoryError] stays final for this process.
 */
internal class BackgroundLoaded<T : Any>(
    private val threadName: String,
    private val generation: () -> Int,
    private val load: () -> T,
) : Releasable {
    constructor(
        threadName: String,
        load: () -> T,
    ) : this(threadName, { LearnerData.generation }, load)

    private val loaded = MutableStateFlow(0)
    val revision: StateFlow<Int> = loaded

    @Volatile
    private var value: T? = null

    @Volatile
    private var failedAtGeneration = NOT_FAILED

    @Volatile
    private var failedOom = false
    private val loading = AtomicBoolean(false)

    init {
        BackgroundMemory.register(this)
    }

    private fun isFailed(): Boolean = failedOom || failedAtGeneration == generation()

    /** The loaded value, or null while it loads (starting the load if needed) or after it failed. */
    fun get(): T? =
        value ?: run {
            warmUp()
            null
        }

    fun warmUp() {
        if (value != null || isFailed() || !loading.compareAndSet(false, true)) return
        // A worker can finish after the fast check but before we acquire the loading flag.
        if (value != null || isFailed()) {
            loading.set(false)
            return
        }
        val attemptGeneration = generation()
        thread(name = threadName, isDaemon = true, priority = Thread.MIN_PRIORITY) {
            try {
                value = load()
                loaded.value += 1
                TokenizerRevisions.notifyChanged()
            } catch (_: Exception) {
                failedAtGeneration = attemptGeneration
            } catch (_: OutOfMemoryError) {
                // Low-memory devices keep the heuristic rather than crash.
                failedOom = true
            } finally {
                loading.set(false)
            }
        }
    }

    /** Drops the loaded value; the next [get] loads it again (callers use their heuristic meanwhile). */
    override fun releaseMemory() {
        value = null
    }

    /** Loads and waits, for tests. Returns whether the value is ready. */
    fun awaitReady(timeoutMs: Long = 60_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (value == null && !isFailed() && System.currentTimeMillis() < deadline) {
            warmUp()
            if (value != null || isFailed()) break
            Thread.sleep(POLL_MS)
        }
        return value != null
    }

    private companion object {
        const val POLL_MS = 20L
        const val NOT_FAILED = Int.MIN_VALUE
    }
}
