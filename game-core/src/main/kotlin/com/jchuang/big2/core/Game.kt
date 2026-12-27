package com.jchuang.big2.core

import java.security.SecureRandom
import java.util.UUID

const val RULES = "funmily-custom-v1"
const val PROTOCOL = 1
const val AVATAR_COUNT = 9

// rank 0..12 = 3,4,...,K,A,2; suit 0..3 = clubs,diamonds,hearts,spades.
object Cards {
    fun rank(card: Int) = card / 4
    fun suit(card: Int) = card % 4
    fun label(card: Int): String = listOf("3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A", "2")[rank(card)] + listOf("♣", "♦", "♥", "♠")[suit(card)]
    fun parse(rank: String, suit: Int = 0) = listOf("3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A", "2").indexOf(rank) * 4 + suit
}

enum class Kind(val title: String) { SINGLE("單張"), PAIR("對子"), STRAIGHT("順子"), FULL_HOUSE("葫蘆"), QUADS("鐵支"), STRAIGHT_FLUSH("同花順") }
data class Combo(val cards: List<Int>, val kind: Kind, val strength: Int)
data class Event(val seat: Int, val cards: List<Int>, val text: String)
data class Game(
    val id: String = UUID.randomUUID().toString(),
    val hands: List<List<Int>>,
    val turn: Int,
    val table: List<Int> = emptyList(),
    val leader: Int = -1,
    val passed: Set<Int> = emptySet(),
    val opening: Boolean = true,
    val winner: Int = -1,
    val revision: Long = 0,
    val events: List<Event> = emptyList()
)

// The only data made available to an AI. It never receives the four hands.
data class Decision(val hand: List<Int>, val table: List<Int>, val opening: Boolean, val locked: Boolean = false)

object Engine {
    // Explicit sequences avoid treating JQKA2/QKA23/KA234 as straights.
    private val sequences = listOf(
        listOf(11, 12, 0, 1, 2), // A2345, tie-break by 5
        (0..4).toList(), (1..5).toList(), (2..6).toList(), (3..7).toList(),
        (4..8).toList(), (5..9).toList(), (6..10).toList(), (7..11).toList(),
        listOf(12, 0, 1, 2, 3) // 23456, tie-break by 2 (official maximum rank)
    )

    fun combo(cards: List<Int>): Combo? {
        if (cards.any { it !in 0..51 } || cards.distinct().size != cards.size) return null
        val sorted = cards.sorted()
        if (cards.size == 1) return Combo(sorted, Kind.SINGLE, sorted[0])
        val groups = cards.groupBy(Cards::rank)
        if (cards.size == 2 && groups.size == 1) return Combo(sorted, Kind.PAIR, sorted.max())
        if (cards.size != 5) return null
        val quad = groups.entries.find { it.value.size == 4 }
        if (quad != null) return Combo(sorted, Kind.QUADS, quad.key)
        if (groups.values.map { it.size }.sorted() == listOf(2, 3))
            return Combo(sorted, Kind.FULL_HOUSE, groups.entries.first { it.value.size == 3 }.key)
        val seq = sequences.indexOfFirst { it.toSet() == groups.keys }
        if (seq < 0 || groups.size != 5) return null
        val flush = cards.map(Cards::suit).distinct().size == 1
        val tieRank = if (seq == 0) 2 else cards.maxOf(Cards::rank)
        val tieSuit = Cards.suit(cards.first { Cards.rank(it) == tieRank })
        return Combo(sorted, if (flush) Kind.STRAIGHT_FLUSH else Kind.STRAIGHT, seq * 4 + tieSuit)
    }

    fun beats(next: Combo, previous: Combo): Boolean {
        if (next.kind == previous.kind) return next.strength > previous.strength
        if (next.kind == Kind.STRAIGHT_FLUSH) return true
        if (next.kind == Kind.QUADS) return previous.kind != Kind.STRAIGHT_FLUSH
        return next.cards.size == 5 && previous.cards.size == 5 && next.kind.ordinal > previous.kind.ordinal
    }

    fun legal(d: Decision, cards: List<Int>): Boolean {
        if (d.locked || cards.isEmpty() || !d.hand.containsAll(cards)) return false
        val next = combo(cards) ?: return false
        if (d.opening && 0 !in cards) return false
        return d.table.isEmpty() || beats(next, combo(d.table) ?: return false)
    }

