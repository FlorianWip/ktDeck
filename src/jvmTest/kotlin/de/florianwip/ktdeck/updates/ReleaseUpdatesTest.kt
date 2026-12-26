package de.florianwip.ktdeck.updates

import java.io.IOException
import java.net.URI
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ReleaseUpdatesTest {
    @Test
    fun comparesVersionsNumericallyAndSelectsNativeInstallers() {
        val release = URI.create("https://github.com/FlorianWip/ktDeck/releases/tag/v26.10.0")
        val expected = mapOf(
            ("Mac OS X" to "aarch64") to "ktDeck-26.10.0-macos-arm64.dmg",
            ("Mac OS X" to "x86_64") to "ktDeck-26.10.0-macos-x64.dmg",
            ("Windows 11" to "amd64") to "ktDeck-26.10.0-windows-x64.msi",
            ("Linux" to "amd64") to "ktDeck-26.10.0-linux-x64.deb"
        )
        for ((platform, installer) in expected) {
            assertEquals(
                AvailableUpdate("26.10.0", installer, release.toString()),
                ReleaseUpdates.fromRedirect("26.9.9", release, platform.first, platform.second)
            )
        }
        assertEquals(
            AvailableUpdate("26.10.0", null, release.toString()),
            ReleaseUpdates.fromRedirect("26.9.9", release, "Linux", "aarch64")
        )
        assertNull(ReleaseUpdates.fromRedirect("26.10.0", release))
        assertNull(ReleaseUpdates.fromRedirect("27.0.0", release))
    }

    @Test
    fun acceptsLatestReleaseOnlyFromTheKtDeckRepository() {
        assertNull(ReleaseUpdates.fromRedirect("26.0.0", URI.create("https://github.com/FlorianWip/ktDeck/releases")))
        val untrusted = listOf(
            "http://github.com/FlorianWip/ktDeck/releases/tag/v26.1.0",
            "https://github.com.example.com/FlorianWip/ktDeck/releases/tag/v26.1.0",
            "https://github.com/other/ktDeck/releases/tag/v26.1.0",
            "https://github.com/FlorianWip/ktDeck/releases/tag/v26.1.0-beta.1"
        )
        for (url in untrusted) {
            assertFailsWith<IOException> { ReleaseUpdates.fromRedirect("26.0.0", URI.create(url)) }
        }
    }

    @Test
    fun requiresAnExactUnambiguousChecksumEntry() {
        val hash = "a".repeat(64)
        val installer = "ktDeck-26.1.0-macos-arm64.dmg"
        val line = "$hash  $installer"
        assertEquals(hash, ReleaseUpdates.findChecksum("$hash  other.dmg\r\n$line\r\n", installer))
        assertFailsWith<IOException> { ReleaseUpdates.findChecksum("$hash  ../$installer", installer) }
        assertFailsWith<IOException> { ReleaseUpdates.findChecksum("$line\n$line", installer) }
    }

    @Test
    fun acceptsMatchingInstallerBytesAndRejectsTamperedBytes() {
        val folder = Files.createTempDirectory("ktdeck-test-update-")
        val verified = folder.resolve("verified.dmg")
        val changed = folder.resolve("changed.dmg")
        val payload = "abc".encodeToByteArray()
        val checksum = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        try {
            payload.inputStream().use { ReleaseUpdates.writeVerifiedInstaller(it, verified, checksum) }
            assertContentEquals(payload, Files.readAllBytes(verified))
            assertFailsWith<IOException> {
                "abd".byteInputStream().use { ReleaseUpdates.writeVerifiedInstaller(it, changed, checksum) }
            }
        } finally {
            Files.deleteIfExists(changed)
            Files.deleteIfExists(verified)
            Files.deleteIfExists(folder)
        }
    }
}
