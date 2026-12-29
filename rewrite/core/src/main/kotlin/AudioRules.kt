package app.musicode.core

import kotlin.math.pow

const val LONG_TRACK_MS=900000L
fun resumePosition(duration:Long,position:Long):Long =
    if(duration>LONG_TRACK_MS && position in 1 until duration)position else 0

fun fadeWindow(ms:Int,currentMs:Long,nextMs:Long):Long {
    if(currentMs<=0||nextMs<=0)return 0
    return minOf(ms.coerceIn(0,12000).toLong(),currentMs/2,nextMs/2)
}
fun fadeFraction(elapsed:Long,length:Long)=if(length<=0)1f else (elapsed.toFloat()/length).coerceIn(0f,1f)

fun replayGain(tags:Map<String,String>,mode:Int):Float {
    if(mode !in 1..2)return 1f
    fun value(key:String)=tags["REPLAYGAIN_$key"]?.trim()?.substringBefore(' ')?.removeSuffix("dB")
        ?.replace(',','.')?.toDoubleOrNull()?.takeIf{it.isFinite()}
    val scope=if(mode==2&&value("ALBUM_GAIN")!=null)"ALBUM" else "TRACK"
    val db=value("${scope}_GAIN")?:return 1f
    val peak=value("${scope}_PEAK")?.takeIf{it>0}
    val scale=10.0.pow(db.coerceIn(-60.0,18.0)/20)
    return minOf(scale,peak?.let{1/it}?:scale).toFloat()
}

data class Chapter(val file:String,val title:String,val artist:String,val album:String,val start:Long)
fun cueTracks(text:String):List<Chapter>{
    val chapters=mutableListOf<Chapter>()
    var file=""
    var artist=""
    var album=""
    var track=false
    var title=""
    var performer=""
    for(raw in text.removePrefix("\uFEFF").lineSequence()){
        val line=raw.trim().replace(Regex("\\s+")," ")
        val arg=line.substringAfter(' ',"").trim()
        val v=arg.removeSurrounding("\"")
        when(line.substringBefore(' ').uppercase()){
            "FILE"->{file=arg.substringBeforeLast(' ',"").removeSurrounding("\"").substringAfterLast('/').substringAfterLast('\\');track=false}
            "TRACK"->{track=arg.endsWith(" AUDIO",true);title=arg.substringBefore(' ');performer=artist}
            "TITLE"->if(track)title=v else album=v
            "PERFORMER"->if(track)performer=v else artist=v
            "INDEX"->if(track&&arg.startsWith("01 ")&&file.isNotEmpty()){
                val time=arg.substringAfter(' ').split(':').map{it.toLongOrNull()?:-1}
                if(time.size==3&&time[0] in 0..100000L&&time[1] in 0..59L&&time[2] in 0..74L){
                    chapters+=Chapter(file,title,performer,album,(time[0]*60+time[1])*1000+time[2]*1000/75)
                }
            }
        }
    }
    return chapters
}

fun sleepVolume(remainingMs:Long):Float=(remainingMs/10000f).coerceIn(0f,1f)

fun java.io.InputStream.seekForward(bytes:Long){
    require(bytes>=0)
    var left=bytes
    while(left>0){
        val n=skip(left)
        if(n>0)left-=n
        else{
            if(read()<0)throw java.io.EOFException()
            left--
        }
    }
}
