import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

plugins {
    id("com.android.test")
}

android {
    namespace = "com.kienhoang.dualsubreplay.benchmarktests"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    targetProjectPath = ":app"
    defaultConfig {
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
    }
    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.managedDevices.localDevices.create("pixel2Api36") {
        device = "Pixel 2"
        apiLevel = 36
        systemImageSource = "aosp"
        testedAbi = "x86_64"
    }
    experimentalProperties["android.experimental.self-instrumenting"] = true
}

// TEMPORARY, perf-lab only: the other arms travel inside the test app, which installs them.
val labApps by tasks.registering(Copy::class) {
    listOf("Labnew", "Labwhole", "Lablayout").forEach { arm ->
        dependsOn(":app:assemble$arm")
        from(rootProject.file("app/build/outputs/apk/${arm.lowercase()}")) { include("*.apk"); rename { "${arm.lowercase()}.apk" } }
    }
    into(layout.buildDirectory.dir("lab-assets"))
}
android {
    sourceSets.getByName("main").assets.directories.add(layout.buildDirectory.dir("lab-assets").get().asFile.path)
    androidResources.noCompress += "apk"
}
tasks.matching { it.name.contains("BenchmarkAssets") || it.name.contains("BenchmarkLint") }.configureEach { dependsOn(labApps) }

androidComponents {
    beforeVariants(selector().all()) { it.enable = it.buildType == "benchmark" }
}

dependencies {
    implementation("androidx.test.ext:junit:1.2.1")
    implementation("androidx.test.uiautomator:uiautomator:2.4.1")
    implementation("androidx.benchmark:benchmark-macro-junit4:1.4.1")
}

// TEMPORARY, perf-lab branch only: results go to the job log.
val labResults by tasks.registering {
    val outputs = layout.buildDirectory.dir("outputs")
    doLast {
        outputs.get().asFile.walkTopDown().filter { it.isFile && (it.extension == "json" || it.name.contains("-prof")) }.forEach { file ->
            val packed = ByteArrayOutputStream()
            GZIPOutputStream(packed).use { it.write(file.readBytes()) }
            println("LABFILE ${file.name} ${file.length()}")
            Base64.getEncoder().encodeToString(packed.toByteArray()).chunked(4000).forEach { println("LABDATA $it") }
            println("LABEND")
        }
        outputs.get().asFile.walkTopDown().filter { it.isFile && (it.extension == "xml" || it.name.startsWith("logcat")) }.forEach { file ->
            println("LABTEXT ${file.path} ${file.length()}")
            val lines = file.readLines()
            if (file.extension == "xml") lines.take(60).forEach { println("LABX ${it.take(400)}") }
            else lines.filter { Regex("AndroidRuntime|TestRunner|Benchmark|dualsub").containsMatchIn(it) }.takeLast(60).forEach { println("LABX ${it.take(300)}") }
        }
    }
}
tasks.matching { it.name == "pixel2Api36BenchmarkAndroidTest" }.configureEach { finalizedBy(labResults) }
