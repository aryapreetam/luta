package io.github.aryapreetam.luta.gradle

import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.TaskProvider

/**
 * Web rendering engine target configured by [LutaExtension.engine].
 */
enum class Engine {
    /** Compiles Compose UI web targets (`wasmJs`, `js`) to native HTML DOM and SVG elements without Skiko. */
    DOM,
    /** Disables Luta DOM engine substitution and retains upstream Skia Canvas rendering. */
    CANVAS
}

/**
 * Browser reload behavior for Luta development server tasks (`hotRunJs`, `hotRunWasm`).
 */
enum class ReloadMode {
    /** Watches Kotlin sources, recompiles incrementally, and swaps JS modules in-place preserving `rememberSaveable` state. Falls back to [FULL_RELOAD] on Wasm or swap errors. */
    HMR,
    /** Watches Kotlin sources, recompiles incrementally, and triggers a full browser page reload. */
    FULL_RELOAD,
    /** Disables hot-reload tasks (`hotRunJs`, `hotRunWasm`) and dev IR build-cache injection. Pure DOM engine mode. */
    DISABLED
}

/**
 * Configuration for the Luta Vite development server.
 * Only applicable when [LutaExtension.engine] is [Engine.DOM].
 */
abstract class LutaDevServerExtension {
    /** Controls how source edits update the browser. Defaults to [ReloadMode.HMR]. */
    abstract val reloadMode: Property<ReloadMode>

    /** Preferred localhost port for Vite. Dynamically falls back to a free port when occupied. Defaults to `5173`. */
    abstract val port: Property<Int>

    /** Vite npm version invoked via `npx`. Defaults to `"8.3.4"`. */
    abstract val viteVersion: Property<String>
}

/**
 * Top-level Gradle DSL extension registered under `luta { ... }`.
 */
abstract class LutaExtension {
    /** Rendering engine for web targets. Defaults to [Engine.DOM]. */
    abstract val engine: Property<Engine>

    /** Production WebAssembly optimization policy. Defaults to [Optimization.Safe]. */
    abstract val optimization: Property<Optimization>

    /** Emits `luta-manifest.json` with SHA-256 and SRI `sha384-...` hashes during `wasmJsViteDistribution`. Defaults to `false`. */
    abstract val emitAssetManifest: Property<Boolean>

    /** Development server and hot-reload settings. Only applicable when [engine] is [Engine.DOM]. */
    @get:Nested
    abstract val devServer: LutaDevServerExtension

    internal var devServerConfigured: Boolean = false
        private set

    /** Configures development server and reload settings. Only applicable when [engine] is [Engine.DOM]. */
    fun devServer(action: Action<LutaDevServerExtension>) {
        devServerConfigured = true
        action.execute(devServer)
    }
}

class LutaPlugin : Plugin<Project> {
    companion object {
        const val DEFAULT_PORT: Int = 5173
        const val DEFAULT_VITE_VERSION: String = "8.3.4"

        val LUTA_MODULES = setOf(
            "ui", "ui-wasm-js", "ui-js",
            "ui-graphics", "ui-graphics-wasm-js", "ui-graphics-js",
            "ui-skiko", "ui-skiko-wasm-js", "ui-skiko-js"
        )

        val SKIKO_STALE_FILENAMES = listOf(
            "skiko.wasm",
            "skiko.mjs",
            "skikod8.mjs",
            "js-reexport-symbols.mjs"
        )

        internal fun isWebConfiguration(name: String, webTargetNames: Set<String>): Boolean {
            return webTargetNames.any { prefix ->
                name == prefix || (name.startsWith(prefix) && name[prefix.length].isUpperCase())
            }
        }

        internal fun isWebCopyTask(name: String, webTargetNames: Set<String>): Boolean {
            if (!isWebConfiguration(name, webTargetNames)) return false
            return name.endsWith("ProcessResources") ||
                name.endsWith("BrowserDistribution") ||
                name.endsWith("BrowserDevelopmentExecutableDistribution")
        }

        internal fun resolveWebResourcesDir(
            project: Project,
            vararg candidateSourceSets: String
        ): org.gradle.api.file.Directory {
            val candidates = candidateSourceSets.map { project.layout.projectDirectory.dir("src/$it/resources") }
            return candidates.firstOrNull { it.file("index.html").asFile.exists() }
                ?: candidates.firstOrNull { it.asFile.exists() }
                ?: candidates.first()
        }

        internal fun isWasmSkikoConfiguration(name: String): Boolean {
            return name.contains("skiko", ignoreCase = true) && name.contains("wasm", ignoreCase = true)
        }

        internal fun collectTransitiveProjectSourceDirs(project: Project): List<String> {
            val visited = LinkedHashSet<String>()
            val discovered = ArrayList<Project>()
            val queue = ArrayDeque<Project>()
            visited.add(project.path)
            queue.add(project)
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val childDeps = current.configurations.toList()
                    .flatMap { cfg -> cfg.dependencies.withType(ProjectDependency::class.java).toList() }
                    .mapNotNull { dep ->
                        current.findProject(dep.path) ?: project.rootProject.findProject(dep.path)
                    }
                    .sortedBy { it.path }
                for (depProject in childDeps) {
                    if (visited.add(depProject.path)) {
                        discovered.add(depProject)
                        queue.add(depProject)
                    }
                }
            }
            val ordered = listOf(project) + discovered.sortedBy { it.path }
            return ordered
                .map { it.layout.projectDirectory.dir("src").asFile.absolutePath }
                .distinct()
        }

