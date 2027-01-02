import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Ин қиматҳо ҳангоми сохтан аз GitHub дода мешаванд (-PSERVER_URL=... ва ғ.)
fun prop(name: String, def: String) = (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() } ?: def
val serverUrl = prop("SERVER_URL", "https://arabic-lessons.ussoma.workers.dev").trimEnd('/')
val appId = prop("APP_ID", "tj.ussoma.arabi")
val appName = prop("APP_NAME", "Забони Арабӣ")
val keystore = System.getenv("KEYSTORE_FILE")
// Калиди "sideload" дар код нест: GitHub онро аз Secrets (SIDELOAD_KEYSTORE_BASE64, SIDELOAD_PASSWORD) мегирад.
// Барои сохтан дар компютер: файлро ба android/keys/sideload.jks гузоред ва SIDELOAD_PASSWORD-ро диҳед.
val sideloadFile = (System.getenv("SIDELOAD_KEYSTORE_FILE") ?: rootProject.file("keys/sideload.jks").path).let { file(it) }
val sideloadPassword = System.getenv("SIDELOAD_PASSWORD") ?: (project.findProperty("SIDELOAD_PASSWORD") as String?)
val hasSideloadKey = sideloadFile.exists() && !sideloadPassword.isNullOrBlank()

android {
    namespace = "tj.arabic.lessons"
    compileSdk = 36

    defaultConfig {
        applicationId = appId
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 36
        versionCode = prop("VERSION_CODE", "1").toInt()
        versionName = prop("VERSION_NAME", "1.0")
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
        resValue("string", "app_name", appName)
    }

    signingConfigs {
        // One fixed key for the test APK that is shared outside Google Play, so a new version
        // installs over the old one (no uninstall, progress kept). Google Play uses its own key.
        if (hasSideloadKey) {
            create("sideload") {
                storeFile = sideloadFile
                storePassword = sideloadPassword
                keyAlias = "sideload"
                keyPassword = sideloadPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
        if (keystore != null) {
            create("upload") {
                storeFile = file(keystore)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (hasSideloadKey) signingConfig = signingConfigs.getByName("sideload")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystore != null) signingConfig = signingConfigs.getByName("upload")
        }
        // The APK shared outside Google Play: a real (non-debuggable) release build, signed with the same fixed
        // "sideload" key as before, so it installs over the earlier builds and keeps the learner's data.
        // No code shrinking here: the APK is larger, but it runs exactly as the tested builds did.
        create("sideload") {
            initWith(getByName("release"))
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (hasSideloadKey) signingConfigs.getByName("sideload") else null
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.media3:media3-exoplayer:1.7.1")
    implementation("androidx.media3:media3-session:1.7.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
