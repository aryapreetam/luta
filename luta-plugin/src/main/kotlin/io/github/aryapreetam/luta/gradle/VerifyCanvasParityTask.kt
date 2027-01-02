package io.github.aryapreetam.luta.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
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
import org.gradle.tooling.GradleConnector
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject

abstract class VerifyCanvasParityTask @Inject constructor(
    private val execOperations: ExecOperations
) : DefaultTask() {

    companion object {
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
    abstract val domDistributionDirectory: DirectoryProperty

    @get:Internal
    abstract val canvasBaselineDirectory: DirectoryProperty

    @get:Internal
    abstract val projectRootDir: DirectoryProperty

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Internal
    abstract val workingDirectory: DirectoryProperty

    @get:Input
    abstract val projectPath: Property<String>

    @get:Input
    abstract val projectName: Property<String>

    @get:Input
    abstract val viewports: ListProperty<String>

    @get:Input
    abstract val dprs: ListProperty<Double>

    @get:Input
    abstract val channelTolerance: Property<Int>

    @get:Optional
    @get:Input
    abstract val maxDiffPercent: Property<Double>

    @get:Input
    abstract val timeoutMs: Property<Int>

    @get:Input
    abstract val query: Property<String>

    @get:Input
    abstract val refreshCanvasBaseline: Property<Boolean>

    @get:Input
    abstract val playwrightVersion: Property<String>

    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    @TaskAction
    fun verify() {
        val domSourceDir = domDistributionDirectory.get().asFile
        if (!domSourceDir.isDirectory || domSourceDir.listFiles().isNullOrEmpty()) {
            throw GradleException(
                "DOM production distribution not found in ${domSourceDir.absolutePath}. Ensure wasmJsBrowserDistribution runs first."
            )
        }

        val workDir = workingDirectory.get().asFile
        val domSnapshotDir = workDir.resolve("dom")
        val canvasBaselineDir = canvasBaselineDirectory.get().asFile
        val reportDir = reportDirectory.get().asFile
        workDir.mkdirs()
        reportDir.mkdirs()

        // 1. Snapshot active Engine.DOM distribution before any Canvas baseline sub-build runs.
        if (domSnapshotDir.exists()) domSnapshotDir.deleteRecursively()
        domSourceDir.copyRecursively(domSnapshotDir, overwrite = true)

        // 2. Ensure cached Engine.CANVAS baseline exists (or rebuild via Tooling API when requested).
        val needsCanvasBuild = refreshCanvasBaseline.get() ||
            !canvasBaselineDir.isDirectory ||
            !canvasBaselineDir.resolve("index.html").isFile
        if (needsCanvasBuild) {
            buildCanvasBaseline(canvasBaselineDir, domSourceDir, domSnapshotDir)
        } else {
            logger.lifecycle("[luta-canvas-parity] Reusing cached Canvas baseline: ${canvasBaselineDir.absolutePath}")
        }

        // 3. Run CDP DOM vs. Canvas parity verification script.
        val searchPaths = resolvePlaywrightSearchPaths()
        val scriptFile = workDir.resolve("run-canvas-parity.mjs")
        val configFile = workDir.resolve("canvas-parity-config.json")

        val config = CanvasParityRunConfig(
            projectName = projectName.get(),
            domDistDir = domSnapshotDir,
            canvasDistDir = canvasBaselineDir,
            reportDir = reportDir,
            viewports = viewports.get(),
            dprs = dprs.get(),
            channelTolerance = channelTolerance.get(),
            maxDiffPercent = maxDiffPercent.orNull,
            timeoutMs = timeoutMs.get(),
            query = query.get(),
            playwrightSearchPaths = searchPaths,
        )

        CanvasParityScriptGenerator.generateRunnerScript(scriptFile)
        CanvasParityScriptGenerator.writeConfigJson(configFile, config)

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
            val jsonScorecard = reportDir.resolve("scorecard.json").absolutePath
            throw GradleException(
                "Canvas parity verification failed for '${projectName.get()}' (exit ${execResult.exitValue}). " +
                    "Inspect HTML report: $htmlReport and JSON scorecard: $jsonScorecard" +
                    if (errText.isNotEmpty()) "\n$errText" else ""
            )
        }
    }

    private fun buildCanvasBaseline(canvasBaselineDir: File, distOutputDir: File, domSnapshotDir: File) {
        val pathPrefix = projectPath.get()
        val distTask = if (pathPrefix == ":") ":wasmJsBrowserDistribution" else "$pathPrefix:wasmJsBrowserDistribution"
        logger.lifecycle("[luta-canvas-parity] Building Engine.CANVAS baseline via Tooling API ($distTask -Pluta.engine=CANVAS)...")

        val connector = GradleConnector.newConnector().forProjectDirectory(rootDir.get().asFile)
        val outBuf = ByteArrayOutputStream()
        val errBuf = ByteArrayOutputStream()
        try {
            connector.connect().use { conn ->
                try {
                    val build = conn.newBuild()
                    build.forTasks(distTask)
                    build.withArguments(
                        "-Pluta.engine=CANVAS",
                        "--no-configuration-cache",
                        "--max-workers=1",
                        "--no-parallel",
                    )
                    build.setStandardOutput(outBuf)
                    build.setStandardError(errBuf)
                    build.run()
                } catch (e: Exception) {
                    val errText = errBuf.toString(Charsets.UTF_8).trim()
                    val outText = outBuf.toString(Charsets.UTF_8).trim()
                    throw GradleException(
                        "Failed to build Engine.CANVAS baseline ($distTask -Pluta.engine=CANVAS): ${e.message}\n" +
                            (errText.ifBlank { outText.takeLast(2000) }),
                        e
                    )
                }
            }

            if (!distOutputDir.isDirectory || !distOutputDir.resolve("index.html").isFile) {
                throw GradleException(
                    "Canvas baseline build completed, but expected distribution was not found in ${distOutputDir.absolutePath}."
                )
            }
            if (canvasBaselineDir.exists()) canvasBaselineDir.deleteRecursively()
            canvasBaselineDir.parentFile?.mkdirs()
            distOutputDir.copyRecursively(canvasBaselineDir, overwrite = true)
            logger.lifecycle("[luta-canvas-parity] Cached Canvas baseline in ${canvasBaselineDir.absolutePath}")
        } finally {
            // Always restore the clean Engine.DOM distribution back into distOutputDir so
            // build/dist/wasmJs/productionExecutable retains 0 B Skiko artifacts after parity runs.
            if (distOutputDir.exists()) distOutputDir.deleteRecursively()
            domSnapshotDir.copyRecursively(distOutputDir, overwrite = true)
        }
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
            logger.lifecycle("[luta-canvas-parity] Installing playwright-core@$version into ${toolCacheDir.absolutePath}...")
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
