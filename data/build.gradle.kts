plugins { id("com.android.library") }
android {
    namespace = "com.miladx79.frostpro.data"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

}
