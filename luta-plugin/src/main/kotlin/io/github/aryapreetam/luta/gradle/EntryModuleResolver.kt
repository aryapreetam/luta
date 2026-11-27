package io.github.aryapreetam.luta.gradle

import java.io.File

internal object EntryModuleResolver {
    fun resolve(outDir: File, preferredName: String?, projectName: String): File? {
        val cleanPreferred = preferredName?.takeIf { it.isNotBlank() }

        if (cleanPreferred != null) {
            val preferredMjs = outDir.resolve("$cleanPreferred.mjs")
            if (preferredMjs.exists()) return preferredMjs
            val preferredJs = outDir.resolve("$cleanPreferred.js")
            if (preferredJs.exists()) return preferredJs
        }

        val allJsFiles = outDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".mjs") || file.name.endsWith(".js")) &&
                !file.name.endsWith(".import-object.mjs") &&
                !file.name.endsWith(".js-builtins.mjs")
        } ?: emptyArray()

        val projectFiles = allJsFiles.filter { file ->
            file.name.contains(projectName) || (cleanPreferred != null && file.name.contains(cleanPreferred))
        }

        if (projectFiles.isNotEmpty()) {
            val withMain = projectFiles.firstOrNull { containsMainWrapper(it) }
            return withMain ?: projectFiles.first()
        }

        return allJsFiles.firstOrNull { containsMainWrapper(it) }
            ?: allJsFiles.firstOrNull { file ->
                !file.name.startsWith("kotlin-") &&
                    !file.name.startsWith("compose-") &&
                    !file.name.startsWith("androidx-") &&
                    !file.name.startsWith("kotlinx-")
            }
            ?: allJsFiles.firstOrNull()
    }

    private fun containsMainWrapper(file: File): Boolean {
        return try {
            file.readText().contains("mainWrapper")
        } catch (_: Exception) {
            false
        }
    }
}
