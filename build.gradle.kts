plugins {
    id("zenithproxy.plugin.dev") version "1.2.0"
}

group = property("maven_group") as String
version = property("plugin_version") as String
val mc = property("mc") as String
val pluginId = property("plugin_id") as String

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

zenithProxyPlugin {
    // Generates a BuildConstants.java file to the project's group java package
    // Allows you to pass in data from gradle into the plugin's classes
    buildConstants {
        // map of Java field name to String value
        fields = mapOf(
            "VERSION" to project.version.toString(),
            "MC_VERSION" to mc,
            "PLUGIN_ID" to pluginId,
            "MAVEN_GROUP" to project.group.toString(),
        )
    }
    // the minimum supported java version for users of your plugin
    javaReleaseVersion = JavaLanguageVersion.of(21)
    // set to false if developing against a zenith version before 3.7.0
    runTaskMixinLauncher = true
}

repositories {
    mavenCentral()
    /** uncomment to use ZenithProxy pre-release snapshots **/
//    maven("https://maven.2b2t.vc/snapshots") {
//        description = "ZenithProxy Prereleases"
//    }
    maven("https://maven.2b2t.vc/releases") {
        description = "ZenithProxy Releases"
    }
    maven("https://maven.2b2t.vc/remote") {
        description = "Dependencies used by ZenithProxy"
    }
}

// ZenithProxy asks for a snapshot of this one, which can change. This is the one from 2026-12-01.
configurations.all { resolutionStrategy.force("com.github.rfresh2:velocity-native:4.3.2-20261201.222454-1") }

dependencies {
    zenithProxy("com.zenith:ZenithProxy:${property("zenith")}+$mc")

    /** to include dependencies into your plugin jar **/
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The same code always gives the same jar
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
// The plugin for the build writes the time into it, as the last thing
afterEvaluate { tasks.withType<Jar>().configureEach { manifest.attributes.remove("Date") } }

tasks {
    test {
        useJUnitPlatform()
        maxHeapSize = "1g"
        // -Pforks=<n>: how many run at the same time, each with its own memory
        maxParallelForks = (findProperty("forks") as String?)?.toInt() ?: 1
        // -Pmany=<n>: how many times as much the tests with made-up worlds do
        systemProperty("many", findProperty("many") ?: "1")
        // -Parrivals=<folder>: portals saved from a server
        findProperty("arrivals")?.let { systemProperty("arrivals", it) }
        // -Pseas=<folder>: caves below real seas
        findProperty("seas")?.let { systemProperty("seas", it) }
    }
    shadowJar {
        /**
         * relocate shaded dependencies to avoid conflicts with other plugins
         * transitive dependencies should also be relocated or removed (with exclude)
         * build and examine your plugin jar contents to check
         * https://gradleup.com/shadow/configuration/relocation/
         */
//        val basePackage = "${project.group}.shadow"
//        relocate("com.github.benmanes.caffeine", "$basePackage.caffeine")

        /**
         * remove unneeded transitive dependencies
         * https://gradleup.com/shadow/configuration/dependencies/#filtering-dependencies
         */
//        dependencies {
//            exclude(dependency(":error_prone_annotations:.*"))
//            exclude(dependency(":jspecify:.*"))
//        }
    }
}

// Brings a map from Xaero's World Map into the bot's map. It runs by itself and isn't part of the plugin.
val importer = sourceSets.create("importer") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
}

dependencies {
    "importerImplementation"("org.xerial:sqlite-jdbc:3.47.1.0")
    testImplementation(importer.output)
    testImplementation("org.xerial:sqlite-jdbc:3.47.1.0")
}

tasks {
    named<JavaCompile>("compileImporterJava") { options.release = 21 }
    register<JavaExec>("importXaero") {
        description = "Makes map tiles from a Xaero map: -Pfrom=<Multiplayer_... folder> -Pinto=<folder> -Pthreads=<number>"
        classpath = importer.runtimeClasspath
        mainClass = "dev.chxis.zenithpilot.world.XaeroImport"
        maxHeapSize = "512m"
        args(listOf("from", "into", "threads").mapNotNull { findProperty(it) })
    }
    register<JavaExec>("importPortals") {
        description = "Adds the nether portals XaeroPlus knows to a file: -Pfrom=<Multiplayer_... folder> -Pinto=<portals.txt>"
        classpath = importer.runtimeClasspath
        mainClass = "dev.chxis.zenithpilot.world.PortalImport"
        args(listOf("from", "into").mapNotNull { findProperty(it) })
    }
    register<JavaExec>("itemPack") {
        description = "Makes the pictures for the website's inventory: -Pgame=<minecraft-...-client.jar> -Pinto=<item-pack.zip>"
        classpath = importer.runtimeClasspath
        mainClass = "dev.chxis.zenithpilot.items.ItemPackMaker"
        maxHeapSize = "512m"
        args(listOf("game", "into").mapNotNull { findProperty(it) })
    }
    register<Jar>("mergeJar") {
        description = "The tool that puts the tiles into an account's map, for the machine where the proxy runs"
        archiveFileName = "zenith-pilot-map-merge.jar"
        manifest { attributes("Main-Class" to "dev.chxis.zenithpilot.world.MapMerge") }
        from(importer.output) { include("**/MapMerge*", "**/MapFolder*") }
        from(sourceSets.main.get().output) { include("**/world/Tile.class", "**/world/Tile$*", "**/MapColors*", "**/SafeFile*", "**/PortalFile*", "**/follow/Rim*") }
    }
}
