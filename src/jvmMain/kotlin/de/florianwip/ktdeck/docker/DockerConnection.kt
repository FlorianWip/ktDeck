package de.florianwip.ktdeck.docker

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.connections.SshConnection
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.io.ByteArrayOutputStream
import java.io.InterruptedIOException
import java.io.OutputStream
import java.nio.charset.CharacterCodingException
import java.time.Duration
import java.util.HexFormat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Executes ktDeck's Docker operations through the same authenticated SSH session. */
internal class DockerConnection(private val transport: DockerTransport) : AutoCloseable {
    constructor(ssh: SshConnection) : this(SshDockerTransport(ssh))

    fun onClose(callback: Runnable) = transport.onClose(callback)

    override fun close() = transport.close()

    fun list(): DockerSnapshot {
        val containers = listContainers()
        return DockerSnapshot(containers, withImageUsage(listImages()) { containers })
    }

    private fun listContainers(): List<DockerContainer> =
        DockerCommands.parseContainers(transport.execute(DockerCommands.listContainers, inventoryTimeout))

    private fun listImages(): List<DockerImage> =
        DockerCommands.parseImages(transport.execute(DockerCommands.listImages, inventoryTimeout))

    fun start(containers: List<DockerContainer>) {
        if (containers.isEmpty()) return
        transport.execute(DockerCommands.start(containers), containerActionTimeout)
    }

    fun stop(containers: List<DockerContainer>) {
        if (containers.isEmpty()) return
        transport.execute(DockerCommands.stop(containers), containerActionTimeout)
    }

    fun restart(containers: List<DockerContainer>) {
        if (containers.isEmpty()) return
        transport.execute(DockerCommands.restart(containers), containerActionTimeout)
    }

    fun pullImages(containers: List<DockerContainer>) {
        if (containers.isEmpty()) return
        val inspect = DockerCommands.inspectImages(containers)
        val images = DockerCommands.parseImageReferences(
            transport.execute(inspect, inventoryTimeout), containers.distinctBy { it.id }.size
        )
        var firstFailure: LocalizedIOException? = null
        for (reference in images) {
            try {
                transport.execute(DockerCommands.pullImage(reference), pullTimeout)
            } catch (failure: LocalizedIOException) {
                if (failure.text.id != TextId.DOCKER_COMMAND_FAILED) throw failure
                if (firstFailure == null) firstFailure = failure
            }
        }
        firstFailure?.let { throw it }
    }

    fun repullImage(image: DockerImage) {
        val reference = image.reference ?: throw LocalizedIOException(message(TextId.DOCKER_IMAGE_UNAVAILABLE))
        transport.execute(DockerCommands.pullImage(reference), pullTimeout)
    }

    fun buildCompose(request: DockerComposeBuild) {
        transport.execute(DockerCommands.buildCompose(request), buildTimeout)
    }

    fun buildDockerfile(request: DockerfileBuild) {
        transport.execute(DockerCommands.buildDockerfile(request), buildTimeout)
    }

    fun removeImage(image: DockerImage) {
        val images = listImages()
        val selected = images.firstOrNull { it.id == image.id && it.target == image.target }
            ?: throw LocalizedIOException(message(TextId.DOCKER_STALE_IMAGE))
        val count = selected.containerCount ?: withImageUsage(images, stopOnTimeout = true, containers = ::listContainers)
            .first { it.id == image.id && it.target == image.target }.containerCount
        when (count) {
            null -> throw LocalizedIOException(message(TextId.DOCKER_IMAGE_USAGE_UNKNOWN))
            0 -> Unit
            else -> throw LocalizedIOException(message(TextId.DOCKER_IMAGE_IN_USE))
        }
        val current = transport.execute(DockerCommands.inspectImageTarget(image), inventoryTimeout)
        DockerCommands.verifyImageTarget(image, current)
        transport.execute(DockerCommands.removeImage(image), containerActionTimeout)
    }

    fun removeImages(images: List<DockerImage>) {
        val selected = images.distinctBy { it.id to it.target }
        var removed = 0
        var firstFailure: Pair<String, LocalizedIOException>? = null
        for (image in selected) {
            try {
                removeImage(image)
                removed++
            } catch (failure: LocalizedIOException) {
                if (failure.text.id !in independentRemovalErrors) throw failure
                if (firstFailure == null) firstFailure = image.target to failure
            }
        }
        firstFailure?.let { (target, failure) ->
            throw LocalizedIOException(
                message(TextId.DOCKER_REMOVE_IMAGES_PARTIAL, removed, selected.size, target, failure.text),
                failure,
            )
        }
    }

