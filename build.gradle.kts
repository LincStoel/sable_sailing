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

    mods {
        register(property("mod_id") as String) {
            sourceSet(sourceSets.main.get())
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

// Sable, compiled against, and loaded at runtime from the run folders' mods/ (see the copy tasks below), so its
// jar-in-jar dependencies (Veil, Sable Companion, Rapier) resolve exactly as they do in a real instance.
val sableMod: Configuration by configurations.creating

configurations.compileOnly {
    extendsFrom(sableMod)
}

dependencies {
    sableMod("maven.modrinth:sable:${property("sable_version")}") { isTransitive = false }
    // Sable's sub-level classes extend Sable Companion's, and its registries are Veil's. Both are jar-in-jars, so they
    // are taken out of Sable's jar for compiling.
    compileOnly(files(sableMod.files.map { jar ->
        zipTree(jar).matching { include("META-INF/jarjar/sable-companion-*.jar", "META-INF/jarjar/veil-*.jar") }
    }))

    testImplementation(platform("org.junit:junit-bom:6.0.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

// Adds Sable to the run's mods folder before each run. A copy rather than a sync, so other mods dropped in by hand for
// play-testing are left alone. It goes by a fixed name, so a version bump replaces the old jar.
for ((run, dir) in listOf("Client" to "run", "Server" to "run-server")) {
    val copy = tasks.register<Copy>("copy${run}DevMods") {
        group = "mod development"
        description = "Copies Sable into $dir/mods."
        from(sableMod) { rename { "sable.jar" } }
        into(layout.projectDirectory.dir("$dir/mods"))
    }
    // The prepare task rather than the run task, so runs started from the IDE get it too.
    tasks.matching { it.name == "prepare${run}Run" }.configureEach {
        dependsOn(copy)
    }
}

val modMetadataProperties = listOf(
    "minecraft_version",
    "minecraft_version_range",
    "neo_version",
    "neo_version_range",
    "loader_version_range",
    "sable_version_range",
    "mod_id",
    "mod_name",
    "mod_license",
    "mod_version",
    "mod_authors",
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
