package de.florianwip.ktdeck.updates

import java.awt.Desktop
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale

internal data class AvailableUpdate(val version: String, val installerName: String?, val releaseUrl: String)

private val versionPattern = Regex("""(0[1-9]|[1-9][0-9])\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)""")

internal fun releaseVersionNumber(version: String): Int? {
    val (_, year, major, small) = versionPattern.matchEntire(version)?.groupValues ?: return null
    return year.toInt() * 10_000 + major.toInt() * 100 + small.toInt()
}

/** Downloads installers from this project's published GitHub releases. */
internal object ReleaseUpdates {
    private const val repository = "https://github.com/FlorianWip/ktDeck"
    private const val releasesPath = "/FlorianWip/ktDeck/releases"
    private const val checksumLimit = 64 * 1024
    private const val installerLimit = 512L * 1024 * 1024
    private val checksumPattern = Regex("""([0-9a-fA-F]{64}) [ *](\S+)""")
    private val redirects = setOf(301, 302, 303, 307, 308)
    private val assetHosts = setOf(
        "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
        "github-releases.githubusercontent.com"
    )

    fun find(currentVersion: String): AvailableUpdate? {
        require(releaseVersionNumber(currentVersion) != null) { "Invalid installed version" }
        val latest = URI.create("$repository/releases/latest")
        val connection = connect(latest)
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (status !in redirects) throw IOException("GitHub update check returned HTTP $status")
            val update = fromRedirect(currentVersion, redirect(latest, connection)) ?: return null
            return if (update.installerName?.endsWith(".deb") == true && !Files.isExecutable(Path.of("/usr/bin/dpkg"))) {
                update.copy(installerName = null)
            } else {
                update
            }
        } finally {
            connection.disconnect()
        }
    }

    internal fun fromRedirect(
        currentVersion: String,
        location: URI,
        os: String = System.getProperty("os.name"),
        arch: String = System.getProperty("os.arch")
    ): AvailableUpdate? {
        if (safeHost(location) != "github.com") throw IOException("Unexpected GitHub release URL")
        val path = location.rawPath.trimEnd('/')
        if (path.equals(releasesPath, ignoreCase = true)) return null
        val tagPath = "$releasesPath/tag/v"
        if (!path.startsWith(tagPath, ignoreCase = true)) throw IOException("Unexpected GitHub release URL")
        val version = path.substring(tagPath.length)
        val latest = releaseVersionNumber(version) ?: throw IOException("Invalid GitHub release version")
        val installed = requireNotNull(releaseVersionNumber(currentVersion)) { "Invalid installed version" }
        if (latest <= installed) return null
        return AvailableUpdate(version, installerName(version, os, arch), "$repository/releases/tag/v$version")
    }

    fun download(update: AvailableUpdate): Path {
        require(releaseVersionNumber(update.version) != null) { "Invalid update version" }
        val installer = requireNotNull(installerName(update.version, System.getProperty("os.name"), System.getProperty("os.arch"))) {
            "No installer for this platform"
        }
        require(update.installerName == installer) { "Invalid installer filename" }

        val base = "$repository/releases/download/v${update.version}"
        val checksum = readAsset(URI.create("$base/SHA256SUMS.txt"), checksumLimit.toLong()) { input ->
            val bytes = input.readNBytes(checksumLimit + 1)
            if (bytes.size > checksumLimit) throw IOException("Release checksum file is too large")
            findChecksum(bytes.decodeToString(), installer)
        }
        val folder = Files.createTempDirectory("ktdeck-update-")
        val target = folder.resolve(installer)
        var verified = false
        try {
            readAsset(URI.create("$base/$installer"), installerLimit) { input ->
                writeVerifiedInstaller(input, target, checksum)
            }
            verified = true
            return target
        } finally {
            if (!verified) {
                runCatching { Files.deleteIfExists(target) }
                runCatching { Files.deleteIfExists(folder) }
            }
        }
    }

    fun openInstaller(file: Path) {
        val installer = file.toAbsolutePath().normalize()
        if (!Files.isRegularFile(installer, NOFOLLOW_LINKS)) throw IOException("Installer file is unavailable")
        val os = System.getProperty("os.name").lowercase(Locale.ROOT)
        if (os.startsWith("windows") && installer.toString().endsWith(".msi")) {
            val systemRoot = System.getenv("SystemRoot") ?: throw IOException("Windows system directory is unavailable")
            val executable = Path.of(systemRoot, "System32", "msiexec.exe")
            ProcessBuilder(executable.toString(), "/i", installer.toString(), "/norestart")
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            return
        }
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            throw IOException("Opening installers is unavailable on this desktop")
        }
        Desktop.getDesktop().open(installer.toFile())
    }

    private fun installerName(version: String, osName: String, archName: String): String? {
        val os = osName.lowercase(Locale.ROOT)
        val arch = archName.lowercase(Locale.ROOT)
        val suffix = when {
            os.startsWith("mac") && arch in setOf("aarch64", "arm64") -> "macos-arm64.dmg"
            os.startsWith("mac") && arch in setOf("amd64", "x86_64") -> "macos-x64.dmg"
            os.startsWith("windows") && arch in setOf("amd64", "x86_64") -> "windows-x64.msi"
            os.startsWith("linux") && arch in setOf("amd64", "x86_64") -> "linux-x64.deb"
            else -> return null
        }
        return "ktDeck-$version-$suffix"
    }

    internal fun findChecksum(manifest: String, installer: String): String =
        manifest.lineSequence()
            .mapNotNull { checksumPattern.matchEntire(it) }
            .filter { it.groupValues[2] == installer }
            .map { it.groupValues[1] }
            .singleOrNull() ?: throw IOException("Release checksum is missing or ambiguous for $installer")

    internal fun writeVerifiedInstaller(input: InputStream, target: Path, checksum: String) {
        val expected = HexFormat.of().parseHex(checksum)
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newOutputStream(target, CREATE_NEW, WRITE).use { output ->
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Installer download interrupted")
                val count = input.read(buffer)
                if (count == -1) break
                size += count
                if (size > installerLimit) throw IOException("Release installer is too large")
                digest.update(buffer, 0, count)
                output.write(buffer, 0, count)
            }
            if (size == 0L || !MessageDigest.isEqual(expected, digest.digest())) {
                throw IOException("Release installer checksum did not match")
            }
        }
    }

    private fun <T> readAsset(start: URI, limit: Long, read: (InputStream) -> T): T {
        var uri = start
        repeat(5) {
            if (safeHost(uri) !in assetHosts) throw IOException("Unexpected GitHub download URL")
            val connection = connect(uri)
            try {
                when (val status = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        if (connection.contentLengthLong > limit) throw IOException("Release asset is too large")
                        return connection.inputStream.use(read)
                    }
                    in redirects -> uri = redirect(uri, connection)
                    else -> throw IOException("GitHub download returned HTTP $status")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects for the GitHub download")
    }

    private fun connect(uri: URI): HttpURLConnection = (uri.toURL().openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 8_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "ktDeck updater")
    }

    private fun redirect(from: URI, connection: HttpURLConnection): URI {
        val location = connection.getHeaderField("Location") ?: throw IOException("GitHub redirect is missing a location")
        return try {
            from.resolve(location)
        } catch (failure: IllegalArgumentException) {
            throw IOException("Invalid GitHub redirect location", failure)
        }
    }

    private fun safeHost(uri: URI): String? {
        if (uri.scheme != "https" || uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return null
        return uri.host?.lowercase(Locale.ROOT)
    }
}
