import java.text.SimpleDateFormat
import java.time.Instant
import java.util.*

plugins {
    id("java")
    //id("com.github.johnrengelman.shadow") version "8.1.1"
    id("xyz.jpenilla.run-paper") version "2.3.1"
    id("net.minecrell.plugin-yml.paper") version "0.6.0" // Generates paper-plugin.yml
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21" apply false
    id("com.gradleup.shadow") version "9.6.1"
    id("maven-publish")
    id("org.ajoberstar.grgit.service") version "5.3.3"
}


val compiled = (project.findProperty("oraxen_compiled")?.toString() ?: "true").toBoolean()
val pluginPath = project.findProperty("oraxen_plugin_path")?.toString()
val devPluginPath = project.findProperty("oraxen_dev_plugin_path")?.toString()
val foliaPluginPath = project.findProperty("oraxen_folia_plugin_path")?.toString()
val pluginVersion: String by project
val runServerVersion = findProperty("mcVersion") as String? ?: "26.1.2"
val runServerMajorVersion = Regex("""^\D*(?:1\.)?(\d+)""")
    .find(runServerVersion)
    ?.groupValues
    ?.get(1)
    ?.toIntOrNull()
val configuredRunJavaVersion = project.findProperty("runJavaVersion")?.toString()
val runServerJavaVersion = if (configuredRunJavaVersion != null) {
    configuredRunJavaVersion.toIntOrNull()
        ?: throw GradleException("Invalid runJavaVersion '$configuredRunJavaVersion'. Expected an integer Java language level (e.g., 21, 25).")
} else {
    if ((runServerMajorVersion ?: 0) >= 26) 25 else 21
}
group = "io.th0rgal"
version = pluginVersion

allprojects {
    apply(plugin = "java")

    repositories {
        maven("https://repo.papermc.io/repository/maven-public/") {
            content {
                includeGroup("io.papermc.paper") // Paper
                includeModule("io.papermc", "paperlib") // WorldEdit runtime
                // extra stuff required by paper
                includeGroup("net.md-5")
                includeGroup("com.mojang")
            }
        }
        maven("https://libraries.minecraft.net/") {
            content { includeGroup("net.minecraft") } // Minecraft repo (commodore)
        }
        maven("https://repo.extendedclip.com/content/repositories/placeholderapi/") {
            content { includeGroup("me.clip") } // PlaceHolderAPI
        }
//        maven("https://maven.elmakers.com/repository/") // EffectLib
        maven("https://repo.triumphteam.dev/snapshots") {
            content { includeGroup("me.gabytm.util") } // actions-code, actions-spigot
        }
        maven("https://mvn.lumine.io/repository/maven-public/") {
            metadataSources { artifact() }
            content {
                includeModule("io.lumine", "MythicLib")
                includeModule("io.lumine", "Mythic-Dist")
                includeModule("io.lumine", "MythicCrucible-API")
                includeGroup("com.ticxo.modelengine") // ModelEngine
            }
        }
        maven("https://repo.oraxen.com/releases") {
            content {
                includeGroup("md.thomas.hopper") // hopper
            }
        }
        maven("https://repo.momirealms.net/releases/") {
            content { includeGroup("net.momirealms") } // AntiGriefLib
        }
        maven("https://repo.oraxen.com/snapshots") {
            content {
                includeGroup("io.th0rgal")
                includeGroup("md.thomas.hopper")
            }
        }
        maven("https://repo.auxilor.io/repository/maven-public/") {
            content { includeGroup("com.willfp") } // EcoItems, eco, libreforge
        }
        maven("https://maven.enginehub.org/repo/") {
            content {
                includeGroupAndSubgroups("com.sk89q.worldedit") // WorldEdit
                includeGroupAndSubgroups("com.sk89q.worldguard") // WorldGuard
                includeGroupAndSubgroups("org.enginehub") // WorldEdit transitive dependencies (lin-bus-bom, etc)
                includeModule("com.sk89q", "jchronic")
                includeModule("com.sk89q.lib", "jlibnoise")
            }
        }
        maven("https://nexus.phoenixdevt.fr/repository/maven-public/") {
            content {
                includeModule("io.lumine", "MythicLib-dist")
                includeGroup("net.Indyuce") // MMOItems
            }
        }
        maven("https://repo.codemc.io/repository/maven-public/") {
            content { includeGroup("nl.rutgerkok") } // BlockLocker
        }
        maven("https://repo.codemc.io/repository/maven-releases/") {
            content { includeGroup("com.github.retrooper") }
        }
        maven("https://repo.skriptlang.org/releases") {
            content { includeGroup("com.github.SkriptLang") } // Skript
        }
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\..*") }
        }
        mavenCentral()
    }
}


dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    // runtime libraries resolved by OraxenPluginLoader via paper-libraries.json
    paperLibrary(oraxenLibs.bundles.libraries.bukkit) {
        exclude("org.jetbrains", "annotations")
    }
    // things that are included in minecraft but not exposed
    compileOnly(oraxenLibs.bundles.libraries.included)
    // Plugin dependencies
    compileOnly(oraxenLibs.bundles.plugins) {
        exclude("org.jetbrains", "annotations")
        exclude("com.google.code.gson", "gson")
        exclude("net.kyori")
    }
    // compile-time only annotations (@NotNull etc); CLASS retention, never needed at runtime
    compileOnly(oraxenLibs.annotations)
    // shaded dependencies
    implementation(oraxenLibs.bundles.libraries.shade) {
        exclude("com.google.code.gson", "gson")
        exclude("net.kyori")
        exclude(group = "com.google.guava")
        // compile-time annotations; JVM ignores missing annotation classes at runtime
        exclude("org.jetbrains", "annotations")
        // EvalEx is only referenced by actions-core's unused math action type;
        // Oraxen registers its own action impls and uses Spring SpEL for conditions
        exclude("com.udojava", "EvalEx")
    }

    // Test dependencies
    testRuntimeOnly(oraxenLibs.aws.s3) {
        exclude("software.amazon.awssdk", "apache-client")
        exclude("software.amazon.awssdk", "netty-nio-client")
    }
    testRuntimeOnly(oraxenLibs.aws.url.connection)
    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("org.junit.jupiter:junit-jupiter:5.14.5")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.mockito:mockito-core:5.25.0")
    testImplementation("org.mockito:mockito-junit-jupiter:5.25.0")
    testImplementation(oraxenLibs.blocklocker) {
        isTransitive = false
    }
    testImplementation(oraxenLibs.modelengine) {
        isTransitive = false
    }
    testImplementation(oraxenLibs.worldedit.bukkit) {
        exclude("com.google.code.gson", "gson")
    }
    testImplementation(oraxenLibs.commons.io)
    testImplementation(oraxenLibs.commons.lang3)
    testImplementation(oraxenLibs.spring.expression)
    testImplementation(oraxenLibs.janino)
    testImplementation("net.kyori:adventure-api:4.18.0")
    testImplementation("net.kyori:adventure-text-minimessage:4.18.0")
    testImplementation("net.kyori:adventure-text-serializer-legacy:4.18.0")
    testImplementation("com.google.guava:guava:33.0.0-jre")
    testImplementation("com.google.code.gson:gson:2.15.0")
}


java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}


tasks.withType(xyz.jpenilla.runtask.task.AbstractRun::class) {
    javaLauncher = javaToolchains.launcherFor {
        vendor = JvmVendorSpec.JETBRAINS
        languageVersion = JavaLanguageVersion.of(runServerJavaVersion)
    }
    jvmArgs("-XX:+AllowEnhancedClassRedefinition")
}

