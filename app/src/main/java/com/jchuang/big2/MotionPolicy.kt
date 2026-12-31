package com.jchuang.big2

import com.jchuang.big2.core.Event

enum class MotionMode(val title:String) { AUTO("自動"), FULL("完整"), REDUCED("精簡") }

/** Samples rendering cost, never the deliberately low frame rate of pixel sprites. */
internal class MotionBudget {
    var level=0
        private set
    private val costs=LongArray(120)
    private var count=0
    private var bad=0
    private var good=0
    fun reset() { level=0;count=0;bad=0;good=0 }
    fun sample(nanos:Long):Int {
        if(nanos<=0)return level
        costs[count++]=nanos
        if(count<costs.size)return level
        count=0
        val sorted=costs.sorted()
        val overloaded=sorted[113]>33_333_333L
        bad=if(overloaded)bad+1 else 0
        good=if(!overloaded && sorted[113]<24_000_000L)good+1 else 0
        if(bad>=2 && level<2){level++;bad=0;good=0}
        else if(good>=6 && level>0){level--;bad=0;good=0}
        return level
    }
}

/** Reconnection consumes the current history without replaying it. */
internal class SceneEvents {
    private var game=""
    private var consumed=0
    fun sync(gameId:String,events:List<Event>) { game=gameId;consumed=events.size }
    fun next(gameId:String,events:List<Event>):Event? {
        if(game!=gameId || events.size<consumed){sync(gameId,events);return null}
        if(events.size==consumed)return null
        val recent=events.drop(consumed)
        consumed=events.size
        return recent.lastOrNull { it.text!="重新領牌" }
    }
}
