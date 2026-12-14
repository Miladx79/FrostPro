plugins { id("com.android.library") }
android {
    namespace = "com.miladx79.frostpro.engine"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26; consumerProguardFiles("consumer-rules.pro") }
    buildFeatures { aidl = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    api(project(":data"))
    implementation("androidx.core:core-ktx:1.19.1")
    // Shizuku-API (MIT): binder wrapper + UserService (no deprecated newProcess)
    api("dev.rikka.shizuku:api:13.1.5")
    api("dev.rikka.shizuku:provider:13.1.5")
    // libsu (Apache-2.0): root shell + RootService
    api("com.github.topjohnwu.libsu:core:6.0.0")
    api("com.github.topjohnwu.libsu:service:6.0.0")
    // Dhizuku-API (MIT): borrowed Device Owner
    api("io.github.iamr0s:Dhizuku-API:2.8.0")
    // AndroidHiddenApiBypass (Apache-2.0)
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")

    // Unit tests (pure logic: Boost target selection, per-app timeout / retry)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
