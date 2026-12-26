package de.florianwip.ktdeck.files

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

internal data class SftpTransferSettings(
    val parallel: Int = 10,
    val uploadKiB: Int = 0,
    val downloadKiB: Int = 0,
    val includeHidden: Boolean = true,
    val showProgress: Boolean = false
) {
    companion object {
        val parallelRange = 1..32
        const val MAX_RATE_KIB = 1_048_576
    }
}

/** Limits active SFTP transfer sessions and payload rates across all workspaces. */
internal class SftpTransferLimits(initial: SftpTransferSettings = SftpTransferSettings()) {
    private data class Slots(val capacity: Int, val active: Int = 0)

    @Volatile
    var settings = initial
        private set
    private val slots = MutableStateFlow(Slots(initial.parallel))
    private val destinations = ConcurrentHashMap.newKeySet<Pair<String, String>>()
    val upload = TransferRate(initial.uploadKiB)
    val download = TransferRate(initial.downloadKiB)

    fun update(next: SftpTransferSettings) {
        settings = next
        slots.update { it.copy(capacity = next.parallel) }
        upload.update(next.uploadKiB)
        download.update(next.downloadKiB)
    }

    fun reserveDestination(destination: Pair<String, String>): Boolean = destinations.add(destination)

    fun releaseDestination(destination: Pair<String, String>) {
        destinations.remove(destination)
    }

    suspend fun <T> withSlot(work: suspend () -> T): T {
        while (true) {
            currentCoroutineContext().ensureActive()
            val old = slots.value
            if (old.active < old.capacity) {
                if (slots.compareAndSet(old, old.copy(active = old.active + 1))) break
            } else {
                slots.first { it.active < it.capacity }
            }
        }

        try {
            return work()
        } finally {
            slots.update { it.copy(active = it.active - 1) }
        }
    }
}

/** Allocates time for byte chunks on a shared timeline, without holding the monitor while waiting. */
internal class TransferRate(
    initialKiB: Int,
    private val now: () -> Long = System::nanoTime,
    private val waitNanos: (Long) -> Unit = TimeUnit.NANOSECONDS::sleep
) {
    private data class Reservation(val version: Long, val end: Long)

    @Volatile
    private var bytesPerSecond = initialKiB * 1024L
    @Volatile
    private var version = 0L
    private var next = now()

    val limited: Boolean get() = bytesPerSecond > 0
    val chunkSize: Int
        get() = (bytesPerSecond / 10).takeIf { it > 0 }?.coerceIn(1, 32 * 1024)?.toInt() ?: 32 * 1024

    @Synchronized
    fun update(kiB: Int) {
        val value = kiB * 1024L
        if (value == bytesPerSecond) return
        bytesPerSecond = value
        next = now()
        version++
    }

    fun await(bytes: Int, checkActive: () -> Unit) {
        while (true) {
            checkActive()
            val reservation = reserve(bytes) ?: return
            while (reservation.version == version) {
                val remaining = reservation.end - now()
                if (remaining <= 0) return
                waitNanos(minOf(remaining, 50_000_000L))
                checkActive()
            }
        }
    }

    @Synchronized
    private fun reserve(bytes: Int): Reservation? {
        val rate = bytesPerSecond
        if (rate == 0L) return null
        val current = now()
        val duration = (bytes * 1_000_000_000L + rate - 1) / rate
        next = current + (next - current).coerceAtLeast(0) + duration
        return Reservation(version, next)
    }
}
