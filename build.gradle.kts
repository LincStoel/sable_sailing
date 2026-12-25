plugins {
    id("java-library")
    id("net.neoforged.moddev") version "2.0.148"
}

version = property("mod_version") as String
group = property("mod_group_id") as String

base {
    archivesName = property("mod_id") as String
}

java.toolchain.languageVersion = JavaLanguageVersion.of(21)

// The GameTests. Every dev run loads them as part of the mod; the released jar is built from main alone.
val dev: SourceSet = sourceSets.create("dev")

neoForge {
    enable {
        version = property("neo_version") as String
        // Run the original Minecraft classes instead of recompiled sources: recompiling renumbers
        // lambdas, which breaks other mods' mixins in dev runs.
        isDisableRecompilation = true
    }

    parchment {
        mappingsVersion = property("parchment_mappings_version") as String
        minecraftVersion = property("parchment_minecraft_version") as String
    }

    addModdingDependenciesTo(dev)
    addModdingDependenciesTo(sourceSets.test.get())

    mods {
        register(property("mod_id") as String) {
            sourceSet(sourceSets.main.get())
            sourceSet(dev)
        }
    }

    runs {
        register("client") {
            client()
            gameDirectory = layout.projectDirectory.dir("run")
        }
        register("server") {
            server()
            gameDirectory = layout.projectDirectory.dir("run-server")
            programArgument("--nogui")
        }
        // Plays the game by itself to look at what the GameTests can't: see ClientHarness in src/dev.
        register("clientHarness") {
            client()
            gameDirectory = layout.projectDirectory.dir("run-harness")
            systemProperty("sable_sailing.harness", "true")
            // statue, ponder-schematics or ponder: see ClientHarness.
            systemProperty("sable_sailing.harness.suite", providers.gradleProperty("harnessSuite").getOrElse("statue"))
            // The same size every time, so that screenshots can be compared.
            programArguments.addAll("--width", "1280", "--height", "720")
        }
        // The client harness's Ponder suite: a picture of every keyframe of every Ponder scene, compared with the
        // approved ones in src/dev/ponder-pictures. See PonderHarness and PictureReview in src/dev.
        register("ponderReview") {
            client()
            gameDirectory = layout.projectDirectory.dir("run-harness")
            systemProperty("sable_sailing.harness", "true")
            systemProperty("sable_sailing.harness.suite", "ponder")
            programArguments.addAll("--width", "1280", "--height", "720")
        }
        // Runs every GameTest, then exits with the number that failed.
        register("gameTestServer") {
            type = "gameTestServer"
            gameDirectory = layout.projectDirectory.dir("run-gametest")
            systemProperty("neoforge.enabledGameTestNamespaces", property("mod_id") as String)
        }
        configureEach {
            systemProperty("forge.logging.markers", "REGISTRIES")
            logLevel = org.slf4j.event.Level.DEBUG
        }
    }
}

repositories {
    mavenCentral()
    // Mods published on Modrinth, as maven.modrinth:<project slug>:<version number>.
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
        filter { includeGroup("maven.modrinth") }
    }
}

fun modrinth(project: String, versionProperty: String) = "maven.modrinth:$project:${property(versionProperty)}"

// Sable and Create, compiled against, and loaded at runtime from the run folders' mods/ (see the copy tasks below), so
// their jar-in-jar dependencies (Veil, Sable Companion, Rapier, Flywheel, Ponder, Registrate) resolve exactly as they
// do in a real instance.
val sableMod: Configuration by configurations.creating
val createMod: Configuration by configurations.creating
// Create Aeronautics is only run, never compiled against: it brings the Physics Assembler and honey glue.
val aeronauticsMod: Configuration by configurations.creating
// Starcatcher is compiled against, for the mixins that tow its bobbers, and run in the client and server along with the
// mods it needs.
val starcatcherMod: Configuration by configurations.creating
val starcatcherLibs: Configuration by configurations.creating
// Sodium, Iris and Colorwheel go into the client alone, along with BSL to look at things under. `-Pshaders=false` runs
// it without them, as Sable draws ships and hides water differently then.
val shaderMods: Configuration by configurations.creating
val shaderPack: Configuration by configurations.creating
val shaders = providers.gradleProperty("shaders").getOrElse("true").toBoolean()
// The client harness goes without them unless `-PharnessShaders=true`, so that what it draws is vanilla's.
val harnessShaders = providers.gradleProperty("harnessShaders").getOrElse("false").toBoolean()

configurations.compileOnly {
    extendsFrom(sableMod, createMod, starcatcherMod)
}
configurations.named(dev.compileOnlyConfigurationName) { extendsFrom(configurations.compileOnly.get()) }

