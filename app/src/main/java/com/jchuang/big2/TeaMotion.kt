package com.jchuang.big2

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jchuang.big2.core.Event
import com.jchuang.big2.core.Snapshot
import kotlinx.coroutines.delay
import java.io.File

@Stable internal class TeaSettings(context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("tea-appearance",0)
    var mode by mutableStateOf(MotionMode.entries.getOrElse(prefs.getInt("motion",0)){MotionMode.AUTO})
        private set
    var classic by mutableStateOf(BuildConfig.DEBUG && prefs.getBoolean("classic",false))
        private set
    var budgetLevel by mutableIntStateOf(0)
    var active by mutableStateOf(true)
    var systemMotion by mutableStateOf(ValueAnimator.areAnimatorsEnabled())
    var soundEnabled by mutableStateOf(prefs.getBoolean("sound",true))
    val level get()=if(!active || !systemMotion || classic)3 else when(mode){MotionMode.AUTO->budgetLevel;MotionMode.FULL->0;MotionMode.REDUCED->2}
    fun chooseMode(value:MotionMode){mode=value;budgetLevel=0;prefs.edit().putInt("motion",value.ordinal).apply()}
    fun chooseClassic(value:Boolean){classic=value;prefs.edit().putBoolean("classic",value).apply()}
    fun chooseSound(value:Boolean){soundEnabled=value;prefs.edit().putBoolean("sound",value).apply()}
}
internal val LocalTea=staticCompositionLocalOf<TeaSettings>{error("Tea host missing")}
internal val LocalTeaSfx=staticCompositionLocalOf<TeaSfx>{error("Sound host missing")}
internal object TeaSession { var expectDeal=false }

/** Three short generated PCM cues, loaded once and kept separate from game state. */
internal class TeaSfx(context:Context) {
    private val pool=SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val samples=mapOf("play" to pool.load(context,R.raw.sfx_card,1),"win" to pool.load(context,R.raw.sfx_win,1),"loss" to pool.load(context,R.raw.sfx_loss,1))
    private val ready=mutableSetOf<Int>()
    private var pending:String?=null
    init {pool.setOnLoadCompleteListener { _,id,status -> synchronized(this){if(status==0){ready.add(id);if(pending?.let(samples::get)==id){playNow(id);pending=null}}}}}
    @Synchronized fun play(cue:String,enabled:Boolean){if(!enabled)return;val id=samples[cue]?:return;if(id in ready)playNow(id)else pending=cue}
    private fun playNow(id:Int){pool.play(id,.5f,.5f,1,0,1f)}
    fun release(){pool.release()}
}

/** Debug latency is app input callback to the next UI draw, not ADB round-trip time. */
internal object TeaPerf {
    private var pending=0L
    private val inputs=ArrayList<Double>()
    private val frames=ArrayList<Double>()
    private val frameTimes=ArrayList<Long>()
    private var label=""
    private var lastWrite=0L
    private val thread by lazy { HandlerThread("TeaMetrics").apply{start()} }
    private val writer by lazy { Handler(thread.looper) }
    @Synchronized fun input(){if(BuildConfig.DEBUG)pending=System.nanoTime()}
    @Synchronized fun drawn(){
        if(BuildConfig.DEBUG && pending!=0L){
            val ms=(System.nanoTime()-pending)/1_000_000.0
            pending=0;inputs.add(ms);if(inputs.size>1000)inputs.removeAt(0)
            Log.d("TeaPerf","inputMs=%.2f".format(java.util.Locale.US,ms))
        }
    }
    @Synchronized fun frame(ms:Double,vsync:Long,tag:String,file:File){
        if(!BuildConfig.DEBUG)return
        if(label!=tag){frames.clear();frameTimes.clear();inputs.clear();pending=0;label=tag}
        frames.add(ms);frameTimes.add(vsync)
        if(frames.size>1800){frames.removeAt(0);frameTimes.removeAt(0)}
        val now=SystemClock.elapsedRealtime()
        if(now-lastWrite<5000)return
        lastWrite=now
        val span=frameTimes.last()-frameTimes.first()
        val fps=if(span>0)(frames.size-1)*1_000_000_000.0/span else 0.0
        val data="mode=$tag\nframes=${frames.size}\nrenderFps=$fps\nframeP95Ms=${percentile(frames)}\ninputs=${inputs.size}\ninputP95Ms=${percentile(inputs)}\nframeSamplesMs=${frames.joinToString(",")}\ninputSamplesMs=${inputs.joinToString(",")}\n"
        writer.post {file.writeText(data)}
    }
    private fun percentile(values:List<Double>):Double=if(values.isEmpty())0.0 else values.sorted()[((values.size-1)*.95).toInt()]
}
internal fun teaInput(action:()->Unit){TeaPerf.input();action()}

