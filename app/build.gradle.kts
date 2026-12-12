import java.util.Properties

val versionProps =
    Properties().also { props ->
        rootProject.file("version.properties").inputStream().use { props.load(it) }
    }
val vMajor = versionProps["VERSION_MAJOR"].toString().toInt()
val vMinor = versionProps["VERSION_MINOR"].toString().toInt()
val vPatch = versionProps["VERSION_PATCH"].toString().toInt()
val vPre = versionProps["VERSION_PRERELEASE"].toString().toInt()
val baseVersionCode = vMajor * 1_000_000 + vMinor * 10_000 + vPatch * 100 + vPre
val versionNameStr = versionProps["VERSION_NAME"].toString()

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

val localProps =
    Properties().also { props ->
        val localPropsFile = rootProject.file("local.properties")
        if (localPropsFile.exists()) {
            localPropsFile.inputStream().use { props.load(it) }
        }
    }

fun signingProp(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: localProps.getProperty(name)?.takeIf { it.isNotBlank() }

android {
    namespace = "com.saurabhvision.clipvault"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.saurabhvision.clipvault"
        minSdk = 26
        targetSdk = 35
        versionCode = baseVersionCode
        versionName = versionNameStr

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Correct configuration for AGP 8.x
        resourceConfigurations.add("en")
        resourceConfigurations.add("hi")
    }

    androidResources {
        generateLocaleConfig = false
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = signingProp("CLIPVAULT_KEYSTORE_PATH")
            if (keystorePath.isNullOrBlank()) {
                logger.warn("[ClipVault] WARNING: CLIPVAULT_KEYSTORE_PATH is not set — release signing skipped.")
            } else {
                storeFile = file(keystorePath)
                storePassword = signingProp("CLIPVAULT_KEYSTORE_PASSWORD")
                keyAlias = signingProp("CLIPVAULT_KEY_ALIAS")
                keyPassword = signingProp("CLIPVAULT_KEY_PASSWORD")
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            val keystorePath = signingProp("CLIPVAULT_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    sourceSets {
        getByName("main").assets.directories.add("$projectDir/build/generated/assets/dependencies")
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// ABI version offsets
val abiVersionCodes = mapOf("arm64-v8a" to 0, "armeabi-v7a" to 1, "x86_64" to 2)
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val filter =
                output.filters.find {
                    it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI
                }
            val offset = filter?.identifier?.let { abiVersionCodes[it] } ?: 3
            output.versionCode.set(baseVersionCode + offset)
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

detekt {
    toolVersion = libs.versions.detekt.get()
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
}

ktlint {
    android.set(true)
    outputToConsole.set(true)
    ignoreFailures.set(false)
}

dependencies {
    // AndroidX Core & Lifecycle
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.startup)

    // Jetpack Compose BOM & UI
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.windowsizeclass)
    implementation(libs.androidx.compose.material.icons.extended)

    // Navigation Compose & Serialization
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    // Hilt Dependency Injection
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // WorkManager (FOSS, no Google Play Services dependency)
    implementation(libs.androidx.work.runtime.ktx)

    // Room Database (dependencies only, schema export configured)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // SQLCipher Database Encryption (Community Edition, 16 KB page-size aligned)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite)

    // Kotlin Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // DataStore Preferences (local key-value storage)
    implementation(libs.androidx.datastore.preferences)

    // OCR & QR Decoding (FOSS, 100% offline)
    implementation(libs.tesseract4android)
    implementation(libs.zxing.core)

    // CameraX & Image Handling (no Play Services / ML Kit)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.exifinterface)

    // Glance Home-screen Widgets
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    // Unit Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.kxml2)

    // Instrumented Android & Compose Testing
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.turbine)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.work.testing)

    // Debugging Tooling
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.register("generateDependencyReport") {
    val releaseClasspath = configurations.named("releaseRuntimeClasspath")
    val outputDir = layout.buildDirectory.dir("generated/assets/dependencies")
    val outputFile = outputDir.map { it.file("dependencies.txt") }
    outputs.file(outputFile)

    doLast {
        val out = outputFile.get().asFile
        out.parentFile.mkdirs()
        val artifacts = releaseClasspath.get().resolvedConfiguration.resolvedArtifacts
        val sortedList =
            artifacts.map {
                val id = it.moduleVersion.id
                "${id.group}:${id.name}:${id.version}"
            }.distinct().sorted()
        out.writeText(sortedList.joinToString("\n") + "\n")
    }
}

tasks.register("checkNoTrackerDependencies") {
    val releaseClasspath = configurations.named("releaseRuntimeClasspath")
    doLast {
        val denylistFile = file("src/main/java/com/clipvault/app/features/privacy/TrackerDenylist.kt")
        val patternRegex = Regex("\"([a-zA-Z0-9._-]+)\"")
        val denylist =
            if (denylistFile.exists()) {
                patternRegex.findAll(denylistFile.readText())
                    .map { it.groupValues[1] }
                    .filter { it.contains(".") }
                    .toList()
            } else {
                emptyList()
            }

        val artifacts = releaseClasspath.get().resolvedConfiguration.resolvedArtifacts
        val violations = mutableListOf<String>()
        for (artifact in artifacts) {
            val id = artifact.moduleVersion.id
            val coord = "${id.group}:${id.name}:${id.version}".lowercase()
            for (denied in denylist) {
                val d = denied.lowercase()
                if (coord.contains(d) || coord.startsWith(d)) {
                    violations.add("${id.group}:${id.name}:${id.version} (matched $denied)")
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Tracker denylist check failed! Prohibited dependencies found in release runtime classpath:\n" +
                    violations.joinToString("\n"),
            )
        }
    }
}

tasks.named("preBuild") {
    dependsOn("generateDependencyReport")
}

tasks.named("check") {
    dependsOn("checkNoTrackerDependencies")
}
