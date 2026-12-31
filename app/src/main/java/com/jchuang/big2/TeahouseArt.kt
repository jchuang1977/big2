package com.jchuang.big2

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.jchuang.big2.core.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.sin

internal val TeaGold=Color(0xFFE8C887)
internal val TeaInk=Color(0xFF082C26)
internal val TeaCream=Color(0xFFFFF3D4)
internal val LocalTeaTime=staticCompositionLocalOf<State<Long>>{error("Scene clock missing")}

@Composable internal fun TeaButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit){
    val classic=LocalTea.current.classic
    Button(onClick=onClick,modifier=modifier,enabled=enabled,
        shape=if(classic)RoundedCornerShape(50)else CutCornerShape(6.dp),
        border=if(classic)null else BorderStroke(1.dp,TeaGold.copy(alpha=if(enabled)1f else .3f)),content=content)
}
@Composable internal fun TeaOutlinedButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit){
    OutlinedButton(onClick=onClick,modifier=modifier,enabled=enabled,
        shape=if(LocalTea.current.classic)RoundedCornerShape(50)else CutCornerShape(6.dp),content=content)
}
@Composable internal fun TeaPanel(modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit){
    Card(modifier=modifier,border=if(LocalTea.current.classic)null else BorderStroke(1.dp,TeaGold.copy(alpha=.4f)),content=content)
}

@Composable internal fun rememberTeaTime(tea:TeaSettings):State<Long> {
    val time=remember{mutableLongStateOf(SystemClock.uptimeMillis())}
    val level=tea.level
    LaunchedEffect(level,tea.active){
        if(level<3)while(tea.active){time.longValue=SystemClock.uptimeMillis();delay(when(level){0->33L;1->66L;else->180L})}
    }
    return time
}

@Composable internal fun TeaTheme(content:@Composable ()->Unit){
    val classic=LocalTea.current.classic
    val colors=if(classic)darkColorScheme(primary=TeaGold,onPrimary=TeaInk,background=TeaInk,surface=Color(0xFF123F35),onSurface=TeaCream,secondary=TeaGold)
    else darkColorScheme(primary=TeaGold,onPrimary=TeaInk,background=TeaInk,surface=Color(0xFF173B30),onSurface=TeaCream,
        secondary=Color(0xFFB4D1B6),surfaceVariant=Color(0xFF244A3B),onSurfaceVariant=Color(0xFFD5DEC7),outline=Color(0xFF9D8B60))
    val type=Typography().let { if(classic)it else it.copy(titleLarge=it.titleLarge.copy(fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold),
        headlineSmall=it.headlineSmall.copy(fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold)) }
    val shapes=if(classic)Shapes()else Shapes(CutCornerShape(2.dp),CutCornerShape(4.dp),CutCornerShape(7.dp),CutCornerShape(10.dp),CutCornerShape(14.dp))
    MaterialTheme(colorScheme=colors,typography=type,shapes=shapes,content=content)
}

