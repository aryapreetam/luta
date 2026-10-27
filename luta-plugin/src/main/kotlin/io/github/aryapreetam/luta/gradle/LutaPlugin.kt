package io.github.aryapreetam.luta.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Property

enum class Engine {
    DOM,
    CANVAS
}

abstract class LutaExtension {
    abstract val engine: Property<Engine>
}

class LutaPlugin : Plugin<Project> {
    companion object {
        val LUTA_MODULES = setOf(
            "ui", "ui-wasm-js",
            "ui-graphics", "ui-graphics-wasm-js",
            "ui-text", "ui-text-wasm-js",
            "ui-unit", "ui-unit-wasm-js",
            "ui-geometry", "ui-geometry-wasm-js",
            "ui-util", "ui-util-wasm-js"
        )
    }

    override fun apply(project: Project) {
        val extension = project.extensions.create("luta", LutaExtension::class.java).apply {
            engine.convention(Engine.DOM)
        }

        project.afterEvaluate {
            if (extension.engine.get() == Engine.DOM) {
                project.configurations.all {
                    exclude(mapOf("group" to "org.jetbrains.skiko"))

                    resolutionStrategy {
                        cacheChangingModulesFor(0, "seconds")
                        eachDependency {
                            if (requested.group == "org.jetbrains.compose.ui" && requested.name in LUTA_MODULES) {
                                useVersion("1.10.1-luta-SNAPSHOT")
                            }
                            if (requested.group == "org.jetbrains.compose.runtime") {
                                useVersion("1.10.1")
                            }
                        }
                    }
                }
            }
        }
    }
}
