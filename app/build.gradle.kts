import java.io.InputStream
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersionCode = 232
val appVersionName = "2.0.2"
val releaseStoreFile = providers.environmentVariable("ANDROID_RELEASE_STORE_FILE").orNull
val releaseStorePassword = providers.environmentVariable("ANDROID_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("ANDROID_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("ANDROID_RELEASE_KEY_PASSWORD").orNull
val releaseSigningValues = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
)
val hasReleaseSigning = releaseSigningValues.all { !it.isNullOrBlank() }
val requireReleaseSigning = providers.gradleProperty("requireReleaseSigning").orNull == "true"
val testReleaseSigning = providers.gradleProperty("testReleaseSigning").orNull == "true"
val previewVersionCode = providers.gradleProperty("previewVersionCode").orNull?.toIntOrNull()
val previewVersionNameSuffix = providers.gradleProperty("previewVersionNameSuffix").orNull.orEmpty()
val previewApplicationIdSuffix = providers.gradleProperty("previewApplicationIdSuffix").orNull.orEmpty()

if (requireReleaseSigning && !hasReleaseSigning) {
    throw GradleException(
        "Release signing requires ANDROID_RELEASE_STORE_FILE, " +
            "ANDROID_RELEASE_STORE_PASSWORD, ANDROID_RELEASE_KEY_ALIAS, and " +
            "ANDROID_RELEASE_KEY_PASSWORD.",
    )
}

// The exact artifact the app downloads, packaged into the device-test APK so the device test
// installs and loads it without network.
val japaneseDictionary by configurations.creating { isTransitive = false }

abstract class JapaneseTestDictionary : DefaultTask() {
    @get:InputFiles
    abstract val artifact: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        artifact.singleFile.copyTo(output.file("japanese-dictionary.jar").get().asFile, overwrite = true)
    }
}

val japaneseTestDictionary by tasks.registering(JapaneseTestDictionary::class) {
    artifact.from(japaneseDictionary)
    output.set(layout.buildDirectory.dir("generated/japanese-test-dictionary"))
}

// English, Spanish and Chinese learner data: only these data files are packaged, none of the libraries' code.
val learnerData by configurations.creating { isTransitive = false }

abstract class LearnerLanguageData : DefaultTask() {
    @get:InputFiles
    abstract val artifacts: ConfigurableFileCollection

    /** Data kept in the repository (word levels, Spanish verbs and words, kanji and hanzi) and packed files, copied as they are. */
    @get:InputFiles
    abstract val bundled: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun extract() {
        // Entry in a downloaded artifact -> file the app reads from learner-data/.
        val wanted =
            mapOf(
                "dict.txt" to "zh-words.txt",
                "data/dictionary/pinyin/pinyin.txt" to "zh-pinyin.txt",
                "data/dictionary/tc/t2s.txt" to "zh-t2s.txt",
                "data/dictionary/tc/s2t.txt" to "zh-s2t.txt",
                "data/dictionary/tc/t2tw.txt" to "zh-t2tw.txt",
            )
        val directory = output.dir("learner-data").get().asFile
        directory.deleteRecursively()
        directory.mkdirs()
        val found = mutableSetOf<String>()
        artifacts.files.forEach { jar ->
            ZipFile(jar).use { zip ->
                wanted.forEach { (entry, name) ->
                    zip.getEntry(entry)?.let {
                        val target = File(directory, name)
                        zip.getInputStream(it).use { input ->
                            if (entry == "dict.txt") writeSortedWords(input, target) else target.outputStream().use(input::copyTo)
                        }
                        found += entry
                    }
                }
            }
        }
        val missing = wanted.keys - found
        if (missing.isNotEmpty()) throw GradleException("Learner data entries not found: $missing")
        val wordNet = artifacts.files.firstOrNull { jar -> ZipFile(jar).use { it.getEntry("$WORDNET/index.verb") != null } }
            ?: throw GradleException("WordNet data not found")
        ZipFile(wordNet).use { writeWordNet(it, directory) }
        bundled.files.forEach { it.copyTo(File(directory, it.name), overwrite = true) }
    }

