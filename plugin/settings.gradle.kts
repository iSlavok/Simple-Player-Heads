pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

// Lets Gradle provision the JDK 21 toolchain when the build runs on a different JDK
// (e.g. the JDK 25 daemon that also builds the mod).
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.8.0"
}

rootProject.name = "simple-player-heads-plugin"
