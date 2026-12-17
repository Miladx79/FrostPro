// E2E helper apps (test-only, never shipped): one tiny Java app built as many flavours, each a separate package
// (com.milad.frostpro.dummy.<flavour>), so the instrumented tests have real third-party apps to Boost, force-stop and
// clear the cache of. What each copy does is chosen at launch by intent extras (see DummyActivity).
plugins { id("com.android.application") }

val bulkCount = (findProperty("frost.e2eBulk") ?: "40").toString().toInt()

android {
    namespace = "com.milad.frostpro.dummy"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.milad.frostpro.dummy"
        minSdk = 26
        // 33: no foreground-service type needed on Android 14+, and still installable on Android 15.
        targetSdk = 33
        versionCode = 1
        versionName = "1.0"
    }
    flavorDimensions += "role"
    productFlavors {
        fun role(name: String, label: String) = create(name) {
            dimension = "role"
            applicationIdSuffix = ".$name"
            resValue("string", "app_name", label)
        }
        role("svc", "Frost Dummy Service")
        role("cache", "Frost Dummy Cache")
        role("vpn", "Frost Dummy VPN")
        role("idle", "Frost Dummy Idle")
        for (i in 1..bulkCount) role("bulk%02d".format(i), "Frost Dummy Bulk %02d".format(i))
    }
    buildFeatures { resValues = true }
    buildTypes { debug { } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