dependencies {
    sableMod(modrinth("sable", "sable_version")) { isTransitive = false }
    createMod(modrinth("create", "create_version")) { isTransitive = false }
    aeronauticsMod(modrinth("create-aeronautics", "aeronautics_version")) { isTransitive = false }
    starcatcherMod(modrinth("starcatcher", "starcatcher_version")) { isTransitive = false }
    starcatcherLibs(modrinth("libtooltips", "libtooltips_version")) { isTransitive = false }
    starcatcherLibs(modrinth("wds-selling-bin", "selling_bin_version")) { isTransitive = false }
    starcatcherLibs(modrinth("fancytabsections", "fancytabsections_version")) { isTransitive = false }
    shaderMods(modrinth("sodium", "sodium_version")) { isTransitive = false }
    shaderMods(modrinth("iris", "iris_version")) { isTransitive = false }
    shaderMods(modrinth("colorwheel", "colorwheel_version")) { isTransitive = false }
    shaderPack(modrinth("bsl-shaders", "bsl_version") + "@zip") { isTransitive = false }
    // Classes that Sable's and Create's own extend or name in their signatures. They are jar-in-jars, so they are taken
    // out of the mods' jars for compiling.
    compileOnly(files(sableMod.files.map { jar ->
        zipTree(jar).matching { include("META-INF/jarjar/sable-companion-*.jar", "META-INF/jarjar/veil-*.jar") }
    }))
    compileOnly(files(createMod.files.map { jar ->
        zipTree(jar).matching {
            include("META-INF/jarjar/ponder-*.jar", "META-INF/jarjar/flywheel-*.jar", "META-INF/jarjar/Registrate-*.jar")
        }
    }))
    // To hide the sea from hulls when Sodium draws it, with or without a shader pack. Sodium's own jar is only a wrapper
    // around the one with its classes.
    compileOnly(files(shaderMods.files.filter { it.name.startsWith("sodium") }.map { jar ->
        zipTree(jar).matching { include("META-INF/jarjar/net.caffeinemc.sodium-*.jar") }
    }))
    compileOnly(files(shaderMods.files.filter { it.name.startsWith("iris") }))
    "devImplementation"(sourceSets.main.get().output)
    testImplementation(dev.output)

    testImplementation(platform("org.junit:junit-bom:6.0.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

// Pick it in Iris's own settings, which are left alone.
val copyShaderPack = tasks.register<Copy>("copyShaderPack") {
    group = "mod development"
    description = "Copies BSL into run/shaderpacks."
    from(shaderPack) { rename { "BSL.zip" } }
    into(layout.projectDirectory.dir("run/shaderpacks"))
}
val removeShaderMods = tasks.register<Delete>("removeShaderMods") {
    group = "mod development"
    description = "Takes Sodium, Iris and Colorwheel back out of run/mods."
    delete(listOf("sodium", "iris", "colorwheel").map { layout.projectDirectory.file("run/mods/$it.jar") })
}

// Adds the dev mods to the run's mods folder before each run. A copy rather than a sync, so other mods dropped in by
// hand for play-testing are left alone. They go by fixed names, so a version bump replaces the old jar.
val removeHarnessShaderMods = tasks.register<Delete>("removeHarnessShaderMods") {
    group = "mod development"
    description = "Takes Sodium, Iris and Colorwheel back out of run-harness/mods."
    delete(listOf("sodium", "iris", "colorwheel").map { layout.projectDirectory.file("run-harness/mods/$it.jar") })
}

for ((run, dir) in listOf("Client" to "run", "Server" to "run-server", "GameTestServer" to "run-gametest",
        "ClientHarness" to "run-harness", "PonderReview" to "run-harness")) {
    val copy = tasks.register<Copy>("copy${run}DevMods") {
        group = "mod development"
        description = "Copies Sable, Create and Create Aeronautics into $dir/mods."
        from(sableMod) { rename { "sable.jar" } }
        from(createMod) { rename { "create.jar" } }
        from(aeronauticsMod) { rename { "create-aeronautics.jar" } }
        into(layout.projectDirectory.dir("$dir/mods"))
        if (run == "Client" || run == "Server") {
            from(starcatcherMod) { rename { "starcatcher.jar" } }
            from(starcatcherLibs) { rename("(libtooltips|wds-selling-bin|fancytabsections)-.*", "$1.jar") }
        }
        if (run == "Client") {
            if (shaders) {
                from(shaderMods) { rename("(sodium|iris|colorwheel)-.*", "$1.jar") }
                dependsOn(copyShaderPack)
            } else {
                dependsOn(removeShaderMods)
            }
        }
        if (dir == "run-harness") {
            if (harnessShaders) {
                from(shaderMods) { rename("(sodium|iris|colorwheel)-.*", "$1.jar") }
            } else {
                dependsOn(removeHarnessShaderMods)
            }
        }
    }
    // The prepare task rather than the run task, so runs started from the IDE get it too.
    tasks.matching { it.name == "prepare${run}Run" }.configureEach {
        dependsOn(copy)
    }
}

// The GameTests always run in the same place, so ships and blocks saved by the last run would get in their way.
val clearTestWorld = tasks.register<Delete>("clearGameTestWorld") {
    group = "mod development"
    description = "Deletes the world the GameTests last ran in."
    delete(layout.projectDirectory.dir("run-gametest/world"))
}
tasks.matching { it.name == "prepareGameTestServerRun" }.configureEach {
    dependsOn(clearTestWorld)
}

// The client harness starts from a new world each time, with settings that let it run unattended: no first-launch
// screens, no pausing when another window is in front, no sound, and the GUI scale its screenshots expect.
val harnessDir = layout.projectDirectory.dir("run-harness")
val prepareHarness = tasks.register("prepareClientHarness") {
    group = "mod development"
    description = "Clears the client harness's last world, screenshots and results, and sets its options."
    val dir = harnessDir.asFile
    doLast {
        listOf("saves", "screenshots", "harness", "ponder-review").forEach { dir.resolve(it).deleteRecursively() }
        dir.mkdirs()
        dir.resolve("options.txt").writeText(
            listOf(
                "onboardAccessibility:false", "pauseOnLostFocus:false", "guiScale:3", "renderDistance:8",
                "soundCategory_master:0.0", "narrator:0", "tutorialStep:none", "skipMultiplayerWarning:true",
                "joinedFirstServer:true", "fullscreen:false", "renderClouds:\"false\"",
            ).joinToString("\n", postfix = "\n")
        )
    }
}
tasks.matching { it.name == "prepareClientHarnessRun" || it.name == "preparePonderReviewRun" }.configureEach {
    dependsOn(prepareHarness)
}
// Fails the run if any of the harness's checks did, or it never finished.
tasks.matching { it.name == "runClientHarness" || it.name == "runPonderReview" }.configureEach {
    val results = harnessDir.file("harness/results.txt").asFile
    val review = harnessDir.file("ponder-review/index.html").asFile
    doLast {
        if (!results.exists()) {
            throw GradleException("The client harness wrote no results to $results")
        }
        val lines = results.readLines()
        lines.filter { !it.startsWith("SHOT") }.forEach { println(it) }
        val failed = lines.count { it.startsWith("FAIL") }
        if (failed > 0) {
            val pictures = lines.count { it.startsWith("FAIL picture ") }
            val look = if (pictures > 0) "\n$pictures pictures to look at in $review, then `./gradlew approvePonders`" else ""
            throw GradleException("$failed of the client harness's checks failed; see $results$look")
        }
    }
}

// Takes the pictures from the last Ponder review as the approved ones: the new and changed ones go in, and those of
// keyframes that are gone come out. Look at them in run-harness/ponder-review/index.html first.
tasks.register("approvePonders") {
    group = "verification"
    description = "Approves the new and changed pictures from the last Ponder review."
    val approve = harnessDir.dir("ponder-review/approve").asFile
    val results = harnessDir.file("harness/results.txt").asFile
    val approved = layout.projectDirectory.dir("src/dev/ponder-pictures").asFile
    doLast {
        if (!approve.isDirectory || !results.exists()) {
            throw GradleException("There is no Ponder review to approve: run `./gradlew runPonderReview` first")
        }
        // A run that broke before or while taking the pictures took too few, and would remove the rest.
        val broken = results.readLines().filter { it.startsWith("FAIL") && !it.startsWith("FAIL picture ") }
        if (broken.isNotEmpty()) {
            throw GradleException("The last Ponder review didn't run cleanly, so its pictures can't be trusted:\n" +
                    broken.joinToString("\n"))
        }
        val added = approve.walkTopDown().filter { it.isFile && it.extension == "png" }.toList()
        added.forEach { it.copyTo(approved.resolve(it.relativeTo(approve).path), overwrite = true) }
        val removed = approve.resolve("remove.txt").readLines().filter { it.isNotBlank() }
        removed.forEach { approved.resolve("$it.png").delete() }
        approved.walkBottomUp().filter { it.isDirectory && it != approved && it.list().isNullOrEmpty() }
            .forEach { it.delete() }
        println("Approved ${added.size} pictures and removed ${removed.size}")
    }
}

// Every test that runs the game: the GameTests on a server, then the Ponder review in a client.
tasks.register("gameTests") {
    group = "verification"
    description = "Runs the GameTests, then the Ponder review."
    dependsOn("runGameTestServer", "runPonderReview")
}
tasks.matching { it.name == "runPonderReview" }.configureEach {
    mustRunAfter("runGameTestServer")
}

val modMetadataProperties = listOf(
    "minecraft_version",
    "minecraft_version_range",
    "neo_version",
    "neo_version_range",
    "loader_version_range",
    "sable_version_range",
    "create_version_range",
    "aeronautics_version_range",
    "starcatcher_version_range",
    "mod_id",
    "mod_name",
    "mod_license",
    "mod_version",
    "mod_authors",
    "mod_homepage",
    "mod_issues",
    "mod_description",
).associateWith { project.property(it) as String }

val generateModMetadata by tasks.registering(ProcessResources::class) {
    val replaceProperties = modMetadataProperties
    inputs.properties(replaceProperties)
    expand(replaceProperties)
    from("src/main/templates")
    into("build/generated/sources/modMetadata")
}

sourceSets.main.get().resources.srcDir(generateModMetadata)
neoForge.ideSyncTask(generateModMetadata)

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.jar {
    from("LICENSE")
}
