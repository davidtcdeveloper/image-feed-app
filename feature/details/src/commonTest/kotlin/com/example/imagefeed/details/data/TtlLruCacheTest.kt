package com.example.imagefeed.details.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class TtlLruCacheTest {
    @Test
    fun constructorRejectsNonPositiveMaxEntries() {
        assertFailsWith<IllegalArgumentException> { TtlLruCache<String>(maxEntries = 0) }
        assertFailsWith<IllegalArgumentException> { TtlLruCache<String>(maxEntries = -5) }
    }

    @Test
    fun returnsValueWithinTtlAndExpiresWithoutExtendingOnHit() =
        runTest {
            val timeSource = TestTimeSource()
            val cache = TtlLruCache<String>(maxEntries = 4, timeSource = timeSource)

            cache.put("k1", "v1", ttl = 100.seconds)
            timeSource += 60.seconds
            assertEquals("v1", cache.get("k1"))

            // 60 + 41 = 101s > 100s -> expired despite hit at 60s
            timeSource += 41.seconds
            assertNull(cache.get("k1"))
        }

    @Test
    fun promotesAccessedKeysAndEvictsEldestOnCapacityOverflow() =
        runTest {
            val timeSource = TestTimeSource()
            val cache = TtlLruCache<Int>(maxEntries = 3, timeSource = timeSource)

            cache.put("a", 1, ttl = 100.seconds)
            cache.put("b", 2, ttl = 100.seconds)
            cache.put("c", 3, ttl = 100.seconds)

            // Promote "a" to MRU; "b" is now eldest
            assertEquals(1, cache.get("a"))

            cache.put("d", 4, ttl = 100.seconds)

            assertEquals(1, cache.get("a"))
            assertNull(cache.get("b"))
            assertEquals(3, cache.get("c"))
            assertEquals(4, cache.get("d"))
        }

    @Test
    fun nonPositiveTtlRemovesExistingKeyAndDoesNotEvictOthers() =
        runTest {
            val timeSource = TestTimeSource()
            val cache = TtlLruCache<String>(maxEntries = 2, timeSource = timeSource)

            cache.put("k1", "v1", ttl = 100.seconds)
            cache.put("k2", "v2", ttl = 100.seconds)

            // Non-positive TTL for a new key should not evict k1
            cache.put("k3", "v3", ttl = Duration.ZERO)
            assertEquals("v1", cache.get("k1"))
            assertEquals("v2", cache.get("k2"))
            assertNull(cache.get("k3"))

            // Non-positive TTL for an existing key removes it
            cache.put("k1", "v1-new", ttl = (-5).seconds)
            assertNull(cache.get("k1"))
            assertEquals("v2", cache.get("k2"))
        }

    @Test
    fun concurrentPutsAndGetsMaintainBoundedCapacity() =
        runTest {
            val timeSource = TestTimeSource()
            val cache = TtlLruCache<Int>(maxEntries = 8, timeSource = timeSource)

            coroutineScope {
                (1..50)
                    .map { index ->
                        async {
                            cache.put("key-$index", index, ttl = 60.seconds)
                            cache.get("key-$index")
                        }
                    }.awaitAll()
            }

            val retainedCount = (1..50).count { index -> cache.get("key-$index") != null }
            assertEquals(8, retainedCount)
        }

    @Test
    fun putPrunesExpiredEntriesBeforeEvictingLiveEntries() =
        runTest {
            val timeSource = TestTimeSource()
            val cache = TtlLruCache<String>(maxEntries = 2, timeSource = timeSource)

            cache.put("k1", "v1", ttl = 10.seconds)
            cache.put("k2", "v2", ttl = 300.seconds)

            // Promote k1 to MRU so k2 is eldest in insertion order
            timeSource += 5.seconds
            assertEquals("v1", cache.get("k1"))

            // Advance past k1's TTL while k2 is still valid
            timeSource += 15.seconds
            cache.put("k3", "v3", ttl = 300.seconds)

            assertNull(cache.get("k1"))
            assertEquals("v2", cache.get("k2"))
            assertEquals("v3", cache.get("k3"))
        }
}
