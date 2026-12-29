package app.musicode.player

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.session.*
import kotlinx.coroutines.*
import app.musicode.core.restoredOrder

class Widget1:MusicWidget()
class Widget2:MusicWidget()
class Widget4:MusicWidget()

object Widgets {
    private val types=listOf(Widget1::class.java to R.layout.widget1,Widget2::class.java to R.layout.widget2,Widget4::class.java to R.layout.widget4)
    private var title="musicode"
    private var artist=""
    private var album=""
    private var image:Bitmap?=null
    private var shuffle=false
    private var repeatMode=0
    private var playing=false
    private var last=""
    private var task:Job?=null
    fun update(context:Context,p:Player?){
        val ctx=context.applicationContext
        val manager=AppWidgetManager.getInstance(ctx)
        if(types.none{manager.getAppWidgetIds(ComponentName(ctx,it.first)).isNotEmpty()})return
        val item=p?.currentMediaItem
        playing=p?.isPlaying==true
        shuffle=p?.shuffleModeEnabled==true
        repeatMode=p?.repeatMode?:0
        if(item!=null){
            title=item.mediaMetadata.title?.toString()?:"musicode"
            album=item.mediaMetadata.albumTitle?.toString().orEmpty()
            artist=item.mediaMetadata.artist?.toString().orEmpty()
            val uri=item.localConfiguration?.uri?.toString()
            val chosen=ctx.getSharedPreferences("covers",0).getString(item.mediaId,null)
            val id=item.mediaId+chosen
            if(uri!=null&&id!=last){
                last=id;image=null;task?.cancel()
                task=CoroutineScope(Dispatchers.Main).launch{
                    val row=RowData().also{it.uri=uri;it.cover=item.mediaMetadata.artworkUri?.toString()}
                    image=withContext(Dispatchers.IO){runCatching{decode(ctx,row,240,chosen)}.getOrNull()}
                    render(ctx)
                }
            }
        }
        render(ctx)
    }
    fun render(ctx:Context){
        val manager=AppWidgetManager.getInstance(ctx)
        val alpha=ctx.getSharedPreferences("musicode",0).getInt("widgetOpacity",90)
        val open=PendingIntent.getActivity(ctx,1,Intent(ctx,Main::class.java),PendingIntent.FLAG_IMMUTABLE)
        for((type,layout) in types){
            val ids=manager.getAppWidgetIds(ComponentName(ctx,type))
            if(ids.isEmpty())continue
            val views=RemoteViews(ctx.packageName,layout)
            views.setInt(R.id.surface,"setImageAlpha",alpha*255/100)
            views.setTextViewText(R.id.title,title)
            views.setTextViewText(R.id.artist,artist)
            views.setImageViewResource(R.id.toggle,if(playing)R.drawable.mc_pause else R.drawable.mc_play)
            if(image==null)views.setImageViewResource(R.id.art,defaultArt(album)) else views.setImageViewBitmap(R.id.art,image)
            views.setOnClickPendingIntent(R.id.details,open)
            views.setOnClickPendingIntent(R.id.art,open)
            val mint=0xff82efd5.toInt()
            views.setImageViewResource(R.id.repeat_mode,if(repeatMode==1)R.drawable.mc_repeat_one else R.drawable.mc_repeat)
            views.setInt(R.id.shuffle,"setColorFilter",if(shuffle)mint else -1)
            views.setInt(R.id.repeat_mode,"setColorFilter",if(repeatMode!=0)mint else -1)
            listOf(R.id.prev,R.id.toggle,R.id.next,R.id.shuffle,R.id.repeat_mode).forEachIndexed{i,id->
                val cmd=Intent(ctx,type).setAction("musicode.widget.$i")
                views.setOnClickPendingIntent(id,PendingIntent.getBroadcast(ctx,i,cmd,PendingIntent.FLAG_IMMUTABLE))
            }
            manager.updateAppWidget(ids,views)
        }
    }
}
open class MusicWidget:AppWidgetProvider(){
    override fun onUpdate(ctx:Context,m:AppWidgetManager,ids:IntArray){Widgets.render(ctx)}
    override fun onReceive(ctx:Context,intent:Intent){
        val action=intent.action.orEmpty()
        if(!action.startsWith("musicode.widget.")){super.onReceive(ctx,intent);return}
        val pending=goAsync()
        val app=ctx.applicationContext
        val future=MediaController.Builder(app,SessionToken(app,ComponentName(app,Playback::class.java))).buildAsync()
        future.addListener({
            CoroutineScope(Dispatchers.Main).launch{
                try{
                    val p=future.get()
                    if(p.mediaItemCount==0){
                        val prefs=app.getSharedPreferences("musicode",0)
                        val slot=prefs.getInt("slot",0)
                        val (list,index)=withContext(Dispatchers.IO){
                            val scanner=Scanner(app)
                            val lib=prefs.getStringSet("trees",emptySet()).orEmpty().flatMap{scanner.cached(it)}.associateBy{it.key}
                            restoredOrder(prefs.ids("queue:$slot"),prefs.getInt("index:$slot",0),lib)
                        }
                        if(list.isEmpty()){
                            app.startActivity(Intent(app,Main::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            return@launch
                        }
                        p.setMediaItems(list.map{it.item()},index,prefs.getLong("position:$slot",0))
                    }
                    when(action.last()){
                        '0'->if(p.hasPreviousMediaItem())p.seekToPreviousMediaItem() else p.seekTo(0)
                        '3'->p.shuffleModeEnabled=!p.shuffleModeEnabled
                        '4'->p.repeatMode=(p.repeatMode+1)%3
                        '2'->p.seekToNextMediaItem()
                        else->if(p.playWhenReady&&p.playbackState!=Player.STATE_ENDED)p.pause() else{
                            if(p.playbackState==Player.STATE_ENDED)p.seekTo(0)
                            p.prepare();p.play()
                        }
                    }
                }catch(_:Exception){
                    android.widget.Toast.makeText(app,"musicode · "+if(app.getSharedPreferences("musicode",0).getBoolean("ru",true))"Открой плеер" else "Open player",android.widget.Toast.LENGTH_SHORT).show()
                }finally{MediaController.releaseFuture(future);pending.finish()}
            }
        },ContextCompat.getMainExecutor(app))
    }
}
