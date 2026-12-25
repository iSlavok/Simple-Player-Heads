pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie" }
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
}

// Standalone plugin build — surfaced to the IDE only; it is NOT pulled into the root
// `build` (which would configure the whole Loom/Minecraft matrix). Build it with
// `./gradlew -p plugin build`.
includeBuild("plugin")

stonecutter {
    kotlinController = true
    centralScript = "build.gradle.kts"
    create(rootProject) {
        versions(
            "1.18.1", "1.18.2", "1.19.2", "1.19.4", "1.20.1", "1.20.4", "1.20.6",
            "1.21.1", "1.21.8", "1.21.10",
        )
        // Minecraft 26+ is unobfuscated and needs JDK 25 + a non-remapping toolchain. The daemon
        // is pinned to 25 in gradle/gradle-daemon-jvm.properties. Fail loudly on anything older:
        // quietly leaving these nodes out would make a release that is missing versions.
        check(JavaVersion.current() >= JavaVersion.VERSION_25) {
            "Building every version needs a JDK 25 Gradle daemon, this is ${JavaVersion.current()}"
        }
        // 26.x drops are not binary-compatible with each other, so each gets its own anchor.
        for (mc in listOf("26.1.2", "26.2", "26.3", "26.4.1")) {
            version(mc, mc).buildscript = "build.unobfuscated.gradle.kts"
        }
        vcsVersion = "1.21.8"
    }
}

rootProject.name = "simple-player-heads"
