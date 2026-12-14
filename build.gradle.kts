plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.library") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

// Sandbox only: -Pfrost.tmpBuild=true puts build outputs in /tmp (keeps the workspace small). CI uses build/ dirs.
if ((findProperty("frost.tmpBuild") ?: "false") == "true") {
    allprojects { layout.buildDirectory.set(file("/tmp/frostbuild/${project.name}")) }
}
