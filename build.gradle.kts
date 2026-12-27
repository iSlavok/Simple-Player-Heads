import me.modmuss50.mpp.ReleaseType
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("dev.kikugie.stonecutter")
    id("fabric-loom") version "1.20.2"
    id("me.modmuss50.mod-publish-plugin") version "2.2.1"
    kotlin("jvm") version "2.4.10"
    kotlin("plugin.serialization") version "2.4.10"
}

// Per-version matrix. `fapi` (Fabric API) is used by the main mod and the gametest source set.
// `cloth` / `modmenu` power the optional in-game config screen.
// Config screen library differs by version: Cloth Config on <1.20 (YACL has no build there),
// YACL 3.x on >=1.20. Both are optional (not bundled) — the screen no-ops if absent.
data class Mc(
    val yarn: String,
    val java: Int,
    // Every Minecraft release this anchor's jar claims, ascending. scripts/verify_compat.py and
    // scripts/smoke_server.py prove each one.
    val gameVersions: List<String>,
    val fapi: String,
    val cloth: String,
    val modmenu: String,
    val yacl: String = "",
) {
    // Derived, never hand-written.
    val depends: String get() = ">=${gameVersions.first()} <=${gameVersions.last()}"
}

val mcVersion = stonecutter.current.version
val mc = when (mcVersion) {
    // 1.18.2 is a separate intermediary generation from 1.18/1.18.1, so 1.18 + 1.18.1 need their own anchor.
    "1.18.1" -> Mc("1.18.1+build.22", 17, listOf("1.18", "1.18.1"), "0.46.6+1.18", "6.5.102", "3.0.1")
    "1.18.2" -> Mc("1.18.2+build.4", 17, listOf("1.18.2"), "0.77.0+1.18.2", "6.5.102", "3.2.5")
    "1.19.2" -> Mc("1.19.2+build.28", 17, listOf("1.19", "1.19.1", "1.19.2"), "0.77.0+1.19.2", "8.3.134", "4.1.2")
    "1.19.4" -> Mc("1.19.4+build.2", 17, listOf("1.19.3", "1.19.4"), "0.87.2+1.19.4", "10.1.135", "6.3.1")
    "1.20.1" -> Mc("1.20.1+build.10", 17, listOf("1.20", "1.20.1"), "0.92.11+1.20.1", "11.1.136", "7.2.2", yacl = "3.6.6+1.20.1-fabric")
    "1.20.4" -> Mc("1.20.4+build.3", 17, listOf("1.20.2", "1.20.3", "1.20.4"), "0.97.3+1.20.4", "13.0.138", "9.2.0", yacl = "3.6.6+1.20.4-fabric")
    "1.20.6" -> Mc("1.20.6+build.3", 21, listOf("1.20.5", "1.20.6"), "0.100.8+1.20.6", "14.0.139", "10.0.0", yacl = "3.6.6+1.20.6-fabric")
    // The enchantment registry became data-driven in 1.21 and was reworked again in 1.21.2.
    "1.21.1" -> Mc("1.21.1+build.3", 21, listOf("1.21", "1.21.1"), "0.116.19+1.21.1", "15.0.140", "11.0.5", yacl = "3.8.2+1.21.1-fabric")
    "1.21.8" -> Mc(
        "1.21.8+build.1", 21,
        listOf("1.21.2", "1.21.3", "1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.8"),
        "0.136.1+1.21.8", "19.0.147", "15.0.2", yacl = "3.8.2+1.21.6-fabric",
    )
    // 1.21.9 removed Entity#getWorld and the ProfileComponent(GameProfile) constructor.
    "1.21.10" -> Mc(
        "1.21.10+build.2", 21, listOf("1.21.9", "1.21.10", "1.21.11"),
        "0.138.4+1.21.10", "20.0.149", "16.0.1", yacl = "3.8.2+1.21.10-fabric",
    )
    else -> error("Unconfigured Minecraft version: $mcVersion")
}

version = "${property("mod_version")}+mc$mcVersion"
group = property("maven_group") as String
base { archivesName = property("archives_base_name") as String }

