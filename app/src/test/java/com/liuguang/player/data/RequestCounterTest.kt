package com.liuguang.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class RequestCounterTest {
    @Test
    fun classifiesAllApiCategoriesAndSeparatesImages() {
        val counter = RequestCounter()
        counter.recordUrl("https://jf.dqx99999.shop/Users/u1/Views")
        counter.recordUrl("https://emby.example.com/emby/Users/u1/Items/Resume?Limit=20")
        counter.recordUrl("https://emby.example.com/emby/Shows/NextUp?UserId=u1")
        counter.recordUrl("https://jf.dqx99999.shop/Users/u1/Items/Latest?ParentId=1")
        counter.recordUrl("https://jf.dqx99999.shop/Users/u1/Items?ParentId=1&StartIndex=0")
        counter.recordUrl("https://jf.dqx99999.shop/Shows/s1/Episodes?UserId=u1")
        counter.recordUrl("https://jf.dqx99999.shop/Users/u1/Items/99887?Fields=Overview,MediaSources,Chapters")
        counter.recordUrl("https://emby.example.com/emby/Items/99887/PlaybackInfo?UserId=u1", "POST")
        counter.recordUrl("https://jf.dqx99999.shop/Sessions/Playing", "POST")
        counter.recordUrl("https://jf.dqx99999.shop/Sessions/Playing/Progress", "POST")
        counter.recordUrl("https://jf.dqx99999.shop/Sessions/Playing/Stopped", "POST")
        counter.recordUrl("https://jf.dqx99999.shop/System/Info/Public")
        counter.recordUrl("https://jf.dqx99999.shop/Items/123/Images/Primary?maxWidth=300&tag=abc")
        counter.recordUrl("https://jf.dqx99999.shop/lgroom/avatar/u1")

        val snap = counter.snapshot()
        assertEquals(1, snap.apiCounts[RequestCategory.VIEWS])
        assertEquals(2, snap.apiCounts[RequestCategory.RESUME])
        assertEquals(1, snap.apiCounts[RequestCategory.LATEST])
        assertEquals(2, snap.apiCounts[RequestCategory.ITEMS])
        assertEquals(1, snap.apiCounts[RequestCategory.ITEM_DETAIL])
        assertEquals(1, snap.apiCounts[RequestCategory.PLAYBACK_INFO])
        assertEquals(1, snap.apiCounts[RequestCategory.PLAYING])
        assertEquals(1, snap.apiCounts[RequestCategory.PROGRESS])
        assertEquals(1, snap.apiCounts[RequestCategory.STOPPED])
        assertEquals(1, snap.apiCounts[RequestCategory.OTHER])
        assertEquals(12, snap.totalApiCount)
        assertEquals(2, snap.imageNetworkCount)

        counter.reset()
        assertEquals(0, counter.totalApiCount())
        assertEquals(0, counter.imageNetworkCount())
    }

    @Test
    fun coalescesConcurrentIdenticalRequestsIntoSingleExecution() = runBlocking(Dispatchers.Default) {
        val coalescer = InFlightRequestCoalescer()
        val executions = AtomicInteger(0)

        val results = (1..5).map {
            async {
                coalescer.execute("srv::https://emby.example.com/Users/u1/Views") {
                    executions.incrementAndGet()
                    delay(40)
                    "views_ok"
                }
            }
        }.awaitAll()

        assertEquals(1, executions.get())
        assertEquals(List(5) { "views_ok" }, results)

        // After completion, a subsequent request executes again
        val second = coalescer.execute("srv::https://emby.example.com/Users/u1/Views") {
            executions.incrementAndGet()
            "views_ok_2"
        }
        assertEquals(2, executions.get())
        assertEquals("views_ok_2", second)
    }
}
