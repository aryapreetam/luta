package io.github.aryapreetam.luta.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject

abstract class VerifyWebParityTask @Inject constructor(
    private val execOperations: ExecOperations
) : DefaultTask() {

    companion object {
        const val DEFAULT_PLAYWRIGHT_VERSION: String = "1.58.2"

        private fun hasPlaywrightInNodeModules(nodeModulesDir: File): Boolean {
            if (!nodeModulesDir.isDirectory) return false
            return nodeModulesDir.resolve("playwright-core/package.json").isFile ||
                nodeModulesDir.resolve("playwright/package.json").isFile
        }

        private fun readPlaywrightVersion(nodeModulesDir: File): String? {
            val pkgJson = nodeModulesDir.resolve("playwright-core/package.json").takeIf { it.isFile }
                ?: nodeModulesDir.resolve("playwright/package.json").takeIf { it.isFile }
                ?: return null
            val match = Regex(""""version"\s*:\s*"([^"]+)"""").find(pkgJson.readText())
            return match?.groupValues?.getOrNull(1)
        }
    }

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val jsOutputDirectory: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val wasmOutputDirectory: DirectoryProperty

    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val jsProcessedResourcesInputs: ConfigurableFileCollection

    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val wasmProcessedResourcesInputs: ConfigurableFileCollection

    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val webResourceInputs: ConfigurableFileCollection

    @get:Internal
    abstract val jsProcessedResourcesDirectory: DirectoryProperty

    @get:Internal
    abstract val wasmProcessedResourcesDirectory: DirectoryProperty

    @get:Internal
    abstract val jsResourcesDirectory: DirectoryProperty

    @get:Internal
    abstract val wasmResourcesDirectory: DirectoryProperty

    @get:Internal
    abstract val jsNodeModulesDirectory: DirectoryProperty

    @get:Internal
    abstract val wasmNodeModulesDirectory: DirectoryProperty

    @get:Internal
    abstract val projectRootDir: DirectoryProperty

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Internal
    abstract val workingDirectory: DirectoryProperty

    @get:Optional
    @get:Input
    abstract val entryModuleName: Property<String>

    @get:Input
    abstract val projectName: Property<String>

    @get:Input
    abstract val viewportWidth: Property<Int>

    @get:Input
    abstract val viewportHeight: Property<Int>

    @get:Input
    abstract val deviceScaleFactor: Property<Double>

    @get:Input
    abstract val rectTolerancePx: Property<Double>

    @get:Input
    abstract val maxPixelDiffPercent: Property<Double>

    @get:Input
    abstract val timeoutMs: Property<Int>

    @get:Input
    abstract val playwrightVersion: Property<String>

    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    @TaskAction
    fun verify() {
        val jsOutDir = jsOutputDirectory.get().asFile
        val wasmOutDir = wasmOutputDirectory.get().asFile
        val moduleName = projectName.get()
        val preferred = entryModuleName.orNull

        val jsEntry = EntryModuleResolver.resolve(jsOutDir, preferred, moduleName)
            ?: throw GradleException(
                "Could not find compiled JS entry module in ${jsOutDir.absolutePath}. Ensure compileDevelopmentExecutableKotlinJs runs first."
            )
        val wasmEntry = EntryModuleResolver.resolve(wasmOutDir, preferred, moduleName)
            ?: throw GradleException(
                "Could not find compiled Wasm entry module in ${wasmOutDir.absolutePath}. Ensure compileDevelopmentExecutableKotlinWasmJs runs first."
            )

        val workDir = workingDirectory.get().asFile
        val reportDir = reportDirectory.get().asFile
        workDir.mkdirs()
        reportDir.mkdirs()

        val searchPaths = resolvePlaywrightSearchPaths()
        val scriptFile = workDir.resolve("run-parity.mjs")
        val configFile = workDir.resolve("parity-config.json")

        val config = ParityRunConfig(
            projectName = moduleName,
            reportDir = reportDir,
            viewportWidth = viewportWidth.get(),
            viewportHeight = viewportHeight.get(),
            deviceScaleFactor = deviceScaleFactor.get(),
            rectTolerancePx = rectTolerancePx.get(),
            maxPixelDiffPercent = maxPixelDiffPercent.get(),
            timeoutMs = timeoutMs.get(),
            playwrightSearchPaths = searchPaths,
            excludedResourceNames = LutaPlugin.SKIKO_STALE_FILENAMES + "index.html",
            js = ParityTargetConfig(
                outputDir = jsOutDir,
                entryFileName = jsEntry.name,
                resourcesDir = existingDirOrNull(jsResourcesDirectory),
                processedResourcesDir = existingDirOrNull(jsProcessedResourcesDirectory),
                nodeModulesDir = existingDirOrNull(jsNodeModulesDirectory)
            ),
            wasmJs = ParityTargetConfig(
                outputDir = wasmOutDir,
                entryFileName = wasmEntry.name,
                resourcesDir = existingDirOrNull(wasmResourcesDirectory),
                processedResourcesDir = existingDirOrNull(wasmProcessedResourcesDirectory),
                nodeModulesDir = existingDirOrNull(wasmNodeModulesDirectory)
            )
        )

        ParityScriptGenerator.generateRunnerScript(scriptFile)
        ParityScriptGenerator.writeConfigJson(configFile, config)

        val stdoutBuffer = ByteArrayOutputStream()
        val stderrBuffer = ByteArrayOutputStream()
        val execResult = execOperations.exec {
            workingDir(workDir)
            commandLine(nodeExecutable(), scriptFile.absolutePath, configFile.absolutePath)
            standardOutput = stdoutBuffer
            errorOutput = stderrBuffer
            isIgnoreExitValue = true
        }

        val outText = stdoutBuffer.toString(Charsets.UTF_8).trim()
        val errText = stderrBuffer.toString(Charsets.UTF_8).trim()
        if (outText.isNotEmpty()) logger.lifecycle(outText)
        if (errText.isNotEmpty()) logger.error(errText)

        if (execResult.exitValue != 0) {
            val htmlReport = reportDir.resolve("index.html").absolutePath
            val jsonSummary = reportDir.resolve("summary.json").absolutePath
            throw GradleException(
                "Web parity verification failed for '$moduleName' (exit ${execResult.exitValue}). " +
                    "Inspect HTML report: $htmlReport and JSON summary: $jsonSummary" +
                    if (errText.isNotEmpty()) "\n$errText" else ""
            )
        }
    }

    private fun existingDirOrNull(prop: DirectoryProperty): File? {
        if (!prop.isPresent) return null
        val file = prop.get().asFile
        return if (file.exists() && file.isDirectory) file else null
    }

    private fun resolvePlaywrightSearchPaths(): List<String> {
        val version = playwrightVersion.get()
        val userHome = System.getProperty("user.home")
        val toolCacheDir = File(userHome, ".luta/tools/playwright-core-$version")
        val toolNodeModules = toolCacheDir.resolve("node_modules")

        val envPath = System.getenv("LUTA_PLAYWRIGHT_PATH")?.takeIf { it.isNotBlank() }
        val projectNodeModules = projectRootDir.get().asFile.resolve("node_modules")
        val rootNodeModules = rootDir.get().asFile.resolve("node_modules")

        val npxRoot = File(userHome, ".npm/_npx")
        val npxCandidates = if (npxRoot.isDirectory) {
            npxRoot.listFiles()
                ?.filter { it.isDirectory }
                ?.map { it.resolve("node_modules") }
                ?.filter { hasPlaywrightInNodeModules(it) }
                ?.sortedBy { dir ->
                    val detected = readPlaywrightVersion(dir) ?: ""
                    when {
                        detected == version -> 0
                        !detected.contains("-alpha") -> 1
                        else -> 2
                    }
                }
                .orEmpty()
        } else {
            emptyList()
        }

        val orderedCandidates = buildList {
            if (envPath != null) add(File(envPath))
            add(projectNodeModules)
            add(rootNodeModules)
            add(toolNodeModules)
            addAll(npxCandidates)
        }

        val hasAnyInstalled = orderedCandidates.any { candidate ->
            hasPlaywrightInNodeModules(candidate) ||
                candidate.resolve("package.json").isFile
        }
        if (!hasAnyInstalled) {
            toolCacheDir.mkdirs()
            logger.lifecycle("[luta-parity] Installing playwright-core@$version into ${toolCacheDir.absolutePath}...")
            execOperations.exec {
                workingDir(toolCacheDir)
                environment("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")
                commandLine(
                    npmExecutable(),
                    "install",
                    "--no-audit",
                    "--no-fund",
                    "--prefix",
                    toolCacheDir.absolutePath,
                    "playwright-core@$version"
                )
            }
        }

        return orderedCandidates.map { it.absolutePath }.distinct()
    }

    private fun nodeExecutable(): String {
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        return if (isWindows) "node.exe" else "node"
    }

    private fun npmExecutable(): String {
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        return if (isWindows) "npm.cmd" else "npm"
    }
}
