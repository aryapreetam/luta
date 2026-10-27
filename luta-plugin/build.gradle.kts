import java.util.Properties

plugins {
    `kotlin-dsl`
    `java-gradle-plugin`
    id("com.gradle.plugin-publish") version "2.1.1"
    id("com.vanniktech.maven.publish") version "0.36.0"
}

repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
}

val rootProps = Properties().apply {
    file("../gradle.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

group = rootProps.getProperty("libGroup") ?: "io.github.aryapreetam.luta"
version = rootProps.getProperty("libVersion") ?: "0.0.1"

dependencies {
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.gradle.plugin)
    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
}

gradlePlugin {
    website.set("https://github.com/aryapreetam/luta")
    vcsUrl.set("https://github.com/aryapreetam/luta")
    plugins {
        create("luta") {
            id = "io.github.aryapreetam.luta"
            implementationClass = "io.github.aryapreetam.luta.gradle.LutaPlugin"
            displayName = "Luta Gradle Plugin"
            description = "Zero-Skiko native HTML DOM engine for JetBrains Compose Multiplatform on Kotlin/Wasm"
            tags.set(listOf("compose", "multiplatform", "wasm", "dom", "web"))
        }
    }
}

mavenPublishing {
    coordinates(group.toString(), "luta-gradle-plugin", version.toString())
}
