import java.util.Properties
import java.util.zip.ZipFile
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService

val runtimeArtifacts = configurations.named("jvmRuntimeClasspath")
val licenseCatalog = layout.projectDirectory.file("packaging/legal/library-licenses.tsv")
val releaseVersion = project.version.toString()
val generated = layout.buildDirectory.dir("generated/ktdeckRelease/META-INF/ktdeck")
val javaLauncher = extensions.getByType<JavaToolchainService>().launcherFor {
    languageVersion.set(JavaLanguageVersion.of(25))
}
val javaRelease = javaLauncher.map { it.metadata.installationPath.file("release") }

val runtimeModules = runtimeArtifacts.map { configuration ->
    configuration.incoming.artifacts.artifacts
        .mapNotNull { artifact ->
            val id = artifact.id.componentIdentifier as? ModuleComponentIdentifier ?: return@mapNotNull null
            id to artifact.file
        }
        .groupBy({ it.first }, { it.second })
}

val generateReleaseMetadata by tasks.registering {
    inputs.files(runtimeArtifacts)
    inputs.property("runtimeModules", runtimeModules.map { modules ->
        modules.keys.map { "${it.group}:${it.module}:${it.version}" }.sorted()
    })
    inputs.file(licenseCatalog)
    inputs.file(javaRelease)
    inputs.property("appVersion", releaseVersion)
    outputs.dir(generated)

    doLast {
        val root = generated.get().asFile
        root.deleteRecursively()
        root.mkdirs()
        val rules = licenseCatalog.asFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { row ->
                val columns = row.split('|')
                check(columns.size == 3 && columns.none(String::isBlank)) { "Invalid license rule: $row" }
                columns
            }
        val runtime = Properties().apply { javaRelease.get().asFile.inputStream().use(::load) }
        val javaVersion = runtime.getProperty("JAVA_RUNTIME_VERSION").removeSurrounding("\"")
        val javaVendor = runtime.getProperty("IMPLEMENTOR").removeSurrounding("\"")
        root.resolve("build.properties").writeText("version=$releaseVersion\njavaRuntimeVersion=$javaVersion\njavaVendor=$javaVendor\n")

        val legalFile = Regex("(LICENSE|NOTICE|COPYING|COPYRIGHT|THIRD[-_ ]?PARTY|AL2\\.0|LGPL2\\.1).*", RegexOption.IGNORE_CASE)
        val rows = runtimeModules.get().map { (id, files) ->
            val module = "${id.group}:${id.module}"
            val rule = rules.firstOrNull { (pattern) ->
                when {
                    ':' in pattern -> pattern == module
                    pattern.endsWith(".*") -> id.group.startsWith(pattern.removeSuffix("*"))
                    else -> id.group == pattern
                }
            }

            val documents = mutableListOf<String>()
            for (file in files.filter { it.extension == "jar" }.sortedBy { it.name }) {
                ZipFile(file).use { jar ->
                    jar.entries().asSequence().filter { entry ->
                        !entry.isDirectory && entry.size in 1..524_288 &&
                            !entry.name.endsWith(".class") && legalFile.matches(entry.name.substringAfterLast('/'))
                    }.sortedBy { it.name }.forEach { entry ->
                        val fileName = entry.name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val directory = root.resolve("notices/${id.group}/${id.module}/${id.version}")
                        directory.mkdirs()
                        val relative = "notices/${id.group}/${id.module}/${id.version}/${documents.size}-$fileName"
                        jar.getInputStream(entry).use { input -> root.resolve(relative).outputStream().use { input.copyTo(it) } }
                        documents.add(relative)
                    }
                }
            }
            listOf(module, id.version, rule?.get(1).orEmpty(), rule?.get(2).orEmpty(), documents.joinToString("|"))
                .joinToString("\t")
        }.sorted()
        root.resolve("libraries.tsv").writeText(rows.joinToString("\n", postfix = "\n"))
    }
}

tasks.named<Copy>("jvmProcessResources") {
    dependsOn(generateReleaseMetadata)
    into("META-INF/ktdeck") {
        from(generated)
        from(rootProject.file("LICENSE"), rootProject.file("NOTICE"), rootProject.file("THIRD_PARTY_NOTICES.md"))
        from(rootProject.file("CHANGELOG.md"))
        from(rootProject.file("docs/privacy.md"), rootProject.file("docs/datenschutz.md"))
        into("licenses") {
            from(rootProject.fileTree("packaging/legal") { include("**/*.txt") })
        }
    }
}

val verifyReleaseMetadata by tasks.registering {
    dependsOn(generateReleaseMetadata)
    doLast {
        val rows = generated.get().file("libraries.tsv").asFile.readLines().filter { it.isNotBlank() }
        check(rows.isNotEmpty()) { "The desktop runtime inventory is empty." }
        val unknown = rows.map { it.split('\t') }.filter { it[2].isBlank() }.map { "${it[0]}:${it[1]}" }
        check(unknown.isEmpty()) { "Review licenses in packaging/legal/library-licenses.tsv for: ${unknown.joinToString()}" }
    }
}

tasks.register<Sync>("releaseInformation") {
    dependsOn(verifyReleaseMetadata)
    from(generated)
    from("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.md", "docs/privacy.md", "docs/datenschutz.md")
    into("licenses") {
        from(fileTree("packaging/legal") { include("**/*.txt") })
        from("src/jvmMain/resources/de/florianwip/ktdeck/licenses")
        from("src/jvmMain/resources/de/florianwip/ktdeck/icons/LICENSE") { rename { "Material-Icons-Apache-2.0.txt" } }
    }
    into(layout.buildDirectory.dir("release-information"))
}

tasks.matching { it.name == "packageDistributionForCurrentOS" }.configureEach {
    dependsOn(verifyReleaseMetadata)
}
