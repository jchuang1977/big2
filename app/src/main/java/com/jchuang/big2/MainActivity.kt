package com.jchuang.big2

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jchuang.big2.core.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green=Color(0xFF123F35)
private val Dark=Color(0xFF092B25)
private val Gold=Color(0xFFE7C98C)
private val Cream=Color(0xFFFFF7E6)

class MainActivity:ComponentActivity() {
    private lateinit var model:AppModel
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        model=ViewModelProvider(this)[AppModel::class.java]
        intent?.data?.getQueryParameter("room")?.let { model.code(it);model.connect() }
        setContent {
            val state by model.ui.collectAsStateWithLifecycle()
            val table=state.page=="local" || (state.page=="lobby" && state.online?.gameId?.isNotEmpty()==true)
            LaunchedEffect(table) {
                requestedOrientation=if(table)ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                if(table)window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            TeaMotionHost(this) { TeaTheme {
                Surface(Modifier.fillMaxSize(),color=Dark) { Box { TeaBackdrop(table);BigTwoApp(state,model) } }
            }
            }
        }
    }
    override fun onStart(){super.onStart();if(::model.isInitialized)model.lifecycle(true)}
    override fun onStop(){if(::model.isInitialized)model.lifecycle(false);super.onStop()}
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);intent.data?.getQueryParameter("room")?.let { model.code(it);model.connect() }}
}

@Composable private fun BigTwoApp(s:Ui,m:AppModel) {
    val activity=LocalActivity.current
    var rules by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    val online=s.page=="lobby" && s.online!=null
    BackHandler {
        when {
            rules->rules=false
            leave->leave=false
            online->leave=true
            s.page!="home"->m.page("home")
            else->activity?.finish()
        }
    }
    val tea=LocalTea.current
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).background(Brush.verticalGradient(
        if(tea.classic)listOf(Green,Dark)else listOf(Dark.copy(alpha=.36f),Dark.copy(alpha=.78f))))) {
        when(s.page) {
            "home"->Home(s,m,{rules=true})
            "local"->s.local?.let { g ->
                Table(s,m,Snapshot("",false,0,0,listOf(SeatView(s.name,false,true,true,g.hands[0].size,avatar=s.avatar))+(1..3).map { SeatView("電腦 ${it+1}",true,true,true,g.hands[it].size) },
                    gameId=g.id,revision=g.revision,turn=g.turn,table=g.table,hand=g.hands[0],passed=g.passed,opening=g.opening,winner=g.winner,events=g.events),false,{m.page("home")},{rules=true})
            }
            "lobby"-> {
                val snap=s.online
                if(snap==null)Lobby(s,m,{m.page("home")})
                else if(snap.gameId.isEmpty())Waiting(s,snap,m,{leave=true},{rules=true})
                else Table(s,m,snap,true,{leave=true},{rules=true})
            }
            "back"->BackSettings(s,m,{m.page("home")})
            "practice"->Practice(s,m,{m.page("home")})
            "records"->Records(s,m,{m.page("home")})
            "settings"->Settings(s,m,{m.page("home")})
        }
    }
    if(s.message.isNotEmpty())AlertDialog(onDismissRequest=m::clearMessage,title={Text("提示")},text={Text(s.message)},confirmButton={TextButton(onClick=m::clearMessage){Text("知道了")}})
    if(rules)AlertDialog(onDismissRequest={rules=false},title={Text("本桌規則")},text={Column(Modifier.verticalScroll(rememberScrollState())){Text(ruleText)}},confirmButton={TextButton(onClick={rules=false}){Text("關閉")}})
    if(leave)AlertDialog(onDismissRequest={leave=false},title={Text("離開對局？")},text={Text("回首頁會保留席位，稍後可重返；放棄本局則由 AI 接手，直到結束。")},
        confirmButton={TextButton(onClick={leave=false;m.leave()}){Text("放棄並離房")}},
        dismissButton={Row{TextButton(onClick={leave=false;m.onlineHome()}){Text("保留席位回首頁")};TextButton(onClick={leave=false}){Text("取消")}}})
}

