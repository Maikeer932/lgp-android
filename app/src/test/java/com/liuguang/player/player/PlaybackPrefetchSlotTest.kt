package com.liuguang.player.player

import com.liuguang.player.data.PlaybackInfoResponse
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlaybackPrefetchSlotTest {
    private val key = PlaybackPrefetchKey("gallery", "https://one", "user", "movie", "token", 1)
    private fun entry(now: Long = System.currentTimeMillis()) =
        PrefetchedPlaybackEntry("movie", "user", PlaybackInfoResponse(), now, 1)

    @Test fun activeRequestIsSharedAndCancellingOneWaiterDoesNotDiscardIt() = runBlocking {
        val slot = PlaybackPrefetchSlot(key)
        val first = async(start = CoroutineStart.UNDISPATCHED) { slot.awaitFor(key) }
        val second = async(start = CoroutineStart.UNDISPATCHED) { slot.awaitFor(key) }
        first.cancelAndJoin()
        assertTrue(slot.pending)
        val expected = entry()
        slot.publish(expected)
        assertSame(expected, second.await())
        assertSame(expected, slot.awaitFor(key))
    }

    @Test fun discardWakesWaiterAndExpiredOrUnrelatedResultsAreNotReturned() = runBlocking {
        val pending = PlaybackPrefetchSlot(key)
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { pending.awaitFor(key) }
        pending.discard()
        assertNull(waiter.await())
        val expired = PlaybackPrefetchSlot(key)
        expired.publish(entry(1))
        assertNull(expired.awaitFor(key))
        val ready = PlaybackPrefetchSlot(key)
        ready.publish(entry())
        for (different in listOf(
            key.copy(userId = "other"), key.copy(itemId = "episode"),
            key.copy(server = "other"), key.copy(baseUrl = "https://two"),
            key.copy(token = "new"), key.copy(generation = 2),
        )) assertNull(ready.awaitFor(different))
    }
}
