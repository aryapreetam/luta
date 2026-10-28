package io.github.aryapreetam.luta.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import javax.inject.Inject

abstract class WasmJsViteDistributionTask @Inject constructor(
    private val execOperations: ExecOperations
) : DefaultTask() {

    @get:Internal
    abstract val outputDirectory: DirectoryProperty

    @get:Internal
    abstract val resourcesDirectory: DirectoryProperty

    @get:Internal
    abstract val viteWorkingDir: DirectoryProperty

    @get:Internal
    abstract val projectRootDir: DirectoryProperty

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Internal
    abstract val entryModuleName: Property<String>

    @get:OutputDirectory
    abstract val distributionDirectory: DirectoryProperty

    @get:Input
    abstract val viteVersion: Property<String>

    @TaskAction
    fun run() {
        val outDir = outputDirectory.get().asFile
        val workingDir = viteWorkingDir.get().asFile
        val distDir = distributionDirectory.get().asFile
        workingDir.mkdirs()
        distDir.mkdirs()

        val entryFile = resolveEntryFile(outDir)
            ?: throw IllegalStateException(
                "Could not find compiled production entry module in ${outDir.absolutePath}. Ensure compileProductionExecutableKotlinWasmJs runs first."
            )

        val indexHtml = workingDir.resolve("index.html")
        val resDir = if (resourcesDirectory.isPresent && resourcesDirectory.get().asFile.exists()) {
            resourcesDirectory.get().asFile
        } else {
            null
        }
        ViteConfigGenerator.generateIndexHtml(
            outputHtmlFile = indexHtml,
            resourcesDir = resDir,
            entryFile = entryFile,
            projectName = project.name
        )

        val configFile = workingDir.resolve("vite.build.config.mjs")
        ViteConfigGenerator.generateBuildConfig(
            outputConfigFile = configFile,
            projectRootDir = projectRootDir.get().asFile,
            rootDir = rootDir.get().asFile,
            outputDir = outDir,
            distDir = distDir
        )

        logger.lifecycle("[luta] Bundling production distribution for ${project.name} via Vite 8 + Rolldown...")
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val npxExecutable = if (isWindows) "npx.cmd" else "npx"
        val version = viteVersion.get()

        execOperations.exec {
            workingDir(workingDir)
            commandLine(
                npxExecutable,
                "--yes",
                "vite@$version",
                "build",
                "--config",
                configFile.absolutePath
            )
        }

        logger.lifecycle("[luta] Production distribution generated at ${distDir.absolutePath}")
    }

    private fun resolveEntryFile(outDir: File): File? {
        val preferredName = if (entryModuleName.isPresent && entryModuleName.get().isNotBlank()) {
            entryModuleName.get()
        } else null

        if (preferredName != null) {
            val preferredMjs = outDir.resolve("$preferredName.mjs")
            if (preferredMjs.exists()) return preferredMjs
            val preferredJs = outDir.resolve("$preferredName.js")
            if (preferredJs.exists()) return preferredJs
        }

        val projectFiles = outDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".mjs") || file.name.endsWith(".js")) &&
                !file.name.endsWith(".import-object.mjs") &&
                !file.name.endsWith(".js-builtins.mjs") &&
                (file.name.contains(project.name) || (preferredName != null && file.name.contains(preferredName)))
        } ?: emptyArray()

        if (projectFiles.isNotEmpty()) {
            val withMain = projectFiles.firstOrNull { file ->
                try {
                    file.readText().contains("mainWrapper")
                } catch (_: Exception) {
                    false
                }
            }
            if (withMain != null) return withMain
            return projectFiles.first()
        }

        val allJsFiles = outDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".mjs") || file.name.endsWith(".js")) &&
                !file.name.endsWith(".import-object.mjs") &&
                !file.name.endsWith(".js-builtins.mjs")
        } ?: emptyArray()

        return allJsFiles.firstOrNull { file ->
            try {
                file.readText().contains("mainWrapper")
            } catch (_: Exception) {
                false
            }
        } ?: allJsFiles.firstOrNull { file ->
            !file.name.startsWith("kotlin-") &&
                !file.name.startsWith("compose-") &&
                !file.name.startsWith("androidx-") &&
                !file.name.startsWith("kotlinx-")
        } ?: allJsFiles.firstOrNull()
    }
}
