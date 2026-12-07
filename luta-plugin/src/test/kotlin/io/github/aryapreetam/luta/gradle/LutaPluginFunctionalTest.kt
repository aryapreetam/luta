package io.github.aryapreetam.luta.gradle

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LutaPluginFunctionalTest {

    private fun withTestProject(buildScript: String, block: (File) -> Unit) {
        val projectDir = Files.createTempDirectory("luta-plugin-test").toFile()
        try {
            projectDir.resolve("settings.gradle.kts").writeText(
                """
                rootProject.name = "test-app"
                """.trimIndent()
            )
            projectDir.resolve("build.gradle.kts").writeText(buildScript.trimIndent())
            block(projectDir)
        } finally {
            projectDir.deleteRecursively()
        }
    }

    @Test
    fun `Engine DOM excludes Skiko only on web configurations and leaves jvm untouched`() {
        withTestProject(
            """
            plugins {
                id("io.github.aryapreetam.luta")
            }

            configurations.create("wasmJsCompileClasspath")
            configurations.create("jsRuntimeClasspath")
            configurations.create("jvmCompileClasspath")
            configurations.create("desktopRuntimeClasspath")

            tasks.register("verifyScoping") {
                val wasmExcludesSkiko = configurations.named("wasmJsCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val jsExcludesSkiko = configurations.named("jsRuntimeClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val jvmExcludesSkiko = configurations.named("jvmCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val desktopExcludesSkiko = configurations.named("desktopRuntimeClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                doLast {
                    println("WASM_EXCLUDES=" + wasmExcludesSkiko.get())
                    println("JS_EXCLUDES=" + jsExcludesSkiko.get())
                    println("JVM_EXCLUDES=" + jvmExcludesSkiko.get())
                    println("DESKTOP_EXCLUDES=" + desktopExcludesSkiko.get())
                }
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyScoping", "--configuration-cache")
                .build()

            assertTrue(result.output.contains("WASM_EXCLUDES=true"))
            assertTrue(result.output.contains("JS_EXCLUDES=true"))
            assertTrue(result.output.contains("JVM_EXCLUDES=false"))
            assertTrue(result.output.contains("DESKTOP_EXCLUDES=false"))
        }
    }

    @Test
    fun `Engine CANVAS succeeds without devServer and registers no luta tasks`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.Engine

            plugins {
                id("io.github.aryapreetam.luta")
            }

            luta {
                engine.set(Engine.CANVAS)
            }

            configurations.create("wasmJsCompileClasspath")

            tasks.register("verifyCanvas") {
                val wasmExcludesSkiko = configurations.named("wasmJsCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val hasHotRunJs = tasks.names.contains("hotRunJs")
                doLast {
                    println("WASM_EXCLUDES=" + wasmExcludesSkiko.get())
                    println("HAS_HOT_RUN_JS=" + hasHotRunJs)
                }
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyCanvas")
                .build()

            assertTrue(result.output.contains("WASM_EXCLUDES=false"))
            assertTrue(result.output.contains("HAS_HOT_RUN_JS=false"))
        }
    }

    @Test
    fun `Engine CANVAS fails fast when devServer block is explicitly configured`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.Engine
            import io.github.aryapreetam.luta.gradle.ReloadMode

            plugins {
                id("io.github.aryapreetam.luta")
            }

            luta {
                engine.set(Engine.CANVAS)
                devServer {
                    reloadMode.set(ReloadMode.HMR)
                }
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks")
                .buildAndFail()

            assertTrue(result.output.contains("luta.devServer cannot be configured when engine = Engine.CANVAS"))
        }
    }

    @Test
    fun `Engine CANVAS fails fast when devServer property is set directly`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.Engine

            plugins {
                id("io.github.aryapreetam.luta")
            }

            luta {
                engine.set(Engine.CANVAS)
                devServer.port.set(3000)
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks")
                .buildAndFail()

            assertTrue(result.output.contains("luta.devServer cannot be configured when engine = Engine.CANVAS"))
        }
    }

    @Test
    fun `ReloadMode DISABLED gates hotRunJs with actionable diagnostic`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.ReloadMode

            plugins {
                id("io.github.aryapreetam.luta")
            }

            luta {
                devServer {
                    reloadMode.set(ReloadMode.DISABLED)
                }
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("hotRunJs")
                .buildAndFail()

            assertTrue(result.output.contains("Task :hotRunJs is disabled because luta.devServer.reloadMode is set to ReloadMode.DISABLED"))
            assertFalse(result.output.contains("Kotlin target 'js' is not configured"))
        }
    }

    @Test
    fun `Real multi-target KMP project keeps JVM untouched while scoping DOM engine to Web`() {
        withTestProject(
            """
            import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

            plugins {
                kotlin("multiplatform")
                id("io.github.aryapreetam.luta")
            }

            repositories {
                mavenCentral()
            }

            kotlin {
                jvm()
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    browser()
                    binaries.executable()
                }
                js {
                    browser()
                    binaries.executable()
                }
            }

            tasks.register("verifyKmpTargets") {
                val jvmExcludes = configurations.named("jvmCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val wasmExcludes = configurations.named("wasmJsCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val jsExcludes = configurations.named("jsCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val metadataExcludes = configurations.named("metadataCommonMainCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val hasHotRunJs = tasks.names.contains("hotRunJs")
                val hasHotRunWasm = tasks.names.contains("hotRunWasm")
                val hasWasmViteDist = tasks.names.contains("wasmJsViteDistribution")
                doLast {
                    println("JVM_EXCLUDES=" + jvmExcludes.get())
                    println("WASM_EXCLUDES=" + wasmExcludes.get())
                    println("JS_EXCLUDES=" + jsExcludes.get())
                    println("META_EXCLUDES=" + metadataExcludes.get())
                    println("HAS_HOT_RUN_JS=" + hasHotRunJs)
                    println("HAS_HOT_RUN_WASM=" + hasHotRunWasm)
                    println("HAS_WASM_VITE_DIST=" + hasWasmViteDist)
                }
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyKmpTargets", "--configuration-cache")
                .build()

            assertTrue(result.output.contains("JVM_EXCLUDES=false"))
            assertTrue(result.output.contains("WASM_EXCLUDES=true"))
            assertTrue(result.output.contains("JS_EXCLUDES=true"))
            assertTrue(result.output.contains("META_EXCLUDES=false"))
            assertTrue(result.output.contains("HAS_HOT_RUN_JS=true"))
            assertTrue(result.output.contains("HAS_HOT_RUN_WASM=true"))
            assertTrue(result.output.contains("HAS_WASM_VITE_DIST=true"))
        }
    }

    @Test
    fun `Engine DOM purges stale Skiko artifacts from web ProcessResources and Distribution without clean`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.Engine

            plugins {
                id("io.github.aryapreetam.luta")
            }

            val engineProp = providers.gradleProperty("testEngine").orElse("CANVAS")
            luta {
                engine.set(engineProp.map { Engine.valueOf(it) })
            }

            val srcRes = layout.projectDirectory.dir("src/webMain/resources")
            val processedDir = layout.buildDirectory.dir("processedResources/js/main")
            val distDir = layout.buildDirectory.dir("dist/js/developmentExecutable")

            tasks.register<Copy>("jsProcessResources") {
                from(srcRes)
                into(processedDir)
            }
            tasks.register<Sync>("jsBrowserDevelopmentExecutableDistribution") {
                dependsOn("jsProcessResources")
                from(processedDir)
                into(distDir)
            }
            """
        ) { projectDir ->
            val resDir = projectDir.resolve("src/webMain/resources").apply { mkdirs() }
            resDir.resolve("index.html").writeText("<html></html>")
            resDir.resolve("skiko.wasm").writeText("fake-wasm")
            resDir.resolve("skiko.mjs").writeText("fake-mjs")
            resDir.resolve("skikod8.mjs").writeText("fake-d8")
            resDir.resolve("js-reexport-symbols.mjs").writeText("fake-reexport")

            // 1. Run with Engine.CANVAS first so stale Skiko artifacts populate processedResources and dist
            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("jsBrowserDevelopmentExecutableDistribution", "-PtestEngine=CANVAS")
                .build()

            val distDir = projectDir.resolve("build/dist/js/developmentExecutable")
            assertTrue(distDir.resolve("skiko.wasm").exists())
            assertTrue(distDir.resolve("index.html").exists())

            // 2. Switch to Engine.DOM WITHOUT clean -> all 4 Skiko files must disappear
            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("jsBrowserDevelopmentExecutableDistribution", "-PtestEngine=DOM")
                .build()

            assertTrue(distDir.resolve("index.html").exists())
            assertFalse(distDir.resolve("skiko.wasm").exists())
            assertFalse(distDir.resolve("skiko.mjs").exists())
            assertFalse(distDir.resolve("skikod8.mjs").exists())
            assertFalse(distDir.resolve("js-reexport-symbols.mjs").exists())
            assertFalse(projectDir.resolve("build/processedResources/js/main/skiko.wasm").exists())
        }
    }

    @Test
    fun `Gradle property luta engine CANVAS overrides DSL DOM and devServer cleanly`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.Engine

            plugins {
                id("io.github.aryapreetam.luta")
            }

            luta {
                engine.set(Engine.DOM)
                devServer {
                    port.set(5173)
                }
            }

            configurations.create("wasmJsCompileClasspath")

            tasks.register("verifyOverride") {
                val wasmExcludesSkiko = configurations.named("wasmJsCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val hasHotRunJs = tasks.names.contains("hotRunJs")
                doLast {
                    println("WASM_EXCLUDES=" + wasmExcludesSkiko.get())
                    println("HAS_HOT_RUN_JS=" + hasHotRunJs)
                }
            }
            """
        ) { projectDir ->
            val domResult = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyOverride", "--configuration-cache")
                .build()
            assertTrue(domResult.output.contains("WASM_EXCLUDES=true"))
            assertTrue(domResult.output.contains("HAS_HOT_RUN_JS=true"))

            val canvasResult = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyOverride", "-Pluta.engine=CANVAS", "--configuration-cache")
                .build()
            assertTrue(canvasResult.output.contains("WASM_EXCLUDES=false"))
            assertTrue(canvasResult.output.contains("HAS_HOT_RUN_JS=false"))
        }
    }

    @Test
    fun `Invalid luta engine Gradle property fails fast with actionable message`() {
        withTestProject(
            """
            plugins {
                id("io.github.aryapreetam.luta")
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks", "-Pluta.engine=WEBGPU")
                .buildAndFail()

            assertTrue(result.output.contains("Invalid -Pluta.engine='WEBGPU'. Expected DOM or CANVAS."))
        }
    }
}