        internal fun resolveEngineOverride(project: Project): Engine? {
            val raw = project.providers.gradleProperty("luta.engine").orNull
                ?: project.findProperty("luta.engine")?.toString()
            val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return when (value.uppercase()) {
                "DOM" -> Engine.DOM
                "CANVAS" -> Engine.CANVAS
                else -> throw GradleException(
                    "Invalid -Pluta.engine='$value'. Expected DOM or CANVAS."
                )
            }
        }

        internal fun resolveOptimizationOverride(project: Project): Optimization? {
            val raw = project.providers.gradleProperty("luta.optimization").orNull
                ?: project.findProperty("luta.optimization")?.toString()
            val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return when (value.uppercase()) {
                "SAFE" -> Optimization.Safe
                "AGGRESSIVE" -> Optimization.Aggressive
                else -> throw GradleException(
                    "Invalid -Pluta.optimization='$value'. Expected Safe or Aggressive."
                )
            }
        }

        internal fun resolveEmitAssetManifestOverride(project: Project): Boolean? {
            val raw = project.providers.gradleProperty("luta.emitAssetManifest").orNull
                ?: project.findProperty("luta.emitAssetManifest")?.toString()
            val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return when (value.lowercase()) {
                "true" -> true
                "false" -> false
                else -> throw GradleException(
                    "Invalid -Pluta.emitAssetManifest='$value'. Expected true or false."
                )
            }
        }

        internal fun resolveAllowComposeVersionMismatch(project: Project): Boolean {
            val raw = project.providers.gradleProperty("luta.allowComposeVersionMismatch").orNull
                ?: project.findProperty("luta.allowComposeVersionMismatch")?.toString()
            return raw?.trim()?.equals("true", ignoreCase = true) == true
        }

        private val MAJOR_MINOR_REGEX = Regex("""^(\d+)\.(\d+)(?:[.\-+].*)?$""")

        internal fun extractMajorMinor(version: String): Pair<Int, Int>? {
            val match = MAJOR_MINOR_REGEX.matchEntire(version.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            return major to minor
        }

        internal fun isCompatibleComposeVersion(resolvedVersion: String, expectedVersion: String): Boolean {
            val resolved = resolvedVersion.trim()
            val expected = expectedVersion.trim()
            if (resolved == expected) return true
            val resolvedMm = extractMajorMinor(resolved) ?: return false
            val expectedMm = extractMajorMinor(expected) ?: return false
            return resolvedMm == expectedMm
        }

        internal fun composeVersionMismatchMessage(
            resolvedVersion: String,
            expectedVersion: String,
            lutaVersion: String,
            warningOnly: Boolean = false
        ): String {
            val expectedMm = extractMajorMinor(expectedVersion)?.let { "${it.first}.${it.second}" } ?: expectedVersion
            val header = if (warningOnly) {
                "WARNING: Incompatible Compose Multiplatform version detected (bypassed via -Pluta.allowComposeVersionMismatch=true)."
            } else {
                "FAILURE: Incompatible Compose Multiplatform version detected."
            }
            return """
                |$header
                |Resolved: $resolvedVersion
                |Required: $expectedMm.x (Luta $lutaVersion targets Compose Multiplatform $expectedVersion strictly 1-to-1).
                |Fix: Align Compose Multiplatform dependencies to $expectedMm.x, select the matching Luta release line, or pass -Pluta.allowComposeVersionMismatch=true to bypass this check.
            """.trimMargin()
        }
    }

    override fun apply(project: Project) {
        val engineOverride = resolveEngineOverride(project)
        val optimizationOverride = resolveOptimizationOverride(project)
        val emitManifestOverride = resolveEmitAssetManifestOverride(project)
        val allowComposeMismatch = resolveAllowComposeVersionMismatch(project)
        val extension = project.extensions.create("luta", LutaExtension::class.java).apply {
            engine.convention(engineOverride ?: Engine.DOM)
        }

        // Auto-configure useEsModules() on Kotlin/JS targets when engine is DOM
        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            KmpTargetWiring.autoEnableJsEsModules(project) {
                (engineOverride ?: extension.engine.getOrElse(Engine.DOM)) == Engine.DOM
            }
        }

