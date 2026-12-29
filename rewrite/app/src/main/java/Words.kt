@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.musicode.player

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.media3.common.Player
import androidx.media3.extractor.metadata.flac.VorbisComment
import app.musicode.core.*
import kotlinx.coroutines.*

private fun Context.localText(s:RowData):String{
    val path=getSharedPreferences("lyricFiles",0).getString(s.uri,null)
    if(path!=null){
        val text=runCatching{
            contentResolver.openInputStream(Uri.parse(path))!!.buffered().use{src->
                val bytes=ByteArray(1024*1024)
                var n=0
                while(n<bytes.size){
                    val size=src.read(bytes,n,bytes.size-n)
                    if(size<=0)break
                    n+=size
                }
                val raw=String(bytes,0,n,Charsets.UTF_8)
                if('\uFFFD' in raw)String(bytes,0,n,charset("windows-1251")) else raw
            }
        }.getOrNull()
        if(!text.isNullOrBlank())return text
    }
    return runCatching{contentResolver.openInputStream(Uri.parse(s.uri))!!.buffered().use{tags(it).text}}.getOrDefault("")
}
@Suppress("DEPRECATION")
@Composable fun Words(s:RowData,p:Player,ru:Boolean,close:()->Unit){
    val ctx=LocalContext.current.applicationContext
    val state=rememberLazyListState()
    val start=s.doc.substringAfterLast("#musicode-cue=","").toLongOrNull()?:0
    val lines by produceState<List<Lyric>?>(null,s.key){
        val local=withContext(Dispatchers.IO){ctx.localText(s)}
        var text=local
        if(text.isBlank())for(g in p.currentTracks.groups)for(i in 0 until g.length){
            val meta=g.getTrackFormat(i).metadata?:continue
            for(k in 0 until meta.length()){
                val item=meta[k]
                if(item is VorbisComment&&item.key.uppercase() in setOf("LYRICS","UNSYNCEDLYRICS"))text=item.value
            }
        }
        value=withContext(Dispatchers.Default){lyrics(text)}
    }
    val data=lines.orEmpty()
    var index by remember(s.key){mutableIntStateOf(-1)}
    LaunchedEffect(data,p){
        if(data.firstOrNull()?.ms?.let{it>=0}==true)while(true){
            val hit=data.binarySearchBy(p.currentPosition+start){it.ms}
            index=if(hit>=0)hit else -hit-2
            delay(130)
        }
    }
    LaunchedEffect(index){if(index>=0)state.animateScrollToItem((index-2).coerceAtLeast(0))}
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.82f),rounded).clickable{close()},contentAlignment=Alignment.Center){
        if(lines==null)CircularProgressIndicator()
        else if(data.isEmpty())Text(if(ru)"Текст не найден" else "Lyrics unavailable")
        else LazyColumn(Modifier.fillMaxSize(),state=state,contentPadding=PaddingValues(18.dp)){
            itemsIndexed(data){i,line->
                Text(line.line,Modifier.fillMaxWidth().padding(vertical=7.dp),
                    color=if(index==i)mint else if(index<0)Color.White else Color.LightGray,
                    fontSize=18.sp,fontWeight=if(i==index)FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
