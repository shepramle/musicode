package app.musicode.player

import android.app.PendingIntent
import android.content.*
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*

class Playback: MediaSessionService() {
    private var session: MediaSession? = null
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT,true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL).build()
        val open = PendingIntent.getActivity(this,0,Intent(this,Main::class.java),PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this,player).setSessionActivity(open).build()
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo) = session
    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}

data class Song(val id: String,val title:String,val artist:String,val album:String,val art:Uri?,val duration:Long) {
    fun item() = MediaItem.Builder().setMediaId(id).setUri(Uri.parse(id))
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist)
            .setAlbumTitle(album).setArtworkUri(art).build()).build()
}

fun Context.library():List<Song> {
    val source = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val fields = arrayOf("_id","title","artist","album","album_id","duration","_display_name")
    val songs = mutableListOf<Song>()
    checkNotNull(contentResolver.query(source,fields,"is_music != 0",null,"title ASC")).use { c ->
        while(c.moveToNext()) {
            val uri = ContentUris.withAppendedId(source,c.getLong(0))
            val art = c.getLong(4).takeIf { it>0 }?.let {
                ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"),it)
            }
            songs += Song(uri.toString(),c.getString(1)?:c.getString(6)?:"—",
                c.getString(2)?.takeUnless{it=="<unknown>"}?:"—",c.getString(3)?:"—",art,c.getLong(5))
        }
    }
    return songs
}

