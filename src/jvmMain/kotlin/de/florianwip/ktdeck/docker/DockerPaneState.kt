package de.florianwip.ktdeck.docker

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.florianwip.ktdeck.connections.Profile
import de.florianwip.ktdeck.connections.ProfileStore
import de.florianwip.ktdeck.connections.SshConnection
import de.florianwip.ktdeck.displayMessage
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** Owns the authenticated remote Docker session and serializes the pane's operations. */
internal class DockerPaneState(
    initialProfile: UUID?,
    private val store: ProfileStore,
    private val scope: CoroutineScope,
) : AutoCloseable {
    private var connection: DockerConnection? = null
    private var operation: Job? = null
    private var generation = 0L
    private var closed = false

    var connectedProfile by mutableStateOf<Profile?>(null)
        private set
    var profileId by mutableStateOf(initialProfile)
        private set
    var opening by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var snapshot by mutableStateOf<DockerSnapshot?>(null)
        private set
    var status by mutableStateOf<UiMessage?>(null)
        private set
    var error by mutableStateOf<UiMessage?>(null)
        private set

    fun connect(
        profile: Profile,
        secret: CharArray,
        save: Boolean,
        confirmHost: suspend (String, String) -> Boolean,
        profilesChanged: () -> Unit,
    ) {
        if (closed || opening || busy || connection != null) {
            secret.fill('\u0000')
            return
        }
        val attempt = ++generation
        profileId = profile.id
        opening = true
        error = null
        status = null

        operation = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var pending: DockerConnection? = null
            try {
                val job = currentCoroutineContext().job
                runInterruptible(Dispatchers.IO) {
                    val authenticated = SshConnection.connect(profile, secret, store) { endpoint, fingerprint ->
                        runBlocking(job) { confirmHost(endpoint, fingerprint) }
                    }
                    pending = DockerConnection(authenticated)
                }
                if (attempt != generation) return@launch
                val active = requireNotNull(pending)
                connection = active
                pending = null
                connectedProfile = profile
                opening = false
                busy = true
                status = message(TextId.DOCKER_LOADING)
                active.onClose {
                    scope.launch {
                        if (connection === active) {
                            disconnect()
                            error = message(TextId.DOCKER_SESSION_CLOSED)
                        }
                    }
                }

                if (save) {
                    try {
                        withContext(Dispatchers.IO) { store.save(profile) }
                        if (generation == attempt) profilesChanged()
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        if (generation == attempt) error = message(TextId.TARGET_SAVE_ERROR, failure.displayMessage())
                    }
                }
                val listing = runInterruptible(Dispatchers.IO, active::list)
                if (generation == attempt) snapshot = listing
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (generation == attempt) error = failure.displayMessage()
            } finally {
                secret.fill('\u0000')
                pending?.let { closeConnection(it) }
                if (generation == attempt) {
                    opening = false
                    busy = false
                    status = null
                    operation = null
                }
            }
        }
    }

    fun refresh() = runOperation(TextId.DOCKER_LOADING)

    fun buildCompose(request: DockerComposeBuild) {
        runOperation(TextId.DOCKER_BUILDING, TextId.DOCKER_BUILT) { buildCompose(request) }
    }

    fun buildDockerfile(request: DockerfileBuild) {
        runOperation(TextId.DOCKER_BUILDING, TextId.DOCKER_BUILT) { buildDockerfile(request) }
    }

    fun start(containers: List<DockerContainer>) {
        val selected = currentSelection(containers) { it.state.canStart } ?: return
        runOperation(TextId.DOCKER_STARTING, TextId.DOCKER_STARTED) { start(selected) }
    }

    fun stop(containers: List<DockerContainer>) {
        val selected = currentSelection(containers) { it.state.canStop } ?: return
        runOperation(TextId.DOCKER_STOPPING, TextId.DOCKER_STOPPED) { stop(selected) }
    }

    fun restart(containers: List<DockerContainer>) {
        val selected = currentSelection(containers) { it.state.canRestart } ?: return
        runOperation(TextId.DOCKER_RESTARTING, TextId.DOCKER_RESTARTED) { restart(selected) }
    }

    fun pullImages(containers: List<DockerContainer>) {
        val selected = currentSelection(containers) ?: return
        runOperation(TextId.DOCKER_PULLING, TextId.DOCKER_IMAGES_PULLED) { pullImages(selected) }
    }

    fun repullImage(image: DockerImage) {
        if (snapshot?.images?.contains(image) != true) return
        runOperation(TextId.DOCKER_PULLING, TextId.DOCKER_IMAGES_PULLED) { repullImage(image) }
    }

    fun removeImage(image: DockerImage) = removeImages(listOf(image))

    fun removeImages(images: List<DockerImage>) {
        val selected = images.distinct()
        val visible = snapshot?.images?.toHashSet() ?: return
        if (selected.isEmpty() || selected.any { it.containerCount != 0 || it !in visible }) return
        if (selected.size == 1) {
            runOperation(TextId.DOCKER_REMOVING_IMAGE, TextId.DOCKER_IMAGE_REMOVED) { removeImage(selected.single()) }
        } else {
            runOperation(TextId.DOCKER_REMOVING_IMAGES, TextId.DOCKER_IMAGES_REMOVED) { removeImages(selected) }
        }
    }

    fun disconnect() {
        generation++
        operation?.cancel()
        operation = null
        val active = connection
        connection = null
        connectedProfile = null
        snapshot = null
        opening = false
        busy = false
        status = null
        error = null
        if (active != null) scope.launch(start = CoroutineStart.UNDISPATCHED) { closeConnection(active) }
    }

    override fun close() {
        if (closed) return
        closed = true
        disconnect()
    }

    private fun currentSelection(
        containers: List<DockerContainer>,
        eligible: (DockerContainer) -> Boolean = { true },
    ): List<DockerContainer>? {
        if (containers.isEmpty()) return null
        val visible = snapshot?.containers?.toHashSet() ?: return null
        if (!visible.containsAll(containers)) return null
        return containers.filter(eligible).distinctBy { it.id }.takeIf { it.isNotEmpty() }
    }

    private fun runOperation(
        progress: TextId,
        completed: TextId? = null,
        action: (DockerConnection.() -> Unit)? = null,
    ) {
        val active = connection ?: return
        if (closed || opening || busy) return
        val attempt = generation
        busy = true
        status = message(progress)
        error = null

        operation = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var result: UiMessage? = null
            try {
                if (action != null) {
                    try {
                        runInterruptible(Dispatchers.IO) { active.action() }
                        result = completed?.let { message(it) }
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        if (generation == attempt) error = failure.displayMessage()
                    }
                }
                val listing = runInterruptible(Dispatchers.IO, active::list)
                if (generation == attempt) snapshot = listing
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (generation == attempt && error == null) error = failure.displayMessage()
            } finally {
                if (generation == attempt) {
                    status = result
                    busy = false
                    operation = null
                }
            }
        }
    }

    private suspend fun closeConnection(active: DockerConnection) {
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching { active.close() }
        }
    }
}
