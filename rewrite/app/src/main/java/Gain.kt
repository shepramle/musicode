@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.musicode.player

import android.content.Context
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.extractor.metadata.flac.VorbisComment
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import java.nio.ByteBuffer
import app.musicode.core.*

@Suppress("DEPRECATION")
class Gain:BaseAudioProcessor(){
    @Volatile var factor=1f
    override fun onConfigure(inputAudioFormat:AudioFormat):AudioFormat =
        if(inputAudioFormat.encoding==C.ENCODING_PCM_16BIT)inputAudioFormat else AudioFormat.NOT_SET
    @Volatile var sound=Sound()
    private var last:Sound?=null
    private var chain:Signal?=null
    private var previous:Signal?=null
    private var ramp=0
    override fun onFlush(){
        last=null
        chain=null
        previous=null
        ramp=0
    }
    override fun queueInput(inputBuffer:ByteBuffer){
        val out=replaceOutputBuffer(inputBuffer.remaining())
        val scale=factor
        val settings=sound
        val channels=inputAudioFormat.channelCount
        if(settings!==last){
            previous=chain
            ramp=if(last==null)0 else 256
            chain=if(settings.flat)null else Signal(settings,inputAudioFormat.sampleRate,channels)
            last=settings
        }
        val processor=chain
        if(scale==1f && processor==null && ramp==0)out.put(inputBuffer)
        else while(inputBuffer.remaining()>=channels*2){
            for(ch in 0 until channels){
                val x=inputBuffer.short.toDouble()*scale
                var y=processor?.sample(x,ch)?:x
                if(ramp>0){
                    val old=previous?.sample(x,ch)?:x
                    y+=(old-y)*ramp/256.0
                }
                out.putShort(y.toInt().coerceIn(-32768,32767).toShort())
            }
            if(ramp>0&&--ramp==0)previous=null
        }
        out.flip()
    }
    fun update(tracks:Tracks,mode:Int){
        val tags=mutableMapOf<String,String>()
        for(group in tracks.groups)for(i in 0 until group.length){
            val meta=group.getTrackFormat(i).metadata?:continue
            for(j in 0 until meta.length()){
                when(val entry=meta[j]){
                    is VorbisComment->tags[entry.key.uppercase()]=entry.value
                    is TextInformationFrame->entry.description?.let{tags[it.uppercase()]=entry.values.firstOrNull().orEmpty()}
                }
            }
        }
        factor=replayGain(tags,mode)
    }
}
class Renderers(context:Context,val gain:Gain):DefaultRenderersFactory(context){
    override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean)=
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(gain)).build()
}



