import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "com.candlr.android"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    buildToolsVersion = "37.0.0"
    defaultConfig {
        applicationId = "com.candlr.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }
    // Release signing. Without a key the release build is left unsigned.
    // 1. CI (GitHub Releases): CANDLR_KEYSTORE (a file path), CANDLR_KEYSTORE_PASSWORD,
    //    CANDLR_KEY_ALIAS and CANDLR_KEY_PASSWORD, from the repository's secrets.
    // 2. Locally: Candlr's release and Play upload key in .cache/release, outside git.
    val upload = rootProject.file(".cache/release/upload.properties")
    val ciKeystore = System.getenv("CANDLR_KEYSTORE")
    if (ciKeystore != null) {
        signingConfigs.create("release") {
            storeFile = file(ciKeystore)
            storePassword = System.getenv("CANDLR_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("CANDLR_KEY_ALIAS")
            keyPassword = System.getenv("CANDLR_KEY_PASSWORD")
        }
    } else if (upload.exists()) {
        val keys = Properties().apply { upload.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = rootProject.file(".cache/release/" + keys.getProperty("file"))
            storePassword = keys.getProperty("password")
            keyAlias = keys.getProperty("alias")
            keyPassword = keys.getProperty("password")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("release") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
}
dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.androidx.browser)
    implementation(libs.work.runtime)
    implementation(libs.core.splashscreen)
}
dependencies {
    implementation(libs.navigation.compose)
    implementation(libs.room.runtime)
}
dependencies {
    implementation("androidx.tracing:tracing:2.0.1")
    implementation("androidx.tracing:tracing-ktx:2.0.1")
}
dependencies {
    implementation("io.noties.markwon:core:4.6.2")
    implementation("io.noties.markwon:linkify:4.6.2")
}
