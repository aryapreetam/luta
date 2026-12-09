package io.github.aryapreetam.luta.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject

abstract class ValidateWasmBinaryTask @Inject constructor(
    private val execOperations: ExecOperations
) : DefaultTask() {

    companion object {
        internal fun generateValidatorScript(outputFile: File) {
            outputFile.parentFile.mkdirs()
            val script = """
                import fs from 'node:fs';
                import path from 'node:path';
                import { pathToFileURL } from 'node:url';

                const SKIKO_FORBIDDEN_FILES = new Set([
                  'skiko.wasm',
                  'skiko.mjs',
                  'skikod8.mjs',
                  'js-reexport-symbols.mjs',
                ]);
                const ALLOWED_LUTA_JS_SHIMS = new Set([
                  'org.jetbrains.skiko.readBrowserPlatformInfo',
                ]);

                function collectFiles(rootDir) {
                  const skikoFiles = [];
                  const wasmFiles = [];
                  function walk(dir) {
                    const entries = fs.readdirSync(dir, { withFileTypes: true })
                      .sort((a, b) => a.name.localeCompare(b.name));
                    for (const entry of entries) {
                      const fullPath = path.join(dir, entry.name);
                      if (entry.isDirectory()) {
                        walk(fullPath);
                      } else if (entry.isFile()) {
                        const lower = entry.name.toLowerCase();
                        if (SKIKO_FORBIDDEN_FILES.has(lower)) {
                          skikoFiles.push(path.relative(rootDir, fullPath));
                        }
                        if (lower.endsWith('.wasm')) {
                          wasmFiles.push(fullPath);
                        }
                      }
                    }
                  }
                  walk(rootDir);
                  return { skikoFiles, wasmFiles };
                }

                function findSiblingImportObject(wasmPath) {
                  const dir = path.dirname(wasmPath);
                  const base = path.basename(wasmPath, '.wasm');
                  const exact = path.join(dir, `${'$'}{base}.import-object.mjs`);
                  if (fs.existsSync(exact)) return exact;
                  const candidates = fs.readdirSync(dir)
                    .filter((name) => name.endsWith('.import-object.mjs'))
                    .sort();
                  return candidates.length === 1 ? path.join(dir, candidates[0]) : null;
                }

                async function main() {
                  const [wasmDirArg, reportPathArg, projectName = 'app', optimizationMode = 'Safe'] = process.argv.slice(2);
                  if (!wasmDirArg || !reportPathArg) {
                    console.error('Usage: validate-wasm.mjs <wasmDir> <reportJsonPath> [projectName] [optimizationMode]');
                    process.exit(1);
                  }

                  const wasmDir = path.resolve(wasmDirArg);
                  const reportPath = path.resolve(reportPathArg);
                  const errors = [];

                  if (!fs.existsSync(wasmDir) || !fs.statSync(wasmDir).isDirectory()) {
                    errors.push(`Wasm output directory does not exist: ${'$'}{wasmDir}`);
                  }

                  const { skikoFiles, wasmFiles } = errors.length === 0
                    ? collectFiles(wasmDir)
                    : { skikoFiles: [], wasmFiles: [] };

                  for (const skikoFile of skikoFiles) {
                    errors.push(`Forbidden Skiko artifact found in production output: ${'$'}{skikoFile}`);
                  }
                  if (errors.length === 0 && wasmFiles.length === 0) {
                    errors.push(`No .wasm binary found under ${'$'}{wasmDir}`);
                  }

                  const wasmOpts = {
                    builtins: ['js-string'],
                    importedStringConstants: "'",
                  };
                  const wasmReports = [];

                  for (const wasmPath of wasmFiles) {
                    const relWasm = path.relative(wasmDir, wasmPath);
                    const bytes = fs.readFileSync(wasmPath);
                    const fileReport = {
                      file: relWasm,
                      sizeBytes: bytes.length,
                      valid: false,
                      importCount: 0,
                      exports: [],
                      hasMemoryExport: false,
                      hasStartExport: false,
                      instantiationMode: 'skipped',
                      missingImports: [],
                      skikoImports: [],
                      nameSections: 0,
                      producersSections: 0,
                    };

                    const valid = WebAssembly.validate(bytes, wasmOpts);
                    fileReport.valid = valid;
                    if (!valid) {
                      errors.push(`WebAssembly.validate failed for ${'$'}{relWasm}`);
                      wasmReports.push(fileReport);
                      continue;
                    }

                    let mod;
                    try {
                      mod = new WebAssembly.Module(bytes, wasmOpts);
                    } catch (err) {
                      errors.push(`WebAssembly.Module compilation failed for ${'$'}{relWasm}: ${'$'}{err.message}`);
                      wasmReports.push(fileReport);
                      continue;
                    }

                    const imports = WebAssembly.Module.imports(mod);
                    const exportsList = WebAssembly.Module.exports(mod);
                    fileReport.importCount = imports.length;
                    fileReport.exports = exportsList.map((e) => `${'$'}{e.name}:${'$'}{e.kind}`);
                    fileReport.hasMemoryExport = exportsList.some((e) => e.name === 'memory' && e.kind === 'memory');
                    fileReport.hasStartExport = exportsList.some((e) => e.name === '_start' && e.kind === 'function');
                    fileReport.nameSections = WebAssembly.Module.customSections(mod, 'name').length;
                    fileReport.producersSections = WebAssembly.Module.customSections(mod, 'producers').length;

                    for (const imp of imports) {
                      const isAllowedShim = imp.module === 'js_code' && ALLOWED_LUTA_JS_SHIMS.has(imp.name);
                      if (!isAllowedShim && (/skiko/i.test(imp.module) || /skiko/i.test(imp.name))) {
                        const label = `${'$'}{imp.module}.${'$'}{imp.name}`;
                        fileReport.skikoImports.push(label);
                        errors.push(`Forbidden Skiko import referenced in ${'$'}{relWasm}: ${'$'}{label}`);
                      }
                    }

                    if (!fileReport.hasMemoryExport) {
                      errors.push(`Missing required 'memory' export in ${'$'}{relWasm}`);
                    }
                    if (!fileReport.hasStartExport) {
                      errors.push(`Missing required '_start' function export in ${'$'}{relWasm}`);
                    }

                    const importObjPath = findSiblingImportObject(wasmPath);
                    if (importObjPath) {
                      const importObjSrc = fs.readFileSync(importObjPath, 'utf8');
                      if (/skiko\.(m?js|wasm)/i.test(importObjSrc)) {
                        errors.push(`Forbidden Skiko runtime reference in ${'$'}{path.relative(wasmDir, importObjPath)}`);
                      }
                      try {
                        const imported = await import(pathToFileURL(importObjPath).href);
                        const importObj = imported.importObject || imported.default;
                        if (!importObj || typeof importObj !== 'object') {
                          errors.push(`Import object module missing 'importObject' export: ${'$'}{path.relative(wasmDir, importObjPath)}`);
                        } else {
                          fileReport.instantiationMode = 'v8-full-instance';
                          for (const imp of imports) {
                            const modNs = importObj[imp.module];
                            if (!modNs || (typeof modNs !== 'object' && typeof modNs !== 'function') || !(imp.name in modNs)) {
                              const missingLabel = `${'$'}{imp.module}.${'$'}{imp.name} (${'$'}{imp.kind})`;
                              fileReport.missingImports.push(missingLabel);
                              errors.push(`Unresolved import in ${'$'}{relWasm}: ${'$'}{missingLabel}`);
                            }
                          }
                          if (fileReport.missingImports.length === 0) {
                            try {
                              new WebAssembly.Instance(mod, importObj);
                            } catch (linkErr) {
                              errors.push(`WebAssembly.Instance linking failed for ${'$'}{relWasm}: ${'$'}{linkErr.message}`);
                            }
                          }
                        }
                      } catch (err) {
                        if (err && err.code === 'ERR_MODULE_NOT_FOUND') {
                          fileReport.instantiationMode = 'static-fallback';
                          for (const imp of imports) {
                            if (imp.module === 'js_code') {
                              const escaped = imp.name.replace(/[.*+?^${'$'}{}()|[\]\\]/g, '\\${'$'}&');
                              const keyPattern = new RegExp(`(['"])${'$'}{escaped}\\1\\s*:`);
                              if (!keyPattern.test(importObjSrc)) {
                                const missingLabel = `${'$'}{imp.module}.${'$'}{imp.name} (${'$'}{imp.kind})`;
                                fileReport.missingImports.push(missingLabel);
                                errors.push(`Unresolved js_code import in ${'$'}{relWasm}: ${'$'}{missingLabel}`);
                              }
                            }
                          }
                        } else {
                          errors.push(`Failed loading import-object ${'$'}{path.relative(wasmDir, importObjPath)}: ${'$'}{err.message}`);
                        }
                      }
                    } else if (imports.length > 0) {
                      fileReport.instantiationMode = 'missing-import-object';
                      errors.push(`Missing sibling *.import-object.mjs for ${'$'}{relWasm} (${'$'}{imports.length} imports cannot be verified)`);
                    } else {
                      fileReport.instantiationMode = 'v8-full-instance';
                      try {
                        new WebAssembly.Instance(mod, {});
                      } catch (linkErr) {
                        errors.push(`WebAssembly.Instance linking failed for ${'$'}{relWasm}: ${'$'}{linkErr.message}`);
                      }
                    }

                    wasmReports.push(fileReport);
                  }

                  const status = errors.length === 0 ? 'PASS' : 'FAIL';
                  const report = {
                    status,
                    projectName,
                    optimizationMode,
                    nodeVersion: process.version,
                    wasmDirectory: wasmDir,
                    skikoFiles,
                    wasmFiles: wasmReports,
                    errors,
                  };

                  fs.mkdirSync(path.dirname(reportPath), { recursive: true });
                  fs.writeFileSync(reportPath, JSON.stringify(report, null, 2) + '\n', 'utf8');

                  if (status !== 'PASS') {
                    console.error(`[luta-validate] FAILED (${'$'}{errors.length} issue(s)) for ${'$'}{projectName}:`);
                    for (const msg of errors) {
                      console.error(`  - ${'$'}{msg}`);
                    }
                    process.exit(1);
                  }

                  const primary = wasmReports[0];
                  console.log(
                    `[luta-validate] PASS ${'$'}{projectName} (${'$'}{optimizationMode}): ${'$'}{primary.file} ` +
                      `${'$'}{primary.sizeBytes} B, ${'$'}{primary.importCount} imports verified via ${'$'}{primary.instantiationMode}, 0 skiko bindings`
                  );
                }

                main().catch((err) => {
                  console.error('[luta-validate] Fatal error:', err);
                  process.exit(1);
                });
            """.trimIndent() + "\n"
            outputFile.writeText(script)
        }
    }

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val wasmDirectory: DirectoryProperty

    @get:Input
    abstract val projectName: Property<String>

    @get:Input
    abstract val optimizationMode: Property<Optimization>

    @get:Internal
    abstract val nodeExecutable: Property<String>

    @get:Internal
    abstract val workingDirectory: DirectoryProperty

    @get:OutputFile
    abstract val reportFile: RegularFileProperty

    @TaskAction
    fun run() {
        val wasmDir = wasmDirectory.get().asFile
        val workDir = workingDirectory.get().asFile
        val outReport = reportFile.get().asFile
        val moduleName = projectName.get()
        val optMode = optimizationMode.get()

        workDir.mkdirs()
        outReport.parentFile.mkdirs()

        val scriptFile = workDir.resolve("validate-wasm.mjs")
        generateValidatorScript(scriptFile)

        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val fallbackNode = if (isWindows) "node.exe" else "node"
        val configuredNode = nodeExecutable.orNull?.takeIf { it.isNotBlank() }
        val nodeBin = when {
            configuredNode == null -> fallbackNode
            configuredNode.contains(File.separator) || configuredNode.contains("/") ->
                if (File(configuredNode).isFile) configuredNode else fallbackNode
            else -> configuredNode
        }

        val capturedOut = ByteArrayOutputStream()
        val result = execOperations.exec {
            workingDir(workDir)
            isIgnoreExitValue = true
            standardOutput = capturedOut
            errorOutput = capturedOut
            commandLine(
                nodeBin,
                scriptFile.absolutePath,
                wasmDir.absolutePath,
                outReport.absolutePath,
                moduleName,
                optMode.name
            )
        }

        val outputText = capturedOut.toString(Charsets.UTF_8).trim()
        if (outputText.isNotEmpty()) {
            outputText.lines().forEach { line ->
                if (result.exitValue == 0) {
                    logger.lifecycle(line)
                } else {
                    logger.error(line)
                }
            }
        }

        if (result.exitValue != 0) {
            throw GradleException(
                "WebAssembly binary validation failed for '$moduleName' (exit=${result.exitValue}). Report: ${outReport.absolutePath}"
            )
        }
    }
}
