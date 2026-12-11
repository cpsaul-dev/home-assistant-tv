plugins { id("com.android.application") version "9.1.1" }
android {
    namespace = "org.homeruntime.wirelessprobe"
    compileSdk = 36
    defaultConfig {
        applicationId = "org.homeruntime.wirelessprobe"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }
}
dependencies {
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
}
