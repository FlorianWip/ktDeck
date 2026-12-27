package de.florianwip.ktdeck.docker

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.io.InterruptedIOException
import java.time.Duration
import java.util.HexFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DockerCommandsTest {
    private val firstId = "1".repeat(64)
    private val secondId = "2".repeat(64)
    private val thirdId = "3".repeat(64)
    private val firstImageId = "sha256:$firstId"
    private val secondImageId = "sha256:$secondId"

    @Test
    fun emptyInventoryContainsNoContainersProjectsOrImages() {
        val inventory = DockerSnapshot(DockerCommands.parseContainers(""), DockerCommands.parseImages(""))

        assertTrue(inventory.containers.isEmpty())
        assertTrue(inventory.projects.isEmpty())
        assertTrue(inventory.images.isEmpty())
    }

    @Test
    fun inventoryGroupsComposeMembersAndPreservesEscapedLabels() {
        val projectName = "projekt \t ä\nzweite Zeile"
        val directory = "/srv/Compose project"
        val files = listOf("$directory/compose.yaml", "$directory/compose.override.yaml")
        val filesLabel = files.joinToString(",")
        val output = listOf(
            row(firstId, "worker", "worker:latest", "Exited (0) 3 days ago", projectName, "worker", "exited", filesLabel, directory),
            row(secondId, "web", "nginx:stable", "Up 7 hours (healthy)", projectName, "web", "running", filesLabel, directory),
            row(thirdId, "standalone", "alpine:3", "Created", "", "", "created", "", ""),
        ).joinToString("\n", postfix = "\n")

        val inventory = DockerSnapshot(DockerCommands.parseContainers(output))

        assertEquals(listOf("standalone", "web", "worker"), inventory.containers.map { it.name })
        assertEquals(
            listOf(DockerContainerState.CREATED, DockerContainerState.RUNNING, DockerContainerState.EXITED),
            inventory.containers.map { it.state },
        )
        assertEquals(null, inventory.containers.first().service)
        assertEquals("Up 7 hours (healthy)", inventory.containers[1].status)
        assertEquals(listOf(DockerComposeProject(projectName, inventory.containers.drop(1))), inventory.projects)
        assertEquals(DockerComposeSource(files, directory), inventory.projects.single().buildSource)
    }

    @Test
    fun incompleteInventoryOrInvalidEncodingIsRejected() {
        assertInvalidOutput { DockerCommands.parseContainers(row(firstId, "web", "nginx:stable")) }
        assertInvalidOutput { DockerCommands.parseContainers(row("123", "web", "nginx:stable", "Up", "", "", "running", "", "")) }
        assertInvalidOutput { DockerCommands.parseContainers("${hex(firstId)}\tgg\t61\t61\t\t\t61\t\t") }
        assertInvalidOutput { DockerCommands.parseContainers("${hex(firstId)}\tff\t61\t61\t\t\t61\t\t") }
    }

    @Test
    fun containerActionsAreAvailableForTheMatchingDockerStates() {
        val unknown = DockerCommands.parseContainers(row(firstId, "web", "nginx", "Deferred", "", "", "future", "", ""))
        val states = DockerContainerState.entries

        assertEquals(DockerContainerState.UNKNOWN, unknown.single().state)
        assertEquals(listOf(DockerContainerState.CREATED, DockerContainerState.EXITED), states.filter { it.canStart })
        val active = listOf(DockerContainerState.RESTARTING, DockerContainerState.RUNNING, DockerContainerState.PAUSED)
        assertEquals(active, states.filter { it.canStop })
        assertEquals(active, states.filter { it.canRestart })
    }

    @Test
    fun commandsUseOnlySelectedFullContainerIds() {
        val selected = listOf(container(firstId), container(secondId), container(firstId))

        assertEquals("'docker' 'container' 'start' '--' '$firstId' '$secondId'", DockerCommands.start(selected))
        assertEquals("'docker' 'container' 'stop' '--' '$firstId' '$secondId'", DockerCommands.stop(selected))
        assertEquals("'docker' 'container' 'restart' '--' '$firstId' '$secondId'", DockerCommands.restart(selected))
        assertEquals(
            """'docker' 'container' 'inspect' '--format' '{{printf "%x" .Config.Image}}' '--' '$firstId' '$secondId'""",
            DockerCommands.inspectImages(selected)
        )
        assertInvalidOutput { DockerCommands.restart(listOf(container(firstId), container("-q"))) }
        assertInvalidOutput { DockerCommands.inspectImages(listOf(container("'$firstId"))) }
    }

    @Test
    fun ambiguousAndInvalidComposeSourcesAreNotPrefilled() {
        val containers = listOf(
            row(firstId, "web", "nginx", "Up", "project", "web", "running", "/srv/compose.yaml", ""),
            row(secondId, "worker", "worker", "Up", "project", "worker", "running", "compose.yaml", "/srv"),
            row(thirdId, "api", "api", "Up", "project", "api", "running", "/else/compose.yaml", "/else"),
        ).joinToString("\n")
        val inventory = DockerSnapshot(DockerCommands.parseContainers(containers))

        assertEquals(DockerComposeSource(listOf("/srv/compose.yaml"), null), inventory.containers[1].composeSource)
        assertEquals(null, inventory.containers[2].composeSource)
        assertEquals(null, inventory.projects.single().buildSource)
    }

    @Test
    fun composeBuildPreservesFileOrderAndQuotesTheWorkingDirectory() {
        val request = DockerComposeBuild(
            files = listOf("/srv/Main project/compose.yaml", "/srv/Main project/overrides.yml"),
            projectDirectory = "/srv/team's project",
            projectName = "app_2-preview",
            noCache = true,
            pull = true,
        )

        assertEquals(
            """'cd' '/srv/team'\''s project' && 'docker' 'compose' '--project-directory' '/srv/team'\''s project' """ +
                """'-f' '/srv/Main project/compose.yaml' '-f' '/srv/Main project/overrides.yml' """ +
                """'-p' 'app_2-preview' 'build' '--quiet' '--no-cache' '--pull'""",
            DockerCommands.buildCompose(request),
        )
        assertEquals(
            "'cd' '/srv/project' && 'docker' 'compose' '--project-directory' '/srv/project' '-f' '/srv/project/compose.yml' 'build' '--quiet'",
            DockerCommands.buildCompose(DockerComposeBuild(files = listOf("/srv/project/compose.yml"))),
        )
    }

    @Test
    fun dockerfileBuildUsesAQuotedAbsoluteFileAndIndependentContext() {
        val build = DockerfileBuild(
            file = "/srv/with space/owner's Dockerfile",
            tag = "registry.example:5000/org/web:RC_1",
            context = "/srv/build context",
            noCache = true,
            pull = true,
        )

        assertEquals(
            """'docker' 'build' '--quiet' '--file' '/srv/with space/owner'\''s Dockerfile' '--tag' """ +
                """'registry.example:5000/org/web:RC_1' '--no-cache' '--pull' '--' '/srv/build context'""",
            DockerCommands.buildDockerfile(build),
        )
        assertEquals(
            "'docker' 'build' '--quiet' '--file' '/Dockerfile' '--tag' 'app' '--' '/'",
            DockerCommands.buildDockerfile(DockerfileBuild("/Dockerfile", "app")),
        )
        val ipv6 = DockerCommands.buildDockerfile(DockerfileBuild("/Dockerfile", "[2001:db8::1]:5000/app:latest"))
        assertTrue("'[2001:db8::1]:5000/app:latest'" in ipv6)
    }

    @Test
    fun buildsRejectInvalidInputsBeforeSendingAnSshCommand() {
        val transport = ScriptedTransport()
        val connection = DockerConnection(transport)
        for (path in listOf("./Dockerfile", "https://example.invalid/Dockerfile", "/bad\nDockerfile", "/", "/x/..")) {
            assertBuildError(TextId.DOCKER_BUILD_INVALID_PATH) { connection.buildDockerfile(DockerfileBuild(path, "app:latest")) }
        }
        for (tag in listOf("app@sha256:$firstId", "sha256:$firstId", "app:--bad", "app:bad tag", "team/UPPER:latest", "--push")) {
            assertBuildError(TextId.DOCKER_BUILD_INVALID_TAG) { connection.buildDockerfile(DockerfileBuild("/Dockerfile", tag)) }
        }
        assertBuildError(TextId.DOCKER_BUILD_INVALID_PATH) {
            connection.buildDockerfile(DockerfileBuild("/Dockerfile", "app", context = "./context"))
        }
        assertBuildError(TextId.DOCKER_BUILD_INVALID_PATH) {
            connection.buildCompose(DockerComposeBuild(List(17) { "/srv/$it.yml" }))
        }
        assertBuildError(TextId.DOCKER_BUILD_INVALID_NAME) {
            connection.buildCompose(DockerComposeBuild(listOf("/compose.yml"), projectName = "Invalid Project"))
        }
        transport.assertComplete()
    }

    @Test
    fun buildsSendOnlyTheValidatedCommands() {
        val compose = DockerComposeBuild(listOf("/srv/compose.yml"), projectName = "preview")
        val dockerfile = DockerfileBuild("/srv/Dockerfile", "preview:latest")
        val transport = ScriptedTransport(
            DockerCommands.buildCompose(compose) to "",
            DockerCommands.buildDockerfile(dockerfile) to "sha256:$firstId",
        )
        val connection = DockerConnection(transport)

        connection.buildCompose(compose)
        connection.buildDockerfile(dockerfile)

        transport.assertComplete()
    }

    @Test
    fun inventoryIncludesDistinctTagsDigestsAndUntaggedImages() {
        val repository = "registry.example:5000/team/web"
        val digest = "sha256:$thirdId"
        val output = listOf(
            row(firstImageId, repository, "latest", digest, "20 MB", "1"),
            row(firstImageId, repository, "preview", digest, "20 MB", "N/A"),
            row(secondImageId, "<none>", "<none>", "<none>", "3.5 MB", "N/A"),
            row(firstImageId, "$repository-digest", "<none>", digest, "20 MB", "1"),
            row(firstImageId, repository, "latest", digest, "20 MB", "1"),
        ).joinToString("\n", postfix = "\n")

        val images = DockerCommands.parseImages(output)

        assertEquals(
            listOf("$repository-digest@$digest", "$repository:latest", "$repository:preview", secondImageId),
            images.map { it.target },
        )
        assertEquals(listOf(1, 1, 1, null), images.map { it.containerCount })
        assertEquals(digest, images[1].digest)
        assertEquals(null, images.last().reference)
        assertEquals("3.5 MB", images.last().size)
        assertInvalidOutput { DockerCommands.parseImages(row("123", repository, "latest", digest, "20 MB", "0")) }
    }

    @Test
    fun pullUsesEachInspectedRegistryReferenceOnce() {
        val tag = "registry.example:5000/team/web:stable"
        val digest = "registry.example/team/app@sha256:${"a".repeat(64)}"
        val output = listOf(tag, digest, tag).joinToString("\r\n", postfix = "\r\n", transform = ::hex)

        assertEquals(listOf(tag, digest), DockerCommands.parseImageReferences(output, 3))
        assertEquals("'docker' 'image' 'pull' '--quiet' '--' '$digest'", DockerCommands.pullImage(digest))
        assertInvalidOutput { DockerCommands.parseImageReferences(output, 4) }
    }

    @Test
    fun imageIdsAndUnsafeArgumentsAreRejectedBeforePulling() {
        for (reference in listOf("", "sha256:$firstId", "--all-tags", "image'bad:tag", "image\n:tag")) {
            val failure = assertFailsWith<LocalizedIOException> { DockerCommands.pullImage(reference) }
            assertEquals(TextId.DOCKER_IMAGE_UNAVAILABLE, failure.text.id)
        }
        val failure = assertFailsWith<LocalizedIOException> {
            DockerCommands.parseImageReferences(row("sha256:$firstId"), 1)
        }
        assertEquals(TextId.DOCKER_IMAGE_UNAVAILABLE, failure.text.id)
    }

    @Test
    fun removalTargetsOneExactReferenceOrAnUntaggedImageId() {
        val repository = "registry.example:5000/team/web"
        val tag = DockerImage(firstImageId, repository, "preview", null, "20 MB")
        val digest = DockerImage(firstImageId, repository, null, "sha256:$thirdId", "20 MB")
        val dangling = DockerImage(secondImageId, null, null, null, "3.5 MB")

        assertEquals("'docker' 'image' 'rm' '--no-prune' '--' '$repository:preview'", DockerCommands.removeImage(tag))
        assertEquals(
            "'docker' 'image' 'rm' '--no-prune' '--' '$repository@sha256:$thirdId'", DockerCommands.removeImage(digest)
        )
        assertEquals("'docker' 'image' 'rm' '--no-prune' '--' '$secondImageId'", DockerCommands.removeImage(dangling))
        DockerCommands.verifyImageTarget(tag, "${hex(firstImageId)}\t2\t1\n")
        DockerCommands.verifyImageTarget(dangling, "${hex(secondImageId)}\t0\t0\n")
        assertInvalidOutput { DockerCommands.removeImage(dangling.copy(id = "--force")) }
    }

    @Test
    fun removalRejectsATagThatMovedAndAnImageThatGainedAReference() {
        val tag = DockerImage(firstImageId, "web", "latest", null, "20 MB")
        val dangling = DockerImage(firstImageId, null, null, null, "20 MB")

        val moved = assertFailsWith<LocalizedIOException> {
            DockerCommands.verifyImageTarget(tag, "${hex(secondImageId)}\t1\t1\n")
        }
        val gainedTag = assertFailsWith<LocalizedIOException> {
            DockerCommands.verifyImageTarget(dangling, "${hex(firstImageId)}\t1\t0\n")
        }
        assertEquals(TextId.DOCKER_STALE_IMAGE, moved.text.id)
        assertEquals(TextId.DOCKER_STALE_IMAGE, gainedTag.text.id)
    }

    @Test
    fun classicUsageIncludesStoppedContainersAndFollowsImmutableIdsAcrossTags() {
        val running = container(firstId)
        val stopped = container(secondId).copy(name = "worker", state = DockerContainerState.EXITED)
        val transport = ScriptedTransport(
            DockerCommands.listContainers to listOf(containerRow(running), containerRow(stopped)).joinToString("\n"),
            DockerCommands.listImages to listOf(
                row(firstImageId, "registry/web", "latest", "<none>", "20 MB", "N/A"),
                row(firstImageId, "registry/web", "preview", "<none>", "20 MB", "N/A"),
                row(secondImageId, "nginx", "latest", "<none>", "3.5 MB", "N/A"),
            ).joinToString("\n"),
            DockerCommands.storageDriver to "overlay2\n",
            DockerCommands.inspectContainerImageIds(listOf(running, stopped)) to listOf(
                row(running.id, firstImageId), row(stopped.id, firstImageId),
            ).joinToString("\n"),
        )

        val images = DockerConnection(transport).list().images.associate { it.target to it.containerCount }

        assertEquals(mapOf("nginx:latest" to 0, "registry/web:latest" to 2, "registry/web:preview" to 2), images)
        assertTrue(DockerCommands.listContainers.startsWith("'docker' 'container' 'ls' '--all' "))
        transport.assertComplete()
    }

    @Test
    fun ambiguousOrIncompleteContainerDataLeavesUsageUnknown() {
        val running = container(firstId)
        val other = container(secondId)
        val known = DockerImage(firstImageId, "web", "latest", null, "20 MB", 2)
        val unknown = DockerImage(secondImageId, "worker", "latest", null, "20 MB")

        assertEquals(
            listOf(known, unknown),
            DockerCommands.applyInspectedUsage(listOf(known, unknown), listOf("sha256:$thirdId")),
        )
        assertEquals(
            listOf(known, unknown.copy(containerCount = 1)),
            DockerCommands.applyInspectedUsage(listOf(known, unknown), listOf(secondImageId, "sha256:$thirdId")),
        )
        assertInvalidOutput { DockerCommands.parseContainerImageIds(row(running.id, firstImageId), listOf(running, other)) }
        val transport = ScriptedTransport(
            DockerCommands.listContainers to containerRow(running),
            DockerCommands.listImages to row(secondImageId, "worker", "latest", "<none>", "20 MB", "N/A"),
            DockerCommands.storageDriver to "overlayfs\ndriver-type=io.containerd.snapshotter.v1\n",
        )
        assertEquals(null, DockerConnection(transport).list().images.single().containerCount)
        transport.assertComplete()
    }

    @Test
    fun removalRechecksStoppedContainerUsageBeforeIssuingAnyRemoval() {
        val selected = DockerImage(firstImageId, "registry/web", "latest", null, "20 MB", 0)
        val stopped = container(secondId).copy(state = DockerContainerState.EXITED)
        val transport = ScriptedTransport(
            DockerCommands.listImages to row(firstImageId, "registry/web", "latest", "<none>", "20 MB", "N/A"),
            DockerCommands.listContainers to containerRow(stopped),
            DockerCommands.storageDriver to "overlay2\n",
            DockerCommands.inspectContainerImageIds(listOf(stopped)) to row(stopped.id, firstImageId),
        )

        val failure = assertFailsWith<LocalizedIOException> { DockerConnection(transport).removeImage(selected) }

        assertEquals(TextId.DOCKER_IMAGE_IN_USE, failure.text.id)
        transport.assertComplete()
    }

    @Test
    fun removalRequiresAConfirmedUnusedImageAndVerifiesTheTargetAgain() {
        val selected = DockerImage(firstImageId, "registry/web", "latest", null, "20 MB", 0)
        val used = container(secondId)
        val transport = ScriptedTransport(
            DockerCommands.listImages to row(firstImageId, "registry/web", "latest", "<none>", "20 MB", "N/A"),
            DockerCommands.listContainers to containerRow(used),
            DockerCommands.storageDriver to "overlay2\n",
            DockerCommands.inspectContainerImageIds(listOf(used)) to row(used.id, secondImageId),
        )
        val verified = ScriptedTransport(
            DockerCommands.listImages to row(firstImageId, "registry/web", "latest", "<none>", "20 MB", "0"),
            DockerCommands.inspectImageTarget(selected) to "${hex(firstImageId)}\t1\t0\n",
            DockerCommands.removeImage(selected) to "",
        )

        val failure = assertFailsWith<LocalizedIOException> { DockerConnection(transport).removeImage(selected) }

        assertEquals(TextId.DOCKER_IMAGE_USAGE_UNKNOWN, failure.text.id)
        transport.assertComplete()
        DockerConnection(verified).removeImage(selected)
        verified.assertComplete()
    }

    @Test
    fun bulkRemovalRemovesOnlyTheDistinctSelectedReferences() {
        val selected = DockerImage(firstImageId, "registry/web", "latest", null, "20 MB", 0)
        val secondTag = selected.copy(tag = "preview")
        val unrelated = DockerImage(secondImageId, "registry/worker", "latest", null, "30 MB", 0)
        val transport = ScriptedTransport(
            DockerCommands.listImages to imageRows(selected, secondTag, unrelated),
            DockerCommands.inspectImageTarget(selected) to "${hex(firstImageId)}\t2\t0\n",
            "'docker' 'image' 'rm' '--no-prune' '--' 'registry/web:latest'" to "",
            DockerCommands.listImages to imageRows(secondTag, unrelated),
            DockerCommands.inspectImageTarget(secondTag) to "${hex(firstImageId)}\t1\t0\n",
            "'docker' 'image' 'rm' '--no-prune' '--' 'registry/web:preview'" to "",
        )

        DockerConnection(transport).removeImages(listOf(selected, selected.copy(size = "20.0 MB"), secondTag))

        transport.assertComplete()
    }

    @Test
    fun bulkRemovalContinuesAfterConflictAndNeverRemovesAReplacedReference() {
        val conflict = DockerImage(firstImageId, "registry/web", "latest", null, "20 MB", 0)
        val safe = DockerImage(secondImageId, "registry/worker", "latest", null, "30 MB", 0)
        val moved = DockerImage("sha256:$thirdId", "registry/job", "latest", null, "50 MB", 0)
        val failure = LocalizedIOException(message(TextId.DOCKER_COMMAND_FAILED, "Image has a dependent child"))
        val listing = imageRows(conflict, safe, moved.copy(id = secondImageId))
        val transport = ScriptedTransport(
            DockerCommands.listImages to listing,
            DockerCommands.inspectImageTarget(conflict) to "${hex(firstImageId)}\t1\t0\n",
            DockerCommands.removeImage(conflict) to failure,
            DockerCommands.listImages to listing,
            DockerCommands.listImages to listing,
            DockerCommands.inspectImageTarget(safe) to "${hex(secondImageId)}\t2\t0\n",
            DockerCommands.removeImage(safe) to "",
        )

        val partial = assertFailsWith<LocalizedIOException> {
            DockerConnection(transport).removeImages(listOf(conflict, moved, safe))
        }

        assertEquals(message(TextId.DOCKER_REMOVE_IMAGES_PARTIAL, 1, 3, conflict.target, failure.text), partial.text)
        assertSame(failure, partial.cause)
        transport.assertComplete()
    }

    @Test
    fun bulkRemovalStopsIfTheUsageCheckTimesOutOrTheSessionCloses() {
        val selected = DockerImage(firstImageId, "registry/web", "latest", null, "20 MB", 0)
        val other = DockerImage(secondImageId, "registry/worker", "latest", null, "30 MB", 0)
        for (error in listOf(TextId.DOCKER_COMMAND_TIMEOUT, TextId.DOCKER_SESSION_CLOSED)) {
            val failure = LocalizedIOException(message(error))
            val transport = ScriptedTransport(
                DockerCommands.listImages to imageRows(selected.copy(containerCount = null), other),
                DockerCommands.listContainers to failure,
            )

            val result = assertFailsWith<LocalizedIOException> {
                DockerConnection(transport).removeImages(listOf(selected, other))
            }

            assertSame(failure, result)
            transport.assertComplete()
        }
    }

    @Test
    fun bulkRemovalPropagatesInterruptionImmediately() {
        val selected = DockerImage(firstImageId, "registry/web", "latest", null, "20 MB", 0)
        val other = DockerImage(secondImageId, "registry/worker", "latest", null, "30 MB", 0)
        val failure = InterruptedIOException()
        val transport = ScriptedTransport(DockerCommands.listImages to failure)

        val result = assertFailsWith<InterruptedIOException> {
            DockerConnection(transport).removeImages(listOf(selected, other))
        }

        assertSame(failure, result)
        transport.assertComplete()
    }

    private fun assertInvalidOutput(block: () -> Unit) {
        val failure = assertFailsWith<LocalizedIOException>(block = block)
        assertEquals(TextId.DOCKER_INVALID_OUTPUT, failure.text.id)
    }

    private fun assertBuildError(id: TextId, block: () -> Unit) {
        val failure = assertFailsWith<LocalizedIOException>(block = block)
        assertEquals(id, failure.text.id)
    }

    private fun container(id: String): DockerContainer =
        DockerContainer(id, "web", "nginx", "Up", null, null, DockerContainerState.RUNNING)

    private fun containerRow(container: DockerContainer): String = row(
        container.id, container.name, container.image, container.status, "", "", container.state.name.lowercase(), "", "",
    )

    private fun imageRows(vararg images: DockerImage): String = images.joinToString("\n") { image ->
        row(
            image.id, image.repository ?: "<none>", image.tag ?: "<none>", image.digest ?: "<none>",
            image.size, image.containerCount?.toString() ?: "N/A",
        )
    }

    private fun row(vararg fields: String): String = fields.joinToString("\t", transform = ::hex)

    private fun hex(value: String): String = HexFormat.of().formatHex(value.encodeToByteArray())

    private class ScriptedTransport(vararg responses: Pair<String, Any>) : DockerTransport {
        private val remaining = ArrayDeque(responses.asList())

        override fun execute(command: String, timeout: Duration): String {
            val (expected, output) = remaining.removeFirst()
            assertEquals(expected, command)
            if (output is Throwable) throw output
            return output as String
        }

        override fun onClose(callback: Runnable) = Unit

        override fun close() = Unit

        fun assertComplete() = assertTrue(remaining.isEmpty())
    }
}
