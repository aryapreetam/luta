package io.github.aryapreetam.luta.gradle

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun `LUTA_MODULES substitutes ui, ui-graphics, and ui-skiko while leaving ui-text upstream`() {
        val expected = setOf(
            "ui", "ui-wasm-js", "ui-js",
            "ui-graphics", "ui-graphics-wasm-js", "ui-graphics-js",
            "ui-skiko", "ui-skiko-wasm-js", "ui-skiko-js"
        )
        for (mod in expected) {
            assertTrue(mod in LutaPlugin.LUTA_MODULES, "Expected '$mod' in LUTA_MODULES")
        }
        for (untouched in setOf("ui-text", "ui-text-wasm-js", "ui-text-js")) {
            assertFalse(untouched in LutaPlugin.LUTA_MODULES, "Expected '$untouched' to stay upstream")
        }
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
            assertFalse(hmrConfigText.contains("Cross-Origin-Embedder-Policy"))
            assertFalse(hmrConfigText.contains("Cross-Origin-Opener-Policy"))
            assertTrue(hmrConfigText.contains("'Cache-Control': 'no-cache'"))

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

    @Test
    fun `ParityScriptGenerator emits valid ESM script, JSON config, and accurate PNG pixel diff`() {
        val tempDir = Files.createTempDirectory("luta-parity-unit-test").toFile()
        try {
            val runnerFile = tempDir.resolve("run-parity.mjs")
            ParityScriptGenerator.generateRunnerScript(runnerFile)
            assertTrue(runnerFile.isFile)

            val configFile = tempDir.resolve("parity-config.json")
            val jsDir = tempDir.resolve("js").apply { mkdirs() }
            val wasmDir = tempDir.resolve("wasm").apply { mkdirs() }
            val reportDir = tempDir.resolve("report")
            ParityScriptGenerator.writeConfigJson(
                configFile,
                ParityRunConfig(
                    projectName = "quote\"test\\app",
                    reportDir = reportDir,
                    viewportWidth = 1280,
                    viewportHeight = 800,
                    deviceScaleFactor = 1.0,
                    rectTolerancePx = 0.1,
                    maxPixelDiffPercent = 0.0,
                    timeoutMs = 30000,
                    playwrightSearchPaths = listOf(tempDir.resolve("node_modules").absolutePath),
                    excludedResourceNames = listOf("skiko.wasm", "index.html"),
                    js = ParityTargetConfig(jsDir, "app.mjs", null, null, null),
                    wasmJs = ParityTargetConfig(wasmDir, "app.mjs", null, null, null)
                )
            )
            val cfgText = configFile.readText()
            assertTrue(cfgText.contains(""""quote\"test\\app""""))

            val isWindows = System.getProperty("os.name").lowercase().contains("windows")
            val nodeBin = if (isWindows) "node.exe" else "node"

            val syntaxProc = ProcessBuilder(nodeBin, "--check", runnerFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            val syntaxOut = syntaxProc.inputStream.bufferedReader().readText()
            assertTrue(syntaxProc.waitFor() == 0, "node --check failed: $syntaxOut")

            val helperTestFile = tempDir.resolve("test-helpers.mjs")
            val runnerUrl = runnerFile.toURI().toString()
            helperTestFile.writeText(
                """
                import assert from 'node:assert/strict';
                import { encodePngRgba, decodePng, diffPngBuffers, normalizeComputedStyle, compareSnapshots, isSkikoRuntimeUrl } from '$runnerUrl';

                const w = 4, h = 4;
                const rgbaA = new Uint8Array(w * h * 4).fill(255);
                const rgbaB = new Uint8Array(rgbaA);
                rgbaB[0] = 0; rgbaB[1] = 0; rgbaB[2] = 0;

                const pngA = encodePngRgba(w, h, rgbaA);
                const pngB = encodePngRgba(w, h, rgbaB);
                const decoded = decodePng(pngA);
                assert.equal(decoded.width, w);
                assert.equal(decoded.height, h);

                const same = diffPngBuffers(pngA, pngA);
                assert.equal(same.diffPixels, 0);
                assert.equal(same.diffPercent, 0);

                const diff = diffPngBuffers(pngA, pngB);
                assert.equal(diff.diffPixels, 1);
                assert.equal(diff.totalPixels, 16);
                const decodedDiff = decodePng(diff.diffPngBuffer);
                assert.equal(decodedDiff.width, w);

                assert.equal(
                  normalizeComputedStyle('clipPath', 'url("http://127.0.0.1:51234/#luta-clip-42")'),
                  'url("#luta-clip-N")'
                );
                assert.equal(
                  normalizeComputedStyle('fontFamily', 'luta-font-_SettingInt_wght_400_0__55416_4_-ad4d8a63, Roboto'),
                  normalizeComputedStyle('fontFamily', 'luta-font-0__SettingInt_wght_400__55416_4_-8763c5a3, Roboto')
                );

                const treeResult = compareSnapshots(
                  { tag: 'DIV', testId: 'r', role: null, aria: {}, text: 'ok', rect: { x: 0, y: 0, width: 100, height: 50 }, styles: { clipPath: 'url("#luta-clip-1")', backgroundColor: 'rgb(0, 0, 0)' }, children: [] },
                  { tag: 'DIV', testId: 'r', role: null, aria: {}, text: 'ok', rect: { x: 0.05, y: 0, width: 100, height: 50 }, styles: { clipPath: 'url("#luta-clip-9")', backgroundColor: 'rgb(0, 0, 0)' }, children: [] },
                  0.1
                );
                assert.equal(treeResult.mismatches.length, 0);
                assert.equal(isSkikoRuntimeUrl('http://127.0.0.1:8080/skiko.wasm'), true);
                assert.equal(isSkikoRuntimeUrl('http://127.0.0.1:8080/skiko.mjs'), true);
                assert.equal(isSkikoRuntimeUrl('http://127.0.0.1:8080/org.jetbrains.skiko-skiko.mjs'), true);
                assert.equal(isSkikoRuntimeUrl('http://127.0.0.1:8080/compose-multiplatform-core-compose-ui-ui-skiko.mjs'), false);
                console.log('NODE_HELPERS_OK');
                """.trimIndent() + "\n"
            )
            val helperProc = ProcessBuilder(nodeBin, helperTestFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            val helperOut = helperProc.inputStream.bufferedReader().readText()
            assertTrue(helperProc.waitFor() == 0 && helperOut.contains("NODE_HELPERS_OK"), "Node helper test failed: $helperOut")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `generateViteConfig includes additional module srcDirs and generateIndexHtml logs HMR fallback reason`() {
        val tempDir = Files.createTempDirectory("luta-multimodule-vite-test").toFile()
        try {
            val appDir = tempDir.resolve("app")
            val sharedSrc = tempDir.resolve("shared-ui/src").apply { mkdirs() }
            val designSrc = tempDir.resolve("design-system/src").apply { mkdirs() }
            val entryFile = appDir.resolve("build/out/app.mjs").apply {
                parentFile.mkdirs()
                writeText("export {};")
            }

            val viteConfig = appDir.resolve("build/luta-vite/js/vite.config.mjs")
            ViteConfigGenerator.generateViteConfig(
                outputConfigFile = viteConfig,
                projectRootDir = appDir,
                rootDir = tempDir,
                outputDir = entryFile.parentFile,
                srcDir = appDir.resolve("src"),
                additionalSrcDirs = listOf(sharedSrc, designSrc),
                compileTaskPath = ":app:compileDevelopmentExecutableKotlinJs",
                port = 5173,
                ipcPort = 23456,
                entryFile = entryFile,
                enableHmr = true
            )

            val configText = viteConfig.readText()
            assertTrue(configText.contains(sharedSrc.absolutePath.replace('\\', '/')))
            assertTrue(configText.contains(designSrc.absolutePath.replace('\\', '/')))
            assertTrue(configText.contains("for (const dir of watchedSrcDirs)"))
            assertTrue(configText.contains("server.watcher.add(dir)"))

            val indexHtml = appDir.resolve("build/luta-vite/js/index.html")
            ViteConfigGenerator.generateIndexHtml(
                outputHtmlFile = indexHtml,
                resourcesDir = null,
                entryFile = entryFile,
                projectName = "app",
                enableHmr = true
            )
            val htmlText = indexHtml.readText()
            assertTrue(htmlText.contains("Falling back to full page reload"))
            assertTrue(htmlText.contains("Missing entryPath in update payload"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun buildMinimalWasmBytes(
        importModule: String,
        importField: String,
        exportMemory: Boolean = true
    ): ByteArray {
        fun lenPrefixed(s: String): ByteArray {
            val utf8 = s.encodeToByteArray()
            return byteArrayOf(utf8.size.toByte()) + utf8
        }
        val header = byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00)
        val typeSec = byteArrayOf(0x01, 0x04, 0x01, 0x60, 0x00, 0x00)
        val importPayload = byteArrayOf(0x01) + lenPrefixed(importModule) + lenPrefixed(importField) + byteArrayOf(0x00, 0x00)
        val importSec = byteArrayOf(0x02, importPayload.size.toByte()) + importPayload
        val funcSec = byteArrayOf(0x03, 0x02, 0x01, 0x00)
        val memSec = if (exportMemory) byteArrayOf(0x05, 0x03, 0x01, 0x00, 0x01) else byteArrayOf()
        val expSec = if (exportMemory) {
            byteArrayOf(
                0x07, 0x13, 0x02,
                0x06, 'm'.code.toByte(), 'e'.code.toByte(), 'm'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'y'.code.toByte(),
                0x02, 0x00,
                0x06, '_'.code.toByte(), 's'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte(), 'r'.code.toByte(), 't'.code.toByte(),
                0x00, 0x01
            )
        } else {
            byteArrayOf(
                0x07, 0x0A, 0x01,
                0x06, '_'.code.toByte(), 's'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte(), 'r'.code.toByte(), 't'.code.toByte(),
                0x00, 0x01
            )
        }
        val codeSec = byteArrayOf(0x0A, 0x06, 0x01, 0x04, 0x00, 0x10, 0x00, 0x0B)
        return header + typeSec + importSec + funcSec + memSec + expSec + codeSec
    }

    @Test
    fun `ValidateWasmBinaryTask validator script verifies valid Wasm and rejects broken or Skiko inputs`() {
        val tempDir = Files.createTempDirectory("luta-wasm-validate-unit").toFile()
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val nodeBin = if (isWindows) "node.exe" else "node"
        try {
            val scriptFile = tempDir.resolve("validate-wasm.mjs")
            ValidateWasmBinaryTask.generateValidatorScript(scriptFile)
            assertTrue(scriptFile.isFile)

            val syntaxProc = ProcessBuilder(nodeBin, "--check", scriptFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            val syntaxOut = syntaxProc.inputStream.bufferedReader().readText()
            assertTrue(syntaxProc.waitFor() == 0, "node --check failed: $syntaxOut")

            fun runValidator(wasmDir: File, reportFile: File): Pair<Int, String> {
                val proc = ProcessBuilder(
                    nodeBin,
                    scriptFile.absolutePath,
                    wasmDir.absolutePath,
                    reportFile.absolutePath,
                    "sample-app",
                    "Safe"
                ).redirectErrorStream(true).start()
                val out = proc.inputStream.bufferedReader().readText()
                return proc.waitFor() to out
            }

            // 1. Valid minimal Wasm + complete import-object -> PASS (v8-full-instance)
            val validDir = tempDir.resolve("valid").apply { mkdirs() }
            validDir.resolve("app.wasm").writeBytes(buildMinimalWasmBytes("js_code", "ping"))
            validDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { js_code: { ping: () => {} } };\n"
            )
            val validReport = tempDir.resolve("valid-report.json")
            val (validCode, validOut) = runValidator(validDir, validReport)
            assertTrue(validCode == 0, "Expected PASS for valid Wasm, got exit=$validCode: $validOut")
            val validReportText = validReport.readText()
            assertTrue(validReportText.contains(""""status": "PASS""""))
            assertTrue(validReportText.contains(""""instantiationMode": "v8-full-instance""""))

            // 2. Corrupted/truncated Wasm bytes -> FAIL
            val corruptDir = tempDir.resolve("corrupt").apply { mkdirs() }
            corruptDir.resolve("app.wasm").writeBytes(buildMinimalWasmBytes("js_code", "ping").copyOf(12))
            corruptDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { js_code: { ping: () => {} } };\n"
            )
            val (corruptCode, corruptOut) = runValidator(corruptDir, tempDir.resolve("corrupt-report.json"))
            assertTrue(corruptCode != 0, "Expected failure on truncated Wasm")
            assertTrue(corruptOut.contains("WebAssembly.validate failed"), "Unexpected output: $corruptOut")

            // 3. Missing symbol binding in import-object -> FAIL
            val missingImpDir = tempDir.resolve("missing-imp").apply { mkdirs() }
            missingImpDir.resolve("app.wasm").writeBytes(buildMinimalWasmBytes("js_code", "ping"))
            missingImpDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { js_code: {} };\n"
            )
            val (missingCode, missingOut) = runValidator(missingImpDir, tempDir.resolve("missing-report.json"))
            assertTrue(missingCode != 0, "Expected failure on missing import symbol")
            assertTrue(missingOut.contains("Unresolved import"), "Unexpected output: $missingOut")

            // 4. Forbidden Skiko artifact and Skiko import namespace -> FAIL
            val skikoFileDir = tempDir.resolve("skiko-file").apply { mkdirs() }
            skikoFileDir.resolve("app.wasm").writeBytes(buildMinimalWasmBytes("js_code", "ping"))
            skikoFileDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { js_code: { ping: () => {} } };\n"
            )
            skikoFileDir.resolve("skiko.wasm").writeBytes(byteArrayOf(0x00))
            val (skikoFileCode, skikoFileOut) = runValidator(skikoFileDir, tempDir.resolve("skiko-file-report.json"))
            assertTrue(skikoFileCode != 0, "Expected failure when skiko.wasm exists")
            assertTrue(skikoFileOut.contains("Forbidden Skiko artifact"), "Unexpected output: $skikoFileOut")

            val skikoImpDir = tempDir.resolve("skiko-imp").apply { mkdirs() }
            skikoImpDir.resolve("app.wasm").writeBytes(buildMinimalWasmBytes("skiko", "init"))
            skikoImpDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { skiko: { init: () => {} } };\n"
            )
            val (skikoImpCode, skikoImpOut) = runValidator(skikoImpDir, tempDir.resolve("skiko-imp-report.json"))
            assertTrue(skikoImpCode != 0, "Expected failure when Wasm imports from skiko")
            assertTrue(skikoImpOut.contains("Forbidden Skiko import"), "Unexpected output: $skikoImpOut")

            // 5. Luta pure-JS org.jetbrains.skiko.readBrowserPlatformInfo glue in js_code is allowed,
            //    while unexpected js_code Skiko symbols and skiko.mjs glue references are rejected
            val shimOkDir = tempDir.resolve("shim-ok").apply { mkdirs() }
            shimOkDir.resolve("app.wasm").writeBytes(
                buildMinimalWasmBytes("js_code", "org.jetbrains.skiko.readBrowserPlatformInfo")
            )
            shimOkDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { js_code: { 'org.jetbrains.skiko.readBrowserPlatformInfo': () => '' } };\n"
            )
            val (shimOkCode, shimOkOut) = runValidator(shimOkDir, tempDir.resolve("shim-ok-report.json"))
            assertTrue(shimOkCode == 0, "Expected Luta OS shim import to pass: $shimOkOut")

            val jsCodeSkikoDir = tempDir.resolve("jscode-skiko").apply { mkdirs() }
            jsCodeSkikoDir.resolve("app.wasm").writeBytes(
                buildMinimalWasmBytes("js_code", "org.jetbrains.skiko.nativeInit")
            )
            jsCodeSkikoDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { js_code: { 'org.jetbrains.skiko.nativeInit': () => {} } };\n"
            )
            val (jsCodeSkikoCode, jsCodeSkikoOut) = runValidator(jsCodeSkikoDir, tempDir.resolve("jscode-skiko-report.json"))
            assertTrue(jsCodeSkikoCode != 0, "Expected failure for non-allowlisted js_code skiko import")
            assertTrue(jsCodeSkikoOut.contains("Forbidden Skiko import"), "Unexpected output: $jsCodeSkikoOut")

            // 6. Pure WasmGC module exporting only _start (no linear memory export, Kotlin 2.4+) -> PASS
            val noMemDir = tempDir.resolve("no-mem").apply { mkdirs() }
            noMemDir.resolve("app.wasm").writeBytes(buildMinimalWasmBytes("js_code", "ping", exportMemory = false))
            noMemDir.resolve("app.import-object.mjs").writeText(
                "export const importObject = { js_code: { ping: () => {} } };\n"
            )
            val noMemReport = tempDir.resolve("no-mem-report.json")
            val (noMemCode, noMemOut) = runValidator(noMemDir, noMemReport)
            assertTrue(noMemCode == 0, "Expected PASS for WasmGC module without memory export: $noMemOut")
            val noMemReportText = noMemReport.readText()
            assertTrue(noMemReportText.contains(""""status": "PASS""""))
            assertTrue(noMemReportText.contains(""""hasMemoryExport": false"""))
            assertTrue(noMemReportText.contains(""""hasStartExport": true"""))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `extractMajorMinor and isCompatibleComposeVersion enforce major minor compatibility`() {
        kotlin.test.assertEquals(1 to 13, LutaPlugin.extractMajorMinor("1.13.0"))
        kotlin.test.assertEquals(1 to 13, LutaPlugin.extractMajorMinor("1.13.1"))
        kotlin.test.assertEquals(1 to 13, LutaPlugin.extractMajorMinor("1.13.2-rc01"))
        kotlin.test.assertEquals(1 to 13, LutaPlugin.extractMajorMinor("1.13.0+dev5276"))
        kotlin.test.assertEquals(null, LutaPlugin.extractMajorMinor("snapshot"))
        kotlin.test.assertEquals(null, LutaPlugin.extractMajorMinor(""))

        assertTrue(LutaPlugin.isCompatibleComposeVersion("1.13.0", "1.13.0"))
        assertTrue(LutaPlugin.isCompatibleComposeVersion("1.13.1", "1.13.0"))
        assertTrue(LutaPlugin.isCompatibleComposeVersion("1.13.2-rc01", "1.13.0"))
        assertFalse(LutaPlugin.isCompatibleComposeVersion("1.10.1", "1.13.0"))
        assertFalse(LutaPlugin.isCompatibleComposeVersion("1.12.0", "1.13.0"))
        assertFalse(LutaPlugin.isCompatibleComposeVersion("1.14.0", "1.13.0"))
        assertFalse(LutaPlugin.isCompatibleComposeVersion("2.0.0", "1.13.0"))
        assertFalse(LutaPlugin.isCompatibleComposeVersion("invalid", "1.13.0"))
    }

    @Test
    fun `AssetManifestGenerator writes deterministic SHA-256 and SRI sha384 hashes excluding manifest itself`() {
        val tempDir = Files.createTempDirectory("luta-manifest-test").toFile()
        try {
            val distDir = tempDir.resolve("dist").apply { mkdirs() }
            val bFile = distDir.resolve("z.js").apply { writeText("console.log('z');\n") }
            val aFile = distDir.resolve("assets/a.wasm").apply {
                parentFile.mkdirs()
                writeBytes(byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00))
            }
            // Pre-existing manifest must be excluded from self-hashing
            distDir.resolve(AssetManifestGenerator.DEFAULT_MANIFEST_NAME).writeText("{}")

            val manifestFile = AssetManifestGenerator.generate(distDir)
            assertTrue(manifestFile.isFile)
            val text = manifestFile.readText()
            assertTrue(text.contains(""""schemaVersion": 1"""))
            assertTrue(text.contains(""""algorithm": "sha384""""))
            assertFalse(text.contains(""""luta-manifest.json":"""))

            val aIdx = text.indexOf(""""assets/a.wasm"""")
            val zIdx = text.indexOf(""""z.js"""")
            assertTrue(aIdx in 0 until zIdx, "Expected deterministic POSIX path sorting:\n$text")

            fun expectedSha256(file: File): String =
                java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                    .joinToString("") { "%02x".format(it) }

            fun expectedSri(file: File): String =
                "sha384-" + java.util.Base64.getEncoder().encodeToString(
                    java.security.MessageDigest.getInstance("SHA-384").digest(file.readBytes())
                )

            assertTrue(text.contains(""""sha256": "${expectedSha256(aFile)}""""))
            assertTrue(text.contains(""""integrity": "${expectedSri(aFile)}""""))
            assertTrue(text.contains(""""sha256": "${expectedSha256(bFile)}""""))
            assertTrue(text.contains(""""integrity": "${expectedSri(bFile)}""""))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `ViteConfigGenerator generateIndexHtml preserves PWA and COI scripts while replacing app bundle script`() {
        val tempDir = Files.createTempDirectory("luta-vite-html-test").toFile()
        try {
            val resourcesDir = tempDir.resolve("resources").apply { mkdirs() }
            resourcesDir.resolve("index.html").writeText(
                """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <link rel="manifest" href="manifest.webmanifest">
                    <script src="coi-serviceworker.js"></script>
                    <script src="https://example.com/analytics.js"></script>
                </head>
                <body>
                    <div id="root"></div>
                    <script src="sw-register.js"></script>
                    <script src="nowinandroid.js"></script>
                </body>
                </html>
                """.trimIndent()
            )
            val entryFile = tempDir.resolve("dist/app.mjs").apply {
                parentFile.mkdirs()
                writeText("export {};")
            }
            val outputHtml = tempDir.resolve("out/index.html")
            ViteConfigGenerator.generateIndexHtml(
                outputHtmlFile = outputHtml,
                resourcesDir = resourcesDir,
                entryFile = entryFile,
                projectName = "nowinandroid",
                enableHmr = false,
            )
            val html = outputHtml.readText()
            assertTrue(html.contains("""<script src="coi-serviceworker.js"></script>"""), "Expected coi-serviceworker.js preserved:\n$html")
            assertTrue(html.contains("""<script src="https://example.com/analytics.js"></script>"""), "Expected external script preserved:\n$html")
            assertTrue(html.contains("""<script src="sw-register.js"></script>"""), "Expected sw-register.js preserved:\n$html")
            assertFalse(html.contains("""nowinandroid.js"""), "Expected app bundle script replaced:\n$html")
            val moduleScriptCount = Regex("""<script type="module" src="/@fs""").findAll(html).count()
            assertEquals(1, moduleScriptCount, "Expected strictly 1 generated entry script:\n$html")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `CanvasParityScriptGenerator emits valid ESM script, JSON config, and accurate AA-tolerant PNG diff`() {
        val tempDir = Files.createTempDirectory("luta-canvas-parity-unit").toFile()
        try {
            val runnerFile = tempDir.resolve("run-canvas-parity.mjs")
            CanvasParityScriptGenerator.generateRunnerScript(runnerFile)
            assertTrue(runnerFile.isFile)

            val domDir = tempDir.resolve("dom").apply { mkdirs() }
            val canvasDir = tempDir.resolve("canvas").apply { mkdirs() }
            val reportDir = tempDir.resolve("report")
            val configFile = tempDir.resolve("canvas-parity-config.json")
            CanvasParityScriptGenerator.writeConfigJson(
                configFile,
                CanvasParityRunConfig(
                    projectName = "demo-app",
                    domDistDir = domDir,
                    canvasDistDir = canvasDir,
                    reportDir = reportDir,
                    viewports = listOf("desktop", "mobile"),
                    dprs = listOf(1.0, 2.0),
                    channelTolerance = 24,
                    maxDiffPercent = null,
                    timeoutMs = 30000,
                    query = "",
                    playwrightSearchPaths = listOf(tempDir.resolve("node_modules").absolutePath),
                )
            )
            val cfgText = configFile.readText()
            assertTrue(cfgText.contains(""""projectName": "demo-app""""))
            assertTrue(cfgText.contains(""""dprs": [1.0, 2.0]"""))

            val isWindows = System.getProperty("os.name").lowercase().contains("windows")
            val nodeBin = if (isWindows) "node.exe" else "node"

            val syntaxProc = ProcessBuilder(nodeBin, "--check", runnerFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            val syntaxOut = syntaxProc.inputStream.bufferedReader().readText()
            assertTrue(syntaxProc.waitFor() == 0, "node --check failed: $syntaxOut")

            val helperTest = tempDir.resolve("test-canvas-helpers.mjs")
            val runnerUrl = runnerFile.toURI().toString()
            helperTest.writeText(
                """
                import assert from 'node:assert/strict';
                import { encodePngRgba, decodePng, diffAndStitchPngs, isSkikoArtifactName } from '$runnerUrl';
                const w = 12, h = 12;
                const a = new Uint8Array(w * h * 4).fill(245);
                const b = new Uint8Array(a);
                for (let y = 2; y < 5; y++) for (let x = 2; x < 5; x++) {
                  const i = (y * w + x) * 4;
                  a[i] = 30; a[i+1] = 60; a[i+2] = 200; a[i+3] = 255;
                  b[i] = 30; b[i+1] = 60; b[i+2] = 200; b[i+3] = 255;
                }
                b[(2 * w + 5) * 4] = 235; // delta 10 -> AA only
                b[(8 * w + 8) * 4] = 10;  // delta 235 -> real diff
                const diff = diffAndStitchPngs(encodePngRgba(w, h, a), encodePngRgba(w, h, b), { channelTolerance: 24 });
                assert.equal(diff.diffPixels, 1);
                assert.equal(diff.aaOnlyPixels, 1);
                assert.equal(diff.domContent.isBlank, false);
                const stitched = decodePng(diff.stitchedPngBuffer);
                assert.equal(stitched.width, w * 3 + 4);
                assert.equal(stitched.height, h);
                assert.equal(isSkikoArtifactName('skiko.wasm'), true);
                assert.equal(isSkikoArtifactName('app.wasm'), false);
                console.log('CANVAS_PARITY_HELPERS_OK');
                """.trimIndent() + "\n"
            )
            val helperProc = ProcessBuilder(nodeBin, helperTest.absolutePath)
                .redirectErrorStream(true)
                .start()
            val helperOut = helperProc.inputStream.bufferedReader().readText()
            assertTrue(
                helperProc.waitFor() == 0 && helperOut.contains("CANVAS_PARITY_HELPERS_OK"),
                "Canvas parity Node helper test failed: $helperOut"
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `standalone tooling helpers have zero org_gradle_api dependencies`() {
        val classes = listOf(
            ViteConfigGenerator::class.java,
            ParityScriptGenerator::class.java,
            CanvasParityScriptGenerator::class.java,
            WasmBinaryValidator::class.java,
            AssetManifestGenerator::class.java,
            EntryModuleResolver::class.java
        )
        for (cls in classes) {
            for (field in cls.declaredFields) {
                assertFalse(
                    field.type.name.startsWith("org.gradle.api."),
                    "${cls.simpleName}.${field.name} references Gradle API type ${field.type.name}"
                )
            }
            for (method in cls.declaredMethods) {
                assertFalse(
                    method.returnType.name.startsWith("org.gradle.api."),
                    "${cls.simpleName}.${method.name} returns Gradle API type ${method.returnType.name}"
                )
                for (param in method.parameterTypes) {
                    assertFalse(
                        param.name.startsWith("org.gradle.api."),
                        "${cls.simpleName}.${method.name} takes Gradle API parameter ${param.name}"
                    )
                }
            }
        }
    }
}