    private fun withImageUsage(
        images: List<DockerImage>,
        stopOnTimeout: Boolean = false,
        containers: () -> List<DockerContainer>,
    ): List<DockerImage> {
        if (images.none { it.containerCount == null }) return images
        val imageIds = try {
            val existing = containers()
            if (existing.isEmpty()) return DockerCommands.applyInspectedUsage(images, emptyList())
            // A container's image ID can differ from its multi-platform index ID in the containerd store.
            val driver = transport.execute(DockerCommands.storageDriver, inventoryTimeout)
            if (!DockerCommands.isClassicStore(driver)) return images
            existing.chunked(64).flatMap { batch ->
                val output = transport.execute(DockerCommands.inspectContainerImageIds(batch), inventoryTimeout)
                DockerCommands.parseContainerImageIds(output, batch)
            }
        } catch (failure: LocalizedIOException) {
            if (failure.text.id == TextId.DOCKER_SESSION_CLOSED ||
                stopOnTimeout && failure.text.id == TextId.DOCKER_COMMAND_TIMEOUT
            ) throw failure
            return images
        }
        return DockerCommands.applyInspectedUsage(images, imageIds)
    }

    private companion object {
        val inventoryTimeout: Duration = Duration.ofSeconds(30)
        val containerActionTimeout: Duration = Duration.ofMinutes(3)
        val pullTimeout: Duration = Duration.ofMinutes(15)
        val buildTimeout: Duration = Duration.ofHours(1)
        val independentRemovalErrors = setOf(
            TextId.DOCKER_COMMAND_FAILED, TextId.DOCKER_STALE_IMAGE, TextId.DOCKER_IMAGE_IN_USE,
            TextId.DOCKER_IMAGE_USAGE_UNKNOWN,
        )
    }
}

internal interface DockerTransport : AutoCloseable {
    fun onClose(callback: Runnable)
    fun execute(command: String, timeout: Duration): String
}

private class SshDockerTransport(private val ssh: SshConnection) : DockerTransport {
    override fun onClose(callback: Runnable) {
        ssh.session().addCloseFutureListener { callback.run() }
    }

    override fun close() = ssh.close()

    override fun execute(command: String, timeout: Duration): String {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        val session = ssh.session()
        if (!session.isOpen) throw LocalizedIOException(message(TextId.DOCKER_SESSION_CLOSED))
        val stdout = BoundedOutput(4 * 1024 * 1024)
        val stderr = BoundedOutput(8 * 1024)
        val channel = session.createExecChannel(command)
        val closed = CountDownLatch(1)

        try {
            channel.addCloseFutureListener { closed.countDown() }
            channel.setOut(stdout)
            channel.setErr(stderr)
            val opened = channel.open()
            if (!opened.await(openTimeout)) {
                throw LocalizedIOException(message(TextId.DOCKER_COMMAND_TIMEOUT))
            }
            opened.verify(openTimeout)
            if (!closed.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw LocalizedIOException(message(TextId.DOCKER_COMMAND_TIMEOUT))
            }
            val exit = channel.exitStatus
            if (exit == null && !session.isOpen) throw LocalizedIOException(message(TextId.DOCKER_SESSION_CLOSED))
            val signal = channel.exitSignal.orEmpty().filterNot(Char::isISOControl).trim()
            if (exit != 0 || signal.isNotEmpty()) {
                val detail = stderr.text()
                    .lineSequence()
                    .map { it.filterNot(Char::isISOControl).trim() }
                    .filter(String::isNotEmpty)
                    .take(3)
                    .joinToString(" ")
                    .ifEmpty { signal.ifEmpty { exit?.toString() ?: "—" } }
                    .take(320)
                throw LocalizedIOException(message(TextId.DOCKER_COMMAND_FAILED, detail))
            }
            if (stdout.truncated) {
                throw LocalizedIOException(message(TextId.DOCKER_OUTPUT_TOO_LARGE))
            }
            return stdout.text()
        } finally {
            channel.close(true)
        }
    }

    private companion object {
        val openTimeout: Duration = Duration.ofSeconds(15)
    }
}