repositories {
    mavenCentral()
    maven("https://maven.terraformersmc.com/releases/") // ModMenu
    maven("https://maven.shedaniel.me/")                 // Cloth Config
    maven("https://maven.nucleoid.xyz/")                 // placeholder-api (transitive of older ModMenu)
    maven("https://api.modrinth.com/maven")              // YACL (per-version, via Modrinth)
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    mappings("net.fabricmc:yarn:${mc.yarn}:v2")
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${mc.fapi}")
    modImplementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")

    // Config screen deps are optional and NOT bundled: ModMenu hosts the screen, and the screen
    // library is Cloth Config (<1.20) or YACL (>=1.20). Users install whichever their version
    // needs; the screen no-ops when it is absent (see ModMenuIntegration).
    modImplementation("maven.modrinth:modmenu:${mc.modmenu}") {
        exclude(group = "net.fabricmc.fabric-api")
    }
    if (mc.yacl.isNotEmpty()) {
        modImplementation("maven.modrinth:yacl:${mc.yacl}")
    } else {
        modImplementation("me.shedaniel.cloth:cloth-config-fabric:${mc.cloth}") {
            exclude(group = "net.fabricmc.fabric-api")
        }
    }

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

// This jar is compiled against one Minecraft version but claims a whole band of releases.
// Describe that claim next to the jar: scripts/verify_compat.py and scripts/smoke_server.py
// read it and prove every claimed version, instead of trusting the list above.
val writeCompatManifest by tasks.registering {
    val jarFile = tasks.named<AbstractArchiveTask>("remapJar").flatMap { it.archiveFile }
    val manifest = layout.buildDirectory.file("compat.json")
    val anchor = mcVersion
    val claimed = mc.gameVersions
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

dependencies {
    "modGametestImplementation"("net.fabricmc.fabric-api:fabric-api:${mc.fapi}")
}

// 1.18/1.18.1 only ship the old Fabric API (0.46.6), whose transitive access-widener
// clashes with the modern loader at gametest launch (NoClassDefFoundError:
// AccessWidenerVisitor). The gametest still *compiles* here, and the logic is identical
// to 1.18.2 (same <1.19 branch), which is gametested — so build-verify 1.18.1 and skip
// only its gametest *run*.
if (mcVersion == "1.18.1") {
    tasks.matching { it.name == "runGameTest" }.configureEach { enabled = false }
}
// Loom registers runGameTest but leaves it detached, so boot it as part of check.
tasks.named("check") { dependsOn("runGameTest") }

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "java_level" to mc.java,
        "minecraft_dep" to mc.depends,
        // Fabric API called itself just "fabric" up to 1.19.1 and kept that as an alias through
        // all of 1.x. Asking for "fabric-api" stops the game on 1.18, 1.18.1, 1.19 and 1.19.1.
        "fabric_api_id" to "fabric",
        "config_screen_mod" to if (mc.yacl.isNotEmpty()) "yet_another_config_lib_v3" else "cloth-config",
    )
    inputs.properties(props)
    filesMatching(listOf("fabric.mod.json", "*.mixins.json")) { expand(props) }
}

// One JDK toolchain per Minecraft version (17 for <=1.20.4, 21 for 1.20.5+) so both
// compilation and gametests run on the JDK that Minecraft version requires.
java {
    toolchain.languageVersion = JavaLanguageVersion.of(mc.java)
    withSourcesJar()
}

kotlin {
    jvmToolchain(mc.java)
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.fromTarget(mc.java.toString()))
    // Only use stdlib API that the oldest accepted fabric-language-kotlin ships.
    compilerOptions.apiVersion.set(KotlinVersion.KOTLIN_2_0)
}

tasks.jar {
    from(rootProject.file("LICENSE")) { rename { "LICENSE_${base.archivesName.get()}" } }
}

// Each version node publishes itself as one Modrinth version (`./gradlew publishMods`).
publishMods {
    file = tasks.named<AbstractArchiveTask>("remapJar").flatMap { it.archiveFile }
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
        minecraftVersions.addAll(mc.gameVersions)
        requires("fabric-api")
        requires("fabric-language-kotlin")
        optional("modmenu")
        // The config screen library for this version.
        optional(if (mc.yacl.isNotEmpty()) "yacl" else "cloth-config")
    }
}
