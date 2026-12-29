package app.musicode.core

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class Lyric(val ms:Long,val line:String)
fun lyrics(text:String):List<Lyric>{
    val stamp=Regex("""\[(\d{1,5}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
    val offset=Regex("""(?i)\[offset:([+-]?\d+)]""").find(text)?.groupValues?.get(1)?.toIntOrNull()?:0
    val lines=text.removePrefix("\uFEFF").lines()
    val timed=lines.flatMap{line->
        val body=stamp.replace(line,"").trim()
        stamp.findAll(line).map{
            val (m,s,f)=it.destructured
            Lyric((m.toLong()*60000+s.toLong()*1000+f.padEnd(3,'0').toInt()-offset).coerceAtLeast(0),body)
        }.toList()
    }
    return timed.sortedBy{it.ms}.ifEmpty{lines.filter{it.isNotBlank()}.map{Lyric(-1,it)}}
}
private fun DataInputStream.block(n:Int):ByteArray{
    require(n in 0..16777216)
    return ByteArray(n).also{readFully(it)}
}
private fun sync(n:Int):Int{
    require(n and 0x80808080.toInt()==0)
    return ((n ushr 24) shl 21) or ((n ushr 16 and 127) shl 14) or ((n ushr 8 and 127) shl 7) or (n and 127)
}
private fun pack(n:Int)=((n ushr 21) shl 24) or ((n ushr 14 and 127) shl 16) or ((n ushr 7 and 127) shl 8) or (n and 127)
private fun bytes(write:DataOutputStream.()->Unit):ByteArray{
    val b=ByteArrayOutputStream()
    DataOutputStream(b).apply(write)
    return b.toByteArray()
}
private fun decodeText(data:ByteArray,uslt:Boolean):String{
    val charset=listOf(Charsets.ISO_8859_1,Charsets.UTF_16,Charsets.UTF_16BE,Charsets.UTF_8)[data.first().toInt()]
    var start=1
    if(uslt){
        val step=if(data[0].toInt() in 1..2)2 else 1
        start=4
        while(start+step<=data.size){
            val zero=data[start].toInt()==0&&(step==1||data[start+1].toInt()==0)
            start+=step
            if(zero)break
        }
    }
    return String(data,start,data.size-start,charset).trimEnd('\u0000')
}
data class TagHeader(val fields:List<String>,val text:String,val offset:Int,val header:ByteArray)
private val vorbisKeys=listOf("TITLE","ARTIST","ALBUM","DATE","GENRE","TRACKNUMBER")

fun tags(input:InputStream,changes:Map<Int,String> = emptyMap()):TagHeader{
    val source=DataInputStream(input)
    val first=source.block(4)
    val fields=MutableList(6){""}
    var text=""
    if(String(first)=="fLaC"){
        val blocks=mutableListOf<Pair<Int,ByteArray>>()
        var size=4
        do{
            val flag=source.readUnsignedByte()
            val len=(source.readUnsignedByte() shl 16)+source.readUnsignedShort()
            size+=4+len
            require(size<=24*1024*1024&&blocks.size<512)
            blocks.add((flag and 127) to source.block(len))
        }while(flag<128)
        require(blocks.first().first==0&&blocks.first().second.size==34&&blocks.count{it.first==4}<=1)
        val index=blocks.indexOfFirst{it.first==4}
        val keep=mutableListOf<ByteArray>()
        var vendor="musicode".toByteArray()
        if(index>=0){
            val buf=ByteBuffer.wrap(blocks[index].second).order(ByteOrder.LITTLE_ENDIAN)
            fun part():ByteArray{
                val n=buf.int
                require(n in 0..buf.remaining())
                return ByteArray(n).also{buf.get(it)}
            }
            vendor=part()
            val count=buf.int
            require(count in 0..50000)
            repeat(count){
                val raw=part()
                val pair=String(raw,Charsets.UTF_8)
                val key=pair.substringBefore('=').uppercase()
                val value=pair.substringAfter('=',"")
                val i=vorbisKeys.indexOf(key)
                if(i>=0)fields[i]=value
                if(key=="LYRICS"||key=="UNSYNCEDLYRICS")text=value
                if(i !in changes)keep.add(raw)
            }
            require(!buf.hasRemaining())
        }
        if(changes.isEmpty())return TagHeader(fields,text,size,byteArrayOf())
        changes.forEach{(i,v)->if(v.isNotEmpty())keep.add((vorbisKeys[i]+"="+v).toByteArray())}
        val data=bytes{
            writeInt(Integer.reverseBytes(vendor.size));write(vendor)
            writeInt(Integer.reverseBytes(keep.size))
            for(comment in keep){writeInt(Integer.reverseBytes(comment.size));write(comment)}
        }
        require(data.size<=0xffffff)
        if(index<0)blocks.add(4 to data) else blocks[index]=4 to data
        return TagHeader(fields,text,size,bytes{
            write(first)
            blocks.forEachIndexed{i,(type,b)->
                writeByte(type or if(i==blocks.lastIndex)128 else 0)
                writeByte(b.size ushr 16);writeShort(b.size);write(b)
            }
        })
    }
    val tagged=String(first,0,3,Charsets.US_ASCII)=="ID3"
    if(!tagged)require(first[0].toInt()==-1&&first[1].toInt() and 0xe6==0xe2)
    val version=if(tagged)first[3].toInt() else 4
    require(version in 3..4)
    val names=listOf("TIT2","TPE1","TALB",if(version==3)"TYER" else "TDRC","TCON","TRCK")
    val frames=ByteArrayOutputStream()
    var size=0
    if(tagged){
        require(source.readUnsignedShort()==0)
        size=sync(source.readInt())
        val data=DataInputStream(source.block(size).inputStream())
        while(data.available()>0){
            val c=data.readUnsignedByte()
            if(c==0){
                require(data.block(data.available()).all{it.toInt()==0})
                break
            }
            val key=c.toChar()+String(data.block(3),Charsets.US_ASCII)
            require(key.matches(Regex("[A-Z0-9]{4}")))
            val n=data.readInt()
            val flags=data.readUnsignedShort()
            val len=if(version==4)sync(n) else n
            require(len in 0..data.available())
            val b=data.block(len)
            val i=names.indexOf(key)
            if(i>=0||key=="USLT"){
                require(flags==0)
                if(i>=0)fields[i]=decodeText(b,false) else text=decodeText(b,true)
            }
            if(i !in changes)DataOutputStream(frames).apply{writeBytes(key);writeInt(n);writeShort(flags);write(b)}
        }
    }
    val offset=if(tagged)size+10 else 0
    if(changes.isEmpty())return TagHeader(fields,text,offset,byteArrayOf())
    for((i,v) in changes)if(v.isNotEmpty()){
        val b=if(version==3)byteArrayOf(1)+v.toByteArray(Charsets.UTF_16) else byteArrayOf(3)+v.toByteArray()
        DataOutputStream(frames).apply{writeBytes(names[i]);writeInt(if(version==4)pack(b.size) else b.size);writeShort(0);write(b)}
    }
    val total=maxOf(size,frames.size())
    require(total<=16777216)
    return TagHeader(fields,text,offset,bytes{
        writeBytes("ID3");writeByte(version);writeShort(0);writeInt(pack(total));frames.writeTo(this);write(ByteArray(total-frames.size()))
    })
}
