package de.florianwip.ktdeck.about

import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

internal object ReleaseInformation {
    private const val resourceRoot = "/META-INF/ktdeck"
    private const val appResourceRoot = "/de/florianwip/ktdeck"

    val version: String? by lazy {
        Properties().apply {
            javaClassResource("build.properties")?.use { load(it) }
        }.getProperty("version")
    }

    val changelog: String? by lazy { document("CHANGELOG.md") }

    val libraries: List<RuntimeLibrary> by lazy {
        javaClassResource("libraries.tsv")?.bufferedReader()?.useLines { lines ->
            lines.filter(String::isNotBlank).mapNotNull { line ->
                val columns = line.split('\t', limit = 5)
                if (columns.size != 5) return@mapNotNull null
                RuntimeLibrary(columns[0], columns[1], columns[2], columns[3],
                    columns[4].split('|').filter(String::isNotBlank))
            }.toList()
        }.orEmpty()
    }

    private fun javaClassResource(name: String) = javaClass.getResourceAsStream("$resourceRoot/$name")

    fun document(name: String): String? =
        javaClassResource(name)?.bufferedReader()?.use { it.readText() }

    fun documents(library: RuntimeLibrary): List<LicenseDocument> {
        val embedded = library.documents.mapNotNull { path ->
            document(path)?.let { LicenseDocument(path.substringAfterLast('/').substringAfter('-'), it) }
        }
        val fallback = when (library.license) {
            "Apache-2.0" -> {
                if (embedded.any { it.name.startsWith("LICENSE", ignoreCase = true) }) emptyList()
                else listOf("LICENSE")
            }
            "LGPL-3.0-only" -> listOf("licenses/LGPL-3.0.txt", "licenses/GPL-3.0.txt")
            else -> emptyList()
        }
        val extra = when {
            library.module == "org.jetbrains.pty4j:pty4j" ->
                listOf("licenses/Pty4J-NOTICE.txt", "licenses/WinPty-MIT.txt", "licenses/Windows-Terminal-MIT.txt")
            library.module.startsWith("org.jetbrains.skiko:") ->
                listOf("licenses/Skiko-NOTICE.txt", "licenses/Skia-BSD-3-Clause.txt")
            else -> emptyList()
        }
        val nativeLicenses = when {
            library.module.startsWith("org.jetbrains.skiko:skiko-awt-runtime-") ->
                listOf("Expat-MIT.txt", "HarfBuzz-COPYING.txt", "ICU74-LICENSE.txt", "LibJPEG-Turbo-LICENSE.txt",
                    "LibJPEG-Turbo-README.ijg.txt", "LibPNG-LICENSE.txt", "LibWebP-COPYING.txt",
                    "LibWebP-PATENTS.txt", "Wuffs-LICENSE.txt").map { "licenses/skia/$it" }
            else -> emptyList()
        }
        val supplemental = (fallback + extra + nativeLicenses).mapNotNull { path ->
            document(path)?.let { LicenseDocument(path.substringAfterLast('/'), it) }
        }
        val ptyLicense = if (library.license == "EPL-1.0") {
            javaClass.getResourceAsStream("$appResourceRoot/licenses/Pty4J-EPL-1.0.txt")?.bufferedReader()?.use {
                listOf(LicenseDocument("EPL-1.0", it.readText()))
            }.orEmpty()
        } else emptyList()
        return (embedded + ptyLicense + supplemental).distinct()
    }

    fun javaDocuments(): List<LicenseDocument> =
        listOf("LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION").mapNotNull { name ->
            val file = Path.of(System.getProperty("java.home"), "legal", "java.base", name)
            runCatching { if (file.isRegularFile()) LicenseDocument(name, file.readText()) else null }.getOrNull()
        }
}

internal data class LicenseDocument(val name: String, val text: String)

internal data class RuntimeLibrary(
    val module: String,
    val version: String,
    val license: String,
    val projectUrl: String,
    val documents: List<String>
)
