package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.DeckPreferences
import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.ThemeOption
import de.florianwip.ktdeck.files.SftpTransferSettings
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ConfigurationArchiveTest {
    @Test
    fun restoresSettingsProfilesHostFingerprintsAndWorkspaces() {
        val folder = createTempDirectory("ktdeck-backup-")
        try {
            val source = ProfileStore(folder.resolve("source"))
            val destination = ProfileStore(folder.resolve("destination"))
            val profile = Profile(UUID.randomUUID(), "Example", "example.invalid", 22, "tester", null, "")
            val fingerprint = "SHA256:" + "A".repeat(43)
            val settings = DeckPreferences(theme = ThemeOption.DARK,
                sftpTransfers = SftpTransferSettings(parallel = 6, uploadKiB = 4096, downloadKiB = 8192))
            val current = WorkspaceState(0, listOf(WorkspaceState.Tab.empty("Current")))
            val named = WorkspaceState.Tab.empty("Saved")
            source.save(profile)
            source.trust(profile, fingerprint)
            source.saveWorkspaceTab(named)
            val archive = folder.resolve("configuration.zip")
            source.exportConfiguration(archive, settings, current)

            destination.importConfiguration(destination.readConfiguration(archive))
            assertEquals(settings, destination.preferences())
            assertEquals(listOf(profile), destination.profiles())
            assertEquals(fingerprint, destination.trustedKey(profile))
            assertEquals(listOf(named.id), destination.savedWorkspaces().map { it.id })
            assertEquals(listOf(current.tabs.single().id), destination.lastWorkspace()?.tabs?.map { it.id })
        } finally {
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun rejectsEntriesOutsideTheConfigurationFormat() {
        val folder = createTempDirectory("ktdeck-invalid-backup-")
        try {
            val archive = folder.resolve("configuration.zip")
            ZipOutputStream(Files.newOutputStream(archive)).use {
                it.putNextEntry(ZipEntry("../appearance.properties"))
                it.write("theme=DARK".toByteArray())
                it.closeEntry()
            }
            val store = ProfileStore(folder.resolve("data"))
            assertFailsWith<LocalizedIOException> { store.readConfiguration(archive) }
            assertEquals(DeckPreferences(), store.preferences())
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}