@Composable private fun Header(title:String,back:()->Unit,extra:(@Composable RowScope.()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).background(Dark.copy(alpha=.92f)).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
        TextButton(onClick=back){Text("返回")}
        Text(title,Modifier.weight(1f),fontWeight=FontWeight.Bold,color=Cream)
        extra?.invoke(this)
    }
}
@Composable private fun Home(s:Ui,m:AppModel,rules:()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Spacer(Modifier.height(if(LocalTea.current.classic)28.dp else 8.dp))
        Text("青 桌",fontSize=16.sp,color=Gold,letterSpacing=8.sp)
        Text("大老二",fontSize=48.sp,fontWeight=FontWeight.Black,color=Cream)
        Text("一桌四席，好牌慢慢打。",Modifier.padding(top=8.dp,bottom=24.dp),color=Color(0xFFB6CCC1))
        TeaHero()
        Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){listOf(0,5,10,15,16).forEach { PlayingCard(it,false,{}) }}
        Spacer(Modifier.height(24.dp))
        TeaButton(onClick={TeaSession.expectDeal=true;m.startLocal()},modifier=Modifier.fillMaxWidth().height(56.dp)){Text("單機對戰",fontSize=18.sp)}
        if(s.local?.winner==-1)TeaOutlinedButton(onClick={m.page("local")},modifier=Modifier.fillMaxWidth()){Text("繼續單機對局")}
        TeaButton(onClick=m::connect,modifier=Modifier.fillMaxWidth().height(56.dp).padding(top=6.dp)){Text(if(s.online!=null || s.onlineHint)"重返線上房間" else "線上真人對戰",fontSize=18.sp)}
        TeaOutlinedButton(onClick={m.page("practice")},modifier=Modifier.fillMaxWidth().height(52.dp).padding(top=6.dp)){Text("新手練習")}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){TextButton(onClick={m.page("back")}){Text("我的牌背")};TextButton(onClick={m.page("records")}){Text("戰績回顧")}}
        Row{TextButton(onClick=rules){Text("遊戲規則")};TextButton(onClick={m.page("settings")}){Text("設定")}}
        Text("四人休閒玩法 · 不計籌碼與倍率",fontSize=12.sp,color=Color(0xFFABC0B6))
    }
}

@Composable private fun Lobby(s:Ui,m:AppModel,back:()->Unit) {
    Header("線上大廳",back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(s.connection,color=Gold)
        if(!s.connected)TeaOutlinedButton(onClick=m::reconnect){Text("重試連線")}
        OutlinedTextField(s.name,m::name,label={Text("暱稱")},singleLine=true,modifier=Modifier.fillMaxWidth())
        AvatarChoice(s.avatar,m::avatar)
        Text("建立新桌",fontSize=22.sp,fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){TeaButton(onClick={m.create(true)},enabled=s.connected){Text("建立公開房")};TeaOutlinedButton(onClick={m.create(false)},enabled=s.connected){Text("建立私人房")}}
        Text("加入朋友的牌桌",fontSize=20.sp)
        OutlinedTextField(s.joinCode,m::code,label={Text("六碼房號")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
        TeaButton(onClick={m.join()},enabled=s.connected && s.joinCode.length==6){Text("加入私人房")}
        HorizontalDivider()
        Row(verticalAlignment=Alignment.CenterVertically){Text("公開缺人房",Modifier.weight(1f),fontSize=20.sp);TextButton(onClick={m.send(Command("LIST"))}){Text("重新整理")}}
        if(s.rooms.isEmpty())Text("目前沒有開放房間，建立一桌或稍後重試。",color=Color(0xFFBCD1C5))
        s.rooms.forEach { r -> TeaPanel(Modifier.fillMaxWidth()) { Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("${r.host} 的牌桌");Text("${r.humans} 真人 · ${r.ai} AI · ${r.seats}/4 席",fontSize=12.sp)};TeaButton(onClick={m.join(r.id)},enabled=s.connected){Text("參戰")}} } }
    }
}

