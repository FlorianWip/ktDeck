package de.florianwip.ktdeck.about

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ReleaseInformationTest {
    @Test
    fun inventoriesRuntimeLibrariesAndTheirOfflineLicenseTexts() {
        assertTrue(assertNotNull(ReleaseInformation.version).matches(Regex("""\d{2}\.\d{1,2}\.\d{1,2}""")))
        val libraries = ReleaseInformation.libraries
        assertTrue(libraries.any { it.module.startsWith("org.jetbrains.skiko:skiko-awt-runtime-") })
        libraries.forEach { library ->
            assertTrue(library.license.isNotBlank(), library.module)
            assertFalse(ReleaseInformation.documents(library).isEmpty(), library.module)
        }

        val jediTerm = libraries.single { it.module == "org.jetbrains.jediterm:jediterm-core" }
        assertEquals("LGPL-3.0-only", jediTerm.license)
        assertTrue(ReleaseInformation.documents(jediTerm).any { (name, body) ->
            name == "LGPL-3.0.txt" && "GNU LESSER GENERAL PUBLIC LICENSE" in body
        })

        val sshd = libraries.single { it.module == "org.apache.sshd:sshd-core" }
        assertTrue(ReleaseInformation.documents(sshd).any { (name, _) -> name == "NOTICE" })
        val noticeOnly = sshd.copy(documents = sshd.documents.filter { it.endsWith("-NOTICE") })
        assertTrue(ReleaseInformation.documents(noticeOnly).any { (name, text) ->
            name == "LICENSE" && "Apache License" in text
        })
    }

    @Test
    fun includesProjectAndPrivacyDocuments() {
        assertTrue("Apache License" in assertNotNull(ReleaseInformation.document("LICENSE")))
        assertNotNull(ReleaseInformation.document("THIRD_PARTY_NOTICES.md"))
        assertTrue("Privacy" in assertNotNull(ReleaseInformation.document("privacy.md")))
        assertTrue("Datenschutz" in assertNotNull(ReleaseInformation.document("datenschutz.md")))
    }

    @Test
    fun bundlesTheChangelogForTheInstalledVersion() {
        val changelog = assertNotNull(ReleaseInformation.changelog)
        val version = assertNotNull(ReleaseInformation.version)
        val notes = assertNotNull(changelogEntry(changelog, version))
        assertTrue(notes.isNotBlank())
        assertTrue(notes.lineSequence().none { it.startsWith("## ") })
    }
}