        project.afterEvaluate {
            val activeEngine = engineOverride ?: extension.engine.get()
            val hasKmpPlugin = project.plugins.hasPlugin("org.jetbrains.kotlin.multiplatform")
            val webTargetNames = if (hasKmpPlugin) {
                KmpTargetWiring.webTargetNames(project)
            } else {
                setOf("js", "wasmJs")
            }

            // Track active engine on web resource/distribution tasks so switching between
            // Engine.DOM and Engine.CANVAS invalidates UP-TO-DATE state without requiring `clean`.
            project.tasks.withType(org.gradle.api.tasks.AbstractCopyTask::class.java).configureEach {
                if (!isWebCopyTask(name, webTargetNames)) return@configureEach
                inputs.property("lutaEngine", activeEngine.name)
                if (activeEngine == Engine.DOM) {
                    exclude(SKIKO_STALE_FILENAMES)
                    val isProcessResources = name.endsWith("ProcessResources")
                    val copyTask = this as? org.gradle.api.tasks.Copy
                    if (isProcessResources && copyTask != null) {
                        val staleNames = SKIKO_STALE_FILENAMES
                        doFirst {
                            val outDir = copyTask.destinationDir
                            if (outDir.exists()) {
                                staleNames.forEach { fileName ->
                                    val stale = outDir.resolve(fileName)
                                    if (stale.isFile) stale.delete()
                                }
                            }
                        }
                    }
                }
            }

            val coreGroup = project.findProperty("luta.coreGroup")?.toString()?.takeIf { it.isNotBlank() }
                ?: LutaBuildVersion.GROUP
            val coreVersion = project.findProperty("luta.coreVersion")?.toString()?.takeIf { it.isNotBlank() }
                ?: LutaPlugin::class.java.`package`.implementationVersion?.takeIf { it.isNotBlank() }
                ?: LutaBuildVersion.VERSION
            val cacheStamp = if (activeEngine == Engine.DOM) {
                "${activeEngine.name}|$coreGroup|$coreVersion"
            } else {
                activeEngine.name
            }
            if (hasKmpPlugin) {
                KmpTargetWiring.configureJsIrCacheGuard(project, activeEngine.name, cacheStamp)
            }

            val hasExplicitDevServerConfig = extension.devServerConfigured ||
                extension.devServer.reloadMode.isPresent ||
                extension.devServer.port.isPresent ||
                extension.devServer.viteVersion.isPresent

            if (activeEngine != Engine.DOM) {
                if (hasExplicitDevServerConfig && engineOverride == null) {
                    throw GradleException(
                        """
                        |FAILURE: luta.devServer cannot be configured when engine = Engine.CANVAS.
                        |Reason: Luta development server and reload modes only apply to Engine.DOM.
                        |Fix: Remove the devServer configuration block or set engine.set(Engine.DOM).
                        """.trimMargin()
                    )
                }
                if (extension.optimization.isPresent && engineOverride == null) {
                    throw GradleException(
                        """
                        |FAILURE: luta.optimization cannot be configured when engine = Engine.CANVAS.
                        |Reason: Luta Binaryen optimization policies only apply to Engine.DOM.
                        |Fix: Remove luta.optimization or set engine.set(Engine.DOM).
                        """.trimMargin()
                    )
                }
                if (extension.emitAssetManifest.isPresent && engineOverride == null) {
                    throw GradleException(
                        """
                        |FAILURE: luta.emitAssetManifest cannot be configured when engine = Engine.CANVAS.
                        |Reason: Luta asset integrity manifest generation only applies to Engine.DOM.
                        |Fix: Remove luta.emitAssetManifest or set engine.set(Engine.DOM).
                        """.trimMargin()
                    )
                }
                return@afterEvaluate
            }

            // Apply devServer, optimization, and manifest conventions only for Engine.DOM
            extension.devServer.reloadMode.convention(ReloadMode.HMR)
            extension.devServer.port.convention(DEFAULT_PORT)
            extension.devServer.viteVersion.convention(DEFAULT_VITE_VERSION)
            extension.optimization.convention(optimizationOverride ?: Optimization.Safe)
            extension.emitAssetManifest.convention(emitManifestOverride ?: false)

            val activeReloadMode = extension.devServer.reloadMode.get()
            val activeOptimization = optimizationOverride ?: extension.optimization.get()
            val activeEmitAssetManifest = emitManifestOverride ?: extension.emitAssetManifest.get()
            val isSnapshotCore = coreVersion.endsWith("-SNAPSHOT")
            val projectLogger = project.logger
            var warnedComposeMismatch = false

            // 1. Web-only Skiko exclusion & 3-module DOM engine substitution (Android/iOS/Desktop untouched)
            project.configurations.configureEach {
                val webConfig = isWebConfiguration(name, webTargetNames)
                val wasmSkikoConfig = isWasmSkikoConfiguration(name)
                if (!webConfig && !wasmSkikoConfig) return@configureEach

                exclude(mapOf("group" to "org.jetbrains.skiko"))

                if (webConfig) {
                    resolutionStrategy {
                        if (isSnapshotCore) {
                            cacheChangingModulesFor(0, "seconds")
                        }
                        eachDependency {
                            if (requested.group == "org.jetbrains.compose.ui" && requested.name in LUTA_MODULES) {
                                useTarget("$coreGroup:${requested.name}:$coreVersion")
                                because("Luta DOM engine substitutes Skia-backed Compose UI web modules")
                            }
                        }
                    }

                    incoming.afterResolve {
                        if (warnedComposeMismatch) return@afterResolve
                        val components = resolutionResult.allComponents.mapNotNull { it.moduleVersion }
                        val resolvedComposeVersion = components.firstOrNull {
                            it.group == "org.jetbrains.compose.runtime" &&
                                (it.name == "runtime" || it.name == "runtime-wasm-js" || it.name == "runtime-js")
                        }?.version ?: components.firstOrNull {
                            it.group == "org.jetbrains.compose.ui" &&
                                (it.name == "ui-text" || it.name == "ui-text-wasm-js" || it.name == "ui-text-js")
                        }?.version ?: components.firstOrNull {
                            it.group == "org.jetbrains.compose.foundation" &&
                                (it.name == "foundation" || it.name == "foundation-wasm-js" || it.name == "foundation-js")
                        }?.version

                        if (resolvedComposeVersion != null && !isCompatibleComposeVersion(resolvedComposeVersion, LutaBuildVersion.COMPOSE_VERSION)) {
                            warnedComposeMismatch = true
                            val message = composeVersionMismatchMessage(
                                resolvedVersion = resolvedComposeVersion,
                                expectedVersion = LutaBuildVersion.COMPOSE_VERSION,
                                lutaVersion = LutaBuildVersion.VERSION,
                                warningOnly = allowComposeMismatch
                            )
                            if (allowComposeMismatch) {
                                projectLogger.warn("[luta] $message")
                            } else {
                                throw GradleException(message)
                            }
                        }
                    }
                }
            }

            // Disable Compose's Skiko runtime unpacking tasks when Engine.DOM is active
            project.tasks.matching {
                it.name == "unpackSkikoWasmRuntime" || it.name.startsWith("unpackSkikoRuntimeFor")
            }.configureEach {
                onlyIf { false }
            }

            // 2. Ensure useEsModules() is active on Kotlin/JS targets
            if (hasKmpPlugin) {
                KmpTargetWiring.ensureJsEsModules(project)
            }

            // 3. Optimize JS IR development linking when hot reload is enabled
            if (hasKmpPlugin && activeReloadMode != ReloadMode.DISABLED) {
                KmpTargetWiring.enableDevIrBuildCache(project)
            }

            // 3b. Configure Binaryen optimization policy (Optimization.Safe by default)
            if (hasKmpPlugin) {
                KmpTargetWiring.configureBinaryenOptimization(project, activeOptimization)
            }

            val compileDevJs = project.tasks.findByName("compileDevelopmentExecutableKotlinJs")
            val compileDevWasm = project.tasks.findByName("compileDevelopmentExecutableKotlinWasmJs")
            val compileProdWasm = project.tasks.findByName("compileProductionExecutableKotlinWasmJs")
            val jsProcessResources = project.tasks.matching { it.name == "jsProcessResources" }
            val wasmJsProcessResources = project.tasks.matching { it.name == "wasmJsProcessResources" }
            val kotlinNpmInstall = project.rootProject.tasks.matching { it.name == "kotlinNpmInstall" }
            val kotlinWasmNpmInstall = project.rootProject.tasks.matching { it.name == "kotlinWasmNpmInstall" }
            val moduleName = project.name

            val initialWatchedDirs = collectTransitiveProjectSourceDirs(project)
            var hotRunJsProvider: TaskProvider<HotRunJsTask>? = null
            var hotRunWasmProvider: TaskProvider<HotRunWasmTask>? = null

            // 4. Register hotRunJs
            if (activeReloadMode == ReloadMode.DISABLED) {
                registerDisabledHotRunTask(project, "hotRunJs")
            } else if (compileDevJs != null) {
                hotRunJsProvider = project.tasks.register("hotRunJs", HotRunJsTask::class.java) {
                    description = "Runs the unbundled Kotlin/JS application via Vite dev server with hot reload"
                    group = "luta"
                    dependsOn(compileDevJs, jsProcessResources, kotlinNpmInstall)

                    targetName.convention("js")
                    projectName.convention(moduleName)
                    reloadMode.convention(extension.devServer.reloadMode)
                    val destDir = if (hasKmpPlugin) KmpTargetWiring.irLinkDestinationDir(compileDevJs) else null
                    if (destDir != null) {
                        outputDirectory.convention(destDir)
                        entryModuleName.convention(moduleName)
                    } else {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/js/main/developmentExecutable/kotlin")
                        )
                    }
                    resourcesDirectory.convention(
                        resolveWebResourcesDir(project, "jsMain", "webMain", "wasmJsMain")
                    )
                    processedResourcesDirectory.convention(
                        project.layout.buildDirectory.dir("processedResources/js/main")
                    )
                    nodeModulesDirectory.convention(
                        project.rootProject.layout.buildDirectory.dir("js/node_modules")
                    )
                    viteWorkingDir.convention(
                        project.layout.buildDirectory.dir("luta-vite/js")
                    )
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    compileTaskPath.convention(
                        if (project.path == ":") ":compileDevelopmentExecutableKotlinJs"
                        else "${project.path}:compileDevelopmentExecutableKotlinJs"
                    )
                    userViteConfigFile.convention(project.layout.projectDirectory.file("vite.config.mjs"))
                    watchedSourceDirs.convention(initialWatchedDirs)
                    port.convention(extension.devServer.port)
                    viteVersion.convention(extension.devServer.viteVersion)
                }
            } else {
                project.tasks.register("hotRunJs") {
                    description = "Runs the unbundled Kotlin/JS application via Vite dev server with hot reload"
                    group = "luta"
                    doLast {
                        throw GradleException(
                            """
                            |FAILURE: Cannot execute task :hotRunJs.
                            |Reason: Kotlin target 'js' is not configured in this project.
                            |Fix: Add 'js { browser(); binaries.executable() }' to build.gradle.kts, or execute './gradlew hotRunWasm'.
                            """.trimMargin()
                        )
                    }
                }
            }