@Composable private fun Waiting(s:Ui,r:Snapshot,m:AppModel,back:()->Unit,rules:()->Unit) {
    val context=LocalContext.current
    Header(if(r.publicRoom)"公開休閒房" else "私人好友房",back){TextButton(onClick=rules){Text("房規")}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(s.connection,color=Gold)
        if(!r.publicRoom){Text("房號 ${r.roomId}",fontSize=28.sp,fontWeight=FontWeight.Bold);TeaOutlinedButton(onClick={context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,"一起玩大老二！房號 ${r.roomId}\nbig2://join?room=${r.roomId}")},"邀請朋友"))}){Text("分享邀請")}}
        r.seats.forEachIndexed { i,seat -> TeaPanel(Modifier.fillMaxWidth()){Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Text("${i+1}",Modifier.width(32.dp),color=Gold,fontSize=24.sp);if(seat.name!="等待加入"){PlayerAvatar(if(seat.ai)r.seats.take(i).count { it.ai } else seat.avatar);Spacer(Modifier.width(12.dp))};Column(Modifier.weight(1f)){Text(seat.name+(if(i==r.you)"（您）" else ""));Text(if(seat.ai)"AI 補位" else if(seat.ready)"已準備" else if(seat.online)"等待準備" else "等待加入／暫離",fontSize=12.sp)}}} }
        Text("房規：青桌四人休閒版\nAI 席位會清楚標示；配置變更後，每位真人都需重新同意並準備。",fontSize=12.sp)
        if(r.host==r.you)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){TeaOutlinedButton(onClick={m.send(Command("BOTS"))},enabled=s.connected){Text("以 AI 補齊")};TextButton(onClick={m.send(Command("REMOVE_BOTS"))},enabled=s.connected){Text("移除 AI")}}
        TeaButton(onClick={TeaSession.expectDeal=true;m.send(Command("READY"))},enabled=s.connected && !r.seats[r.you].ready,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("同意房規與 AI 配置並準備")}
        Text("四席到齊且所有真人準備後，自動發牌。",fontSize=12.sp,color=Color(0xFFB9CDBF))
    }
}