tasks {

    compileJava {
        options.encoding = Charsets.UTF_8.name()
    }

    test {
        useJUnitPlatform {
            if (!project.hasProperty("runVersionLoadingTest")) {
                excludeTags("version-loading")
            }
        }

        if (project.hasProperty("runVersionLoadingTest")) {
            // Build the plugin before JUnit starts. A nested Gradle build from the test would
            // execute compileJava -> clean and delete the outer test's result files.
            dependsOn(shadowJar)
            systemProperty("junit.jupiter.execution.parallel.enabled", "true")
            systemProperty("junit.jupiter.execution.parallel.config.strategy", "fixed")
            systemProperty("junit.jupiter.execution.parallel.config.fixed.parallelism", "5")
            systemProperty("junit.jupiter.execution.parallel.config.fixed.max-pool-size", "5")
            testLogging {
                events("passed", "failed", "skipped", "standardOut", "standardError")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                showExceptions = true
                showCauses = true
                showStackTraces = true
                showStandardStreams = true
            }
        }
    }

    javadoc {
        options.encoding = Charsets.UTF_8.name()
    }

    processResources {
        filesNotMatching(
            listOf(
                "**/*.png",
                "**/*.ogg",
                "**/models/**",
                "**/textures/**",
                "**/font/**.json",
                "**/plugin.yml",
                "**/paper-plugin.yml",
                "**/paper-libraries.json"
            )
        ) {
            expand(mapOf(project.version.toString() to pluginVersion))
        }
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        filteringCharset = Charsets.UTF_8.name()
    }

    runServer {
        minecraftVersion(runServerVersion)
        jvmArgs("-Dcom.mojang.eula.agree=true")
    }

    jar {
        archiveClassifier.set("plain")
    }

    shadowJar {
        val nmsJava21Jar = project(":nms:java21").tasks.named<Jar>("jar")
        val nmsJava25Jar = project(":nms:java25").tasks.named<Jar>("jar")
        dependsOn(nmsJava21Jar, nmsJava25Jar)
        from(nmsJava21Jar.flatMap { it.archiveFile }.map { zipTree(it) }) {
            exclude("META-INF/**")
        }
        from(nmsJava25Jar.flatMap { it.archiveFile }.map { zipTree(it) }) {
            exclude("META-INF/**")
        }

        archiveClassifier = null
        oraxenLibs.bundles.libraries.shade.get().forEach {
            val plugin = it;
            val group = it.group!!
                .replace("jeff-media", "jeff_media") // they use a different package than the group...
            val parts = group
                .split(".")
            var relocated = parts[parts.size - 1]
            if (parts.size > 2) {
                relocated = parts[parts.size - 2] + "." + relocated
            }
            logger.lifecycle("Relocating ${group} to io.th0rgal.oraxen.shaded." + relocated)
            relocate(group, "io.th0rgal.oraxen.shaded." + relocated) {
                exclude("io.th0rgal.oraxen.**")
            }
        }


        manifest {
            attributes(
                mapOf(
                    "Built-By" to System.getProperty("user.name"),
                    "Version" to pluginVersion,
                    "Build-Timestamp" to SimpleDateFormat("yyyy-MM-dd' 'HH:mm:ss.SSSZ").format(Date.from(Instant.now())),
                    "Created-By" to "Gradle ${gradle.gradleVersion}",
                    "Build-Jdk" to "${System.getProperty("java.version")} ${System.getProperty("java.vendor")} ${
                        System.getProperty(
                            "java.vm.version"
                        )
                    }",
                    "Build-OS" to "${System.getProperty("os.name")} ${System.getProperty("os.arch")} ${
                        System.getProperty(
                            "os.version"
                        )
                    }",
                    "Compiled" to (project.findProperty("oraxen_compiled")?.toString() ?: "true").toBoolean(),
                    // Tell Paper not to remap this plugin - modern NMS modules use Mojang mappings
                    "paperweight-mappings-namespace" to "mojang"
                )
            )
        }
        archiveFileName.set("oraxen-${pluginVersion}.jar")
        archiveClassifier.set("")
    }

    build.get().dependsOn(shadowJar)
}

