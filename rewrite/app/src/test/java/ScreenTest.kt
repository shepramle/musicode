package app.musicode.player
import android.graphics.*
import androidx.media3.common.Player
import androidx.lifecycle.ViewModelProvider
import android.net.Uri
import java.lang.reflect.Proxy
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import app.musicode.core.Sound
import android.os.*
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-rRU-w394dp-h824dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    private val dir=File("../../design/v082").canonicalFile
    @Test fun seekAndGestures(){
        val guard=SeekGuard()
        guard.request(96000,100)
        Assert.assertEquals(96000L,guard.resolve(2000,180))
        guard.request(3000,200)
        Assert.assertEquals(3000L,guard.resolve(96000,220))
        Assert.assertEquals(3030L,guard.resolve(3030,230))
        Assert.assertEquals(70000L,guard.resolve(70000,240))
        guard.request(4000,300)
        Assert.assertEquals(230L,guard.resolve(230,2000))
        Assert.assertTrue(shouldMove(-17f,-900f,42f))
        Assert.assertTrue(shouldMove(65f,10f,42f))
        Assert.assertFalse(shouldMove(12f,23f,42f))
        Assert.assertFalse(shouldMove(17f,-900f,42f))
    }
    @Test fun screens(){
        val app=RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app,Playback::class.java))
        val controller=Robolectric.buildActivity(Main::class.java).setup()
        val a=controller.get()
        val prefs=a.getSharedPreferences("musicode",0)
        val dsp=Sound(bands=listOf(3,4,2,0,-2,-1,1,3,4,2)).encode()
        prefs.edit().putString("output","bt:Sony WH-1000XM5").putBoolean("estimated",false)
            .putString("dsp:bt:Sony WH-1000XM5",dsp)
            .putStringSet("presets:bt:Sony WH-1000XM5",setOf("Мой профиль"))
            .putString("preset:18:bt:Sony WH-1000XM5:Мой профиль",dsp)
            .putString("queueNames","[\"Основная\",\"В машину\",\"Бег\"]").apply()
        val model=ViewModelProvider(a)[LibraryModel::class.java]
        val songs=listOf("Северный свет","Орбита","Линия воды","Медленный ток","В сторону моря","Дальше","Эхо","После дождя","Кислород","Связь","Янтарь","Точка отсчёта")
        val items=songs.mapIndexed{i,name->RowData().apply{
            title=name
            artist=listOf("Тихий полюс","Forma","Синяя комната","Маяк","Линии","Иней")[i%6]
            album="Широта 68°"
            cover=Uri.fromFile(File(dir,"cover${i%6}.jpg")).toString()
            uri="content://demo/audio/$i"
            doc="$i"
            duration=listOf(248L,212L,292L,319L,177L,239L)[i%6]*1000
        }}
        items.forEachIndexed{i,row->
            val bmp=BitmapFactory.decodeFile(File(dir,"cover${i%6}.jpg").absolutePath)!!
            for(side in listOf(128,384,896)){
                if(side==896&&i!=0)continue
                cache.put("${row.uri}:${row.modified}:${row.cover}:$side:null",Bitmap.createScaledBitmap(bmp,side,side,true))
            }
        }
        items.first().let{waves.put(it.key+":"+it.modified+":"+it.size,FloatArray(72){i->(10+76*kotlin.math.abs(kotlin.math.sin(i*3.74)*kotlin.math.cos(i*.1))).toFloat()})}
        model.roots=setOf("content://demo/tree/primary%3AMusic")
        model.rows=items.sortedBy{it.title.lowercase()}
        model.ru=true;model.busy=false
        var forward=0
        var backward=0
        var seek=-1L
        val player=Proxy.newProxyInstance(Player::class.java.classLoader,arrayOf(Player::class.java)){o,m,args->
            when(m.name){
                "getCurrentMediaItem"->items.first().item()
                "getPreviousMediaItemIndex"->11
                "getNextMediaItemIndex"->1
                "getMediaItemAt"->items[args!![0] as Int].item()
                "getMediaItemCount"->items.size
                "getCurrentPosition"->83000L
                "getDuration"->248000L
                "hasNextMediaItem","hasPreviousMediaItem"->true
                "seekToNextMediaItem"->{forward++;null}
                "seekToPreviousMediaItem"->{backward++;null}
                "seekTo"->{seek=args!!.last() as Long;null}
                "hashCode"->12345
                "equals"->o===args?.get(0)
                else->when(m.returnType){java.lang.Boolean.TYPE->false;java.lang.Integer.TYPE->0;java.lang.Long.TYPE->0L;else->null}
            }
        } as Player
        val car=Car(a){}
        Assert.assertEquals(listOf(shuffleCommand,repeatCommand,closeCommand),car.controls(player).map{it.sessionCommand})
        car.close()
        listOf("library","player","sound","settings","roots","widgets","queue").zip(listOf(1,2,4,5,6,7,3)).forEach{(page,n)->
            a.setContent{key(page){Box(Modifier.fillMaxSize().background(Color.Black).padding(top=39.dp,bottom=22.dp)){a.Screen(player,page,sharedArt=false){_,_->"FLAC · 24 bit · 96 kHz · 2840 kbps"}}}}
            snap(a.window.decorView,n)
        }
        for(layout in listOf(R.layout.widget1,R.layout.widget2,R.layout.widget4)){
            android.widget.RemoteViews(a.packageName,layout).apply{
                setInt(R.id.surface,"setImageAlpha",220)
                setInt(R.id.shuffle,"setColorFilter",-1)
                setInt(R.id.repeat_mode,"setColorFilter",-1)
            }.apply(a,android.widget.FrameLayout(a)).let{root->
                listOf(R.id.prev,R.id.next,R.id.toggle,R.id.shuffle,R.id.repeat_mode).forEach{Assert.assertNotNull(root.findViewById<View>(it))}
            }
        }
        a.setContent{Box(Modifier.fillMaxSize().background(Color.Black).padding(top=39.dp,bottom=22.dp)){a.Screen(player,"player"){_,_->"FLAC"}}}
        val v=a.window.decorView
        fun settle(){
            repeat(6){
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(210,TimeUnit.MILLISECONDS)
                v.measure(View.MeasureSpec.makeMeasureSpec(394,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(824,View.MeasureSpec.EXACTLY))
                v.layout(0,0,394,824)
                val node=RenderNode("musicode")
                node.setPosition(0,0,394,824)
                val canvas=node.beginRecording()
                try{v.draw(canvas)}finally{node.endRecording()}
            }
        }
        fun drag(x:Float,y:Float,dx:Float,dy:Float,wait:Boolean=true){
            val time=SystemClock.uptimeMillis()
            for(i in 0..8){
                val event=android.view.MotionEvent.obtain(time,time+20*i,when(i){0->0;8->1;else->2},x+dx*i/8,y+dy*i/8,0)
                v.dispatchTouchEvent(event)
                event.recycle()
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(20,TimeUnit.MILLISECONDS)
            }
            if(wait)settle() else Shadows.shadowOf(Looper.getMainLooper()).idleFor(165,TimeUnit.MILLISECONDS)
        }
        settle()
        drag(200f,300f,-115f,12f)
        Assert.assertEquals("left",1,forward)
        drag(140f,300f,100f,-10f)
        Assert.assertEquals("right",1,backward)
        drag(100f,613f,180f,0f)
        Assert.assertTrue("seek=$seek",seek in 160000L..200000L)
        fun hold(x:Float){
            val t=SystemClock.uptimeMillis()
            val down=android.view.MotionEvent.obtain(t,t,0,x,698f,0)
            v.dispatchTouchEvent(down)
            down.recycle()
            repeat(14){Thread.sleep(50);Shadows.shadowOf(Looper.getMainLooper()).idleFor(50,TimeUnit.MILLISECONDS)}
            val up=android.view.MotionEvent.obtain(t,t+710,1,x,698f,0)
            v.dispatchTouchEvent(up)
            up.recycle()
            val released=seek
            settle()
            Assert.assertEquals("seek stopped",released,seek)
        }
        hold(284f)
        Assert.assertTrue("hold next $seek, forward=$forward",seek in 87000L..110000L)
        hold(110f)
        Assert.assertTrue("hold previous $seek",seek in 55000L..79000L)
        Assert.assertEquals(1,forward)
        Assert.assertEquals(1,backward)
        drag(200f,260f,5f,170f)
        drag(200f,300f,-115f,12f)
        Assert.assertEquals("collapsed",1,forward)
        drag(150f,705f,0f,-105f)
        drag(200f,300f,-115f,12f)
        Assert.assertEquals("expanded",2,forward)
        drag(200f,300f,-86f,8f,false)
        drag(200f,300f,-93f,5f)
        Assert.assertEquals("rapid swipes",4,forward)
        drag(200f,305f,0f,170f)
        drag(190f,705f,-90f,2f)
        Assert.assertEquals("mini left",5,forward)
        drag(150f,705f,100f,2f)
        Assert.assertEquals("mini right",2,backward)
        controller.pause().stop().destroy()
    }
    private fun snap(v:View,n:Int){
        val w=394
        val h=824
        repeat(7){
            Thread.sleep(55)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(250,TimeUnit.MILLISECONDS)
            v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            v.layout(0,0,w,h)
        }
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(b)
        v.draw(canvas)
        if(n==3){
            val wm=Class.forName("android.view.WindowManagerGlobal")
            val root=wm.getMethod("getInstance").invoke(null)
            val views=wm.getDeclaredField("mViews").apply{isAccessible=true}.get(root) as List<*>
            (views.lastOrNull() as? View)?.takeIf{it!==v}?.draw(canvas)
        }
        File(dir.parentFile,"v091/android$n.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
}