@Composable private fun Table(s:Ui,m:AppModel,r:Snapshot,online:Boolean,back:()->Unit,rules:()->Unit) {
    var grid by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(false) }
    var motionOptions by remember { mutableStateOf(false) }
    val classic=LocalTea.current.classic
    val motion=rememberTableMotion(r)
    val sound=LocalTeaSfx.current
    val soundEnabled=LocalTea.current.soundEnabled
    LaunchedEffect(motion.soundSequence){if(motion.soundSequence>0)sound.play(motion.soundCue,soundEnabled)}
    val done=r.winner>=0 || r.aborted
    val myTurn=r.turn==r.you && !done && (!online || (s.connected && r.myTurnControl))
    LaunchedEffect(r.gameId,r.revision,myTurn){m.prepareSelection()}
    Column(if(classic)Modifier.fillMaxSize().paint(painterResource(R.drawable.jade_table_v2),sizeToIntrinsics=false,contentScale=ContentScale.Crop)else Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(44.dp).background(Dark.copy(alpha=.9f)).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick=back){Text("離開")}
            Text(if(r.aborted)"系統中止 · 不計勝負" else if(r.winner>=0)"${r.seats[r.winner].name} 勝出" else if(myTurn && s.noLegalMove)"沒有可壓過的牌，可 Pass" else if(myTurn)"輪到您出牌" else "${r.seats[r.turn].name} 思考中",Modifier.weight(1f),color=Gold,fontWeight=FontWeight.Bold)
            if(online && !done)TeaCountdown(r.deadline,s.serverOffset,s.connection)
            TextButton(onClick={motionOptions=true}){Text("動態")};TextButton(onClick={last=true}){Text("紀錄")};TextButton(onClick=rules){Text("規則")}
        }
        if(!classic)TeaOpponents(r,motion){BackCard(m,s.backVersion,it)}
        else Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            listOf((r.you+1)%4,(r.you+2)%4,(r.you+3)%4).forEach { seat ->
                val p=r.seats[seat]
                Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if(seat==r.turn&&!done)Color(0xFF3F6850)else Color(0xFF17483B)).padding(6.dp),verticalAlignment=Alignment.CenterVertically){
                    PlayerAvatar(if(p.ai)r.seats.take(seat).count { it.ai } else p.avatar,seat==r.turn&&!done)
                    Column(Modifier.weight(1f).padding(start=7.dp)){Text(p.name+(if(p.ai)" · AI"else if(p.temporary)" · 代打"else ""),fontSize=11.sp,maxLines=1);Text("${p.count} 張"+(if(seat in r.passed)" · Pass"else ""),fontSize=12.sp,color=Gold)}
                    if(p.count>0)BackCard(m,s.backVersion,Modifier.size(16.dp,24.dp))
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(4.dp),contentAlignment=Alignment.Center) {
            if(done)Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){Column{Text(if(r.aborted)"本局中止"else if(r.winner==r.you)"您贏了！"else "下局再挑戰",fontSize=22.sp,color=Gold,fontWeight=FontWeight.Bold);Text("只記勝負 · 不計籌碼",fontSize=12.sp)};Spacer(Modifier.width(16.dp));TeaButton(onClick={TeaSession.expectDeal=true;if(online)m.send(Command("REMATCH"))else m.startLocal()},modifier=Modifier.heightIn(min=48.dp)){Text("再玩一局")};TextButton(onClick={m.page("records")},modifier=Modifier.heightIn(min=48.dp)){Text("回顧本局")}}
            else if(r.table.isEmpty())Text(if(r.opening)"首出須包含梅花 3"else "重新領牌 · 可選任意合法牌型",color=Color(0xFFBED0B6))
            else Column(horizontalAlignment=Alignment.CenterHorizontally){Text(Engine.combo(r.table)?.kind?.title?:"",fontSize=11.sp,lineHeight=13.sp,color=Gold);Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){r.table.forEach { PlayingCard(it,false,{},small=true) }}}
            if(!classic)TeaCardFlight(r,motion)
        }
        Row(Modifier.fillMaxWidth().height(84.dp).horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.Bottom) {
            r.hand.forEach { c -> Box(Modifier.padding(bottom=if(c in s.selected)10.dp else 0.dp)){PlayingCard(c,c in s.selected,{if(myTurn)m.select(c)})} }
        }
        Row(Modifier.fillMaxWidth().heightIn(min=50.dp).background(Dark.copy(alpha=.9f)).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            PlayerAvatar(r.seats[r.you].avatar,myTurn,28.dp)
            Text("您 ${r.hand.size} 張",fontSize=12.sp,color=Gold)
            TextButton(onClick={grid=true},enabled=!done){Text("展開牌")}
            TextButton(onClick={teaInput(m::clearSelection)},enabled=s.selected.isNotEmpty()){Text("取消")}
            Spacer(Modifier.weight(1f))
            TeaOutlinedButton(onClick=m::pass,enabled=myTurn && r.table.isNotEmpty() && !r.opening){Text("Pass")}
            TeaButton(onClick=m::play,enabled=myTurn && s.selected.isNotEmpty()){Text("出牌")}
        }
    }
    if(grid)AlertDialog(onDismissRequest={grid=false},title={Text("手牌多選")},text={Column(Modifier.verticalScroll(rememberScrollState())){r.hand.chunked(4).forEach { row ->Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){row.forEach { c -> PlayingCard(c,c in s.selected,{if(myTurn)m.select(c)},large=true) }}}}},confirmButton={TextButton(onClick={grid=false}){Text("完成選牌")}})
    if(motionOptions)AlertDialog(onDismissRequest={motionOptions=false},title={Text("畫面動態")},text={Column(Modifier.verticalScroll(rememberScrollState())){TeaMotionSettings()}},confirmButton={TextButton(onClick={motionOptions=false}){Text("關閉")}})
    if(last)AlertDialog(onDismissRequest={last=false},title={Text("公開出牌紀錄")},text={Column(Modifier.verticalScroll(rememberScrollState())){r.events.takeLast(25).forEach { e ->Text("${r.seats[e.seat].name}：${e.text} ${e.cards.joinToString(" ",transform=Cards::label)}",fontSize=13.sp,modifier=Modifier.padding(vertical=3.dp))}}},confirmButton={TextButton(onClick={last=false}){Text("關閉")}})
}

