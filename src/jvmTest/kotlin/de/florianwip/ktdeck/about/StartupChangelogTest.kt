package de.florianwip.ktdeck.about

import de.florianwip.ktdeck.DeckPreferences
import de.florianwip.ktdeck.connections.ProfileStore
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class StartupChangelogTest {
    @Test
    fun recordsAFreshInstallAndPreviewsNotesWithoutChangingTheMarker() {
        val directory = createTempDirectory("ktdeck-changelog-fresh-")
        try {
            val store = ProfileStore(directory)
            val installed = assertNotNull(ReleaseInformation.version)
            assertEquals(installed, assertNotNull(startupChangelog(store, preview = true)).version)
            assertNull(store.lastSeenRelease())
            assertNull(startupChangelog(store, preview = false))
            assertEquals(installed, store.lastSeenRelease())
            assertNotNull(startupChangelog(store, preview = true))
            assertNull(startupChangelog(store, preview = false))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun showsTheInstalledNotesForExistingDataAndAnUpgradeUntilAcknowledged() {
        val directory = createTempDirectory("ktdeck-changelog-upgrade-")
        try {
            val store = ProfileStore(directory)
            store.savePreferences(DeckPreferences())
            val installed = assertNotNull(ReleaseInformation.version)
            assertEquals(installed, assertNotNull(startupChangelog(store, preview = false)).version)
            assertNull(store.lastSeenRelease())

            store.markReleaseSeen("26.0.0")
            val pending = assertNotNull(startupChangelog(store, preview = false))
            assertEquals(installed, pending.version)
            assertEquals("26.0.0", store.lastSeenRelease())

            store.markReleaseSeen(pending.version)
            store.markReleaseSeen("26.0.0")
            assertEquals(installed, ProfileStore(directory).lastSeenRelease())
            assertNull(startupChangelog(ProfileStore(directory), preview = false))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
