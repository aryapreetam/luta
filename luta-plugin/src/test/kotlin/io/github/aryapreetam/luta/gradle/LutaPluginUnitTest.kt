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
}
