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
        ipcPort: Int? = null
    ) {
        outputConfigFile.parentFile.mkdirs()
        val projectRootPath = projectRootDir.absolutePath.replace('\\', '/')
        val rootDirPath = rootDir.absolutePath.replace('\\', '/')
        val outputDirPath = outputDir.absolutePath.replace('\\', '/')
        val srcDirPath = srcDir.absolutePath.replace('\\', '/')
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val gradlewFileName = if (isWindows) "gradlew.bat" else "gradlew"
        val gradlewPath = rootDir.resolve(gradlewFileName).absolutePath.replace('\\', '/')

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
                    let start = 0;

                    function notifyReload() {
                      const now = Date.now();
                      if (now - lastReloadTime < 250) {
                        return;
                      }
                      lastReloadTime = now;
                      if (server.moduleGraph && typeof server.moduleGraph.invalidateAll === 'function') {
                        server.moduleGraph.invalidateAll();
                      }
                      server.ws.send({ type: 'full-reload', path: '*' });
                    }

                    function waitForOutputsAndReload() {
                      const maxWaitMs = 1500;
                      const pollInterval = 25;
                      let elapsed = 0;

                      function checkFiles() {
                        try {
                          const files = fs.readdirSync(kotlinDir);
                          const targetFiles = files.filter(f => f.endsWith('.mjs') || f.endsWith('.wasm') || f.endsWith('.js'));
                          const allValid = targetFiles.length > 0 && targetFiles.every(f => {
                            try {
                              const stat = fs.statSync(path.join(kotlinDir, f));
                              return stat.size > 0;
                            } catch (_) {
                              return false;
                            }
                          });

                          if (allValid || elapsed >= maxWaitMs) {
                            setTimeout(notifyReload, 30);
                          } else {
                            elapsed += pollInterval;
                            setTimeout(checkFiles, pollInterval);
                          }
                        } catch (_) {
                          if (elapsed >= maxWaitMs) {
                            setTimeout(notifyReload, 30);
                          } else {
                            elapsed += pollInterval;
                            setTimeout(checkFiles, pollInterval);
                          }
                        }
                      }

                      checkFiles();
                    }

                    function onCompileFinished(success) {
                      isCompiling = false;
                      if (isDirty) {
                        isDirty = false;
                        scheduleCompile();
                        return;
                      }
                      if (success) {
                        waitForOutputsAndReload();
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
                      debounceTimer = setTimeout(runCompile, 80);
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

        if (templateHtml != null) {
            val original = templateHtml.readText()
            val scriptRegex = Regex("""<script[^>]*src=["'][^"']*["'][^>]*></script>""", RegexOption.IGNORE_CASE)
            val updated = if (scriptRegex.containsMatchIn(original)) {
                scriptRegex.replace(original, """<script type="module" src="$entryPath"></script>""")
            } else if (original.contains("</body>", ignoreCase = true)) {
                original.replace(Regex("</body>", RegexOption.IGNORE_CASE), "    <script type=\"module\" src=\"$entryPath\"></script>\n</body>")
            } else {
                original + "\n<script type=\"module\" src=\"$entryPath\"></script>"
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
                    <script type="module" src="$entryPath"></script>
                </body>
                </html>
            """.trimIndent()
            outputHtmlFile.writeText(defaultHtml)
        }
    }
}
