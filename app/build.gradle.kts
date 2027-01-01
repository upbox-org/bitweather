// SPDX-License-Identifier: GPL-3.0-or-later

import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
}

val signingEnvNames = listOf(
    "BITWEATHER_KEYSTORE_BASE64",
    "BITWEATHER_KEYSTORE_PASSWORD",
    "BITWEATHER_KEY_ALIAS",
    "BITWEATHER_KEY_PASSWORD",
)
val signingEnvironment = signingEnvNames.associateWith { name ->
    System.getenv(name)?.takeIf { it.isNotBlank() }
}
val missingSigningEnvironment = signingEnvNames.filter { signingEnvironment[it] == null }
val releaseSigningConfigured = missingSigningEnvironment.isEmpty()
val releaseSigningErrorMessage = buildString {
    append("Release signing is not configured. Set the environment variables ")
    append("BITWEATHER_KEYSTORE_BASE64, BITWEATHER_KEYSTORE_PASSWORD, ")
    append("BITWEATHER_KEY_ALIAS and BITWEATHER_KEY_PASSWORD")
    if (missingSigningEnvironment.isNotEmpty()) {
        append(" (missing: ")
        append(missingSigningEnvironment.joinToString(", "))
        append(")")
    }
    append(". See docs/RELEASE.md.")
}
val decodedReleaseKeystore = layout.buildDirectory
    .file("signing/bitweather-release.keystore")
    .get()
    .asFile

if (releaseSigningConfigured) {
    val keystoreBytes = try {
        Base64.getMimeDecoder().decode(signingEnvironment.getValue("BITWEATHER_KEYSTORE_BASE64"))
    } catch (e: IllegalArgumentException) {
        throw GradleException("BITWEATHER_KEYSTORE_BASE64 is not valid base64: ${e.message}")
    }
    if (keystoreBytes.isEmpty()) {
        throw GradleException("BITWEATHER_KEYSTORE_BASE64 decodes to an empty keystore")
    }
    val storePassword = signingEnvironment.getValue("BITWEATHER_KEYSTORE_PASSWORD")!!
    val keyAlias = signingEnvironment.getValue("BITWEATHER_KEY_ALIAS")!!
    val keyPassword = signingEnvironment.getValue("BITWEATHER_KEY_PASSWORD")!!
    val keyStore = try {
        KeyStore.getInstance("PKCS12").apply {
            load(ByteArrayInputStream(keystoreBytes), storePassword.toCharArray())
        }
    } catch (e: Exception) {
        throw GradleException(
            "Release signing failed: BITWEATHER_KEYSTORE_BASE64 could not be opened with " +
                "BITWEATHER_KEYSTORE_PASSWORD (expected a PKCS12 keystore). Check both values. " +
                "Cause: ${e.message}",
        )
    }
    if (!keyStore.containsAlias(keyAlias)) {
        val aliasList = mutableListOf<String>()
        val aliasIterator = keyStore.aliases()
        while (aliasIterator.hasMoreElements()) aliasList.add(aliasIterator.nextElement())
        val aliases = aliasList.joinToString(", ").ifEmpty { "none" }
        throw GradleException(
            "Release signing failed: BITWEATHER_KEY_ALIAS '$keyAlias' is not in the keystore " +
                "(available aliases: $aliases).",
        )
    }
    val key = try {
        keyStore.getKey(keyAlias, keyPassword.toCharArray())
    } catch (e: UnrecoverableKeyException) {
        throw GradleException(
            "Release signing failed: BITWEATHER_KEY_PASSWORD is incorrect for key alias " +
                "'$keyAlias'. PKCS12 keystores use the keystore password as key password, so " +
                "BITWEATHER_KEY_PASSWORD must equal BITWEATHER_KEYSTORE_PASSWORD. See docs/RELEASE.md.",
        )
    } catch (e: Exception) {
        throw GradleException(
            "Release signing failed: could not read key alias '$keyAlias' with " +
                "BITWEATHER_KEY_PASSWORD. Cause: ${e.message}",
        )
    }
    if (key == null) {
        throw GradleException(
            "Release signing failed: BITWEATHER_KEY_ALIAS '$keyAlias' has no private key entry.",
        )
    }
    decodedReleaseKeystore.parentFile.mkdirs()
    decodedReleaseKeystore.writeBytes(keystoreBytes)
}

val requestedReleaseTask = gradle.startParameter.taskNames.any { requested ->
    val simpleName = requested.substringAfterLast(':')
    simpleName in setOf(
        "assembleRelease",
        "bundleRelease",
        "packageRelease",
        "signReleaseBundle",
        "build",
        "assemble",
        "bundle",
    )
}
if (!releaseSigningConfigured && requestedReleaseTask) {
    throw GradleException(releaseSigningErrorMessage)
}

val widgetStableIds = file("widget-ids/stable-ids.txt")

