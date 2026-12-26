package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.DeckPreferences
import de.florianwip.ktdeck.DeckState
import de.florianwip.ktdeck.i18n.LanguageOption
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class ConnectionProfileTest {
    @Test
    fun duplicateIsADraftWithADistinctIdentity() = runBlocking {
        val folder = createTempDirectory("ktdeck-profile-copy-")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = ProfileStore(folder)
            val original = Profile(UUID.randomUUID(), "Server", "source.invalid", 2222, "dev",
                folder.resolve("work.key"), "test-sftp")
            store.save(original)
            val app = DeckState(store, scope, WorkspaceState.initial(), DeckPreferences(language = LanguageOption.ENGLISH))

            app.duplicateProfile(original)
            val form = assertNotNull(app.form)
            val draft = assertNotNull(form.profile)
            assertNotEquals(original.id, draft.id)
            assertEquals("Server (copy)", draft.name)
            assertEquals(original, draft.copy(id = original.id, name = original.name))
            assertEquals(listOf(original), store.profiles())

            val edited = draft.copy(host = "copy.invalid")
            form.onSubmit(edited, charArrayOf(), true)
            withTimeout(3_000) {
                while (store.profiles().size != 2) delay(10)
            }
            assertEquals(setOf(original, edited), store.profiles().toSet())
        } finally {
            scope.cancel()
            folder.toFile().deleteRecursively()
        }
    }
}
