package io.github.aryapreetam.luta.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import javax.inject.Inject

abstract class WasmJsViteRunTask @Inject constructor(
    private val execOperations: ExecOperations
) : DefaultTask() {

    @get:Internal
    abstract val outputDirectory: DirectoryProperty

    @get:Internal
    abstract val resourcesDirectory: DirectoryProperty

    @get:Internal
    abstract val processedResourcesDirectory: DirectoryProperty

    @get:Internal
    abstract val nodeModulesDirectory: DirectoryProperty

    @get:Internal
    abstract val viteWorkingDir: DirectoryProperty

    @get:Internal
    abstract val projectRootDir: DirectoryProperty

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Internal
    abstract val entryModuleName: Property<String>

    @get:Internal
    abstract val userViteConfigFile: RegularFileProperty

    @get:Input
    abstract val projectName: Property<String>

    @get:Input
    abstract val port: Property<Int>

    @get:Input
    abstract val viteVersion: Property<String>

    @TaskAction
    fun run() {
        val outDir = outputDirectory.get().asFile
        val workingDir = viteWorkingDir.get().asFile
        val moduleName = projectName.get()
        workingDir.mkdirs()

        val preferred = if (entryModuleName.isPresent) entryModuleName.get() else null
        val entryFile = EntryModuleResolver.resolve(outDir, preferred, moduleName)
            ?: throw IllegalStateException(
                "Could not find compiled entry module in ${outDir.absolutePath}. Ensure the project builds successfully before running."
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
            projectName = moduleName,
            enableHmr = false
        )

        val preferredPort = port.get()
        val allocatedPort = PortAllocator.allocate(preferredPort)
        if (allocatedPort != preferredPort) {
            logger.lifecycle("[luta] Preferred port $preferredPort is in use. Allocated port $allocatedPort for Vite dev server.")
        }

        val userConfig = if (userViteConfigFile.isPresent && userViteConfigFile.get().asFile.exists()) {
            userViteConfigFile.get().asFile
        } else {
            val rootConfigFile = projectRootDir.get().asFile.resolve("vite.config.mjs")
            if (rootConfigFile.exists()) rootConfigFile else null
        }

        val processedResDir = if (processedResourcesDirectory.isPresent && processedResourcesDirectory.get().asFile.exists()) {
            processedResourcesDirectory.get().asFile
        } else {
            null
        }
        val publicDir = ViteConfigGenerator.syncPublicDir(
            sourceDir = processedResDir ?: resDir,
            publicDir = workingDir.resolve("public"),
            excludedNames = LutaPlugin.SKIKO_STALE_FILENAMES.toSet()
        )
        val nodeModulesDir = if (nodeModulesDirectory.isPresent) {
            nodeModulesDirectory.get().asFile
        } else {
            rootDir.get().asFile.resolve("build/wasm/node_modules")
        }

        val configFile = if (userConfig != null) {
            logger.lifecycle("Using user-defined Vite config: ${userConfig.absolutePath}")
            userConfig
        } else {
            val generatedConfig = workingDir.resolve("vite.config.mjs")
            ViteConfigGenerator.generateStaticViteConfig(
                outputConfigFile = generatedConfig,
                projectRootDir = projectRootDir.get().asFile,
                rootDir = rootDir.get().asFile,
                outputDir = outDir,
                port = allocatedPort,
                nodeModulesDir = nodeModulesDir,
                publicDir = publicDir,
                processedResourcesDir = processedResDir ?: resDir
            )
            generatedConfig
        }

        logger.lifecycle("Starting direct Vite dev server for $moduleName (wasmJs) on port $allocatedPort...")
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val npxExecutable = if (isWindows) "npx.cmd" else "npx"
        val version = viteVersion.get()

        execOperations.exec {
            workingDir(workingDir)
            commandLine(
                npxExecutable,
                "--yes",
                "vite@$version",
                "--config",
                configFile.absolutePath
            )
        }
    }
}
