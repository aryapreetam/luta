import java.util.Properties

plugins {
    `kotlin-dsl`
    `java-gradle-plugin`
    id("com.gradle.plugin-publish") version "2.1.1"
    id("com.vanniktech.maven.publish") version "0.36.0" apply false
}

repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

val rootProps = Properties().apply {
    file("../gradle.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

group = rootProps.getProperty("libGroup") ?: "io.github.aryapreetam.luta"
version = rootProps.getProperty("libVersion") ?: "0.0.1"

val generatedVersionDir = layout.buildDirectory.dir("generated/luta-version/kotlin")
val generateLutaVersion by tasks.registering {
    val groupStr = project.group.toString()
    val versionStr = project.version.toString()
    val composeVersionStr = libs.versions.compose.get()
    val outDir = generatedVersionDir
    inputs.property("group", groupStr)
    inputs.property("version", versionStr)
    inputs.property("composeVersion", composeVersionStr)
    outputs.dir(outDir)
    doLast {
        val file = outDir.get().file("io/github/aryapreetam/luta/gradle/LutaBuildVersion.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package io.github.aryapreetam.luta.gradle

            internal object LutaBuildVersion {
                const val GROUP: String = "$groupStr"
                const val VERSION: String = "$versionStr"
                const val COMPOSE_VERSION: String = "$composeVersionStr"
            }
            """.trimIndent() + "\n"
        )
    }
}

sourceSets.named("main") {
    java.srcDir(generateLutaVersion)
}

val testPluginClasspath: Configuration by configurations.creating

dependencies {
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.gradle.plugin)
    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
    testPluginClasspath(libs.kotlin.gradle.plugin)
}

tasks.named<org.gradle.plugin.devel.tasks.PluginUnderTestMetadata>("pluginUnderTestMetadata") {
    pluginClasspath.from(testPluginClasspath)
}

tasks.withType<Jar> {
    manifest {
        attributes["Implementation-Version"] = project.version
    }
}

gradlePlugin {
    website.set("https://github.com/aryapreetam/luta")
    vcsUrl.set("https://github.com/aryapreetam/luta")
    plugins {
        create("luta") {
            id = "io.github.aryapreetam.luta"
            implementationClass = "io.github.aryapreetam.luta.gradle.LutaPlugin"
            displayName = "Luta Gradle Plugin"
            description = "Zero-Skiko native HTML DOM engine for JetBrains Compose Multiplatform on Web (Wasm/JS)"
            tags.set(listOf("compose", "multiplatform", "wasm", "js", "dom", "web", "vite"))
        }
    }
}

if (gradle.parent == null) {
    apply(plugin = "com.vanniktech.maven.publish")
    extensions.configure(com.vanniktech.maven.publish.MavenPublishBaseExtension::class.java) {
        publishToMavenCentral()
        coordinates(group.toString(), "luta-gradle-plugin", version.toString())

        pom {
            name.set("Luta Gradle Plugin")
            description.set("Zero-Skiko native HTML DOM engine for JetBrains Compose Multiplatform on Web (Wasm/JS)")
            url.set("https://github.com/aryapreetam/luta")
            licenses {
                license {
                    name.set("The Apache Software License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    distribution.set("repo")
                }
            }
            developers {
                developer {
                    id.set("aryapreetam")
                    name.set("Preetam Bhosle")
                }
            }
            scm {
                url.set("https://github.com/aryapreetam/luta")
                connection.set("scm:git:https://github.com/aryapreetam/luta.git")
                developerConnection.set("scm:git:ssh://git@github.com/aryapreetam/luta.git")
            }
        }

        if (project.hasProperty("signing.keyId") || project.hasProperty("signingInMemoryKey")) {
            signAllPublications()
        }
    }
}
