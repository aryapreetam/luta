val lutaRepoDir = System.getProperty("luta.repoDir")
    ?: System.getenv("LUTA_REPO_DIR")
    ?: throw org.gradle.api.GradleException(
        "Missing -Dluta.repoDir=<path> (or LUTA_REPO_DIR) required by luta-auto-apply.init.gradle.kts."
    )

val lutaPluginVersion = System.getProperty("luta.pluginVersion") ?: "0.0.3"

gradle.beforeSettings {
    if (gradle.parent == null) {
        pluginManagement {
            repositories {
                mavenLocal()
            }
            includeBuild("$lutaRepoDir/luta-plugin")
        }
        dependencyResolutionManagement {
            repositories {
                mavenLocal()
            }
        }
    }
}

gradle.beforeProject {
    if (gradle.parent == null) {
        if (this == rootProject) {
            buildscript.repositories {
                mavenLocal()
                gradlePluginPortal()
                mavenCentral()
            }
            buildscript.dependencies.add(
                "classpath",
                "io.github.aryapreetam.luta:io.github.aryapreetam.luta.gradle.plugin:$lutaPluginVersion"
            )
        }
        plugins.withId("org.jetbrains.kotlin.multiplatform") {
            if (!plugins.hasPlugin("io.github.aryapreetam.luta")) {
                plugins.apply("io.github.aryapreetam.luta")
            }
        }
    }
}
