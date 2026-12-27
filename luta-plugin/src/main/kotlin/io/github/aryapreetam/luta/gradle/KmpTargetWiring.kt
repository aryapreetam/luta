package io.github.aryapreetam.luta.gradle

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink
import org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenExec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec

/**
 * Isolates Kotlin Gradle Plugin (`compileOnly`) class references so applying [LutaPlugin]
 * in a project without `org.jetbrains.kotlin.multiplatform` never triggers `NoClassDefFoundError`.
 */
internal object KmpTargetWiring {

    fun autoEnableJsEsModules(project: Project, isDomEngine: () -> Boolean) {
        val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return
        kotlinExt.targets.matching { it.platformType == KotlinPlatformType.js }.configureEach {
            if (this is KotlinJsTargetDsl && isDomEngine()) {
                useEsModules()
            }
        }
    }

    fun ensureJsEsModules(project: Project) {
        val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return
        kotlinExt.targets
            .filter { it.platformType == KotlinPlatformType.js }
            .forEach { (it as? KotlinJsTargetDsl)?.useEsModules() }
    }

    fun webTargetNames(project: Project): Set<String> {
        val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java)
        return kotlinExt?.targets
            ?.filter {
                it.platformType == KotlinPlatformType.js || it.platformType == KotlinPlatformType.wasm
            }
            ?.map { it.name }
            ?.toSet()
            .orEmpty() + setOf("js", "wasmJs")
    }

    fun enableDevIrBuildCache(project: Project) {
        project.tasks.withType(KotlinJsIrLink::class.java).configureEach {
            if (name.contains("DevelopmentExecutable", ignoreCase = true) && !name.contains("Wasm", ignoreCase = true)) {
                compilerOptions {
                    if (!freeCompilerArgs.get().contains("-Xir-build-cache")) {
                        freeCompilerArgs.add("-Xir-build-cache")
                    }
                }
            }
        }
    }

    fun configureJsIrCacheGuard(project: Project, engineName: String, cacheStamp: String) {
        val stampRoot = project.layout.buildDirectory.dir("luta/ir-cache-stamp")
        project.tasks.withType(KotlinJsIrLink::class.java).configureEach {
            val taskName = name
            val stampFileProvider = stampRoot.map { it.file("$taskName.txt") }
            inputs.property("lutaEngine", engineName)
            inputs.property("lutaCacheStamp", cacheStamp)
            doFirst {
                val stampFile = stampFileProvider.get().asFile
                val previous = if (stampFile.isFile) stampFile.readText().trim() else null
                if (previous != cacheStamp) {
                    val cacheDir = runCatching { rootCacheDirectory.orNull?.asFile }.getOrNull()
                    if (cacheDir != null && cacheDir.exists()) {
                        cacheDir.deleteRecursively()
                    }
                    stampFile.parentFile.mkdirs()
                    stampFile.writeText(cacheStamp)
                }
            }
        }
    }

    private val SAFE_COMMON_BINARYEN_ARGS = listOf(
        "--enable-gc",
        "--enable-reference-types",
        "--enable-exception-handling",
        "--enable-bulk-memory",
        "--enable-stack-switching",
        "--enable-multivalue",
        "--enable-nontrapping-float-to-int",
        "--no-inline=kotlin.wasm.internal.throwValue",
        "--no-inline=kotlin.wasm.internal.getKotlinException",
        "--no-inline=kotlin.wasm.internal.jsToKotlinStringAdapter",
        "--inline-functions-with-loops"
    )

    private val SAFE_SINGLE_MODULE_BINARYEN_ARGS = SAFE_COMMON_BINARYEN_ARGS + listOf(
        "--closed-world",
        "--type-ssa",
        "-O3", "-O3", "--gufa", "-O3", "--type-merging", "-O3", "-Oz"
    )

    private val SAFE_MULTIMODULE_BINARYEN_ARGS = SAFE_COMMON_BINARYEN_ARGS + listOf(
        "-O3", "-O3", "-O3"
    )

    fun configureBinaryenOptimization(project: Project, optimization: Optimization) {
        project.tasks.withType(BinaryenExec::class.java).configureEach {
            when (optimization) {
                Optimization.Safe -> {
                    val safeArgsProvider = inputFiles.elements.map { files ->
                        if (files.size <= 1) SAFE_SINGLE_MODULE_BINARYEN_ARGS
                        else SAFE_MULTIMODULE_BINARYEN_ARGS
                    }
                    binaryenArguments.set(safeArgsProvider)
                }
                Optimization.Aggressive -> {
                    binaryenArguments.addAll("--strip-producers", "--converge")
                }
            }
        }
    }

    fun irLinkDestinationDir(task: Any?): Provider<Directory>? {
        return (task as? KotlinJsIrLink)?.destinationDirectory
    }

    fun binaryenOutputDir(task: Any?): Provider<Directory>? {
        return (task as? BinaryenExec)?.outputDirectory
    }

    fun wasmNodeJsExecutable(project: Project): Provider<String>? {
        val spec = project.extensions.findByType(WasmNodeJsEnvSpec::class.java)
            ?: project.rootProject.extensions.findByType(WasmNodeJsEnvSpec::class.java)
        return spec?.executable
    }

    fun wasmNodeJsSetupTasks(project: Project): List<Any> {
        val rootTasks = project.rootProject.tasks.matching {
            it.name == "wasmNodeJsSetup" || it.name == "kotlinWasmNodeJsSetup"
        }
        val localTasks = project.tasks.matching {
            it.name == "wasmNodeJsSetup" || it.name == "kotlinWasmNodeJsSetup"
        }
        return listOf(rootTasks, localTasks)
    }
}
