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
                val hasVerifyWebParity = tasks.names.contains("verifyWebParity")
                doLast {
                    println("WASM_EXCLUDES=" + wasmExcludesSkiko.get())
                    println("HAS_HOT_RUN_JS=" + hasHotRunJs)
                    println("HAS_VERIFY_WEB_PARITY=" + hasVerifyWebParity)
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
            assertTrue(result.output.contains("HAS_VERIFY_WEB_PARITY=false"))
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
                val hasVerifyWebParity = tasks.names.contains("verifyWebParity")
                doLast {
                    println("JVM_EXCLUDES=" + jvmExcludes.get())
                    println("WASM_EXCLUDES=" + wasmExcludes.get())
                    println("JS_EXCLUDES=" + jsExcludes.get())
                    println("META_EXCLUDES=" + metadataExcludes.get())
                    println("HAS_HOT_RUN_JS=" + hasHotRunJs)
                    println("HAS_HOT_RUN_WASM=" + hasHotRunWasm)
                    println("HAS_WASM_VITE_DIST=" + hasWasmViteDist)
                    println("HAS_VERIFY_WEB_PARITY=" + hasVerifyWebParity)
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
            assertTrue(result.output.contains("HAS_VERIFY_WEB_PARITY=true"))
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

    @Test
    fun `verifyWebParity fails fast when only wasmJs target is configured`() {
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
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    browser()
                    binaries.executable()
                }
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyWebParity")
                .buildAndFail()

            assertTrue(result.output.contains("Both Kotlin 'js' and 'wasmJs' browser executable targets are required"))
        }
    }

    @Test
    fun `Multi-module project watches transitive ProjectDependency source dirs cleanly under configuration cache`() {
        val rootDir = Files.createTempDirectory("luta-multimodule-cc-test").toFile()
        try {
            rootDir.resolve("settings.gradle.kts").writeText(
                """
                rootProject.name = "multi-app"
                include(":app", ":shared-ui", ":design-system")
                """.trimIndent()
            )
            rootDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    kotlin("multiplatform") apply false
                    id("io.github.aryapreetam.luta") apply false
                }
                """.trimIndent()
            )
            rootDir.resolve("design-system/build.gradle.kts").apply { parentFile.mkdirs() }.writeText(
                """
                import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

                plugins {
                    kotlin("multiplatform")
                }
                repositories { mavenCentral() }
                kotlin {
                    @OptIn(ExperimentalWasmDsl::class)
                    wasmJs { browser() }
                    js { browser() }
                }
                """.trimIndent()
            )
            rootDir.resolve("shared-ui/build.gradle.kts").apply { parentFile.mkdirs() }.writeText(
                """
                import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

                plugins {
                    kotlin("multiplatform")
                }
                repositories { mavenCentral() }
                kotlin {
                    @OptIn(ExperimentalWasmDsl::class)
                    wasmJs { browser() }
                    js { browser() }
                    sourceSets {
                        commonMain.dependencies {
                            implementation(project(":design-system"))
                        }
                    }
                }
                """.trimIndent()
            )
            rootDir.resolve("app/build.gradle.kts").apply { parentFile.mkdirs() }.writeText(
                """
                import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
                import io.github.aryapreetam.luta.gradle.HotRunJsTask
                import io.github.aryapreetam.luta.gradle.HotRunWasmTask

                plugins {
                    kotlin("multiplatform")
                    id("io.github.aryapreetam.luta")
                }
                repositories { mavenCentral() }
                kotlin {
                    @OptIn(ExperimentalWasmDsl::class)
                    wasmJs {
                        browser()
                        binaries.executable()
                    }
                    js {
                        browser()
                        binaries.executable()
                    }
                    sourceSets {
                        commonMain.dependencies {
                            implementation(project(":shared-ui"))
                        }
                    }
                }

                tasks.register("verifyWatchedDirs") {
                    val jsDirs = tasks.named("hotRunJs", HotRunJsTask::class.java).flatMap { it.watchedSourceDirs }
                    val wasmDirs = tasks.named("hotRunWasm", HotRunWasmTask::class.java).flatMap { it.watchedSourceDirs }
                    doLast {
                        println("JS_WATCHED=" + jsDirs.get().joinToString("|"))
                        println("WASM_WATCHED=" + wasmDirs.get().joinToString("|"))
                    }
                }
                """.trimIndent()
            )

            val first = GradleRunner.create()
                .withProjectDir(rootDir)
                .withPluginClasspath()
                .withArguments(":app:verifyWatchedDirs", "--configuration-cache")
                .build()
            val expectedApp = rootDir.resolve("app/src").absolutePath
            val expectedShared = rootDir.resolve("shared-ui/src").absolutePath
            val expectedDesign = rootDir.resolve("design-system/src").absolutePath
            assertTrue(first.output.contains(expectedApp), "Missing :app/src in ${first.output}")
            assertTrue(first.output.contains(expectedShared), "Missing :shared-ui/src in ${first.output}")
            assertTrue(first.output.contains(expectedDesign), "Missing :design-system/src in ${first.output}")

            val second = GradleRunner.create()
                .withProjectDir(rootDir)
                .withPluginClasspath()
                .withArguments(":app:verifyWatchedDirs", "--configuration-cache")
                .build()
            assertTrue(second.output.contains("Configuration cache entry reused"), "Expected CC reuse: ${second.output}")
            assertTrue(second.output.contains(expectedShared))
            assertTrue(second.output.contains(expectedDesign))
        } finally {
            rootDir.deleteRecursively()
        }
    }

    @Test
    fun `Optimization policy defaults to Safe and Aggressive opt-in adjusts Binaryen flags cleanly`() {
        withTestProject(
            """
            import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
            import org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenExec
            import io.github.aryapreetam.luta.gradle.Optimization

            plugins {
                kotlin("multiplatform")
                id("io.github.aryapreetam.luta")
            }

            repositories {
                mavenCentral()
            }

            val optModeProp = providers.gradleProperty("testOpt")
            if (optModeProp.orNull == "Aggressive") {
                luta {
                    optimization.set(Optimization.Aggressive)
                }
            }

            kotlin {
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    browser()
                    binaries.executable()
                }
            }

            tasks.register("verifyOptimization") {
                val argsProvider = tasks.named("compileProductionExecutableKotlinWasmJsOptimize", BinaryenExec::class.java)
                    .map { it.binaryenArguments.get().toList() }
                val hasValidate = tasks.names.contains("validateWasmBinary")
                val distDeps = tasks.named("wasmJsBrowserDistribution").map { t ->
                    t.taskDependencies.getDependencies(t).map { it.name }
                }
                doLast {
                    println("BINARYEN_ARGS=" + argsProvider.get().joinToString(" "))
                    println("HAS_VALIDATE=" + hasValidate)
                    println("DIST_HAS_VALIDATE=" + distDeps.get().contains("validateWasmBinary"))
                }
            }
            """
        ) { projectDir ->
            // 1. Default Safe mode
            val safeRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyOptimization", "--configuration-cache")
                .build()
            assertTrue(safeRes.output.contains("HAS_VALIDATE=true"))
            assertTrue(safeRes.output.contains("DIST_HAS_VALIDATE=true"))
            assertTrue(safeRes.output.contains("--enable-gc"))
            assertTrue(safeRes.output.contains("-Oz"))
            assertFalse(safeRes.output.contains("--fast-math"))
            assertFalse(safeRes.output.contains("--traps-never-happen"))

            // 2. Opt-in Aggressive via DSL
            val aggDslRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyOptimization", "-PtestOpt=Aggressive", "--configuration-cache")
                .build()
            assertTrue(aggDslRes.output.contains("--fast-math"))
            assertTrue(aggDslRes.output.contains("--strip-producers"))
            assertTrue(aggDslRes.output.contains("--converge"))

            // 3. Opt-in Aggressive via CLI property override
            val aggPropRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyOptimization", "-Pluta.optimization=Aggressive", "--configuration-cache")
                .build()
            assertTrue(aggPropRes.output.contains("--fast-math"))
            assertTrue(aggPropRes.output.contains("--strip-producers"))
            assertTrue(aggPropRes.output.contains("--converge"))
        }
    }

    @Test
    fun `Engine CANVAS omits validateWasmBinary, rejects explicit optimization, and invalid luta optimization fails fast`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.Engine
            import io.github.aryapreetam.luta.gradle.Optimization

            plugins {
                id("io.github.aryapreetam.luta")
            }

            luta {
                engine.set(Engine.CANVAS)
                optimization.set(Optimization.Safe)
            }
            """
        ) { projectDir ->
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks")
                .buildAndFail()

            assertTrue(result.output.contains("luta.optimization cannot be configured when engine = Engine.CANVAS"))
        }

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
                .withArguments("tasks", "-Pluta.optimization=TURBO")
                .buildAndFail()

            assertTrue(result.output.contains("Invalid -Pluta.optimization='TURBO'. Expected Safe or Aggressive."))
        }
    }

    @Test
    fun `KotlinJsIrLink tracks Luta engine and coreVersion inputs across DOM and CANVAS`() {
        withTestProject(
            """
            plugins {
                kotlin("multiplatform")
                id("io.github.aryapreetam.luta")
            }

            repositories {
                mavenCentral()
            }

            kotlin {
                js {
                    browser()
                    binaries.executable()
                }
            }

            tasks.register("verifyIrLinkInputs") {
                val linkProps = tasks.named("compileDevelopmentExecutableKotlinJs").map { t ->
                    t.inputs.properties.filterKeys { it == "lutaEngine" || it == "lutaCacheStamp" }
                }
                doLast {
                    println("IR_PROPS=" + linkProps.get().toSortedMap())
                }
            }
            """
        ) { projectDir ->
            val domRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyIrLinkInputs", "-Pluta.coreVersion=0.0.3-SNAPSHOT", "--configuration-cache")
                .build()
            assertTrue(domRes.output.contains("lutaEngine=DOM"))
            assertTrue(domRes.output.contains("lutaCacheStamp=DOM|io.github.aryapreetam.luta|0.0.3-SNAPSHOT"))

            val canvasRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyIrLinkInputs", "-Pluta.engine=CANVAS", "--configuration-cache")
                .build()
            assertTrue(canvasRes.output.contains("lutaEngine=CANVAS"))
            assertTrue(canvasRes.output.contains("lutaCacheStamp=CANVAS"))
        }
    }

    @Test
    fun `Real multi-target KMP project keeps iosArm64 untouched while substituting ui-skiko and preserving ui-text on web`() {
        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.LutaPlugin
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
                iosArm64()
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

            tasks.register("verifyIosAndModules") {
                val iosConfigsExclude = configurations.matching { it.name.startsWith("iosArm64") }.let { cfgs ->
                    providers.provider {
                        cfgs.any { cfg -> cfg.excludeRules.any { it.group == "org.jetbrains.skiko" } }
                    }
                }
                val iosCompileExcludes = configurations.named("iosArm64CompileKlibraries").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val wasmExcludes = configurations.named("wasmJsCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val jsExcludes = configurations.named("jsCompileClasspath").map { cfg ->
                    cfg.excludeRules.any { it.group == "org.jetbrains.skiko" }
                }
                val hasUiSkiko = providers.provider {
                    setOf("ui-skiko", "ui-skiko-wasm-js", "ui-skiko-js").all { it in LutaPlugin.LUTA_MODULES }
                }
                val hasUiText = providers.provider {
                    setOf("ui-text", "ui-text-wasm-js", "ui-text-js").any { it in LutaPlugin.LUTA_MODULES }
                }
                doLast {
                    println("IOS_ARM64_EXCLUDES=" + (iosConfigsExclude.get() || iosCompileExcludes.get()))
                    println("WASM_EXCLUDES=" + wasmExcludes.get())
                    println("JS_EXCLUDES=" + jsExcludes.get())
                    println("LUTA_HAS_UI_SKIKO=" + hasUiSkiko.get())
                    println("LUTA_HAS_UI_TEXT=" + hasUiText.get())
                }
            }
            """
        ) { projectDir ->
            val first = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyIosAndModules", "--configuration-cache")
                .build()

            assertTrue(first.output.contains("IOS_ARM64_EXCLUDES=false"), first.output)
            assertTrue(first.output.contains("WASM_EXCLUDES=true"), first.output)
            assertTrue(first.output.contains("JS_EXCLUDES=true"), first.output)
            assertTrue(first.output.contains("LUTA_HAS_UI_SKIKO=true"), first.output)
            assertTrue(first.output.contains("LUTA_HAS_UI_TEXT=false"), first.output)

            val second = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyIosAndModules", "--configuration-cache")
                .build()

            assertTrue(second.output.contains("Configuration cache entry reused"), second.output)
            assertTrue(second.output.contains("IOS_ARM64_EXCLUDES=false"), second.output)
        }
    }

    private fun writeSyntheticComposeRuntime(repoDir: File, version: String) {
        val artifactDir = repoDir.resolve("org/jetbrains/compose/runtime/runtime/$version").apply { mkdirs() }
        artifactDir.resolve("runtime-$version.pom").writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>org.jetbrains.compose.runtime</groupId>
              <artifactId>runtime</artifactId>
              <version>$version</version>
            </project>
            """.trimIndent()
        )
        java.util.jar.JarOutputStream(artifactDir.resolve("runtime-$version.jar").outputStream()).close()
    }

    @Test
    fun `Compose version mismatch guard fails fast on wrong minor, allows escape hatch, allows patch bumps, and ignores jvm`() {
        val repoDir = Files.createTempDirectory("luta-fake-m2").toFile()
        try {
            writeSyntheticComposeRuntime(repoDir, "1.10.1")
            writeSyntheticComposeRuntime(repoDir, "1.13.1")
            val repoUri = repoDir.toURI().toString()

            fun runCase(configName: String, version: String, extraArgs: List<String> = emptyList()): Pair<Boolean, String> {
                var ok = false
                var output = ""
                withTestProject(
                    """
                    plugins {
                        id("io.github.aryapreetam.luta")
                    }

                    repositories {
                        maven { url = uri("$repoUri") }
                    }

                    val targetCfg = configurations.create("$configName")
                    dependencies {
                        add(targetCfg.name, "org.jetbrains.compose.runtime:runtime:$version")
                    }

                    tasks.register("resolveTarget") {
                        doLast {
                            println("RESOLVED=" + configurations.getByName("$configName").files.map { it.name })
                        }
                    }
                    """
                ) { projectDir ->
                    val runner = GradleRunner.create()
                        .withProjectDir(projectDir)
                        .withPluginClasspath()
                        .withArguments(listOf("resolveTarget") + extraArgs)
                    val res = try {
                        runner.build().also { ok = true }
                    } catch (ex: org.gradle.testkit.runner.UnexpectedBuildFailure) {
                        ok = false
                        ex.buildResult
                    }
                    output = res.output
                }
                return ok to output
            }

            // 1. Wrong minor (1.10.1 vs 1.13.0) on web configuration -> fail fast
            val (mismatchOk, mismatchOut) = runCase("wasmJsCompileClasspath", "1.10.1")
            assertFalse(mismatchOk, "Expected 1.10.1 mismatch to fail fast:\n$mismatchOut")
            assertTrue(mismatchOut.contains("1.10.1"), mismatchOut)
            assertTrue(mismatchOut.contains("1.13"), mismatchOut)
            assertTrue(mismatchOut.contains("-Pluta.allowComposeVersionMismatch=true"), mismatchOut)

            // 2. Escape hatch allows mismatch with warning
            val (bypassOk, bypassOut) = runCase(
                "wasmJsCompileClasspath",
                "1.10.1",
                listOf("-Pluta.allowComposeVersionMismatch=true")
            )
            assertTrue(bypassOk, "Expected escape hatch to allow 1.10.1:\n$bypassOut")
            assertTrue(bypassOut.contains("[luta] WARNING: Incompatible Compose Multiplatform version detected"), bypassOut)

            // 3. Patch bump on same minor (1.13.1 vs 1.13.0) -> succeeds without escape hatch
            val (patchOk, patchOut) = runCase("wasmJsCompileClasspath", "1.13.1")
            assertTrue(patchOk, "Expected 1.13.1 patch bump to pass:\n$patchOut")
            assertFalse(patchOut.contains("Incompatible Compose Multiplatform version"), patchOut)

            // 4. Non-web configuration (jvmCompileClasspath) -> untouched even with 1.10.1
            val (jvmOk, jvmOut) = runCase("jvmCompileClasspath", "1.10.1")
            assertTrue(jvmOk, "Expected jvmCompileClasspath to stay untouched:\n$jvmOut")
        } finally {
            repoDir.deleteRecursively()
        }
    }

    @Test
    fun `emitAssetManifest defaults false, honors DSL and CLI override under CC, and rejects Engine CANVAS`() {
        withTestProject(
            """
            import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
            import io.github.aryapreetam.luta.gradle.WasmJsViteDistributionTask

            plugins {
                kotlin("multiplatform")
                id("io.github.aryapreetam.luta")
            }

            repositories { mavenCentral() }

            val dslManifest = providers.gradleProperty("testDslManifest")
            if (dslManifest.orNull == "true") {
                luta {
                    emitAssetManifest.set(true)
                }
            }

            kotlin {
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    browser()
                    binaries.executable()
                }
            }

            tasks.register("verifyManifestFlag") {
                val flag = tasks.named("wasmJsViteDistribution", WasmJsViteDistributionTask::class.java)
                    .flatMap { it.emitAssetManifest }
                doLast {
                    println("EMIT_MANIFEST=" + flag.get())
                }
            }
            """
        ) { projectDir ->
            val defaultRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyManifestFlag", "--configuration-cache")
                .build()
            assertTrue(defaultRes.output.contains("EMIT_MANIFEST=false"), defaultRes.output)

            val dslRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyManifestFlag", "-PtestDslManifest=true", "--configuration-cache")
                .build()
            assertTrue(dslRes.output.contains("EMIT_MANIFEST=true"), dslRes.output)

            val cliRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyManifestFlag", "-Pluta.emitAssetManifest=true", "--configuration-cache")
                .build()
            assertTrue(cliRes.output.contains("EMIT_MANIFEST=true"), cliRes.output)
        }

        withTestProject(
            """
            import io.github.aryapreetam.luta.gradle.Engine

            plugins {
                id("io.github.aryapreetam.luta")
            }

            luta {
                engine.set(Engine.CANVAS)
                emitAssetManifest.set(true)
            }
            """
        ) { projectDir ->
            val failRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks")
                .buildAndFail()
            assertTrue(failRes.output.contains("luta.emitAssetManifest cannot be configured when engine = Engine.CANVAS"), failRes.output)
        }

        withTestProject(
            """
            plugins {
                id("io.github.aryapreetam.luta")
            }
            """
        ) { projectDir ->
            val failRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks", "-Pluta.emitAssetManifest=maybe")
                .buildAndFail()
            assertTrue(failRes.output.contains("Invalid -Pluta.emitAssetManifest='maybe'. Expected true or false."), failRes.output)
        }
    }

    @Test
    fun `verifyCanvasParity registers on wasmJs target, honors CLI overrides with CC reuse, and fails without wasmJs`() {
        withTestProject(
            """
            import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
            import io.github.aryapreetam.luta.gradle.VerifyCanvasParityTask

            plugins {
                kotlin("multiplatform")
                id("io.github.aryapreetam.luta")
            }

            repositories { mavenCentral() }

            kotlin {
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    browser()
                    binaries.executable()
                }
            }

            tasks.register("inspectCanvasParityTask") {
                val taskProvider = tasks.named("verifyCanvasParity", VerifyCanvasParityTask::class.java)
                val vps = taskProvider.flatMap { it.viewports }
                val dprs = taskProvider.flatMap { it.dprs }
                val q = taskProvider.flatMap { it.query }
                val refresh = taskProvider.flatMap { it.refreshCanvasBaseline }
                val maxDiff = taskProvider.flatMap { it.maxDiffPercent }
                val baseline = taskProvider.flatMap { it.canvasBaselineDirectory }.map { it.asFile.name }
                doLast {
                    println("VPS=" + vps.get().joinToString(","))
                    println("DPRS=" + dprs.get().joinToString(","))
                    println("QUERY=" + q.get())
                    println("REFRESH=" + refresh.get())
                    println("MAX_DIFF=" + maxDiff.orNull)
                    println("BASELINE=" + baseline.get())
                }
            }
            """
        ) { projectDir ->
            val run1 = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("inspectCanvasParityTask", "--configuration-cache")
                .build()
            assertTrue(run1.output.contains("VPS=desktop,mobile"), run1.output)
            assertTrue(run1.output.contains("DPRS=1.0,2.0"), run1.output)
            assertTrue(run1.output.contains("QUERY="), run1.output)
            assertTrue(run1.output.contains("REFRESH=false"), run1.output)
            assertTrue(run1.output.contains("MAX_DIFF=null"), run1.output)
            assertTrue(run1.output.contains("BASELINE=luta-canvas-baseline"), run1.output)

            val run2 = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("inspectCanvasParityTask", "--configuration-cache")
                .build()
            assertTrue(run2.output.contains("Reusing configuration cache."), run2.output)

            val overrideRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments(
                    "inspectCanvasParityTask",
                    "-Pluta.canvasParity.viewports=desktop",
                    "-Pluta.canvasParity.dprs=2",
                    "-Pluta.canvasParity.query=?scene=torture",
                    "-Pluta.canvasParity.refresh=true",
                    "-Pluta.canvasParity.maxDiffPercent=5.5",
                    "-Pluta.canvasParity.baselineDir=custom-canvas-dist",
                    "--configuration-cache"
                )
                .build()
            assertTrue(overrideRes.output.contains("VPS=desktop"), overrideRes.output)
            assertTrue(overrideRes.output.contains("DPRS=2.0"), overrideRes.output)
            assertTrue(overrideRes.output.contains("QUERY=?scene=torture"), overrideRes.output)
            assertTrue(overrideRes.output.contains("REFRESH=true"), overrideRes.output)
            assertTrue(overrideRes.output.contains("MAX_DIFF=5.5"), overrideRes.output)
            assertTrue(overrideRes.output.contains("BASELINE=custom-canvas-dist"), overrideRes.output)
        }

        withTestProject(
            """
            plugins {
                id("io.github.aryapreetam.luta")
            }
            """
        ) { projectDir ->
            val failRes = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("verifyCanvasParity")
                .buildAndFail()
            assertTrue(failRes.output.contains("Kotlin target 'wasmJs' with binaries.executable() is required"), failRes.output)
        }
    }

    @Test
    fun `CLI engine CANVAS override coexists with DOM-only devServer, optimization, and emitAssetManifest DSL blocks`() {
        withTestProject(
            """
            import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
            import io.github.aryapreetam.luta.gradle.Optimization
            import io.github.aryapreetam.luta.gradle.ReloadMode

            plugins {
                kotlin("multiplatform")
                id("io.github.aryapreetam.luta")
            }

            repositories { mavenCentral() }

            luta {
                optimization.set(Optimization.Aggressive)
                emitAssetManifest.set(true)
                devServer {
                    reloadMode.set(ReloadMode.HMR)
                    port.set(5179)
                }
            }

            kotlin {
                @OptIn(ExperimentalWasmDsl::class)
                wasmJs {
                    browser()
                    binaries.executable()
                }
            }
            """
        ) { projectDir ->
            val res = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks", "-Pluta.engine=CANVAS")
                .build()
            assertTrue(res.output.contains("BUILD SUCCESSFUL"), res.output)
            assertFalse(res.output.contains("verifyCanvasParity"), "Expected DOM tasks skipped under -Pluta.engine=CANVAS")
        }
    }
}
