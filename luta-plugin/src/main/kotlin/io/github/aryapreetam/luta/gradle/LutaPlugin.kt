package io.github.aryapreetam.luta.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Property
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink

enum class Engine {
    DOM,
    CANVAS
}

abstract class LutaExtension {
    abstract val engine: Property<Engine>
    abstract val vitePort: Property<Int>
    abstract val viteVersion: Property<String>
}

class LutaPlugin : Plugin<Project> {
    companion object {
        val LUTA_MODULES = setOf(
            "ui", "ui-wasm-js", "ui-js",
            "ui-graphics", "ui-graphics-wasm-js", "ui-graphics-js",
            "ui-text", "ui-text-wasm-js", "ui-text-js",
            "ui-unit", "ui-unit-wasm-js", "ui-unit-js",
            "ui-geometry", "ui-geometry-wasm-js", "ui-geometry-js",
            "ui-util", "ui-util-wasm-js", "ui-util-js"
        )
    }

    override fun apply(project: Project) {
        val extension = project.extensions.create("luta", LutaExtension::class.java).apply {
            engine.convention(Engine.DOM)
            vitePort.convention(5173)
            viteVersion.convention("8.3.4")
        }

        // Auto-configure useEsModules() on Kotlin/JS target when engine is DOM
        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java)
            kotlinExt?.targets?.matching { it.name == "js" }?.configureEach {
                if (this is KotlinJsTargetDsl) {
                    if (extension.engine.getOrElse(Engine.DOM) == Engine.DOM) {
                        useEsModules()
                    }
                }
            }
        }

        project.afterEvaluate {
            if (extension.engine.get() != Engine.DOM) {
                // When engine is CANVAS, do not exclude Skiko or register Luta DOM tasks
                return@afterEvaluate
            }

            // 1. Dependency substitution & Skiko exclusion for DOM engine
            project.configurations.all {
                exclude(mapOf("group" to "org.jetbrains.skiko"))

                resolutionStrategy {
                    cacheChangingModulesFor(0, "seconds")
                    eachDependency {
                        if (requested.group == "org.jetbrains.compose.ui" && requested.name in LUTA_MODULES) {
                            useVersion("1.10.1-luta-SNAPSHOT")
                        }
                        if (requested.group == "org.jetbrains.compose.runtime") {
                            useVersion("1.10.1")
                        }
                    }
                }
            }

            // 2. Auto-inject useEsModules() if not already triggered
            val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java)
            (kotlinExt?.targets?.findByName("js") as? KotlinJsTargetDsl)?.useEsModules()

            // 3. Optimize JS IR development linking performance
            project.tasks.withType(KotlinJsIrLink::class.java).configureEach {
                if (name.contains("DevelopmentExecutable", ignoreCase = true)) {
                    compilerOptions {
                        if (!freeCompilerArgs.get().contains("-Xir-build-cache")) {
                            freeCompilerArgs.add("-Xir-build-cache")
                        }
                    }
                }
            }

            val compileDevJs = project.tasks.findByName("compileDevelopmentExecutableKotlinJs")
            val compileDevWasm = project.tasks.findByName("compileDevelopmentExecutableKotlinWasmJs")
            val compileProdWasm = project.tasks.findByName("compileProductionExecutableKotlinWasmJs")

            // 4. Register hotRunJs
            if (compileDevJs != null) {
                project.tasks.register("hotRunJs", HotRunJsTask::class.java) {
                    description = "Runs the unbundled Kotlin/JS application via Vite dev server with sub-second hot reload"
                    group = "luta"
                    dependsOn(compileDevJs)

                    targetName.convention("js")
                    if (compileDevJs is KotlinJsIrLink) {
                        outputDirectory.convention(compileDevJs.destinationDirectory)
                        entryModuleName.convention(project.name)
                    } else {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/js/main/developmentExecutable/kotlin")
                        )
                    }
                    val jsRes = project.layout.projectDirectory.dir("src/jsMain/resources")
                    val wasmRes = project.layout.projectDirectory.dir("src/wasmJsMain/resources")
                    resourcesDirectory.convention(
                        if (jsRes.asFile.exists()) jsRes else wasmRes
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
                    port.convention(extension.vitePort)
                    viteVersion.convention(extension.viteVersion)
                }
            } else {
                project.tasks.register("hotRunJs") {
                    description = "Runs the unbundled Kotlin/JS application via Vite dev server with sub-second hot reload"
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

            // 5. Register hotRunWasm
            if (compileDevWasm != null) {
                project.tasks.register("hotRunWasm", HotRunWasmTask::class.java) {
                    description = "Runs the unbundled Kotlin/Wasm application via Vite dev server"
                    group = "luta"
                    dependsOn(compileDevWasm)

                    targetName.convention("wasmJs")
                    if (compileDevWasm is KotlinJsIrLink) {
                        outputDirectory.convention(compileDevWasm.destinationDirectory)
                        entryModuleName.convention(project.name)
                    } else {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/developmentExecutable/kotlin")
                        )
                    }
                    resourcesDirectory.convention(
                        project.layout.projectDirectory.dir("src/wasmJsMain/resources")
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
                    port.convention(extension.vitePort)
                    viteVersion.convention(extension.viteVersion)
                }

                // Direct Vite dev server runner without continuous recompilation loop
                project.tasks.register("wasmJsViteRun", WasmJsViteRunTask::class.java) {
                    description = "Runs the compiled Kotlin/Wasm application via Vite dev server without continuous recompilation"
                    group = "luta"
                    dependsOn(compileDevWasm)

                    if (compileDevWasm is KotlinJsIrLink) {
                        outputDirectory.convention(compileDevWasm.destinationDirectory)
                        entryModuleName.convention(project.name)
                    } else {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/developmentExecutable/kotlin")
                        )
                    }
                    resourcesDirectory.convention(
                        project.layout.projectDirectory.dir("src/wasmJsMain/resources")
                    )
                    viteWorkingDir.convention(
                        project.layout.buildDirectory.dir("luta-vite/wasmJs-direct")
                    )
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    userViteConfigFile.convention(project.layout.projectDirectory.file("vite.config.mjs"))
                    port.convention(extension.vitePort)
                    viteVersion.convention(extension.viteVersion)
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

            // 6. Register wasmJsViteDistribution (production bundling via Vite 8 + Rolldown)
            if (compileProdWasm != null) {
                project.tasks.register("wasmJsViteDistribution", WasmJsViteDistributionTask::class.java) {
                    description = "Bundles the production Kotlin/Wasm application via Vite 8 + Rolldown"
                    group = "luta"
                    dependsOn(compileProdWasm)

                    if (compileProdWasm is KotlinJsIrLink) {
                        outputDirectory.convention(compileProdWasm.destinationDirectory)
                        entryModuleName.convention(project.name)
                    } else {
                        outputDirectory.convention(
                            project.layout.buildDirectory.dir("compileSync/wasmJs/main/productionExecutable/kotlin")
                        )
                    }
                    resourcesDirectory.convention(
                        project.layout.projectDirectory.dir("src/wasmJsMain/resources")
                    )
                    viteWorkingDir.convention(
                        project.layout.buildDirectory.dir("luta-vite/wasmJs-dist")
                    )
                    distributionDirectory.convention(
                        project.layout.buildDirectory.dir("dist/wasmJs/vite")
                    )
                    projectRootDir.convention(project.layout.projectDirectory)
                    rootDir.convention(project.rootProject.layout.projectDirectory)
                    viteVersion.convention(extension.viteVersion)
                }
            }
        }
    }
}
