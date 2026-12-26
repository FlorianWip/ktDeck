package de.florianwip.ktdeck.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.connections.Profile
import de.florianwip.ktdeck.connections.ProfileStore
import de.florianwip.ktdeck.connections.SftpConnection
import de.florianwip.ktdeck.displayMessage
import de.florianwip.ktdeck.editors.EditorFile
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.io.IOException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

internal class FileBrowserState(val server: Boolean, initialPath: String) {
    var path by mutableStateOf(initialPath)
    var view by mutableStateOf<FilesView?>(null)
    var selected by mutableStateOf(setOf<String>())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<UiMessage?>(null)
    var generation = 0
    val createdFolders = mutableStateListOf<CreatedFolder>()

    val undoFolder: CreatedFolder?
        get() = createdFolders.lastOrNull { it.directory == view?.path }

    fun selection(connection: SftpConnection?, fallback: FilesView.Entry? = null): TransferFiles? {
        if (loading) return null
        val listing = view ?: return null
        val names = if (fallback == null || fallback.name in selected) selected else setOf(fallback.name)
        val entries = listing.entries.filter { it.name in names && (it.kind == FilesView.Kind.FILE || !server && it.kind == FilesView.Kind.FOLDER) }
        if (entries.isEmpty()) return null
        if (server) {
            return TransferFiles(emptyList(), connection ?: return null, listing.path, entries)
        }
        val paths = entries.map { FilesView.localChild(listing.path, it.name) }
        return TransferFiles(paths, null, null, entries)
    }
}

internal class CreatedFolder(val directory: String, val name: String, val remove: () -> Unit)

internal class TransferProgress(val name: String, val size: Long, val direction: TextId) {
    @Volatile
    var bytes = 0L
    var status by mutableStateOf(message(TextId.TRANSFER_QUEUED))
}