            // 5. Register hotRunWasm & wasmJsViteRun
            if (activeReloadMode == ReloadMode.DISABLED) {
                registerDisabledHotRunTask(project, "hotRunWasm")
            } else if (compileDevWasm != null) {
                hotRunWasmProvider = project.tasks.register("hotRunWasm", HotRunWasmTask::class.java) {
                    description = "Runs the unbundled Kotlin/Wasm application via Vite dev server"
                    group = "luta"
                    dependsOn(compileDevWasm, wasmJsProcessResources, kotlinWasmNpmInstall)

                    targetName.convention("wasmJs")
                    projectName.convention(moduleName)
                    reloadMode.convention(extension.devServer.reloadMode)
                    val destDir = if (hasKmpPlugin) KmpTargetWiring.irLinkDestinationDir(compileDevWasm) else null
                    if (destDir != null) {
                        outputDirectory.convention(destDir)
                        entryModuleName.convention(moduleName)
                    } else {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/developmentExecutable/kotlin")
                        )
                    }
                    resourcesDirectory.convention(
                        resolveWebResourcesDir(project, "wasmJsMain", "webMain")
                    )
                    processedResourcesDirectory.convention(
                        project.layout.buildDirectory.dir("processedResources/wasmJs/main")
                    )
                    nodeModulesDirectory.convention(
                        project.rootProject.layout.buildDirectory.dir("wasm/node_modules")
                    )
                    viteWorkingDir.convention(
                        project.layout.buildDirectory.dir("luta-vite/wasmJs")
                    )
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    compileTaskPath.convention(
                        if (project.path == ":") ":compileDevelopmentExecutableKotlinWasmJs"
                        else "${project.path}:compileDevelopmentExecutableKotlinWasmJs"
                    )
                    userViteConfigFile.convention(project.layout.projectDirectory.file("vite.config.mjs"))
                    watchedSourceDirs.convention(initialWatchedDirs)
                    port.convention(extension.devServer.port)
                    viteVersion.convention(extension.devServer.viteVersion)
                }
            } else {
                project.tasks.register("hotRunWasm") {
                    description = "Runs the unbundled Kotlin/Wasm application via Vite dev server"
                    group = "luta"
                    doLast {
                        throw GradleException(
                            """
                            |FAILURE: Cannot execute task :hotRunWasm.
                            |Reason: Kotlin target 'wasmJs' is not configured in this project.
                            |Fix: Add 'wasmJs { browser(); binaries.executable() }' to build.gradle.kts, or execute './gradlew hotRunJs'.
                            """.trimMargin()
                        )
                    }
                }
            }

            if (hotRunJsProvider != null || hotRunWasmProvider != null) {
                project.gradle.projectsEvaluated {
                    val allDirs = collectTransitiveProjectSourceDirs(project)
                    hotRunJsProvider?.configure { watchedSourceDirs.convention(allDirs) }
                    hotRunWasmProvider?.configure { watchedSourceDirs.convention(allDirs) }
                }
            }

            if (compileDevWasm != null) {
                // Direct Vite dev server runner without continuous recompilation loop
                project.tasks.register("wasmJsViteRun", WasmJsViteRunTask::class.java) {
                    description = "Runs the compiled Kotlin/Wasm application via Vite dev server without continuous recompilation"
                    group = "luta"
                    dependsOn(compileDevWasm, wasmJsProcessResources, kotlinWasmNpmInstall)

                    projectName.convention(moduleName)
                    val destDir = if (hasKmpPlugin) KmpTargetWiring.irLinkDestinationDir(compileDevWasm) else null
                    if (destDir != null) {
                        outputDirectory.convention(destDir)
                        entryModuleName.convention(moduleName)
                    } else {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/developmentExecutable/kotlin")
                        )
                    }
                    resourcesDirectory.convention(
                        resolveWebResourcesDir(project, "wasmJsMain", "webMain")
                    )
                    processedResourcesDirectory.convention(
                        project.layout.buildDirectory.dir("processedResources/wasmJs/main")
                    )
                    nodeModulesDirectory.convention(
                        project.rootProject.layout.buildDirectory.dir("wasm/node_modules")
                    )
                    viteWorkingDir.convention(
                        project.layout.buildDirectory.dir("luta-vite/wasmJs-direct")
                    )
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    userViteConfigFile.convention(project.layout.projectDirectory.file("vite.config.mjs"))
                    port.convention(extension.devServer.port)
                    viteVersion.convention(extension.devServer.viteVersion)
                }
            }

            // 6. Register validateWasmBinary & wasmJsViteDistribution (production bundling via Vite 8 + Rolldown)
            if (compileProdWasm != null) {
                val prodSyncWasm = project.tasks.findByName("wasmJsProductionExecutableCompileSync")
                val prodOptWasm = project.tasks.findByName("compileProductionExecutableKotlinWasmJsOptimize")
                val wasmNodeSetupTasks = if (hasKmpPlugin) KmpTargetWiring.wasmNodeJsSetupTasks(project) else emptyList<Any>()
                val wasmNodeExecutable = if (hasKmpPlugin) KmpTargetWiring.wasmNodeJsExecutable(project) else null

                val validateWasmBinaryProvider = project.tasks.register("validateWasmBinary", ValidateWasmBinaryTask::class.java) {
                    description = "Validates production WebAssembly bytecode, import/export closure, and zero-Skiko invariant"
                    group = "verification"
                    dependsOn(prodSyncWasm ?: prodOptWasm ?: compileProdWasm)
                    wasmNodeSetupTasks.forEach { dependsOn(it) }

                    projectName.convention(moduleName)
                    optimizationMode.convention(activeOptimization)
                    if (prodSyncWasm != null) {
                        wasmDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/productionExecutable/optimized")
                        )
                    } else if (prodOptWasm != null) {
                        val optOutDir = if (hasKmpPlugin) KmpTargetWiring.binaryenOutputDir(prodOptWasm) else null
                        if (optOutDir != null) {
                            wasmDirectory.convention(optOutDir)
                        } else {
                            wasmDirectory.convention(
                                project.layout.buildDirectory.dir("compileSync/wasmJs/main/productionExecutable/optimized")
                            )
                        }
                    } else {
                        val linkDir = if (hasKmpPlugin) KmpTargetWiring.irLinkDestinationDir(compileProdWasm) else null
                        if (linkDir != null) {
                            wasmDirectory.convention(linkDir)
                        } else {
                            wasmDirectory.convention(
                                project.layout.buildDirectory.dir("compileSync/wasmJs/main/productionExecutable/kotlin")
                            )
                        }
                    }
                    if (wasmNodeExecutable != null) {
                        nodeExecutable.convention(wasmNodeExecutable)
                    }
                    workingDirectory.convention(
                        project.layout.buildDirectory.dir("luta/wasm-validate")
                    )
                    reportFile.convention(
                        project.layout.buildDirectory.file("reports/luta/wasm-validation.json")
                    )
                }

                project.tasks.register("wasmJsViteDistribution", WasmJsViteDistributionTask::class.java) {
                    description = "Bundles the production Kotlin/Wasm application via Vite 8 + Rolldown"
                    group = "luta"
                    dependsOn(
                        prodSyncWasm ?: prodOptWasm ?: compileProdWasm,
                        wasmJsProcessResources,
                        kotlinWasmNpmInstall,
                        validateWasmBinaryProvider
                    )

                    projectName.convention(moduleName)
                    entryModuleName.convention(moduleName)
                    if (prodOptWasm != null || prodSyncWasm != null) {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/productionExecutable/optimized")
                        )
                    } else {
                        val destDir = if (hasKmpPlugin) KmpTargetWiring.irLinkDestinationDir(compileProdWasm) else null
                        if (destDir != null) {
                            outputDirectory.convention(destDir)
                        } else {
                            outputDirectory.convention(
                                project.layout.buildDirectory.dir("compileSync/wasmJs/main/productionExecutable/kotlin")
                            )
                        }
                    }
                    resourcesDirectory.convention(
                        resolveWebResourcesDir(project, "wasmJsMain", "webMain")
                    )
                    processedResourcesDirectory.convention(
                        project.layout.buildDirectory.dir("processedResources/wasmJs/main")
                    )
                    nodeModulesDirectory.convention(
                        project.rootProject.layout.buildDirectory.dir("wasm/node_modules")
                    )
                    viteWorkingDir.convention(
                        project.layout.buildDirectory.dir("luta-vite/wasmJs-dist")
                    )
                    distributionDirectory.convention(
                        project.layout.buildDirectory.dir("dist/wasmJs/vite")
                    )
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    viteVersion.convention(extension.devServer.viteVersion)
                    emitAssetManifest.convention(activeEmitAssetManifest)
                }

                project.tasks.matching { it.name == "wasmJsBrowserDistribution" }.configureEach {
                    dependsOn(validateWasmBinaryProvider)
                }
            } else {
                project.tasks.register("validateWasmBinary") {
                    description = "Validates production WebAssembly bytecode, import/export closure, and zero-Skiko invariant"
                    group = "verification"
                    doLast {
                        throw GradleException(
                            """
                            |FAILURE: Cannot execute task :validateWasmBinary.
                            |Reason: Kotlin target 'wasmJs' with binaries.executable() is required for WebAssembly binary validation.
                            |Fix: Add 'wasmJs { browser(); binaries.executable() }' to build.gradle.kts.
                            """.trimMargin()
                        )
                    }
                }
            }

            // 7. Register verifyWebParity (JS vs Wasm DOM/rect/style/pixel parity gate)
            if (compileDevJs != null && compileDevWasm != null) {
                val playwrightVersionOverride = project.providers.gradleProperty("luta.parity.playwrightVersion").orNull
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val jsResDir = resolveWebResourcesDir(project, "jsMain", "webMain", "wasmJsMain")
                val wasmResDir = resolveWebResourcesDir(project, "wasmJsMain", "webMain")
                project.tasks.register("verifyWebParity", VerifyWebParityTask::class.java) {
                    description = "Verifies JS vs Wasm DOM structure, geometry, computed style, and pixel parity in headless Chromium"
                    group = "verification"
                    dependsOn(
                        compileDevJs,
                        compileDevWasm,
                        jsProcessResources,
                        wasmJsProcessResources,
                        kotlinNpmInstall,
                        kotlinWasmNpmInstall
                    )

                    projectName.convention(moduleName)
                    val jsDestDir = if (hasKmpPlugin) KmpTargetWiring.irLinkDestinationDir(compileDevJs) else null
                    if (jsDestDir != null) {
                        jsOutputDirectory.convention(jsDestDir)
                        entryModuleName.convention(moduleName)
                    } else {
                        jsOutputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/js/main/developmentExecutable/kotlin")
                        )
                    }

                    val wasmDestDir = if (hasKmpPlugin) KmpTargetWiring.irLinkDestinationDir(compileDevWasm) else null
                    if (wasmDestDir != null) {
                        wasmOutputDirectory.convention(wasmDestDir)
                        entryModuleName.convention(moduleName)
                    } else {
                        wasmOutputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/developmentExecutable/kotlin")
                        )
                    }

                    jsResourcesDirectory.convention(jsResDir)
                    wasmResourcesDirectory.convention(wasmResDir)
                    jsProcessedResourcesDirectory.convention(
                        project.layout.buildDirectory.dir("processedResources/js/main")
                    )
                    wasmProcessedResourcesDirectory.convention(
                        project.layout.buildDirectory.dir("processedResources/wasmJs/main")
                    )
                    jsProcessedResourcesInputs.from(jsProcessResources)
                    wasmProcessedResourcesInputs.from(wasmJsProcessResources)
                    webResourceInputs.from(jsResDir.asFileTree, wasmResDir.asFileTree)
                    jsNodeModulesDirectory.convention(
                        project.rootProject.layout.buildDirectory.dir("js/node_modules")
                    )
                    wasmNodeModulesDirectory.convention(
                        project.rootProject.layout.buildDirectory.dir("wasm/node_modules")
                    )
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    workingDirectory.convention(
                        project.layout.buildDirectory.dir("luta/parity")
                    )
                    reportDirectory.convention(
                        project.layout.buildDirectory.dir("reports/luta/web-parity")
                    )
                    viewportWidth.convention(1280)
                    viewportHeight.convention(800)
                    deviceScaleFactor.convention(1.0)
                    rectTolerancePx.convention(0.1)
                    maxPixelDiffPercent.convention(0.0)
                    timeoutMs.convention(30000)
                    playwrightVersion.convention(
                        playwrightVersionOverride ?: VerifyWebParityTask.DEFAULT_PLAYWRIGHT_VERSION
                    )
                }
            } else {
                project.tasks.register("verifyWebParity") {
                    description = "Verifies JS vs Wasm DOM structure, geometry, computed style, and pixel parity in headless Chromium"
                    group = "verification"
                    doLast {
                        throw GradleException(
                            """
                            |FAILURE: Cannot execute task :verifyWebParity.
                            |Reason: Both Kotlin 'js' and 'wasmJs' browser executable targets are required for dual-target web parity verification.
                            |Fix: Configure both 'js { browser(); binaries.executable() }' and 'wasmJs { browser(); binaries.executable() }' in build.gradle.kts.
                            """.trimMargin()
                        )
                    }
                }
            }

            // 8. Register verifyCanvasParity (DOM vs. Skia Canvas visual/behavioral parity oracle)
            if (compileProdWasm != null) {
                val playwrightVersionOverride = project.providers.gradleProperty("luta.parity.playwrightVersion").orNull
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val viewportsOverride = project.providers.gradleProperty("luta.canvasParity.viewports").orNull
                    ?.split(",")
                    ?.map { it.trim().lowercase() }
                    ?.filter { it.isNotEmpty() }
                    ?.takeIf { it.isNotEmpty() }
                val dprsOverride = project.providers.gradleProperty("luta.canvasParity.dprs").orNull
                    ?.split(",")
                    ?.mapNotNull { it.trim().toDoubleOrNull() }
                    ?.filter { it > 0.0 }
                    ?.takeIf { it.isNotEmpty() }
                val queryOverride = project.providers.gradleProperty("luta.canvasParity.query").orNull?.trim()
                val refreshOverride = project.providers.gradleProperty("luta.canvasParity.refresh").orNull
                    ?.trim()
                    ?.equals("true", ignoreCase = true) == true
                val baselineDirOverride = project.providers.gradleProperty("luta.canvasParity.baselineDir").orNull
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val maxDiffPercentOverride = project.providers.gradleProperty("luta.canvasParity.maxDiffPercent").orNull
                    ?.trim()
                    ?.toDoubleOrNull()
                val browserDistTask = project.tasks.matching { it.name == "wasmJsBrowserDistribution" }

                project.tasks.register("verifyCanvasParity", VerifyCanvasParityTask::class.java) {
                    description = "Verifies Engine.DOM against an Engine.CANVAS baseline in headless Chromium and generates an HTML parity report"
                    group = "verification"
                    dependsOn(browserDistTask)

                    projectPath.convention(project.path)
                    projectName.convention(moduleName)
                    domDistributionDirectory.convention(
                        project.layout.buildDirectory.dir("dist/wasmJs/productionExecutable")
                    )
                    if (baselineDirOverride != null) {
                        canvasBaselineDirectory.convention(
                            project.layout.projectDirectory.dir(baselineDirOverride)
                        )
                    } else {
                        canvasBaselineDirectory.convention(
                            project.layout.buildDirectory.dir("luta-canvas-baseline")
                        )
                    }
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    workingDirectory.convention(
                        project.layout.buildDirectory.dir("luta/canvas-parity")
                    )
                    reportDirectory.convention(
                        project.layout.buildDirectory.dir("reports/luta/canvas-parity")
                    )
                    viewports.convention(viewportsOverride ?: listOf("desktop", "mobile"))
                    dprs.convention(dprsOverride ?: listOf(1.0, 2.0))
                    channelTolerance.convention(24)
                    if (maxDiffPercentOverride != null) {
                        maxDiffPercent.convention(maxDiffPercentOverride)
                    }
                    timeoutMs.convention(30000)
                    query.convention(queryOverride ?: "")
                    refreshCanvasBaseline.convention(refreshOverride)
                    playwrightVersion.convention(
                        playwrightVersionOverride ?: VerifyWebParityTask.DEFAULT_PLAYWRIGHT_VERSION
                    )
                }
            } else {
                project.tasks.register("verifyCanvasParity") {
                    description = "Verifies Engine.DOM against an Engine.CANVAS baseline in headless Chromium and generates an HTML parity report"
                    group = "verification"
                    doLast {
                        throw GradleException(
                            """
                            |FAILURE: Cannot execute task :verifyCanvasParity.
                            |Reason: Kotlin target 'wasmJs' with binaries.executable() is required for DOM vs. Canvas parity verification.
                            |Fix: Add 'wasmJs { browser(); binaries.executable() }' to build.gradle.kts.
                            """.trimMargin()
                        )
                    }
                }
            }
        }
    }

    private fun registerDisabledHotRunTask(project: Project, taskName: String) {
        project.tasks.register(taskName) {
            description = "Disabled by luta.devServer.reloadMode = ReloadMode.DISABLED"
            group = "luta"
            doLast {
                throw GradleException(
                    """
                    |FAILURE: Task :$taskName is disabled because luta.devServer.reloadMode is set to ReloadMode.DISABLED.
                    |Fix: Set reloadMode.set(ReloadMode.HMR) or reloadMode.set(ReloadMode.FULL_RELOAD), or run './gradlew wasmJsViteRun'.
                    """.trimMargin()
                )
            }
        }
    }
}
