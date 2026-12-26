package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.apache.sshd.client.channel.ChannelSubsystem
import org.apache.sshd.client.session.ClientSession
import org.apache.sshd.common.SshConstants
import org.apache.sshd.common.channel.Channel
import org.apache.sshd.common.channel.StreamingChannel.Streaming
import org.apache.sshd.sftp.client.SftpClient
import org.apache.sshd.sftp.client.impl.DefaultSftpClient

/** Runs the configured SFTP subsystem command in the authenticated SSH session. */
internal object CommandSftpClient {
    private const val MAX_ERROR_BYTES = 2048
    private val controls = Regex("[\\p{Cntrl}&&[^\\n\\t]]")

    fun open(session: ClientSession, command: String): SftpClient {
        val commandBytes = command.toByteArray()
        val stderr = ByteArrayOutputStream()
        try {
            return object : DefaultSftpClient(session, null, { bytes, start, length ->
                synchronized(stderr) {
                    stderr.write(bytes, start, minOf(length, MAX_ERROR_BYTES - stderr.size()))
                }
            }) {
                override fun createSftpChannelSubsystem(clientSession: ClientSession): ChannelSubsystem {
                    return object : SftpChannelSubsystem() {
                        override fun doOpen() {
                            val sshSession = session
                            setStreaming(Streaming.Async)
                            asyncIn = createAsyncInput(sshSession)
                            setOut(createStdOutputStream(sshSession))
                            setErr(createErrOutputStream(sshSession))

                            // Send an exec request on the channel used by the SFTP protocol.
                            val request = sshSession.createBuffer(SshConstants.SSH_MSG_CHANNEL_REQUEST, commandBytes.size + 32)
                            request.putUInt(recipient)
                            request.putString(Channel.CHANNEL_EXEC)
                            request.putBoolean(true)
                            request.putBytes(commandBytes)
                            addPendingRequest(Channel.CHANNEL_EXEC, true)
                            writePacket(request)
                        }

                        override fun handleSuccess() {
                            removePendingRequest(Channel.CHANNEL_EXEC)
                        }

                        override fun handleFailure() {
                            removePendingRequest(Channel.CHANNEL_EXEC)
                            close(true)
                        }
                    }
                }
            }
        } catch (error: IOException) {
            val detail = stderr.toString(Charsets.UTF_8).replace(controls, "").trim()
                .ifEmpty { error.message.orEmpty() }
            throw LocalizedIOException(message(TextId.SFTP_COMMAND_FAILED, detail), error)
        }
    }
}
