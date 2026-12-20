import java.util.zip.ZipFile

plugins {
    id("com.android.application") version "9.1.1"
}

val releaseKeystore = providers.environmentVariable("HOMERUNTIME_RELEASE_KEYSTORE")
val releaseStorePassword = providers.environmentVariable("HOMERUNTIME_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = providers.environmentVariable("HOMERUNTIME_RELEASE_KEY_ALIAS")
val releaseKeyPassword = providers.environmentVariable("HOMERUNTIME_RELEASE_KEY_PASSWORD")

val sentryDsn = providers.environmentVariable("CASA_SENTRY_DSN").orElse("")
val reportDir = layout.buildDirectory.dir("generated/technicalReports")
val reportConfig = tasks.register("prepareTechnicalReports") {
    inputs.property("dsn", sentryDsn)
    outputs.dir(reportDir)
    val file = reportDir.get().file("casa-sentry.dsn").asFile
    val value = sentryDsn.get()
    doLast {
        file.parentFile.mkdirs()
        if (value.isBlank()) file.delete() else file.writeText(value)
    }
}
tasks.named("preBuild").configure { dependsOn(reportConfig) }

android {
    sourceSets.getByName("main").assets.directories.add(reportDir.get().asFile.absolutePath)
    namespace = "org.homeruntime.tv"
    providers.environmentVariable("HOMERUNTIME_SERVER_ASSETS").orNull?.let { assetsPath ->
        sourceSets.maybeCreate("server").assets.directories.add(assetsPath)
    }
    sourceSets.maybeCreate("server").assets.directories.add(rootProject.file("skin").absolutePath)
    androidResources.noCompress += listOf("hrpack", "hrimage")
    compileSdk = 36

    lint {
        warningsAsErrors = true
        lintConfig = file("lint.xml")
        // This build pins the installed SDK and targets API 36.
        disable += "OldTargetApi"
        // Keep the Gradle toolchain pinned for reproducible builds.
        disable += "AndroidGradlePluginVersion"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        if (releaseKeystore.isPresent) {
            create("production") {
                storeFile = file(releaseKeystore.get())
                storePassword = releaseStorePassword.get()
                keyAlias = releaseKeyAlias.get()
                keyPassword = releaseKeyPassword.get()
            }
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
    }

    buildTypes {
        create("server") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".server"
            if (releaseKeystore.isPresent) {
                signingConfig = signingConfigs.getByName("production")
                isDebuggable = false
            }
            matchingFallbacks += listOf("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (releaseKeystore.isPresent) signingConfig = signingConfigs.getByName("production")
        }
        // Google Play build of Hogar. Play does not allow an app to download and install other APKs,
        // so this build removes REQUEST_INSTALL_PACKAGES and links to the Casa Server guide instead.
        create("play") {
            initWith(getByName("release"))
            buildConfigField("boolean", "PLAY_STORE", "true")
            matchingFallbacks += listOf("release")
        }
    }

    defaultConfig {
        applicationId = "org.homeruntime.tv"
        minSdk = 26
        targetSdk = 36
        versionCode = 117
        versionName = "0.4.4"
        buildConfigField("boolean", "PLAY_STORE", "false")
    }
}

tasks.register("calidad") {
    dependsOn("lintDebug", "testDebugUnitTest")
}

tasks.register("verifyServerApk") {
    dependsOn("assembleServer")
    inputs.dir(layout.buildDirectory.dir("outputs/apk/server"))
    doLast {
        val apk = inputs.files.files.singleOrNull { file -> file.extension == "apk" }
            ?: error("Expected one Casa Server APK")
        ZipFile(apk).use { archive ->
            val payload = archive.entries().asSequence().sumOf { entry -> entry.compressedSize }
            val allowance = maxOf(1024 * 1024L, payload / 100)
            check(apk.length() - payload <= allowance) {
                "The server APK has excess ZIP padding. Repackage with a clean build directory."
            }
            val source = listOf("home-assistant.hrimage", "home-assistant-official-oci.txt", "home-assistant-url.txt")
                .count { archive.getEntry("assets/$it") != null }
            check(source == 1) { "Expected exactly one Home Assistant image source in the server APK." }
        }
    }
}

dependencies {
    implementation("com.google.firebase:firebase-messaging:26.0.3")
    // Keep the scanner on its validated CameraX version until the QR device smoke test is rerun.
    //noinspection GradleDependency
    implementation("androidx.camera:camera-camera2:1.6.2")
    //noinspection GradleDependency
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    //noinspection GradleDependency
    implementation("androidx.camera:camera-view:1.6.2")
    implementation("com.google.android.gms:play-services-home:16.0.0")
    implementation("com.google.android.gms:play-services-location:21.4.0")
    implementation("com.google.zxing:core:3.5.4")
    implementation("com.google.android.material:material:1.14.0")
    // OkHttp 5.5 requires compileSdk 37. This project builds against SDK 36.
    //noinspection GradleDependency,NewerVersionAvailable
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    add("serverImplementation", "dev.rikka.shizuku:api:13.1.5")
    add("serverImplementation", "dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    // This host-test dependency supplies the Android org.json API subset used by the fixture.
    //noinspection NewerVersionAvailable
    testImplementation("org.json:json:20250517")
}
