package de.florianwip.ktdeck.connections

import java.nio.file.Path
import java.util.UUID

/** Persistent endpoint settings. Credentials belong to the connection attempt. */
@JvmRecord
internal data class Profile(
    val id: UUID,
    val name: String,
    val host: String,
    val port: Int,
    val user: String,
    val keyFile: Path?,
    val sftpCommand: String,
) {
    fun usesKey(): Boolean = keyFile != null

    fun endpoint(): String {
        val address = if (':' in host) "[$host]" else host
        return "$address:$port"
    }
}
