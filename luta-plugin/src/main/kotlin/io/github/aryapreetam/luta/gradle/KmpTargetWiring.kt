package io.github.aryapreetam.luta.gradle

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink

/**
 * Isolates Kotlin Gradle Plugin (`compileOnly`) class references so applying [LutaPlugin]
 * in a project without `org.jetbrains.kotlin.multiplatform` never triggers `NoClassDefFoundError`.
 */
internal object KmpTargetWiring {

    fun autoEnableJsEsModules(project: Project, isDomEngine: () -> Boolean) {
        val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return
        kotlinExt.targets.matching { it.platformType == KotlinPlatformType.js }.configureEach {
            if (this is KotlinJsTargetDsl && isDomEngine()) {
                useEsModules()
            }
        }
    }

    fun ensureJsEsModules(project: Project) {
        val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return
        kotlinExt.targets
            .filter { it.platformType == KotlinPlatformType.js }
            .forEach { (it as? KotlinJsTargetDsl)?.useEsModules() }
    }

    fun webTargetNames(project: Project): Set<String> {
        val kotlinExt = project.extensions.findByType(KotlinMultiplatformExtension::class.java)
        return kotlinExt?.targets
            ?.filter {
                it.platformType == KotlinPlatformType.js || it.platformType == KotlinPlatformType.wasm
            }
            ?.map { it.name }
            ?.toSet()
            .orEmpty() + setOf("js", "wasmJs")
    }

    fun enableDevIrBuildCache(project: Project) {
        project.tasks.withType(KotlinJsIrLink::class.java).configureEach {
            if (name.contains("DevelopmentExecutable", ignoreCase = true)) {
                compilerOptions {
                    if (!freeCompilerArgs.get().contains("-Xir-build-cache")) {
                        freeCompilerArgs.add("-Xir-build-cache")
                    }
                }
            }
        }
    }

    fun irLinkDestinationDir(task: Any?): Provider<Directory>? {
        return (task as? KotlinJsIrLink)?.destinationDirectory
    }
}
