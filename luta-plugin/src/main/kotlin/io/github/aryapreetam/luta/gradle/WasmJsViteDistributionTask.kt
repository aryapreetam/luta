package io.github.aryapreetam.luta.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import javax.inject.Inject

abstract class WasmJsViteDistributionTask @Inject constructor(
    private val execOperations: ExecOperations
) : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val outputDirectory: DirectoryProperty

    @get:Internal
    abstract val resourcesDirectory: DirectoryProperty

    @get:Optional
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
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

    @get:OutputDirectory
    abstract val distributionDirectory: DirectoryProperty

    @get:Input
    abstract val projectName: Property<String>

    @get:Input
    abstract val viteVersion: Property<String>

    @get:Input
    abstract val emitAssetManifest: Property<Boolean>

    @TaskAction
    fun run() {
        val outDir = outputDirectory.get().asFile
        val workingDir = viteWorkingDir.get().asFile
        val distDir = distributionDirectory.get().asFile
        val moduleName = projectName.get()
        workingDir.mkdirs()
        distDir.mkdirs()

        val preferred = if (entryModuleName.isPresent) entryModuleName.get() else null
        val entryFile = EntryModuleResolver.resolve(outDir, preferred, moduleName)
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
            projectName = moduleName,
            enableHmr = false
        )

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

        val configFile = workingDir.resolve("vite.build.config.mjs")
        ViteConfigGenerator.generateBuildConfig(
            outputConfigFile = configFile,
            projectRootDir = projectRootDir.get().asFile,
            rootDir = rootDir.get().asFile,
            outputDir = outDir,
            distDir = distDir,
            nodeModulesDir = nodeModulesDir,
            publicDir = publicDir,
            processedResourcesDir = processedResDir ?: resDir
        )

        logger.lifecycle("[luta] Bundling production distribution for $moduleName via Vite 8 + Rolldown...")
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

        if (emitAssetManifest.get()) {
            val manifestFile = AssetManifestGenerator.generate(distDir)
            logger.lifecycle("[luta] Generated asset integrity manifest at ${manifestFile.absolutePath}")
        }

        logger.lifecycle("[luta] Production distribution generated at ${distDir.absolutePath}")
    }
}