internal class SftpPaneState(
    private val saved: WorkspaceState.Pane,
    private val store: ProfileStore,
    private val scope: CoroutineScope,
    initiallyShowHidden: Boolean = false,
    private val transferLimits: SftpTransferLimits = SftpTransferLimits(),
    private val connectSftp: (Profile, CharArray, (String, String) -> Boolean) -> SftpConnection =
        { profile, secret, confirm -> SftpConnection.connect(profile, secret, store, confirm) }
) : AutoCloseable {

    private val remoteExecutor = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("ktdeck-sftp").factory()
    )
    private val remoteIo = remoteExecutor.asCoroutineDispatcher()
    private var connectionJob: Job? = null
    private var transferCredentials: TransferCredentials? = null
    private var transferJob by mutableStateOf<Job?>(null)
    private var transferUsesSftp = false
    private var closed = false

    val local = FileBrowserState(false, saved.local ?: System.getProperty("user.home"))
    val remote = FileBrowserState(true, saved.remote ?: ".")
    val transfers = mutableStateListOf<TransferProgress>()
    var connection by mutableStateOf<SftpConnection?>(null)
        private set
    var connectedProfile by mutableStateOf<Profile?>(null)
        private set
    var profileId by mutableStateOf<UUID?>(saved.profile)
        private set
    var busy by mutableStateOf(false)
        private set
    var opening by mutableStateOf(false)
        private set
    var error by mutableStateOf<UiMessage?>(null)
    var showHidden by mutableStateOf(initiallyShowHidden)
        private set
    var showServer by mutableStateOf(false)
    var showTransfers by mutableStateOf(false)
    var preparingTransfers by mutableStateOf(false)
        private set
    var transferWarning by mutableStateOf<UiMessage?>(null)
        private set
    val canCancelTransfer: Boolean get() = transferJob?.isActive == true

    init {
        browse(local, fallback = System.getProperty("user.home").takeIf { it != local.path })
    }

    fun connect(
        profile: Profile,
        secret: CharArray,
        save: Boolean,
        confirmHost: suspend (String, String) -> Boolean,
        onSaved: () -> Unit
    ) {
        if (busy || opening || closed) {
            secret.fill('\u0000')
            return
        }
        val startPath = if (profile.id == profileId) remote.path else "."
        disconnect()
        opening = true
        profileId = profile.id
        remote.path = startPath
        error = null

        connectionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val credentials = TransferCredentials(secret)
            var pending: SftpConnection? = null
            try {
                runInterruptible(remoteIo) {
                    pending = connectSftp(profile, secret) { endpoint, fingerprint ->
                        runBlocking { confirmHost(endpoint, fingerprint) }
                    }
                }
                val active = requireNotNull(pending)
                if (closed) return@launch
                transferCredentials = credentials
                connection = active
                pending = null
                connectedProfile = profile
                active.onClose {
                    scope.launch {
                        if (connection === active) {
                            disconnect()
                            error = message(TextId.SERVER_DISCONNECTED)
                        }
                    }
                }
                if (save) {
                    try {
                        withContext(Dispatchers.IO) { store.save(profile) }
                        onSaved()
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        error = message(TextId.TARGET_SAVE_ERROR, failure.displayMessage())
                    }
                }
                browse(remote, startPath, fallback = ".".takeIf { startPath != it })
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (!closed) error = failure.displayMessage()
            } finally {
                secret.fill('\u0000')
                if (transferCredentials !== credentials) credentials.close()
                pending?.close()
                opening = false
            }
        }
    }

    fun disconnect() {
        val active = connection ?: return
        if (transferUsesSftp) cancelTransfer()
        transferCredentials?.close()
        transferCredentials = null
        connection = null
        connectedProfile = null
        remote.generation++
        remote.view = null
        remote.selected = emptySet()
        remote.createdFolders.clear()
        remote.loading = false
        remote.error = null
        remoteExecutor.execute(active::close)
    }

    fun browse(browser: FileBrowserState, requested: String = browser.path, fallback: String? = null) {
        if (closed) return
        val active = connection
        if (browser.server && active == null) return
        val generation = ++browser.generation
        val hidden = showHidden
        val previous = browser.view?.path
        browser.loading = true
        browser.error = null

        scope.launch {
            try {
                val listing = if (browser.server) {
                    val path = if (requested.startsWith('/') || previous == null) requested
                    else FilesView.remoteChild(previous, requested)
                    withContext(remoteIo) { requireNotNull(active).list(path, hidden) }
                } else {
                    withContext(Dispatchers.IO) {
                        val input = Path.of(requested)
                        val path = if (input.isAbsolute || previous == null) input else Path.of(previous).resolve(input)
                        FilesView.local(path.toString(), hidden)
                    }
                }
                if (generation == browser.generation) {
                    browser.view = listing
                    browser.path = listing.path
                    browser.selected = emptySet()
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (generation == browser.generation) {
                    if (fallback == null) {
                        browser.error = failure.displayMessage()
                    } else {
                        browse(browser, fallback)
                        browser.error = message(TextId.LAST_FOLDER_UNAVAILABLE)
                    }
                }
            } finally {
                if (generation == browser.generation) browser.loading = false
            }
        }
    }

    fun toggleHidden() = showHiddenFiles(!showHidden)

    fun showHiddenFiles(visible: Boolean) {
        if (showHidden == visible) return
        showHidden = visible
        browse(local)
        browse(remote)
    }

    fun open(browser: FileBrowserState, entry: FilesView.Entry, openEditor: (EditorFile) -> Unit) {
        if (browser.loading) return
        val directory = browser.view?.path ?: return
        when (entry.kind) {
            FilesView.Kind.FOLDER, FilesView.Kind.LINK -> {
                val child = if (browser.server) FilesView.remoteChild(directory, entry.name)
                else FilesView.localChild(directory, entry.name).toString()
                browse(browser, child)
            }
            FilesView.Kind.FILE -> {
                val file = if (browser.server) {
                    val active = connection ?: return
                    EditorFile.remote(active, directory, entry.name, remoteExecutor, connectedProfile?.endpoint().orEmpty()) {
                        if (connection === active && browser.view?.path == directory) browse(browser)
                    }
                } else {
                    EditorFile.local(FilesView.localChild(directory, entry.name)) {
                        if (browser.view?.path == directory) browse(browser)
                    }
                }
                openEditor(file)
            }
            FilesView.Kind.OTHER -> Unit
        }
    }

    fun newFolder(browser: FileBrowserState, name: String) {
        if (!canModify(browser)) return
        val directory = browser.view?.path ?: return
        val active = connection
        if (!FilesView.validRemoteName(name)) {
            browser.error = message(TextId.INVALID_FOLDER_NAME)
            return
        }
        busy = true
        scope.launch {
            try {
                val remove = if (browser.server) {
                    withContext(remoteIo) { requireNotNull(active).makeDirectory(directory, name) }
                } else {
                    withContext(Dispatchers.IO) { createLocalFolder(directory, name) }
                }
                if (remove != null && !closed && (!browser.server || connection === active)) {
                    browser.createdFolders.add(CreatedFolder(directory, name, remove))
                    if (browser.createdFolders.size > 20) browser.createdFolders.removeAt(0)
                }
                if (browser.view?.path == directory) browse(browser)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                browser.error = failure.displayMessage()
            } finally {
                busy = false
            }
        }
    }

    fun undoNewFolder(browser: FileBrowserState) {
        if (!canModify(browser)) return
        val created = browser.undoFolder ?: return
        busy = true
        scope.launch {
            try {
                val dispatcher = if (browser.server) remoteIo else Dispatchers.IO
                withContext(dispatcher) { created.remove() }
                browser.createdFolders.remove(created)
                if (browser.view?.path == created.directory) browse(browser)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                browser.error = message(TextId.UNDO_FOLDER_ERROR, created.name, failure.displayMessage())
            } finally {
                busy = false
            }
        }
    }

    fun canModify(browser: FileBrowserState): Boolean =
        !busy && !closed && !browser.loading && browser.view != null && (!browser.server || connection?.isOpen() == true)

    fun canCopy(files: TransferFiles?, target: FileBrowserState): Boolean {
        if (!canModify(target)) return false
        if (files == null) return true
        val source = files.connection
        if (source != null) return source === connection && source.isOpen()
        return target.server || files.entries.any { it.kind == FilesView.Kind.FILE }
    }

    fun copy(files: TransferFiles, target: FileBrowserState, directory: String? = target.view?.path): Boolean {
        if (files.connection != null && (files.connection !== connection || !files.connection.isOpen())) {
            error = message(TextId.OTHER_SFTP_SELECTION)
            return false
        }
        if (directory == null || files.entries.isEmpty() || !canCopy(files, target)) return false
        val active = connection
        val readsServer = files.connection != null
        val uploadsTree = target.server && !readsServer
        val settings = transferLimits.settings
        val direction = when {
            readsServer && target.server -> TextId.TRANSFER_REMOTE_COPY
            readsServer -> TextId.TRANSFER_DOWNLOAD
            target.server -> TextId.TRANSFER_UPLOAD
            else -> TextId.TRANSFER_LOCAL_COPY
        }

        val batch = mutableListOf<TransferProgress>()
        busy = true
        transferUsesSftp = target.server || readsServer
        preparingTransfers = uploadsTree
        transferWarning = null
        if (settings.showProgress && transferUsesSftp) showTransfers = true

        // Enter the cleanup block before a queued transfer can be cancelled.
        val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                currentCoroutineContext().ensureActive()
                val tasks = if (uploadsTree) {
                    prepareUploads(files.localFiles, directory, requireNotNull(active), settings, batch)
                } else {
                    files.entries.withIndex().filter { it.value.kind == FilesView.Kind.FILE }.map { (index, entry) ->
                        val progress = TransferProgress(entry.name, entry.size, direction)
                        batch.add(progress)
                        val destination = if (target.server) FilesView.remoteChild(directory, entry.name) else null
                        TransferTask(progress, destination) { worker, io ->
                            val report: (Long) -> Unit = { progress.bytes = it }
                            when {
                                readsServer && target.server -> requireNotNull(worker).copyFile(
                                    requireNotNull(files.directory), directory, entry.name, report, io
                                )
                                readsServer -> requireNotNull(worker).download(requireNotNull(files.directory), entry.name,
                                    FilesView.localChild(directory, entry.name), report, io)
                                else -> FileCopies.openLocal(files.localFiles[index]).use { input ->
                                    FileCopies.toLocal(input, FilesView.localChild(directory, entry.name), report, io)
                                }
                            }
                        }
                    }.also { transfers.addAll(batch) }
                }
                preparingTransfers = false

                if (transferUsesSftp) {
                    runSftpTransfers(tasks, requireNotNull(active), settings)
                } else {
                    for (task in tasks) runTask(task, null, Dispatchers.IO)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                transferWarning = failure.displayMessage()
            } finally {
                val cancelled = !currentCoroutineContext().isActive
                val unfinished = message(if (cancelled) TextId.TRANSFER_CANCELLED else TextId.TRANSFER_NOT_COMPLETED)
                for (progress in batch) {
                    if (progress.status.id == TextId.TRANSFER_QUEUED || progress.status.id == TextId.TRANSFER_RUNNING) {
                        progress.status = unfinished
                    }
                }
                preparingTransfers = false
                transferUsesSftp = false
                transferJob = null
                busy = false
                if (!closed && target.view?.path == directory) browse(target)
            }
        }
        transferJob = job.takeUnless { it.isCompleted }
        return true
    }

    fun cancelTransfer() {
        transferJob?.cancel()
    }

    private suspend fun prepareUploads(
        sources: List<Path>,
        root: String,
        active: SftpConnection,
        settings: SftpTransferSettings,
        batch: MutableList<TransferProgress>
    ): List<TransferTask> {
        val plan = withContext(Dispatchers.IO) {
            val context = currentCoroutineContext()
            planUploads(sources, settings.includeHidden, context::ensureActive)
        }
        batch.addAll(plan.map { TransferProgress(it.parts.joinToString("/"), it.size, TextId.TRANSFER_UPLOAD) })
        transfers.addAll(batch)
        val directories = mutableMapOf(emptyList<String>() to root)
        val tasks = mutableListOf<TransferTask>()
        for ((index, entry) in plan.withIndex()) {
            currentCoroutineContext().ensureActive()
            val progress = batch[index]
            val name = entry.parts.last()
            val parent = directories[entry.parts.dropLast(1)]
            when {
                entry.problem != null -> progress.status = entry.problem
                parent == null -> progress.status = message(TextId.UPLOAD_PARENT_FAILED)
                !FilesView.validRemoteName(name) || '\\' in name -> progress.status = message(TextId.INVALID_FILE_NAME, name)
                entry.folder -> {
                    val destination = FilesView.remoteChild(parent, name)
                    try {
                        withContext(remoteIo) { active.ensureUploadDirectory(destination) }
                        directories[entry.parts] = destination
                        progress.status = message(TextId.TRANSFER_DONE)
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        progress.status = failure.displayMessage()
                    }
                }
                else -> tasks.add(TransferTask(progress, FilesView.remoteChild(parent, name)) { worker, io ->
                    entry.checkSource()
                    requireNotNull(worker).upload(entry.source, parent, name, { progress.bytes = it }, io)
                })
            }
        }
        return tasks
    }

    private suspend fun runSftpTransfers(tasks: List<TransferTask>, primary: SftpConnection, settings: SftpTransferSettings) =
        coroutineScope {
            if (tasks.isEmpty()) return@coroutineScope
            val pending = ConcurrentLinkedQueue(tasks)
            val allAssigned = CompletableDeferred<Unit>()
            val credentials = transferCredentials
            val profile = connectedProfile

            suspend fun drain(worker: SftpConnection, dispatcher: CoroutineDispatcher) {
                while (worker.isOpen()) {
                    currentCoroutineContext().ensureActive()
                    val task = pending.poll() ?: return
                    if (pending.isEmpty()) allAssigned.complete(Unit)
                    runTask(task, worker, dispatcher)
                }
            }

            launch { transferLimits.withSlot { drain(primary, remoteIo) } }
            if (credentials != null && profile != null) {
                repeat(minOf(settings.parallel, tasks.size) - 1) {
                    launch {
                        transferLimits.withSlot {
                            if (!allAssigned.isCompleted) {
                                withTransferConnection(credentials, profile, allAssigned) { drain(it, Dispatchers.IO) }
                            }
                        }
                    }
                }
            }
        }

    private suspend fun withTransferConnection(
        credentials: TransferCredentials,
        profile: Profile,
        allAssigned: CompletableDeferred<Unit>,
        work: suspend (SftpConnection) -> Unit
    ) = supervisorScope {
        val secret = credentials.copySecret() ?: return@supervisorScope
        var opened: SftpConnection? = null
        val connecting = async {
            runInterruptible(Dispatchers.IO) {
                opened = connectSftp(profile, secret) { _, _ -> false }
            }
            requireNotNull(opened)
        }
        try {
            select<Unit> {
                allAssigned.onAwait { connecting.cancel() }
                connecting.onAwait { work(it) }
            }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            if (transferWarning == null) transferWarning = message(TextId.EXTRA_TRANSFER_CONNECTION_FAILED, failure.displayMessage())
        } finally {
            connecting.cancel()
            withContext(NonCancellable + Dispatchers.IO) {
                connecting.join()
                secret.fill('\u0000')
                runCatching { opened?.close() }
            }
        }
    }

    private suspend fun runTask(
        task: TransferTask,
        worker: SftpConnection?,
        dispatcher: CoroutineDispatcher
    ) {
        val endpoint = connectedProfile?.endpoint()
        val destination = if (endpoint != null && task.destination != null) endpoint to task.destination else null
        if (destination != null && !transferLimits.reserveDestination(destination)) {
            task.progress.status = FileAlreadyExistsException(destination.second).displayMessage()
            return
        }
        task.progress.status = message(TextId.TRANSFER_RUNNING)
        var completed = false
        try {
            withContext(dispatcher) {
                val context = currentCoroutineContext()
                val direction = task.progress.direction
                val io = TransferIO(
                    checkActive = context::ensureActive,
                    upload = transferLimits.upload.takeIf { direction == TextId.TRANSFER_UPLOAD || direction == TextId.TRANSFER_REMOTE_COPY },
                    download = transferLimits.download.takeIf { direction == TextId.TRANSFER_DOWNLOAD || direction == TextId.TRANSFER_REMOTE_COPY }
                )
                task.copy(worker, io)
                completed = true
            }
            task.progress.status = message(TextId.TRANSFER_DONE)
        } catch (failure: Exception) {
            if (failure is CancellationException) {
                task.progress.status = message(if (completed) TextId.TRANSFER_DONE else TextId.TRANSFER_CANCELLED)
                throw failure
            }
            task.progress.status = failure.displayMessage()
        } finally {
            if (destination != null) transferLimits.releaseDestination(destination)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        local.generation++
        connectionJob?.cancel()
        cancelTransfer()
        disconnect()
        remoteIo.close()
    }
}

