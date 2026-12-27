package com.jchuang.big2

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.jchuang.big2.core.*
import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.UUID

data class FrameView(val hand: List<Int>, val table: List<Int>, val turn: Int, val counts: List<Int>, val revision: Long)
data class Record(val id: String, val mode: String, val result: String, val at: Long, val events: List<Event>, val frames: List<FrameView>, val names: List<String>, val you: Int)
data class Ui(
    val page: String = "home", val name: String = "玩家", val endpoint: String = "", val message: String = "",
    val local: Game? = null, val online: Snapshot? = null, val rooms: List<RoomInfo> = emptyList(),
    val connection: String = "尚未連線", val connected: Boolean = false, val selected: Set<Int> = emptySet(),
    val records: List<Record> = emptyList(), val pendingImage: Bitmap? = null, val backVersion: Int = 0,
    val imageLoading: Boolean = false, val joinCode: String = "", val practice: Int = 0, val practiceFeedback: String = "",
    val serverOffset: Long = 0, val onlineHint: Boolean = false, val avatar: Int = 0,
    val noLegalMove: Boolean = false
)

private data class SelectionTurn(val source:String,val gameId:String,val revision:Long,val decision:Decision)

class AppModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("big2",0)
    private val gson = Gson()
    private val _ui = MutableStateFlow(Ui())
    val ui = _ui.asStateFlow()
    private var network: Job? = null
    private var session: DefaultClientWebSocketSession? = null
    private var active = true
    private var selectionTurn:SelectionTurn? = null
    private var selectionJob:Job? = null
    private var frames = mutableListOf<FrameView>()
    private var localFrames = mutableListOf<FrameView>()
    private var frameGame = ""
    private val token = prefs.getString("visitor",null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("visitor",it).apply() }
    private val http = HttpClient(OkHttp) { install(WebSockets) { pingInterval = 10_000 } }
    val backFile get() = File(getApplication<Application>().filesDir,"card-back.jpg")

    init {
        val records = decode<List<Record>>(prefs.getString("records",null),object: TypeToken<List<Record>>(){}.type) ?: emptyList()
        val local = decode<Game>(prefs.getString("local",null),Game::class.java)
        _ui.value = Ui(name=prefs.getString("name","玩家")!!,
            endpoint=prefs.getString("endpoint",if(BuildConfig.DEBUG) "ws://${BuildConfig.TEST_HOST}:8787/play" else "")!!,
            local=local,records=records,onlineHint=prefs.getBoolean("onlinePending",false),avatar=prefs.getInt("avatar",0).coerceIn(0,AVATAR_COUNT-1))
        val savedFrames=decode<List<FrameView>>(prefs.getString("frames",null),object:TypeToken<List<FrameView>>(){}.type)
        if(local!=null) { localFrames=(savedFrames ?: emptyList()).toMutableList() }
        viewModelScope.launch {
            while(isActive) {
                delay(750)
                val g=ui.value.local
                if(active && ui.value.page=="local" && g!=null && g.winner<0 && g.turn!=0) {
                    val next=withContext(Dispatchers.Default) { Engine.auto(g) }
                    if(ui.value.local?.revision==g.revision && ui.value.local?.id==g.id) setLocal(next)
                }
            }
        }
    }

    private fun <T> decode(s:String?,type:java.lang.reflect.Type):T? = try { if(s==null)null else gson.fromJson<T>(s,type) } catch(_:Exception){null}
    private fun update(f:(Ui)->Ui) { _ui.update(f) }
    fun message(text:String) = update { it.copy(message=text) }
    fun clearMessage() = message("")
    fun page(page:String) { selectionJob?.cancel();selectionTurn=null;update { it.copy(page=page,selected=emptySet(),noLegalMove=false) } }
    fun name(value:String) { update { it.copy(name=value.take(18)) };prefs.edit().putString("name",value.take(18)).apply() }
    fun avatar(value:Int) {
        if(value !in 0 until AVATAR_COUNT)return
        update { it.copy(avatar=value) };prefs.edit().putInt("avatar",value).apply()
    }
    fun endpoint(value:String) { update { it.copy(endpoint=value.trim()) };prefs.edit().putString("endpoint",value.trim()).apply() }
    fun code(value:String) = update { it.copy(joinCode=value.filter(Char::isDigit).take(6)) }
    fun select(card:Int) { selectionJob?.cancel();update { it.copy(selected=if(card in it.selected)it.selected-card else it.selected+card,noLegalMove=false) } }
    fun clearSelection() { selectionJob?.cancel();update { it.copy(selected=emptySet(),noLegalMove=false) } }
    fun startLocal() { localFrames.clear(); val g=Engine.newGame();page("local");setLocal(g) }
    private fun setLocal(g:Game) {
        if(localFrames.lastOrNull()?.revision!=g.revision)localFrames.add(FrameView(g.hands[0],g.table,g.turn,g.hands.map { it.size },g.revision))
        prefs.edit().putString("local",gson.toJson(g)).putString("frames",gson.toJson(localFrames)).apply()
        update { it.copy(local=g,selected=emptySet(),noLegalMove=false) }
        if(g.winner>=0) finish(Record(g.id,"offline",if(g.winner==0)"勝" else "負",System.currentTimeMillis(),g.events,localFrames.toList(),listOf(ui.value.name,"電腦 2","電腦 3","電腦 4"),0))
    }
    private fun capture(frame:FrameView) { if(frames.lastOrNull()?.revision!=frame.revision)frames.add(frame) }
    private fun finish(record:Record) {
        if(ui.value.records.any { it.id==record.id })return
        val list=(listOf(record)+ui.value.records).take(40)
        update { it.copy(records=list) };prefs.edit().putString("records",gson.toJson(list)).apply()
    }
    fun deleteRecords() { update { it.copy(records=emptyList()) };prefs.edit().remove("records").apply() }
    fun play() {
        val s=ui.value
        if(s.page=="local") {
            val g=s.local?:return
            try { setLocal(Engine.play(g,0,s.selected.toList())) } catch(_:IllegalArgumentException){message("無法出牌：請檢查牌型、大小與梅花 3 首出規則。")}
        } else s.online?.let { snap -> send(Command("PLAY",cards=s.selected.toList(),revision=snap.revision,turnId=snap.revision,gameId=snap.gameId,actionId=UUID.randomUUID().toString())) }
    }
    fun pass() {
        if(ui.value.page=="local") {
            try { ui.value.local?.let { setLocal(Engine.pass(it,0)) } } catch(_:IllegalArgumentException){message("重新領牌或首出時不能 Pass。")}
        } else ui.value.online?.let { send(Command("PASS",revision=it.revision,turnId=it.revision,gameId=it.gameId,actionId=UUID.randomUUID().toString())) }
    }
    private fun currentSelectionTurn(s:Ui):SelectionTurn? {
        if(s.page=="local")s.local?.let { g ->
            if(g.winner<0 && g.turn==0)return SelectionTurn("local",g.id,g.revision,Decision(g.hands[0],g.table,g.opening,0 in g.passed))
        }
        if(s.page=="lobby" && s.connected)s.online?.let { r ->
            if(r.gameId.isNotEmpty() && r.winner<0 && !r.aborted && r.turn==r.you && r.myTurnControl)
                return SelectionTurn("online",r.gameId,r.revision,Decision(r.hand,r.table,r.opening,r.you in r.passed))
        }
        return null
    }
    fun prepareSelection() {
        val turn=currentSelectionTurn(ui.value)
        if(turn==selectionTurn)return
        selectionTurn=turn
        selectionJob?.cancel()
        update { it.copy(selected=emptySet(),noLegalMove=false) }
        if(turn==null)return
        selectionJob=viewModelScope.launch {
            val move=withContext(Dispatchers.Default) { Engine.choose(turn.decision) }
            if(selectionTurn==turn && currentSelectionTurn(ui.value)==turn)
                update { it.copy(selected=move.toSet(),noLegalMove=move.isEmpty()) }
        }
    }

    fun connect() {
        page("lobby")
        if(network?.isActive==true) {
            if(ui.value.online!=null)send(Command("BACK"))
            return
        }
        val url=ui.value.endpoint
        val valid=url.startsWith("wss://") || (BuildConfig.DEBUG && listOf("ws://127.0.0.1:","ws://localhost:","ws://10.0.2.2:","ws://${BuildConfig.TEST_HOST}:").any(url::startsWith))
        if(!valid) { message("請在設定填入安全的對戰服務網址（wss://）。");return }
        network=viewModelScope.launch {
            var attempt=0
            while(isActive) {
                update { it.copy(connection=if(attempt==0)"連線中…" else "重新連線中…",connected=false) }
                try {
                    http.webSocket(urlString=url,request={header("Authorization","Bearer $token")}) {
                        session=this
                        update { it.copy(connected=true,connection="連線正常") }; attempt=0
                        for(frame in incoming)if(frame is Frame.Text) {
                            val reply=decode<Reply>(frame.readText(),Reply::class.java)?:continue
                            receive(reply)
                        }
                    }
                } catch(e:CancellationException){throw e} catch(_:Exception){update { it.copy(connection="暫時無法連線，正在重試",connected=false) }}
                finally { session=null;update { it.copy(connected=false) } }
                delay(minOf(8000L,1000L shl minOf(attempt++,3)))
            }
        }
    }
    private fun receive(reply:Reply) {
        if(reply.type=="rooms") {
            prefs.edit().putBoolean("onlinePending",false).apply()
            update { it.copy(rooms=reply.rooms,online=null,onlineHint=false,selected=if(it.page=="lobby")emptySet() else it.selected) };return
        }
        val snap=reply.snapshot
        if(snap!=null) {
            prefs.edit().putBoolean("onlinePending",true).apply()
            val old=ui.value.online
            if(old?.gameId==snap.gameId && old.revision>snap.revision)return
            if(snap.gameId.isNotEmpty()) {
                if(frameGame!=snap.gameId) { frames.clear();frameGame=snap.gameId
                    val saved=decode<List<FrameView>>(prefs.getString("onlineFrames",null),object:TypeToken<List<FrameView>>(){}.type)
                    if(prefs.getString("onlineGame","")==snap.gameId && saved!=null)frames.addAll(saved)
                }
                capture(FrameView(snap.hand,snap.table,snap.turn,snap.seats.map { it.count },snap.revision))
                prefs.edit().putString("onlineGame",snap.gameId).putString("onlineFrames",gson.toJson(frames)).apply()
                if(snap.winner>=0 || snap.aborted) finish(Record(snap.gameId,snap.roundMode,
                    if(snap.aborted)"中止" else if(snap.winner==snap.you)"勝" else "負",System.currentTimeMillis(),snap.events,frames.toList(),snap.seats.map { it.name },snap.you))
            }
            update { it.copy(online=snap,onlineHint=true,serverOffset=if(snap.serverNow>0)snap.serverNow-System.currentTimeMillis() else it.serverOffset,
                selected=if(it.page!="lobby" || (old?.revision==snap.revision && old.gameId==snap.gameId))it.selected else emptySet()) }
        }
        if(reply.message.isNotEmpty())message(reply.message)
    }
    fun send(c:Command) {
        val ws=session
        if(ws==null || !ui.value.connected) { message("尚未連線，請稍後或重試。");return }
        viewModelScope.launch {
            try { ws.send(Frame.Text(gson.toJson(c))) }
            catch(e:CancellationException){throw e}
            catch(_:Exception){message("傳送未確認，正在重新同步。");try{ws.close()}catch(_:Exception){} }
        }
    }
    fun create(publicRoom:Boolean) = send(Command("CREATE",name=ui.value.name,publicRoom=publicRoom,avatar=ui.value.avatar))
    fun join(id:String=ui.value.joinCode) = send(Command("JOIN",roomId=id,name=ui.value.name,avatar=ui.value.avatar))
    fun leave() { send(Command("LEAVE"));clearSelection() }
    fun onlineHome() { send(Command("AWAY"));page("home") }
    fun lifecycle(foreground:Boolean) {
        active=foreground
        if(ui.value.online!=null)send(Command(if(foreground)"BACK" else "AWAY"))
    }
    fun reconnect() {
        viewModelScope.launch {
            val previous=network
            previous?.cancelAndJoin()
            if(network===previous) { network=null;connect() }
        }
    }

    fun readImage(uri:Uri) {
        update { it.copy(imageLoading=true) }
        viewModelScope.launch {
            try {
                val image=withContext(Dispatchers.IO) {
                    val resolver=getApplication<Application>().contentResolver
                    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,opts) }
                    require(opts.outWidth>0 && opts.outHeight>0)
                    var sample=1
                    while(maxOf(opts.outWidth,opts.outHeight)/sample>1600)sample*=2
                    val bitmap=resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample }) }?:error("image")
                    val orientation=resolver.openInputStream(uri).use { stream ->
                        if(stream==null)1 else ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)
                    }
                    val transform=Matrix().apply {
                        when(orientation){
                            2->setScale(-1f,1f);3->setRotate(180f);4->setScale(1f,-1f)
                            5->{setRotate(90f);postScale(-1f,1f)};6->setRotate(90f)
                            7->{setRotate(-90f);postScale(-1f,1f)};8->setRotate(-90f)
                        }
                    }
                    if(orientation==1)bitmap else Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,transform,true)
                }
                update { it.copy(pendingImage=image) }
            } catch(e:CancellationException){throw e} catch(_:Exception){message("無法讀取圖片，原牌背已保留。")}
            finally { update { it.copy(imageLoading=false) } }
        }
    }
    fun cancelImage() = update { it.copy(pendingImage=null) }
    fun saveImage(x:Float,y:Float,zoom:Float) {
        if(ui.value.imageLoading)return
        val bmp=ui.value.pendingImage?:return
        update { it.copy(imageLoading=true) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val ratio=0.68f
                    var w=bmp.width.toFloat();var h=w/ratio
                    if(h>bmp.height){h=bmp.height.toFloat();w=h*ratio}
                    w/=zoom;h/=zoom
                    val left=((bmp.width-w)*x).toInt().coerceIn(0,bmp.width-w.toInt())
                    val top=((bmp.height-h)*y).toInt().coerceIn(0,bmp.height-h.toInt())
                    val crop=Bitmap.createBitmap(bmp,left,top,w.toInt().coerceAtLeast(1),h.toInt().coerceAtLeast(1))
                    val scaled=Bitmap.createScaledBitmap(crop,340,500,true)
                    val temp=File(backFile.parentFile,"card-back.tmp")
                    temp.outputStream().use { check(scaled.compress(Bitmap.CompressFormat.JPEG,90,it)) }
                    check(temp.renameTo(backFile))
                }
                update { it.copy(pendingImage=null,backVersion=it.backVersion+1,message="牌背已套用，只在本機顯示。") }
            } catch(e:CancellationException){throw e} catch(_:Exception){message("儲存失敗，請重試。")}
            finally { update { it.copy(imageLoading=false) } }
        }
    }
    fun resetImage() { backFile.delete();update { it.copy(backVersion=it.backVersion+1) } }
    fun practice(index:Int) { update { it.copy(practice=index,selected=emptySet(),practiceFeedback="") } }
    fun checkPractice() {
        val lesson=lessons[ui.value.practice]
        val selected=ui.value.selected.toList()
        val correct=if(lesson.pass)selected.isEmpty() else Engine.legal(lesson.decision,selected) && Engine.combo(selected)?.kind==lesson.kind
        update { it.copy(practiceFeedback=if(correct)"答對了！${lesson.explanation}" else "再試一次：${lesson.explanation}") }
    }
    override fun onCleared() { network?.cancel();http.close();super.onCleared() }
}

