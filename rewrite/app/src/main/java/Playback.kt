@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.musicode.player

import android.app.PendingIntent
import android.content.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import app.musicode.core.*

fun RowData.item():MediaItem{
    val builder=MediaItem.Builder().setMediaId(key).setUri(uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist)
            .setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setAlbumTitle(album).setArtworkUri(cover?.let{Uri.parse(it)}).build())
    doc.substringAfterLast("#musicode-cue=","").toLongOrNull()?.let{start->
        val clip=MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start)
        if(duration>0)clip.setEndPositionMs(start+duration)
        builder.setClippingConfiguration(clip.build())
    }
    return builder.build()
}

class Playback:MediaLibraryService(){
    private val prefs by lazy {getSharedPreferences("musicode",0)}
    private val routes by lazy{Routes(this)}
    private fun profileKey()="dsp:"+prefs.getString("output","speaker")
    private fun profile()=Sound.decode(prefs.getString(profileKey(),null))
    private val listening by lazy{Listening(prefs)}
    private val handler=Handler(Looper.getMainLooper())
    private var session:MediaLibrarySession?=null
    private val car by lazy{Car(this,::dismissPlayer)}
    private var timer=0L
    private fun setTimer(){
        timer=prefs.getLong("sleep",0L)
        cancelFade()
        current.pauseAtEndOfMediaItems=timer== -1L
        schedule()
    }
    private fun finishTimer(){
        current.pause()
        prefs.edit().putLong("sleep",0L).apply()
    }
    private lateinit var current:ExoPlayer
    private var waiting:ExoPlayer?=null
    private var outgoing:ExoPlayer?=null
    private var window=0L
    private var lastSaved=0L
    private var fadingMs=0
    private val gains=mutableMapOf<ExoPlayer,Gain>()
    private val changes=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(key=="sleep")setTimer()
        if(key=="widgetOpacity")Widgets.update(this,current)
        if(key=="output"||key==profileKey()){
            val sound=profile()
            gains.values.forEach{it.sound=sound}
        }
        if(key=="fadeSeconds"){
            fadingMs=prefs.getInt(key,0)*1000
            cancelFade()
        }
        if(key=="gainMode")gains.forEach{(p,g)->g.update(p.currentTracks,prefs.getInt("gainMode",0))}
    }
    private fun rememberPosition(p:Player,done:Boolean=false){
        val id=p.currentMediaItem?.mediaId?:return
        if(p.duration>LONG_TRACK_MS){
            val pos=if(done)0 else resumePosition(p.duration,p.currentPosition)
            prefs.edit().putLong("resume:"+id,pos).apply()
        }
    }
    private var compatibility=false
    private var firstFault:PlaybackFault?=null
    private fun recover(p:ExoPlayer,error:PlaybackException){
        if(p!==current)return
        val fault=Failures.describe(error)
        val index=p.currentMediaItemIndex
        val pos=p.currentPosition.coerceAtLeast(0)
        val play=p.playWhenReady
        if(compatibility||index !in 0 until p.mediaItemCount){
            val earlier=firstFault
            Failures.latest.value=if(earlier!=null&&earlier.detail!=fault.detail)
                fault.copy(detail=earlier.detail+"\n→ "+fault.detail) else fault
            return
        }
        firstFault=fault
        handler.post{
            if(current!==p||session==null||index!=p.currentMediaItemIndex||p.playerError==null)return@post
            cancelFade()
            val items=List(p.mediaItemCount){p.getMediaItemAt(it)}
            val repeat=p.repeatMode
            val shuffle=p.shuffleModeEnabled
            val replacement=runCatching{deck(true,true)}.getOrElse{
                Failures.latest.value=fault
                return@post
            }
            compatibility=true
            Failures.compatible.value=true
            current=replacement
            replacement.pauseAtEndOfMediaItems=timer== -1L
            replacement.setMediaItems(items,index,pos)
            replacement.repeatMode=repeat
            replacement.shuffleModeEnabled=shuffle
            session?.setPlayer(replacement)
            dispose(p)
            replacement.prepare()
            if(play)replacement.play()
        }
    }
    private fun deck(focus:Boolean,safe:Boolean=false):ExoPlayer{
        val gain=Gain().also{it.sound=profile()}
        val builder=if(safe){
            val factory=androidx.media3.datasource.DataSource.Factory{DocumentStream(contentResolver)}
            ExoPlayer.Builder(this,androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true))
                .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(factory))
        }else ExoPlayer.Builder(this,Renderers(this,gain).setEnableDecoderFallback(true))
        val p=builder.setUsePlatformDiagnostics(false)
            .setAudioAttributes(AudioAttributes.DEFAULT,focus)
            .setHandleAudioBecomingNoisy(true).build()
        gains[p]=gain
        p.addListener(object:Player.Listener{
            override fun onPlayerError(error:PlaybackException){recover(p,error)}
            override fun onEvents(player:Player,events:Player.Events){
                if(p===current&&p.isPlaying){
                    Failures.latest.value=null
                    firstFault=null
                }
                if(p===current&&events.containsAny(Player.EVENT_REPEAT_MODE_CHANGED,Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED))session?.setMediaButtonPreferences(car.controls(p))
                if(p===current&&events.containsAny(Player.EVENT_REPEAT_MODE_CHANGED,Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_MEDIA_METADATA_CHANGED))
                    Widgets.update(this@Playback,p)
            }
            override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int){
                if(p===current&&!playWhenReady&&timer== -1L&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM){
                    prefs.edit().putLong("sleep",0L).apply()
                }
            }
            override fun onTracksChanged(tracks:Tracks){gain.update(tracks,prefs.getInt("gainMode",0))}
            override fun onIsPlayingChanged(isPlaying:Boolean){
                if(p!==current)return
                listening.sample(p,!isPlaying)
                if(isPlaying && p.duration>LONG_TRACK_MS)rememberPosition(p)
                if(!isPlaying){
                    rememberPosition(p,p.playbackState==Player.STATE_ENDED)
                    cancelFade()
                }
                schedule()
            }
            override fun onPositionDiscontinuity(old:Player.PositionInfo,new:Player.PositionInfo,reason:Int){
                if(p!==current)return
                cancelFade()
                val previous=old.mediaItem?.mediaId?:return
                if(previous!=new.mediaItem?.mediaId || reason==Player.DISCONTINUITY_REASON_AUTO_TRANSITION){
                    listening.reset()
                    val k="resume:"+previous
                    if(reason==Player.DISCONTINUITY_REASON_AUTO_TRANSITION){
                        if(prefs.contains(k))prefs.edit().putLong(k,0).apply()
                    }else if(old.positionMs>0&&prefs.contains(k))prefs.edit().putLong(k,old.positionMs).apply()
                }
            }
            override fun onTimelineChanged(timeline:Timeline,reason:Int){
                if(p===current && reason==Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)cancelFade()
            }
            override fun onRepeatModeChanged(repeatMode:Int){if(p===current)cancelFade()}
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled:Boolean){if(p===current)cancelFade()}
        })
        return p
    }
    private fun dispose(p:ExoPlayer){gains.remove(p);p.release()}
    private fun cancelFade(){
        waiting?.let{dispose(it)};waiting=null
        outgoing?.let{dispose(it)};outgoing=null
        if(current.volume!=1f)current.volume=1f
    }
    private fun schedule(){
        handler.removeCallbacks(tick)
        if(current.isPlaying)handler.post(tick)
    }
    private val tick=object:Runnable{
        override fun run(){
            if(!current.isPlaying)return
            routes.update()
            val now=SystemClock.elapsedRealtime()
            listening.sample(current,now-lastSaved>=2000)
            if(now-lastSaved>=2000){rememberPosition(current);lastSaved=now}
            val remaining=when{
                timer>0->timer-now
                timer== -1L&&current.duration>0->current.duration-current.currentPosition
                else->Long.MAX_VALUE
            }
            if(timer>0&&remaining<=0){finishTimer();return}
            if(timer== -1L&&remaining<=0){finishTimer();return}
            val delay=if(remaining<=10000){
                if(outgoing!=null||waiting!=null)cancelFade()
                current.volume=sleepVolume(remaining)
                60L
            }else if(timer== -1L||remaining<=10000+fadingMs){
                if(current.volume!=1f)current.volume=1f
                200L
            }else transition()
            handler.removeCallbacks(this)
            if(current.isPlaying)handler.postDelayed(this,delay)
        }
    }
    private fun transition():Long{
        val p=current
        outgoing?.let{tail->
            val x=fadeFraction(p.currentPosition,window)
            if(x>=1f||!tail.isPlaying){cancelFade();return 250}
            p.volume=x
            tail.volume=1f-x
            return 30
        }
        if(compatibility||fadingMs<=0 || p.repeatMode==Player.REPEAT_MODE_ONE || !p.hasNextMediaItem() || p.duration<=0)return 500
        val left=p.duration-p.currentPosition
        if(left>fadingMs+1800)return 250
        val next=p.nextMediaItemIndex
        if(next !in 0 until p.mediaItemCount || next==p.currentMediaItemIndex)return 250
        if(waiting==null){
            val incoming=deck(false)
            waiting=incoming
            incoming.volume=0f
            incoming.setMediaItems(List(p.mediaItemCount){p.getMediaItemAt(it)},next,0)
            incoming.repeatMode=p.repeatMode
            incoming.shuffleModeEnabled=p.shuffleModeEnabled
            incoming.prepare()
            return 60
        }
        val incoming=waiting?:return 100
        if(incoming.playbackState!=Player.STATE_READY || left<150)return 60
        val length=fadeWindow(fadingMs,p.duration,incoming.duration)
        if(left>length)return 45
        window=left
        waiting=null
        rememberPosition(p,true)
        outgoing=p
        listening.reset()
        current=incoming
        p.pauseAtEndOfMediaItems=true
        p.setAudioAttributes(AudioAttributes.DEFAULT,false)
        incoming.setAudioAttributes(AudioAttributes.DEFAULT,true)
        session?.setPlayer(incoming)
        incoming.play()
        if(!incoming.isPlaying)cancelFade()
        return 30
    }
    private fun dismissPlayer(){
        cancelFade()
        listening.sample(current,true)
        rememberPosition(current)
        current.pause()
        current.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onCreate(){
        super.onCreate()
        fadingMs=prefs.getInt("fadeSeconds",0)*1000
        routes.start()
        Failures.compatible.value=false
        Failures.latest.value=null
        current=deck(true)
        val open=PendingIntent.getActivity(this,0,Intent(this,Main::class.java),PendingIntent.FLAG_IMMUTABLE)
        prefs.edit().putLong("sleep",0L).apply()
        session=MediaLibrarySession.Builder(this,current,car).setSessionActivity(open).setMediaButtonPreferences(car.controls(current)).build()
        prefs.registerOnSharedPreferenceChangeListener(changes)
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaLibrarySession?{
        return if(controllerInfo.uid==android.os.Process.myUid()||controllerInfo.isTrusted||
            (controllerInfo.packageName=="com.google.android.projection.gearhead" &&
            packageManager.getPackagesForUid(controllerInfo.uid)?.contains(controllerInfo.packageName)==true))session else null
    }
    override fun onDestroy(){
        listening.sample(current,true)
        Widgets.update(this,null)
        car.close()
        routes.stop()
        prefs.unregisterOnSharedPreferenceChangeListener(changes)
        rememberPosition(current)
        cancelFade()
        session?.release();session=null
        dispose(current)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
