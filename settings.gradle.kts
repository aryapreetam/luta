rootProject.name = "luta"

pluginManagement {
    includeBuild("luta-plugin")

    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("android.*")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("android.*")
            }
        }
        mavenCentral()
        mavenLocal()
    }

    val cmpProfile = providers.gradleProperty("cmpProfile").orNull ?: "1.13"
    versionCatalogs {
        create("libs") {
            when (cmpProfile) {
                "1.13" -> Unit
                "1.13-k25" -> {
                    version("kotlin", "2.5.0")
                    version("compose", "1.13.0")
                }
                "1.10" -> {
                    val engine = providers.gradleProperty("luta.engine").orNull?.trim()?.uppercase()
                    if (engine != "CANVAS") {
                        error("cmpProfile='$cmpProfile' is only supported with -Pluta.engine=CANVAS (Luta 0.1.0 web core targets CMP 1.13.0).")
                    }
                    version("kotlin", "2.3.21")
                    version("compose", "1.10.1")
                }
                else -> error("Invalid cmpProfile '$cmpProfile'. Supported values: '1.13', '1.13-k25', '1.10'.")
            }

            val kotlinOverride = providers.gradleProperty("kotlinVersion").orNull
            if (!kotlinOverride.isNullOrBlank()) {
                version("kotlin", kotlinOverride)
            }
            val composeOverride = providers.gradleProperty("composeVersion").orNull
            if (!composeOverride.isNullOrBlank()) {
                version("compose", composeOverride)
            }
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include(":samples:starter")
include(":samples:playground")
include(":tests:web-e2e")