@Composable private fun PlayerAvatar(index:Int,active:Boolean=false,size:Dp=40.dp) {
    val image=if(!LocalTea.current.classic)teaPortraitResource(index)else when(index){0->R.drawable.ai_avatar_1;1->R.drawable.ai_avatar_2;2->R.drawable.ai_avatar_3;3->R.drawable.player_avatar_4;4->R.drawable.player_avatar_5;5->R.drawable.player_avatar_6;6->R.drawable.player_avatar_7;7->R.drawable.player_avatar_8;8->R.drawable.player_avatar_9;else->R.drawable.ai_avatar_1}
    Image(painterResource(image),contentDescription=null,contentScale=ContentScale.Crop,
        modifier=Modifier.size(size).clip(CircleShape).border(if(active)2.dp else 1.dp,if(active)Gold else Color(0xFF7D9C89),CircleShape))
}

@Composable private fun AvatarChoice(selected:Int,choose:(Int)->Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        PlayerAvatar(selected,size=56.dp)
        Column { Text("我的頭像 · 牌友 ${selected+1}",color=Gold);Text("入房時分享給同桌玩家",fontSize=12.sp) }
        TextButton(onClick={open=true}){Text("選擇頭像")}
    }
    if(open)AlertDialog(onDismissRequest={open=false},title={Text("選擇我的頭像")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("虛構人物肖像 · 選擇後自動儲存",fontSize=12.sp)
            (0 until AVATAR_COUNT).toList().chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    row.forEach { id ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if(id==selected)Green else Dark)
                            .clickable{choose(id);open=false}.semantics{contentDescription="選擇頭像 ${id+1}";this.selected=id==selected}.padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            PlayerAvatar(id,id==selected,64.dp);Text("牌友 ${id+1}",fontSize=12.sp)
                        }
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick={open=false}){Text("關閉")}})
}

@Composable private fun PlayingCard(card:Int,selected:Boolean,onClick:()->Unit,small:Boolean=false,large:Boolean=false) {
    val width=if(small)36.dp else if(large)60.dp else 48.dp
    val height=if(small)51.dp else if(large)80.dp else 68.dp
    val red=Cards.suit(card) in 1..2
    Column(Modifier.size(width,height).clip(RoundedCornerShape(5.dp)).background(Cream)
        .border(if(selected)3.dp else 1.dp,if(selected)Gold else Color(0xFFCDD4C8),RoundedCornerShape(5.dp))
        .clickable{teaInput(onClick)}.semantics{contentDescription="選牌 ${Cards.label(card)}";this.selected=selected}.padding(horizontal=5.dp,vertical=3.dp),verticalArrangement=Arrangement.SpaceBetween) {
        Text(Cards.label(card).dropLast(1),fontSize=if(small)15.sp else 18.sp,lineHeight=if(small)17.sp else 20.sp,fontWeight=FontWeight.Bold,color=if(red)Color(0xFFAC2E35)else Dark)
        Text(Cards.label(card).takeLast(1)+"\uFE0E",fontSize=if(small)20.sp else 25.sp,lineHeight=if(small)21.sp else 26.sp,color=if(red)Color(0xFFAC2E35)else Dark,modifier=Modifier.align(Alignment.End))
    }
}
@Composable private fun BackCard(m:AppModel,version:Int,modifier:Modifier) {
    val bitmap=remember(version){if(m.backFile.exists())BitmapFactory.decodeFile(m.backFile.path)?.asImageBitmap()else null}
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(Green).border(1.dp,Gold,RoundedCornerShape(4.dp)),contentAlignment=Alignment.Center){
        if(bitmap!=null)Image(bitmap,"我的牌背",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else Image(painterResource(if(LocalTea.current.classic)R.drawable.jade_card_back_v2 else R.drawable.hd_back),"翡翠金紋牌背",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    }
}

@Composable private fun BackSettings(s:Ui,m:AppModel,back:()->Unit) {
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){it?.let(m::readImage)}
    var x by remember(s.pendingImage){mutableFloatStateOf(.5f)};var y by remember(s.pendingImage){mutableFloatStateOf(.5f)};var zoom by remember(s.pendingImage){mutableFloatStateOf(1f)}
    Header("我的牌背",back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("圖片留在本機，不會傳給同桌玩家。",color=Gold)
        BackCard(m,s.backVersion,Modifier.size(102.dp,150.dp))
        TeaButton(onClick={picker.launch(arrayOf("image/*"))},enabled=!s.imageLoading){Text(if(s.imageLoading)"讀取中…"else "選擇圖片")}
        TeaOutlinedButton(onClick=m::resetImage,enabled=!s.imageLoading){Text("還原預設牌背")}
        s.pendingImage?.let { image ->
            Text("裁切預覽",fontSize=20.sp)
            val crop=remember(image,x,y,zoom){
                var w=image.width.toFloat();var h=w/.68f
                if(h>image.height){h=image.height.toFloat();w=h*.68f};w/=zoom;h/=zoom
                android.graphics.Bitmap.createBitmap(image,((image.width-w)*x).toInt().coerceAtLeast(0),((image.height-h)*y).toInt().coerceAtLeast(0),w.toInt().coerceAtLeast(1),h.toInt().coerceAtLeast(1)).asImageBitmap()
            }
            Image(crop,"裁切後的牌背",Modifier.size(136.dp,200.dp),contentScale=ContentScale.Crop)
            Text("水平位置");Slider(x,{x=it});Text("垂直位置");Slider(y,{y=it});Text("放大");Slider(zoom,{zoom=it},valueRange=1f..3f)
            Row{TeaButton(onClick={m.saveImage(x,y,zoom)},enabled=!s.imageLoading){Text(if(s.imageLoading)"儲存中…"else "套用牌背")};TextButton(onClick=m::cancelImage,enabled=!s.imageLoading){Text("取消裁切")}}
        }
    }
}

