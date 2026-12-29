package app.musicode.player

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.runtime.*
import androidx.compose.ui.*

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlin.math.abs

@Composable fun Modifier.pressMotion(action:()->Unit):Modifier{
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed).9f else 1f,spring(.73f,680f),label="press")
    return graphicsLayer{scaleX=scale;scaleY=scale}.clickable(source,LocalIndication.current,onClick=action)
}

internal fun shouldMove(distance:Float,speed:Float,threshold:Float)=
    abs(distance)>=threshold || (abs(distance)>threshold*.2f&&distance*speed>0&&abs(speed)>650f)

internal class Travel {
    var px by mutableFloatStateOf(0f)
    var job:Job?=null
    fun pan(index:Int=0)=Modifier.graphicsLayer {
        val step=size.width+18.dp.toPx()
        val x=px+index*step
        val ratio=(abs(x)/step).coerceIn(0f,1f)
        translationX=x
        scaleX=1f-.08f*ratio
        scaleY=scaleX
        alpha=1f-.32f*ratio
    }
}
@Composable internal fun Modifier.followDrag(horizontal:Boolean,enabled:Boolean=true,up:Boolean=false,
    deck:Travel?=null,allow:()->Boolean={true},action:(Int)->Boolean):Modifier{
    val scope=rememberCoroutineScope()
    val finish by rememberUpdatedState(action)
    val canStart by rememberUpdatedState(allow)
    val motion=deck?:remember{Travel()}
    if(!enabled)return this
    val layer=if(deck!=null)Modifier else Modifier.graphicsLayer{
        val offset=motion.px
        if(horizontal)translationX=offset*.42f
        else{
            translationY=offset
            val k=1f-.09f*(offset/size.height).coerceIn(0f,1f)
            scaleX=k;scaleY=k
        }
    }
    return pointerInput(horizontal,up,motion){
        awaitEachGesture{
            val down=awaitFirstDown(false,PointerEventPass.Initial)
            if(!canStart())return@awaitEachGesture
            val tracker=VelocityTracker()
            tracker.addPosition(down.uptimeMillis,down.position)
            var locked=false
            var released=false
            var start=0f
            var distance=0f
            val step=size.width+18.dp.toPx()
            do{
                val e=awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull{it.id==down.id}?:break
                if(e.isConsumed)break
                tracker.addPosition(e.uptimeMillis,e.position)
                val d=e.position-down.position
                if(!locked){
                    if(!e.pressed)break
                    if(d.getDistance()<viewConfiguration.touchSlop)continue
                    if(horizontal!=(abs(d.x)>abs(d.y))||(!horizontal&&(if(up)d.y>=0 else d.y<=0)))break
                    motion.job?.cancel()
                    start=motion.px
                    locked=true
                }
                e.consume()
                distance=if(horizontal)d.x else d.y
                val x=start+distance
                motion.px=if(horizontal)x.coerceIn(-step,step) else if(up)x.coerceAtMost(0f) else x.coerceAtLeast(0f)
                released=!e.pressed
            }while(!released)
            if(locked){
                val v=tracker.calculateVelocity()
                val speed=if(horizontal)v.x else v.y
                val sign=if(distance>0)1 else -1
                val passed=released&&shouldMove(distance/density,speed/density,if(horizontal)42f else if(up)32f else 65f)
                val changed=passed&&finish(sign)
                if(changed&&deck!=null)motion.px=(motion.px-sign*step).coerceIn(-step,step)
                if(changed&&!horizontal){motion.job=scope.launch{delay(385);motion.px=0f};return@awaitEachGesture}
                motion.job=scope.launch{
                    animate(motion.px,0f,initialVelocity=speed.coerceIn(-step*4,step*4),
                        animationSpec=spring(dampingRatio=.96f,stiffness=315f,visibilityThreshold=.4f)){value,_->motion.px=value}
                    motion.px=0f
                }
            }
        }
    }.then(layer)
}

@Composable internal fun SkipButton(p:androidx.media3.common.Player,forward:Boolean,label:String){
    val scope=rememberCoroutineScope()
    val icon=if(forward)R.drawable.mc_next else R.drawable.mc_prev
    fun skip(){if(forward)p.seekToNextMediaItem() else p.seekToPrevious()}
    var pressed by remember{mutableStateOf(false)}
    val zoom by animateFloatAsState(if(pressed).82f else 1f,spring(.8f,550f),label="skip")
    androidx.compose.foundation.layout.Box(Modifier.size(40.dp).graphicsLayer{scaleX=zoom;scaleY=zoom}
        .semantics{onClick{skip();true}}
        .pointerInput(p,forward){
            detectTapGestures(onPress={
                pressed=true
                var held=false
                val repeat=scope.launch{
                    delay(375)
                    held=true
                    val id=p.currentMediaItem?.mediaId
                    var target=p.currentPosition
                    while(isActive&&p.duration>0&&p.currentMediaItem?.mediaId==id){
                        target=(target+if(forward)4000L else -4000L).coerceIn(0L,p.duration-1)
                        p.seekTo(target)
                        delay(160)
                    }
                }
                try{if(tryAwaitRelease()&&!held)skip()}finally{pressed=false;repeat.cancel()}
            })
        },contentAlignment=Alignment.Center){Glyph(icon,label,26)}
}


