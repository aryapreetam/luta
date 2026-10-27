plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
}

allprojects {
    group = findProperty("libGroup") ?: "io.github.aryapreetam.luta"
    version = findProperty("libVersion") ?: "0.0.1"
}