internal object DockerCommands {
    private val containerId = Regex("[0-9a-f]{64}")
    private val fullImageId = Regex("sha256:[0-9a-f]{64}")
    private val imageIdPrefix = Regex("(?:sha256:)?[0-9a-f]{12,64}")
    private val imageReference = Regex("""[a-zA-Z0-9\[][a-zA-Z0-9.:_/@+\[\]-]{0,1023}""")
    private val composeProjectName = Regex("[a-z0-9][a-z0-9_-]*")
    private const val registryLabel = "[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?"
    private const val repositoryPart = "[a-z0-9]+(?:(?:[._]|__|-+)[a-z0-9]+)*"
    private val buildTag = Regex(
        "(?:(?:$registryLabel(?:\\.$registryLabel)*|\\[[0-9a-fA-F:]+\\])(?::[0-9]+)?/)?" +
            "$repositoryPart(?:/$repositoryPart)*(?::[A-Za-z0-9_][A-Za-z0-9_.-]{0,127})?",
    )
    private const val maxBuildPathBytes = 4096
    private const val maxBuildCommandBytes = 16 * 1024
    private const val maxComposeFiles = 16
    private val classicDrivers = setOf(
        "aufs", "btrfs", "devicemapper", "fuse-overlayfs", "overlay", "overlay2", "vfs", "windowsfilter", "zfs",
    )

    // Docker uses Go templates. Hex fields keep tabs and newlines in labels out of the row delimiters.
    private const val containerFormat =
        """{{printf "%x\t%x\t%x\t%x\t%x\t%x\t%x\t%x\t%x" .ID .Names .Image .Status (.Label "com.docker.compose.project") (.Label "com.docker.compose.service") .State (.Label "com.docker.compose.project.config_files") (.Label "com.docker.compose.project.working_dir")}}"""
    private const val imageFormat = """{{printf "%x\t%x\t%x\t%x\t%x\t%x" .ID .Repository .Tag .Digest .Size .Containers}}"""
    private const val containerImageFormat = """{{printf "%x" .Config.Image}}"""
    private const val containerImageIdFormat = """{{printf "%x\t%x" .Id .Image}}"""
    private const val inspectImageFormat = """{{printf "%x\t%d\t%d" .Id (len .RepoTags) (len .RepoDigests)}}"""
    private const val driverFormat =
        """{{printf "%s" .Driver}}{{range .DriverStatus}}{{if eq (index . 0) "driver-type"}}{{printf "\ndriver-type=%s" (index . 1)}}{{end}}{{end}}"""

    val listContainers = command("docker", "container", "ls", "--all", "--no-trunc", "--format", containerFormat)
    val listImages = command("docker", "image", "ls", "--all", "--digests", "--no-trunc", "--format", imageFormat)
    val storageDriver = command("docker", "info", "--format", driverFormat)

    fun isClassicStore(output: String): Boolean = output.trim() in classicDrivers

    fun start(containers: List<DockerContainer>): String =
        command("docker", "container", "start", "--", *validatedIds(containers))

    fun stop(containers: List<DockerContainer>): String =
        command("docker", "container", "stop", "--", *validatedIds(containers))

    fun restart(containers: List<DockerContainer>): String =
        command("docker", "container", "restart", "--", *validatedIds(containers))

    fun inspectImages(containers: List<DockerContainer>): String =
        command("docker", "container", "inspect", "--format", containerImageFormat, "--", *validatedIds(containers))

    fun inspectContainerImageIds(containers: List<DockerContainer>): String =
        command("docker", "container", "inspect", "--format", containerImageIdFormat, "--", *validatedIds(containers))

    fun pullImage(reference: String): String =
        command("docker", "image", "pull", "--quiet", "--", validateReference(reference))

    fun buildCompose(request: DockerComposeBuild): String {
        if (!areComposeFilesValid(request.files)) invalidBuildPath()
        val directory = request.projectDirectory ?: parentDirectory(request.files.first())
        if (!isBuildPath(directory, isDirectory = true)) invalidBuildPath()
        request.projectName?.let { name ->
            if (!composeProjectName.matches(name)) {
                throw LocalizedIOException(message(TextId.DOCKER_BUILD_INVALID_NAME))
            }
        }
        val arguments = buildList {
            addAll(listOf("docker", "compose", "--project-directory", directory))
            request.files.forEach { addAll(listOf("-f", it)) }
            request.projectName?.let { addAll(listOf("-p", it)) }
            addAll(listOf("build", "--quiet"))
            if (request.noCache) add("--no-cache")
            if (request.pull) add("--pull")
        }
        return boundedBuildCommand("${command("cd", directory)} && ${command(*arguments.toTypedArray())}")
    }

