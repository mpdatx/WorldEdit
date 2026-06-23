buildscript {
    repositories {
        maven {
            name = "MinecraftForge"
            url = uri("https://maven.minecraftforge.net/")
        }
        maven {
            name = "SpongePowered"
            url = uri("https://repo.spongepowered.org/repository/maven-releases/")
        }
        mavenCentral()
    }
    dependencies {
        classpath("net.minecraftforge.gradle:ForgeGradle:6.+") { isChanging = true }
        classpath("org.spongepowered:mixingradle:0.7.+")
    }
}

plugins {
    `java-library`
    id("buildlogic.common")
}

apply(plugin = "net.minecraftforge.gradle")
apply(plugin = "org.spongepowered.mixin")

val minecraftVersion = "1.20.1"
val nextMajorMinecraftVersion: String = minecraftVersion.split('.').let { (useless, major) ->
    "$useless.${major.toInt() + 1}"
}
val forgeVersion = "47.3.12"

// Forge 1.20.1 requires Java 17
java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

val apiClasspath: Configuration = configurations.create("apiClasspath") {
    isCanBeResolved = true
    extendsFrom(configurations.api.get())
}

repositories {
    val forgeMaven = maven {
        name = "Forge Maven"
        url = uri("https://maven.minecraftforge.net/")
        content {
            includeGroupByRegex("net\\.minecraftforge(|\\..*)$")
        }
    }
    remove(forgeMaven)
    addFirst(forgeMaven)
}

dependencies {
    api(project(":worldedit-core"))
    implementation(platform("org.apache.logging.log4j:log4j-bom:2.19.0") {
        because("Mojang provides Log4J")
    })

    "minecraft"("net.minecraftforge:forge:$minecraftVersion-$forgeVersion")
    "annotationProcessor"("org.spongepowered:mixin:0.8.5:processor")
}

@Suppress("UNCHECKED_CAST")
val forgeExtension = extensions.getByName("minecraft") as net.minecraftforge.gradle.userdev.UserDevExtension
forgeExtension.apply {
    mappings("official", minecraftVersion)
    accessTransformer(file("src/main/resources/META-INF/accesstransformer.cfg"))
    runs {
        val runConfig = Action<net.minecraftforge.gradle.common.util.RunConfig> {
            properties(mapOf(
                "forge.logging.markers" to "SCAN,REGISTRIES,REGISTRYDUMP",
                "forge.logging.console.level" to "debug"
            ))
            workingDirectory = project.file("run").canonicalPath
            source(sourceSets["main"])
            lazyToken("minecraft_classpath") {
                apiClasspath.resolve().joinToString(File.pathSeparator) { it.absolutePath }
            }
        }
        create("client", runConfig)
        create("server", runConfig)
    }
}

@Suppress("UNCHECKED_CAST")
val mixinExtension = extensions.getByName("mixin") as org.spongepowered.asm.gradle.plugins.MixinExtension
mixinExtension.apply {
    add(sourceSets["main"], "worldedit-forge.mixins.refmap.json")
    config("worldedit-forge.mixins.json")
}

afterEvaluate {
    tasks.withType<org.spongepowered.asm.gradle.plugins.MixinExtension.ConfigureReobfTask>().configureEach {
        dependsOn(tasks.compileJava)
    }
}

configure<BasePluginExtension> {
    archivesName.set("${archivesName.get()}-mc$minecraftVersion")
}

tasks.named<Copy>("processResources") {
    val properties = mapOf(
        "version" to project.version,
        "forgeVersion" to forgeVersion,
        "minecraftVersion" to minecraftVersion,
        "nextMajorMinecraftVersion" to nextMajorMinecraftVersion
    )
    properties.forEach { (key, value) ->
        inputs.property(key, value)
    }
    filesMatching("META-INF/mods.toml") {
        expand(properties)
    }
    from(project(":worldedit-core").tasks.named("processResources"))
}

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    dependencies {
        relocate("org.antlr.v4", "com.sk89q.worldedit.antlr4")
        include(dependency("org.antlr:antlr4-runtime"))
        include(dependency("org.mozilla:rhino-runtime"))
    }
    minimize {
        exclude(dependency("org.mozilla:rhino-runtime"))
    }
}
