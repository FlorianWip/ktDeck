package de.florianwip.ktdeck.docker

internal data class DockerContainer(
    val id: String,
    val name: String,
    val image: String,
    val status: String,
    val project: String?,
    val service: String?,
    val state: DockerContainerState,
    val composeSource: DockerComposeSource? = null,
)

internal enum class DockerContainerState(val canStart: Boolean = false, val canStop: Boolean = false) {
    CREATED(canStart = true),
    RESTARTING(canStop = true),
    RUNNING(canStop = true),
    REMOVING,
    PAUSED(canStop = true),
    EXITED(canStart = true),
    DEAD,
    UNKNOWN;

    val canRestart: Boolean get() = canStop
}

internal data class DockerComposeProject(
    val name: String,
    val containers: List<DockerContainer>,
) {
    val buildSource: DockerComposeSource? = containers.firstOrNull()?.composeSource?.takeIf { source ->
        containers.all { it.composeSource == source }
    }
}

internal data class DockerComposeSource(val files: List<String>, val projectDirectory: String?)

internal data class DockerComposeBuild(
    val files: List<String>,
    val projectDirectory: String? = null,
    val projectName: String? = null,
    val noCache: Boolean = false,
    val pull: Boolean = false,
)

internal data class DockerfileBuild(
    val file: String,
    val tag: String,
    val context: String? = null,
    val noCache: Boolean = false,
    val pull: Boolean = false,
)

internal data class DockerImage(
    val id: String,
    val repository: String?,
    val tag: String?,
    val digest: String?,
    val size: String,
    val containerCount: Int? = null,
) {
    val reference: String? = when {
        repository == null -> null
        tag != null -> "$repository:$tag"
        digest != null -> "$repository@$digest"
        else -> null
    }
    val target: String = reference ?: id
}

internal data class DockerSnapshot(val containers: List<DockerContainer>, val images: List<DockerImage> = emptyList()) {
    val projects: List<DockerComposeProject> = containers
        .filter { it.project != null }
        .groupBy { requireNotNull(it.project) }
        .toSortedMap()
        .map { (name, members) -> DockerComposeProject(name, members) }
}
