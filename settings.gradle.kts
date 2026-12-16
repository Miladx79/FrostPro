pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
        // libsu (topjohnwu, Apache-2.0) is published on JitPack only; limited to that one group.
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("com.github.topjohnwu.libsu") }
        }
    }
}
rootProject.name = "FrostPro"
include(":app", ":engine", ":data", ":core-ui")
// Test-only helper apps for the emulator end-to-end tests (never part of a release).
include(":e2e-dummy")
project(":e2e-dummy").projectDir = file("e2e/dummy")