@Composable private fun Practice(s:Ui,m:AppModel,back:()->Unit) {
    val lesson=lessons[s.practice]
    Header("新手練習 ${s.practice+1}/${lessons.size}",back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Text(lesson.title,fontSize=24.sp,color=Gold)
        Text("練習不限時。選牌後按檢查；Pass 練習不需選牌。")
        Text("桌面：${lesson.decision.table.joinToString(" ",transform=Cards::label).ifEmpty { "由您領牌" }}")
        lesson.decision.hand.chunked(4).forEach { row -> Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){row.forEach { c ->PlayingCard(c,c in s.selected,{m.select(c)},large=true)}} }
        TeaButton(onClick=m::checkPractice){Text(if(lesson.pass)"練習 Pass" else "檢查選牌")}
        Text(s.practiceFeedback,color=Gold)
        Text(lesson.explanation)
        Row{TextButton(onClick={m.practice((s.practice-1).coerceAtLeast(0))}){Text("上一題")};TeaButton(onClick={m.practice((s.practice+1)%lessons.size)}){Text("下一題")}}
    }
}

@Composable private fun Records(s:Ui,m:AppModel,back:()->Unit) {
    var detail by remember{mutableStateOf<Record?>(null)}
    var frame by remember(detail){mutableIntStateOf(0)}
    var deleting by remember{mutableStateOf(false)}
    Header("戰績回顧",back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("${s.records.count { it.result=="勝" }} 勝 · ${s.records.count { it.result=="負" }} 負 · ${s.records.count { it.result=="中止" }} 中止",fontSize=24.sp,color=Gold)
        Text("僅保留本機最近 40 局；回顧不揭露對手暗牌。",fontSize=12.sp)
        for(mode in listOf("offline","online_human","online_ai")){val records=s.records.filter{it.mode==mode};Text("${modeTitle(mode)}：${records.count { it.result=="勝" }} 勝／${records.count { it.result=="負" }} 負",fontSize=14.sp)}
        if(s.records.isEmpty())Text("完成一局後，戰績會出現在這裡。")
        s.records.forEach { r ->TeaPanel(Modifier.fillMaxWidth().clickable { detail=r }){Column(Modifier.padding(14.dp)){Text("${r.result} · ${modeTitle(r.mode)}",color=Gold);Text(SimpleDateFormat("MM/dd HH:mm",Locale.TAIWAN).format(Date(r.at)),fontSize=12.sp);Text("${r.events.size} 筆公開事件 · 點擊回顧",fontSize=12.sp)}} }
        if(s.records.isNotEmpty())TextButton(onClick={deleting=true}){Text("刪除全部本機紀錄")}
    }
    detail?.let { r ->AlertDialog(onDismissRequest={detail=null},title={Text("${r.result} · ${modeTitle(r.mode)}")},text={Column(Modifier.verticalScroll(rememberScrollState())){
        if(r.frames.isNotEmpty()){val f=r.frames[frame.coerceIn(r.frames.indices)];Text("已觀測步數 ${f.revision} · 第 ${frame+1}/${r.frames.size} 個畫面");Text("當時本人手牌：${f.hand.joinToString(" ",transform=Cards::label)}");Text("桌面：${f.table.joinToString(" ",transform=Cards::label)}");Text("各席剩牌：${f.counts.joinToString()}");Row{TextButton(onClick={frame=(frame-1).coerceAtLeast(0)}){Text("前一步")};TextButton(onClick={frame=(frame+1).coerceAtMost(r.frames.lastIndex)}){Text("後一步")}}}
        HorizontalDivider();r.events.forEach { e ->Text("${r.names.getOrElse(e.seat){"玩家"}}：${e.text} ${e.cards.joinToString(" ",transform=Cards::label)}",fontSize=12.sp,modifier=Modifier.padding(vertical=3.dp))}
    }},confirmButton={TextButton(onClick={detail=null}){Text("關閉")}}) }
    if(deleting)AlertDialog(onDismissRequest={deleting=false},title={Text("刪除全部紀錄？")},text={Text("此動作只刪除本機回顧與戰績。")},confirmButton={TextButton(onClick={m.deleteRecords();deleting=false}){Text("刪除")}},dismissButton={TextButton(onClick={deleting=false}){Text("取消")}})
}
private fun modeTitle(mode:String)=when(mode){"offline"->"單機";"online_human"->"全真人線上";else->"含 AI 線上"}

