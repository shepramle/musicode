import app.musicode.core.*

fun main() {
    val pipe=object:java.io.ByteArrayInputStream(byteArrayOf(4,5,6,7)){
        override fun skip(n:Long)=0L
    }
    pipe.seekForward(2)
    check(pipe.read()==6)
    check(runCatching{pipe.seekForward(3)}.exceptionOrNull() is java.io.EOFException)
    val stream=ByteArray(8192){(it%127).toByte()}.inputStream()
    stream.seekForward(4096)
    check(stream.read()==4096%127)
    check(sleepVolume(11000)==1f && sleepVolume(5000)==.5f && sleepVolume(-1)==0f)
    val lines=lyrics("[offset:100]\n[01:02.34][03:00.2]Пример\n[00:10.500]Начало")
    check(lines.map{it.ms}==listOf(10400L,62240L,180100L))
    check(lyrics("Простой текст").single().ms== -1L)
    val flac="fLaC".toByteArray()+byteArrayOf(-128,0,0,34)+ByteArray(34)
    val updates=listOf("Тест","Artist","Album","2026","Pop","3/12")
    for(original in listOf(flac,byteArrayOf(-1,-5,0,0))+(3..4).map{byteArrayOf(73,68,51,it.toByte(),0,0,0,0,0,0)}){
        val a=tags(original.inputStream(),updates.withIndex().associate{it.index to it.value})
        check(tags(a.header.inputStream()).fields==updates)
        val b=tags(a.header.inputStream(),mapOf(0 to "Новое название"))
        check(tags(b.header.inputStream()).fields==listOf("Новое название")+updates.drop(1))
    }
    check(runCatching{tags(byteArrayOf(1,2,3,4).inputStream())}.isFailure)
    val tracks=listOf(SongFile("a","primary/Music/Артист/Ночь.mp3","Ночь",65000),
        SongFile("b","primary/Live/Ночь.mp3","Концерт",60000))
    val base="primary/Music/Playlists"
    val exported=encodeList(base,tracks+tracks.first())
    check("../Артист/Ночь.mp3" in exported)
    check(importList(base,exported,tracks)==Imported(listOf("a","b","a"),0))
    check(importList(base,"\uFEFF#EXTM3U\r\n..\\Артист\\Ночь.mp3\nhttps://example.org/song\nНочь.mp3",tracks)==Imported(listOf("a"),2))
    check(restoredOrder(listOf("x","a","b"),2,mapOf("a" to 5,"b" to 6))==Pair(listOf(5,6),1))
    val sound=Sound(parametric=true,peaks=Sound().peaks.map{if(it.hz==1000)it.copy(db=6)else it})
    check(Sound.decode(sound.encode())==sound)
    check(Sound.decode("bad").flat)
    val signal=Signal(sound,48000,2)
    check(signal.response(1000.0) in 5.99..6.01)
    val graphic=Signal(Sound(bands=List(10){if(it==5)-8 else 0}),44100,2)
    check(graphic.response(1000.0) in -8.01..-7.99)
    val shelf=Signal(Sound(bass=8),48000,2)
    check(shelf.response(20.0)>7.9 && shelf.response(8000.0)<0.01)
    val pan=Signal(Sound(balance=100),44100,2)
    check(pan.sample(10.0,0)==0.0 && pan.sample(10.0,1)==10.0)
    check(Signal(sound.copy(enabled=false),44100,1).sample(-123.0,0)== -123.0)
    repeat(48000){check(signal.sample(if(it==0)1.0 else 0.0,0).isFinite());check(signal.sample(0.0,1)==0.0)}
    check(resumePosition(900000,100)==0L && resumePosition(900001,54321)==54321L)
    check(resumePosition(920000,920000)==0L)
    check(fadeWindow(14000,60000,240000)==12000L)
    check(fadeWindow(9000,2000,15000)==1000L && fadeWindow(0,5000,5000)==0L)
    check(fadeFraction(500,1000)==.5f && fadeFraction(1200,1000)==1f)
    val tags=mapOf("REPLAYGAIN_TRACK_GAIN" to "-6.0 dB","REPLAYGAIN_ALBUM_GAIN" to "+6.0 dB","REPLAYGAIN_ALBUM_PEAK" to "0.8")
    check(replayGain(tags,0)==1f && replayGain(tags,1) in .50f.. .51f && replayGain(tags,2)==1.25f)
    check(replayGain(emptyMap(),2)==1f)
    val chapters=cueTracks("""TITLE "Test"
    FILE "Set 01.flac" WAVE
    TRACK 01 AUDIO
    TITLE "Opening"
    INDEX 01 00:00:00
    TRACK 02 AUDIO
    INDEX 00 03:01:10
    INDEX 01 03:01:30""")
    check(chapters.size==2 && chapters[1].start==181400L && chapters.first().file=="Set 01.flac")
    check(inPlaylistOrder(listOf("a","b"),listOf("b","missing","a")){it}==listOf("b","a"))
    check(moveTabLeft("0132","2".first())=="0123")
    check(moveTabLeft("13","1".first())=="13")
    check(audioFile("demo.mka") && audioFile("voice.AMR") && audioFile("demo.FLAC") && audioFile("01.Opus") && !audioFile("cover.jpg"))
    check(childOf("Music/Live/Set","Music")=="Live")
    check(childOf("Music2/Set","Music")==null && childOf("Music","Music")==null)
    check(!reusable(0,12,0,12) && reusable(50,12,50,12) && !reusable(50,12,51,12))
    val q = Queues(listOf(QueueState("a","A",listOf("x","y")), QueueState("b","B", listOf("z"))),"a")
    val back = q.switchTo("b",1,1700).switchTo("a",0,300)
    check(back.items.first().positionMs == 1700L && back.items.first().index == 1)
    check(back.items.last().positionMs == 300L)
    check(runCatching { q.switchTo("missing",0,0) }.isFailure)
    check(runCatching { Preferences(crossfadeMs=12001) }.isFailure)
    check(Preferences().theme == Theme.AMOLED)
    check(runCatching { Preferences(tabs=emptyList()) }.isFailure)
    check(runCatching { Queues(List(6){ QueueState("$it","", emptyList()) },"0") }.isFailure)
}