paper {
    load = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.PluginLoadOrder.POSTWORLD
    main = "io.th0rgal.oraxen.OraxenPlugin"
    bootstrapper = "io.th0rgal.oraxen.OraxenPluginBootstrap"
    loader = "io.th0rgal.oraxen.OraxenPluginLoader"
    version = pluginVersion
    name = "Oraxen"
    apiVersion = "1.20"
    foliaSupported = true
    authors = listOf("th0rgal", "https://github.com/oraxen/oraxen/blob/master/CONTRIBUTORS.md")
    // Optional plugins Oraxen hooks into. They must load before Oraxen and join its
    // classpath, since Paper plugins use isolated classloaders and can only access
    // classes of plugins declared here.
    val optionalHooks = listOf(
        "packetevents",
        "LightAPI", "PlaceholderAPI", "MythicMobs", "MMOItems", "MythicCrucible",
        "CrateReloaded", "ItemBridge", "WorldEdit", "FastAsyncWorldEdit", "WorldGuard", "Towny",
        "Factions", "Lands", "PlotSquared", "NBTAPI", "ModelEngine", "ViaVersion", "ViaBackwards",
        "HuskClaims", "HuskTowns", "BentoBox", "Skript",
        "ExecutableItems", "SCore", "BlockLocker",
        // Remaining protection plugins detected reflectively by the shaded AntiGriefLib
        // (net.momirealms:antigrieflib). Without a declared dependency their classes are
        // invisible to Oraxen's isolated Paper-plugin classloader, so the hook is silently
        // skipped and protection checks default to "allowed". Keep in sync with the
        // library's support matrix when bumping its version.
        "GriefPrevention", "GriefDefender", "Residence", "Kingdoms", "SuperiorSkyblock2",
        "RedProtect", "PreciousStones", "Dominion", "CrashClaim", "IridiumSkyblock",
        "FabledSkyBlock", "Landlord", "uSkyBlock", "XClaim", "UltimateClaims",
        "UltimateClans", "NoBuildPlus"
    )
    serverDependencies {
        optionalHooks.forEach { hook ->
            register(hook) {
                required = false
                load = net.minecrell.pluginyml.paper.PaperPluginDescription.RelativeLoadOrder.BEFORE
                joinClasspath = true
            }
        }
        // eco soft-depends on Oraxen, so forcing EcoItems (which depends on eco) to load
        // first creates a load-order cycle. Oraxen reloads EcoItems-based items once
        // EcoItems has registered them instead (see WrappedEcoItem).
        register("EcoItems") {
            required = false
            load = net.minecrell.pluginyml.paper.PaperPluginDescription.RelativeLoadOrder.OMIT
            joinClasspath = true
        }
        // Equivalent of the old plugin.yml loadbefore entry
        register("Realistic_World") {
            required = false
            load = net.minecrell.pluginyml.paper.PaperPluginDescription.RelativeLoadOrder.AFTER
            joinClasspath = false
        }
    }
    permissions.create("oraxen.command") {
        description = "Allows the player to use the /oraxen command"
        default = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.Permission.Default.TRUE
    }
    permissions.create("oraxen.protection.bypass") {
        description = "Bypasses protection-plugin checks performed by Oraxen"
        default = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.Permission.Default.FALSE
    }
    permissions.create("oraxen.command.convert") {
        description = "Allows converting offline plugin setups"
        default = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.Permission.Default.OP
    }
    permissions.create("oraxen.introduction") {
        description = "Allows the player to receive Oraxen's first-run introduction guide"
        default = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.Permission.Default.OP
    }
    permissions.create("oraxen.update.notify") {
        description = "Allows the player to receive Oraxen update notifications on join"
        default = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.Permission.Default.OP
    }
    // Keep Oraxen's classes visible to legacy Bukkit plugins and other add-ons
    // that hook into its API (io.th0rgal.oraxen.api.*) via the global classloader group
    hasOpenClassloader = true
    generateLibrariesJson = true
}


