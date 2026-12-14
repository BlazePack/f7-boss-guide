pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
    }

    val loom_version: String by settings
    val kotlin_version: String by settings

    plugins {
        id("net.fabricmc.fabric-loom") version loom_version
        kotlin("jvm") version kotlin_version
    }
}

rootProject.name = "f7-boss-guide"

// Pure Kotlin logic (phase tracking, strat packs, guide selection) with no Minecraft dependency,
// so it can be unit tested quickly and replayed from recorded runs.
include(":core")
