import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing, first match wins:
//  1. env vars (CI): FP_KEYSTORE_PATH, FP_KEYSTORE_PASSWORD, FP_KEY_ALIAS, FP_KEY_PASSWORD
//  2. keystore/release.properties (local only, never committed): storeFile, storePassword, keyAlias, keyPassword
//  3. neither → the release APK is signed with the debug key so a fresh clone still builds (warning printed).
val releaseProps = Properties().apply {
    val f = rootProject.file("keystore/release.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
data class ReleaseKey(val store: File, val storePassword: String, val alias: String, val keyPassword: String, val source: String)
val releaseKey: ReleaseKey? = run {
    val envPath = System.getenv("FP_KEYSTORE_PATH").orEmpty()
    val envStorePw = System.getenv("FP_KEYSTORE_PASSWORD").orEmpty()
    val envAlias = System.getenv("FP_KEY_ALIAS").orEmpty()
    if (envPath.isNotBlank() && file(envPath).isFile && envStorePw.isNotEmpty() && envAlias.isNotEmpty()) {
        ReleaseKey(file(envPath), envStorePw, envAlias, System.getenv("FP_KEY_PASSWORD")?.takeIf { it.isNotEmpty() } ?: envStorePw, "environment")
    } else if (releaseProps.isNotEmpty()) {
        val f = rootProject.file("keystore/" + releaseProps.getProperty("storeFile", ""))
        if (f.isFile) ReleaseKey(f, releaseProps.getProperty("storePassword", ""), releaseProps.getProperty("keyAlias", ""),
            releaseProps.getProperty("keyPassword", releaseProps.getProperty("storePassword", "")), "keystore/release.properties")
        else null
    } else null
}

android {
    namespace = "com.milad.frostpro"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.milad.frostpro"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.2.0"
        // Emulator end-to-end tests (app/src/androidTest, run by .github/workflows/e2e.yml).
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    androidResources { localeFilters += listOf("fa", "en") }
    signingConfigs {
        create("release") {
            if (releaseKey != null) {
                storeFile = releaseKey.store
                storePassword = releaseKey.storePassword
                keyAlias = releaseKey.alias
                keyPassword = releaseKey.keyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        debug {
        }
        release {
            isMinifyEnabled = (project.findProperty("frost.minify") ?: "true") == "true"
            // Resource shrinking stays off: the arm64 aapt2 drops the manifest when converting shrunk proto resources.
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (releaseKey != null) {
                logger.lifecycle("FrostPro: release signing key from ${releaseKey.source}")
                signingConfigs.getByName("release")
            } else {
                logger.warn("FrostPro: no release keystore (env FP_KEYSTORE_* or keystore/release.properties) — " +
                    "signing the release APK with the DEBUG key.")
                signingConfigs.getByName("debug")
            }
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "2g"; it.systemProperty("roborazzi.test.record", "true") } } }
    packaging {
        resources { excludes += listOf("META-INF/*.version", "META-INF/LICENSE*", "META-INF/NOTICE*", "DebugProbesKt.bin") }
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":data"))
    implementation(project(":core-ui"))

    val bom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-process:2.11.1")
    implementation("dev.chrisbanes.haze:haze:2.2.0")
    implementation("dev.chrisbanes.haze:haze-blur:2.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.glance:glance-material3:1.2.0")
    implementation("androidx.biometric:biometric:1.4.0")

    // Screenshot tests (Robolectric + Roborazzi) — visual review only, run in CI (see .github/workflows/screenshots.yml)
    testImplementation(bom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.82.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.82.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Emulator end-to-end tests (real AOSP Settings, real accessibility service, dummy apps from :e2e-dummy)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("junit:junit:4.13.2")
}