@Composable internal fun TeaBackdrop(wide:Boolean){
    if(LocalTea.current.classic)return
    Image(painterResource(if(wide)R.drawable.hd_room else R.drawable.hd_foyer),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    if(wide)Canvas(Modifier.fillMaxSize()){
        val top=size.height*.29f
        val area=Size(size.width*1.2f,size.height*1.55f)
        val position=Offset(-size.width*.1f,top)
        drawOval(Color(0xFF50341F),position-Offset(0f,10.dp.toPx()),area)
        drawOval(Brush.verticalGradient(listOf(Color(0xFF28604B),Color(0xFF123F34),Color(0xFF0A3029))),position,area)
        drawOval(TeaGold.copy(alpha=.65f),position,area,style=Stroke(2.dp.toPx()))
        drawOval(Color(0xFF795234),position-Offset(0f,5.dp.toPx()),area,style=Stroke(4.dp.toPx()))
    }
    TeaWeather(wide)
}

@Composable private fun TeaWeather(wide:Boolean){
    val clock=LocalTeaTime.current
    val level=LocalTea.current.level
    if(level>=2)return
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics{}){
        val seconds=clock.value/1000f
        val ceiling=if(wide)size.height*.3f else size.height*.45f
        val particles=if(level==0)34 else 10
        for(i in 0 until particles){
            val x=((i*.173f+seconds*.012f)%1f)*size.width
            val y=((i*.217f+seconds*.8f)%1f)*ceiling
            drawLine(Color(0xFFB1E1DA).copy(alpha=.18f),Offset(x,y),Offset(x-3.dp.toPx(),y+9.dp.toPx()),1.dp.toPx())
        }
        if(level==0){
            val sway=sin(seconds*.24f)*size.width*.025f
            for(anchor in listOf(.34f,.74f)){
                val path=Path().apply{moveTo(size.width*anchor,0f);lineTo(size.width*anchor-size.width*.12f+sway,ceiling*2);lineTo(size.width*anchor+size.width*.12f+sway,ceiling*2);close()}
                drawPath(path,Brush.verticalGradient(listOf(TeaGold.copy(alpha=.065f),Color.Transparent)))
            }
            val mistX=(sin(seconds*.13f)*.2f+.5f)*size.width
            drawOval(Color(0xFFBAD6C7).copy(alpha=.025f),Offset(mistX-size.width*.65f,ceiling*.7f),Size(size.width*1.3f,ceiling*.7f))
        }
    }
}

private val actorResources=intArrayOf(R.drawable.hd_actor_0,R.drawable.hd_actor_1,R.drawable.hd_actor_2,
    R.drawable.hd_actor_3,R.drawable.hd_actor_4,R.drawable.hd_actor_5,R.drawable.hd_actor_6,R.drawable.hd_actor_7,R.drawable.hd_actor_8)
internal fun teaPortraitResource(index:Int)=when(index){
    1->R.drawable.hd_portrait_1;2->R.drawable.hd_portrait_2;3->R.drawable.hd_portrait_3;4->R.drawable.hd_portrait_4
    5->R.drawable.hd_portrait_5;6->R.drawable.hd_portrait_6;7->R.drawable.hd_portrait_7;8->R.drawable.hd_portrait_8;else->R.drawable.hd_portrait_0
}

@Composable internal fun TeaActor(index:Int,pose:Int,modifier:Modifier=Modifier){
    val context=LocalContext.current
    val resource=actorResources[index.coerceIn(0,8)]
    val bitmap by produceState<ImageBitmap?>(null,resource){
        value=withContext(Dispatchers.IO){BitmapFactory.decodeResource(context.resources,resource)?.asImageBitmap()}
    }
    val clock=LocalTeaTime.current
    val level=LocalTea.current.level
    Canvas(modifier.clearAndSetSemantics{}){
        val image=bitmap?:return@Canvas
        val time=clock.value
        val step=(time/(if(level>=2)260 else 140)).toInt()
        val frame=if(level>=3)when(pose){3->3;4->4;5->5;6->6;2->2;else->0}else when(pose){
            2->if(step%12==0)1 else 2
            3->intArrayOf(3,3,7,0)[step.mod(4)]
            4->intArrayOf(4,4,7)[step.mod(3)]
            5->intArrayOf(5,7,5,5)[step.mod(4)]
            6->intArrayOf(6,6,0,6)[step.mod(4)]
            else->if(step%29==0)1 else 0
        }
        val breath=if(level>=3)0f else sin(time/700.0+index).toFloat()*1.5.dp.toPx()
        val cell=IntSize(image.width/4,image.height/2)
        val edge=minOf(size.width,size.height).toInt()
        val x=(size.width-edge)/2
        translate(x,breath){drawImage(image,IntOffset((frame%4)*cell.width,(frame/4)*cell.height),cell,
            dstOffset=IntOffset.Zero,dstSize=IntSize(edge,edge),filterQuality=FilterQuality.None)}
    }
}