android {
    namespace = "org.upbox.weatherwidget"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "org.upbox.weatherwidget"
        minSdk = 26
        targetSdk = 37
        versionCode = 13
        versionName = "0.10.0"
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = decodedReleaseKeystore
                storePassword = signingEnvironment.getValue("BITWEATHER_KEYSTORE_PASSWORD")
                keyAlias = signingEnvironment.getValue("BITWEATHER_KEY_ALIAS")
                keyPassword = signingEnvironment.getValue("BITWEATHER_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        checkDependencies = true
    }

    androidResources {
        // Launchers can apply a new version's RemoteViews to views of the old one,
        // so the numbers of the widget resources must never move.
        additionalParameters += listOf("--stable-ids", widgetStableIds.absolutePath)
    }

    dependenciesInfo {
        // Do not add the Google Play dependency metadata block to the APK/bundle;
        // bitweather is distributed through GitHub releases, not Play.
        includeInApk = false
        includeInBundle = false
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

// The Android plugin only sees the path, not a change of the content.
tasks.configureEach {
    if (name.startsWith("process") && name.endsWith("Resources")) {
        inputs.file(widgetStableIds).withPathSensitivity(PathSensitivity.NONE)
    }
}

if (!releaseSigningConfigured) {
    tasks.configureEach {
        if (name == "packageRelease" || name == "signReleaseBundle") {
            doFirst {
                throw GradleException(releaseSigningErrorMessage)
            }
        }
    }
}

dependencies {
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
}

// Robolectric's Android SDK jars are normal test-only dependencies, but four
// versions of the same module need one isolated resolvable configuration each.
// Gradle fetches them before the unit tests; the tests read their cache paths
// from robolectric-deps.properties and never use the network.
val robolectricSdkLibraries = listOf(
    "robolectricAndroidSdk32" to libs.robolectric.android.api32,
    "robolectricAndroidSdk33" to libs.robolectric.android.api33,
    "robolectricAndroidSdk35" to libs.robolectric.android.api35,
    "robolectricAndroidSdk36" to libs.robolectric.android.api36,
)
val robolectricSdkEntries = robolectricSdkLibraries.map { (name, library) ->
    val dependency = library.get()
    val configuration = configurations.create(name) {
        isCanBeResolved = true
        isCanBeConsumed = false
        isTransitive = false
        description = "Robolectric Android SDK jar $name for the unit tests"
    }
    dependencies.add(configuration.name, library)
    "org.robolectric:android-all-instrumented:${dependency.version}" to configuration
}
val robolectricDepsFile = layout.buildDirectory.file("robolectric-deps.properties")
val writeRobolectricDeps = tasks.register("writeRobolectricDeps") {
    group = "build"
    description = "Writes the paths of the Robolectric Android SDK jars for offline unit tests"
    inputs.files(robolectricSdkEntries.map { it.second })
    outputs.file(robolectricDepsFile)
    doLast {
        fun escapeProperty(value: String): String = buildString {
            for (character in value) {
                when (character) {
                    '\\' -> append("\\\\")
                    ':' -> append("\\:")
                    '=' -> append("\\=")
                    '#' -> append("\\#")
                    '!' -> append("\\!")
                    else -> append(character)
                }
            }
        }
        val lines = robolectricSdkEntries.map { (key, configuration) ->
            "${escapeProperty(key)}=${escapeProperty(configuration.singleFile.absolutePath)}"
        }
        val target = robolectricDepsFile.get().asFile
        target.parentFile.mkdirs()
        target.writeText(lines.joinToString("\n", postfix = "\n"))
    }
}

// Screenshot regression tests are driven by scripts/screenshots.sh. Gradle
// properties select Roborazzi record/verify mode and point the tests at the
// committed goldens and the mismatch output directory.
val screenshotMode = providers.gradleProperty("bitweatherScreenshotMode").orNull
val screenshotGoldens = providers.gradleProperty("bitweatherScreenshotGoldens").orNull
val screenshotOut = providers.gradleProperty("bitweatherScreenshotOut").orNull
val readabilityMetadataDir = providers.gradleProperty("bitweatherReadabilityMetadataDir").orNull
val readabilityNegativeDir = providers.gradleProperty("bitweatherReadabilityNegativeDir").orNull
val roborazziPropertyNames = listOf(
    "roborazzi.test.record",
    "roborazzi.test.verify",
    "roborazzi.test.compare",
    "roborazzi.output.dir",
    "roborazzi.compare.output.dir",
)
val roborazziProperties = roborazziPropertyNames.associateWith { key ->
    providers.gradleProperty(key).orNull
}
tasks.withType<Test>().configureEach {
    dependsOn(writeRobolectricDeps)
    systemProperty(
        "robolectric-deps.properties",
        robolectricDepsFile.get().asFile.absolutePath,
    )
    inputs.file(robolectricDepsFile)
    if (screenshotMode == "record") {
        systemProperty("roborazzi.test.record", "true")
    } else if (screenshotMode == "verify") {
        systemProperty("roborazzi.test.verify", "true")
    }
    if (screenshotGoldens != null) {
        systemProperty("bitweather.screenshot.goldens", screenshotGoldens)
    }
    if (screenshotOut != null) {
        systemProperty("bitweather.screenshot.out", screenshotOut)
        systemProperty("roborazzi.compare.output.dir", screenshotOut)
    }
    roborazziProperties.forEach { (key, value) ->
        if (value != null) systemProperty(key, value)
    }
    systemProperty(
        "bitweather.readability.metadataDir",
        readabilityMetadataDir
            ?: rootProject.layout.projectDirectory.dir("out/readability-metadata").asFile.absolutePath,
    )
    systemProperty(
        "bitweather.readability.negativeDir",
        readabilityNegativeDir
            ?: rootProject.layout.projectDirectory.dir("out/readability-negative").asFile.absolutePath,
    )
    // TZ changes the tests' local dates and times, so it must key the cache.
    inputs.property("TZ", providers.environmentVariable("TZ").orElse(""))
    inputs.property("bitweatherScreenshotMode", screenshotMode ?: "none")
    inputs.property("bitweatherScreenshotGoldens", screenshotGoldens ?: "")
    if (screenshotMode != null) {
        // Golden images and test outputs are not task inputs; always run the
        // explicit record/verify invocation instead of reusing a cached pass.
        outputs.upToDateWhen { false }
    }
}