    fun buildDockerfile(request: DockerfileBuild): String {
        if (!isBuildPath(request.file)) invalidBuildPath()
        val context = request.context ?: parentDirectory(request.file)
        if (!isBuildPath(context, isDirectory = true)) invalidBuildPath()
        if (!isBuildTag(request.tag)) throw LocalizedIOException(message(TextId.DOCKER_BUILD_INVALID_TAG))
        val arguments = buildList {
            addAll(listOf("docker", "build", "--quiet", "--file", request.file, "--tag", request.tag))
            if (request.noCache) add("--no-cache")
            if (request.pull) add("--pull")
            addAll(listOf("--", context))
        }
        return boundedBuildCommand(command(*arguments.toTypedArray()))
    }

    fun inspectImageTarget(image: DockerImage): String =
        command("docker", "image", "inspect", "--format", inspectImageFormat, "--", imageTarget(image))

    fun removeImage(image: DockerImage): String =
        command("docker", "image", "rm", "--no-prune", "--", imageTarget(image))

    fun verifyImageTarget(image: DockerImage, output: String) {
        val fields = output.trimEnd('\n', '\r').split('\t', limit = 4)
        if (fields.size != 3) invalidOutput()
        val id = decode(fields[0])
        if (!fullImageId.matches(id)) invalidOutput()
        val tags = fields[1].toIntOrNull()?.takeIf { it >= 0 } ?: invalidOutput()
        val digests = fields[2].toIntOrNull()?.takeIf { it >= 0 } ?: invalidOutput()
        if (id != image.id || (image.reference == null && (tags > 0 || digests > 0))) {
            throw LocalizedIOException(message(TextId.DOCKER_STALE_IMAGE))
        }
    }

    fun parseContainers(output: String): List<DockerContainer> =
        output.lineSequence().filter(String::isNotEmpty).map { line ->
            val fields = line.split('\t', limit = 10)
            if (fields.size != 9) invalidOutput()
            val id = decode(fields[0])
            if (!containerId.matches(id)) invalidOutput()
            val state = decode(fields[6])
            val project = decode(fields[4]).takeIf(String::isNotBlank)
            DockerContainer(
                id = id,
                name = decode(fields[1]),
                image = decode(fields[2]),
                status = decode(fields[3]),
                project = project,
                service = decode(fields[5]).takeIf(String::isNotBlank),
                state = DockerContainerState.entries.firstOrNull { it.name.equals(state, ignoreCase = true) }
                    ?: DockerContainerState.UNKNOWN,
                composeSource = project?.let { parseComposeSource(decode(fields[7]), decode(fields[8])) },
            )
        }.distinctBy { it.id }.sortedBy { it.name }.toList()

    fun parseImages(output: String): List<DockerImage> {
        val images = output.lineSequence().filter(String::isNotEmpty).map { line ->
            val fields = line.split('\t', limit = 7)
            if (fields.size != 6) invalidOutput()
            val id = decode(fields[0])
            if (!fullImageId.matches(id)) invalidOutput()
            val repository = imageField(fields[1])
            val tag = imageField(fields[2])
            val digest = imageField(fields[3])
            val size = decode(fields[4])
            val containerCount = decode(fields[5]).toIntOrNull()?.takeIf { it >= 0 }
            if ((repository != null) != (tag != null || digest != null)) invalidOutput()
            DockerImage(id, repository, tag, digest, size, containerCount)
        }.toList()
        val countsById = images.groupBy({ it.id }, { it.containerCount }).mapValues { (_, counts) ->
            counts.filterNotNull().distinct().singleOrNull()
        }
        return images.distinctBy { it.id to it.target }
            .map { it.copy(containerCount = countsById[it.id]) }
            .sortedWith(compareBy({ it.repository == null }, { it.target }, { it.id }))
    }

    fun parseContainerImageIds(output: String, containers: List<DockerContainer>): List<String> {
        val pendingIds = containers.mapTo(mutableSetOf()) { it.id }
        val imageIds = output.lineSequence().filter(String::isNotEmpty).map { line ->
            val fields = line.split('\t', limit = 3)
            if (fields.size != 2 || !pendingIds.remove(decode(fields[0]))) invalidOutput()
            val id = decode(fields[1])
            if (!fullImageId.matches(id)) invalidOutput()
            id
        }.toList()
        if (pendingIds.isNotEmpty()) invalidOutput()
        return imageIds
    }

