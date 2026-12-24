import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

fun loadProps(path: String) = Properties().apply {
    rootProject.file(path).takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// 版本號只寫在 version.properties；versionCode 由它換算（1.2.3 -> 10203）。
val appVersion = providers.gradleProperty("appVersion").orNull
    ?: loadProps("version.properties").getProperty("versionName")
val appVersionCode = appVersion.split(".").map { it.toInt() }
    .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

val updateApi = providers.gradleProperty("updateApi").orNull
    ?: "https://api.github.com/repos/even99322/album_app/releases/latest"

val signing = loadProps("keystore/signing.properties")

android {
    namespace = "com.even99322.album"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.even99322.album"
        minSdk = 33
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("String", "UPDATE_API", "\"$updateApi\"")
        // 函式庫只保留這兩種語言的文字
        resourceConfigurations += listOf("zh-rTW", "en")
    }

    signingConfigs {
        if (!signing.isEmpty) create("release") {
            storeFile = rootProject.file("keystore/release.jks")
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("storePassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo.include = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.telephoto)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    testImplementation(libs.junit)
    // Android 內建的 org.json 在本機測試裡只有空殼
    testImplementation(libs.json)
}
