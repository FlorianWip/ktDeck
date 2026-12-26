package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.atomic.AtomicReference
import org.apache.sshd.client.SshClient
import org.apache.sshd.client.session.ClientSession
import org.apache.sshd.common.NamedResource
import org.apache.sshd.common.config.keys.FilePasswordProvider
import org.apache.sshd.common.config.keys.KeyUtils
import org.apache.sshd.common.digest.BuiltinDigests
import org.apache.sshd.common.keyprovider.KeyIdentityProvider
import org.apache.sshd.common.util.security.SecurityUtils
import org.apache.sshd.core.CoreModuleProperties

/** An authenticated SSH client and its session, shared by the shell and SFTP implementations. */
internal class SshConnection private constructor(
    private val client: SshClient,
    private val session: ClientSession,
) : AutoCloseable {
    fun session(): ClientSession = session

    override fun close() {
        client.stop()
    }

    companion object {
        fun connect(
            profile: Profile,
            secret: CharArray,
            store: ProfileStore,
            confirmHost: (String, String) -> Boolean,
        ): SshConnection {
            var client: SshClient? = null
            var connected = false
            val hostError = AtomicReference<Exception>()
            try {
                client = SshClient.setUpDefaultClient()
                client.keyIdentityProvider = KeyIdentityProvider.EMPTY_KEYS_PROVIDER
                client.setServerKeyVerifier { _, _, key ->
                    try {
                        val fingerprint = KeyUtils.getFingerPrint(BuiltinDigests.sha256, key)
                        if (fingerprint == null || !fingerprint.startsWith("SHA256:")) {
                            throw LocalizedIOException(message(TextId.FINGERPRINT_READ_ERROR))
                        }
                        verifyHost(profile, fingerprint, store, confirmHost)
                        true
                    } catch (error: Exception) {
                        hostError.set(error)
                        false
                    }
                }
                CoreModuleProperties.AUTH_TIMEOUT.set(client, Duration.ofMinutes(3))
                CoreModuleProperties.HEARTBEAT_INTERVAL.set(client, Duration.ofSeconds(15))
                CoreModuleProperties.HEARTBEAT_NO_REPLY_MAX.set(client, 3)

                client.start()
                val session = client.connect(profile.user, profile.host, profile.port)
                    .verify(Duration.ofSeconds(12)).session
                val keyFile = profile.keyFile
                if (keyFile == null) {
                    session.addPasswordIdentity(String(secret))
                } else {
                    Files.newInputStream(keyFile).use { stream ->
                        val passphrase = if (secret.isEmpty()) FilePasswordProvider.EMPTY
                            else FilePasswordProvider.of(String(secret))
                        val identities = SecurityUtils.loadKeyPairIdentities(
                            session, NamedResource.ofName(keyFile.fileName.toString()), stream, passphrase,
                        )
                        for (identity in identities) {
                            session.addPublicKeyIdentity(identity)
                        }
                    }
                }
                session.auth().verify(Duration.ofMinutes(3))
                connected = true
                return SshConnection(client, session)
            } catch (error: Exception) {
                throw hostError.get() ?: error
            } finally {
                secret.fill('\u0000')
                if (!connected) client?.stop()
            }
        }

        private fun verifyHost(
            profile: Profile,
            fingerprint: String,
            store: ProfileStore,
            confirmHost: (String, String) -> Boolean,
        ) {
            val trusted = store.trustedKey(profile)
            if (trusted == fingerprint) return
            if (trusted != null) {
                throw LocalizedIOException(message(TextId.HOST_KEY_CHANGED, profile.endpoint(), trusted, fingerprint))
            }
            if (!confirmHost(profile.endpoint(), fingerprint)) {
                throw LocalizedIOException(message(TextId.HOST_KEY_REJECTED))
            }
            store.trust(profile, fingerprint)
        }
    }
}
