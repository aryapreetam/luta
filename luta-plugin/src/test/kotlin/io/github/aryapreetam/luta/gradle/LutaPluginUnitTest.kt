package io.github.aryapreetam.luta.gradle

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LutaPluginUnitTest {

    @Test
    fun `isWebConfiguration matches only web target configurations`() {
        val targets = setOf("js", "wasmJs", "webWasm")

        assertTrue(LutaPlugin.isWebConfiguration("jsCompileClasspath", targets))
        assertTrue(LutaPlugin.isWebConfiguration("jsRuntimeClasspath", targets))
        assertTrue(LutaPlugin.isWebConfiguration("jsTestCompileClasspath", targets))
        assertTrue(LutaPlugin.isWebConfiguration("wasmJsCompileClasspath", targets))
        assertTrue(LutaPlugin.isWebConfiguration("wasmJsRuntimeClasspath", targets))
        assertTrue(LutaPlugin.isWebConfiguration("webWasmCompileClasspath", targets))

        assertFalse(LutaPlugin.isWebConfiguration("jvmCompileClasspath", targets))
        assertFalse(LutaPlugin.isWebConfiguration("desktopRuntimeClasspath", targets))
        assertFalse(LutaPlugin.isWebConfiguration("debugCompileClasspath", targets))
        assertFalse(LutaPlugin.isWebConfiguration("iosArm64CompileKlibraries", targets))
        assertFalse(LutaPlugin.isWebConfiguration("metadataCommonMainCompileClasspath", targets))
        assertFalse(LutaPlugin.isWebConfiguration("metadataWebMainCompileClasspath", targets))
        assertFalse(LutaPlugin.isWebConfiguration("jsonSchemaClasspath", targets))
    }

    @Test
    fun `isWasmSkikoConfiguration matches only wasm skiko runtime configurations`() {
        assertTrue(LutaPlugin.isWasmSkikoConfiguration("skikoRuntimeForWasm"))
        assertTrue(LutaPlugin.isWasmSkikoConfiguration("wasmJsSkikoRuntime"))

        assertFalse(LutaPlugin.isWasmSkikoConfiguration("desktopRuntimeClasspath"))
        assertFalse(LutaPlugin.isWasmSkikoConfiguration("jvmCompileClasspath"))
        assertFalse(LutaPlugin.isWasmSkikoConfiguration("skikoRuntimeForDesktop"))
    }

    @Test
    fun `generateIndexHtml gates HMR script on enableHmr`() {
        val tempDir = Files.createTempDirectory("luta-html-test").toFile()
        try {
            val entryFile = tempDir.resolve("app.mjs").apply { writeText("export {};") }

            val prodHtml = tempDir.resolve("prod/index.html")
            ViteConfigGenerator.generateIndexHtml(
                outputHtmlFile = prodHtml,
                resourcesDir = null,
                entryFile = entryFile,
                projectName = "starter",
                enableHmr = false
            )
            val prodText = prodHtml.readText()
            assertTrue(prodText.contains("""<script type="module" src="/@fs/"""))
            assertFalse(prodText.contains("import.meta.hot"))
            assertFalse(prodText.contains("luta:hmr-update"))

            val hmrHtml = tempDir.resolve("hmr/index.html")
            ViteConfigGenerator.generateIndexHtml(
                outputHtmlFile = hmrHtml,
                resourcesDir = null,
                entryFile = entryFile,
                projectName = "starter",
                enableHmr = true
            )
            val hmrText = hmrHtml.readText()
            assertTrue(hmrText.contains("import.meta.hot"))
            assertTrue(hmrText.contains("luta:hmr-update"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `generateViteConfig dispatches HMR only when enableHmr is true`() {
        val tempDir = Files.createTempDirectory("luta-vite-test").toFile()
        try {
            val entryFile = tempDir.resolve("out/app.mjs").apply {
                parentFile.mkdirs()
                writeText("export {};")
            }

            val hmrConfig = tempDir.resolve("hmr/vite.config.mjs")
            ViteConfigGenerator.generateViteConfig(
                outputConfigFile = hmrConfig,
                projectRootDir = tempDir,
                rootDir = tempDir,
                outputDir = entryFile.parentFile,
                srcDir = tempDir.resolve("src"),
                compileTaskPath = ":compileDevelopmentExecutableKotlinJs",
                port = 5173,
                ipcPort = 12345,
                entryFile = entryFile,
                enableHmr = true
            )
            val hmrConfigText = hmrConfig.readText()
            assertTrue(hmrConfigText.contains("event: 'luta:hmr-update'"))
            assertFalse(hmrConfigText.contains("type: 'full-reload'"))

            val fullReloadConfig = tempDir.resolve("reload/vite.config.mjs")
            ViteConfigGenerator.generateViteConfig(
                outputConfigFile = fullReloadConfig,
                projectRootDir = tempDir,
                rootDir = tempDir,
                outputDir = entryFile.parentFile,
                srcDir = tempDir.resolve("src"),
                compileTaskPath = ":compileDevelopmentExecutableKotlinJs",
                port = 5173,
                ipcPort = 12345,
                entryFile = entryFile,
                enableHmr = false
            )
            val fullReloadText = fullReloadConfig.readText()
            assertTrue(fullReloadText.contains("type: 'full-reload'"))
            assertFalse(fullReloadText.contains("event: 'luta:hmr-update'"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `syncPublicDir stages assets and excludes index html and skiko artifacts`() {
        val tempDir = Files.createTempDirectory("luta-public-dir-test").toFile()
        try {
            val sourceDir = tempDir.resolve("processedResources").apply { mkdirs() }
            sourceDir.resolve("index.html").writeText("<html>raw</html>")
            sourceDir.resolve("styles.css").writeText("body { margin: 0; }")
            sourceDir.resolve("skiko.wasm").writeText("stale")
            sourceDir.resolve("skiko.mjs").writeText("stale")
            val composeRes = sourceDir.resolve("composeResources/drawable").apply { mkdirs() }
            composeRes.resolve("logo.png").writeText("png")

            val publicDir = tempDir.resolve("vite/public")
            val staged = ViteConfigGenerator.syncPublicDir(
                sourceDir = sourceDir,
                publicDir = publicDir,
                excludedNames = LutaPlugin.SKIKO_STALE_FILENAMES.toSet()
            )

            assertTrue(staged != null && staged.exists())
            assertFalse(publicDir.resolve("index.html").exists())
            assertFalse(publicDir.resolve("skiko.wasm").exists())
            assertFalse(publicDir.resolve("skiko.mjs").exists())
            assertTrue(publicDir.resolve("styles.css").exists())
            assertTrue(publicDir.resolve("composeResources/drawable/logo.png").exists())

            // Re-running syncPublicDir must never delete files inside symlinked source directories
            val restaged = ViteConfigGenerator.syncPublicDir(
                sourceDir = sourceDir,
                publicDir = publicDir,
                excludedNames = LutaPlugin.SKIKO_STALE_FILENAMES.toSet()
            )
            assertTrue(restaged != null && restaged.exists())
            assertTrue(sourceDir.resolve("composeResources/drawable/logo.png").exists())
            assertTrue(publicDir.resolve("composeResources/drawable/logo.png").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `generated Vite configs wire KGP node_modules aliases and publicDir`() {
        val tempDir = Files.createTempDirectory("luta-vite-npm-test").toFile()
        try {
            val outDir = tempDir.resolve("out").apply { mkdirs() }
            val nodeModulesDir = tempDir.resolve("build/wasm/node_modules").apply { mkdirs() }
            val publicDir = tempDir.resolve("vite/public").apply { mkdirs() }

            val staticConfig = tempDir.resolve("static/vite.config.mjs")
            ViteConfigGenerator.generateStaticViteConfig(
                outputConfigFile = staticConfig,
                projectRootDir = tempDir,
                rootDir = tempDir,
                outputDir = outDir,
                port = 5173,
                nodeModulesDir = nodeModulesDir,
                publicDir = publicDir
            )
            val staticText = staticConfig.readText()
            assertTrue(staticText.contains("const kgpNodeModules = '${nodeModulesDir.absolutePath.replace('\\', '/')}'"))
            assertTrue(staticText.contains("alias: kgpAliases"))
            assertTrue(staticText.contains("publicDir: '${publicDir.absolutePath.replace('\\', '/')}'"))

            val buildConfig = tempDir.resolve("dist/vite.build.config.mjs")
            ViteConfigGenerator.generateBuildConfig(
                outputConfigFile = buildConfig,
                projectRootDir = tempDir,
                rootDir = tempDir,
                outputDir = outDir,
                distDir = tempDir.resolve("dist/out"),
                nodeModulesDir = nodeModulesDir,
                publicDir = publicDir
            )
            val buildText = buildConfig.readText()
            assertTrue(buildText.contains("const kgpNodeModules = '${nodeModulesDir.absolutePath.replace('\\', '/')}'"))
            assertTrue(buildText.contains("alias: kgpAliases"))
            assertTrue(buildText.contains("publicDir: '${publicDir.absolutePath.replace('\\', '/')}'"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
