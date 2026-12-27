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
            WasmBinaryValidator.generateValidatorScript(outputFile)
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
        WasmBinaryValidator.generateValidatorScript(scriptFile)

        val nodeBin = WasmBinaryValidator.resolveNodeExecutable(nodeExecutable.orNull)
        val cmdArgs = WasmBinaryValidator.buildCommandArgs(
            nodeBin = nodeBin,
            scriptFile = scriptFile,
            wasmDir = wasmDir,
            reportFile = outReport,
            projectName = moduleName,
            optimizationMode = optMode
        )

        val capturedOut = ByteArrayOutputStream()
        val result = execOperations.exec {
            workingDir(workDir)
            isIgnoreExitValue = true
            standardOutput = capturedOut
            errorOutput = capturedOut
            commandLine(cmdArgs)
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