data class Lesson(val title:String,val decision:Decision,val kind:Kind?,val explanation:String,val pass:Boolean=false)
val lessons=listOf(
    Lesson("單張：梅花 3 首出",Decision(listOf(0,5,10),emptyList(),true),Kind.SINGLE,"第一手必須包含梅花 3。"),
    Lesson("對子：同點兩張",Decision(listOf(8,9,16,21),listOf(4,5),false),Kind.PAIR,"選出一對 5，壓過一對 4。"),
    Lesson("普通順子",Decision(listOf(0,5,10,15,16,24),emptyList(),false),Kind.STRAIGHT,"選 3、4、5、6、7，共五張。"),
    Lesson("葫蘆",Decision(listOf(4,5,6,8,9,20),emptyList(),false),Kind.FULL_HOUSE,"三張相同點數加一對。"),
    Lesson("鐵支",Decision(listOf(0,1,2,3,20,25),listOf(51),false),Kind.QUADS,"四張同點加任意一張，可以壓單張。"),
    Lesson("同花順",Decision(listOf(0,4,8,12,16,25),emptyList(),false),Kind.STRAIGHT_FLUSH,"五張連號，且花色相同。"),
    Lesson("Pass",Decision(listOf(0,4),listOf(51),false),null,"沒有能壓過黑桃 2 的牌，選擇 Pass；本輪暫時不能再出。",true)
)
