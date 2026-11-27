package io.github.aryapreetam.luta.gradle

import java.io.File

object ViteConfigGenerator {

    fun generateViteConfig(
        outputConfigFile: File,
        projectRootDir: File,
        rootDir: File,
        outputDir: File,
        srcDir: File,
        compileTaskPath: String,
        port: Int = 5173,
        ipcPort: Int? = null,
        entryFile: File? = null
    ) {
        outputConfigFile.parentFile.mkdirs()
        val projectRootPath = projectRootDir.absolutePath.replace('\\', '/')
        val rootDirPath = rootDir.absolutePath.replace('\\', '/')
        val outputDirPath = outputDir.absolutePath.replace('\\', '/')
        val srcDirPath = srcDir.absolutePath.replace('\\', '/')
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val gradlewFileName = if (isWindows) "gradlew.bat" else "gradlew"
        val gradlewPath = rootDir.resolve(gradlewFileName).absolutePath.replace('\\', '/')
        val isJsTarget = compileTaskPath.contains("KotlinJs", ignoreCase = true) || outputDirPath.contains("/js/")
        val normalizedEntryPath = entryFile?.absolutePath?.replace('\\', '/') ?: ""
        val entryPath = if (normalizedEntryPath.isNotEmpty()) {
            "/@fs" + if (normalizedEntryPath.startsWith("/")) normalizedEntryPath else "/$normalizedEntryPath"
        } else ""

        val content = """
            import { fileURLToPath } from 'url';
            import path from 'path';
            import fs from 'fs';
            import { spawn } from 'child_process';
            import http from 'http';

            const __dirname = path.dirname(fileURLToPath(import.meta.url));

            export default {
              root: __dirname,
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
                    '$projectRootPath',
                    '$outputDirPath',
                    '$rootDirPath'
                  ]
                },
                headers: {
                  'Cross-Origin-Opener-Policy': 'same-origin',
                  'Cross-Origin-Embedder-Policy': 'require-corp',
                  'Cache-Control': 'no-cache'
                }
              },
              plugins: [
                {
                  name: 'luta-watcher',
                  configureServer(server) {
                    const kotlinDir = '$outputDirPath';
                    const srcDir = '$srcDirPath';
                    let isCompiling = false;
                    let isDirty = false;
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
                      console.log(`[luta-watcher ${'$'}{new Date().toISOString()}] notifyReload called! Sending luta:hmr-update...`);
                      ${if (isJsTarget && entryPath.isNotEmpty()) """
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
                        timeout: 25000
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
                        console.error('[luta] IPC compilation timed out after 25s.');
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
                      console.log('\n[luta] Kotlin source modified. Recompiling...');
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
                      debounceTimer = setTimeout(runCompile, 120);
                    }

                    server.watcher.add(srcDir);
                    server.watcher.on('all', (event, changedPath) => {
                      if (changedPath.endsWith('.kt') && (event === 'change' || event === 'add' || event === 'unlink')) {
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
        port: Int = 5173
    ) {
        outputConfigFile.parentFile.mkdirs()
        val projectRootPath = projectRootDir.absolutePath.replace('\\', '/')
        val rootDirPath = rootDir.absolutePath.replace('\\', '/')
        val outputDirPath = outputDir.absolutePath.replace('\\', '/')

        val content = """
            import { fileURLToPath } from 'url';
            import path from 'path';

            const __dirname = path.dirname(fileURLToPath(import.meta.url));

            export default {
              root: __dirname,
              server: {
                port: $port,
                strictPort: false,
                host: 'localhost',
                fs: {
                  allow: [
                    '$projectRootPath',
                    '$outputDirPath',
                    '$rootDirPath'
                  ]
                },
                headers: {
                  'Cross-Origin-Opener-Policy': 'same-origin',
                  'Cross-Origin-Embedder-Policy': 'require-corp',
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
        distDir: File
    ) {
        outputConfigFile.parentFile.mkdirs()
        val projectRootPath = projectRootDir.absolutePath.replace('\\', '/')
        val rootDirPath = rootDir.absolutePath.replace('\\', '/')
        val outputDirPath = outputDir.absolutePath.replace('\\', '/')
        val distDirPath = distDir.absolutePath.replace('\\', '/')

        val content = """
            import { fileURLToPath } from 'url';
            import path from 'path';

            const __dirname = path.dirname(fileURLToPath(import.meta.url));

            export default {
              root: __dirname,
              base: './',
              build: {
                outDir: '$distDirPath',
                emptyOutDir: true,
                target: 'esnext'
              },
              server: {
                fs: {
                  allow: [
                    '$projectRootPath',
                    '$outputDirPath',
                    '$rootDirPath'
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
        projectName: String
    ) {
        outputHtmlFile.parentFile.mkdirs()
        val normalizedPath = entryFile.absolutePath.replace('\\', '/')
        val entryPath = "/@fs" + if (normalizedPath.startsWith("/")) normalizedPath else "/$normalizedPath"
        val templateHtml = resourcesDir?.resolve("index.html")?.takeIf { it.exists() }

        val hmrScript = """
            <script type="module">
                import "$entryPath";

                if (import.meta.hot) {
                    import.meta.hot.on('luta:hmr-update', async (data) => {
                        const target = (data && data.entryPath) || "$entryPath";
                        console.log(`[luta-hmr ${'$'}{new Date().toISOString()}] In-place swap initiated for:`, target);
                        try {
                            const mod = await import(/* @vite-ignore */ (target + '?t=' + Date.now()));
                            console.log(`[luta-hmr ${'$'}{new Date().toISOString()}] In-place swap completed successfully. Root innerText:`, document.getElementById('root')?.innerText);
                        } catch (err) {
                            console.error('[luta-hmr] Swap failed, falling back to full-reload:', err);
                            window.location.reload();
                        }
                    });
                }
            </script>
        """.trimIndent()

        if (templateHtml != null) {
            val original = templateHtml.readText()
            val scriptRegex = Regex("""<script[^>]*src=["'][^"']*["'][^>]*></script>""", RegexOption.IGNORE_CASE)
            val quotedScript = java.util.regex.Matcher.quoteReplacement(hmrScript)
            val updated = if (scriptRegex.containsMatchIn(original)) {
                scriptRegex.replace(original, quotedScript)
            } else if (original.contains("</body>", ignoreCase = true)) {
                original.replace(Regex("</body>", RegexOption.IGNORE_CASE), "    $quotedScript\n</body>")
            } else {
                original + "\n" + hmrScript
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
                    $hmrScript
                </body>
                </html>
            """.trimIndent()
            outputHtmlFile.writeText(defaultHtml)
        }
    }
}