    /**
     * WordNet's single words with their parts of speech (`run nv`: n noun, v verb, a adjective,
     * r adverb), sorted, and its irregular forms (`went v go`), for English dictionary forms.
     */
    private fun writeWordNet(
        zip: ZipFile,
        directory: File,
    ) {
        val word = Regex("[a-z][a-z'-]*")
        val parts = sortedMapOf<String, String>()
        val exceptions = mutableListOf<String>()
        listOf("noun" to 'n', "verb" to 'v', "adj" to 'a', "adv" to 'r').forEach { (file, letter) ->
            zip.getInputStream(zip.getEntry("$WORDNET/index.$file")).bufferedReader(Charsets.UTF_8).forEachLine { line ->
                val lemma = line.substringBefore(' ')
                if (!line.startsWith(' ') && word.matches(lemma)) parts[lemma] = parts[lemma].orEmpty() + letter
            }
            zip.getInputStream(zip.getEntry("$WORDNET/$file.exc")).bufferedReader(Charsets.UTF_8).forEachLine { line ->
                val fields = line.trim().split(' ')
                if (fields.size >= 2 && fields.all(word::matches)) exceptions += "${fields[0]} $letter ${fields.drop(1).joinToString(" ")}"
            }
        }
        File(directory, "en-words.txt").bufferedWriter(Charsets.UTF_8).use { out ->
            parts.forEach { (lemma, letters) -> out.write("$lemma $letters\n") }
        }
        File(directory, "en-exceptions.txt").bufferedWriter(Charsets.UTF_8).use { out ->
            exceptions.sorted().forEach { out.write(it); out.write("\n") }
        }
    }

    private companion object {
        const val WORDNET = "net/sf/extjwnl/data/wordnet/wn31"
    }

    /**
     * jieba's word list sorted by word (String order), so the app reads it straight into arrays.
     * Words seen fewer than 4 times are dropped: mostly rare names, and phrases such as 坐飞机 that
     * would otherwise win over their own words.
     */
    private fun writeSortedWords(
        input: InputStream,
        target: File,
    ) {
        val lines =
            input
                .bufferedReader(Charsets.UTF_8)
                .readLines()
                .map { it.trim().split(' ') }
                .filter { it.size >= 2 && (it[1].toIntOrNull() ?: 0) >= 4 }
                .sortedBy { it[0] }
        target.bufferedWriter(Charsets.UTF_8).use { out ->
            lines.forEach { out.write(it.joinToString(" ")); out.write("\n") }
        }
    }
}

// Part-of-speech models and stroke lists go into the app packed (the packLearnerData task).
apply(from = "learner-data-packing.gradle.kts")

