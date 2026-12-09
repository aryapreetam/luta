package io.github.aryapreetam.luta.gradle

import com.sun.net.httpserver.HttpServer
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.tooling.GradleConnector
import org.gradle.tooling.ProjectConnection
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetSocketAddress
import javax.inject.Inject

abstract class HotRunTargetTask @Inject constructor(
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
    abstract val compileTaskPath: Property<String>

    @get:Internal
    abstract val entryModuleName: Property<String>

    @get:Internal
    abstract val userViteConfigFile: RegularFileProperty

    @get:Internal
    abstract val watchedSourceDirs: ListProperty<String>

    @get:Input
    abstract val projectName: Property<String>

    @get:Input
    abstract val port: Property<Int>

    @get:Input
    abstract val viteVersion: Property<String>

    @get:Input
    abstract val targetName: Property<String>

    @get:Input
    abstract val reloadMode: Property<ReloadMode>

    @TaskAction
    fun run() {
        val outDir = outputDirectory.get().asFile
        val workingDir = viteWorkingDir.get().asFile
        val moduleName = projectName.get()
        val target = targetName.get()
        val activeReloadMode = reloadMode.get()
        val enableHmr = activeReloadMode == ReloadMode.HMR && target.equals("js", ignoreCase = true)
        if (activeReloadMode == ReloadMode.HMR && !enableHmr) {
            logger.lifecycle("[luta] In-place JS HMR is unavailable for target '$target'; falling back to full-reload after incremental recompile.")
        }
        workingDir.mkdirs()

        // 1. Resolve entry module file
        val preferred = if (entryModuleName.isPresent) entryModuleName.get() else null
        val entryFile = EntryModuleResolver.resolve(outDir, preferred, moduleName)
            ?: throw IllegalStateException(
                "Could not find compiled entry module in ${outDir.absolutePath}. Ensure the project builds successfully before running."
            )

        // 2. Generate index.html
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
            enableHmr = enableHmr
        )

        // 3. Dynamic port allocation
        val preferredPort = port.get()
        val allocatedPort = PortAllocator.allocate(preferredPort)
        if (allocatedPort != preferredPort) {
            logger.lifecycle("[luta] Preferred port $preferredPort is in use. Dynamically allocated port $allocatedPort for Vite dev server.")
        }

        // 4. Start fast compilation IPC daemon (Tooling API bridge)
        val rootDirFile = rootDir.get().asFile
        val taskPath = compileTaskPath.get()
        var connection: ProjectConnection? = null
        var httpServer: HttpServer? = null
        var ipcPort: Int? = null
        val compileLock = java.util.concurrent.locks.ReentrantLock()

        try {
            val connector = GradleConnector.newConnector().forProjectDirectory(rootDirFile)
            val conn = connector.connect()
            connection = conn

            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/recompile") { exchange ->
                var success = false
                var errorMsg = ""
                compileLock.lock()
                val outBuffer = ByteArrayOutputStream()
                val errBuffer = ByteArrayOutputStream()
                try {
                    val build = conn.newBuild()
                    build.forTasks(taskPath)
                    build.withArguments("-Dorg.gradle.parallel=true", "-Dorg.gradle.caching=false")
                    build.setStandardOutput(TeeOutputStream(System.out, outBuffer))
                    build.setStandardError(TeeOutputStream(System.err, errBuffer))
                    build.run()
                    success = true
                } catch (e: Exception) {
                    val capturedErr = errBuffer.toString(Charsets.UTF_8).trim()
                    val capturedOut = outBuffer.toString(Charsets.UTF_8).trim()
                    errorMsg = when {
                        capturedErr.isNotBlank() -> capturedErr
                        capturedOut.contains("e: ") || capturedOut.contains("FAILURE:") -> capturedOut
                        else -> e.message ?: "Compilation failed"
                    }
                    logger.error("[luta] Fast recompilation failed: $errorMsg")
                } finally {
                    try {
                        Thread.sleep(25)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                    compileLock.unlock()
                }
                try {
                    val status = if (success) 200 else 500
                    val body = if (success) "SUCCESS" else errorMsg
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    exchange.sendResponseHeaders(status, bytes.size.toLong())
                    exchange.responseBody.write(bytes)
                    exchange.responseBody.close()
                } catch (e: Exception) {
                    logger.warn("[luta] Could not send IPC recompile response: ${e.message}")
                }
            }
            server.start()
            httpServer = server
            ipcPort = server.address.port
            logger.lifecycle("[luta] Fast compilation IPC daemon listening on port $ipcPort")

            // Asynchronously pre-warm the Tooling API connection and compiler daemon
            Thread({
                if (compileLock.tryLock()) {
                    try {
                        val warmBuild = conn.newBuild()
                        warmBuild.forTasks(taskPath)
                        warmBuild.setStandardOutput(OutputStream.nullOutputStream())
                        warmBuild.setStandardError(OutputStream.nullOutputStream())
                        warmBuild.run()
                        logger.lifecycle("[luta] Fast compilation daemon pre-warmed.")
                    } catch (_: Exception) {
                    } finally {
                        compileLock.unlock()
                    }
                }
            }, "luta-daemon-prewarmer").apply {
                isDaemon = true
                start()
            }
        } catch (e: Exception) {
            logger.warn("[luta] Could not initialize fast compilation IPC daemon (${e.message}). Falling back to CLI spawn.")
        }

        // 5. Resolve or generate vite.config.mjs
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
        val defaultNodeModulesSubdir = if (target.equals("js", ignoreCase = true)) "build/js/node_modules" else "build/wasm/node_modules"
        val nodeModulesDir = if (nodeModulesDirectory.isPresent) {
            nodeModulesDirectory.get().asFile
        } else {
            rootDir.get().asFile.resolve(defaultNodeModulesSubdir)
        }

        val configFile = if (userConfig != null) {
            logger.lifecycle("Using user-defined Vite config: ${userConfig.absolutePath}")
            userConfig
        } else {
            val generatedConfig = workingDir.resolve("vite.config.mjs")
            val srcDir = projectRootDir.get().asFile.resolve("src")
            val additionalSrcDirs = watchedSourceDirs.orNull.orEmpty()
                .map { File(it) }
                .filter { it.absolutePath != srcDir.absolutePath }
                .distinctBy { it.absolutePath }
            if (additionalSrcDirs.isNotEmpty()) {
                logger.lifecycle(
                    "[luta] Watching Kotlin sources across ${additionalSrcDirs.size + 1} modules: " +
                        "${srcDir.absolutePath}, ${additionalSrcDirs.joinToString(", ") { it.absolutePath }}"
                )
            }
            ViteConfigGenerator.generateViteConfig(
                outputConfigFile = generatedConfig,
                projectRootDir = projectRootDir.get().asFile,
                rootDir = rootDir.get().asFile,
                outputDir = outDir,
                srcDir = srcDir,
                additionalSrcDirs = additionalSrcDirs,
                compileTaskPath = taskPath,
                port = allocatedPort,
                ipcPort = ipcPort,
                entryFile = entryFile,
                enableHmr = enableHmr,
                nodeModulesDir = nodeModulesDir,
                publicDir = publicDir,
                processedResourcesDir = processedResDir ?: resDir
            )
            generatedConfig
        }

        logger.lifecycle("Starting Vite dev server for $moduleName ($target, reloadMode=$activeReloadMode) on port $allocatedPort...")
        logger.lifecycle("Serving unbundled Kotlin from ${outDir.absolutePath}")
        logger.lifecycle("Vite config: ${configFile.absolutePath}")

        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val npxExecutable = if (isWindows) "npx.cmd" else "npx"
        val version = viteVersion.get()

        try {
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
        } finally {
            try {
                httpServer?.stop(0)
            } catch (_: Exception) {}
            try {
                connection?.close()
            } catch (_: Exception) {}
        }
    }

    private class TeeOutputStream(
        private val first: OutputStream,
        private val second: OutputStream
    ) : OutputStream() {
        override fun write(b: Int) {
            first.write(b)
            second.write(b)
        }
        override fun write(b: ByteArray, off: Int, len: Int) {
            first.write(b, off, len)
            second.write(b, off, len)
        }
        override fun flush() {
            first.flush()
            second.flush()
        }
    }
}
