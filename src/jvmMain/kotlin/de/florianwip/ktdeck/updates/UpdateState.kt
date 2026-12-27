package de.florianwip.ktdeck.updates

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.florianwip.ktdeck.about.ReleaseInformation
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

internal class UpdateState(private val scope: CoroutineScope) {
    var available by mutableStateOf<AvailableUpdate?>(null)
        private set
    var status by mutableStateOf<UiMessage?>(null)
        private set
    private var dismissedVersion by mutableStateOf<String?>(null)
    private var preparedInstaller: Pair<AvailableUpdate, Path>? = null

    val busy: Boolean
        get() = when (status?.id) {
            TextId.UPDATE_CHECKING, TextId.UPDATE_DOWNLOADING, TextId.UPDATE_OPENING_INSTALLER -> true
            else -> false
        }

    val showBanner: Boolean
        get() = available?.version?.let { it != dismissedVersion } == true && status?.id != TextId.UPDATE_INSTALLER_OPENED

    fun dismissBanner() {
        dismissedVersion = available?.version
    }

    fun check(manual: Boolean = true) {
        if (busy) return
        val current = ReleaseInformation.version
        if (current == null) {
            if (manual) status = message(TextId.UPDATE_CHECK_FAILED)
            return
        }

        status = message(TextId.UPDATE_CHECKING)
        scope.launch {
            try {
                available = runInterruptible(Dispatchers.IO) { ReleaseUpdates.find(current) }
                status = if (available == null && manual) message(TextId.UPDATE_CURRENT) else null
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                status = if (manual) message(TextId.UPDATE_CHECK_FAILED) else null
            }
        }
    }

    fun prepareInstaller(onReady: (Path) -> Unit) {
        val update = available ?: return
        if (busy || update.installerName == null) return
        val prepared = preparedInstaller
        if (prepared?.first == update) {
            onReady(prepared.second)
            return
        }

        status = message(TextId.UPDATE_DOWNLOADING)
        scope.launch {
            val installer = try {
                runInterruptible(Dispatchers.IO) { ReleaseUpdates.download(update) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                status = message(TextId.UPDATE_DOWNLOAD_FAILED)
                return@launch
            }
            preparedInstaller = update to installer
            status = message(TextId.UPDATE_INSTALLER_READY)
            onReady(installer)
        }
    }

    suspend fun openInstaller(installer: Path): Boolean {
        if (busy || preparedInstaller?.second != installer) return false
        status = message(TextId.UPDATE_OPENING_INSTALLER)
        return try {
            runInterruptible(Dispatchers.IO) { ReleaseUpdates.openInstaller(installer) }
            status = message(TextId.UPDATE_INSTALLER_OPENED)
            true
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            preparedInstaller = null
            status = message(TextId.UPDATE_OPEN_INSTALLER_FAILED, installer.toString())
            false
        }
    }
}
