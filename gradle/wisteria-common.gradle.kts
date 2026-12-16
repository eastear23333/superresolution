import java.util.Properties
import org.gradle.language.jvm.tasks.ProcessResources
import utils.srVersionConfig

plugins {
    `java-library`
}

val config = srVersionConfig
val wisteriaSource = gradle.extensions.extraProperties["wisteriaSourceDir"] as File
val metadata = Properties().apply {
    wisteriaSource.resolve("gradle.properties").inputStream().use(::load)
}
extra["wisteriaMetadata"] = metadata

group = metadata.getProperty("group")
version = "${metadata.getProperty("mod_version")}+${config.common.minecraftVersion}"
java.toolchain.languageVersion.set(JavaLanguageVersion.of(config.common.javaVersion))

val minecraftVersionParts = config.common.minecraftVersion.split('.')
val usesSdl = minecraftVersionParts.first().toInt() > 26 ||
    (minecraftVersionParts.first() == "26" && minecraftVersionParts.getOrNull(1)?.toIntOrNull()?.let { it >= 3 } == true)
sourceSets.named("main") {
    java.srcDir(if (usesSdl) "src/sdl/java" else "src/glfw/java")
    // Old standalone builds left ignored copies here. Package only the selected SDK.
    resources.exclude("streamline/**")
}

// Match the loader-independent Minecraft compile environment used by SR common.
if (config.common.minecraftVersion == "1.20.1") {
    apply(plugin = "net.neoforged.moddev.legacyforge")
    extensions.getByType<net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeExtension>().apply {
        setMcpVersion(config.common.minecraftVersion)
        config.common.parchmentVersion?.split(":", limit = 2)?.let { (mc, mappings) ->
            parchment.minecraftVersion.set(mc)
            parchment.mappingsVersion.set(mappings)
        }
    }
} else {
    apply(plugin = "net.neoforged.moddev")
    extensions.getByType<net.neoforged.moddevgradle.dsl.NeoForgeExtension>().apply {
        @Suppress("UNCHECKED_CAST")
        val neoFormVersion = config.common.neoFormVersion
            ?: (rootProject.extra["getCurrentNeoFormVersion"] as () -> String)()
        config.common.parchmentVersion?.split(":", limit = 2)?.let { (mc, mappings) ->
            parchment.minecraftVersion.set(mc)
            parchment.mappingsVersion.set(mappings)
        }
        setNeoFormVersion(neoFormVersion)
    }
}

dependencies {
    compileOnly(project(path = ":common", configuration = "srCommonClasses"))
    compileOnly("org.lwjgl:lwjgl-vulkan:${config.common.lwjglVersion}") { isTransitive = false }
    compileOnly("net.neoforged:bus:8.0.5")
    testImplementation("junit:junit:4.13.2")
    testAnnotationProcessor("systems.manifold:manifold-preprocessor:${rootProject.property("manifold_version")}")
}
configurations.testImplementation {
    extendsFrom(configurations.compileOnly.get())
}

val streamlineLibraryNames = listOf(
    "NvLowLatencyVk.dll", "nvngx_dlssg.dll", "sl.common.dll", "sl.dlss_g.dll",
    "sl.interposer.dll", "sl.pcl.dll", "sl.reflex.dll",
)
val streamlineVersion = providers.gradleProperty("streamline_version").orElse("2.14.16")
val streamlineUseDev = providers.gradleProperty("streamline_use_dev").orElse("false").map { it.toBooleanStrict() }
val streamlineSdk = wisteriaSource.resolve("thirdparty/streamline_sdk")
val downloadStreamlineSdk = tasks.register<Exec>("downloadStreamlineSdk") {
    description = "Downloads the Streamline SDK from GitHub Releases."
    val script = wisteriaSource.resolve("script/download_streamline.py")
    inputs.file(script)
    inputs.property("version", streamlineVersion)
    outputs.dir(streamlineSdk)
    workingDir(rootProject.projectDir)
    commandLine(
        providers.gradleProperty("python_executable").orElse(
            if (System.getProperty("os.name").startsWith("Windows")) "py" else "python3"
        ).get(),
        "-I", script.absolutePath,
        "--version", streamlineVersion.get(),
        "--output", streamlineSdk.absolutePath,
    )
}
val suppliedStreamline = providers.gradleProperty("streamline_bin_dir").map { rootProject.file(it) }
val streamlineLibraries = streamlineUseDev.map { useDev ->
    val dir = suppliedStreamline.orNull ?: streamlineSdk.resolve(if (useDev) "bin/x64/development" else "bin/x64")
    streamlineLibraryNames.map(dir::resolve)
}
val streamlineOutput = layout.buildDirectory.dir("generated/streamline")
val syncStreamlineLibraries = tasks.register("syncStreamlineLibraries") {
    description = "Copies the Streamline runtime for Wisteria."
    if (!suppliedStreamline.isPresent) dependsOn(downloadStreamlineSdk)
    inputs.property("useDev", streamlineUseDev)
    inputs.files(streamlineLibraries).withPathSensitivity(PathSensitivity.NAME_ONLY)
    outputs.dir(streamlineOutput)
    doLast {
        val sources = streamlineLibraries.get()
        val missing = sources.filterNot { it.isFile }
        if (missing.isNotEmpty()) {
            throw GradleException("The downloaded Streamline SDK is incomplete. Missing: ${missing.joinToString()}")
        }
        val dir = streamlineOutput.get().asFile
        dir.mkdirs()
        sources.forEach { it.copyTo(dir.resolve(it.name), overwrite = true) }
        dir.resolve("index.txt").writeText(sources.joinToString("\n", postfix = "\n") { "${it.name} ${it.length()}" })
    }
}

val xeSSSource = wisteriaSource.resolve(
    "common/src/main/java/org/ireallywanttosleep/wisteria/backend/XeSSFrameGenerationBackend.java"
)
val xeSSDll = providers.gradleProperty("xess_fg_dll")
tasks.named<ProcessResources>("processResources") {
    from(syncStreamlineLibraries) { into("streamline") }
    if (xeSSSource.isFile && !xeSSDll.isPresent) {
        doFirst {
            throw GradleException("The selected Wisteria source includes XeSS. Supply -Pxess_fg_dll=<path to libxess_fg_vulkan.dll>.")
        }
    }
    xeSSDll.orNull?.let {
        val dll = rootProject.file(it)
        require(dll.isFile) { "XeSS FG DLL not found: $dll" }
        from(dll) {
            into("xess")
            rename { "libxess_fg_vulkan.dll" }
        }
    }
}
