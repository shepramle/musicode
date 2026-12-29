package app.musicode.player

import android.content.Context
import androidx.compose.ui.unit.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

val manualCovers=mutableStateMapOf<String,String>()
private val coversByAlbum=intArrayOf(R.drawable.mc_art_0,R.drawable.mc_art_1,R.drawable.mc_art_2,R.drawable.mc_art_3,R.drawable.mc_art_4,R.drawable.mc_art_5)
internal fun defaultArt(album:String)=coversByAlbum[Math.floorMod(album.hashCode(),coversByAlbum.size)]
internal val cache:LruCache<String,Bitmap> = object:LruCache<String,Bitmap>(24*1024*1024){
    override fun sizeOf(key:String,value:Bitmap)=value.byteCount
}
private val missing=LruCache<String,Boolean>(2000)
private val slots=Semaphore(3)

internal fun decode(context:Context,s:RowData,side:Int,manual:String?):Bitmap? {
    fun read(open:(BitmapFactory.Options)->Bitmap?):Bitmap? {
        val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        open(opts)
        if(opts.outWidth<=0)return null
        while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>side*1.5)opts.inSampleSize*=2
        opts.inJustDecodeBounds=false
        return open(opts)
    }
    for(uri in listOfNotNull(manual,s.cover)){
        runCatching {read{opts->context.contentResolver.openInputStream(Uri.parse(uri))?.use{BitmapFactory.decodeStream(it,null,opts)}}}.getOrNull()?.let{return it}
    }
    val m=MediaMetadataRetriever()
    return try{
        m.setDataSource(context,Uri.parse(s.uri))
        val data=m.embeddedPicture?:return null
        read{BitmapFactory.decodeByteArray(data,0,data.size,it)}
    }catch(_:Exception){null}finally{runCatching{m.release()}}
}

@Composable fun artwork(s:RowData?,side:Int):Bitmap?{
    val context=LocalContext.current.applicationContext
    val manual=s?.let{manualCovers[it.key]?:context.getSharedPreferences("covers",0).getString(it.key,null)}
    val id=s?.let{"${it.uri}:${it.modified}:${it.cover}:$side:$manual"}
    return key(id){
        produceState<Bitmap?>(id?.let{cache.get(it)},id){
            if(id!=null&&value==null&&missing.get(id)==null){
                value=withContext(Dispatchers.IO){slots.withPermit{
                    cache.get(id)?:decode(context,s,side,manual)?.also{cache.put(id,it)}
                }}
                if(value==null)missing.put(id,true)
            }
        }.value
    }
}
@Composable fun Art(s:RowData,m:Modifier,side:Int=128){
    val bmp=artwork(s,side)
    val mod=m.clip(androidx.compose.foundation.shape.RoundedCornerShape(when{side>=896->16;side>=384->12;else->9}.dp))
    if(side>=896){
        var loaded by remember(s.key){mutableStateOf(bmp)}
        LaunchedEffect(bmp,s.key){

            loaded=bmp
        }
        Crossfade(loaded,modifier=mod,animationSpec=tween(260),label="album"){picture->
            if(picture==null)Image(painterResource(defaultArt(s.album)),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            else Image(picture.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        }
    }else if(bmp==null)Image(painterResource(defaultArt(s.album)),null,mod,contentScale=ContentScale.Crop)
    else Image(bmp.asImageBitmap(),null,mod,contentScale=ContentScale.Crop)
}
val mint:Color @Composable get()=MaterialTheme.colorScheme.primary
val panel:Color @Composable get()=MaterialTheme.colorScheme.surface
val dims:Color @Composable get()=MaterialTheme.colorScheme.onSurfaceVariant

@Composable fun PlayerTheme(mode:Int,s:RowData?,body:@Composable ()->Unit){
    val context=LocalContext.current
    val image=if(mode==1)artwork(s,192) else null
    val colors by produceState<Pair<Int,Int>?>(null,image){
        value=if(image==null)null else withContext(Dispatchers.Default){
            val swatches=Palette.from(image).maximumColorCount(12).generate().swatches.sortedByDescending{it.population}
            swatches.firstOrNull()?.let{it.rgb to (swatches.getOrNull(1)?.rgb?:it.rgb)}
        }
    }
    val base=darkColorScheme(primary=Color(0xff82efd5),onPrimary=Color.Black,
        background=Color.Black,surface=Color(0xff121212),onSurfaceVariant=Color(0xffaaaab1))
    val scheme=when(mode){
        1->colors?.let{(a,b)->
            val bg=ColorUtils.blendARGB(a,android.graphics.Color.BLACK,.81f)
            var fg=b
            while(ColorUtils.calculateContrast(fg,bg)<5.5)fg=ColorUtils.blendARGB(fg,-1,.16f)
            base.copy(primary=Color(fg),background=Color(bg),surface=Color(ColorUtils.blendARGB(bg,-1,.06f)),onSurfaceVariant=Color(0xffdadada))
        }?:base
        2->if(Build.VERSION.SDK_INT>=31)dynamicDarkColorScheme(context) else darkColorScheme()
        else->base
    }
    val tone by animateColorAsState(scheme.background,tween(350),label="background")
    val accent by animateColorAsState(scheme.primary,tween(350),label="accent")
    MaterialTheme(colorScheme=scheme.copy(background=tone,primary=accent)){
        Surface(Modifier.fillMaxSize(),color=tone,contentColor=Color.White){ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontSize=15.sp,lineHeight=19.sp,letterSpacing=0.sp)){body()}}
    }
}

fun details(ctx:Context,s:RowData):String{
    val e=MediaExtractor()
    return try{
        e.setDataSource(ctx,Uri.parse(s.uri),null)
        val f=(0 until e.trackCount).map(e::getTrackFormat).firstOrNull{it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}?:return ""
        fun number(k:String)=runCatching{f.getInteger(k)}.getOrNull()?.takeIf{it>0}
        val format=when(val type=f.getString(MediaFormat.KEY_MIME)){
            "audio/mpeg"->if(s.doc.endsWith(".mp3",true))"MP3" else "MPEG Audio"
            "audio/mp4a-latm"->"AAC"
            else->type?.substringAfter('/')?.uppercase()
        }
        listOfNotNull(format,number("bits-per-sample")?.let{"$it bit"},
            number(MediaFormat.KEY_SAMPLE_RATE)?.let{"${if(it%1000==0)it/1000 else it/1000.0} kHz"},
            number(MediaFormat.KEY_BIT_RATE)?.let{"${it/1000} kbps"}).joinToString("  ·  ")
    }catch(_:Exception){""}finally{e.release()}
}









