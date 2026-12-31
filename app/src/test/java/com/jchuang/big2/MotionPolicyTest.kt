package com.jchuang.big2

import com.jchuang.big2.core.Event
import org.junit.Assert.*
import org.junit.Test

class MotionPolicyTest {
    @Test fun qualityNeedsSustainedCostAndRecoversSlowly(){
        val budget=MotionBudget()
        repeat(120){budget.sample(45_000_000)}
        assertEquals(0,budget.level)
        repeat(120){budget.sample(45_000_000)}
        assertEquals(1,budget.level)
        repeat(240){budget.sample(45_000_000)}
        assertEquals(2,budget.level)
        repeat(600){budget.sample(12_000_000)}
        assertEquals(2,budget.level)
        repeat(120){budget.sample(12_000_000)}
        assertEquals(1,budget.level)
    }
    @Test fun lowSpriteFpsAndIdleAreNotRenderingCost(){
        val budget=MotionBudget()
        repeat(1000){budget.sample(0)}
        repeat(1000){budget.sample(8_000_000)}
        assertEquals(0,budget.level)
        budget.reset();assertEquals(0,budget.level)
    }
    @Test fun repeatedSnapshotsAndReconnectNeverReplayHistory(){
        val cursor=SceneEvents()
        val first=Event(1,listOf(0),"單張")
        assertNull(cursor.next("game-a",listOf(first)))
        assertNull(cursor.next("game-a",listOf(first)))
        val pass=Event(2,emptyList(),"Pass")
        assertEquals(pass,cursor.next("game-a",listOf(first,pass)))
        assertNull(cursor.next("game-a",listOf(first,pass)))
        val later=Event(3,listOf(4),"單張")
        cursor.sync("game-a",listOf(first,pass,later))
        assertNull(cursor.next("game-a",listOf(first,pass,later)))
        assertNull(cursor.next("game-b",listOf(first)))
    }
    @Test fun aBurstKeepsOnlyLatestActionAndIgnoresResetMarker(){
        val cursor=SceneEvents()
        cursor.sync("a",emptyList())
        val play=Event(0,listOf(0),"單張")
        val pass=Event(1,emptyList(),"Pass")
        val reset=Event(0,emptyList(),"重新領牌")
        assertEquals(pass,cursor.next("a",listOf(play,pass,reset)))
        assertNull(cursor.next("a",listOf(play,pass,reset)))
        assertNull(cursor.next("a",emptyList()))
    }
}
