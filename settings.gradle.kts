pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
    }
}
rootProject.name = "FrostPro"
include(":app", ":engine", ":data", ":core-ui")
// Test-only helper apps for the emulator end-to-end tests (never part of a release).
include(":e2e-dummy")
project(":e2e-dummy").projectDir = file("e2e/dummy")
