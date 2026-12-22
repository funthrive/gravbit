package cn.funthrive.gravbit.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StreamFrameCadenceTest {
    @Test fun accumulatingSmallDeltasMovesDeadlineForwardToMinimumInterval() {
        val cadence = StreamFrameCadence()
        cadence.published(100L)
        cadence.addText("你")
        assertEquals(185L, cadence.deadline(105L, urgent = false))
        cadence.addText("好😀")
        assertEquals(185L, cadence.deadline(110L, urgent = false))
        cadence.addText("！")
        assertEquals(140L, cadence.deadline(115L, urgent = false))
    }

    @Test fun sparseDeltasKeepTheDeadlineFromTheFirstPendingChange() {
        val cadence = StreamFrameCadence()
        cadence.published(100L)
        cadence.addText("a")
        assertEquals(1_080L, cadence.deadline(1_000L, urgent = false))
        assertFalse(cadence.addText(" \n\t\u00a0"))
        cadence.addText("b")
        assertEquals(1_080L, cadence.deadline(1_075L, urgent = false))
    }

    @Test fun aBulkArrivalOrSemanticTransitionPublishesImmediately() {
        val cadence = StreamFrameCadence()
        cadence.published(100L)
        cadence.addText("a")
        assertEquals(181L, cadence.deadline(101L, urgent = false))
        assertEquals(102L, cadence.deadline(102L, urgent = true))
        cadence.published(102L)
        cadence.addText("x".repeat(24))
        assertEquals(103L, cadence.deadline(103L, urgent = false))
    }

    @Test fun publishedBatchDoesNotCountTowardTheNextBatch() {
        val cadence = StreamFrameCadence()
        cadence.addText("abcd")
        assertEquals(100L, cadence.deadline(100L, urgent = false))
        cadence.published(100L)
        cadence.addText("e")
        assertEquals(200L, cadence.deadline(120L, urgent = false))
    }
}
