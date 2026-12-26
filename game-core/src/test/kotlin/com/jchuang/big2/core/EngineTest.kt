package com.jchuang.big2.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class EngineTest {
    private fun cards(vararg ranks: String, suit: Int = 0) = ranks.map { Cards.parse(it, suit) }
    @Test fun allStraightSequencesAndTieBreaks() {
        val seqs = listOf(listOf("A","2","3","4","5"),listOf("3","4","5","6","7"),listOf("4","5","6","7","8"),listOf("5","6","7","8","9"),listOf("6","7","8","9","10"),listOf("7","8","9","10","J"),listOf("8","9","10","J","Q"),listOf("9","10","J","Q","K"),listOf("10","J","Q","K","A"),listOf("2","3","4","5","6"))
        val combos = seqs.map { seq -> Engine.combo(seq.mapIndexed { i, r -> Cards.parse(r, i % 4) })!! }
        assertTrue(combos.all { it.kind == Kind.STRAIGHT })
        combos.zipWithNext().forEach { (a,b) -> assertTrue(Engine.beats(b,a)); assertFalse(Engine.beats(a,b)) }
        for (bad in listOf(listOf("J","Q","K","A","2"),listOf("Q","K","A","2","3"),listOf("K","A","2","3","4"))) assertNull(Engine.combo(bad.map(Cards::parse)))
        val low = cards("A","2","3","4") + Cards.parse("5",1)
        val high = cards("A","2","3","4") + Cards.parse("5",3)
        assertTrue(Engine.beats(Engine.combo(high)!!, Engine.combo(low)!!))
        assertEquals(Engine.combo(high), Engine.combo(high.reversed()))
    }
    @Test fun fiveCardHierarchyAndCrossSize() {
        val straight = Engine.combo(listOf(0,5,10,15,16))!!
        val house = Engine.combo(listOf(4,5,6,8,9))!!
        val quad = Engine.combo(listOf(0,1,2,3,20))!!
        val flush = Engine.combo(cards("3","4","5","6","7"))!!
        assertTrue(Engine.beats(house,straight)); assertTrue(Engine.beats(quad,house)); assertTrue(Engine.beats(flush,quad))
        assertTrue(Engine.beats(quad,Engine.combo(listOf(51))!!))
        assertTrue(Engine.beats(flush,Engine.combo(listOf(50,51))!!))
        assertFalse(Engine.beats(house,Engine.combo(listOf(0))!!))
        assertNull(Engine.combo(listOf(0,1,2)))
        assertNull(Engine.combo(cards("3","5","7","9","J")))
        assertNull(Engine.combo(listOf(0,0)))
    }
    @Test fun openingAndOwnership() {
        val g = Engine.newGame((0..51).shuffled(Random(7)))
        assertEquals(52, g.hands.flatten().distinct().size)
        assertTrue(0 in g.hands[g.turn])
        assertFalse(Engine.legal(Decision(g.hands[g.turn],emptyList(),true),listOf(51)))
        assertTrue(Engine.legal(Decision(g.hands[g.turn],emptyList(),true),listOf(0)))
        assertThrows(IllegalArgumentException::class.java) { Engine.pass(g,g.turn) }
    }
    @Test fun passLocksAndThreePassesReset() {
        var g = Game(hands=listOf(listOf(0,16),listOf(4,20),listOf(8,24),listOf(12,28)),turn=0)
        g=Engine.play(g,0,listOf(0)); g=Engine.pass(g,1); g=Engine.play(g,2,listOf(8))
        assertTrue(1 in g.passed)
        g=Engine.pass(g,3); g=Engine.pass(g,0)
        assertEquals(2,g.turn); assertTrue(g.table.isEmpty()); assertTrue(g.passed.isEmpty())
        g=Engine.play(g,2,listOf(24))
        assertEquals(2,g.winner)
    }
    @Test fun noGuardRestriction() {
        val g=Game(hands=listOf(listOf(0,51),listOf(4),listOf(8,9),listOf(12,13)),turn=0,opening=false)
        assertEquals(listOf(51),Engine.play(g,0,listOf(0)).hands[0])
    }
    @Test fun dragonWinsAtDeal() {
        val deck=(0..12).map { it*4 } + (0..51).filter { it%4!=0 }
        assertEquals(0,Engine.newGame(deck).winner)
    }
    @Test fun completeNaturalAiGamesAndConservation() {
        repeat(25) { seed ->
            var g=Engine.newGame((0..51).shuffled(Random(seed)))
            var steps=0
            while(g.winner<0 && steps++<300) {
                val next=Engine.auto(g)
                assertEquals(g.revision+1,next.revision)
                val played=next.events.flatMap { it.cards }
                assertEquals(52,(next.hands.flatten()+played).distinct().size)
                assertEquals(52,next.hands.sumOf { it.size }+played.size)
                g=next
            }
            assertTrue("seed $seed",g.winner>=0)
            if(g.revision>0)assertTrue(g.hands[g.winner].isEmpty())
        }
    }
    @Test fun aiOnlyTakesVisibleDecision() {
        val d=Decision(listOf(0,1,4,8,12,16),emptyList(),true)
        assertEquals(Engine.choose(d),Engine.choose(d.copy()))
        assertTrue(Engine.legal(d,Engine.choose(d)))
    }
}
