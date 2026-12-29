package app.musicode.player

import android.content.Context
import android.media.*
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.nio.*
import kotlin.math.abs

internal val waves=LruCache<String,FloatArray>(150)
private suspend fun decodeWave(ctx:Context,s:RowData,progress:(FloatArray)->Unit):FloatArray{
    val extractor=MediaExtractor()
    var decoder:MediaCodec?=null
    try{
        extractor.setDataSource(ctx,Uri.parse(s.uri),null)
        val track=(0 until extractor.trackCount).first{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}
        val fmt=extractor.getTrackFormat(track)
        val mime=fmt.getString(MediaFormat.KEY_MIME)!!
        extractor.selectTrack(track)
        val start=(s.doc.substringAfterLast("#musicode-cue=","").toLongOrNull()?:0)*1000L
        if(start>0)extractor.seekTo(start,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val duration=if(s.duration>0)s.duration*1000 else fmt.getLong(MediaFormat.KEY_DURATION)-start
        require(duration>0)
        val peaks=FloatArray(72)
        var rate=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var pcm=if(fmt.containsKey(MediaFormat.KEY_PCM_ENCODING))fmt.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
        var published=-1
        fun process(buffer:ByteBuffer,time:Long){
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            val step=when(pcm){AudioFormat.ENCODING_PCM_FLOAT->4;AudioFormat.ENCODING_PCM_16BIT->2;else->error("PCM")}
            val frame=channels*step
            val base=buffer.position()
            val frames=buffer.remaining()/frame
            var pos=0
            while(pos<frames){
                val us=time-start+pos*1000000L/rate
                val bin=(us*peaks.size/duration).toInt()
                val limit=minOf(frames,pos+64)
                if(us>=0&&bin in peaks.indices){
                    var level=peaks[bin]
                    var n=pos
                    while(n<limit){
                        val index=base+n*frame
                        for(ch in 0 until channels){
                            val offset=index+ch*step
                            val sample=if(step==4)buffer.getFloat(offset) else buffer.getShort(offset)/32768f
                            level=maxOf(level,abs(sample))
                        }
                        n+=4
                    }
                    peaks[bin]=level
                    if(bin>=published+4||published<0){published=bin;progress(peaks.copyOf())}
                }
                pos=limit
            }
        }
        if(mime=="audio/raw"){
            val buffer=ByteBuffer.allocateDirect(1024*1024)
            while(extractor.sampleTime in 0 until start+duration){
                currentCoroutineContext().ensureActive()
                buffer.clear()
                val n=extractor.readSampleData(buffer,0)
                if(n<0)break
                buffer.position(0);buffer.limit(n)
                process(buffer,extractor.sampleTime)
                if(!extractor.advance())break
            }
        }else{
            val c=MediaCodec.createDecoderByType(mime)
            decoder=c
            c.configure(fmt,null,null,0);c.start()
            val info=MediaCodec.BufferInfo()
            var ended=false
            var idle=0
            while(idle++<500){
                currentCoroutineContext().ensureActive()
                if(!ended){
                    val slot=c.dequeueInputBuffer(3000)
                    if(slot>=0){
                        val time=extractor.sampleTime
                        val n=if(time<0||time>=start+duration)-1 else extractor.readSampleData(c.getInputBuffer(slot)!!,0)
                        ended=n<0
                        c.queueInputBuffer(slot,0,n.coerceAtLeast(0),time.coerceAtLeast(0),if(ended)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if(!ended)extractor.advance()
                    }
                }
                val index=c.dequeueOutputBuffer(info,5000)
                if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    val out=c.outputFormat
                    rate=out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels=out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    pcm=if(out.containsKey(MediaFormat.KEY_PCM_ENCODING))out.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                }
                if(index>=0){
                    idle=0
                    if(info.size>0)process(c.getOutputBuffer(index)!!,info.presentationTimeUs)
                    c.releaseOutputBuffer(index,false)
                    if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)break
                }
            }
            check(idle<500)
        }
        return peaks
    }finally{decoder?.release();extractor.release()}
}

internal fun waveId(s:RowData)=s.key+":"+s.modified+":"+s.size
@OptIn(ExperimentalCoroutinesApi::class)
private val wavePool=Dispatchers.IO.limitedParallelism(1)
internal suspend fun loadPeaks(ctx:Context,s:RowData,progress:(FloatArray)->Unit):FloatArray=withContext(wavePool){
    val id=waveId(s)
    waves.get(id)?.let{return@withContext it}
    val dir=java.io.File(ctx.cacheDir,"peaks-v1")
    val hash=java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray())
    val file=java.io.File(dir,android.util.Base64.encodeToString(hash,11))
    val cached=runCatching{
        require(file.length()==288L)
        java.io.DataInputStream(file.inputStream().buffered()).use{input->FloatArray(72){input.readFloat().also{require(it.isFinite()&&it>=0)}}}
    }.getOrNull()
    val data=cached?:decodeWave(ctx,s,progress)
    waves.put(id,data)
    if(cached==null)runCatching{
        dir.mkdirs()
        java.io.DataOutputStream(file.outputStream().buffered()).use{out->data.forEach(out::writeFloat)}
    }
    data
}
@Composable fun Wave(data:FloatArray,fraction:Float,preview:(Float?)->Unit,seek:(Float)->Unit){
    val color=mint
    val faint=androidx.compose.ui.graphics.Color(0xff666666)
    val target by rememberUpdatedState(seek)
    val progress=fraction
    Canvas(Modifier.fillMaxWidth().height(45.dp).semantics{
        progressBarRangeInfo=ProgressBarRangeInfo(progress,0f..1f)
        setProgress{target(it.coerceIn(0f,1f));true}
    }.pointerInput(Unit){
        awaitEachGesture{
            val down=awaitFirstDown()
            down.consume()
            try{
                preview((down.position.x/size.width).coerceIn(0f,1f))
                do{
                    val e=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                    if(e.isConsumed)break
                    e.consume()
                    val next=(e.position.x/size.width).coerceIn(0f,1f)
                    preview(next)
                    if(!e.pressed)target(next)
                }while(e.pressed)
            }finally{preview(null)}
        }
    }){
        val width=size.width/data.size
        val peak=data.max().coerceAtLeast(.001f)
        data.forEachIndexed{i,v->
            val h=(v/peak*size.height*.43f).coerceAtLeast(1.dp.toPx())
            val x=(i+.5f)*width
            drawLine(if(x<=size.width*progress)color else faint,Offset(x,center.y-h),Offset(x,center.y+h),width*.68f,StrokeCap.Round)
        }
    }
}