@Composable internal fun TeaMotionHost(activity:Activity,content:@Composable ()->Unit) {
    val settings=remember{TeaSettings(activity)}
    val sfx=remember(activity){TeaSfx(activity)}
    DisposableEffect(sfx){onDispose{sfx.release()}}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver {_,event->
            settings.active=event==Lifecycle.Event.ON_START || event==Lifecycle.Event.ON_RESUME ||
                (event!=Lifecycle.Event.ON_STOP && event!=Lifecycle.Event.ON_DESTROY && settings.active)
            if(event==Lifecycle.Event.ON_RESUME)settings.systemMotion=ValueAnimator.areAnimatorsEnabled()
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    DisposableEffect(activity.window,settings.mode){
        val budget=MotionBudget()
        var postedLevel=0
        val handlerThread=HandlerThread("TeaFrameBudget").apply{start()}
        val handler=Handler(handlerThread.looper)
        val main=Handler(activity.mainLooper)
        val listener=Window.OnFrameMetricsAvailableListener {_,metrics,_->
            val duration=metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            if(settings.active && settings.systemMotion && !settings.classic && settings.mode==MotionMode.AUTO){
                val next=budget.sample(duration)
                if(next!=postedLevel){postedLevel=next;main.post{settings.budgetLevel=next}}
            }
            TeaPerf.frame(duration/1_000_000.0,metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),"${if(settings.classic)"classic"else settings.mode.name}-${settings.level}",File(activity.filesDir,"tea-metrics.txt"))
        }
        activity.window.addOnFrameMetricsAvailableListener(listener,handler)
        onDispose {activity.window.removeOnFrameMetricsAvailableListener(listener);handlerThread.quitSafely()}
    }
    DisposableEffect(activity.window.decorView){
        val view=activity.window.decorView
        val listener=android.view.ViewTreeObserver.OnDrawListener{TeaPerf.drawn()}
        view.viewTreeObserver.addOnDrawListener(listener)
        onDispose{view.viewTreeObserver.removeOnDrawListener(listener)}
    }
    val clock=rememberTeaTime(settings)
    CompositionLocalProvider(LocalTea provides settings,LocalTeaTime provides clock,LocalTeaSfx provides sfx){
        Box(Modifier.fillMaxSize()){content()}
    }
}

@Composable internal fun TeaMotionSettings(){
    val tea=LocalTea.current
    Text("茶館動態",fontSize=22.sp,color=TeaGold)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        MotionMode.entries.forEach { value ->
            FilterChip(selected=tea.mode==value,onClick={tea.chooseMode(value)},label={Text(value.title)},modifier=Modifier.heightIn(min=48.dp))
        }
    }
    Text(when(tea.mode){MotionMode.AUTO->"依手機表現調整雨霧、光影與角色動作。";MotionMode.FULL->"完整角色演出與雨夜光影。";MotionMode.REDUCED->"保留茶館風格與必要反應，減少環境動態。"},fontSize=13.sp)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
        Text("遊戲音效",modifier=Modifier.weight(1f),fontSize=14.sp)
        Switch(checked=tea.soundEnabled,onCheckedChange=tea::chooseSound)
    }
    if(BuildConfig.DEBUG)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
        Text("經典畫面（比較測試）",modifier=Modifier.weight(1f),fontSize=12.sp)
        Switch(checked=tea.classic,onCheckedChange=tea::chooseClassic)
    }
}

@Stable internal class TableMotion {
    var event by mutableStateOf<Event?>(null)
    var sequence by mutableIntStateOf(0)
    var deal by mutableStateOf(false)
    var lastWinner by mutableIntStateOf(-1)
    var soundCue by mutableStateOf("")
    var soundSequence by mutableIntStateOf(0)
}

@Composable internal fun rememberTableMotion(r:Snapshot):TableMotion {
    val state=remember(r.gameId){TableMotion().apply{lastWinner=r.winner}}
    val cursor=remember(r.gameId){SceneEvents().apply{sync(r.gameId,r.events)}}
    val active=LocalTea.current.active
    LaunchedEffect(r.gameId){
        val pending=TeaSession.expectDeal;TeaSession.expectDeal=false
        if(pending && r.revision==0L && r.winner<0 && active){state.deal=true;delay(700);state.deal=false}
    }
    // Resume deliberately consumes history; only later accepted events cause gestures.
    LaunchedEffect(r.gameId,active){cursor.sync(r.gameId,r.events);state.event=null;if(!active)state.deal=false}
    LaunchedEffect(r.gameId,r.events.size,active){
        if(!active){cursor.sync(r.gameId,r.events);state.event=null}
        else cursor.next(r.gameId,r.events)?.let { event ->
            state.event=event;state.sequence++
            if(event.cards.isNotEmpty()){state.soundCue="play";state.soundSequence++}
            delay(1000);state.event=null
        }
    }
    LaunchedEffect(r.gameId,r.winner){
        if(state.lastWinner<0 && r.winner>=0){state.soundCue=if(r.winner==r.you)"win" else "loss";state.soundSequence++}
        state.lastWinner=r.winner
    }
    return state
}
