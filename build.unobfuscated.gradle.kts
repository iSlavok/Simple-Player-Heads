import me.modmuss50.mpp.ReleaseType
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("dev.kikugie.stonecutter")
    id("net.fabricmc.fabric-loom") version "1.20.2" // non-remapping variant (Minecraft 26+ ships unobfuscated)
    id("me.modmuss50.mod-publish-plugin") version "2.2.1"
    kotlin("jvm") version "2.4.10"
    kotlin("plugin.serialization") version "2.4.10"
}

data class Unobf(val gameVersions: List<String>, val fapi: String, val modmenu: String, val yacl: String) {
    // Derived, never hand-written -- same rule as the matrix in build.gradle.kts.
    val depends: String get() = ">=${gameVersions.first()} <=${gameVersions.last()}"
}

val mcVersion = stonecutter.current.version
val u = when (mcVersion) {
    "26.1.2" -> Unobf(listOf("26.1", "26.1.1", "26.1.2"), "0.155.5+26.1.2", "18.0.0", "3.9.12+26.1-fabric")
    "26.2" -> Unobf(listOf("26.2"), "0.161.2+26.2", "20.0.5", "3.9.12+26.2-fabric")
    "26.3" -> Unobf(listOf("26.3"), "0.170.0+26.3", "21.0.3", "3.9.12+26.3-fabric")
    "26.4.1" -> Unobf(listOf("26.4", "26.4.1"), "0.170.1+26.4.1", "22.0.0-rc.3", "3.9.12+26.4-fabric")
    else -> error("Unconfigured Minecraft version: $mcVersion")
}
// The game needs Java 25; our own bytecode targets 21, which runs fine on it.
val javaVersion = 25
val compileJava = 21

version = "${property("mod_version")}+mc$mcVersion"
group = property("maven_group") as String
base { archivesName = property("archives_base_name") as String }

repositories {
    mavenCentral()
    maven("https://maven.terraformersmc.com/releases/") // ModMenu
    maven("https://maven.nucleoid.xyz/")                 // placeholder-api (transitive of older ModMenu)
    maven("https://api.modrinth.com/maven")              // YACL (per-version, via Modrinth)
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    // No mappings() — Minecraft 26+ is unobfuscated (Mojang names), no Yarn/Mojmap.
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${u.fapi}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")

    // Config screen deps are optional and NOT bundled: ModMenu hosts the screen, YACL renders it.
    // The screen no-ops when YACL is absent (see ModMenuIntegration).
    implementation("maven.modrinth:modmenu:${u.modmenu}") {
        exclude(group = "net.fabricmc.fabric-api")
    }
    implementation("maven.modrinth:yacl:${u.yacl}")

    // kotlinx-serialization-json is provided at runtime by Fabric Language Kotlin.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.1")
    // tomlkt is not bundled by FLK, so ship it inside the jar (jar-in-jar).
    implementation("net.peanuuutz.tomlkt:tomlkt:0.4.0")
    include("net.peanuuutz.tomlkt:tomlkt:0.4.0")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

val writeCompatManifest by tasks.registering {
    val jarFile = tasks.named<AbstractArchiveTask>("jar").flatMap { it.archiveFile }
    val manifest = layout.buildDirectory.file("compat.json")
    val anchor = mcVersion
    val claimed = u.gameVersions
    inputs.property("claimed", claimed)
    inputs.property("jar", jarFile.map { it.asFile.absolutePath })
    outputs.file(manifest)
    doLast {
        val versions = claimed.joinToString(", ") { "\"$it\"" }
        manifest.get().asFile.writeText(
            """{"jar": "${jarFile.get().asFile.invariantSeparatorsPath}", "anchor": "$anchor", "minecraft": [$versions]}""" + "\n",
        )
    }
}
tasks.named("assemble") { dependsOn(writeCompatManifest) }

fabricApi {
    configureTests {
        createSourceSet = true
        modId = "${property("archives_base_name")}-test"
        eula = true
    }
}
tasks.named("check") { dependsOn("runGameTest") }

dependencies {
    // Non-remapping variant: no "mod" prefix, no remap.
    "gametestImplementation"("net.fabricmc.fabric-api:fabric-api:${u.fapi}")
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "java_level" to javaVersion,
        "minecraft_dep" to u.depends,
        "fabric_api_id" to "fabric-api", // the old "fabric" alias is gone in 26+
        "config_screen_mod" to "yet_another_config_lib_v3",
    )
    inputs.properties(props)
    filesMatching(listOf("fabric.mod.json", "*.mixins.json")) { expand(props) }
}

tasks.withType<JavaCompile>().configureEach { options.release.set(compileJava) }

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.fromTarget(compileJava.toString()))
    compilerOptions.apiVersion.set(KotlinVersion.KOTLIN_2_0) // see build.gradle.kts
}

java {
    val jv = JavaVersion.toVersion(compileJava)
    sourceCompatibility = jv
    targetCompatibility = jv
    withSourcesJar()
}

// Publish the non-remapped jar (unobfuscated 26+ has no remapJar).
tasks.jar {
    from(rootProject.file("LICENSE")) { rename { "LICENSE_${base.archivesName.get()}" } }
}

publishMods {
    file = tasks.named<AbstractArchiveTask>("jar").flatMap { it.archiveFile }
    type = ReleaseType.STABLE
    modLoaders.add("fabric")
    version = project.version.toString()
    displayName = "Simple Player Heads ${project.version}"
    changelog = "See https://github.com/iSlavok/Simple-Player-Heads/releases"

    modrinth {
        projectId = providers.gradleProperty("modrinth_id")
        accessToken = providers.environmentVariable("MODRINTH_TOKEN")
        // Modrinth guesses when this is missing, and rejects projects over it. Server-side only;
        // players can join without the mod.
        environment.set(SERVER_ONLY)
        minecraftVersions.addAll(u.gameVersions)
        requires("fabric-api")
        requires("fabric-language-kotlin")
        optional("modmenu")
        optional("yacl") // the config screen library
    }
}
