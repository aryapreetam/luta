package io.github.aryapreetam.luta.gradle

import java.io.File
import java.security.MessageDigest
import java.util.Base64

/**
 * Gradle-independent generator for deterministic `luta-manifest.json` asset integrity manifests
 * containing byte sizes, lowercase hex SHA-256 digests, and W3C SRI `sha384-...` values.
 */
object AssetManifestGenerator {

    const val DEFAULT_MANIFEST_NAME: String = "luta-manifest.json"
    private const val SCHEMA_VERSION: Int = 1

    fun generate(
        distDir: File,
        outputFile: File = distDir.resolve(DEFAULT_MANIFEST_NAME)
    ): File {
        require(distDir.isDirectory) {
            "Distribution directory does not exist: ${distDir.absolutePath}"
        }
        val distRoot = distDir.canonicalFile
        val targetFile = outputFile.canonicalFile

        val entries = distRoot.walkTopDown()
            .filter { it.isFile && it.canonicalFile != targetFile }
            .map { file ->
                val relPath = file.relativeTo(distRoot).path.replace(File.separatorChar, '/')
                relPath to file
            }
            .sortedBy { it.first }
            .toList()

        val json = buildString {
            appendLine("{")
            appendLine("""  "schemaVersion": $SCHEMA_VERSION,""")
            appendLine("""  "algorithm": "sha384",""")
            appendLine("""  "assets": {""")
            entries.forEachIndexed { idx, (relPath, file) ->
                val bytes = file.readBytes()
                val sha256Hex = toLowerHex(MessageDigest.getInstance("SHA-256").digest(bytes))
                val sha384B64 = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-384").digest(bytes))
                val comma = if (idx < entries.lastIndex) "," else ""
                appendLine("""    ${jsonString(relPath)}: {""")
                appendLine("""      "sizeBytes": ${bytes.size},""")
                appendLine("""      "sha256": ${jsonString(sha256Hex)},""")
                appendLine("""      "integrity": ${jsonString("sha384-$sha384B64")}""")
                appendLine("""    }$comma""")
            }
            appendLine("  }")
            append("}")
            appendLine()
        }

        targetFile.parentFile?.mkdirs()
        targetFile.writeText(json, Charsets.UTF_8)
        return targetFile
    }

    private fun toLowerHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    private fun jsonString(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u")
                    append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }
}