@Composable internal fun TeaHero(){
    if(LocalTea.current.classic)return
    Row(Modifier.fillMaxWidth().height(80.dp),horizontalArrangement=Arrangement.SpaceEvenly){
        TeaActor(0,0,Modifier.weight(1f).fillMaxHeight())
        TeaActor(1,4,Modifier.weight(1f).fillMaxHeight())
        TeaActor(2,0,Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable internal fun TeaOpponents(r:Snapshot,motion:TableMotion,back:@Composable (Modifier)->Unit){
    Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        listOf((r.you+1)%4,(r.you+2)%4,(r.you+3)%4).forEach { seat ->
            val player=r.seats[seat]
            val avatar=if(player.ai)r.seats.take(seat).count{it.ai}else player.avatar
            val pose=when{
                r.winner>=0->if(r.winner==seat)5 else 6
                motion.event?.seat==seat->if(motion.event?.text=="Pass")4 else 3
                r.turn==seat && !r.aborted->2
                else->0
            }
            Box(Modifier.weight(1f).fillMaxHeight()){
                TeaActor(avatar,pose,Modifier.align(Alignment.BottomEnd).size(90.dp,80.dp))
                Column(Modifier.align(Alignment.CenterStart).widthIn(max=112.dp).clip(CutCornerShape(6.dp))
                    .background(TeaInk.copy(alpha=.9f)).border(1.dp,if(r.turn==seat && r.winner<0)TeaGold else TeaGold.copy(alpha=.35f),CutCornerShape(6.dp)).padding(5.dp)){
                    Text(player.name+(if(player.ai)" · AI"else if(player.temporary)" · 代打"else""),fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis,color=TeaCream)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        Text("${player.count} 張"+(if(seat in r.passed)" · Pass"else""),fontSize=12.sp,color=TeaGold)
                        if(player.count>0)back(Modifier.size(12.dp,18.dp))
                    }
                }
            }
        }
    }
}

@Composable internal fun TeaCardFlight(r:Snapshot,motion:TableMotion){
    val settings=LocalTea.current
    val progress=remember{Animatable(1f)}
    val actor=motion.event?.seat
    val playing=motion.event?.cards?.isNotEmpty()==true
    LaunchedEffect(motion.sequence,motion.deal,settings.active){
        if(settings.level<2 && settings.active && (playing || motion.deal)){
            progress.snapTo(0f);progress.animateTo(1f,tween(if(motion.deal)650 else 450))
        }else progress.snapTo(1f)
    }
    LaunchedEffect(settings.level){if(settings.level>=2)progress.snapTo(1f)}
    val back=painterResource(R.drawable.hd_back)
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics{}){
        val p=progress.value
        if(p<1f){
            val source=when(actor){r.you->.5f;(r.you+1)%4->.16f;(r.you+2)%4->.5f;else->.84f}
            val x=maxWidth.value*(source+(.5f-source)*p)-12
            val y=maxHeight.value*(if(actor==r.you)1-p*.5f else p*.45f)-16
            if(!motion.deal)Image(back,null,Modifier.offset(x.dp,y.dp).size(24.dp,34.dp),contentScale=ContentScale.FillBounds)
            else for(i in 0 until 13){
                val local=((p-i*.025f)/.65f).coerceIn(0f,1f)
                if(local<1f){
                    val destination=floatArrayOf(.5f,.16f,.5f,.84f)[i%4]
                    val dealX=maxWidth.value*(.5f+(destination-.5f)*local)-12
                    val dealY=maxHeight.value*(if(i%4==0)local else .3f-local*.3f)-16
                    Image(back,null,Modifier.offset(dealX.dp,dealY.dp).size(24.dp,34.dp))
                }
            }
        }
    }
}

@Composable internal fun TeaCountdown(deadline:Long,offset:Long,connection:String){
    var now by remember{mutableLongStateOf(System.currentTimeMillis())}
    val active=LocalTea.current.active
    LaunchedEffect(deadline,active){while(active){now=System.currentTimeMillis();delay(250)}}
    val seconds=((deadline-now-offset+999)/1000).coerceIn(0,30)
    Text("${seconds}s",color=if(seconds<=5)Color(0xFFFFB4AB)else TeaGold,fontSize=18.sp)
    Text(" · $connection",fontSize=10.sp)
}