val learnerLanguageData by tasks.registering(LearnerLanguageData::class) {
    artifacts.from(learnerData)
    bundled.from(fileTree("src/main/learner-data") { exclude("*-strokes.txt") })
    bundled.from(files(tasks.named("packLearnerData")).asFileTree)
    output.set(layout.buildDirectory.dir("generated/learner-language-data"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(learnerLanguageData, LearnerLanguageData::output)
        // Unit tests read the same files from the classpath.
        variant.hostTests.values.forEach { hostTest ->
            hostTest.sources.resources?.addGeneratedSourceDirectory(learnerLanguageData, LearnerLanguageData::output)
        }
        variant.deviceTests.values.forEach { deviceTest ->
            deviceTest.sources.assets?.addGeneratedSourceDirectory(japaneseTestDictionary, JapaneseTestDictionary::output)
        }
    }
}

android {
    namespace = "com.kienhoang.dualsubreplay"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.kienhoang.dualsubreplay"
        minSdk = 26
        targetSdk = 36
        versionCode = previewVersionCode ?: appVersionCode
        versionName = appVersionName + previewVersionNameSuffix

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The Google Play build (`play` below) turns this on; see data/PlayBuild.kt.
        buildConfigField("boolean", "PLAY_STORE", "false")
        // Holiday test dates (docs/project/holiday-effects.md): only debug builds and PR preview APKs
        // (version name ends -pr<number>-build<run>), never a release or the Play build.
        buildConfigField("boolean", "HOLIDAY_TEST_DATES", previewVersionNameSuffix.startsWith("-pr").toString())
    }

    // Libraries bring their texts in about 100 languages, which was 1 MB of the APK. Keep the ones the app
    // itself is translated into (its values-* folders; AppLanguageTest checks that none is missing here).
    androidResources {
        localeFilters += setOf("en", "vi", "es", "pt-rBR", "ja", "ko", "zh-rCN", "in", "az")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("production") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "HOLIDAY_TEST_DATES", "true")
            if (previewApplicationIdSuffix.isNotBlank()) {
                applicationIdSuffix = previewApplicationIdSuffix
            }
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // ARM only (owner pick 2026-11-08, docs/specs/2026-11-08-smaller-app-updates.md): ML Kit's
            // translation library for x86 and x86_64 was 14 MB of a 40 MB APK. Intel Chromebooks and
            // emulators run ARM apps through translation; debug builds keep every ABI for the CI emulator.
            ndk {
                abiFilters += setOf("arm64-v8a", "armeabi-v7a")
            }
            if (previewApplicationIdSuffix.isNotBlank()) {
                applicationIdSuffix = previewApplicationIdSuffix
            }
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("production")
            } else if (testReleaseSigning) {
                signingConfig = signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // Google Play (owner picks 2026-11-21, docs/specs/2026-11-21-google-play-build.md): the release
        // build, same version, its own package, as an Android App Bundle (`bundlePlay`). It leaves out what
        // Play's rules forbid (ad and sponsor skipping, screen-off playback, installing its own updates,
        // the Bilibili beta) and drops their permissions in src/play/AndroidManifest.xml. It is never
        // signed here: the upload key signs the bundle outside Gradle, like the GitHub APK.
        create("play") {
            initWith(getByName("release"))
            signingConfig = null
            // Its own package (owner pick 2026-12-01), so the Play and GitHub versions install side by side.
            applicationIdSuffix = ".play"
            buildConfigField("boolean", "PLAY_STORE", "true")
            buildConfigField("boolean", "HOLIDAY_TEST_DATES", "false")
            matchingFallbacks += "release"
        }
        create("benchmark") {
            initWith(getByName("release"))
            // Benchmarks may run on an x86_64 emulator.
            ndk.abiFilters.clear()
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".benchmark"
            isDebuggable = false
            isMinifyEnabled = !providers.gradleProperty("profileGeneration").isPresent
            isShrinkResources = isMinifyEnabled
            matchingFallbacks += "release"
        }
    }

    sourceSets {
        // Explore's list of videos, so the shelves work offline; phones read newer ones from `main`.
        getByName("main").assets.directories.add("../remote-config/explore")
        // GitHub-only features (ad/sponsor skipping, screen-off playback service, self-updater,
        // Bilibili beta, website browser, mods, Mozilla's offline translation engine) compile only into non-Play builds; src/play/java holds no-op stubs.
        // AGP 9 built-in Kotlin reads `kotlin` source directories separately from `java`.
        listOf("debug", "release", "benchmark").forEach { name ->
            getByName(name).apply {
                kotlin.directories.add("src/github/java")
                assets.directories.add("src/github/assets")
                jniLibs.directories.add("src/github/jniLibs")
            }
        }
        // The TV home screen entry (benchmark has a manifest of its own and needs none).
        listOf("debug", "release").forEach { name ->
            getByName(name).manifest.srcFile("src/github/AndroidManifest.xml")
        }
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "META-INF/DEPENDENCIES",
            // Kuromoji's 13 MB dictionary is downloaded on first Japanese use (JapaneseDictionaryStore).
            "com/atilika/kuromoji/ipadic/*.bin",
        )
        // Both Kuromoji jars ship the same license, notice and contributor files.
        resources.pickFirsts += setOf(
            "META-INF/CONTRIBUTORS.md",
            "META-INF/LICENSE.md",
            "META-INF/NOTICE.md",
        )
    }

    testOptions {
        unitTests.isReturnDefaultValues = true

        managedDevices {
            localDevices {
                create("pixel2Api36") {
                    device = "Pixel 2"
                    apiLevel = 36
                    systemImageSource = "aosp"
                    testedAbi = "x86_64"
                }
            }
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.11.01"))

    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.webkit:webkit:1.18.0")
    // Report a problem opens GitHub in an in-app browser tab (owner request 2026-10-30).
    implementation("androidx.browser:browser:1.10.0")
    // Media session and media notification only (earphone buttons); the video stays in the WebView.
    implementation("androidx.media:media:1.8.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // Core Material icons only; the 74 extended icons used by the app live in ui/AppIcons.kt.
    implementation("androidx.compose.material:material-icons-core")

    implementation("com.google.mlkit:translate:17.0.3")
    // Read the text burned into a video without captions (owner OK 2026-12-08, docs/specs/2026-12-08-read-text-on-the-video.md).
    // Unbundled: about 260 KB each in the APK; Google Play services downloads a script's model on first use.
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-chinese:16.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-japanese:16.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.2")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    // Japanese morphological analysis (MeCab IPADIC dictionary), Apache-2.0, pure Java.
    // The APK keeps only its code; the dictionary files are excluded from packaging below.
    implementation("com.atilika.kuromoji:kuromoji-ipadic:0.9.0")
    japaneseDictionary("com.atilika.kuromoji:kuromoji-ipadic:0.9.0")
    // Data files only (see LearnerLanguageData): English and Spanish part-of-speech models (Apache-2.0), WordNet 3.1's
    // word and exception lists (WordNet licence), jieba's Chinese word list (MIT, in an Apache-2.0 jar),
    // HanLP's pinyin and character tables (Apache-2.0).
    learnerData("org.apache.opennlp:opennlp-models-pos-en:1.3.0")
    learnerData("org.apache.opennlp:opennlp-models-pos-es:1.3.0")
    learnerData("org.apache.opennlp:opennlp-models-pos-de:1.3.0")
    learnerData("net.sf.extjwnl:extjwnl-data-wn31:1.2")
    learnerData("com.huaban:jieba-analysis:1.0.2")
    learnerData("com.hankcs:hanlp:portable-1.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // Google Play build only (owner pick 2026-12-06): Play's in-app updates download a new version in the
    // background and ask for a restart (update/AppUpdater.kt in src/play). The GitHub build never has it.
    "playImplementation"("com.google.android.play:app-update:2.1.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    // PosModelTest compares the packed part-of-speech models with these originals; tests only.
    listOf("en", "es", "de").forEach { testImplementation("org.apache.opennlp:opennlp-models-pos-$it:1.3.0") { isTransitive = false } }
    testImplementation("org.json:json:20260814")
    // Virtual time for the AI request budget tests (minutes of pacing run in milliseconds); tests only.
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Put screenshot evidence alongside the reports already uploaded by CI.
val collectUiEvidence by tasks.registering(Copy::class) {
    from(layout.buildDirectory.dir("outputs/managed_device_android_test_additional_output"))
    from(layout.buildDirectory.dir("intermediates/managed_device_android_test_additional_output"))
    include("**/*.png")
    // Animation frames of the holiday effects test, for short videos on review (not PNG, so the PR screenshots stay few).
    include("**/frames-*.webp")
    into(layout.buildDirectory.dir("reports/androidTests/managedDevice/ui-evidence"))
}
tasks.matching { it.name == "pixel2Api36DebugAndroidTest" }.configureEach {
    finalizedBy(collectUiEvidence)
}