    fun newGame(deck: List<Int> = (0..51).shuffled(SecureRandom())): Game {
        require(deck.size == 52 && deck.toSet() == (0..51).toSet())
        val hands = deck.chunked(13).map { it.sorted() }
        val dragons = hands.indices.filter { hands[it].map(Cards::rank).distinct().size == 13 }
        val winner = dragons.maxByOrNull { seat ->
            val hand = hands[seat]
            (if (hand.map(Cards::suit).distinct().size == 1) 4 else 0) + Cards.suit(hand.first { Cards.rank(it) == 12 })
        } ?: -1
        return Game(hands = hands, turn = hands.indexOfFirst { 0 in it }, winner = winner,
            events = if (winner >= 0) listOf(Event(winner, emptyList(), "一條龍，立即勝出")) else emptyList())
    }

    fun play(g: Game, seat: Int, cards: List<Int>): Game {
        require(g.winner < 0 && seat == g.turn) { "尚未輪到您" }
        require(legal(Decision(g.hands[seat], g.table, g.opening, seat in g.passed), cards)) { "這組牌無法出牌" }
        val hands = g.hands.mapIndexed { i, hand -> if (i == seat) hand - cards.toSet() else hand }
        var result = g.copy(hands = hands, table = cards.sorted(), leader = seat, opening = false,
            winner = if (hands[seat].isEmpty()) seat else -1, revision = g.revision + 1,
            events = g.events + Event(seat, cards.sorted(), combo(cards)!!.kind.title))
        if (result.winner < 0) result = advance(result, seat)
        return result
    }

    fun pass(g: Game, seat: Int): Game {
        require(g.winner < 0 && g.turn == seat && g.table.isNotEmpty() && !g.opening) { "目前不能 Pass" }
        return advance(g.copy(passed = g.passed + seat, revision = g.revision + 1,
            events = g.events + Event(seat, emptyList(), "Pass")), seat)
    }

    private fun advance(g: Game, from: Int): Game {
        if ((0..3).all { it == g.leader || it in g.passed })
            return g.copy(turn = g.leader, table = emptyList(), passed = emptySet(),
                events = g.events + Event(g.leader, emptyList(), "重新領牌"))
        val next = (1..4).map { (from + it) % 4 }.first { it !in g.passed }
        return g.copy(turn = next)
    }

    fun moves(d: Decision): List<List<Int>> {
        if (d.locked) return emptyList()
        val result = mutableListOf<List<Int>>()
        val hand = d.hand.sorted()
        fun add(c: List<Int>) { if (legal(d, c)) result.add(c) }
        hand.forEach { add(listOf(it)) }
        for (i in hand.indices) for (j in i + 1 until hand.size) add(listOf(hand[i], hand[j]))
        if (hand.size >= 5) for (a in 0 until hand.size - 4) for (b in a + 1 until hand.size - 3)
            for (c in b + 1 until hand.size - 2) for (e in c + 1 until hand.size - 1)
                for (f in e + 1 until hand.size) add(listOf(hand[a], hand[b], hand[c], hand[e], hand[f]))
        return result
    }

    fun choose(d: Decision): List<Int> = moves(d).minWithOrNull(
        compareBy<List<Int>> { if (it.size == d.hand.size) -100 else -it.size }
            .thenBy { combo(it)!!.kind.ordinal }.thenBy { combo(it)!!.strength }
    ) ?: emptyList()

    fun auto(g: Game): Game {
        val move = choose(Decision(g.hands[g.turn], g.table, g.opening, g.turn in g.passed))
        return if (move.isEmpty()) pass(g, g.turn) else play(g, g.turn, move)
    }
}

// Wire DTOs contain only player-visible data. Game is never a server response.
data class SeatView(val name: String, val ai: Boolean, val ready: Boolean, val online: Boolean, val count: Int, val temporary: Boolean = false, val avatar: Int = 0)
data class Snapshot(
    val roomId: String, val publicRoom: Boolean, val host: Int, val you: Int, val seats: List<SeatView>,
    val gameId: String = "", val revision: Long = 0, val turn: Int = -1, val table: List<Int> = emptyList(),
    val hand: List<Int> = emptyList(), val passed: Set<Int> = emptySet(), val opening: Boolean = true,
    val winner: Int = -1, val deadline: Long = 0, val events: List<Event> = emptyList(),
    val rules: String = RULES, val aborted: Boolean = false, val roundMode: String = "", val myTurnControl: Boolean = true,
    val serverNow: Long = 0
)
data class RoomInfo(val id: String, val host: String, val humans: Int, val ai: Int, val seats: Int, val rules: String = RULES)
data class Command(
    val type: String = "", val protocol: Int = PROTOCOL, val rules: String = RULES,
    val roomId: String = "", val name: String = "玩家", val publicRoom: Boolean = true,
    val cards: List<Int> = emptyList(), val revision: Long = -1, val turnId: Long = -1,
    val gameId: String = "", val actionId: String = "", val avatar: Int = 0
)
data class Reply(val type: String, val snapshot: Snapshot? = null, val rooms: List<RoomInfo> = emptyList(), val message: String = "")
