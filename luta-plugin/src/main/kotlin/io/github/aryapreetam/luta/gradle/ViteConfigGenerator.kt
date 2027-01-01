package io.github.aryapreetam.luta.gradle

import java.io.File
import java.nio.file.Files

object ViteConfigGenerator {

    /**
     * Deletes [dir] and its children without following symbolic links, so staging symlinks
     * into Vite's `public/` directory never delete files inside `processedResources/`.
     */
    private fun deleteDirectorySafely(dir: File) {
        val dirPath = dir.toPath()
        if (!Files.exists(dirPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
        if (Files.isSymbolicLink(dirPath) || !Files.isDirectory(dirPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(dirPath)
            return
        }
        Files.list(dirPath).use { stream ->
            stream.forEach { child ->
                if (Files.isSymbolicLink(child)) {
                    Files.deleteIfExists(child)
                } else {
                    deleteDirectorySafely(child.toFile())
                }
            }
        }
        Files.deleteIfExists(dirPath)
    }

    /**
     * Stages static and processed Compose resources into Vite's [publicDir] while excluding
     * `index.html` (so it never shadows the generated Vite entry HTML or overwrites `dist/index.html`)
     * and any stale Skiko filenames. Uses symbolic links when supported and falls back to copying.
     */
    fun syncPublicDir(
        sourceDir: File?,
        publicDir: File,
        excludedNames: Set<String> = emptySet()
    ): File? {
        if (sourceDir == null || !sourceDir.exists() || !sourceDir.isDirectory) {
            deleteDirectorySafely(publicDir)
            return null
        }

        deleteDirectorySafely(publicDir)
        publicDir.mkdirs()

        val exclusions = excludedNames + "index.html"
        val entries = sourceDir.listFiles().orEmpty()
        var stagedAny = false

        for (entry in entries) {
            if (entry.name in exclusions) continue
            val target = publicDir.resolve(entry.name)
            try {
                Files.createSymbolicLink(target.toPath(), entry.toPath().toAbsolutePath())
            } catch (_: Exception) {
                if (entry.isDirectory) {
                    entry.copyRecursively(target, overwrite = true)
                } else {
                    entry.copyTo(target, overwrite = true)
                }
            }
            stagedAny = true
        }

        return if (stagedAny) publicDir else null
    }

    private fun kgpAliasResolutionSnippet(nodeModulesDir: File?): String {
        val nodeModulesPath = nodeModulesDir?.absolutePath?.replace('\\', '/') ?: return """
            const kgpAliases = [];
        """.trimIndent()

        return """
            const kgpNodeModules = '$nodeModulesPath';
            const kgpAliases = [];
            if (fs.existsSync(kgpNodeModules)) {
              const escapeRegExp = (s) => s.replace(/[.*+?^${'$'}{}()|[\]\\]/g, '\\${'$'}&');
              for (const entry of fs.readdirSync(kgpNodeModules, { withFileTypes: true })) {
                if (entry.name.startsWith('.')) continue;
                const entryPath = path.join(kgpNodeModules, entry.name);
                if (entry.name.startsWith('@') && (entry.isDirectory() || entry.isSymbolicLink())) {
                  try {
                    for (const scoped of fs.readdirSync(entryPath, { withFileTypes: true })) {
                      if (scoped.name.startsWith('.')) continue;
                      if (!scoped.isDirectory() && !scoped.isSymbolicLink()) continue;
                      const pkgName = `${'$'}{entry.name}/${'$'}{scoped.name}`;
                      kgpAliases.push({
                        find: new RegExp('^' + escapeRegExp(pkgName) + '(${'$'}|/)'),
                        replacement: path.join(entryPath, scoped.name).replace(/\\/g, '/') + '${'$'}1'
                      });
                    }
                  } catch (_) {}
                } else if (entry.isDirectory() || entry.isSymbolicLink()) {
                  kgpAliases.push({
                    find: new RegExp('^' + escapeRegExp(entry.name) + '(${'$'}|/)'),
                    replacement: entryPath.replace(/\\/g, '/') + '${'$'}1'
                  });
                }
              }
            }
        """.trimIndent()
    }

    private fun fsAllowList(dirs: List<File?>): String {
        return dirs.filterNotNull()
            .map { it.absolutePath.replace('\\', '/') }
            .distinct()
            .joinToString(",\n                    ") { "'$it'" }
    }

    private fun fsAllowList(vararg dirs: File?): String = fsAllowList(dirs.toList())

    fun generateViteConfig(
        outputConfigFile: File,
        projectRootDir: File,
        rootDir: File,
        outputDir: File,
        srcDir: File,
        compileTaskPath: String,
        port: Int = 5173,
        ipcPort: Int? = null,
        entryFile: File? = null,
        enableHmr: Boolean = false,
        nodeModulesDir: File? = null,
        publicDir: File? = null,
        processedResourcesDir: File? = null,
        additionalSrcDirs: List<File> = emptyList()
    ) {
        outputConfigFile.parentFile.mkdirs()
        val rootDirPath = rootDir.absolutePath.replace('\\', '/')
        val outputDirPath = outputDir.absolutePath.replace('\\', '/')
        val watchedSrcPaths = (listOf(srcDir) + additionalSrcDirs)
            .map { it.absolutePath.replace('\\', '/') }
            .distinct()
        val watchedSrcEntries = watchedSrcPaths.joinToString(",\n                      ") { "'$it'" }
        val publicDirLine = if (publicDir != null) {
            "              publicDir: '${publicDir.absolutePath.replace('\\', '/')}',"
        } else {
            "              publicDir: false,"
        }
        val allowEntries = fsAllowList(
            listOf(projectRootDir, outputDir, rootDir, nodeModulesDir, publicDir, processedResourcesDir) + additionalSrcDirs
        )
        val aliasSetup = kgpAliasResolutionSnippet(nodeModulesDir)
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val gradlewFileName = if (isWindows) "gradlew.bat" else "gradlew"
        val gradlewPath = rootDir.resolve(gradlewFileName).absolutePath.replace('\\', '/')
        val normalizedEntryPath = entryFile?.absolutePath?.replace('\\', '/') ?: ""
        val entryPath = if (normalizedEntryPath.isNotEmpty()) {
            "/@fs" + if (normalizedEntryPath.startsWith("/")) normalizedEntryPath else "/$normalizedEntryPath"
        } else ""
        val dispatchHmr = enableHmr && entryPath.isNotEmpty()

        val content = """
            import { fileURLToPath } from 'url';
            import path from 'path';
            import fs from 'fs';
            import { spawn } from 'child_process';
            import http from 'http';

            const __dirname = path.dirname(fileURLToPath(import.meta.url));
            ${aliasSetup.replace("\n", "\n            ")}

            export default {
              root: __dirname,
$publicDirLine
              resolve: {
                alias: kgpAliases
              },
              server: {
                port: $port,
                strictPort: false,
                host: 'localhost',
                watch: {
                  ignored: [
                    '**/build/**',
                    '**/compileSync/**',
                    '**/.gradle/**',
                    '$outputDirPath/**',
                    '**/node_modules/**'
                  ]
                },
                fs: {
                  allow: [
                    $allowEntries
                  ]
                },
                headers: {
                  'Cache-Control': 'no-cache'
                }
              },
              plugins: [
                {
                  name: 'luta-watcher',
                  configureServer(server) {
                    const kotlinDir = '$outputDirPath';
                    const watchedSrcDirs = [
                      $watchedSrcEntries
                    ];
                    let isCompiling = false;
                    let isDirty = false;
                    let lastChangedFile = '';
                    let lastReloadTime = 0;
                    let reloadTimer = null;
                    let start = 0;

                    function notifyReload() {
                      const now = Date.now();
                      if (now - lastReloadTime < 50) {
                        clearTimeout(reloadTimer);
                        reloadTimer = setTimeout(notifyReload, 50 - (now - lastReloadTime));
                        return;
                      }
                      lastReloadTime = now;
                      try {
                        const outFiles = fs.readdirSync(kotlinDir);
                        for (const f of outFiles) {
                          const fullPath = path.join(kotlinDir, f);
                          if (server.environments && server.environments.client && server.environments.client.moduleGraph) {
                            if (typeof server.environments.client.moduleGraph.onFileChange === 'function') {
                              server.environments.client.moduleGraph.onFileChange(fullPath);
                            }
                          }
                          if (server.moduleGraph && typeof server.moduleGraph.onFileChange === 'function') {
                            server.moduleGraph.onFileChange(fullPath);
                          }
                        }
                      } catch (_) {}
                      if (server.environments && server.environments.client && server.environments.client.moduleGraph) {
                        server.environments.client.moduleGraph.invalidateAll();
                      }
                      if (server.moduleGraph) {
                        if (typeof server.moduleGraph.invalidateAll === 'function') {
                          server.moduleGraph.invalidateAll();
                        }
                      }
                      ${if (dispatchHmr) """
                      server.ws.send({
                        type: 'custom',
                        event: 'luta:hmr-update',
                        data: { entryPath: '$entryPath' }
                      });
                      """ else """
                      server.ws.send({ type: 'full-reload', path: '*' });
                      """}
                    }

                    function onCompileFinished(success) {
                      isCompiling = false;
                      if (success) {
                        notifyReload();
                      }
                      if (isDirty) {
                        isDirty = false;
                        scheduleCompile();
                      }
                    }

                    function triggerIpcCompile() {
                      const req = http.request({
                        hostname: '127.0.0.1',
                        port: $ipcPort,
                        path: '/recompile',
                        method: 'POST',
                        timeout: 180000
                      }, (res) => {
                        let data = '';
                        res.on('data', chunk => { data += chunk; });
                        res.on('end', () => {
                          const success = res.statusCode === 200;
                          if (success) {
                            console.log(`[luta] Recompilation finished in ${'$'}{Date.now() - start}ms.`);
                          } else {
                            console.error(`[luta] Recompilation failed (${'$'}{res.statusCode}):\n${'$'}{data}`);
                            if (server.ws) {
                              server.ws.send({
                                type: 'error',
                                err: {
                                  message: data || 'Kotlin compilation failed',
                                  stack: ''
                                }
                              });
                            }
                          }
                          onCompileFinished(success);
                        });
                      });

                      req.on('timeout', () => {
                        console.error('[luta] IPC compilation timed out after 180s.');
                        req.destroy();
                        onCompileFinished(false);
                      });

                      req.on('error', (err) => {
                        console.error(`[luta] IPC compilation error: ${'$'}{err.message}`);
                        onCompileFinished(false);
                      });

                      req.end();
                    }

                    function triggerSpawnCompile() {
                      let errOutput = '';
                      const child = spawn('$gradlewPath', ['$compileTaskPath'], {
                        cwd: '$rootDirPath'
                      });
                      child.stdout.on('data', d => {
                        process.stdout.write(d);
                        errOutput += d.toString();
                      });
                      child.stderr.on('data', d => {
                        process.stderr.write(d);
                        errOutput += d.toString();
                      });
                      child.on('close', (code) => {
                        const success = code === 0;
                        if (success) {
                          console.log(`[luta] Recompilation finished in ${'$'}{Date.now() - start}ms.`);
                        } else {
                          console.error(`[luta] Recompilation failed with exit code ${'$'}{code}.`);
                          if (server.ws) {
                            server.ws.send({
                              type: 'error',
                              err: {
                                message: errOutput || `Compilation failed with exit code ${'$'}{code}`,
                                stack: ''
                              }
                            });
                          }
                        }
                        onCompileFinished(success);
                      });
                    }

                    function runCompile() {
                      if (isCompiling) {
                        isDirty = true;
                        return;
                      }
                      isCompiling = true;
                      const changedLabel = lastChangedFile ? ` (${'$'}{lastChangedFile})` : '';
                      console.log(`\n[luta] Kotlin source modified${'$'}{changedLabel}. Recompiling...`);
                      start = Date.now();
                      ${if (ipcPort != null) "triggerIpcCompile();" else "triggerSpawnCompile();"}
                    }

                    let debounceTimer = null;
                    function scheduleCompile() {
                      if (isCompiling) {
                        isDirty = true;
                        return;
                      }
                      clearTimeout(debounceTimer);
                      debounceTimer = setTimeout(runCompile, 30);
                    }

                    for (const dir of watchedSrcDirs) {
                      server.watcher.add(dir);
                    }
                    server.watcher.on('all', (event, changedPath) => {
                      if (changedPath.endsWith('.kt') && (event === 'change' || event === 'add' || event === 'unlink')) {
                        const rel = path.relative('$rootDirPath', changedPath).split(path.sep).join('/');
                        lastChangedFile = rel || changedPath;
                        scheduleCompile();
                      }
                    });
                  }
                }
              ]
            };
        """.trimIndent()

        outputConfigFile.writeText(content)
    }

    fun generateStaticViteConfig(
        outputConfigFile: File,
        projectRootDir: File,
        rootDir: File,
        outputDir: File,
        port: Int = 5173,
        nodeModulesDir: File? = null,
        publicDir: File? = null,
        processedResourcesDir: File? = null
    ) {
        outputConfigFile.parentFile.mkdirs()
        val publicDirLine = if (publicDir != null) {
            "              publicDir: '${publicDir.absolutePath.replace('\\', '/')}',"
        } else {
            "              publicDir: false,"
        }
        val allowEntries = fsAllowList(projectRootDir, outputDir, rootDir, nodeModulesDir, publicDir, processedResourcesDir)
        val aliasSetup = kgpAliasResolutionSnippet(nodeModulesDir)

        val content = """
            import { fileURLToPath } from 'url';
            import path from 'path';
            import fs from 'fs';

            const __dirname = path.dirname(fileURLToPath(import.meta.url));
            ${aliasSetup.replace("\n", "\n            ")}

            export default {
              root: __dirname,
$publicDirLine
              resolve: {
                alias: kgpAliases
              },
              server: {
                port: $port,
                strictPort: false,
                host: 'localhost',
                fs: {
                  allow: [
                    $allowEntries
                  ]
                },
                headers: {
                  'Cache-Control': 'no-cache'
                }
              }
            };
        """.trimIndent()

        outputConfigFile.writeText(content)
    }

    fun generateBuildConfig(
        outputConfigFile: File,
        projectRootDir: File,
        rootDir: File,
        outputDir: File,
        distDir: File,
        nodeModulesDir: File? = null,
        publicDir: File? = null,
        processedResourcesDir: File? = null
    ) {
        outputConfigFile.parentFile.mkdirs()
        val distDirPath = distDir.absolutePath.replace('\\', '/')
        val publicDirLine = if (publicDir != null) {
            "              publicDir: '${publicDir.absolutePath.replace('\\', '/')}',"
        } else {
            "              publicDir: false,"
        }
        val allowEntries = fsAllowList(projectRootDir, outputDir, rootDir, nodeModulesDir, publicDir, processedResourcesDir)
        val aliasSetup = kgpAliasResolutionSnippet(nodeModulesDir)

        val content = """
            import { fileURLToPath } from 'url';
            import path from 'path';
            import fs from 'fs';

            const __dirname = path.dirname(fileURLToPath(import.meta.url));
            ${aliasSetup.replace("\n", "\n            ")}

            export default {
              root: __dirname,
$publicDirLine
              base: './',
              resolve: {
                alias: kgpAliases
              },
              build: {
                outDir: '$distDirPath',
                emptyOutDir: true,
                target: 'esnext'
              },
              server: {
                fs: {
                  allow: [
                    $allowEntries
                  ]
                }
              }
            };
        """.trimIndent()

        outputConfigFile.writeText(content)
    }

    fun generateIndexHtml(
        outputHtmlFile: File,
        resourcesDir: File?,
        entryFile: File,
        projectName: String,
        enableHmr: Boolean = false
    ) {
        outputHtmlFile.parentFile.mkdirs()
        val normalizedPath = entryFile.absolutePath.replace('\\', '/')
        val entryPath = "/@fs" + if (normalizedPath.startsWith("/")) normalizedPath else "/$normalizedPath"
        val templateHtml = resourcesDir?.resolve("index.html")?.takeIf { it.exists() }

        val entryScript = if (enableHmr) {
            """
            <script type="module">
                import "$entryPath";

                if (import.meta.hot) {
                    import.meta.hot.on('luta:hmr-update', async (data) => {
                        const target = (data && data.entryPath) || "$entryPath";
                        if (!target) {
                            console.warn('[luta-hmr] Missing entryPath in update payload; falling back to full page reload.');
                            window.location.reload();
                            return;
                        }
                        try {
                            await import(/* @vite-ignore */ (target + '?t=' + Date.now()));
                        } catch (err) {
                            const reason = err instanceof Error ? `${'$'}{err.name}: ${'$'}{err.message}` : String(err);
                            console.warn(`[luta-hmr] In-place JS module swap failed for ${'$'}{target} (${'$'}{reason}). Falling back to full page reload.`, err);
                            window.location.reload();
                        }
                    });
                }
            </script>
            """.trimIndent()
        } else {
            """<script type="module" src="$entryPath"></script>"""
        }

        if (templateHtml != null) {
            val original = templateHtml.readText()
            val scriptRegex = Regex("""<script\b[^>]*\bsrc=["']([^"']+)["'][^>]*>\s*</script>""", RegexOption.IGNORE_CASE)
            val matches = scriptRegex.findAll(original).toList()
            val targetMatch = matches.lastOrNull { match ->
                val src = match.groupValues[1].lowercase()
                !src.startsWith("http://") &&
                    !src.startsWith("https://") &&
                    !src.startsWith("//") &&
                    !src.contains("coi-serviceworker") &&
                    !src.contains("service-worker") &&
                    !src.contains("sw-register") &&
                    !src.endsWith("/sw.js") &&
                    src != "sw.js"
            }
            val updated = if (targetMatch != null) {
                original.replaceRange(targetMatch.range, entryScript)
            } else if (original.contains("</body>", ignoreCase = true)) {
                val quotedScript = java.util.regex.Matcher.quoteReplacement(entryScript)
                original.replace(Regex("</body>", RegexOption.IGNORE_CASE), "    $quotedScript\n</body>")
            } else {
                original + "\n" + entryScript
            }
            outputHtmlFile.writeText(updated)
        } else {
            val defaultHtml = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>$projectName</title>
                    <style>
                        html, body {
                            margin: 0;
                            padding: 0;
                            width: 100%;
                            height: 100%;
                            overflow: hidden;
                        }
                        #root {
                            width: 100%;
                            height: 100%;
                        }
                    </style>
                </head>
                <body>
                    <div id="root"></div>
                    $entryScript
                </body>
                </html>
            """.trimIndent()
            outputHtmlFile.writeText(defaultHtml)
        }
    }
}
