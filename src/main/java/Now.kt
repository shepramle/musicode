package app.musicode.player

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.media3.common.Player
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable fun Cover(s:Song?,mod:Modifier) {
    val placeholder=painterResource(if(s==null) R.drawable.logo else R.drawable.landscape)
    AsyncImage(s?.art,null,mod,placeholder=placeholder,error=placeholder,fallback=placeholder,contentScale=ContentScale.Crop)
}
@Composable fun Sunset(song:Song?) {
    val motion=rememberInfiniteTransition(label="sky")
    val drift=motion.animateFloat(-.08f,.08f,infiniteRepeatable(tween(16000),RepeatMode.Reverse),label="drift")
    Cover(song,Modifier.fillMaxSize().graphicsLayer {scaleX=1.2f;scaleY=1.2f;translationX=size.width*drift.value})
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xaa141423),.3f to Color.Transparent,.54f to Color(0xce111220),1f to Color(0xff111220))))
}
@Composable fun Play(playing:Boolean,ru:Boolean,click:()->Unit){
    IconButton(click,Modifier.size(48.dp)){
        val tint=LocalContentColor.current; if(playing)Canvas(Modifier.size(24.dp).semantics{contentDescription=if(ru)"Пауза" else "Pause"}){
            for(x in listOf(.35f,.65f))drawLine(tint,Offset(size.width*x,size.height*.18f),Offset(size.width*x,size.height*.82f),size.width*.17f)
        } else Icon(Icons.Default.PlayArrow,if(ru)"Играть" else "Play",Modifier.fillMaxSize(.74f))
    }
}
@Composable fun Skip(next:Boolean,ru:Boolean,click:()->Unit){
    val ink=LocalContentColor.current
    val label=if(next){if(ru)"Следующий" else "Next"}else if(ru)"Предыдущий" else "Previous"
    IconButton(click){
        Canvas(Modifier.size(25.dp).graphicsLayer{scaleX=if(next)1f else -1f}.semantics{contentDescription=label}){
            val w=size.width
            drawPath(Path().apply{moveTo(w*.15f,w*.14f);lineTo(w*.71f,w*.5f);lineTo(w*.15f,w*.86f);close()},ink)
            drawLine(ink,Offset(.83f*w,.14f*w),Offset(.83f*w,.86f*w),.1f*w)
        }
    }
}
private fun clock(ms:Long)="${ms/60000}:"+((ms/1000)%60).toString().padStart(2,'0')

@Composable fun Now(song:Song,p:Player,theme:Int,ru:Boolean,playing:Boolean,revision:Int,liked:Boolean,like:()->Unit,toggle:()->Unit,queue:()->Unit){
    val accent=MaterialTheme.colorScheme.primary
    val ink=LocalContentColor.current
    val vinyl=theme==2
    val rotation=remember(song.id){Animatable(0f)}
    LaunchedEffect(playing,vinyl,song.id){
        if(playing&&vinyl)while(true)rotation.animateTo(rotation.value+360f,tween(26000,easing=LinearEasing))
    }
    BoxWithConstraints(Modifier.fillMaxSize()){
        val width=minOf(maxWidth-16.dp,(maxHeight-300.dp).coerceAtLeast(150.dp))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min=maxHeight).padding(horizontal=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Bottom){
            if(theme!=1)Box(Modifier.size(width).shadow(10.dp,if(vinyl)CircleShape else RoundedCornerShape(24.dp)).clip(if(vinyl)CircleShape else RoundedCornerShape(24.dp)),contentAlignment=Alignment.Center){
                if(vinyl)Canvas(Modifier.fillMaxSize()){
                    drawCircle(Brush.sweepGradient(listOf(Color.Black,Color.DarkGray,Color.Black,Color.DarkGray,Color.Black)))
                    for(i in 1..75)drawCircle(Color(0x66000000),size.width*i/150,style=androidx.compose.ui.graphics.drawscope.Stroke(2f))
                }
                Cover(song,if(vinyl)Modifier.fillMaxSize(.53f).clip(CircleShape).graphicsLayer{rotationZ=rotation.value} else Modifier.fillMaxSize())
                if(vinyl)Box(Modifier.size(14.dp).background(Color.Black,CircleShape))
            }
            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text(song.title,fontSize=26.sp,lineHeight=31.sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Text(song.artist,Modifier.alpha(.8f),maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                Key(if(liked)Icons.Default.Favorite else Icons.Default.FavoriteBorder,if(ru)"Избранное" else "Favorites",if(liked)accent else ink,like)
            }
            Timeline(song,p,vinyl,ru,revision)
            Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
                TextButton({p.shuffleModeEnabled=!p.shuffleModeEnabled},contentPadding=PaddingValues(0.dp),modifier=Modifier.width(48.dp)){
                    Icon(painterResource(R.drawable.shuffle),if(ru)"Перемешать" else "Shuffle",tint=if(p.shuffleModeEnabled)accent else ink.copy(.65f))
                }
                Skip(false,ru){if(p.currentPosition>3000||!p.hasPreviousMediaItem())p.seekTo(0) else p.seekToPreviousMediaItem()}
                Surface(Modifier.size(64.dp),shape=CircleShape,color=if(vinyl)accent else ink,contentColor=if(theme==0)Color.White else Color.Black){Play(playing,ru,toggle)}
                Skip(true,ru){p.seekToNextMediaItem()}
                TextButton({p.repeatMode=(p.repeatMode+1)%3},contentPadding=PaddingValues(0.dp),modifier=Modifier.width(48.dp)){
                    Text(if(p.repeatMode==1)"↻¹" else "↻",fontSize=25.sp,color=if(p.repeatMode==0)ink.copy(.65f) else accent,modifier=Modifier.semantics{contentDescription=if(ru)"Повтор" else "Repeat"})
                }
            }
            TextButton(queue){Icon(Icons.Default.List,null);Text(if(ru)"  Очередь" else "  Queue")}
        }
    }
}
@Composable private fun Timeline(s:Song,p:Player,vinyl:Boolean,ru:Boolean,revision:Int){
    val len=p.duration.takeIf{it>0}?:s.duration.coerceAtLeast(1)
    var time by remember(s.id){mutableLongStateOf(0)}
    var drag by remember(s.id){mutableStateOf<Float?>(null)}
    LaunchedEffect(s.id,revision){while(true){time=p.currentPosition.coerceIn(0,len);delay(400)}}
    val pos=drag?:time.toFloat()
    val accent=MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
        if(vinyl) Canvas(Modifier.fillMaxWidth().height(32.dp)){
            for(i in 1..64){
                val x=size.width*i/65
                val h=size.height*(.1f+.38f*abs(sin(i*7f)*cos(i*.14f)))
                drawLine(if(i/65f<pos/len)accent else Color.Gray,Offset(x,center.y-h),Offset(x,center.y+h),size.width/120,StrokeCap.Round)
            }
        }
        Slider(pos,{drag=it},Modifier.alpha(if(vinyl)0f else 1f).semantics{contentDescription=if(ru)"Перемотка" else "Seek"},valueRange=0f..len.toFloat(),onValueChangeFinished={p.seekTo((drag?:pos).toLong());drag=null})
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
        Text(clock(pos.toLong()),fontSize=13.sp);Text(clock(len),fontSize=13.sp)
    }
}