private class TransferTask(
    val progress: TransferProgress,
    val destination: String?,
    val copy: (SftpConnection?, TransferIO) -> Unit
)

/** Keeps a wipeable copy of the active SFTP login for on-demand transfer connections. */
private class TransferCredentials(secret: CharArray) {
    private var secret: CharArray? = secret.copyOf()

    @Synchronized
    fun copySecret(): CharArray? = secret?.copyOf()

    @Synchronized
    fun close() {
        secret?.fill('\u0000')
        secret = null
    }
}

private fun createLocalFolder(directory: String, name: String): (() -> Unit)? {
    val folder = FilesView.localChild(directory, name)
    Files.createDirectory(folder)
    val created = try {
        Files.readAttributes(folder, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    } catch (_: IOException) {
        return null
    }

    return {
        val current = Files.readAttributes(folder, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        if (!current.isDirectory || current.fileKey() != created.fileKey() ||
            current.creationTime() != created.creationTime() || current.lastModifiedTime() != created.lastModifiedTime()
        ) {
            throw LocalizedIOException(message(TextId.FOLDER_CHANGED))
        }
        try {
            Files.newDirectoryStream(folder.parent).use { parent ->
                if (parent is SecureDirectoryStream<Path>) parent.deleteDirectory(folder.fileName)
                else Files.delete(folder)
            }
        } catch (failure: DirectoryNotEmptyException) {
            throw LocalizedIOException(message(TextId.FOLDER_NOT_EMPTY), failure)
        }
    }
}