    fun applyInspectedUsage(images: List<DockerImage>, imageIds: List<String>): List<DockerImage> {
        val listedIds = images.mapTo(mutableSetOf()) { it.id }
        val inspectedCounts = imageIds.groupingBy { it }.eachCount()
        val unusedCount = if (inspectedCounts.keys.all(listedIds::contains)) 0 else null
        return images.map { image ->
            if (image.containerCount != null) image
            else image.copy(containerCount = inspectedCounts[image.id] ?: unusedCount)
        }
    }

    fun parseImageReferences(output: String, expectedCount: Int): List<String> {
        val rows = output.removeSuffix("\n").removeSuffix("\r").lineSequence().toList()
        if (rows.size != expectedCount) invalidOutput()
        return rows.map { validateReference(decode(it)) }.distinct()
    }

    private fun validatedIds(containers: List<DockerContainer>): Array<String> {
        val ids = containers.map { it.id }.distinct()
        if (ids.isEmpty() || ids.any { !containerId.matches(it) }) invalidOutput()
        return ids.toTypedArray()
    }

    private fun validateReference(reference: String): String {
        if (!imageReference.matches(reference) || imageIdPrefix.matches(reference)) {
            throw LocalizedIOException(message(TextId.DOCKER_IMAGE_UNAVAILABLE))
        }
        return reference
    }

    private fun imageTarget(image: DockerImage): String {
        if (!fullImageId.matches(image.id)) invalidOutput()
        return image.reference?.let(::validateReference) ?: image.id
    }

    private fun imageField(hex: String): String? = decode(hex).takeUnless { it.isBlank() || it == "<none>" }

    private fun parseComposeSource(filesLabel: String, directoryLabel: String): DockerComposeSource? {
        val files = filesLabel.split(',', limit = maxComposeFiles + 1)
        val directory = directoryLabel.takeIf(String::isNotEmpty)
        if (!areComposeFilesValid(files) || directory != null && !isBuildPath(directory, isDirectory = true)) return null
        return DockerComposeSource(files, directory)
    }

    private fun areComposeFilesValid(files: List<String>): Boolean =
        files.size in 1..maxComposeFiles && files.all { isBuildPath(it) }

    private fun isBuildPath(path: String, isDirectory: Boolean = false): Boolean {
        if (!path.startsWith('/') || path.length > maxBuildPathBytes || path.any(Char::isISOControl)) return false
        if (!isDirectory) {
            val filename = path.substringAfterLast('/')
            if (filename.isEmpty() || filename == "." || filename == "..") return false
        }
        return try {
            path.encodeToByteArray(throwOnInvalidSequence = true).size <= maxBuildPathBytes
        } catch (_: CharacterCodingException) {
            false
        }
    }

    private fun isBuildTag(tag: String): Boolean {
        if (tag.length > 384 || !buildTag.matches(tag)) return false
        if (fullImageId.matches(tag) || containerId.matches(tag)) return false
        val lastColon = tag.lastIndexOf(':')
        val repositoryLength = if (lastColon > tag.lastIndexOf('/')) lastColon else tag.length
        return repositoryLength <= 255
    }

    private fun parentDirectory(path: String): String = path.substringBeforeLast('/').ifEmpty { "/" }

    private fun boundedBuildCommand(command: String): String {
        if (command.encodeToByteArray().size > maxBuildCommandBytes) invalidBuildPath()
        return command
    }

    private fun invalidBuildPath(): Nothing = throw LocalizedIOException(message(TextId.DOCKER_BUILD_INVALID_PATH))

    private fun command(vararg arguments: String): String =
        arguments.joinToString(" ") { argument -> "'${argument.replace("'", "'\\''")}'" }

    private fun decode(hex: String): String = try {
        HexFormat.of().parseHex(hex).decodeToString(throwOnInvalidSequence = true)
    } catch (failure: IllegalArgumentException) {
        invalidOutput(failure)
    } catch (failure: CharacterCodingException) {
        invalidOutput(failure)
    }

    private fun invalidOutput(cause: Throwable? = null): Nothing =
        throw LocalizedIOException(message(TextId.DOCKER_INVALID_OUTPUT), cause)
}

private class BoundedOutput(private val limit: Int) : OutputStream() {
    private val bytes = ByteArrayOutputStream()

    @Volatile
    var truncated = false
        private set

    @Synchronized
    override fun write(value: Int) {
        if (bytes.size() == limit) truncated = true else bytes.write(value)
    }

    @Synchronized
    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        val count = minOf(length, limit - bytes.size())
        bytes.write(buffer, offset, count)
        if (count < length) truncated = true
    }

    @Synchronized
    fun text(): String = bytes.toString(Charsets.UTF_8)
}
