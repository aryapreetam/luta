val lutaRepoDir = System.getProperty("luta.repoDir")
    ?: System.getenv("LUTA_REPO_DIR")
    ?: throw org.gradle.api.GradleException(
        "Missing -Dluta.repoDir=<path> (or LUTA_REPO_DIR) required by luta-local-override.init.gradle.kts."
    )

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
