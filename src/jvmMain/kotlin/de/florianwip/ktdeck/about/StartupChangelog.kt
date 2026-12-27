package de.florianwip.ktdeck.about

import de.florianwip.ktdeck.connections.ProfileStore
import de.florianwip.ktdeck.updates.releaseVersionNumber

internal data class StartupChangelog(val version: String, val markdown: String, val preview: Boolean)

internal fun startupChangelog(store: ProfileStore, preview: Boolean): StartupChangelog? {
    val version = ReleaseInformation.version ?: return null
    val current = releaseVersionNumber(version) ?: return null
    val changelog = ReleaseInformation.changelog ?: return null
    val markdown = changelogEntry(changelog, version) ?: return null
    if (preview) return StartupChangelog(version, markdown, preview = true)

    val previous = store.lastSeenRelease()?.let(::releaseVersionNumber)
    if (previous != null && previous >= current) return null
    if (previous == null && !store.hasPreviousInstallation()) {
        store.markReleaseSeen(version)
        return null
    }
    return StartupChangelog(version, markdown, preview = false)
}

internal fun changelogEntry(changelog: String, version: String): String? =
    changelog.lineSequence()
        .dropWhile { it.trimEnd() != "## $version" }
        .drop(1)
        .takeWhile { !it.startsWith("## ") }
        .joinToString("\n")
        .trim()
        .takeIf(String::isNotEmpty)
