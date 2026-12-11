plugins {
    id("com.android.application") version "9.1.1"
}

android {
    namespace = "org.homeruntime.shrootprobe"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.homeruntime.shrootprobe"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        ndk { abiFilters.add("arm64-v8a") }
    }

    sourceSets.getByName("main") {
        jniLibs.srcDir(layout.buildDirectory.dir("runtime/jniLibs").get().asFile)
        assets.srcDir(layout.buildDirectory.dir("runtime/assets").get().asFile)
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols.add("**/*.so")
        }
    }
}

tasks.named("preBuild") {
    doFirst {
        check(layout.buildDirectory.file("runtime/jniLibs/arm64-v8a/libshroot_cli.so").get().asFile.isFile) {
            "Stage the pinned Shroot runtime with prepare.py before building."
        }
    }
}
