package com.kienhoang.dualsubreplay.translation

import android.os.Build
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD

/** Native inference operations for Mozilla Bergamot, abstracted so unit tests can run on the JVM. */
internal interface BergamotEngine {
    fun loadModel(config: String): Long

    fun translate(
        model: Long,
        texts: Array<String>,
    ): Array<String>

    fun pivot(
        first: Long,
        second: Long,
        texts: Array<String>,
    ): Array<String>

    fun releaseModel(model: Long)
}

/**
 * JNI bridge to `app/src/main/cpp/bergamot_jni.cpp`.
 *
 * Prebuilt `libdualsub_bergamot.so` is bundled for 64-bit devices in the GitHub build (`arm64-v8a`
 * from `src/github/jniLibs`, `x86_64` in debug emulator tests). In the Google Play build, which has no
 * such library, and on 32-bit-only (`armeabi-v7a`) devices [isSupported] returns false, so the app
 * falls back to ML Kit's 59 languages plus Traditional Chinese.
 */
internal object BergamotNative {
    @Volatile
    private var loaded: Boolean? = null

    /**
     * Whether this build has the 64-bit Bergamot library and this device's CPU supports it. Checks ABI metadata
     * only so startup, Settings, and non-Bergamot playback never pay the CPU/RAM cost of loading
     * the native library; [ensureLoaded] loads it lazily on first Bergamot translation.
     *
     * On JVM unit tests (`Build.SUPPORTED_ABIS == null`) returns true so tests cover the 64-bit
     * catalog and routing; pass `bergamotSupported = false` to test 32-bit behavior.
     */
    fun isSupported(playStore: Boolean = IS_PLAY_BUILD): Boolean {
        if (playStore) return false
        loaded?.let { return it }
        val abis = Build.SUPPORTED_ABIS
        if (abis == null || abis.isEmpty()) return true
        val abis64 = Build.SUPPORTED_64_BIT_ABIS ?: return false
        return "arm64-v8a" in abis64 || (BuildConfig.DEBUG && "x86_64" in abis64)
    }

    /** Loads `libdualsub_bergamot.so` lazily on first Bergamot translation. */
    fun ensureLoaded(): Boolean {
        loaded?.let { return it }
        if (!isSupported()) return false
        return synchronized(this) {
            loaded?.let { return@synchronized it }
            val ok =
                try {
                    System.loadLibrary("dualsub_bergamot")
                    true
                } catch (_: UnsatisfiedLinkError) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            loaded = ok
            ok
        }
    }

    internal val engine: BergamotEngine =
        object : BergamotEngine {
            override fun loadModel(config: String): Long {
                requireLoaded()
                return loadModelUtf8(config.toByteArray(Charsets.UTF_8))
            }

            override fun translate(
                model: Long,
                texts: Array<String>,
            ): Array<String> {
                requireLoaded()
                val encoded = Array(texts.size) { index -> texts[index].toByteArray(Charsets.UTF_8) }
                val decoded = translateUtf8(model, encoded)
                return Array(decoded.size) { index -> String(decoded[index], Charsets.UTF_8) }
            }

            override fun pivot(
                first: Long,
                second: Long,
                texts: Array<String>,
            ): Array<String> {
                requireLoaded()
                val encoded = Array(texts.size) { index -> texts[index].toByteArray(Charsets.UTF_8) }
                val decoded = pivotUtf8(first, second, encoded)
                return Array(decoded.size) { index -> String(decoded[index], Charsets.UTF_8) }
            }

            override fun releaseModel(model: Long) {
                if (loaded == true && model != 0L) BergamotNative.releaseModel(model)
            }
        }

    private fun requireLoaded() {
        if (!ensureLoaded()) {
            throw IllegalStateException("Offline translation for this language requires a 64-bit device.")
        }
    }

    external fun loadModelUtf8(config: ByteArray): Long

    external fun translateUtf8(
        model: Long,
        texts: Array<ByteArray>,
    ): Array<ByteArray>

    external fun pivotUtf8(
        first: Long,
        second: Long,
        texts: Array<ByteArray>,
    ): Array<ByteArray>

    external fun releaseModel(model: Long)
}