@Composable private fun Settings(s:Ui,m:AppModel,back:()->Unit) {
    Header("設定",back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        TeaMotionSettings()
        OutlinedTextField(s.name,m::name,label={Text("暱稱")},singleLine=true,modifier=Modifier.fillMaxWidth())
        Text("對戰服務",fontSize=22.sp,color=Gold)
        OutlinedTextField(s.endpoint,m::endpoint,label={Text("對戰服務網址")},singleLine=true,modifier=Modifier.fillMaxWidth())
        Text(if(BuildConfig.DEBUG)"測試版：連接指定測試主機。對外服務請使用 wss:// 安全網址。"else "請填入管理者提供的 wss:// 網址。",fontSize=13.sp)
        TeaButton(onClick=m::reconnect){Text("儲存並連線")}
        Text("版本 ${BuildConfig.VERSION_NAME} · Android 8.0 以上\n訪客身份保存在本機。換手機或重新安裝不會帶回原身份。",fontSize=12.sp)
    }
}

private val ruleText="""
以 Funmily 大老二為基準，含本 App 調整。

四人各 13 張；逆時針輪流。每局梅花 3 首出，第一手必須包含梅花 3。

點數：2 > A > K > Q > J > 10 > … > 3
花色：黑桃 > 紅心 > 方塊 > 梅花

可出單張、對子，以及五張的順子、葫蘆、鐵支、同花順。三張與純同花不成立。

五張大小：同花順 > 鐵支 > 葫蘆 > 普通順子。鐵支、同花順也能壓單張或對子；都要輪到自己才能出。

順子：23456 最大，10JQKA 次大，依序向下，A2345 最小。JQKA2 不合法。A2345 同點看 5 的花色；其他順子同點看最大點數牌花色。

葫蘆比三張的點數，鐵支比四張的點數；對子同點比最大花色。

Pass 後本輪不能再出。其他三席都 Pass 後，最後出牌者重新領牌。首出或重新領牌不能 Pass。

一條龍（13 個不同點數）開局即勝。先出完牌者勝出；不採顧牌、不計倍率、不計籌碼。

線上每手 30 秒，逾時 AI 代打；短暫離線可重返，下個本人回合接手。新手練習不限時。

規則來源：big2.funmily.com/m/big2.html
""".trimIndent()
