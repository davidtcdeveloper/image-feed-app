package com.example.imagefeed.details.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class TtlLruCache<T>(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive, got $maxEntries" }
    }

    private val entries = LinkedHashMap<String, CacheEntry<T>>()

    suspend fun get(key: String): T? =
        withContext(dispatcher) {
            val entry = entries[key] ?: return@withContext null
            if (entry.expiresAt.hasPassedNow()) {
                entries.remove(key)
                null
            } else {
                entries.remove(key)
                entries[key] = entry
                entry.value
            }
        }

    suspend fun put(
        key: String,
        value: T,
        ttl: Duration,
    ) {
        withContext(dispatcher) {
            entries.remove(key)
            if (ttl <= Duration.ZERO) return@withContext
            if (entries.size >= maxEntries) {
                val iterator = entries.entries.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next().value
                    if (entry.expiresAt.hasPassedNow()) {
                        iterator.remove()
                    }
                }
            }
            entries[key] = CacheEntry(value = value, expiresAt = timeSource.markNow() + ttl)
            while (entries.size > maxEntries) {
                val eldestKey = entries.keys.firstOrNull() ?: break
                entries.remove(eldestKey)
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 32
    }
}

private class CacheEntry<T>(
    val value: T,
    val expiresAt: ComparableTimeMark,
)