// Headless pack generation task
// Usage: ./gradlew generatePack -PmcVersion=1.21.4 [-PserverType=paper] [-PoutputDir=./build/pack] [-PconfigDir=./my-configs]
tasks.register<Exec>("generatePack") {
    group = "pack"
    description = "Generate resource pack using headless server mode. Use -PmcVersion=X.XX.X to specify version."
    dependsOn("shadowJar")

    val mcVersion = project.findProperty("mcVersion")?.toString() ?: ""
    val serverType = project.findProperty("serverType")?.toString() ?: "paper"
    val outputDir = project.findProperty("outputDir")?.toString() ?: "${project.layout.buildDirectory.get()}/pack"
    val configDir = project.findProperty("configDir")?.toString() ?: ""
    val timeout = project.findProperty("packTimeout")?.toString() ?: "300"
    val verbose = project.findProperty("verbose")?.toString()?.toBoolean() ?: false
    val keepServer = project.findProperty("keepServer")?.toString()?.toBoolean() ?: false

    val scriptPath = "${project.projectDir}/scripts/headless-pack-gen.sh"
    val jarPath = "${project.layout.buildDirectory.get()}/libs/oraxen-${pluginVersion}.jar"

    executable = "bash"
    val args = mutableListOf(
        scriptPath,
        "--version", mcVersion,
        "--server", serverType,
        "--output", outputDir,
        "--oraxen-jar", jarPath,
        "--timeout", timeout
    )

    if (configDir.isNotEmpty()) {
        args.addAll(listOf("--config-dir", configDir))
    }
    if (verbose) {
        args.add("--verbose")
    }
    if (keepServer) {
        args.add("--keep-server")
    }

    setArgs(args)

    doFirst {
        if (mcVersion.isEmpty()) {
            throw GradleException("Minecraft version is required. Use -PmcVersion=X.XX.X (e.g., -PmcVersion=1.21.4)")
        }
        println("Generating resource pack for $serverType $mcVersion...")
    }
}

publishing {
    val publishData = PublishData(project)
    publications {
        create<MavenPublication>("maven") {
            groupId = rootProject.group.toString()
            artifactId = rootProject.name
            version = publishData.getVersion()

            from(components["java"])
            //artifact(tasks.shadowJar.get().apply { archiveClassifier.set("") })
        }
    }

    repositories {
        maven {
            authentication {
                credentials(PasswordCredentials::class) {
                    username =
                        System.getenv("MAVEN_USERNAME") ?: project.findProperty("oraxenUsername") as? String ?: ""
                    password =
                        System.getenv("MAVEN_PASSWORD") ?: project.findProperty("oraxenPassword") as? String ?: ""
                }
                authentication {
                    create<BasicAuthentication>("basic")
                }
            }

            url = uri(publishData.getRepository())
            name = "oraxen"
        }
    }
}

class PublishData(private val project: Project) {
    private var type: Type = getReleaseType()
    private var hashLength: Int = 7

    private fun getReleaseType(): Type {
        val ref = System.getenv("GITHUB_REF") ?: ""
        val branch = getCheckedOutBranch()
        println("Branch: $branch")
        return when {
            ref.startsWith("refs/tags/") -> Type.RELEASE
            branch.contentEquals("master") -> Type.RELEASE
            branch.contentEquals("develop") -> Type.SNAPSHOT
            else -> Type.DEV
        }
    }

    private fun getCheckedOutGitCommitHash(): String =
        System.getenv("GITHUB_SHA")?.substring(0, hashLength) ?: "local"

    private fun getCheckedOutBranch(): String =
        System.getenv("GITHUB_REF")?.replace("refs/heads/", "")
            ?: grgitService.service.get().grgit.branch.current().name

    fun getVersion(): String = getVersion(false)

    fun getVersion(appendCommit: Boolean): String =
        type.append(getVersionString(), appendCommit, getCheckedOutGitCommitHash())

    fun getVersionString(): String =
        (rootProject.version as String).removeSuffix("-SNAPSHOT").removeSuffix("-DEV")

    fun getRepository(): String = type.repo

    enum class Type(private val append: String, val repo: String, private val addCommit: Boolean) {
        RELEASE("", "https://repo.oraxen.com/releases/", false),
        DEV("-DEV", "https://repo.oraxen.com/development/", true),
        SNAPSHOT("-SNAPSHOT", "https://repo.oraxen.com/snapshots/", true);

        fun append(name: String, appendCommit: Boolean, commitHash: String): String =
            name.plus(append).plus(if (appendCommit && addCommit) "-".plus(commitHash) else "")
    }
}
