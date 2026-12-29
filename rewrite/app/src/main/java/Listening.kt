package app.musicode.player

import android.content.*
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import androidx.media3.common.Player
import app.musicode.core.*
import org.json.JSONArray

fun SharedPreferences.ids(key:String):List<String>{
    val a=JSONArray(getString(key,"[]"))
    return List(a.length()){a.getString(it)}
}
fun SharedPreferences.writeQueue(slot:Int,p:Player){
    val items=List(p.mediaItemCount){p.getMediaItemAt(it).mediaId}
    edit().putString("queue:$slot",JSONArray(items).toString())
        .putInt("index:$slot",p.currentMediaItemIndex.coerceAtLeast(0))
        .putLong("position:$slot",p.currentPosition.coerceAtLeast(0))
        .putString("cursor:$slot",p.currentMediaItem?.mediaId.orEmpty()).apply()
}
class Listening(private val prefs:SharedPreferences){
    private var last=0L
    private var track=""
    private var total=0L
    private var counted=false
    fun reset(){
        track="";total=0;last=0;counted=false
    }
    fun sample(p:Player,checkpoint:Boolean){
        val item=p.currentMediaItem?:return
        val now=SystemClock.elapsedRealtime()
        if(track!=item.mediaId){reset();track=item.mediaId}
        if(last>0)total+=(now-last).coerceIn(0,1200)
        last=if(p.isPlaying)now else 0
        val target=if(p.duration>0)minOf(10000L,p.duration/2) else 10000L
        if(!counted&&total>=target.coerceAtLeast(250)){
            val k="plays:$track"
            prefs.edit().putInt(k,prefs.getInt(k,0)+1).apply()
            counted=true
        }
        if(checkpoint){
            val slot=prefs.getInt("slot",0)
            prefs.edit().putInt("index:$slot",p.currentMediaItemIndex)
                .putString("cursor:$slot",track).putLong("position:$slot",p.currentPosition.coerceAtLeast(0)).apply()
        }
    }
}

private fun docPath(doc:String)=doc.substringBefore("#musicode-cue=").replaceFirst(':','/')
private fun directory(uri:Uri):String{
    val id=runCatching{DocumentsContract.getDocumentId(uri)}.getOrNull().orEmpty()
    return if(uri.authority=="com.android.externalstorage.documents")docPath(id).substringBeforeLast('/',"") else ""
}
fun RowData.fileEntry():SongFile{
    val file=if(Uri.parse(uri).authority=="com.android.externalstorage.documents")docPath(doc)
        else path+"/"+doc.substringAfterLast('/')
    return SongFile(key,file,title,duration)
}
fun Context.readList(uri:Uri,rows:List<RowData>):Imported{
    val data=checkNotNull(contentResolver.openInputStream(uri)).buffered().use{input->
        val bytes=java.io.ByteArrayOutputStream()
        val chunk=ByteArray(8192)
        while(true){
            val n=input.read(chunk)
            if(n<=0)break
            require(bytes.size()+n<=8*1024*1024)
            bytes.write(chunk,0,n)
        }
        bytes.toByteArray()
    }
    val text=String(data,Charsets.UTF_8)
    return importList(directory(uri),if('\uFFFD' in text)String(data,charset("windows-1251")) else text,rows.map{it.fileEntry()})
}
fun Context.writeList(uri:Uri,rows:List<RowData>){
    val data=encodeList(directory(uri),rows.map{it.fileEntry()})
    checkNotNull(contentResolver.openOutputStream(uri,"wt")).bufferedWriter(Charsets.UTF_8).use{it.write(data)}
}
